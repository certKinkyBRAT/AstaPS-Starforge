package emu.grasscutter.game.battlepass;

import static emu.grasscutter.net.proto.BattlePassUnlockStatusOuterClass.BattlePassUnlockStatus.*;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;

import emu.grasscutter.GameConstants;
import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.BattlePassMissionData;
import emu.grasscutter.data.excels.BattlePassRewardData;
import emu.grasscutter.data.excels.ItemData;
import emu.grasscutter.data.excels.RewardData;
import emu.grasscutter.game.inventory.GameItem;
import emu.grasscutter.game.inventory.Inventory;
import emu.grasscutter.game.inventory.InventoryAddResult;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.ActionReason;
import emu.grasscutter.game.props.WatcherTriggerType;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.BattlePassAllDataNotifyOuterClass.BattlePassAllDataNotify;
import emu.grasscutter.net.proto.BattlePassRewardTagOuterClass.BattlePassRewardTag;
import emu.grasscutter.net.proto.BattlePassRewardTakeOptionOuterClass.BattlePassRewardTakeOption;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.net.proto.TakeBattlePassRewardReqOuterClass.TakeBattlePassRewardReq;
import emu.grasscutter.net.proto.TakeBattlePassRewardRspOuterClass.TakeBattlePassRewardRsp;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.recv.HandlerTakeBattlePassRewardReq;

import it.unimi.dsi.fastutil.ints.Int2ObjectMap;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

@ExtendWith(ServerResourceFixture.class)
class BattlePassRewardClaimTest {
    private static final int LEVEL = 30;
    private static final int NORMAL_REWARD = 888010;
    private static final int SELECTABLE_REWARD = 888011;
    private static final int SELECTION = 888012;
    private static final int CHEST = 888013;
    private static final int MATERIAL = 888014;
    private static final int SECOND_MATERIAL = 888015;

    @Test
    void regularRewardCanBeRetriedAfterInventoryRefusal() throws Exception {
        var player = new RecordingPlayer();
        withRewardData(() -> {
            var refused = request(player, option(NORMAL_REWARD, 0));
            assertEquals(Retcode.RET_ITEM_EXCEED_LIMIT_VALUE, refused.getRetcode());
            assertEquals(0, refused.getTakeOptionListCount());
            assertFalse(player.pass.getTakenRewards().containsKey(NORMAL_REWARD));
            assertEquals(0, player.pass.saves);

            player.inventory.accepts = true;
            var option = option(NORMAL_REWARD, 0);
            var accepted = request(player, option, option);
            assertEquals(List.of(option), accepted.getTakeOptionListList());
            assertEquals(1, accepted.getItemListCount());
            assertEquals(3, accepted.getItemList(0).getCount());
            assertEquals(1, player.pass.saves);
            assertEquals(2, player.inventory.attempts.size());
        });
    }

    @Test
    void selectableRewardIsGrantedOnceAndAnInvalidRetryPreservesItsReceipt() throws Exception {
        var player = new RecordingPlayer();
        player.inventory.accepts = true;
        withRewardData(() -> {
            var selection = option(SELECTABLE_REWARD, 1);
            var accepted = request(player, selection);
            assertEquals(List.of(selection), accepted.getTakeOptionListList());
            assertEquals(2, accepted.getItemListCount());
            assertEquals(6, accepted.getItemList(0).getCount());
            assertEquals(9, accepted.getItemList(1).getCount());
            var receipt = player.pass.getTakenRewards().get(SELECTABLE_REWARD);
            assertTrue(receipt.isPaid());

            assertEquals(0, request(player, option(SELECTABLE_REWARD, 100)).getItemListCount());
            assertEquals(0, request(player, selection).getItemListCount());
            assertSame(receipt, player.pass.getTakenRewards().get(SELECTABLE_REWARD));
            assertEquals(1, player.inventory.attempts.size());
            assertEquals(1, player.pass.saves);
        });
    }

