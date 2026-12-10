package emu.grasscutter.game.dungeons;

import static org.junit.jupiter.api.Assertions.assertEquals;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.excels.monster.MonsterData;
import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.props.SceneType;
import emu.grasscutter.game.world.Position;
import emu.grasscutter.game.world.TestWorld;
import emu.grasscutter.utils.JsonUtils;
import emu.grasscutter.utils.Utils;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

@ExtendWith(ServerResourceFixture.class)
class ShogunTransformationTest {
    @ParameterizedTest
    @CsvSource({"20125, 220125001, 1001, 1", "20122, 220122002, 1001, 0", "20125, 0, 0, 0"})
    void includesPermissionOnlyInWeeklyBossSpawn(int sceneId, int groupId, int configId, int entries) {
        var player = new TestWorld.TestPlayer();
        var scene = new TestWorld.TestScene(TestWorld.create(player), sceneId, SceneType.SCENE_DUNGEON);
        player.setScene(scene);
        var data = JsonUtils.decode("{id:29060203,hpBase:100,affix:[90603]}", MonsterData.class);
        var monster = new EntityMonster(scene, data, new Position(), new Position(), 1);
        monster.setGroupId(groupId);
        monster.setConfigId(configId);

        var sync = monster.toProto().getEntityAuthorityInfo().getAbilityInfo();
        assertEquals(entries, sync.getSgvDynamicValueMapCount());
        if (entries == 1) {
            var value = sync.getSgvDynamicValueMap(0);
            assertEquals(Utils.abilityHash("SGV_MONSTER_SHOUGUN_MITAKENARUKAMI_TRANSFORM"),
                    value.getKey().getHash());
            assertEquals(1f, value.getFloatValue());
        }
    }
}
