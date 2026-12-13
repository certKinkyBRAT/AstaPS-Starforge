package emu.grasscutter.game.battlepass;

import dev.morphia.annotations.*;

import emu.grasscutter.*;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.common.ItemParamData;
import emu.grasscutter.data.excels.*;
import emu.grasscutter.database.DatabaseHelper;
import emu.grasscutter.game.inventory.*;
import emu.grasscutter.game.player.*;
import emu.grasscutter.game.props.*;
import emu.grasscutter.net.proto.BattlePassRewardTakeOptionOuterClass.BattlePassRewardTakeOption;
import emu.grasscutter.net.proto.BattlePassScheduleOuterClass.BattlePassSchedule;
import emu.grasscutter.net.proto.BattlePassUnlockStatusOuterClass.BattlePassUnlockStatus;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.server.packet.send.*;

import lombok.Getter;

import org.bson.types.ObjectId;

import java.util.*;

@Entity(value = "battlepass", useDiscriminator = false)
public class BattlePassManager extends BasePlayerDataManager {
    @Id @Getter private ObjectId id;

    @Indexed private int ownerUid;
    @Getter private int point;
    @Getter private int cyclePoints; // Weekly total for display and resets
    @Getter private int level;

    @Getter private boolean viewed;
    // Schedule 6700 repeats. Its period start identifies a purchase.
    private int personalPeriodStart; // Zero for saves still using the shared calendar.
    private int chorusPeriod;
    private static final int CHORUS_PRICE = 5_000;
    private static final int CHORUS_REWARD = 1000067; // Schedule 6700
    private int selectedPlan = BattlePassCompatHelper.DEFAULT_PLAN;

    @Getter private boolean autoUsePlan;

    public int getSelectedPlan() {
        return selectedPlan >= 1 && selectedPlan <= 4
                ? selectedPlan
                : BattlePassCompatHelper.DEFAULT_PLAN;
    }

    public synchronized void setSelectedPlan(int plan, boolean autoUse) {
        if (plan >= 1 && plan <= 4 && (plan != selectedPlan || autoUse != autoUsePlan)) {
            selectedPlan = plan;
            autoUsePlan = autoUse;
            save();
        }
    }

    private Map<Integer, BattlePassMission> missions;
    private Map<Integer, BattlePassReward> takenRewards;

    @Deprecated // Morphia only
    public BattlePassManager() {}

    public BattlePassManager(Player player) {
        super(player);
        this.ownerUid = player.getUid();
    }

    public void setPlayer(Player player) {
        this.player = player;
        this.ownerUid = player.getUid();
        if (missions != null) missions = new java.util.concurrent.ConcurrentHashMap<>(missions);
        for (var mission : getMissions().values()) {
            var data = mission.getData();
            if (data != null && data.isValidRefreshType() && data.repeatsAfterClaim()
                    && mission.getStatus() == BattlePassMissionStatus.MISSION_STATUS_POINT_TAKEN) {
                mission.setProgress(0);
                mission.setStatus(BattlePassMissionStatus.MISSION_STATUS_UNFINISHED);
            }
        }
        // Previously completed saves have no outstanding claim to trigger a refresh.
        if (refreshCompletedPeriod()) save();
    }

    public void updateViewed() {
        this.viewed = true;
    }

    public boolean setLevel(int level) {
        if (level >= 0 && level <= GameConstants.BATTLE_PASS_MAX_LEVEL) {
            this.level = level;
            this.point = 0;
            this.player.sendPacket(new PacketBattlePassCurScheduleUpdateNotify(this.player));
            return true;
        }
        return false;
    }

    public void addPoints(int points) {
        this.addPointsDirectly(points, false);

        this.player.sendPacket(new PacketBattlePassCurScheduleUpdateNotify(player));
        this.save();
    }

    public void addPointsDirectly(int points, boolean isWeekly) {
        if (points <= 0) return;
        long total = this.point + (long) points;
        if (isWeekly) {
            this.cyclePoints = (int) Math.min(Integer.MAX_VALUE, (long) this.cyclePoints + points);
        }

        int remainingLevels = Math.max(0, GameConstants.BATTLE_PASS_MAX_LEVEL - this.level);
        int levelups =
                (int) Math.min(total / GameConstants.BATTLE_PASS_POINT_PER_LEVEL, remainingLevels);
        this.level += levelups;
        this.point =
                levelups == remainingLevels
                        ? 0
                        : (int) (total % GameConstants.BATTLE_PASS_POINT_PER_LEVEL);
    }

    public Map<Integer, BattlePassMission> getMissions() {
        if (this.missions == null) this.missions = new java.util.concurrent.ConcurrentHashMap<>();
        return this.missions;
    }

