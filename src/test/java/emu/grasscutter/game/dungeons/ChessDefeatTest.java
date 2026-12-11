package emu.grasscutter.game.dungeons;

import static org.junit.jupiter.api.Assertions.assertEquals;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.excels.monster.MonsterData;
import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.entity.GameEntity;
import emu.grasscutter.game.props.FightProperty;
import emu.grasscutter.game.props.SceneType;
import emu.grasscutter.game.world.Position;
import emu.grasscutter.game.world.TestWorld;
import emu.grasscutter.utils.JsonUtils;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
class ChessDefeatTest {
    @Test
    void bothPiecesMustBeDownAtTheSameTimeAndDieOnlyOnce() {
        var killed = new ArrayList<Integer>();
        var scene = new TestWorld.TestScene(TestWorld.create(new TestWorld.TestPlayer()), 20258, SceneType.SCENE_DUNGEON) {
            @Override public void killEntity(GameEntity target, int attackerId) {
                killed.add(target.getConfigId());
                getEntities().remove(target.getId());
            }
        };
        var objective = add(scene, 4063, 29122000);
        var king = add(scene, 4035, 29121101);
        var queen = add(scene, 4036, 29121201);
        king.setFightProperty(FightProperty.FIGHT_PROP_CUR_HP, 50f);
        TrounceDefeat.checkChessPair(objective);
        assertEquals(List.of(), killed);
        queen.setFightProperty(FightProperty.FIGHT_PROP_CUR_HP, 1f);
        king.setFightProperty(FightProperty.FIGHT_PROP_CUR_HP, 2010f);
        TrounceDefeat.checkChessPair(objective);
        assertEquals(List.of(), killed);
        king.setFightProperty(FightProperty.FIGHT_PROP_CUR_HP, 60f);
        TrounceDefeat.checkChessPair(objective);
        TrounceDefeat.checkChessPair(objective);
        assertEquals(List.of(4035, 4036), killed);
    }

    private static EntityMonster add(TestWorld.TestScene scene, int config, int id) {
        var data = JsonUtils.decode("{id:" + id + ",hpBase:100,affix:[]}", MonsterData.class);
        var monster = new EntityMonster(scene, data, new Position(), new Position(), 1);
        monster.setGroupId(220258004);
        monster.setConfigId(config);
        monster.setFightProperty(FightProperty.FIGHT_PROP_MAX_HP, 10000f);
        monster.setFightProperty(FightProperty.FIGHT_PROP_CUR_HP, 10000f);
        scene.getEntities().put(monster.getId(), monster);
        return monster;
    }
}
