package emu.grasscutter.game.dungeons.fallback;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.GadgetData;
import emu.grasscutter.data.excels.dungeon.DungeonData;
import emu.grasscutter.data.excels.dungeon.DungeonPassConfigData;
import emu.grasscutter.data.excels.monster.MonsterData;
import emu.grasscutter.game.dungeons.DungeonManager;
import emu.grasscutter.game.dungeons.DungeonSystem;
import emu.grasscutter.game.dungeons.dungeon_results.BaseDungeonResult.DungeonEndReason;
import emu.grasscutter.game.entity.EntityGadget;
import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.entity.gadget.GadgetWorktop;
import emu.grasscutter.game.props.SceneType;
import emu.grasscutter.game.systems.TestPlayers;
import emu.grasscutter.game.world.TestWorld;
import emu.grasscutter.game.world.World;
import emu.grasscutter.scripts.ScriptLoader;
import emu.grasscutter.server.game.GameServer;
import emu.grasscutter.utils.JsonUtils;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
final class WorldLevelAscensionFallbackTest {
    @BeforeAll
    static void initializeLua() throws Exception {
        ScriptLoader.init();
    }

    @Test
    void keyStartsLevel100CombatAndTheFinalKillSettlesDungeon2017() throws Exception {
        var data = JsonUtils.decode(
                "{id:2017,sceneId:20029,showLevel:100,passCond:36,type:'DUNGEON_PLOT'}",
                DungeonData.class);
        var pass = JsonUtils.decode(
                "{id:36,conds:[{condType:'DUNGEON_COND_FINISH_CHALLENGE',param:[2,0,0]}]}",
                DungeonPassConfigData.class);
        var rules = GameData.getDungeonPassConfigDataMap();
        var gadgets = GameData.getGadgetDataMap();
        var monsters = GameData.getMonsterDataMap();
        var oldCombat = GameData.getConfigGlobalCombat();
        var oldRule = rules.put(36, pass);
        var oldKey = gadgets.put(70360010,
                JsonUtils.decode("{id:70360010,type:'Worktop'}", GadgetData.class));
        var previousMonsters = new HashMap<Integer, MonsterData>();
        for (int id : new int[] {21010501, 21030301, 24010101, 21020201}) {
            previousMonsters.put(id, monsters.put(id, JsonUtils.decode(
                    "{id:%d,hpBase:100,affix:[],propGrowCurves:[]}".formatted(id), MonsterData.class)));
        }
        try {
            var server = TestPlayers.server();
            var field = GameServer.class.getDeclaredField("dungeonSystem");
            field.setAccessible(true);
            field.set(server, new DungeonSystem(server));
            var host = new TestPlayers.TestPlayer(server, 992113);
            var scene = new TestWorld.TestScene(new World(host), 20029, SceneType.SCENE_DUNGEON);
            var dungeon = new DungeonManager(scene, data);
            scene.setDungeonManager(dungeon);
            var results = new ArrayList<DungeonEndReason>();
            scene.addDungeonSettleObserver((run, result) -> results.add(result));

            assertTrue(MissingDomainFallbackManager.prepareWorldLevelAscension(scene, data));
            assertFalse(MissingDomainFallbackManager.prepareWorldLevelAscension(scene, data));
            var key = assertInstanceOf(EntityGadget.class, scene.getEntityByConfigId(9001, 220029901));
            assertTrue(assertInstanceOf(GadgetWorktop.class, key.getContent()).getWorktopOptions().contains(7));
            assertTrue(MissingDomainFallbackManager.handleSelectWorktopOption(scene, key, 7));
            assertNull(scene.getEntityById(key.getId()));

            for (int configId = 1001; configId <= 1005; configId++) {
                var monster = assertInstanceOf(EntityMonster.class,
                        scene.getEntityByConfigId(configId, 220029901));
                assertEquals(100, monster.getLevel());
                assertFalse(dungeon.isEnded());
                scene.getChallenge().onMonsterDeath(monster);
            }
            assertTrue(scene.getChallenge().isSuccess());
            assertTrue(dungeon.isFinishedSuccessfully());
            assertEquals(List.of(DungeonEndReason.COMPLETED), results);
        } finally {
            if (oldRule == null) rules.remove(36);
            else rules.put(36, oldRule);
            if (oldKey == null) gadgets.remove(70360010);
            else gadgets.put(70360010, oldKey);
            previousMonsters.forEach((id, old) -> {
                if (old == null) monsters.remove(id.intValue());
                else monsters.put(id.intValue(), old);
            });
            GameData.setConfigGlobalCombat(oldCombat);
        }
    }
}