    // Will return a new empty mission if the mission id is not found
    public BattlePassMission loadMissionById(int id) {
        return getMissions().computeIfAbsent(id, i -> new BattlePassMission(i));
    }

    public boolean hasMission(int id) {
        return getMissions().containsKey(id);
    }

    int periodAt(long now) {
        return SafeBattlePassSchedule.beginTime(now, personalPeriodStart);
    }

    int currentPeriod() {
        return periodAt(java.time.Instant.now().getEpochSecond());
    }

    private boolean refreshCompletedPeriod() {
        if (!BattlePassCompatHelper.allUnlockedRewardsClaimed(this)) return false;

        long now = java.time.Instant.now().getEpochSecond();
        // A distinct period also invalidates outstanding Chorus purchase quotes.
        personalPeriodStart = Math.toIntExact(Math.max(now, (long) periodAt(now) + 1));
        level = point = cyclePoints = 0;
        chorusPeriod = 0;
        getTakenRewards().clear();
        // Daily claims follow the game day, including login and today's commissions.
        getMissions().values().removeIf(mission -> {
            var data = mission.getData();
            return data == null || data.isWeekly()
                    || data.getRefreshType() == BattlePassMissionRefreshType.BATTLE_PASS_MISSION_REFRESH_SCHEDULE;
        });
        BattlePassCompatHelper.clearSession(ownerUid);
        return true;
    }

    public boolean isChorus() {
        return chorusPeriod == currentPeriod();
    }

    /** Every pass includes Gnostic Hymn, independent of saved flags and period dates. */
    public boolean isPaid() {
        return true;
    }

    public Map<Integer, BattlePassReward> getTakenRewards() {
        if (this.takenRewards == null) this.takenRewards = new HashMap<>();
        return this.takenRewards;
    }

    /** Recover commissions recorded before the login trigger index was fixed. */
    public void syncDailyCommissions(int finished) {
        if (finished <= 0) return;
        var mission = getMissions().get(72002);
        int recorded = mission == null ? 0 : mission.getProgress();
        if (finished > recorded) {
            triggerMission(WatcherTriggerType.TRIGGER_DAILY_TASK, 0, finished - recorded);
        }
    }

    // Mission triggers
    public void triggerMission(WatcherTriggerType triggerType) {
        triggerMission(triggerType, 0, 1);
    }

    public void triggerMission(WatcherTriggerType triggerType, int param, int progress) {
        if (getPlayer().getSession() == null) return;
        getPlayer()
                .getServer()
                .getBattlePassSystem()
                .triggerMission(getPlayer(), triggerType, param, progress);
    }

    // Handlers
    public void takeMissionPoint(List<Integer> missionIdList) {
        takeMissionPoint(missionIdList, ignored -> {});
    }

    public synchronized void takeMissionPoint(
            List<Integer> missionIdList, java.util.function.Consumer<List<Integer>> acknowledge) {
        // Obvious exploit check
        if (missionIdList.size() > GameData.getBattlePassMissionDataMap().size()) {
            acknowledge.accept(List.of());
            return;
        }

        List<BattlePassMission> updatedMissions = new ArrayList<>(missionIdList.size());

        for (int id : new LinkedHashSet<>(missionIdList)) {
            // Skip if we dont have this mission
            if (!this.hasMission(id)) {
                continue;
            }

            BattlePassMission mission = this.loadMissionById(id);

            var data = mission.getData();
            if (data == null) {
                this.getMissions().remove(mission.getId());
                continue;
            }
            if (!data.isValidRefreshType()) continue;

            // Take reward
            if (mission.getStatus() == BattlePassMissionStatus.MISSION_STATUS_FINISHED) {
                // Some period missions also award items. Keep the mission claimable on refusal.
                if (data.getRewardId() > 0) {
                    var bonus = buildRewardItems(data.getRewardId(), 0);
                    if (bonus.isEmpty()
                            || !getPlayer()
                                    .getInventory()
                                    .addItems(bonus, ActionReason.BattlePassLevelReward)
                                    .allAccepted()) {
                        continue;
                    }
                }
                this.addPointsDirectly(data.getAddPoint(), data.isCycleRefresh());
                synchronized (mission) {
                    if (data.repeatsAfterClaim()) {
                        mission.setProgress(0);
                        mission.setStatus(BattlePassMissionStatus.MISSION_STATUS_UNFINISHED);
                    } else {
                        mission.setStatus(BattlePassMissionStatus.MISSION_STATUS_POINT_TAKEN);
                    }
                }

                updatedMissions.add(mission);
            }
        }

        if (!updatedMissions.isEmpty()) save();
        // Acknowledge the claim before sending the new mission progress.
        acknowledge.accept(updatedMissions.stream().map(BattlePassMission::getId).toList());
        if (!updatedMissions.isEmpty()) {
            getPlayer().sendPacket(new PacketBattlePassMissionUpdateNotify(updatedMissions));
            getPlayer().sendPacket(new PacketBattlePassCurScheduleUpdateNotify(getPlayer()));
        }
    }

