package emu.grasscutter.game.dungeons;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.excels.monster.MonsterData;
import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.props.FightProperty;
import emu.grasscutter.game.props.SceneType;
import emu.grasscutter.game.world.Position;
import emu.grasscutter.game.world.TestWorld;
import emu.grasscutter.utils.JsonUtils;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

@ExtendWith(ServerResourceFixture.class)
class DoctorDefeatTest {
    @ParameterizedTest
    @CsvSource({
        "1001,29150101,100000,false", "1001,29150101,10000,true",
        "1002,29150102,10000,false", "1002,29150102,1,true",
        "1002,29150104,1,false", "1001,29150102,1,false"
    })
    void usesTheWeeklyFormsOwnThreshold(int config, int type, float hp, boolean finish) {
        var scene = new TestWorld.TestScene(TestWorld.create(new TestWorld.TestPlayer()), 20342, SceneType.SCENE_DUNGEON);
        var data = JsonUtils.decode("{id:" + type + ",hpBase:100,affix:[]}", MonsterData.class);
        var boss = new EntityMonster(scene, data, new Position(), new Position(), 1);
        boss.setConfigId(config);
        boss.setGroupId(220342001);
        boss.setFightProperty(FightProperty.FIGHT_PROP_MAX_HP, 1000000f);
        boss.setFightProperty(FightProperty.FIGHT_PROP_CUR_HP, hp);
        assertFalse(TrounceDefeat.checkDoctor(boss));
        scene.getEntities().put(boss.getId(), boss);
        assertEquals(finish, TrounceDefeat.checkDoctor(boss));
        assertEquals(finish ? 1 : 0, scene.kills);
    }
}