    @Test
    void hymnRewardsRequireEarnedLevelAndGrantAsOneBatch() throws Exception {
        var player = new RecordingPlayer();
        withRewardData(() -> {
            var selection = option(SELECTABLE_REWARD, 1);
            assertTrue(player.pass.isPaid());
            player.pass.setLevel(LEVEL - 1);
            assertEquals(0, request(player, selection).getItemListCount());
            assertTrue(player.inventory.attempts.isEmpty());

            player.pass.setLevel(LEVEL);
            var refused = request(player, selection);
            assertEquals(Retcode.RET_ITEM_EXCEED_LIMIT_VALUE, refused.getRetcode());
            assertFalse(player.pass.getTakenRewards().containsKey(SELECTABLE_REWARD));
            assertEquals(List.of(List.of(MATERIAL, SECOND_MATERIAL)), player.inventory.attempts);

            player.inventory.accepts = true;
            assertEquals(2, request(player, selection).getItemListCount());
            assertTrue(player.pass.getTakenRewards().containsKey(SELECTABLE_REWARD));
        });
    }

    @Test
    void selectedRewardScalesWithTheNumberOfChestsAndRejectsOverflow() throws Exception {
        withRewardData(() -> {
            var chest = GameData.getItemDataMap().get(CHEST);
            var items = BattlePassSelectChestHelper.resolveItems(chest, 1, 3);
            assertEquals(
                    List.of(MATERIAL, SECOND_MATERIAL),
                    items.stream().map(GameItem::getItemId).toList());
            assertEquals(List.of(6, 9), items.stream().map(GameItem::getCount).toList());
            assertThrows(
                    ArithmeticException.class,
                    () -> BattlePassSelectChestHelper.resolveItems(chest, 1, Integer.MAX_VALUE));
        });
    }

    @Test
    void tripleRewardsExceptWeaponSpecialtyAndTalentBoxes() {
        assertEquals(1, BattlePassCompatHelper.scaledCount(116002, 1));
        assertEquals(180000, BattlePassCompatHelper.scaledCount(202, 60000));
        assertEquals(2040, BattlePassCompatHelper.scaledCount(201, 680));
        assertEquals(1, BattlePassCompatHelper.scaledCount(116018, 1));
        assertEquals(1, BattlePassCompatHelper.scaledCount(116016, 1));
        assertEquals(1, BattlePassCompatHelper.scaledCount(116017, 1));
        assertThrows(
                ArithmeticException.class,
                () -> BattlePassCompatHelper.scaledCount(104003, Integer.MAX_VALUE));
    }

    @Test
    void artifactLevelsGrantBonusOnceAndOnlyAfterInventoryAcceptance() throws Exception {
        var player = new RecordingPlayer();
        withRewardData(() -> {
            var definition =
                    new Gson()
                            .fromJson(
                                    """
                                    {"id":40001,"scheduleId":7300,"addPoint":1200,"rewardId":888012,
                                     "triggerConfig":{"triggerType":"TRIGGER_ANY_RANK_LEVEL_RELIQUARY_UPGRADE_LEVEL","paramList":["5"]},
                                     "progress":30,"refreshType":"BATTLE_PASS_MISSION_REFRESH_SCHEDULE"}
                                    """,
                                    BattlePassMissionData.class);
            definition.onLoad();
            var missions = GameData.getBattlePassMissionDataMap();
            var previous = missions.put(40001, definition);
            try {
                var system = new BattlePassSystem(null);
                var trigger = WatcherTriggerType.TRIGGER_ANY_RELIQUARY_UPGRADE;
                system.triggerMission(player, trigger, 4, 10);
                assertFalse(player.pass.hasMission(40001));
                system.triggerMission(player, trigger, 5, 20);
                system.triggerMission(player, trigger, 5, 10);
                player.pass.takeMissionPoint(List.of(40001));
                assertEquals(LEVEL, player.pass.getLevel());
                assertEquals(List.of(6, 9), player.inventory.lastCounts);
                player.inventory.accepts = true;
                player.pass.takeMissionPoint(List.of(40001));
                player.pass.takeMissionPoint(List.of(40001));
                assertEquals(2, player.inventory.attempts.size());
                assertEquals(LEVEL + 1, player.pass.getLevel());
                assertEquals(200, player.pass.getPoint());
            } finally {
                restore(missions, 40001, previous);
            }
        });
    }

