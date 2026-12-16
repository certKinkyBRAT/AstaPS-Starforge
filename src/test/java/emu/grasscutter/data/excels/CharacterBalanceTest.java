package emu.grasscutter.data.excels;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.google.gson.Gson;
import emu.grasscutter.data.excels.avatar.AvatarData;
import emu.grasscutter.data.excels.avatar.AvatarSkillData;
import org.junit.jupiter.api.Test;

class CharacterBalanceTest {
    private final Gson gson = new Gson();

    @Test
    void playableStatsOverrideStockAndPreviouslyCustomizedResources() {
        for (String fields : new String[] {
            "\"critical\":0.05,\"chargeEfficiency\":1",
            "\"critical\":0.25,\"chargeEfficiency\":1.8,\"elementMastery\":125",
            "\"critical\":0.1,\"chargeEfficiency\":5,\"elementMastery\":200"
        }) {
            var avatar = gson.fromJson(
                    "{\"id\":10000150,\"useType\":\"AVATAR_FORMAL\",\"criticalHurt\":0.5," + fields + "}",
                    AvatarData.class);
            assertEquals(0.25f, avatar.getBaseCritical());
            assertEquals(125f, avatar.getElementMastery());
            assertEquals(2.2f, avatar.getChargeEfficiency());
            assertEquals(0.5f, avatar.getBaseCriticalHurt());
        }
    }

    @Test
    void yoimiyaUsesHerOwnBaseStatsWithoutStackingResourceEdits() {
        for (float resourceAttack : new float[] {25.136999f, 43.98975f}) {
            var avatar = gson.fromJson(
                    """
                    {"id":10000049,"useType":"AVATAR_FORMAL","attackBase":%s,
                     "critical":0.05,"criticalHurt":0.5,"elementMastery":125,"chargeEfficiency":1}
                    """.formatted(resourceAttack),
                    AvatarData.class);
            assertEquals(43.98975f, avatar.getBaseAttack(1));
            assertEquals(0.25f, avatar.getBaseCritical());
            assertEquals(1f, avatar.getBaseCriticalHurt());
            assertEquals(200f, avatar.getElementMastery());
            assertEquals(2.2f, avatar.getChargeEfficiency());
        }
    }

    @Test
    void leavesNonPlayableStatsAndOtherBurstCostsFromResources() {
        var trial = gson.fromJson(
                """
                {"id":11000011,"useType":"AVATAR_SYNC_TEST","attackBase":30,
                 "critical":0.05,"criticalHurt":0.5,"elementMastery":42,"chargeEfficiency":1.3}
                """,
                AvatarData.class);
        assertEquals(30f, trial.getBaseAttack(1));
        assertEquals(0.05f, trial.getBaseCritical());
        assertEquals(0.5f, trial.getBaseCriticalHurt());
        assertEquals(42f, trial.getElementMastery());
        assertEquals(1.3f, trial.getChargeEfficiency());
        assertEquals(60, skill(11505, 1).getCostElemVal());
        assertEquals(60, skill(11505, 60).getCostElemVal());
        assertEquals(40, skill(10495, 40).getCostElemVal());
    }

    @Test
    void yoimiyaSkillTalentExposesTunedValueToBothParameterReaders() {
        var skill = gson.fromJson(
                """
                {"proudSkillId":493213,"proudSkillGroupId":4932,
                 "paramList":[0.70597,10,18,1.70597],"addProps":[]}
                """,
                ProudSkillData.class);
        skill.onLoad();
        assertEquals(10f, skill.getParamList()[2]);
        assertEquals(10f, skill.getParamListMap().getFloat("3"));
        assertEquals(8.20597f, skill.getParamList()[3], 0.00001f);
        assertEquals(7.20597f, skill.getParamListMap().getFloat("1"), 0.00001f);
        var skillData = gson.fromJson("{\"id\":10492,\"cdTime\":18}", AvatarSkillData.class);
        assertEquals(10f, skillData.getCdTime());
    }

    @Test
    void yoimiyaBuffsHitsTwoThreeFiveAndLeavesClientKindlingAndAimedShotsNative() {
        var skill = gson.fromJson(
                """
                {"proudSkillId":493110,"proudSkillGroupId":4931,
                 "paramList":[0.6,1.2,1.5,0.8,1.8,2,2.232,0.2952,1.12336],"addProps":[]}
                """,
                ProudSkillData.class);
        skill.onLoad();
        org.junit.jupiter.api.Assertions.assertArrayEquals(
                new float[] {0.6f, 3.7f, 4f, 0.8f, 4.3f, 2f, 2.232f, 0.2952f, 1.12336f},
                skill.getParamList(), 0.00001f);
        assertEquals(0.2952f, skill.getParamListMap().getFloat("8"), 0.00001f);
    }

    @Test
    void yoimiyaBurstAddsSeventyFivePointsPerLevelToBothHitsButKeepsTiming() {
        var skill = gson.fromJson(
                """
                {"proudSkillId":493913,"proudSkillGroupId":4939,
                 "paramList":[2.703,2.5925,2,10],"addProps":[]}
                """,
                ProudSkillData.class);
        skill.onLoad();
        assertEquals(12.453f, skill.getParamList()[0], 0.00001f);
        assertEquals(12.3425f, skill.getParamListMap().getFloat("2"), 0.00001f);
        assertEquals(2f, skill.getParamList()[2]);
        assertEquals(10f, skill.getParamList()[3]);
    }

    private AvatarSkillData skill(int id, int resourceCost) {
        return gson.fromJson(
                "{\"id\":" + id + ",\"costElemVal\":" + resourceCost + "}", AvatarSkillData.class);
    }
}
