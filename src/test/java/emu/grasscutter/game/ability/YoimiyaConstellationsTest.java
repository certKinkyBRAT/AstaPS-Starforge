package emu.grasscutter.game.ability;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import emu.grasscutter.data.excels.avatar.AvatarTalentData;
import emu.grasscutter.game.props.FightProperty;
import emu.grasscutter.net.proto.AbilityInvokeArgumentOuterClass.AbilityInvokeArgument;
import emu.grasscutter.net.proto.AbilityScalarValueEntryOuterClass.AbilityScalarValueEntry;
import emu.grasscutter.utils.Utils;
import it.unimi.dsi.fastutil.ints.IntSet;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class YoimiyaConstellationsTest {
    @Test
    void syncsBurstDurationAndSignedCooldownReduction() throws Exception {
        var overrides = YoimiyaConstellations.overrides(
                "Avatar_Yoimiya_ElementalBurst_SetTag", IntSet.of(491, 494), 10f);
        var decoded = new HashMap<Integer, Float>();
        for (var invoke : YoimiyaConstellations.buildInvokes(17, 42, overrides)) {
            assertEquals(17, invoke.getEntityId());
            assertEquals(42, invoke.getHead().getInstancedAbilityId());
            assertEquals(
                    AbilityInvokeArgument.AbilityInvokeArgument_ABILITY_META_OVERRIDE_PARAM,
                    invoke.getArgumentType());
            var parameter = AbilityScalarValueEntry.parseFrom(invoke.getAbilityData());
            assertTrue(parameter.getKey().hasHash());
            decoded.put(parameter.getKey().getHash(), parameter.getFloatValue());
        }
        assertEquals(
                Map.of(Utils.abilityHash("Duration_Max"), 14f, Utils.abilityHash("CdDelta"), -2.5f),
                decoded);
    }

    @Test
    void syncsBuffsAndBothExtraArrowValuesOnlyForUnlockedConstellations() {
        var unlocked = IntSet.of(491, 492, 496);
        assertEquals(Map.of("Rate", 0.4f, "Time", 30f),
                values("Avatar_Yoimiya_Talent_KillAndAdd", unlocked));
        assertEquals(Map.of("FireUp", 0.5f, "Dura", 10f),
                values("Avatar_Yoimiya_Talent_FireUpWhenCritic", unlocked));
        assertEquals(Map.of("Chance", 1f), values("Avatar_Yoimiya_Talent_ExtraBullet", unlocked));
        assertEquals(Map.of("TalentArrowRatio", 1f),
                values("Bullet_Yoimiya_NormalAttack_Handler", unlocked));
        assertTrue(values("Avatar_Yoimiya_ElementalBurst_SetTag", IntSet.of()).isEmpty());
        assertTrue(values("Avatar_Yoimiya_Talent_ExtraBullet", IntSet.of(495)).isEmpty());
        assertTrue(values("Avatar_Yoimiya_Talent_FireUpWhenCritic", IntSet.of(491)).isEmpty());
    }

    @Test
    void ignoresBothFlatCritPropertiesForAllSixConstellations() {
        for (int talentId = 491; talentId <= 496; talentId++) {
            var talent = loadTalent(talentId);
            assertEquals(1, talent.getAddProps().length);
            assertEquals(FightProperty.FIGHT_PROP_ATTACK, talent.getAddProps()[0].getProp());
        }
        assertEquals(3, loadTalent(497).getAddProps().length);
    }

    private static Map<String, Float> values(String abilityName, IntSet unlocked) {
        return YoimiyaConstellations.overrides(abilityName, unlocked, 10f);
    }

    private static AvatarTalentData loadTalent(int talentId) {
        var talent = new Gson().fromJson(
                """
                {"talentId": %d, "addProps": [
                    {"propType": "FIGHT_PROP_CRITICAL", "value": 0.05},
                    {"propType": "FIGHT_PROP_CRITICAL_HURT", "value": 0.15},
                    {"propType": "FIGHT_PROP_ATTACK", "value": 50}
                ]}
                """.formatted(talentId),
                AvatarTalentData.class);
        talent.onLoad();
        return talent;
    }
}
