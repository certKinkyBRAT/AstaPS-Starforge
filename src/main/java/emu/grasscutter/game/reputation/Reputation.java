package emu.grasscutter.game.reputation;

import static emu.grasscutter.game.reputation.ReputationBoard.*;

import emu.grasscutter.data.GameData;
import emu.grasscutter.data.common.ItemParamData;
import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.inventory.*;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.ActionReason;
import emu.grasscutter.game.quest.enums.QuestState;
import emu.grasscutter.game.world.Position;
import emu.grasscutter.utils.lang.Language;
import java.time.*;
import java.time.temporal.TemporalAdjusters;
import java.util.*;
import java.util.function.BooleanSupplier;

/**
 * Persistent state is part of the player's save. The live encounter only belongs to this session.
 */
public final class Reputation {
    private final Player owner;
    private final Map<String, Integer> state;
    private EntityMonster target;
    private int contact;
    private long contactTime;

    void contact(int city) {
        contact = city;
        contactTime = System.nanoTime();
    }

    // These 7.2 coordinators are client-side NPCs in scene3_npcborn_nogroup.json.
    // The first board read may arrive before the talk finishes and without an EntityNPC.
    private static final Map<Integer, Position> COORDINATORS = Map.of(
            1663, new Position(2329.932f, 209.990f, -886.993f),
            2457, new Position(-632.703f, 212.702f, 181.781f),
            3098, new Position(-2534.287f, 275.756f, -4599.547f),
            4070, new Position(-386.178f, 240.124f, 2694.209f),
            5042, new Position(3519.052f, 451.289f, 4652.496f));

    boolean atBoard(int city) {
        if (owner.getScene() == null || owner.getScene().getId() != 3) return false;
        int id = ReputationPackets.coordinator(city);
        var position = COORDINATORS.get(id);
        if (position == null) return false;
        if (position.computeDistance(owner.getPosition()) <= 8) return true;
        if (contact == city && System.nanoTime() - contactTime < 300_000_000_000L) return true;
        return owner.getScene().getEntities().values().stream()
                .anyMatch(e ->
                        e instanceof emu.grasscutter.game.entity.EntityNPC
                                && e.getEntityTypeId() == id
                                && e.getPosition().computeDistance(owner.getPosition()) < 15);
    }

    private static final int ACTIVE = 1, DELIVERED = 2, CARRIED = 3;

    // Request IDs can be reused on different boards. Save and settle by board and slot.
    private record Request(Board board, int slot) {
        String key() {
            return "request_" + board.id() + "_" + slot;
        }

        Delivery job() {
            return board.requests().get(slot - 1);
        }
    }

    private static final List<Request> REQUESTS =
            all().stream()
                    .flatMap(b -> java.util.stream.IntStream.rangeClosed(1, b.requests().size())
                            .mapToObj(slot -> new Request(b, slot)))
                    .toList();

    public Reputation(Player owner, Map<String, Integer> state) {
        this.owner = owner;
        this.state = state;
        // Upgrade the former single-request save without restarting its live quest.
        var board = get(value("jobCity"));
        int slot = value("jobSlot");
        if (board != null && slot >= 1 && slot <= board.requests().size()) {
            int status = switch (value("jobDelivered")) {
                case 1 -> DELIVERED;
                case 2 -> CARRIED;
                default -> ACTIVE;
            };
            state.putIfAbsent(new Request(board, slot).key(), status);
        }
        state.remove("jobCity");
        state.remove("jobSlot");
        state.remove("jobDelivered");
    }

    static int week(LocalDateTime now) {
        return (int)
                now.minusHours(4)
                        .toLocalDate()
                        .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                        .toEpochDay();
    }

    public synchronized void refresh() {
        int week = week(LocalDateTime.now());
        if (value("week") == week) return;
        if (bountyBoard() != null && bountyBoard().city() && value("jobDefeated") == 0)
            ReputationPackets.stopHunt(owner, hunt(), null);
        cleanup();
        for (var request : activeRequests()) {
            if (value(request.key()) == ACTIVE) clearRequest(request);
            else state.put(request.key(), CARRIED);
        }
        // Delivered materials and defeated targets can still be awaiting inventory space.
        // Carry those payouts without consuming a slot from the new week.
        state.keySet().removeIf(key -> key.startsWith("jobDone") || key.startsWith("jobRound"));
        state.remove("jobRequests");
        state.remove("jobBounties");
        state.remove("jobDeadline");
        if (value("jobDefeated") != 0) state.put("jobDefeated", 2);
        else clearBounty();
        state.put("week", week);
        owner.save();
    }

