package emu.grasscutter.game.dungeons;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.binout.ScenePointEntry;
import emu.grasscutter.data.common.ItemParamData;
import emu.grasscutter.data.common.PointData;
import emu.grasscutter.data.excels.ItemData;
import emu.grasscutter.data.excels.RewardData;
import emu.grasscutter.data.excels.dungeon.DungeonEntryData;
import emu.grasscutter.data.excels.monster.MonsterData;
import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.inventory.*;
import emu.grasscutter.game.player.PlayerProgress;
import emu.grasscutter.game.props.ActionReason;
import emu.grasscutter.game.props.SceneType;
import emu.grasscutter.game.world.Position;
import emu.grasscutter.game.world.TestWorld;
import emu.grasscutter.net.proto.DungeonEntryInfoRspOuterClass.DungeonEntryInfoRsp;
import emu.grasscutter.server.packet.recv.HandlerTakeDungeonEntryFirstPassRewardReq;
import emu.grasscutter.server.packet.send.PacketDungeonEntryInfoRsp;
import emu.grasscutter.utils.JsonUtils;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
class TrounceFirstClearTest {
    @Test
    @org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable(
            named = "ASTAPS_TROUNCE_RESOURCES", matches = ".+")
    void installedFirstClearRewardsUseMaxDifficultyAndThreeDistinctMaterials() throws Exception {
        var excel = java.nio.file.Path.of(System.getenv("ASTAPS_TROUNCE_RESOURCES"), "ExcelBinOutput");
        var rewards = JsonUtils.loadToList(excel.resolve("RewardExcelConfigData.json"), RewardData.class);
        var dungeons = JsonUtils.loadToList(excel.resolve("DungeonExcelConfigData.json"),
                emu.grasscutter.data.excels.dungeon.DungeonData.class);
        var entries = JsonUtils.loadToList(excel.resolve("DungeonEntryExcelConfigData.json"),
                DungeonEntryData.class);
        int checked = 0;
        for (var row : entries) {
            if (!TrounceQuickChallenge.isListedTrounceEntry(row) || row.getFirstPassRewardId() == 0) continue;
            var reward = rewards.stream().filter(r -> r.getId() == row.getFirstPassRewardId())
                    .findFirst().orElseThrow();
            reward.onLoad();
            if (row.getId() == 1113) {
                assertEquals(456014, row.getFirstPassRewardId());
                assertEquals(List.of(113094, 113095, 113096), reward.getRewardItemList().stream()
                        .map(ItemParamData::getId).sorted().toList());
            }
            assertEquals(3, reward.getRewardItemList().size());
            assertEquals(3, reward.getRewardItemList().stream().map(ItemParamData::getId).distinct().count());
            assertTrue(reward.getRewardItemList().stream().allMatch(item -> item.getCount() == 1));
            for (int tier : row.getFirstPassDungeonIds()) {
                assertEquals(90, dungeons.stream().filter(d -> d.getId() == tier)
                        .findFirst().orElseThrow().getShowLevel());
                var progress = new PlayerProgress();
                progress.getCompletedDungeons().add(tier - 1);
                assertEquals(TrounceFirstClear.LOCKED, TrounceFirstClear.status(progress, row));
                progress.getCompletedDungeons().add(tier);
                assertEquals(TrounceFirstClear.READY, TrounceFirstClear.status(progress, row));
            }
            checked++;
        }
        assertEquals(14, checked);
    }

    @Test
    void statusRequestOnlyListsEligibleOrAlreadyClaimedEntries() throws Exception {
        var entry = entry();
        var entries = GameData.getDungeonEntryDataMap();
        entries.put(entry.getId(), entry);
        try {
            var progress = new PlayerProgress();
            assertTrue(statusFields(progress).getAllFields().isEmpty());
            progress.getCompletedDungeons().add(117);
            var ready = statusFields(progress);
            assertEquals(List.of(entry.getId()), ready.getMEPEHGFAPNOList());
            assertFalse(ready.getPJILIACLKCPCount() > 0);
            assertFalse(progress.hasClaimedTrounceEntry(entry.getId()));
            progress.recordTrounceClaim(entry.getId());
            var claimed = statusFields(progress);
            assertFalse(claimed.getMEPEHGFAPNOCount() > 0);
            assertEquals(List.of(entry.getId()), claimed.getPJILIACLKCPList());
        } finally {
            entries.remove(entry.getId());
        }
    }

    private static emu.grasscutter.net.proto.GetDungeonEntryFirstPassRewardStatusRsp._GetDungeonEntryFirstPassRewardStatusRsp statusFields(PlayerProgress progress)
            throws Exception {
        var response = emu.grasscutter.server.packet.recv.HandlerGetDungeonEntryFirstPassRewardStatusReq
                .reply(progress);
        assertEquals(27489, response.getOpcode());
        return emu.grasscutter.net.proto.GetDungeonEntryFirstPassRewardStatusRsp._GetDungeonEntryFirstPassRewardStatusRsp.parseFrom(response.getData());
    }

