package emu.grasscutter.game.dungeons;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.GadgetData;
import emu.grasscutter.data.excels.monster.MonsterData;
import emu.grasscutter.game.entity.EntityGadget;
import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.props.SceneType;
import emu.grasscutter.game.world.Position;
import emu.grasscutter.game.world.TestWorld;
import emu.grasscutter.utils.JsonUtils;
import java.util.ArrayList;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
class DoctorCastWallTest {
    @Test
    void activeWallSurvivesPushPulseAndClearsOnRelease() {
        var scene = new TestWorld.TestScene(TestWorld.create(new TestWorld.TestPlayer()), 20342, SceneType.SCENE_DUNGEON);
        var data = JsonUtils.decode("{id:29150102,hpBase:100,affix:[]}", MonsterData.class);
        var boss = new EntityMonster(scene, data, new Position(), new Position(), 1);
        boss.setGroupId(220342001);
        boss.setConfigId(1002);
        scene.getEntities().put(boss.getId(), boss);
        var added = new ArrayList<Integer>();
        var table = GameData.getGadgetDataMap();
        try {
            for (int id : new int[] {42915031, 42915037, 42915038}) {
                if (!table.containsKey(id)) {
                    table.put(id, JsonUtils.decode("{id:" + id + ",type:'Gadget'}", GadgetData.class));
                    added.add(id);
                }
            }
            var wall = new EntityGadget(scene, 42915031, new Position());
            var pulse = new EntityGadget(scene, 42915037, new Position());
            var unrelated = new EntityGadget(scene, 42915038, new Position());
            scene.addEntity(wall);
            scene.addEntity(pulse);
            scene.addEntity(unrelated);
            boss.getGlobalAbilityValues().put(DoctorCastWall.CAST_STAGE, 1f);
            scene.getScheduler().runTasks();
            assertNull(scene.getEntityById(pulse.getId()));
            assertSame(wall, scene.getEntityById(wall.getId()));
            boss.getGlobalAbilityValues().put(DoctorCastWall.KILL_WALL, 1f);
            DoctorCastWall.onTick(boss);
            assertNull(scene.getEntityById(wall.getId()));
            var late = new EntityGadget(scene, 42915031, new Position());
            scene.addEntity(late);
            scene.getScheduler().runTasks();
            assertNull(scene.getEntityById(late.getId()));
            assertSame(unrelated, scene.getEntityById(unrelated.getId()));
        } finally {
            for (int id : added) table.remove(id);
        }
    }
}
