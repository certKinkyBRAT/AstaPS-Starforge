package emu.grasscutter.game.systems;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.avatar.AvatarSkillDepotData;
import emu.grasscutter.data.excels.reliquary.ReliquarySetData;
import emu.grasscutter.net.proto.GetGameplayRecommendationBatchRspOuterClass.GetGameplayRecommendationBatchRsp;
import emu.grasscutter.net.proto.PacketHeadOuterClass.PacketHead;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.GetGameplayRecommendationBatchReqOuterClass.GetGameplayRecommendationBatchReq;
import emu.grasscutter.net.proto.GameplayRecommendationReliquarySetRequest._GameplayRecommendationReliquarySetRequest;
import emu.grasscutter.game.inventory.Inventory;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.net.proto.GameplayRecommendationElementWeaponRequest._GameplayRecommendationElementWeaponRequest;
import emu.grasscutter.net.proto.GameplayRecommendationSkillRequestOuterClass.GameplayRecommendationSkillRequest;
import emu.grasscutter.net.proto.GameplayRecommendationWeaponRequest._GameplayRecommendationWeaponRequest;
import emu.grasscutter.net.proto.GetGameplayRecommendationReqOuterClass.GetGameplayRecommendationReq;
import emu.grasscutter.net.proto.GetGameplayRecommendationRspOuterClass.GetGameplayRecommendationRsp;
import java.util.HexFormat;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
final class TrainingGuideTest {
    @Test
    void replay73PaimonSkillBatch() throws Exception {
        byte[] wire = java.util.HexFormat.of().parseHex(
                "5a0d20033896aee2048a1e037099755a0d2003388caee2048a1e0370b16d"
                + "5a0d20033883aee2048a1e0370ad665a0d2003388faee2048a1e0370dd6f6002");
        var player = new TestPlayers.TestPlayer(TestPlayers.server(), 10);
        new ReliquarySystem(player, 73).handle(1182, wire);
        assertEquals(1, player.sent.size());
        var packet = player.sent.getFirst();
        assertEquals(73, PacketHead.parseFrom(packet.getHeader()).getClientSequenceId());
        var batch = GetGameplayRecommendationBatchRsp.parseFrom(packet.getData());
        var fields = com.google.protobuf.UnknownFieldSet.parseFrom(packet.getData());
        assertEquals(List.of(2L), fields.getField(2).getVarintList());
        assertEquals(4, fields.getField(6).getLengthDelimitedList().size());
        assertFalse(fields.hasField(9));
        assertEquals(2, batch.getSourcePage());
        assertEquals(0, batch.getReason());
        assertEquals(9093, packet.getOpcode());
        assertEquals(4, batch.getResponsesCount());
        int[] expected = {150, 140, 131, 143};
        for (int i = 0; i < expected.length; i++) {
            var rsp = batch.getResponses(i);
            assertEquals(10000000 + expected[i], rsp.getAvatarId());
            assertEquals(3, rsp.getType());
            assertEquals(expected[i] * 100 + 1, rsp.getSkillResponse().getSkillDepotId());
            assertFalse(rsp.getSkillResponse().getSkillIdListList().isEmpty());
        }
    }

    @Test
    void menuSelectionAndFlagsUse73WireFields() throws Exception {
        var hex = HexFormat.of();
        assertEquals(1182, PacketOpcodes.GetGameplayRecommendationBatchReq);
        var request = GetGameplayRecommendationBatchReq.parseFrom(hex.parseHex("28ccade20430015a0060026803"));
        assertEquals(10000076, request.getAvatarId());
        assertEquals(1, request.getRequestsCount());
        assertTrue(request.getOptionFlag());
        assertEquals(2, request.getSourcePage());
        assertEquals(3, request.getReason());
        assertEquals(9093, PacketOpcodes.GetGameplayRecommendationBatchRsp);
        var response = GetGameplayRecommendationBatchRsp.newBuilder()
                .setAvatarId(request.getAvatarId()).setReason(request.getReason())
                .setOptionFlag(request.getOptionFlag()).setSourcePage(request.getSourcePage())
                .setRetcode(1).addResponses(GetGameplayRecommendationRsp.getDefaultInstance()).build();
        assertArrayEquals(hex.parseHex("0801100232004003480160ccade204"), response.toByteArray());
    }

