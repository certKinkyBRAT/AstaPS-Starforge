package emu.grasscutter.game.tower;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.common.ItemParamData;
import emu.grasscutter.data.excels.ItemData;
import emu.grasscutter.data.excels.RewardData;
import emu.grasscutter.data.excels.tower.*;
import emu.grasscutter.game.dungeons.TowerDungeonSettleListener;
import emu.grasscutter.game.inventory.*;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.ActionReason;
import emu.grasscutter.server.game.GameServer;
import java.util.*;
import org.junit.jupiter.api.*;
import sun.misc.Unsafe;

/**
 * Exercises the real star-claim, chamber-settlement loot, and skipped-floor loot paths. Reward ids
 * follow group 15's floor-9 row; synthetic item counts distinguish the selected ids. Server and
 * inventory doubles prevent network, database, and account mutations.
 */
final class TowerRewardClaimsTest {
    private final Map<Integer, TowerFloorData> oldFloors = new HashMap<>();
    private final Map<Integer, TowerLevelData> oldLevels = new HashMap<>();
    private final Map<Integer, RewardData> oldRewards = new HashMap<>();
    private final Map<Integer, TowerRewardData> oldGroupRows = new HashMap<>();
    private ItemData oldPrimogem;
    private final Map<Integer, ItemData> oldMaterials = new HashMap<>();
    private TestPlayer player;
    private TestTower manager;
    private TowerLevelRecord record;

    @BeforeEach
    void setup() throws Exception {
        oldPrimogem =
                GameData.getItemDataMap()
                        .put(
                                201,
                                json("{\"id\":201,\"itemType\":\"ITEM_VIRTUAL\"}", ItemData.class));
        for (int id : List.of(105005, 105006)) {
            oldMaterials.put(id, GameData.getItemDataMap().put(id,
                    json("{\"id\":" + id + ",\"itemType\":\"ITEM_MATERIAL\"}", ItemData.class)));
        }
        oldFloors.putAll(GameData.getTowerFloorDataMap());
        oldLevels.putAll(GameData.getTowerLevelDataMap());
        oldRewards.putAll(GameData.getRewardDataMap());
        oldGroupRows.putAll(GameData.getTowerRewardDataMap());
        GameData.getTowerFloorDataMap().clear();
        GameData.getTowerLevelDataMap().clear();
        GameData.getRewardDataMap().clear();
        // The rotation table must contain only this test's row; a real pack also carries group 4,
        // which would make the absent-group fallback check select authored rewards instead.
        GameData.getTowerRewardDataMap().clear();
        GameData.getTowerFloorDataMap()
                .put(
                        1044,
                        json(
                                "{\"floorId\":1044,\"floorIndex\":9,\"levelGroupId\":44,"
                                    + "\"rewardIdThreeStars\":610009,\"rewardIdSixStars\":610031,"
                                    + "\"rewardIdNineStars\":610049}",
                                TowerFloorData.class));
        for (int i = 1; i <= 3; i++) {
            GameData.getTowerLevelDataMap()
                    .put(
                            129 + i,
                            json(
                                    "{\"levelId\":"
                                            + (129 + i)
                                            + ",\"levelIndex\":"
                                            + i
                                            + ",\"levelGroupId\":44,\"firstPassRewardId\":621026}",
                                    TowerLevelData.class));
        }
        for (int id :
                List.of(610009, 610031, 610049, 610029, 610053, 621026, 626301, 626302, 626303)) {
            var reward = new RewardData();
            reward.rewardId = id;
            reward.rewardItemList =
                    List.of(
                            new ItemParamData(
                                    201,
                                    id == 610029 || id == 610053
                                            ? 100
                                            : id >= 626301 ? id - 626300 : 50));
            GameData.getRewardDataMap().put(id, reward);
        }
        loadRotationRewards();
        player = allocate(TestPlayer.class);
        player.inventory = allocate(RecordingInventory.class);
        player.inventory.grants = new ArrayList<>();
        player.inventory.allowGrant = true;
        player.server = allocate(GameServer.class);
        player.tower = allocate(TestSystem.class);
        var towerField = GameServer.class.getDeclaredField("towerSystem");
        towerField.setAccessible(true);
        towerField.set(player.server, player.tower);
        player.tower.schedule =
                json("{\"scheduleId\":124,\"rewardGroup\":15}", TowerScheduleData.class);
        manager = new TestTower(player);
        record = new TowerLevelRecord(1044);
        manager.records = new HashMap<>(Map.of(1044, record));
    }

    private void loadRotationRewards() {
        var row =
                json(
                        "{\"rewardGroup\":15,\"floor\":9,\"rewardId3Stars\":610009,"
                                + "\"rewardId6Stars\":610029,\"rewardId9Stars\":610053,"
                                + "\"rewardIdRoom\":[626301,626302,626303]}",
                        TowerRewardData.class);
        GameData.getTowerRewardDataMap().put(row.getId(), row);
    }

