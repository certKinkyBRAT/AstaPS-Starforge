package emu.grasscutter.game.systems;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.reliquary.ReliquaryMainPropData;
import emu.grasscutter.data.excels.reliquary.ReliquarySetData;
import emu.grasscutter.net.proto.GameplayRecommendationElementReliquaryRequestOuterClass.GameplayRecommendationElementReliquaryRequest;
import emu.grasscutter.net.proto.GameplayRecommendationReliquaryRequestOuterClass.GameplayRecommendationReliquaryRequest;
import emu.grasscutter.net.proto.GameplayRecommendationReliquarySetRequest._GameplayRecommendationReliquarySetRequest;
import emu.grasscutter.net.proto.GameplayRecommendationSkillRequestOuterClass.GameplayRecommendationSkillRequest;
import emu.grasscutter.net.proto.GetGameplayRecommendationReqOuterClass.GetGameplayRecommendationReq;
import emu.grasscutter.net.proto.GetGameplayRecommendationRspOuterClass.GetGameplayRecommendationRsp;
import emu.grasscutter.net.proto.GetReliquaryRecommendationRspOuterClass.GetReliquaryRecommendationRsp;
import emu.grasscutter.net.proto.GetReliquaryRecommendationReqOuterClass.GetReliquaryRecommendationReq;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

final class ArtifactRecommendationsTest {
    private ReliquaryMainPropData previousPyro;
    private ReliquaryMainPropData previousDendro;

    @BeforeEach
    void installGobletStats() {
        var stats = GameData.getReliquaryMainPropDataMap();
        previousPyro = stats.put(15008, mainProp(15008, "FIGHT_PROP_FIRE_ADD_HURT"));
        previousDendro = stats.put(15014, mainProp(15014, "FIGHT_PROP_GRASS_ADD_HURT"));
    }

    @AfterEach
    void restoreGobletStats() {
        var stats = GameData.getReliquaryMainPropDataMap();
        if (previousPyro == null) stats.remove(15008);
        else stats.put(15008, previousPyro);
        if (previousDendro == null) stats.remove(15014);
        else stats.put(15014, previousDendro);
    }

    private static ReliquaryMainPropData mainProp(int id, String type) {
        return new Gson().fromJson(
                """
                {"id":%d,"propDepotId":5000,"propType":"%s","weight":200}
                """.formatted(id, type),
                ReliquaryMainPropData.class);
    }
    @Test
    void batchIncludesARealSetAndMainStatsForAnOlderCharacter() throws Exception {
        int shimenawa = 15019;
        var sets = GameData.getReliquarySetDataMap();
        var previous = sets.put(shimenawa, new Gson().fromJson(
                "{\"setId\":15019,\"setNeedNum\":[2,4]}", ReliquarySetData.class));
        try {
            var request = GetReliquaryRecommendationReq.newBuilder().setAvatarId(10000049).build();
            var reply = GetReliquaryRecommendationRsp.parseFrom(
                    ArtifactRecommendations.batch(request, 1).toByteArray());

            assertEquals(request.getAvatarId(), reply.getAvatarId());
            assertEquals(0, reply.getRetcode());
            var set = reply.getReliquarySet().getReliquaryDataList(0);
            assertEquals(Map.of(shimenawa, 4), set.getEMDMGGHCPPHMap());
            assertEquals(List.of(6, 40, 20), set.getCLHDKJDOKKOList());
            assertEquals(List.of(20, 22, 6, 28, 23), set.getPHMHEEDPKEPList());
            assertEquals(1000, set.getPermillage());
            assertEquals(5, reply.getReliquaryListCount());
            var goblet = reply.getReliquaryList(3);
            assertEquals(4, goblet.getEquipType());
            assertEquals(15008, goblet.getMainPropDataList(0).getMainPropId());
            var minor = goblet.getILGHFHIGLGO(0);
            assertEquals(20, minor.getPGLKBCEHBBA());
            assertTrue(minor.getPLODDNPCDBK() > 0);
        } finally {
            if (previous == null) sets.remove(shimenawa);
            else sets.put(shimenawa, previous);
        }
    }