    @Test
    void danicaUsesHerOwnDepotSlots() {
        var depots = GameData.getAvatarSkillDepotDataMap();
        var previous = depots.put(14701, new Gson().fromJson(
                "{\"id\":14701,\"skills\":[11471,11472,0,0],\"energySkill\":11475}", AvatarSkillDepotData.class));
        try {
            assertEquals(List.of(11471, 11472, 11475), TrainingGuide.talentSlots(10000147, 14701));
        } finally {
            if (previous == null) depots.remove(14701);
            else depots.put(14701, previous);
        }
    }

    @Test
    void replayMenuOpenWithFourPartyMembersAndSelectedCharacterSet() throws Exception {
        var menu = GetGameplayRecommendationBatchReq.newBuilder().setAvatarId(10000076)
                .setReason(3).setSourcePage(3).setOptionFlag(true);
        for (int avatar : List.of(10000150, 10000140, 10000076, 10000143)) {
            menu.addRequests(GetGameplayRecommendationReq.newBuilder().setAvatarId(avatar).setType(3)
                    .setSkillRequest(GameplayRecommendationSkillRequest.newBuilder()
                            .setSkillDepotId((avatar - 10000000) * 100 + 1)));
        }
        byte[] payload = menu.addRequests(GetGameplayRecommendationReq.newBuilder().setAvatarId(10000076)
                .setType(2).setReliquarySetRequest(_GameplayRecommendationReliquarySetRequest.getDefaultInstance()))
                .build().toByteArray();
        var player = new TestPlayers.TestPlayer(TestPlayers.server(), 10);
        var sets = GameData.getReliquarySetDataMap();
        var previous = sets.put(15007, new Gson().fromJson(
                "{\"setId\":15007,\"setNeedNum\":[2,4]}", ReliquarySetData.class));
        try {
            new ReliquarySystem(player, 123).handle(PacketOpcodes.GetGameplayRecommendationBatchReq, payload);
            assertEquals(1, player.sent.size());
            var packet = player.sent.getFirst();
            assertEquals(PacketOpcodes.GetGameplayRecommendationBatchRsp, packet.getOpcode());
            assertEquals(123, PacketHead.parseFrom(packet.getHeader()).getClientSequenceId());
            var batch = GetGameplayRecommendationBatchRsp.parseFrom(packet.getData());
            assertEquals(10000076, batch.getAvatarId());
            assertEquals(3, batch.getReason());
            assertEquals(3, batch.getSourcePage());
            assertTrue(batch.getOptionFlag());
            assertEquals(5, batch.getResponsesCount());
            var ids = List.of(10000150, 10000140, 10000076, 10000143);
            for (int i = 0; i < ids.size(); i++) {
                var part = batch.getResponses(i);
                assertEquals(ids.get(i), part.getAvatarId());
                assertEquals(3, part.getType());
                assertFalse(part.getSkillResponse().getSkillIdListList().isEmpty());
            }
            var last = batch.getResponses(4);
            assertEquals(10000076, last.getAvatarId());
            assertEquals(2, last.getType());
            assertEquals(4, last.getReliquarySetResponse().getReliquaryDataList(0)
                    .getEMDMGGHCPPHOrThrow(15007));
        } finally {
            if (previous == null) sets.remove(15007);
            else sets.put(15007, previous);
        }
    }