    @Test
    void capturedGoldenHouseClaimGrantsThreeMaterialsOnlyOnce() throws Exception {
        var request = HexFormat.of().parseHex("7a02f807");
        var entry = JsonUtils.decode("""
                {"id":1016,"sceneId":3,"dungeonEntryId":218,"type":"DUNGEON_ENTRY_TYPE_TRIAL",
                 "isShowInAdvHandbook":true,"DCIOPGEOALH":456002,"NKJIIAMEGAP":[106]}
                """, DungeonEntryData.class);
        var reward = new RewardData();
        reward.rewardId = 456002;
        var materials = List.of(113013, 113014, 113015);
        reward.rewardItemList = materials.stream().map(id -> new ItemParamData(id, 1)).toList();
        var player = new TestWorld.TestPlayer() {
            int saves;
            final List<Integer> received = new ArrayList<>();
            @Override public void save() { saves++; }
            @Override public Inventory getInventory() {
                return new Inventory(this) {
                    @Override public InventoryAddResult addItems(Collection<GameItem> items, ActionReason reason) {
                        assertEquals(ActionReason.BossDungeonFirstPassReward, reason);
                        return new InventoryAddResult(items.stream().map(item -> {
                            received.add(item.getItemId());
                            assertEquals(1, item.getCount());
                            return new InventoryAddResult.Entry(item.getItemId(), 1, 1, InventoryAddResult.Status.ADDED);
                        }).toList());
                    }
                };
            }
        };
        var oldEntry = GameData.getDungeonEntryDataMap().put(1016, entry);
        var oldReward = GameData.getRewardDataMap().put(456002, reward);
        var items = GameData.getItemDataMap();
        var oldItems = new HashMap<Integer, ItemData>();
        try {
            for (int id : materials) {
                oldItems.put(id, items.put(id, JsonUtils.decode(
                        "{id:" + id + ",itemType:'ITEM_MATERIAL'}", ItemData.class)));
            }
            var progress = player.getPlayerProgress();
            progress.getCompletedDungeons().add(105);
            assertEquals(0, HandlerTakeDungeonEntryFirstPassRewardReq.claim(player, request));
            progress.getCompletedDungeons().add(106);
            assertEquals(1, HandlerTakeDungeonEntryFirstPassRewardReq.claim(player, request));
            assertEquals(0, HandlerTakeDungeonEntryFirstPassRewardReq.claim(player, request));
            assertEquals(materials, player.received);
            assertEquals(1, player.saves);
            assertEquals(List.of(1016), statusFields(progress).getPJILIACLKCPList());
        } finally {
            GameData.getDungeonEntryDataMap().remove(1016);
            if (oldEntry != null) GameData.getDungeonEntryDataMap().put(1016, oldEntry);
            GameData.getRewardDataMap().remove(456002);
            if (oldReward != null) GameData.getRewardDataMap().put(456002, oldReward);
            oldItems.forEach((id, old) -> {
                if (old == null) items.remove(id.intValue());
                else items.put(id.intValue(), old);
            });
        }
    }

    private static DungeonEntryData entry() {
        return JsonUtils.decode("""
                {"id":990943,"sceneId":993,"dungeonEntryId":218,
                 "type":"DUNGEON_ENTRY_TYPE_TRIAL","isShowInAdvHandbook":true,
                 "DCIOPGEOALH":990944,"NKJIIAMEGAP":[113,117,121,125]}
                """, DungeonEntryData.class);
    }

    @Test
    void highestTierOfAnyRotationUnlocksOneReceipt() {
        var entry = entry();
        for (int tier : entry.getFirstPassDungeonIds()) {
            var progress = new PlayerProgress();
            progress.getCompletedDungeons().add(tier - 1);
            assertEquals(TrounceFirstClear.LOCKED, TrounceFirstClear.status(progress, entry));
            progress.getCompletedDungeons().add(tier);
            assertEquals(TrounceFirstClear.READY, TrounceFirstClear.status(progress, entry));
            progress.recordTrounceClaim(entry.getId());
            progress.getCompletedDungeons().add(125);
            assertEquals(TrounceFirstClear.TAKEN, TrounceFirstClear.status(progress, entry));
        }
    }

