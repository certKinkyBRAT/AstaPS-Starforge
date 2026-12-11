package emu.grasscutter.game.dungeons;

import static emu.grasscutter.net.proto.MotionStateOuterClass.MotionState.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.GadgetData;
import emu.grasscutter.game.entity.EntityGadget;
import org.junit.jupiter.api.Test;
import emu.grasscutter.data.excels.monster.MonsterData;
import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.props.SceneType;
import emu.grasscutter.game.world.AzhdahaCombatStartHelper;
import emu.grasscutter.game.world.Position;
import emu.grasscutter.game.world.TestWorld;
import emu.grasscutter.utils.JsonUtils;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

@ExtendWith(ServerResourceFixture.class)
class AzhdahaIntroTest {
    @Test
    void aFireFieldConsumesItsLavaMarkerAndExpiresAtThirtySeconds() {
        var player = new TestWorld.TestPlayer();
        var scene = new TestWorld.TestScene(TestWorld.create(player), 20109, SceneType.SCENE_DUNGEON);
        var gadgets = GameData.getGadgetDataMap();
        var added = new java.util.ArrayList<Integer>();
        try {
            for (int id : new int[] {42904015, 42904016}) {
                if (!gadgets.containsKey(id)) {
                    gadgets.put(id, JsonUtils.decode("{id:" + id + ",type:'Gadget'}", GadgetData.class));
                    added.add(id);
                }
            }
            var marker = new EntityGadget(scene, 42904015, new Position());
            var distant = new EntityGadget(scene, 42904015, new Position(10, 0, 10));
            var field = new EntityGadget(scene, 42904016, new Position());
            scene.addEntity(marker);
            scene.addEntity(distant);
            scene.addEntity(field);
            assertFalse(scene.getEntities().containsKey(marker.getId()));
            assertTrue(scene.getEntities().containsKey(distant.getId()));
            for (int tick = 0; tick < 29; tick++) scene.getScheduler().runTasks();
            assertTrue(scene.getEntities().containsKey(field.getId()));
            scene.getScheduler().runTasks();
            assertFalse(scene.getEntities().containsKey(field.getId()));
        } finally {
            for (int id : added) gadgets.remove(id);
        }
    }

    @ParameterizedTest
    @CsvSource({"20106,11,131083,42904025","20108,11,262155,42904042",
            "20108,2,32771,42904033","20110,11,131083,0","20108,67,131083,0",
            "20108,11,32771,0"})
    void routesOnlyNativeElementalAttackActions(int scene, int slot, int localId, int gadget) {
        assertEquals(gadget, AzhdahaCombatStartHelper.hostAttackGadget(scene, slot, localId));
    }

