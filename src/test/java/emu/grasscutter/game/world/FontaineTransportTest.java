package emu.grasscutter.game.world;

import static emu.grasscutter.game.world.FontaineCombat.*;
import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.excels.monster.MonsterData;
import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.player.DiveAbilityHelper;
import emu.grasscutter.game.props.SceneType;
import emu.grasscutter.net.proto.AttackResultOuterClass.AttackResult;
import emu.grasscutter.net.proto.MotionStateOuterClass.MotionState;
import emu.grasscutter.utils.JsonUtils;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
class FontaineTransportTest {
    private int now;
    private final TestWorld world = TestWorld.create(new TestWorld.TestPlayer());
    private final Scene scene = new TestWorld.TestScene(world, 3, SceneType.SCENE_WORLD) {
        @Override public int getSceneTime() { return now; }
        @Override public void broadcastPacket(emu.grasscutter.net.packet.BasePacket packet) {}
    };

    private EntityMonster create(int id, String grade) {
        var data = JsonUtils.decode("{id:" + id + ",hpBase:500,type:MONSTER_ORDINARY,arkheGradeType:'"
                + grade + "'}", MonsterData.class);
        var monster = new EntityMonster(scene, data, new Position(), new Position(), 50);
        scene.getEntities().put(monster.getId(), monster);
        return monster;
    }

    @Test
    void onlyOpposingEnergyCanStunClockworkEnemies() {
        assertEquals(PNEUMA, meka(create(24060101, "Pneuma")));
        assertEquals(OUSIA, meka(create(24065101, "Ousia")));
        assertEquals(0, meka(create(21010101, "Pneuma")));
        assertEquals(0, meka(create(24060101, "None")));
        assertTrue(opposite(PNEUMA, OUSIA));
        assertTrue(opposite(OUSIA, PNEUMA));
        assertFalse(opposite(PNEUMA, PNEUMA));
        assertFalse(opposite(OUSIA, OUSIA));
        assertFalse(opposite(0, PNEUMA));
    }

    @Test
    void annihilationSuppressesOutgoingDamageThenExpiresWithoutASecondHit() {
        var m = create(24060101, "Pneuma");
        var target = create(21010101, "None");
        var combat = scene.getFontaineCombat();
        var attack = AttackResult.newBuilder().setAttackerId(m.getId()).setDefenseId(target.getId()).build();
        combat.modifier(m, "Unrelated", "Annihilate", true);
        assertFalse(combat.stunned(m));
        combat.modifier(m, "ArkheAbility_Annihilate", "Annihilate", true);
        assertTrue(combat.stunned(m));
        assertTrue(combat.hit(scene, target, attack));
        now = 9999;
        combat.modifier(m, "ArkheAbility_Annihilate", "Annihilate", true);
        assertTrue(combat.stunned(m));
        now++;
        combat.tick(scene);
        assertFalse(combat.stunned(m));
        assertFalse(combat.hit(scene, target, attack));
        assertEquals(1f, m.getGlobalAbilityValues().get("_MACHINAIUSTITIA_CHARGED_"));
    }

    @Test
    void characterEnergyComesFromTheActualAttack() {
        assertEquals(OUSIA, nativeStrike("Avatar_Linette_ArkheGrade", "ArkheGrade_Timer"));
        assertEquals(PNEUMA, nativeStrike("Avatar_PlayerBoy_ElementalArt_Water", "Ousia_Shoot"));
        assertEquals(OUSIA, nativeStrike("Avatar_Furina_ArkheGrade_Handler", "Furina_ArkheGrade_Attack_Ousia"));
        assertEquals(PNEUMA, nativeStrike("Avatar_Furina_ArkheGrade_Handler", "Furina_ArkheGrade_Attack_Pneuma"));
        assertEquals(0, nativeStrike("Avatar_Furina_ArkheGrade_Handler", "Furina_ArkheGrade_PneumaCD"));
    }

    @Test
    void borrowedSkillsRequireMatchingActionOrProjectile() {
        assertEquals(1, projectileSkill(40034110));
        assertEquals(2, projectileSkill(40034102));
        assertEquals(3, projectileSkill(40034112));
        assertEquals(4, projectileSkill(40034108));
        assertEquals(5, projectileSkill(40034114));
        assertEquals(0, projectileSkill(70330476));
        assertEquals(2, castSkill("Avatar_Absorb_SwordFishSlash", "Shoot_Short"));
        assertEquals(0, castSkill("ActivityAbility_Absorb_Shoot", "Shoot_Short"));
        assertEquals(0, castSkill("Ability_Avatar_Dive_JellyfishBomb", "Focus"));
        assertEquals(5, castSkill("Avatar_DiveSkill_Octopus_OnGround", "Octopus_Aim_TriggerAttack"));
    }

    @Test
    void currentsKeepDiveControlsAndBusDestinationsCannotBeMutated() {
        assertTrue(DiveAbilityHelper.isDiveMotion(MotionState.MotionState_MOTION_OCEAN_CURRENT));
        assertTrue(FontaineTravel.entrance(70330487));
        assertTrue(FontaineTravel.entrance(70330671));
        assertFalse(FontaineTravel.entrance(70330488));
        assertEquals(3452.164f, Aquabus.stop(Aquabus.destination(0)).getX());
        assertEquals(1713.533f, Aquabus.stop(Aquabus.destination(1)).getX());
        assertEquals(3792.550f, Aquabus.stop(Aquabus.destination(2)).getX());
        assertEquals(3545.622f, Aquabus.stop(Aquabus.destination(3)).getX());
        Aquabus.stop(Aquabus.destination(0)).setX(0);
        assertEquals(3452.164f, Aquabus.stop(Aquabus.destination(0)).getX());
    }
}