    @Test
    void missionPointsStopAtMaximumLevelAndKeepRemainderBelowIt() {
        var pass = new RecordingPlayer().pass;
        int perLevel = GameConstants.BATTLE_PASS_POINT_PER_LEVEL;
        int maxLevel = GameConstants.BATTLE_PASS_MAX_LEVEL;

        pass.setLevel(maxLevel - 3);
        pass.addPointsDirectly(perLevel + 80, true);
        assertEquals(maxLevel - 2, pass.getLevel());
        assertEquals(80, pass.getPoint());

        pass.addPointsDirectly(perLevel * 3, false);
        assertEquals(maxLevel, pass.getLevel());
        assertEquals(0, pass.getPoint());
        pass.addPointsDirectly(perLevel, false);
        assertEquals(maxLevel, pass.getLevel());
        assertEquals(0, pass.getPoint());
    }

    @Test
    void lastFreeRewardRollsBothTracksAndRejectsReplays() throws Exception {
        withRewardData(() -> withFullPlan(true, player -> {
            var pass = player.pass;
            int previous = pass.currentPeriod();
            var last = option(NORMAL_REWARD, 0);
            pass.getTakenRewards().remove(NORMAL_REWARD);
            assertFalse(BattlePassCompatHelper.allUnlockedRewardsClaimed(pass));
            assertEquals(0, request(player, last).getItemListCount());
            assertEquals(50, pass.getLevel());
            assertEquals(100, pass.getTakenRewards().size());

            player.inventory.accepts = true;
            var result = request(player, last, last);
            assertEquals(1, result.getTakeOptionListCount());
            assertEquals(3, result.getItemList(0).getCount());
            assertEquals(0, pass.getLevel());
            assertEquals(0, pass.getCyclePoints());
            assertEquals(0, pass.getPoint());
            assertTrue(pass.getTakenRewards().isEmpty());
            assertTrue(pass.currentPeriod() > previous);
            assertEquals(PacketOpcodes.TakeBattlePassRewardRsp, player.packets.getFirst().getOpcode());
            assertEquals(PacketOpcodes.BattlePassAllDataNotify, player.packets.get(1).getOpcode());
            var fresh = BattlePassAllDataNotify.parseFrom(player.packets.get(1).getData()).getCurSchedule();
            assertEquals(pass.currentPeriod(), fresh.getBeginTime());
            assertEquals(30 * 86400, fresh.getEndTime() - fresh.getBeginTime() + 1);
            assertEquals(1, fresh.getCurCycle().getCycleIdx());
            assertEquals(0, fresh.getLevel());
            assertEquals(BattlePassUnlockStatus_BATTLE_PASS_UNLOCK_PAID, fresh.getUnlockStatus());
            assertFalse(fresh.getIsExtraPaidRewardTaken());
            assertEquals(0, fresh.getRewardTakenListCount());
            assertEquals(0, request(player, last).getItemListCount());
            assertEquals(2, player.inventory.attempts.size());
        }));
    }