    int nextReset() {
        return (int)
                LocalDate.ofEpochDay(value("week") + 7)
                        .atTime(4, 0)
                        .atZone(ZoneId.systemDefault())
                        .toEpochSecond();
    }

    int value(String key) {
        return state.getOrDefault(key, 0);
    }

    public Rank rank(Board board) {
        return board.rank(value("xp" + board.id()));
    }

    public int level(int city) {
        var board = get(city);
        return board == null ? 0 : rank(board).level();
    }

    boolean claimed(int id, int level) {
        return (value("claimed" + id) & (1 << level)) != 0;
    }

    boolean done(Board board, int slot) {
        return value("jobDone" + board.id() + "_" + slot) != 0;
    }

    int requestCount() {
        return value("jobRequests");
    }

    int bountyCount() {
        return value("jobBounties");
    }

    private List<Request> activeRequests() {
        return REQUESTS.stream().filter(r -> value(r.key()) != 0).toList();
    }

    boolean accepted(Board board, int slot) {
        return value(new Request(board, slot).key()) != 0;
    }

    int acceptedCount() {
        int count = requestCount();
        for (var r : activeRequests()) if (value(r.key()) != CARRIED) count++;
        return count;
    }

    public Board bountyBoard() {
        return rotation(value("jobRegion"), value("jobHuntRound"));
    }

    // Older saves recorded each paid difficulty separately. They only ever offered
    // the original targets, so a missing jobHuntRound always means the first set.
    private int nextRound(Board board) {
        if (!board.city()) return 0;
        String key = "jobRound" + board.id();
        if (state.containsKey(key)) return value(key);
        int paid = 0;
        for (int slot = 4; slot <= 6; slot++) if (done(board, slot)) paid++;
        return paid;
    }

    Board offersFor(Board board) {
        if (value("jobRegion") == board.id()) return bountyBoard();
        return rotation(board.id(), nextRound(board));
    }

    private void clearBounty() {
        state.remove("jobRegion");
        state.remove("jobHuntRound");
        state.remove("jobDifficulty");
        state.remove("jobDeadline");
    }

    Hunt hunt() {
        return bountyBoard() == null ? null : bountyBoard().hunts().get(value("jobDifficulty") - 1);
    }

    static List<ItemParamData> reward(int id) {
        var data = GameData.getRewardDataMap().get(id);
        if (data == null || data.getAllRewardItems().isEmpty())
            throw new IllegalArgumentException("Missing reputation reward " + id);
        return data.getAllRewardItems();
    }

    private boolean pay(
            List<ItemParamData> items,
            ActionReason reason,
            BooleanSupplier charge,
            Runnable commit) {
        var grant = new ArrayList<GameItem>();
        for (var item : items)
            grant.addAll(
                    InventoryGrantBuilder.create(
                            GameData.getItemDataMap().get(item.getId()), item.getCount(), 1));
        return owner.getInventory()
                .addItems(
                        grant,
                        reason,
                        InventoryAddPolicy.ALL_OR_NOTHING,
                        charge,
                        () -> {
                            commit.run();
                            owner.save();
                        })
                .allAccepted();
    }

    private boolean finished(int id) {
        var manager = owner.getQuestManager();
        var quest = manager == null ? null : manager.getMainQuestById(id);
        return quest != null && quest.isFinished();
    }

    boolean questClaimed(int id) {
        return value("quest" + id) != 0;
    }

    List<Integer> completedQuests(Board city) {
        return GameData.getReputationQuestDataMap().values().stream()
                .filter(row -> row.getCityId() == city.id())
                .map(row -> row.getId())
                .filter(id -> questClaimed(id) || finished(id))
                .sorted()
                .toList();
    }

    public synchronized int claimAvailableQuests(Board board) {
        if (board == null || !board.city()) return 0;
        var ids = completedQuests(board).stream().filter(id -> !questClaimed(id)).toList();
        return claimQuests(board, ids);
    }

