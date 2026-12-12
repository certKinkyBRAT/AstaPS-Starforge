package emu.grasscutter.game.dungeons;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.excels.monster.MonsterData;
import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.props.FightProperty;
import emu.grasscutter.game.props.SceneType;
import emu.grasscutter.game.world.Position;
import emu.grasscutter.game.world.TestWorld;
import emu.grasscutter.utils.JsonUtils;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
class ApepGuardianTest {
    private static EntityMonster spawn(int id, int group, int config) {
        var player = new TestWorld.TestPlayer();
        var scene = new TestWorld.TestScene(TestWorld.create(player), 20179, SceneType.SCENE_DUNGEON);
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
    void weeklyOpeningAndUnrelatedSpawnsAreUntouched() {
        var first = spawn(29080103, 220179001, 1028).toProto();
        assertEquals(29080103, first.getMonster().getMonsterId());
        assertEquals(0, first.getMonster().getInitPoseId());
        assertEquals(0, first.getAnimatorParaList(0).getNameId());
        var unrelated = spawn(29080104, 220179001, 1029);
        assertFalse(unrelated.isWeeklyApepFinalGuardian());
        assertEquals(1029, unrelated.toProto().getMonster().getConfigId());
        assertEquals(29080104, unrelated.toProto().getMonster().getMonsterId());
        assertEquals(29080102, spawn(29080102, 220179002, 1029).toProto().getMonster().getMonsterId());
    }
}