    @Test
    void hymnWaitsForBonusAndChoiceThenReactivatesAutomatically() throws Exception {
        withRewardData(() -> withFullPlan(true, player -> {
            var pass = player.pass;
            player.inventory.accepts = true;
            int previous = pass.currentPeriod();
            pass.setSelectedPlan(1, true);
            pass.getTakenRewards().remove(SELECTABLE_REWARD);
            var bonus = pass.getTakenRewards().remove(899999);
            // An unrelated or duplicate receipt cannot substitute for a missing slot.
            pass.getTakenRewards().put(899998, new BattlePassReward(50, 899998, true));
            assertFalse(BattlePassCompatHelper.allUnlockedRewardsClaimed(pass));
            assertEquals(0, request(player, option(SELECTABLE_REWARD, 0)).getItemListCount());
            assertEquals(50, pass.getLevel());
            pass.getTakenRewards().put(899999, bonus);
            assertFalse(BattlePassCompatHelper.allUnlockedRewardsClaimed(pass));
            var result = request(player, option(SELECTABLE_REWARD, 1));
            assertEquals(2, result.getItemListCount());
            assertEquals(0, pass.getLevel());
            assertTrue(pass.isPaid());
            assertFalse(pass.isChorus());
            assertTrue(pass.isAutoUsePlan());
            assertEquals(5000, pass.chorusPrice());
            assertFalse(pass.purchaseChorus(5000, previous));
        }));
    }

    @Test
    void previousPlansCountButMissingRowsAndUnclaimedBonusesBlockRefresh() throws Exception {
        withRewardData(() -> withFullPlan(true, player -> {
            var pass = player.pass;
            var rows = GameData.getBattlePassRewardDataMap();
            var alternative = new Gson().fromJson("""
                    {"indexId":2,"level":2,"freeRewardIdList":[950000],"paidRewardIdList":[950001,0]}
                    """, BattlePassRewardData.class);
            var original = rows.put(202, alternative);
            try {
                pass.getTakenRewards().remove(870002);
                pass.getTakenRewards().put(950000, new BattlePassReward(2, 950000, false));
                assertTrue(BattlePassCompatHelper.allUnlockedRewardsClaimed(pass));
                assertEquals(BattlePassUnlockStatus_BATTLE_PASS_UNLOCK_INVALID,
                        BattlePassCompatHelper.rewardStatus(pass, 2, 870002));
                var absent = rows.remove(113);
                assertFalse(BattlePassCompatHelper.allUnlockedRewardsClaimed(pass));
                rows.put(113, absent);
                var bonus = pass.getTakenRewards().remove(899999);
                assertFalse(BattlePassCompatHelper.allUnlockedRewardsClaimed(pass));
                pass.setPlayer(player);
                assertEquals(50, pass.getLevel());
                pass.getTakenRewards().put(899999, bonus);
                // A completed save from the old server refreshes at login exactly once.
                pass.setPlayer(player);
                assertEquals(0, pass.getLevel());
                int start = pass.currentPeriod();
                pass.setPlayer(player);
                assertEquals(start, pass.currentPeriod());
                var end = SafeBattlePassSchedule.build(pass, start + 30L * 86400 - 1);
                assertTrue(List.of(5, 6).contains(end.getCurCycle().getCycleIdx()));
                assertEquals(end.getEndTime(), end.getCurCycle().getEndTime());
                assertEquals(end.getEndTime() + 1, pass.periodAt(end.getEndTime() + 1L));
            } finally {
                restore(rows, 202, original);
            }
        }));
    }

    private interface FullPlanCheck {
        void run(RecordingPlayer player) throws Exception;
    }

    @Test
    void existingFreeTrackClaimsSurviveLoginUntilHymnIsClaimed() throws Exception {
        withRewardData(() -> withFullPlan(false, player -> {
            var pass = player.pass;
            int start = pass.currentPeriod();
            pass.setPlayer(player);
            assertTrue(pass.isPaid());
            assertEquals(50, pass.getLevel());
            assertEquals(50, pass.getTakenRewards().size());
            assertFalse(BattlePassCompatHelper.allUnlockedRewardsClaimed(pass));
            assertEquals(BattlePassUnlockStatus_BATTLE_PASS_UNLOCK_PAID,
                    BattlePassCompatHelper.rewardStatus(pass, LEVEL, SELECTABLE_REWARD));
            assertEquals(start, pass.currentPeriod());
        }));
    }