    @AfterEach
    void restore() {
        GameData.getTowerRewardDataMap().clear();
        GameData.getTowerRewardDataMap().putAll(oldGroupRows);
        oldGroupRows.clear();
        oldMaterials.forEach((id, item) -> {
            if (item == null) GameData.getItemDataMap().remove(id.intValue());
            else GameData.getItemDataMap().put(id.intValue(), item);
        });
        if (oldPrimogem == null) GameData.getItemDataMap().remove(201);
        else GameData.getItemDataMap().put(201, oldPrimogem);
        GameData.getTowerFloorDataMap().clear();
        GameData.getTowerFloorDataMap().putAll(oldFloors);
        GameData.getTowerLevelDataMap().clear();
        GameData.getTowerLevelDataMap().putAll(oldLevels);
        GameData.getRewardDataMap().clear();
        GameData.getRewardDataMap().putAll(oldRewards);
    }

    @Test
    void starClaimPaysRotationRewardsAndDoesNotPayTwice() {
        record.setLevelStars(130, 3).setLevelStars(131, 3).setLevelStars(132, 3);
        assertTrue(manager.claimFloorStarReward(1044));
        assertEquals(2000, player.inventory.total());
        assertEquals(9, record.getFloorStarRewardProgress());
        assertEquals(ActionReason.TowerFloorStarReward, player.inventory.reason);
        assertFalse(manager.claimFloorStarReward(1044));
        assertEquals(2000, player.inventory.total());
        assertEquals(1, player.saves);
    }

    @Test
    void fixedPrimogemsAndTripledMora() {
        var oldMora =
                GameData.getItemDataMap()
                        .put(
                                202,
                                json("{\"id\":202,\"itemType\":\"ITEM_VIRTUAL\"}", ItemData.class));
        try {
            GameData.getRewardDataMap().get(610009).rewardItemList =
                    List.of(new ItemParamData(201, 50), new ItemParamData(202, 15_000));
            record.setLevelStars(130, 3);
            assertTrue(manager.claimFloorStarReward(1044));
            for (var item : player.inventory.grants) {
                assertEquals(item.getItemId() == 201 ? 500 : 45_000, item.getCount());
            }
            assertEquals(2, player.inventory.grants.size());
        } finally {
            if (oldMora == null) GameData.getItemDataMap().remove(202);
            else GameData.getItemDataMap().put(202, oldMora);
        }
    }

    @Test
    void inventoryRefusalLeavesEarnedTiersClaimable() {
        record.setLevelStars(130, 3).setLevelStars(131, 3).setLevelStars(132, 3);
        player.inventory.allowGrant = false;
        assertFalse(manager.claimFloorStarReward(1044));
        assertEquals(0, player.inventory.total());
        assertEquals(0, record.getFloorStarRewardProgress());
        assertEquals(0, player.saves);

        player.inventory.allowGrant = true;
        assertTrue(manager.claimFloorStarReward(1044));
        assertEquals(2000, player.inventory.total());
        assertEquals(9, record.getFloorStarRewardProgress());
        assertFalse(manager.claimFloorStarReward(1044));
    }

    @Test
    void earlyClaimOnlyPaysNewlyEarnedTiers() {
        record.setLevelStars(130, 3);
        assertTrue(manager.claimFloorStarReward(1044));
        assertEquals(500, player.inventory.total());
        record.setLevelStars(131, 3);
        assertTrue(manager.claimFloorStarReward(1044));
        assertEquals(1000, player.inventory.total());
        assertEquals(6, record.getFloorStarRewardProgress());
    }

    @Test
    void absentGroupFallsBackToFloorRewards() {
        player.tower.schedule = json("{\"rewardGroup\":4}", TowerScheduleData.class);
        record.setLevelStars(130, 3).setLevelStars(131, 3).setLevelStars(132, 3);
        assertTrue(manager.claimFloorStarReward(1044));
        assertEquals(2000, player.inventory.total());
    }

    @Test
    void missingSelectedRewardStopsBeforeConsumingItsTier() {
        GameData.getRewardDataMap().remove(610029);
        record.setLevelStars(130, 3).setLevelStars(131, 3).setLevelStars(132, 3);
        assertTrue(manager.claimFloorStarReward(1044));
        assertEquals(3, record.getFloorStarRewardProgress());
        assertEquals(500, player.inventory.total());
    }

    @Test
    void chamberSettlementUsesRotationRoomAndRetainsRepeatGuard() throws Exception {
        var method =
                TowerDungeonSettleListener.class.getDeclaredMethod(
                        "grantFirstPassRewards", TowerManager.class, int.class);
        method.setAccessible(true);
        var items = (List<?>) method.invoke(null, manager, 131);
        assertEquals(1, items.size());
        assertEquals(6, player.inventory.total());
        assertEquals(ActionReason.TowerFirstPassReward, player.inventory.reason);
        record.setLevelStars(131, 0);
        assertTrue(((List<?>) method.invoke(null, manager, 131)).isEmpty());
        assertEquals(6, player.inventory.total());
    }

