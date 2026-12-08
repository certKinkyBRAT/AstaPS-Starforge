package emu.grasscutter.game.ability;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.binout.config.ConfigEntityMonster;
import emu.grasscutter.data.excels.monster.MonsterData;
import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.props.FightProperty;
import emu.grasscutter.game.props.SceneType;
import emu.grasscutter.game.world.Position;
import emu.grasscutter.game.world.TestWorld;
import emu.grasscutter.net.proto.AbilityInvokeArgumentOuterClass.AbilityInvokeArgument;
import emu.grasscutter.net.proto.AbilityInvokeEntryOuterClass.AbilityInvokeEntry;
import emu.grasscutter.net.proto.AbilityScalarValueEntryOuterClass.AbilityScalarValueEntry;
import emu.grasscutter.net.proto.AbilityStringOuterClass.AbilityString;
import emu.grasscutter.utils.JsonUtils;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

@ExtendWith(ServerResourceFixture.class)
class WildHuntCorrosionTest {
    @ParameterizedTest
    @CsvSource({
        "Monster_WildHunt_Instable_Handler, true, true",
        "Monster_WildHunt_Instable_Handler_LeyLineChallenge, false, true",
        "Monster_WildHunt_Tag, true, false"
    })
    void meterUpdatesCompleteOnlyTheMatchingEncounterOnce(String ability, boolean hashed,
            boolean shouldDie) throws Exception {
        var previousCombat = GameData.getConfigGlobalCombat();
        try {
            var player = new TestWorld.TestPlayer();
            var scene = new TestWorld.TestScene(TestWorld.create(player), 3, SceneType.SCENE_WORLD);
            player.setScene(scene);
            var manager = new AbilityManager(player);
            var config = JsonUtils.decode("{abilities:[{abilityName:'" + ability + "'}]}",
                    ConfigEntityMonster.class);
            var monster = new EntityMonster(scene, JsonUtils.decode("{id:999,hpBase:100}",
                    MonsterData.class), new Position(), new Position(), 1) {
                @Override public ConfigEntityMonster getConfigEntityMonster() { return config; }
            };
            scene.getEntities().put(monster.getId(), monster);
            monster.setFightProperty(FightProperty.FIGHT_PROP_CUR_HP, 100f);
            var key = AbilityString.newBuilder();
            if (hashed) key.setHash(WildHuntCorrosion.METER_HASH);
            else key.setStr(WildHuntCorrosion.METER);
            var invoke = AbilityInvokeEntry.newBuilder().setEntityId(monster.getId())
                    .setArgumentType(AbilityInvokeArgument.AbilityInvokeArgument_ABILITY_META_GLOBAL_FLOAT_VALUE);
            for (float meter : new float[]{1f, 0.4f, 0.0101f, 0.01f, 0f}) {
                manager.onAbilityInvoke(invoke.setAbilityData(AbilityScalarValueEntry.newBuilder()
                        .setKey(key).setFloatValue(meter).build().toByteString()).build());
                boolean dead = shouldDie && meter <= 0.01f;
                assertEquals(dead ? 1 : 0, scene.kills);
                assertEquals(dead ? 0f : 100f, monster.getFightProperty(FightProperty.FIGHT_PROP_CUR_HP));
            }
        } finally {
            GameData.setConfigGlobalCombat(previousCombat);
        }
    }
}
