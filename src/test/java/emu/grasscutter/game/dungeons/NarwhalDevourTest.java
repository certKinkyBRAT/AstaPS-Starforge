package emu.grasscutter.game.dungeons;

import static org.junit.jupiter.api.Assertions.*;

import com.google.protobuf.ByteString;
import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.binout.AbilityData;
import emu.grasscutter.data.binout.AbilityModifier.AbilityModifierAction;
import emu.grasscutter.game.ability.Ability;
import emu.grasscutter.game.ability.actions.ActionCreateGadget;
import emu.grasscutter.data.excels.monster.MonsterData;
import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.entity.GameEntity;
import emu.grasscutter.game.props.FightProperty;
import emu.grasscutter.game.props.SceneType;
import emu.grasscutter.game.world.Position;
import emu.grasscutter.game.world.TestWorld;
import emu.grasscutter.utils.JsonUtils;


import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
class NarwhalDevourTest {
    @Test
    void onlyActorsInTheLoadedRoomAreSent() {
        for (int id : new int[] {1001, 1011, 1012}) {
            assertEquals(id == 1001, NarwhalDevour.visible(220199001, id, 0));
            assertEquals(id != 1001, NarwhalDevour.visible(220199001, id, 4604));
            assertTrue(NarwhalDevour.visible(220199002, id, 4604));
        }
        assertTrue(NarwhalDevour.visible(220199001, 1026, 0));
    }

    @Test
    void shadowDeathIsAppliedOnceAndSubsequentShadowsStartAtHalf() {
        int[] time = {1000};
        var scene = new TestWorld.TestScene(TestWorld.create(new TestWorld.TestPlayer()),
                20199, SceneType.SCENE_DUNGEON) {
            @Override public int getSceneTime() { return time[0]; }
        };
        var whale = add(scene, 1001, 29090101);
        assertSame(whale, NarwhalDevour.boss(scene));
        var state = whale.getNarwhalDevour();
        assertTrue(state.begin(whale));
        assertFalse(state.begin(whale));
        assertFalse(state.prepareShadow(scene));
        state.cancel();
        assertTrue(state.begin(whale));
        var shadow = add(scene, 1012, 29090201);
        assertTrue(state.prepareShadow(scene));
        assertEquals(10000f, shadow.getFightProperty(FightProperty.FIGHT_PROP_CUR_HP));
        whale.move(new Position(-98.35f, 24.53f, 266.70f), new Position(0, 160, 0));
        assertTrue(state.defeated(whale));
        assertEquals(0f, whale.getPosition().getX());
        assertEquals(0f, whale.getPosition().getY());
        assertEquals(0f, whale.getPosition().getZ());
        assertEquals(0f, whale.getRotation().getY());
        assertFalse(state.defeated(whale));
        assertEquals(8000f, whale.getFightProperty(FightProperty.FIGHT_PROP_CUR_HP));
        time[0] += 6000;
        assertFalse(state.begin(whale));
        time[0] += 34000;
        whale.setFightProperty(FightProperty.FIGHT_PROP_CUR_HP, 3342);
        assertTrue(state.begin(whale));
        assertTrue(state.prepareShadow(scene));
        assertEquals(5000f, shadow.getFightProperty(FightProperty.FIGHT_PROP_CUR_HP));
        assertTrue(state.defeated(whale));
        assertEquals(1342f, whale.getFightProperty(FightProperty.FIGHT_PROP_CUR_HP));
        time[0] += 60000;
        assertFalse(state.begin(whale));
    }
    @Test
    void returnMatchesTheHostPoseAndAnimatorWireFormats() throws Exception {
        var invocation = NarwhalDevour.faintPose(123);
        assertEquals(123, invocation.getEntityId());
        var payload = com.google.protobuf.UnknownFieldSet.parseFrom(invocation.getAbilityData());
        var pair = emu.grasscutter.net.proto.AnimatorParameterValueInfoPairOuterClass
                .AnimatorParameterValueInfoPair.parseFrom(payload.getField(4).getLengthDelimitedList().get(0));
        var crc = new java.util.zip.CRC32();
        crc.update("PoseID".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        assertEquals((int) crc.getValue(), pair.getNameId());
        assertEquals(301, pair.getAnimatorPara().getIntVal());
        var animation = NarwhalDevour.faintAnimation(123);
        var pose = emu.grasscutter.net.proto.EvtAnimatorParameterInfoOuterClass.EvtAnimatorParameterInfo
                .parseFrom(animation.get(0).getCombatData());
        assertEquals(123, pose.getEntityId());
        assertEquals(pair.getNameId(), pose.getNameId());
        assertEquals(301f, pose.getValue().getFloatVal());
        var trigger = emu.grasscutter.net.proto.EvtAnimatorParameterInfoOuterClass.EvtAnimatorParameterInfo
                .parseFrom(animation.get(1).getCombatData());
        crc.reset();
        crc.update("FaintTest".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        assertEquals((int) crc.getValue(), trigger.getNameId());
        assertEquals(9, trigger.getValue().getParaType());
        assertTrue(trigger.getValue().getBoolVal());
    }

    @Test
    void replayWithoutAttachmentCannotSpawnShaderCutAtWhaleOrigin() {
        var player = new TestWorld.TestPlayer();
        var scene = new TestWorld.TestScene(TestWorld.create(player), 20199, SceneType.SCENE_DUNGEON);
        var whale = add(scene, 1001, 29090101);
        var data = new AbilityData();
        data.abilityName = "Monster_Ptahur_Devourer_SkillDimensionGateManager";
        var ability = new Ability(data, whale, null);
        var create = new ActionCreateGadget();
        for (int id : new int[] {42909010, 42909011, 42909029}) {
            var action = new AbilityModifierAction();
            action.gadgetID = id;
            // Captured DimensionGate_BS modifier add, no position or rotation.
            assertTrue(create.execute(ability, action, ByteString.copyFrom(new byte[] {104, 1}), whale));
            assertTrue(create.execute(ability, action, ByteString.EMPTY, whale));
            assertEquals(1, scene.getEntities().size());
            assertSame(whale, scene.getEntityById(whale.getId()));
        }
    }

    private static EntityMonster add(TestWorld.TestScene scene, int config, int id) {
        var data = JsonUtils.decode("{id:" + id + ",hpBase:100,affix:[]}", MonsterData.class);
        var monster = new EntityMonster(scene, data, new Position(), new Position(), 1);
        monster.setGroupId(220199001);
        monster.setConfigId(config);
        monster.setFightProperty(FightProperty.FIGHT_PROP_MAX_HP, 10000f);
        monster.setFightProperty(FightProperty.FIGHT_PROP_CUR_HP, 10000f);
        scene.getEntities().put(monster.getId(), monster);
        return monster;
    }
}