    @Test
    void refusedChamberTreasureCanBeCollectedOnReplay() throws Exception {
        var method =
                TowerDungeonSettleListener.class.getDeclaredMethod(
                        "grantFirstPassRewards", TowerManager.class, int.class);
        method.setAccessible(true);
        player.inventory.allowGrant = false;
        assertTrue(((List<?>) method.invoke(null, manager, 131)).isEmpty());
        record.setLevelStars(131, 3);
        player.inventory.allowGrant = true;
        method.invoke(null, manager, 131);
        method.invoke(null, manager, 131);
        assertEquals(6, player.inventory.total());
    }

    @Test
    void finalChamberExcludesStarMaterialsAndRetriesOnlyOnce() throws Exception {
        var method = TowerDungeonSettleListener.class.getDeclaredMethod(
                "grantFirstPassRewards", TowerManager.class, int.class);
        method.setAccessible(true);
        GameData.getRewardDataMap().get(626303).rewardItemList = List.of(
                new ItemParamData(201, 3), new ItemParamData(117003, 1),
                new ItemParamData(117031, 1));
        player.inventory.allowGrant = false;
        method.invoke(null, manager, 132);
        record.setLevelStars(132, 0);
        assertTrue(record.isChamberRewardPending(132));
        assertEquals(0, player.inventory.total());

        player.inventory.allowGrant = true;
        method.invoke(null, manager, 132);
        assertFalse(record.isChamberRewardPending(132));
        assertTrue(((List<?>) method.invoke(null, manager, 132)).isEmpty());
        assertEquals(Map.of(201, 9),
                player.inventory.grants.stream().collect(java.util.stream.Collectors.toMap(
                        GameItem::getItemId, GameItem::getCount)));
    }

    @Test
    void reliquariesAreRemovedFromStarAndSkipRewards() throws Exception {
        for (int id : List.of(610009, 626301)) {
            GameData.getRewardDataMap().get(id).rewardItemList = List.of(
                    new ItemParamData(201, 1), new ItemParamData(117001, 1),
                    new ItemParamData(117030, 1));
        }
        record.setLevelStars(130, 3);
        assertTrue(manager.claimFloorStarReward(1044));
        assertEquals(500, player.inventory.total());
        assertEquals(Map.of(201, 6), skippedFloorLoot());
    }

    @Test
    void onlyNineStarsOnTheLastTwoFloorsGiveMaterials() {
        for (int floor = 9; floor <= 12; floor++) {
            var totals = new HashMap<Integer, Integer>();
            TowerRewards.addStarTier(totals, floor, 3);
            TowerRewards.addStarTier(totals, floor, 6);
            assertEquals(Map.of(201, 1000), totals);
            TowerRewards.addStarTier(totals, floor, 9);
            assertEquals(floor >= 11 ? Map.of(201, 2000, 105005, 1, 105006, 2)
                    : Map.of(201, 2000), totals);
        }
    }

    private Map<Integer, Integer> skippedFloorLoot() throws Exception {
        var method =
                TowerManager.class.getDeclaredMethod("mergeFirstPassRewards", int.class, Map.class);
        method.setAccessible(true);
        Map<Integer, Integer> grants = new HashMap<>();
        method.invoke(manager, 1044, grants);
        return grants;
    }

    private static <T> T json(String value, Class<T> type) {
        return new Gson().fromJson(value, type);
    }

    private static <T> T allocate(Class<T> type) throws Exception {
        var field = Unsafe.class.getDeclaredField("theUnsafe");
        field.setAccessible(true);
        return type.cast(((Unsafe) field.get(null)).allocateInstance(type));
    }

    private static final class TestTower extends TowerManager {
        Map<Integer, TowerLevelRecord> records;

        TestTower(Player player) {
            super(player);
        }

        @Override
        public Map<Integer, TowerLevelRecord> getRecordMap() {
            return records;
        }

        @Override
        public int getCurrentFloorId() {
            return 1044;
        }
    }

    private static final class TestPlayer extends Player {
        RecordingInventory inventory;
        GameServer server;
        TestSystem tower;
        int saves;

        @Override
        public Inventory getInventory() {
            return inventory;
        }

        @Override
        public GameServer getServer() {
            return server;
        }

        @Override
        public void save() {
            saves++;
        }
    }

    private static final class TestSystem extends TowerSystem {
        TowerScheduleData schedule;

        TestSystem() {
            super(null);
        }

        @Override
        public TowerScheduleData getCurrentTowerScheduleData() {
            return schedule;
        }
    }

    private static final class RecordingInventory extends Inventory {
        List<GameItem> grants;
        ActionReason reason;
        boolean allowGrant;

        RecordingInventory() {
            super(null);
        }

        @Override
        public InventoryAddResult addItems(Collection<GameItem> items, ActionReason reason) {
            this.reason = reason;
            if (!allowGrant) {
                return InventoryAddResult.rejected(items, InventoryAddResult.Status.CAPACITY_FULL);
            }
            grants.addAll(items);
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

        int total() {
            return grants.stream().mapToInt(GameItem::getCount).sum();
        }
    }
}
