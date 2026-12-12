package emu.grasscutter.game.dungeons;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.GadgetData;
import emu.grasscutter.data.excels.monster.MonsterData;
import emu.grasscutter.game.avatar.Avatar;
import emu.grasscutter.game.entity.EntityAvatar;
import emu.grasscutter.game.entity.EntityGadget;
import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.player.TeamManager;
import emu.grasscutter.game.props.FightProperty;
import emu.grasscutter.game.props.SceneType;
import emu.grasscutter.game.world.Position;
import emu.grasscutter.game.world.TestWorld;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.proto.EntityFightPropUpdateNotifyOuterClass.EntityFightPropUpdateNotify;
import emu.grasscutter.net.proto.LifeStateChangeNotifyOuterClass.LifeStateChangeNotify;
import emu.grasscutter.net.proto.SceneEntityDisappearNotifyOuterClass.SceneEntityDisappearNotify;
import emu.grasscutter.net.proto.VisionTypeOuterClass.VisionType;
import emu.grasscutter.utils.JsonUtils;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
class ApepGuardianTest {
    private static EntityMonster spawn(int id, int group, int config) {
        return spawn(id, group, config, new ArrayList<>());
    }

    private static EntityMonster spawn(int id, int group, int config, List<BasePacket> sent) {
        var player = new TestWorld.TestPlayer() {
            private final TeamManager team = new TeamManager(this);

            @Override
            public TeamManager getTeamManager() {
                return team;
            }
        };
        var scene = new TestWorld.TestScene(TestWorld.create(player), 20179, SceneType.SCENE_DUNGEON) {
            @Override
            public void broadcastPacket(BasePacket packet) {
                sent.add(packet);
            }
        };
        player.setScene(scene);
        var data = JsonUtils.decode("{id:" + id + ",hpBase:100,affix:[]}", MonsterData.class);
        var monster = new EntityMonster(scene, data, new Position(), new Position(), 1);
        monster.setGroupId(group);
        monster.setConfigId(config);
        return monster;
    }

    @Test
    void finalDisplayKeepsServerDeathConditionAndLiveHp() {
        var boss = spawn(29080104, 220179002, 1029);
        boss.setPoseId(301);
        var packet = boss.toProto();
        var info = packet.getMonster();
        assertTrue(boss.isWeeklyApepFinalGuardian());
        assertEquals(220179001, info.getGroupId());
        assertEquals(1028, info.getConfigId());
        assertEquals(29080104, info.getMonsterId());
        assertEquals(173, info.getTitleId());
        assertEquals(2017301, info.getSpecialNameId());
        assertEquals(11, info.getInitPoseId());
        assertEquals(301, info.getPoseId());
        assertEquals(62766189, packet.getAnimatorParaList(0).getNameId());
        assertEquals(3, packet.getAnimatorParaList(0).getAnimatorPara().getIntVal());
        assertTrue(info.getAffixListList().isEmpty());
        boss.setFightProperty(FightProperty.FIGHT_PROP_CUR_HP, 37f);
        boss.setPoseId(302);
        var resync = boss.toProto();
        assertEquals(302, resync.getMonster().getPoseId());
        assertEquals(packet.getEntityId(), resync.getEntityId());
        assertTrue(resync.getFightPropListList().stream().anyMatch(p ->
                p.getPropType() == FightProperty.FIGHT_PROP_CUR_HP.getId() && p.getPropValue() == 37f));
        assertEquals(29080104, boss.getEntityTypeId());
        assertEquals(1028, resync.getMonster().getConfigId());
        assertEquals(220179001, resync.getMonster().getGroupId());
        assertEquals(1029, boss.getConfigId());
        assertEquals(220179002, boss.getGroupId());
    }

    @Test
    void predatorKeepsAPlayerTargetForAfterDevour() {
        var predator = spawn(29080301, 220179001, 1045);
        var scene = predator.getScene();
        var avatar = new EntityAvatar(scene, new Avatar());
        scene.getHost().getTeamManager().getActiveTeam().add(avatar);
        var view = predator.toProto();
        assertEquals(avatar.getId(), view.getMonster().getAttackTargetId());
        assertTrue(view.getEntityAuthorityInfo().getAiInfo().containsAiThreatMap(avatar.getId()));
        predator.setGroupId(220179002);
        assertEquals(0, predator.toProto().getMonster().getAttackTargetId());
    }

