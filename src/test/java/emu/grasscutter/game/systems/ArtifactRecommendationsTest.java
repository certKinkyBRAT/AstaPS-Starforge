package emu.grasscutter.game.systems;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.reliquary.ReliquarySetData;
import emu.grasscutter.net.proto.GameplayRecommendationElementReliquaryRequestOuterClass.GameplayRecommendationElementReliquaryRequest;
import emu.grasscutter.net.proto.GameplayRecommendationReliquaryRequestOuterClass.GameplayRecommendationReliquaryRequest;
import emu.grasscutter.net.proto.GameplayRecommendationSkillRequestOuterClass.GameplayRecommendationSkillRequest;
import emu.grasscutter.net.proto.GetGameplayRecommendationReqOuterClass.GetGameplayRecommendationReq;
import emu.grasscutter.net.proto.GetGameplayRecommendationRspOuterClass.GetGameplayRecommendationRsp;
import emu.grasscutter.net.proto.JAEFNNHIAPCOuterClass.JAEFNNHIAPC;
import emu.grasscutter.net.proto.PBPOECKENDBOuterClass.PBPOECKENDB;
import java.util.Map;
import org.junit.jupiter.api.Test;

final class ArtifactRecommendationsTest {
    @Test
    void batchIncludesARealSetAndMainStatsForAnOlderCharacter() throws Exception {
        int shimenawa = 15019;
        var sets = GameData.getReliquarySetDataMap();
        var previous = sets.put(shimenawa, new Gson().fromJson(
                "{\"setId\":15019,\"setNeedNum\":[2,4]}", ReliquarySetData.class));
        try {
            var request = PBPOECKENDB.newBuilder().setAvatarId(10000049).build();
            var reply = JAEFNNHIAPC.parseFrom(
                    ArtifactRecommendations.batch(request, 1).toByteArray());

            assertEquals(request.getAvatarId(), reply.getAvatarId());
            assertEquals(0, reply.getRetcode());
            var set = reply.getKKEALIACELJ().getReliquaryDataList(0);
            assertEquals(Map.of(shimenawa, 4), set.getNNFOOLCKFEFMap());
            assertEquals(1000, set.getPermillage());
            assertEquals(5, reply.getBHLMMIHDOIACount());
            var goblet = reply.getBHLMMIHDOIA(3);
            assertEquals(4, goblet.getEquipType());
            assertEquals(40, goblet.getMainPropDataList(0).getMainPropId());
            assertTrue(goblet.getIKNMJACHBGNCount() > 0);
        } finally {
            if (previous == null) sets.remove(shimenawa);
            else sets.put(shimenawa, previous);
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
        assertEquals(43, detail.getMainPropDataList(0).getMainPropId());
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