    private static void withFullPlan(boolean includeHymnReceipts, FullPlanCheck test) throws Exception {
        var player = new RecordingPlayer();
        var pass = player.pass;
        pass.addPointsDirectly(20_000, true);
        var gson = new Gson();
        var rows = GameData.getBattlePassRewardDataMap();
        var old = new ArrayList<BattlePassRewardData>();
        try {
            for (int i = 1; i <= 50; i++) {
                int freeId = i == LEVEL ? NORMAL_REWARD : 870000 + i;
                int paidId = i == LEVEL ? SELECTABLE_REWARD : 880000 + i;
                int bonusId = i == 50 ? 899999 : 0;
                var row = gson.fromJson("""
                        {"indexId":1,"level":%d,"freeRewardIdList":[%d],"paidRewardIdList":[%d,%d]}
                        """.formatted(i, freeId, paidId, bonusId), BattlePassRewardData.class);
                old.add(rows.put(row.getId(), row));
                pass.getTakenRewards().put(freeId, new BattlePassReward(i, freeId, false));
                if (!includeHymnReceipts) continue;
                pass.getTakenRewards().put(paidId, new BattlePassReward(i, paidId, true));
                if (bonusId != 0) pass.getTakenRewards().put(bonusId, new BattlePassReward(i, bonusId, true));
            }
            test.run(player);
        } finally {
            for (int i = 0; i < old.size(); i++) restore(rows, 101 + i, old.get(i));
        }
    }


    private static BattlePassRewardTakeOption option(int id, int choice) {
        return BattlePassRewardTakeOption.newBuilder()
                .setOptionIdx(choice)
                .setTag(
                        BattlePassRewardTag.newBuilder()
                                .setLevel(LEVEL)
                                .setRewardId(id)
                                .setUnlockStatus(
                                        id == SELECTABLE_REWARD
                                                ? BattlePassUnlockStatus_BATTLE_PASS_UNLOCK_PAID
                                                : BattlePassUnlockStatus_BATTLE_PASS_UNLOCK_FREE))
                .build();
    }

    private static TakeBattlePassRewardRsp request(
            RecordingPlayer player, BattlePassRewardTakeOption... options) throws Exception {
        player.packets.clear();
        var session =
                new GameSession(null) {
                    @Override
                    public Player getPlayer() {
                        return player;
                    }
                };
        var req =
                TakeBattlePassRewardReq.newBuilder().addAllTakeOptionList(List.of(options)).build();
        new HandlerTakeBattlePassRewardReq().handle(session, new byte[0], req.toByteArray());
        var responses =
                player.packets.stream()
                        .filter(packet ->
                                packet.getOpcode() == PacketOpcodes.TakeBattlePassRewardRsp)
                        .toList();
        assertEquals(1, responses.size());
        return TakeBattlePassRewardRsp.parseFrom(responses.getFirst().getData());
    }