    @Test
    void devourRemovesOnlyConsumedPreyAndRequiresALivePredator() throws Exception {
        var sent = new ArrayList<BasePacket>();
        var prey = spawn(29080201, 220179001, 1044, sent);
        var scene = prey.getScene();
        scene.getEntities().put(prey.getId(), prey);
        String prefix = "_MONSTER_Apep_Underling_SeedOfAshura_";
        prey.getGlobalAbilityValues().put(prefix + "SwallowTarget", 1f);
        prey.onAbilityValueUpdate();
        assertSame(prey, scene.getEntityById(prey.getId()));
        prey.getGlobalAbilityValues().clear();

        var data = JsonUtils.decode("{id:29080301,hpBase:100,affix:[]}", MonsterData.class);
        var predator = new EntityMonster(scene, data, new Position(), new Position(), 1);
        predator.setGroupId(220179001);
        predator.setConfigId(1045);
        scene.getEntities().put(predator.getId(), predator);
        prey.getGlobalAbilityValues().put(prefix + "TriggerTaunt", 1f);
        prey.onAbilityValueUpdate();
        assertSame(prey, scene.getEntityById(prey.getId()));
        prey.getGlobalAbilityValues().put(prefix + "SwallowTarget", 1f);
        prey.onAbilityValueUpdate();
        assertNull(scene.getEntityById(prey.getId()));
        assertSame(predator, scene.getEntityById(predator.getId()));
        assertFalse(prey.isAlive());
        prey.onAbilityValueUpdate();
        assertEquals(0, ((TestWorld.TestScene) scene).kills);
        assertEquals(3, sent.size());
        var hp = EntityFightPropUpdateNotify.parseFrom(sent.get(0).getData());
        assertEquals(prey.getId(), hp.getEntityId());
        assertEquals(0f, hp.getFightPropMapOrThrow(FightProperty.FIGHT_PROP_CUR_HP.getId()));
        var death = LifeStateChangeNotify.parseFrom(sent.get(1).getData());
        assertEquals(prey.getId(), death.getEntityId());
        assertEquals(predator.getId(), death.getSourceEntityId());
        assertEquals(prey.getLifeState().getValue(), death.getLifeState());
        var gone = SceneEntityDisappearNotify.parseFrom(sent.get(2).getData());
        assertEquals(List.of(prey.getId()), gone.getEntityListList());
        assertEquals(VisionType.VisionType_VISION_REMOVE, gone.getDisappearType());
    }

    @Test
    void onlyHeartAttackersAreDirectedAtTheObjective() {
        var gadgets = GameData.getGadgetDataMap();
        boolean added = !gadgets.containsKey(70291046);
        if (added) gadgets.put(70291046, JsonUtils.decode("{id:70291046,type:'Gadget'}", GadgetData.class));
        try {
            verifyHeartTargets();
        } finally {
            if (added) gadgets.remove(70291046);
        }
    }

    private void verifyHeartTargets() {
        for (int id : new int[] {29080201, 29080301, 29080401, 29080501, 29080601, 29080701}) {
            var mob = spawn(id, 220179001, id == 29080601 ? 1049 : 1041);
            var scene = mob.getScene();
            assertEquals(0, mob.toProto().getMonster().getAttackTargetId());
            var heart = new EntityGadget(scene, 70291046, new Position(100f, 10.271f, 100f));
            heart.setGroupId(220179001);
            heart.setConfigId(1001);
            scene.getEntities().put(heart.getId(), heart);
            var view = mob.toProto();
            boolean attacker = id == 29080201 || id == 29080601;
            assertEquals(attacker ? heart.getId() : 0, view.getMonster().getAttackTargetId());
            assertEquals(attacker, view.getEntityAuthorityInfo().getAiInfo().containsAiThreatMap(heart.getId()));
        }
    }

    @Test
    void weeklyOpeningWaitsForAlertAndOtherSpawnsAreUntouched() {
        var first = spawn(29080103, 220179001, 1028).toProto();
        assertEquals(29080103, first.getMonster().getMonsterId());
        assertFalse(first.getEntityAuthorityInfo().getAiInfo().getIsEnteredCombat());
        assertEquals(1, first.getMonster().getPoseId());
        assertEquals(0, first.getMonster().getInitPoseId());
        assertEquals(0, first.getAnimatorParaList(0).getNameId());
        var unrelated = spawn(29080104, 220179001, 1029);
        assertFalse(unrelated.isWeeklyApepFinalGuardian());
        assertEquals(1029, unrelated.toProto().getMonster().getConfigId());
        assertEquals(29080104, unrelated.toProto().getMonster().getMonsterId());
        assertEquals(29080102, spawn(29080102, 220179002, 1029).toProto().getMonster().getMonsterId());
    }
}