    @Test
    void quickConfigurationUsesCharacterStatsEvenForTwoAnemoCharacters() throws Exception {
        var sets = GameData.getReliquarySetDataMap();
        var previous = new java.util.HashMap<Integer, ReliquarySetData>();
        try {
            for (int id : List.of(15002, 15027)) {
                previous.put(id, sets.put(id, new Gson().fromJson(
                        "{\"setId\":%d,\"setNeedNum\":[2,4]}".formatted(id), ReliquarySetData.class)));
            }
            for (int id : List.of(10000047, 10000075)) {
                boolean kazuha = id == 10000047;
                var request = GetGameplayRecommendationReq.newBuilder()
                        .setAvatarId(id)
                        .setReliquarySetRequest(_GameplayRecommendationReliquarySetRequest.getDefaultInstance())
                        .build();
                var reply = GetGameplayRecommendationRsp.parseFrom(
                        ArtifactRecommendations.gameplay(request, 7).toByteArray());
                assertEquals(id, reply.getAvatarId());
                var set = reply.getReliquarySetResponse().getReliquaryDataList(0);
                assertEquals(Map.of(kazuha ? 15002 : 15027, 4), set.getEMDMGGHCPPHMap());
                assertEquals(kazuha ? List.of(28) : List.of(6, 44, 20), set.getCLHDKJDOKKOList());
                assertEquals(kazuha ? List.of(23, 28, 20, 22) : List.of(20, 22, 6),
                        set.getPHMHEEDPKEPList());
                var stats = kazuha ? List.of(28, 28, 28) : List.of(6, 44, 20);
                for (int slot = 3; slot <= 5; slot++) {
                    assertEquals(Map.of(stats.get(slot - 3), 1000),
                            set.getDOLAENLOPFMOrThrow(slot).getMKMMKOKBLMMMap());
                }
            }
        } finally {
            previous.forEach((id, value) -> {
                if (value == null) sets.remove(id.intValue());
                else sets.put(id.intValue(), value);
            });
        }
    }

    @Test
    void explicitTravelerElementOverridesCurrentElement() throws Exception {
        var request = GetGameplayRecommendationReq.newBuilder()
                .setAvatarId(10000005)
                .setType(3)
                .setElementReliquaryRequest(GameplayRecommendationElementReliquaryRequest.newBuilder()
                        .setElementType(3)
                        .setEquipType(4))
                .build();
        var response = GetGameplayRecommendationRsp.parseFrom(
                ArtifactRecommendations.gameplay(request, 1).toByteArray());

        assertEquals(request.getAvatarId(), response.getAvatarId());
        assertEquals(request.getType(), response.getType());
        var detail = response.getElementReliquaryResponse();
        assertEquals(3, detail.getElementType());
        assertEquals(15014, detail.getMainPropDataList(0).getMainPropId());
    }

    @Test
    void unknownProfilesReturnAnEmptyArtifactReplyAndOtherRequestsKeepTheirHandler() {
        var request = GetGameplayRecommendationReq.newBuilder()
                .setAvatarId(1)
                .setReliquaryRequest(GameplayRecommendationReliquaryRequest.newBuilder().setEquipType(4))
                .build();
        var response = ArtifactRecommendations.gameplay(request, 0);

        assertTrue(response.hasReliquaryResponse());
        assertEquals(4, response.getReliquaryResponse().getEquipType());
        assertEquals(0, response.getReliquaryResponse().getMainPropDataListCount());
        assertNull(ArtifactRecommendations.gameplay(
                request.toBuilder().setSkillRequest(GameplayRecommendationSkillRequest.getDefaultInstance())
                        .build(),
                0));
    }
}
