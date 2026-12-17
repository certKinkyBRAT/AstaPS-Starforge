package emu.grasscutter.game.avatar;

import static emu.grasscutter.game.props.FightProperty.*;
import static org.junit.jupiter.api.Assertions.assertEquals;

import com.google.gson.Gson;
import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.avatar.AvatarData;
import emu.grasscutter.data.excels.avatar.AvatarData.BonusScaling;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

@ExtendWith(ServerResourceFixture.class)
@ResourceLock("GameData")
class CharacterBonusesTest {
    private static Avatar avatar(int id, String useType) {
        var data = new Gson().fromJson("""
                {"id":%d, "useType":"%s", "name":"Test", "attackBase":30,
                 "attackGrowthCurve":[1,2], "critical":0.05, "criticalHurt":0.5,
                 "hpBase":1000, "hpGrowthCurve":[1,2], "defenseBase":40, "defenseGrowthCurve":[1,2],
                 "elementMastery":42, "skillDepot":{"skills":[], "talents":[], "elementType":"None"}}
                """.formatted(id, useType), AvatarData.class);
        // Travelers look up their initial skill depot directly in GameData.
        if (id != 10000005 && id != 10000007) return new Avatar(data);
        int depotId = id == 10000005 ? 501 : 701;
        var depots = GameData.getAvatarSkillDepotDataMap();
        var previous = depots.put(depotId, data.getSkillDepot());
        try {
            return new Avatar(data);
        } finally {
            if (previous == null) depots.remove(depotId);
            else depots.put(depotId, previous);
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {
        10000002, 10000005, 10000007, 10000032, 10000033, 10000066, 10000096,
        10000108, 10000114, 10000123, 10000128, 10000901
    })
    void standardAttack(int id) {
        checkBonuses(id, BonusScaling.ATK);
    }

    @ParameterizedTest
    @ValueSource(ints = {10000034, 10000038, 10000044, 10000055, 10000057, 10000064,
            10000094, 10000100, 10000103})
    void defense(int id) {
        checkBonuses(id, BonusScaling.DEF);
    }

    @ParameterizedTest
    @ValueSource(ints = {
        10000043, 10000047, 10000053, 10000058, 10000069, 10000071, 10000073, 10000078,
        10000081, 10000097, 10000107, 10000109, 10000113
    })
    void masteryIncludesTheUniversalBonus(int id) {
        checkBonuses(id, BonusScaling.EM);
    }

    @ParameterizedTest
    @ValueSource(ints = {
        10000014, 10000030, 10000039, 10000046, 10000050, 10000054, 10000060, 10000061,
        10000065, 10000068, 10000070, 10000072, 10000074, 10000077, 10000079, 10000080,
        10000082, 10000087, 10000089, 10000090, 10000095, 10000102, 10000115, 10000902
    })
    void health(int id) {
        checkBonuses(id, BonusScaling.HP);
    }

    private static void checkBonuses(int id, BonusScaling expected) {
        var avatar = avatar(id, "AVATAR_FORMAL");
        boolean atk = expected == BonusScaling.ATK;
        boolean def = expected == BonusScaling.DEF;
        boolean hp = expected == BonusScaling.HP;
        assertEquals(atk ? 330f : 130f, avatar.getFightProperty(FIGHT_PROP_BASE_ATTACK));
        avatar.setLevel(2);
        for (int rank = 0; rank <= 6; rank++) {
            avatar.setPromoteLevel(rank);
            avatar.recalcStats();
            avatar.recalcStats();
            assertEquals(atk ? 360f : 160f, avatar.getFightProperty(FIGHT_PROP_BASE_ATTACK));
            assertEquals(atk ? 360f + 100f * rank : 160f + 25f * rank,
                    avatar.getFightProperty(FIGHT_PROP_CUR_ATTACK));
            assertEquals(def ? 580f : 80f, avatar.getFightProperty(FIGHT_PROP_BASE_DEFENSE));
            assertEquals(def ? 580f + 150f * rank : 80f, avatar.getFightProperty(FIGHT_PROP_CUR_DEFENSE));
            assertEquals(hp ? 27_000f : 2_000f, avatar.getFightProperty(FIGHT_PROP_BASE_HP));
            assertEquals(hp ? 27_000f + 5_000f * rank : 2_000f, avatar.getFightProperty(FIGHT_PROP_MAX_HP));
            assertEquals(0.45f, avatar.getFightProperty(FIGHT_PROP_CRITICAL), 0.00001f);
            assertEquals(1.30f + 0.25f * rank, avatar.getFightProperty(FIGHT_PROP_CRITICAL_HURT), 0.00001f);
            assertEquals(expected == BonusScaling.EM ? 425f + 100f * rank : 175f + 25f * rank,
                    avatar.getFightProperty(FIGHT_PROP_ELEMENT_MASTERY));
            assertEquals(2.2f, avatar.getFightProperty(FIGHT_PROP_CHARGE_EFFICIENCY));
        }
    }

    @ParameterizedTest
    @CsvSource({
        "10000116,ATK", "10000120,ATK", "10000124,ATK", "10000133,ATK", "10000137,ATK",
        "10000147,ATK", "10000148,ATK", "10000149,ATK", "10000903,ATK", "10000126,DEF",
        "10000130,DEF", "10000121,EM", "10000127,EM", "10000136,EM", "10000140,HP"
    })
    void halfBonusesPreserveNativeStatsAndFractionalAscensions(int id, BonusScaling expected) {
        var avatar = avatar(id, "AVATAR_FORMAL");
        boolean atk = expected == BonusScaling.ATK;
        boolean def = expected == BonusScaling.DEF;
        boolean hp = expected == BonusScaling.HP;
        avatar.setLevel(2);
        for (int rank = 0; rank <= 6; rank++) {
            avatar.setPromoteLevel(rank);
            avatar.recalcStats();
            avatar.recalcStats();
            assertEquals(atk ? 210f : 110f, avatar.getFightProperty(FIGHT_PROP_BASE_ATTACK));
            assertEquals(atk ? 210f + 50f * rank : 110f + 12.5f * rank,
                    avatar.getFightProperty(FIGHT_PROP_CUR_ATTACK));
            assertEquals(def ? 330f : 80f, avatar.getFightProperty(FIGHT_PROP_BASE_DEFENSE));
            assertEquals(def ? 330f + 75f * rank : 80f, avatar.getFightProperty(FIGHT_PROP_CUR_DEFENSE));
            assertEquals(hp ? 14_500f : 2_000f, avatar.getFightProperty(FIGHT_PROP_BASE_HP));
            assertEquals(hp ? 14_500f + 2_500f * rank : 2_000f, avatar.getFightProperty(FIGHT_PROP_MAX_HP));
            assertEquals(0.35f, avatar.getFightProperty(FIGHT_PROP_CRITICAL), 0.00001f);
            assertEquals(0.90f + 0.125f * rank, avatar.getFightProperty(FIGHT_PROP_CRITICAL_HURT), 0.00001f);
            assertEquals(expected == BonusScaling.EM ? 275f + 50f * rank : 150f + 12.5f * rank,
                    avatar.getFightProperty(FIGHT_PROP_ELEMENT_MASTERY));
            assertEquals(2.2f, avatar.getFightProperty(FIGHT_PROP_CHARGE_EFFICIENCY));
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {10000119, 10000122, 10000125, 10000143, 10000150, 10000904})
    void excludesLaumaNeferColumbinaVesnaAndOdetteAtEveryRank(int id) {
        var avatar = avatar(id, "AVATAR_FORMAL");
        assertEquals(BonusScaling.NONE, avatar.getAvatarData().getBonusScaling());
        for (int rank = 0; rank <= 6; rank++) {
            avatar.setPromoteLevel(rank);
            avatar.recalcStats();
            assertEquals(30f, avatar.getFightProperty(FIGHT_PROP_CUR_ATTACK));
            assertEquals(40f, avatar.getFightProperty(FIGHT_PROP_CUR_DEFENSE));
            assertEquals(1000f, avatar.getFightProperty(FIGHT_PROP_MAX_HP));
            assertEquals(0.25f, avatar.getFightProperty(FIGHT_PROP_CRITICAL));
            assertEquals(0.5f, avatar.getFightProperty(FIGHT_PROP_CRITICAL_HURT));
            assertEquals(125f, avatar.getFightProperty(FIGHT_PROP_ELEMENT_MASTERY));
            assertEquals(2.2f, avatar.getFightProperty(FIGHT_PROP_CHARGE_EFFICIENCY));
        }
    }

    @Test
    void keepsYoimiyasOwnBonuses() {
        var avatar = avatar(10000049, "AVATAR_FORMAL");
        avatar.setPromoteLevel(6);
        avatar.recalcStats();
        assertEquals(43.98975f, avatar.getFightProperty(FIGHT_PROP_BASE_ATTACK));
        assertEquals(600f, avatar.getFightProperty(FIGHT_PROP_ATTACK));
        assertEquals(0.55f, avatar.getFightProperty(FIGHT_PROP_CRITICAL), 0.00001f);
        assertEquals(3.4f, avatar.getFightProperty(FIGHT_PROP_CRITICAL_HURT), 0.00001f);
        assertEquals(650f, avatar.getFightProperty(FIGHT_PROP_ELEMENT_MASTERY));
        assertEquals(2.2f, avatar.getFightProperty(FIGHT_PROP_CHARGE_EFFICIENCY));
    }

    @Test
    void leavesNonPlayableRowsAlone() {
        var avatar = avatar(11000011, "AVATAR_SYNC_TEST");
        avatar.setPromoteLevel(6);
        avatar.recalcStats();
        assertEquals(30f, avatar.getFightProperty(FIGHT_PROP_CUR_ATTACK));
        assertEquals(0.05f, avatar.getFightProperty(FIGHT_PROP_CRITICAL));
        assertEquals(0.5f, avatar.getFightProperty(FIGHT_PROP_CRITICAL_HURT));
        assertEquals(42f, avatar.getFightProperty(FIGHT_PROP_ELEMENT_MASTERY));
        assertEquals(1f, avatar.getFightProperty(FIGHT_PROP_CHARGE_EFFICIENCY));
    }
}
