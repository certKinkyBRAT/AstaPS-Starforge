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
    private int contact, acceptOpcode;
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

    boolean isCancel(int op) {
        if (acceptOpcode == 0) acceptOpcode = request() == null ? op : (op == 2948 ? 22728 : 2948);
        return acceptOpcode != op;
    }

    public Reputation(Player owner, Map<String, Integer> state) {
        this.owner = owner;
        this.state = state;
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
        cleanup();
        if (request() != null && value("jobDelivered") == 0) cancel(false);
        // Delivered materials and defeated targets can still be awaiting inventory space.
        // Carry those payouts without consuming a slot from the new week.
        state.keySet().removeIf(key -> key.startsWith("jobDone"));
        state.remove("jobRequests");
        state.remove("jobBounties");
        state.remove("jobDeadline");
        if (value("jobDefeated") != 0) state.put("jobDefeated", 2);
        else state.remove("jobRegion");
        if (value("jobDelivered") != 0) state.put("jobDelivered", 2);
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

    Board requestBoard() {
        return get(value("jobCity"));
    }

    public Board bountyBoard() {
        return get(value("jobRegion"));
    }

    Delivery request() {
        return requestBoard() == null ? null : requestBoard().requests().get(value("jobSlot") - 1);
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
                || requestCount() >= 3
                || request() != null
                || done(board, slot)) return false;
        var job = board.requests().get(slot - 1);
        state.put("jobCity", board.id());
        state.put("jobSlot", slot);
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
        if (questId <= 0 || request() == null || request().quest() != questId) return;
        state.put("jobDelivered", 1);
        owner.save();
        deliver();
    }

    public synchronized boolean deliver() {
        refresh();
        var board = requestBoard();
        var job = request();
        if (job == null || requestCount() >= 3) return false;
        if (value("jobDelivered") == 0) {
            var quest =
                    job.quest() == 0 || owner.getQuestManager() == null
                            ? null
                            : owner.getQuestManager().getQuestById(job.quest());
            if (quest != null && quest.getState() == QuestState.QUEST_STATE_UNFINISHED) {
                int before = requestCount();
                boolean submitted =
                        owner.getQuestManager()
                                .tryCompleteExactItemGiving(
                                        job.quest(),
                                        () ->
                                                owner.getInventory()
                                                        .payItem(job.item(), job.count()));
                if (submitted && requestCount() == before && value("jobDelivered") == 0)
                    questFinished(job.quest());
                return requestCount() > before;
            }
        }
        return complete(
                board,
                0,
                () ->
                        value("jobDelivered") != 0
                                || owner.getInventory().payItem(job.item(), job.count()));
    }

    public synchronized boolean startBounty(Board board, int difficulty) {
        refresh();
        if (board == null
                || difficulty < 1
                || difficulty > 3
                || bountyCount() >= 3
                || hunt() != null
                || done(board, 3 + difficulty)) return false;
        if (GameData.getMonsterDataMap().get(board.hunts().get(difficulty - 1).monster()) == null)
            return false;
        state.put("jobRegion", board.id());
        state.put("jobDifficulty", difficulty);
        owner.save();
        return true;
    }

    private void cleanup() {
        var old = target;
        target = null;
        if (old != null && old.getScene().getEntityById(old.getId()) == old)
            old.getScene().removeEntity(old);
    }

    public synchronized boolean cancel(boolean bounty) {
        if (bounty) {
            if (hunt() == null || value("jobDefeated") != 0) return false;
            cleanup();
            state.remove("jobRegion");
            state.remove("jobDeadline");
        } else {
            var job = request();
            if (job == null || value("jobDelivered") != 0) return false;
            state.remove("jobCity");
            if (job.quest() > 0 && owner.getQuestManager() != null) {
                var q = owner.getQuestManager().getQuestById(job.quest());
                if (q != null && q.getState() == QuestState.QUEST_STATE_UNFINISHED)
                    q.clearProgress(true);
                if (owner.getPlayerProgress().getItemGivings() != null
                        && owner.getPlayerProgress().getItemGivings().containsKey(job.quest()))
                    owner.getQuestManager().removeGivingItemAction(job.quest());
            }
        }
        owner.save();
        return true;
    }

    public synchronized void tick() {
        if (value("jobRegion") == 0 && value("jobCity") == 0) return;
        refresh();
        var board = bountyBoard();
        if (board == null || value("jobDefeated") != 0) return;
        int now = (int) Instant.now().getEpochSecond();
        if (value("jobDeadline") > 0 && now >= value("jobDeadline")) {
            cancel(true);
            tell("Bounty expired. Accept it again with /rep bounty.");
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
        if (owner.getPosition().computeDistance(board.site()) > 75) return;
        var data = GameData.getMonsterDataMap().get(hunt().monster());
        if (data == null) return;
        if (owner.getSceneLoadState() != Player.SceneLoadState.LOADED) return;
        int level =
                Math.clamp(15 + owner.getWorldLevel() * 9 + value("jobDifficulty") * 3, 15, 105);
        target = new EntityMonster(scene, data, new Position(board.site()), new Position(), level);
        if (value("jobDeadline") == 0) {
            state.put("jobDeadline", now + 600);
            owner.save();
        }
        scene.addEntity(target);
        tell("Bounty target appeared in " + board.name() + ". Defeat it within 10 minutes.");
    }

    public synchronized void killed(EntityMonster victim) {
        if (victim == null || target != victim || hunt() == null) return;
        target = null;
        if (Instant.now().getEpochSecond() >= value("jobDeadline")) {
            cancel(true);
            return;
        }
        state.put("jobDefeated", 1);
        owner.save();
        if (!collect()) tell("Clear inventory space and use /rep collect.");
    }

    public synchronized boolean collect() {
        refresh();
        return hunt() != null
                && value("jobDefeated") != 0
                && bountyCount() < 3
                && complete(bountyBoard(), value("jobDifficulty"), () -> true);
    }

    private boolean complete(Board board, int difficulty, BooleanSupplier charge) {
        boolean bounty = difficulty > 0;
        int slot = bounty ? 3 + difficulty : value("jobSlot");
        String pendingKey = bounty ? "jobDefeated" : "jobDelivered";
        boolean carried = value(pendingKey) == 2;
        if (!carried && done(board, slot)) return false;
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
                            if (!carried) {
                                state.put("jobDone" + board.id() + "_" + slot, 1);
                                state.merge(bounty ? "jobBounties" : "jobRequests", 1, Integer::sum);
                            }
                            state.remove(bounty ? "jobRegion" : "jobCity");
                            state.remove(pendingKey);
                            if (bounty) state.remove("jobDeadline");
                        });
        if (paid) {
            tell("+" + earned + "  " + status(board));
            if (board.city()) ReputationPackets.changed(owner, board, previous);
        }
        return paid;
    }

    private void tell(String text) {
        owner.dropMessage(text);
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
                "This week  " + requestCount() + "/3 requests, " + bountyCount() + "/3 bounties";
        if (value("jobDelivered") != 0)
            result += "\nDelivery complete. Clear inventory space, then use /rep deliver.";
        else if (request() != null) {
            var job = request();
            var item = GameData.getItemDataMap().get(job.item());
            var name = item == null ? null : Language.getTextMapKey(item.getNameTextMapHash());
            result +=
                    "\n"
                            + requestBoard().name()
                            + "  /rep deliver  "
                            + job.count()
                            + " × "
                            + (name == null ? "item" : name.getGC("en-US"))
                            + " ("
                            + job.item()
                            + ")";
        }
        if (value("jobDefeated") != 0)
            result += "\nTarget defeated. Clear inventory space, then use /rep collect.";
        else if (hunt() != null)
            result += "\n" + bountyBoard().name() + "  /rep travel  " + bountyBoard().site();
        return result;
    }
}