    public synchronized void takeReward(List<BattlePassRewardTakeOption> takeOptions) {
        var player = getPlayer();
        var claimed = new ArrayList<BattlePassRewardTakeOption>();
        var granted = new ArrayList<GameItem>();
        int failure = Retcode.RET_SUCC_VALUE;

        for (var option : takeOptions) {
            if (option == null || !option.hasTag()) continue;
            var tag = option.getTag();
            int rewardId = tag.getRewardId();
            if (getTakenRewards().containsKey(rewardId)) continue;
            var status = BattlePassCompatHelper.rewardStatus(this, tag.getLevel(), rewardId);
            if (status == BattlePassUnlockStatus.BattlePassUnlockStatus_BATTLE_PASS_UNLOCK_INVALID)
                continue;

            List<GameItem> items = buildRewardItems(rewardId, option.getOptionIdx());
            if (items.isEmpty()) continue;

            boolean paid =
                    status == BattlePassUnlockStatus.BattlePassUnlockStatus_BATTLE_PASS_UNLOCK_PAID;
            var reason =
                    paid ? ActionReason.BattlePassPaidReward : ActionReason.BattlePassLevelReward;
            if (!player.getInventory().addItems(items, reason).allAccepted()) {
                failure = Retcode.RET_ITEM_EXCEED_LIMIT_VALUE;
                continue;
            }

            getTakenRewards().put(rewardId, new BattlePassReward(tag.getLevel(), rewardId, paid));
            claimed.add(option.toBuilder().setTag(tag.toBuilder().setUnlockStatus(status)).build());
            granted.addAll(items);
        }

        // Finish the entire request before replacing the receipts. The final claim
        // response still describes the earned items from the preceding period.
        boolean refreshed = !claimed.isEmpty() && refreshCompletedPeriod();
        if (!claimed.isEmpty()) save();
        player.sendPacket(
                new PacketTakeBattlePassRewardRsp(
                        claimed, granted, claimed.isEmpty() ? failure : Retcode.RET_SUCC_VALUE));

        if (refreshed) {
            player.sendPacket(new PacketBattlePassAllDataNotify(player));
            player.sendPacket(new PacketBeyondBattlePassAllDataNotify(player));
        } else if (!claimed.isEmpty()) {
            player.sendPacket(new PacketBattlePassCurScheduleUpdateNotify(player));
            player.sendPacket(new PacketBeyondBattlePassCurScheduleUpdateNotify(player));
        }
    }

    private static List<GameItem> buildRewardItems(int rewardId, int choiceIndex) {
        var reward = GameData.getRewardDataMap().get(rewardId);
        if (reward == null) return List.of();

        var items = new ArrayList<GameItem>();
        try {
            for (ItemParamData entry : reward.getAllRewardItems()) {
                if (entry == null || entry.getItemId() <= 0) continue;
                var definition = GameData.getItemDataMap().get(entry.getItemId());
                if (definition == null) return List.of();

                // Scale once, before resolving a selected bundle into its contents.
                boolean unique =
                        rewardId == CHORUS_REWARD
                                && (definition.getMaterialType() == MaterialType.MATERIAL_NAMECARD
                                        || definition.getMaterialType()
                                                == MaterialType.MATERIAL_FURNITURE_FORMULA);
                int count =
                        unique ? 1 : BattlePassCompatHelper.scaledCount(
                                entry.getItemId(), entry.getItemCount());
                if (definition.getMaterialType() == MaterialType.MATERIAL_SELECTABLE_CHEST) {
                    var selected =
                            BattlePassSelectChestHelper.resolveItems(
                                    definition, choiceIndex, count);
                    if (selected.isEmpty()) return List.of();
                    items.addAll(selected);
                } else {
                    items.addAll(InventoryGrantBuilder.create(definition, count, 1));
                }
            }
        } catch (IllegalArgumentException | ArithmeticException e) {
            Grasscutter.getLogger().warn("Invalid battle pass reward {}", rewardId, e);
            return List.of();
        }
        return items;
    }

    /** A validated purchase quote, shared by GM and client-level purchases. */
    public record LevelPurchase(int levels, int cost) {}

    public static LevelPurchase quoteLevelPurchase(int currentLevel, int requestedLevels) {
        if (requestedLevels <= 0
                || currentLevel < 0
                || currentLevel >= GameConstants.BATTLE_PASS_MAX_LEVEL) {
            return new LevelPurchase(0, 0);
        }
        int levels = Math.min(requestedLevels, GameConstants.BATTLE_PASS_MAX_LEVEL - currentLevel);
        return new LevelPurchase(levels, levels * GameConstants.BATTLE_PASS_LEVEL_PRICE);
    }