    @Test
    void pickerSendsPerTierProgressAndBothRewardFields() throws Exception {
        var entry = entry();
        var entries = GameData.getDungeonEntryDataMap();
        entries.put(entry.getId(), entry);
        try {
            var point = JsonUtils.decode("{id:218,dungeonIds:[112,113]}", PointData.class);
            var progress = new PlayerProgress();
            progress.getCompletedDungeons().add(113);
            for (boolean list : List.of(true, false)) {
                var packet = new PacketDungeonEntryInfoRsp(
                        Map.of(new ScenePointEntry(993, point), List.of()), 60, list, progress);
                var rsp = DungeonEntryInfoRsp.parseFrom(packet.getData());
                assertEquals(TrounceFirstClear.READY, rsp.getFirstPassRewardStatus());
                assertEquals(TrounceFirstClear.READY, rsp.getDungeonEntryPointList(0).getFirstPassRewardStatus());
                assertFalse(rsp.getDungeonEntryList(0).getIsPassed());
                assertTrue(rsp.getDungeonEntryList(1).getIsPassed());
            }
        } finally {
            entries.remove(entry.getId());
        }
    }

    @Test
    void grantRequiresAQualifyingClearAndSuccessfulInventoryAdmission() throws Exception {
        var entry = entry();
        var reward = new RewardData();
        reward.rewardId = entry.getFirstPassRewardId();
        reward.rewardItemList = List.of(new ItemParamData(990945, 1));
        var player = new TestWorld.TestPlayer() {
            boolean reject = true;
            int attempts, saves;
            @Override public void save() { saves++; }
            @Override public Inventory getInventory() {
                return new Inventory(this) {
                    @Override public InventoryAddResult addItems(Collection<GameItem> items, ActionReason reason) {
                        attempts++;
                        assertEquals(1204, reason.getValue());
                        assertEquals(990945, items.iterator().next().getItemId());
                        if (reject) return InventoryAddResult.rejected(items, InventoryAddResult.Status.CAPACITY_FULL);
                        return new InventoryAddResult(List.of(new InventoryAddResult.Entry(
                                990945, 1, 1, InventoryAddResult.Status.ADDED)));
                    }
                };
            }
        };
        var packed = new java.io.ByteArrayOutputStream();
        var ids = com.google.protobuf.CodedOutputStream.newInstance(packed);
        ids.writeUInt32NoTag(entry.getId());
        ids.writeUInt32NoTag(entry.getId());
        ids.flush();
        var wire = new java.io.ByteArrayOutputStream();
        var stream = com.google.protobuf.CodedOutputStream.newInstance(wire);
        stream.writeByteArray(15, packed.toByteArray());
        stream.writeUInt32(15, 999999);
        stream.flush();
        byte[] payload = wire.toByteArray();
        GameData.getDungeonEntryDataMap().put(entry.getId(), entry);
        GameData.getRewardDataMap().put(reward.rewardId, reward);
        GameData.getItemDataMap().put(990945,
                JsonUtils.decode("{id:990945,itemType:'ITEM_MATERIAL'}", ItemData.class));
        try {
            assertEquals(0, HandlerTakeDungeonEntryFirstPassRewardReq.claim(player, payload));
            assertEquals(0, player.attempts);
            player.getPlayerProgress().getCompletedDungeons().add(121);
            assertEquals(0, HandlerTakeDungeonEntryFirstPassRewardReq.claim(player, payload));
            assertEquals(0, player.saves);
            player.reject = false;
            assertThrows(java.io.IOException.class, () ->
                    HandlerTakeDungeonEntryFirstPassRewardReq.claim(player, Arrays.copyOf(payload, payload.length - 1)));
            assertEquals(1, HandlerTakeDungeonEntryFirstPassRewardReq.claim(player, payload));
            assertEquals(0, HandlerTakeDungeonEntryFirstPassRewardReq.claim(player, payload));
            assertEquals(2, player.attempts);
            assertEquals(1, player.saves);
        } finally {
            GameData.getDungeonEntryDataMap().remove(entry.getId());
            GameData.getRewardDataMap().remove(reward.rewardId);
            GameData.getItemDataMap().remove(990945);
        }
    }

    @Test
    void goldenHouseFirstPhaseCarriesChildeNameEvenWithoutPlacementMetadata() {
        var scene = new TestWorld.TestScene(TestWorld.create(new TestWorld.TestPlayer()),
                20034, SceneType.SCENE_DUNGEON);
        var data = JsonUtils.decode("{id:29030104,hpBase:100,affix:[]}", MonsterData.class);
        var childe = new EntityMonster(scene, data, new Position(), new Position(), 90);
        childe.setGroupId(220034001);
        childe.setConfigId(1001);
        var packet = childe.toProto();
        assertEquals("Childe", packet.getName());
        assertEquals(121, packet.getMonster().getTitleId());
        assertEquals(2012101, packet.getMonster().getSpecialNameId());
    }
}