    @Test
    void yoimiyaRankAndOwnershipSurviveWire() throws Exception {
        var player = new Player() {
            final Inventory inventory = new Inventory(this) {
                @Override public int getItemCountById(int id) { return id == 15509 ? 1 : 0; }
            };
            @Override public Inventory getInventory() { return inventory; }
        };
        var req = GetGameplayRecommendationReq.newBuilder().setAvatarId(10000049).setType(3)
                .setWeaponRequest(_GameplayRecommendationWeaponRequest.getDefaultInstance()).build();
        var reply = GetGameplayRecommendationRsp.parseFrom(
                TrainingGuide.gameplay(req, 1, player).toByteArray());
        assertEquals(3, reply.getType());
        assertEquals(req.getAvatarId(), reply.getAvatarId());
        var list = reply.getWeaponResponse().getWeaponListList();
        assertEquals(15509, list.get(0).getUseWeaponId());
        assertEquals(15508, list.get(1).getUseWeaponId());
        assertEquals(3, list.get(0).getUsageRateValue());
        assertEquals(2, list.get(1).getUsageRateValue());
        assertEquals(1, list.get(0).getSourceValue());
        assertEquals(0, list.get(1).getSourceValue());
        assertEquals(2, list.get(2).getUsageRateValue());
        assertEquals(1, list.getLast().getUsageRateValue());
    }

    @Test
    void travelersUseRequestedElementAndDepot() {
        var req = GetGameplayRecommendationReq.newBuilder().setAvatarId(10000007)
                .setElementWeaponRequest(_GameplayRecommendationElementWeaponRequest.newBuilder()
                        .setElementType(7));
        var weapon = TrainingGuide.gameplay(req.build(), 4, new Player()).getElementWeaponResponse();
        assertEquals(7, weapon.getElementType());
        assertEquals(11503, weapon.getWeaponList(0).getUseWeaponId());
        req.setSkillRequest(GameplayRecommendationSkillRequest.newBuilder().setSkillDepotId(704));
        var talents = TrainingGuide.gameplay(req.build(), 4, null).getSkillResponse();
        assertEquals(704, talents.getSkillDepotId());
        assertEquals(List.of(10067, 10068, 100553), talents.getSkillIdListList());
        assertNull(TrainingGuide.find(10000007, 7, 504));
        assertNull(TrainingGuide.find(999, 0, 0));
    }

    @Test
    void includeAllThreeTalentsForChascaAndFaruzanInPriorityOrder() {
        assertEquals(List.of(11042,11045,11041), TrainingGuide.find(10000104,0,10401).rankedTalents());
        assertEquals(List.of(10765,10762,10761), TrainingGuide.find(10000076,0,7601).rankedTalents());
    }

    @Test
    void overrideMustMatchTheAvatarAndTalentSlots() {
        var base = TrainingGuide.find(10000104, 0, 10401);
        var custom = new TrainingGuide.Profile(base.avatarId(), base.elementType(), base.skillDepotId(),
                List.of(11042), List.of(List.of(15401, 15403)), base.talents());
        assertTrue(TrainingGuide.compatible(base, custom));
        assertFalse(TrainingGuide.compatible(TrainingGuide.find(10000076, 0, 7601), custom));
        assertFalse(TrainingGuide.compatible(base, new TrainingGuide.Profile(base.avatarId(),
                base.elementType(), base.skillDepotId(), List.of(10765), custom.weapons(), base.talents())));
    }

    @Test
    void coversBothTravelersAndRecentCharacters() {
        for (int element : List.of(1,2,3,4,5,7,8)) {
            for (int traveler : List.of(10000005, 10000007)) {
                assertFalse(TrainingGuide.find(traveler, element, 0).weapons().isEmpty());
            }
        }
        assertEquals(List.of(11475, 11472, 11471), TrainingGuide.find(10000147, 0, 0).rankedTalents());
        assertEquals(List.of(15517), TrainingGuide.find(10000149, 0, 0).weapons().getFirst());
        assertEquals(List.of(11502, 11505), TrainingGuide.find(10000150, 0, 0).skills());
        assertEquals(List.of(14524), TrainingGuide.find(10000140, 0, 0).weapons().getFirst());
    }
}