    private static void withRewardData(CheckedRunnable test) throws Exception {
        var gson = new Gson();
        var rewards = GameData.getRewardDataMap();
        var items = GameData.getItemDataMap();
        var schedule = GameData.getBattlePassRewardDataMap();
        var plan =
                gson.fromJson(
                        """
                        {"indexId":1,"level":%d,"freeRewardIdList":[%d],"paidRewardIdList":[%d]}
                        """
                                .formatted(LEVEL, NORMAL_REWARD, SELECTABLE_REWARD),
                        BattlePassRewardData.class);
        var oldPlan = schedule.put(plan.getId(), plan);
        var oldNormal = rewards.put(NORMAL_REWARD, reward(gson, NORMAL_REWARD, MATERIAL));
        var oldSelectable = rewards.put(SELECTABLE_REWARD, reward(gson, SELECTABLE_REWARD, CHEST));
        var oldOption =
                rewards.put(
                        SELECTION,
                        gson.fromJson(
                                """
                                {"rewardId":%d,"rewardItemList":[{"id":%d,"count":2},{"id":%d,"count":3}]}
                                """
                                        .formatted(SELECTION, MATERIAL, SECOND_MATERIAL),
                                RewardData.class));
        var oldChest =
                items.put(
                        CHEST,
                        gson.fromJson(
                                """
                                {"id":%d,"itemType":"ITEM_MATERIAL","materialType":"MATERIAL_SELECTABLE_CHEST",
                                "itemUse":[{"useOp":"ITEM_USE_GRANT_SELECT_REWARD","useParam":["%d"]}]}
                                """
                                        .formatted(CHEST, SELECTION),
                                ItemData.class));
        var oldMaterial = items.put(MATERIAL, material(gson, MATERIAL));
        var oldSecondMaterial = items.put(SECOND_MATERIAL, material(gson, SECOND_MATERIAL));
        try {
            test.run();
        } finally {
            restore(schedule, plan.getId(), oldPlan);
            restore(rewards, NORMAL_REWARD, oldNormal);
            restore(rewards, SELECTABLE_REWARD, oldSelectable);
            restore(rewards, SELECTION, oldOption);
            restore(items, CHEST, oldChest);
            restore(items, MATERIAL, oldMaterial);
            restore(items, SECOND_MATERIAL, oldSecondMaterial);
        }
    }

    private static RewardData reward(Gson gson, int rewardId, int itemId) {
        return gson.fromJson(
                """
                {"rewardId":%d,"rewardItemList":[{"id":%d,"count":1}]}
                """
                        .formatted(rewardId, itemId),
                RewardData.class);
    }

    private static ItemData material(Gson gson, int id) {
        return gson.fromJson(
                """
                {"id":%d,"itemType":"ITEM_MATERIAL","materialType":"MATERIAL_NONE","stackLimit":20}
                """
                        .formatted(id),
                ItemData.class);
    }

    private static <T> void restore(Int2ObjectMap<T> map, int id, T previous) {
        if (previous == null) map.remove(id);
        else map.put(id, previous);
    }

    private interface CheckedRunnable {
        void run() throws Exception;
    }

    private static final class RecordingPlayer extends Player {
        final List<BasePacket> packets = new ArrayList<>();
        final RecordingInventory inventory = new RecordingInventory(this);
        final RecordingPass pass = new RecordingPass(this);

        RecordingPlayer() {
            pass.setLevel(LEVEL);
        }

        @Override
        public BattlePassManager getBattlePassManager() {
            return pass;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }

        @Override
        public void sendPacket(BasePacket packet) {
            packets.add(packet);
        }
    }

    private static final class RecordingPass extends BattlePassManager {
        int saves;

        RecordingPass(Player player) {
            super(player);
        }

        @Override
        public void save() {
            saves++;
        }
    }

    private static final class RecordingInventory extends Inventory {
        final List<List<Integer>> attempts = new ArrayList<>();
        List<Integer> lastCounts;
        boolean accepts;

        RecordingInventory(Player player) {
            super(player);
        }

        @Override
        public InventoryAddResult addItems(Collection<GameItem> items, ActionReason reason) {
            lastCounts = items.stream().map(GameItem::getCount).toList();
            attempts.add(items.stream().map(GameItem::getItemId).toList());
            if (!accepts) {
                return InventoryAddResult.rejected(items, InventoryAddResult.Status.CAPACITY_FULL);
            }
            return new InventoryAddResult(
                    items.stream()
                            .map(item ->
                                    new InventoryAddResult.Entry(
                                            item.getItemId(),
                                            item.getCount(),
                                            item.getCount(),
                                            InventoryAddResult.Status.ADDED))
                            .toList());
        }
    }
}