    // City quest rewards in 7.2 contain only that city's reputation EXP. Validate the
    // complete batch before recording any receipts, including on a retried "claim all".
    synchronized int claimQuests(Board city, List<Integer> ids) {
        if (city == null || !city.city() || ids.isEmpty() || new HashSet<>(ids).size() != ids.size())
            return 0;
        int points = 0;
        for (int id : ids) {
            var row = GameData.getReputationQuestDataMap().get(id);
            if (row == null || row.getCityId() != city.id() || questClaimed(id) || !finished(id))
                return 0;
            var rewards = GameData.getRewardDataMap().get(row.getRewardId());
            if (rewards == null || rewards.getAllRewardItems().size() != 1) return 0;
            var item = rewards.getAllRewardItems().getFirst();
            if (item.getId() != city.token() || item.getCount() <= 0) return 0;
            points += item.getCount();
        }
        int previous = level(city.id());
        for (int id : ids) state.put("quest" + id, 1);
        state.merge("xp" + city.id(), points, Integer::sum);
        owner.save();
        ReputationPackets.changed(owner, city, previous);
        return points;
    }

    public synchronized List<ItemParamData> claim(int id, int level) {
        var board = get(id);
        int unlocked =
                id == 6
                        ? (int)
                                all().stream()
                                        .filter(b -> b.tribe() && rank(b).level() == 4)
                                        .count()
                        : board == null ? 0 : rank(board).level();
        if (level < 1 || level > unlocked || claimed(id, level)) return List.of();
        // The final northern stage is present only as a preview. These are explicit local grants.
        List<ItemParamData> items =
                id == 8 && level == 3
                        ? List.of(new ItemParamData(341902, 1), new ItemParamData(210297, 1))
                        : reward(id == 6 ? 2060000 + level : board.reward(level));
        return pay(
                        items,
                        ActionReason.CityReputationLevel,
                        () -> !claimed(id, level),
                        () -> state.merge("claimed" + id, 1 << level, (a, b) -> a | b))
                ? items
                : List.of();
    }

    public synchronized boolean startRequest(Board board, int slot) {
        refresh();
        if (board == null
                || slot < 1
                || slot > 3
                || acceptedCount() >= 3
                || accepted(board, slot)
                || done(board, slot)) return false;
        var job = board.requests().get(slot - 1);
        state.put(new Request(board, slot).key(), ACTIVE);
        owner.save();
        if (job.quest() > 0
                && owner.getQuestManager() != null
                && GameData.getQuestDataMap().containsKey(job.quest())
                && owner.getWorld() != null) {
            var manager = owner.getQuestManager();
            var previous = manager.getMainQuestById(job.quest() / 100);
            if (previous != null) previous.restartReputationDelivery(job.quest());
            manager.addQuest(job.quest());
        }
        return true;
    }

    public synchronized void questFinished(int questId) {
        if (questId <= 0) return;
        for (var r : activeRequests()) {
            if (r.job().quest() != questId || value(r.key()) != ACTIVE) continue;
            state.put(r.key(), DELIVERED);
            owner.save();
            deliver(r.board(), r.slot());
            return;
        }
    }

    public synchronized boolean deliver() {
        refresh();
        var requests = activeRequests();
        if (requests.size() != 1) return false;
        var only = requests.getFirst();
        return deliver(only.board(), only.slot());
    }

    public synchronized boolean deliver(Board board, int slot) {
        refresh();
        if (board == null || !accepted(board, slot)) return false;
        var r = new Request(board, slot);
        var job = r.job();
        if (value(r.key()) == ACTIVE) {
            var quest =
                    job.quest() == 0 || owner.getQuestManager() == null
                            ? null
                            : owner.getQuestManager().getQuestById(job.quest());
            if (quest != null && quest.getState() == QuestState.QUEST_STATE_UNFINISHED) {
                boolean submitted =
                        owner.getQuestManager()
                                .tryCompleteExactItemGiving(
                                        job.quest(),
                                        () ->
                                                owner.getInventory()
                                                        .payItem(job.item(), job.count()));
                if (submitted && value(r.key()) == ACTIVE) questFinished(job.quest());
                return submitted && !accepted(board, slot);
            }
        }
        return complete(
                board,
                slot,
                () -> value(r.key()) != ACTIVE
                        || owner.getInventory().payItem(job.item(), job.count()));
    }

    public synchronized boolean startBounty(Board board, int difficulty) {
        if (!acceptBounty(board, difficulty)) return false;
        syncBounty();
        return true;
    }