    /**
     * Purchase levels through the same path for both the BP UI and GM command. A rejected or
     * cancelled primogem debit must not advance the BP level.
     */
    public synchronized int buyLevels(int requestedLevels) {
        LevelPurchase quote = quoteLevelPurchase(this.level, requestedLevels);
        if (quote.levels() == 0 || this.getPlayer() == null) return 0;

        if (!debit(quote.cost())) return 0;

        // Preserve the current fractional BP points when buying whole levels.
        this.level += quote.levels();
        if (level == GameConstants.BATTLE_PASS_MAX_LEVEL) point = 0;
        savePurchase();
        return quote.levels();
    }

    int chorusPrice() {
        return isChorus() ? 0 : CHORUS_PRICE;
    }

    synchronized boolean purchaseChorus(int confirmedCost, int period) {
        if (period != currentPeriod() || confirmedCost <= 0 || confirmedCost != chorusPrice()
                || player.getPrimogems() < confirmedCost) return false;

        var bonus = buildRewardItems(CHORUS_REWARD, 0);
        if (bonus.isEmpty()) return false;
        var inventory = player.getInventory();
        bonus.removeIf(item -> switch (item.getItemData().getMaterialType()) {
            case MATERIAL_NAMECARD -> player.getNameCardList().contains(item.getItemId());
            case MATERIAL_FURNITURE_FORMULA -> inventory.getItemCountById(item.getItemId()) > 0;
            default -> false;
        });
        if (bonus.isEmpty()) return false;
        var result = inventory.addItems(
                bonus, ActionReason.BattlePassPaidReward, InventoryAddPolicy.ALL_OR_NOTHING,
                () -> debit(confirmedCost),
                () -> {
                    chorusPeriod = period;
                    addPointsDirectly(10 * GameConstants.BATTLE_PASS_POINT_PER_LEVEL, false);
                });
        if (!result.allAccepted()) {
            if (chorusPeriod != period) return false;
            // Admission succeeded and the debit was committed. Do not invite a retry
            // when an item effect unexpectedly failed after the grant began.
            savePurchase();
            throw new IllegalStateException(
                    "Incomplete Chorus delivery for uid=" + ownerUid + " " + result.entries());
        }
        savePurchase();
        return true;
    }

    private boolean debit(int cost) {
        int balance = player.getPrimogems();
        return balance >= cost && player.setPrimogems(balance - cost);
    }

    private void savePurchase() {
        player.save();
        this.save();
        player.sendPacket(new PacketBattlePassCurScheduleUpdateNotify(player));
        player.sendPacket(new PacketBeyondBattlePassCurScheduleUpdateNotify(player));
    }

    public void resetDailyMissions() {
        var resetMissions = new ArrayList<BattlePassMission>();

        for (var mission : getMissions().values()) {
            if (mission.getData() == null || !mission.getData().isValidRefreshType()) continue;
            if (mission.getData().getRefreshType() == null
                    || mission.getData().getRefreshType()
                            == BattlePassMissionRefreshType.BATTLE_PASS_MISSION_REFRESH_DAILY) {
                mission.setStatus(BattlePassMissionStatus.MISSION_STATUS_UNFINISHED);
                mission.setProgress(0);

                resetMissions.add(mission);
            }
        }

        this.getPlayer().sendPacket(new PacketBattlePassMissionUpdateNotify(resetMissions));
        this.getPlayer().sendPacket(new PacketBattlePassCurScheduleUpdateNotify(this.getPlayer()));
    }

    public void resetWeeklyMissions() {
        var resetMissions = resetWeeklyProgress();
        this.save();

        this.getPlayer().sendPacket(new PacketBattlePassMissionUpdateNotify(resetMissions));
        this.getPlayer().sendPacket(new PacketBattlePassCurScheduleUpdateNotify(this.getPlayer()));
    }

    List<BattlePassMission> resetWeeklyProgress() {
        this.cyclePoints = 0;
        var resetMissions = new ArrayList<BattlePassMission>();

        for (var mission : getMissions().values()) {
            if (mission.getData() == null || !mission.getData().isValidRefreshType()) continue;
            if (mission.getData().isWeekly()) {
                mission.setStatus(BattlePassMissionStatus.MISSION_STATUS_UNFINISHED);
                mission.setProgress(0);

                resetMissions.add(mission);
            }
        }

        return resetMissions;
    }

    //
    public BattlePassSchedule getScheduleProto() {
        // LunaGC/0be043a path: schedule 6700 + reward plans. The old inline 2700 proto had no
        // reward-plan options, so the client showed an empty track and a ~3000-day timer.
        return SafeBattlePassSchedule.build(this);
    }

    public void save() {
        DatabaseHelper.saveBattlePass(this);
    }
}