    @ParameterizedTest
    @CsvSource({"20106,29040101", "20108,29040102", "20109,29040103", "20110,29040104"})
    void freshWeeklyBossWaitsForHisFirstAlert(int sceneId, int monsterId) {
        var player = new TestWorld.TestPlayer();
        var scene = new TestWorld.TestScene(TestWorld.create(player), sceneId, SceneType.SCENE_DUNGEON);
        player.setScene(scene);
        var data = JsonUtils.decode("{id:" + monsterId + ",hpBase:100,affix:[]}", MonsterData.class);
        var monster = new EntityMonster(scene, data, new Position(), new Position(), 1);
        monster.setConfigId(1001);

        assertTrue(AzhdahaCombatStartHelper.blocksElementalAttack(monster, "Monster_Dahaka_ElementSpring_Ice"));
        assertEquals(35f, monster.limitInfusionDamage(100f, 100f, 1000f));
        monster.checkInfusionThreshold(65f, 100f);
        assertEquals(151, monster.getPoseId());
        monster.beginInfusion(1, 82);
        assertEquals(0f, monster.limitInfusionDamage(72f, 100f, 10f));
        monster.endInfusion(79);
        assertEquals(0f, monster.limitInfusionDamage(72f, 100f, 10f));
        monster.beginInfusionCamera(1, 83);
        monster.onInfusionCameraMotion(MotionState_MOTION_RUN);
        monster.onActiveAvatarSkill();
        assertEquals(0f, monster.limitInfusionDamage(65f, 100f, 10f));
        monster.onInfusionCameraMotion(MotionState_MOTION_STANDBY);
        monster.onInfusionCameraMotion(MotionState_MOTION_FORCE_SET_POS);
        assertEquals(0f, monster.limitInfusionDamage(65f, 100f, 10f));
        if (sceneId == 20108) {
            monster.onInfusionCameraMotion(MotionState_MOTION_DANGER_DASH);
        } else if (sceneId == 20110) {
            monster.onActiveAvatarSkill();
        } else if (sceneId == 20109) {
            // Elemental foot effect arrived; both modifier removals are late.
            monster.onFirstSwitchExit();
        } else if (sceneId == 20106) {
            monster.onBossCombatSkill(1601);
        } else {
            monster.endInfusion(83);
        }
        assertEquals(201, monster.getPoseId());
        boolean hydro = sceneId == 20108 || sceneId == 20110;
        assertEquals(hydro ? 3f : 2f, monster.getGlobalAbilityValues().get("_DAHAKA_ELEMENTTYPE_TAG_LOWER_").floatValue());
        monster.endInfusion(83);
        assertEquals(10f, monster.limitInfusionDamage(72f, 100f, 10f));
        monster.endInfusion(82);
        assertEquals(37f, monster.limitInfusionDamage(72f, 100f, 1000f));
        assertFalse(monster.hasFinalInfusion());
        monster.checkInfusionThreshold(46f, 100f);
        assertFalse(monster.getPoseId() == 251);
        monster.checkInfusionThreshold(35f, 100f);
        assertEquals(251, monster.getPoseId());
        assertEquals(4f, monster.getGlobalAbilityValues().get("_STAGE_").floatValue());
        assertFalse(AzhdahaCombatStartHelper.blocksElementalAttack(monster, "Monster_Dahaka_Roar_Fire"));
        monster.onActiveAvatarSkill();
        assertFalse(monster.hasFinalInfusion());
        assertEquals(0f, monster.limitInfusionDamage(35f, 100f, 10f));
        monster.beginInfusion(2, 97);
        monster.beginInfusionCamera(2, 98);
        monster.onInfusionCameraMotion(MotionState_MOTION_RUN);
        assertEquals(0f, monster.limitInfusionDamage(40f, 100f, 10f));
        monster.onActiveAvatarSkill();
        monster.endInfusion(97);
        monster.onBossCombatSkill(1201);
        monster.onActiveAvatarSkill();
        assertFalse(monster.hasFinalInfusion());
        assertEquals(0f, monster.limitInfusionDamage(35f, 100f, 10f));
        monster.trackFinalAvatarProtection(100, 17);
        monster.removeFinalAvatarProtection(101, 17);
        assertFalse(monster.hasFinalInfusion());
        if (sceneId == 20109) monster.removeFinalAvatarProtection(100, 17);
        else if (sceneId == 20110) {
            monster.onInfusionCameraMotion(MotionState_MOTION_STANDBY);
            monster.onInfusionCameraMotion(MotionState_MOTION_RUN);
        } else monster.endInfusion(98);
        assertTrue(monster.hasFinalInfusion());
        monster.beginInfusionCamera(2, 101);
        assertEquals(10f, monster.limitInfusionDamage(35f, 100f, 10f));
        monster.endInfusion(101);
        assertEquals(10f, monster.limitInfusionDamage(35f, 100f, 10f));
        assertEquals(301, monster.getPoseId());
        boolean electro = sceneId == 20106 || sceneId == 20108;
        assertEquals(electro ? 3f : 2f, monster.getGlobalAbilityValues().get("_DAHAKA_ELEMENTTYPE_TAG_UPPER_").floatValue());
        assertTrue(AzhdahaCombatStartHelper.blocksElementalAttack(monster, "Monster_Dahaka_Roar_Fire"));
        assertEquals(5f, monster.getGlobalAbilityValues().get("_STAGE_").floatValue());
        assertEquals(sceneId == 20106 || sceneId == 20108,
                AzhdahaCombatStartHelper.blocksElementalAttack(monster, "Monster_Dahaka_ElementBurst_Ice"));
        assertEquals(1000f, monster.limitInfusionDamage(40f, 100f, 1000f));

        assertFalse(monster.toProto().getEntityAuthorityInfo().getAiInfo().getIsEnteredCombat());
        monster.getPlayerOnBattle().add(player);
        assertTrue(monster.toProto().getEntityAuthorityInfo().getAiInfo().getIsEnteredCombat());
    }
}