    // Native acceptance must acknowledge the request before publishing map state.
    synchronized boolean acceptBounty(Board board, int difficulty) {
        refresh();
        if (board == null
                || difficulty < 1
                || difficulty > 3
                || bountyCount() >= 3
                || hunt() != null
                || (!board.city() && done(board, 3 + difficulty))) return false;
        int round = nextRound(board);
        var job = rotation(board.id(), round).hunts().get(difficulty - 1);
        if (GameData.getMonsterDataMap().get(job.monster()) == null)
            return false;
        state.put("jobRegion", board.id());
        state.put("jobHuntRound", round);
        state.put("jobDifficulty", difficulty);
        owner.save();
        return true;
    }

    public synchronized void syncBounty() {
        refresh();
        var board = bountyBoard();
        if (board == null || !board.city() || value("jobDefeated") != 0) return;
        int deadline = value("jobDeadline");
        if (deadline > 0 && Instant.now().getEpochSecond() >= deadline) {
            expireBounty();
            return;
        }
        ReputationPackets.track(owner, board, hunt(), deadline);
    }

    synchronized boolean abandonBounty(Hunt job, byte[] header) {
        return endBounty(job, header, false);
    }

    private void expireBounty() {
        endBounty(hunt(), null, true);
    }

    private boolean endBounty(Hunt job, byte[] header, boolean expired) {
        if (job == null || !job.equals(hunt()) || value("jobDefeated") != 0) return false;
        var board = bountyBoard();
        cleanup();
        clearBounty();
        owner.save();
        if (board.city()) {
            if (expired) ReputationPackets.finishHunt(owner, job, false);
            else ReputationPackets.stopHunt(owner, job, header);
        }
        return true;
    }

    private void cleanup() {
        var old = target;
        target = null;
        if (old != null && old.getScene().getEntityById(old.getId()) == old)
            old.getScene().removeEntity(old);
    }

    public synchronized boolean cancel(boolean bounty) {
        if (bounty) return abandonBounty(hunt(), null);
        refresh();
        var requests = activeRequests();
        if (requests.size() != 1) return false;
        var only = requests.getFirst();
        return cancelRequest(only.board(), only.slot());
    }

    public synchronized boolean cancelRequest(Board board, int slot) {
        refresh();
        if (board == null) return false;
        var request = new Request(board, slot);
        if (value(request.key()) != ACTIVE) return false;
        clearRequest(request);
        owner.save();
        return true;
    }

    private void clearRequest(Request request) {
        state.remove(request.key());
        var job = request.job();
        if (job.quest() > 0 && owner.getQuestManager() != null) {
            var q = owner.getQuestManager().getQuestById(job.quest());
            if (q != null && q.getState() == QuestState.QUEST_STATE_UNFINISHED)
                q.clearProgress(true);
            var givings = owner.getPlayerProgress().getItemGivings();
            if (givings != null && givings.containsKey(job.quest()))
                owner.getQuestManager().removeGivingItemAction(job.quest());
        }
    }

    public synchronized void tick() {
        refresh();
        var board = bountyBoard();
        if (board == null || value("jobDefeated") != 0) return;
        int now = (int) Instant.now().getEpochSecond();
        if (value("jobDeadline") > 0 && now >= value("jobDeadline")) {
            expireBounty();
            return;
        }
        var scene = owner.getScene();
        if (scene == null || scene.getId() != 3 || scene.getHost() != owner) {
            cleanup();
            return;
        }
        if (target != null
                && target.getScene() == scene
                && scene.getEntityById(target.getId()) == target) return;
        cleanup();
        if (board.city()) {
            if (!board.area().contains(owner.getPosition())) return;
        } else if (owner.getPosition().computeDistance(board.site()) > 75) return;
        var data = GameData.getMonsterDataMap().get(hunt().monster());
        if (data == null) return;
        if (owner.getSceneLoadState() != Player.SceneLoadState.LOADED) return;
        int level =
                Math.clamp(15 + owner.getWorldLevel() * 9 + value("jobDifficulty") * 3, 15, 105);
        target = new EntityMonster(scene, data, new Position(board.site()), new Position(), level);
        boolean firstEntry = value("jobDeadline") == 0;
        if (firstEntry) {
            state.put("jobDeadline", now + 600);
            owner.save();
        }
        scene.addEntity(target);
        if (board.city()) {
            if (firstEntry) ReputationPackets.startHunt(owner, board, hunt(), value("jobDeadline"));
            else syncBounty();
        }
    }

    public synchronized void killed(EntityMonster victim) {
        if (victim == null || target != victim || hunt() == null) return;
        target = null;
        if (Instant.now().getEpochSecond() >= value("jobDeadline")) {
            expireBounty();
            return;
        }
        var board = bountyBoard();
        state.remove("jobDeadline");
        state.put("jobDefeated", 1);
        owner.save();
        if (board.city()) {
            ReputationPackets.finishHunt(owner, hunt(), true);
            ReputationPackets.offers(owner, null, board, this);
        }
    }

    public synchronized boolean collect() {
        refresh();
        return hunt() != null
                && value("jobDefeated") != 0
                && bountyCount() < 3
                && complete(bountyBoard(), 3 + value("jobDifficulty"), () -> true);
    }

    private boolean complete(Board board, int slot, BooleanSupplier charge) {
        boolean bounty = slot > 3;
        int difficulty = bounty ? slot - 3 : 0;
        String pendingKey = bounty ? "jobDefeated" : new Request(board, slot).key();
        boolean carried = value(pendingKey) == (bounty ? 2 : CARRIED);
        boolean rotates = bounty && board.city();
        if (!carried && !rotates && done(board, slot)) return false;
        var items = new ArrayList<ItemParamData>();
        int points = 0;
        if (board.token() == 0) {
            points = 1;
            items.add(new ItemParamData(202, bounty ? 15000 + 5000 * difficulty : 20000));
        } else {
            for (var item : reward(board.jobReward(difficulty))) {
                if (item.getId() == board.token()) points += item.getCount();
                else items.add(item);
            }
        }
        if (points <= 0) return false;
        int earned = points;
        int previous = rank(board).level();
        boolean paid =
                pay(
                        items,
                        bounty
                                ? ActionReason.HuntingOfferReward
                                : ActionReason.CityReputationRequest,
                        charge,
                        () -> {
                            state.merge("xp" + board.id(), earned, Integer::sum);
                            if (rotates) {
                                int round = carried ? value("jobHuntRound") : nextRound(board);
                                state.put("jobRound" + board.id(), round + 1);
                            }
                            if (!carried) {
                                if (!rotates) state.put("jobDone" + board.id() + "_" + slot, 1);
                                state.merge(bounty ? "jobBounties" : "jobRequests", 1, Integer::sum);
                            }
                            if (bounty) clearBounty();
                            state.remove(pendingKey);
                        });
        if (paid && board.city()) ReputationPackets.changed(owner, board, previous);
        return paid;
    }

    public String status(Board board) {
        var rank = rank(board);
        return board.name()
                + " rank "
                + rank.level()
                + (rank.next() == 0 ? " MAX" : "  " + rank.exp() + "/" + rank.next());
    }

    public synchronized String instructions() {
        String result =
                "This week  " + acceptedCount() + "/3 requests, " + bountyCount() + "/3 bounties";
        for (var r : activeRequests()) {
            var job = r.job();
            String command = "/rep deliver " + r.board().id() + " " + r.slot();
            if (value(r.key()) != ACTIVE) {
                result += "\nDelivery complete. Clear inventory space, then use " + command;
                continue;
            }
            var item = GameData.getItemDataMap().get(job.item());
            var text = item == null ? null : Language.getTextMapKey(item.getNameTextMapHash());
            var name = text == null ? null : text.getGC("en-US");
            if (name == null || name.startsWith("[N/A]")) {
                name = switch (job.item()) {
                    case 100057 -> "Dandelion Seed";
                    case 100012 -> "Sweet Flower";
                    case 100017 -> "Wheat";
                    default -> "item";
                };
            }
            result +=
                    "\n"
                            + r.board().name()
                            + "  "
                            + command
                            + "  "
                            + job.count()
                            + " × "
                            + name
                            + " ("
                            + job.item()
                            + ")";
        }
        if (value("jobDefeated") != 0)
            result += "\nTarget defeated. Claim your bounty with /rep collect.";
        else if (hunt() != null)
            result += "\n" + bountyBoard().name() + "  /rep travel  " + bountyBoard().site();
        return result;
    }
}
