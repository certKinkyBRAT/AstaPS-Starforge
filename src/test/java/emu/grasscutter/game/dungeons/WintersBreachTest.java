package emu.grasscutter.game.dungeons;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.GadgetData;
import emu.grasscutter.data.excels.dungeon.DungeonData;
import emu.grasscutter.data.excels.dungeon.DungeonPassConfigData;
import emu.grasscutter.data.excels.monster.MonsterData;
import emu.grasscutter.game.dungeons.enums.DungeonSubType;
import emu.grasscutter.game.dungeons.fallback.MissingDomainFallbackManager;
import emu.grasscutter.game.entity.EntityGadget;
import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.entity.gadget.GadgetRewardStatue;
import emu.grasscutter.game.props.SceneType;
import emu.grasscutter.game.systems.TestPlayers;
import emu.grasscutter.game.world.TestWorld;
import emu.grasscutter.game.world.World;
import emu.grasscutter.net.proto.VisionTypeOuterClass.VisionType;
import emu.grasscutter.scripts.ScriptLoader;
import emu.grasscutter.server.game.GameServer;
import emu.grasscutter.server.scheduler.ServerTaskScheduler;
import emu.grasscutter.utils.JsonUtils;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

@ExtendWith(ServerResourceFixture.class)
final class WintersBreachTest {
    @BeforeAll
    static void initializeLua() throws Exception {
        ScriptLoader.init();
    }

    @ParameterizedTest
    @CsvSource({
        "4719,40840,59,25131401 25131601 25131401,25131001 25131001",
        "4720,40841,69,25131601 25131601 25131601,25131201 25131201",
        "4721,40842,80,25132701 25132701,25133601 25132601",
        "4722,40843,90,20090101 20090101,20090101 20090101"
    })
    void nativeArenaLoadsBothWavesAndUnlocksOneTree(
            int id, int sceneId, int level, String first, String second) throws Exception {
        var data = JsonUtils.decode(
                "{id:%d,sceneId:%d,showLevel:%d,passCond:51,subType:'DUNGEON_SUB_RELIQUARY'}"
                        .formatted(id, sceneId, level), DungeonData.class);
        assertEquals(sceneId, DomainDungeonHelper.notifySceneId(sceneId));
        assertEquals(500, data.getStartPosition().getX(), 0.1);
        assertEquals(69.849, data.getStartPosition().getY(), 0.01);
        assertEquals(510.373, data.getStartPosition().getZ(), 0.01);
        assertEquals(180, data.getStartRotation().getY());

        int[] ids = Arrays.stream((first + " " + second).split(" ")).mapToInt(Integer::parseInt).toArray();
        int split = first.split(" ").length;
        int group = (200000 + sceneId) * 1000 + 1;
        var oldCombat = GameData.getConfigGlobalCombat();
        var server = TestPlayers.server();
        var scheduler = new ServerTaskScheduler();
        for (var name : new String[] {"scheduler", "dungeonSystem"}) {
            var field = GameServer.class.getDeclaredField(name);
            field.setAccessible(true);
            field.set(server, name.equals("scheduler") ? scheduler : new DungeonSystem(server));
        }
        var host = new TestPlayers.TestPlayer(server, 3);
        var scene = new TestWorld.TestScene(new World(host), sceneId, SceneType.SCENE_DUNGEON);
        var gadgets = GameData.getGadgetDataMap();
        var monsters = GameData.getMonsterDataMap();
        var rules = GameData.getDungeonPassConfigDataMap();
        var oldMonsters = new HashMap<Integer, MonsterData>();
        var oldRule = rules.put(51, JsonUtils.decode(
                "{id:51,conds:[{condType:'DUNGEON_COND_FINISH_CHALLENGE',param:[1,0,0]}]}",
                DungeonPassConfigData.class));
        var oldKey = gadgets.put(70360010, JsonUtils.decode("{id:70360010,type:'Worktop'}", GadgetData.class));
        var oldTree = gadgets.put(70340013, JsonUtils.decode("{id:70340013,type:'RewardStatue'}", GadgetData.class));
        try {
            for (int monster : Arrays.stream(ids).distinct().toArray()) {
                oldMonsters.put(monster, monsters.put(monster, JsonUtils.decode(
                        "{id:%d,hpBase:100,affix:[],propGrowCurves:[]}".formatted(monster), MonsterData.class)));
            }
            var ready = new CompletableFuture<Boolean>();
            scene.getScriptManager().whenInitialized(ready::complete);
            assertTrue(ready.get(5, TimeUnit.SECONDS));
            var run = new DungeonManager(scene, data);
            scene.setDungeonManager(run);
            MissingDomainFallbackManager.install(scene, data);
            scene.playerSceneInitialized(host);
            run.markDomainPrepared();
            scheduler.runTasks();
            scheduler.runTasks();
            var key = assertInstanceOf(EntityGadget.class, scene.getEntityByConfigId(9001, group));
            var tree = assertInstanceOf(EntityGadget.class, scene.getEntityByConfigId(4001, group + 3));
            assertEquals(500, key.getPosition().getX());
            assertEquals(500, key.getPosition().getZ());
            assertEquals(500, tree.getPosition().getX());
            assertEquals(455.8, tree.getPosition().getZ(), 0.01);
            assertEquals(key.getPosition().getY(), tree.getPosition().getY());
            assertInstanceOf(GadgetRewardStatue.class, tree.getContent());
            assertTrue(MissingDomainFallbackManager.handleSelectWorktopOption(scene, key, 7));
            assertEquals(300, scene.getChallenge().getTimeLimit());
            assertEquals(ids.length, scene.getChallenge().getGoal());
            for (int i = 0; i < ids.length; i++) {
                assertFalse(tree.isInteractEnabled());
                if (i < split) assertNull(scene.getEntityByConfigId(1001 + split, group));
                var monster = assertInstanceOf(EntityMonster.class, scene.getEntityByConfigId(1001 + i, group));
                assertEquals(ids[i], monster.getMonsterData().getId());
                assertEquals(level, monster.getLevel());
                scene.removeEntity(monster, VisionType.VisionType_VISION_REMOVE);
                scene.getChallenge().onMonsterDeath(monster);
                scheduler.runTasks();
                scheduler.runTasks();
            }
            assertTrue(run.isFinishedSuccessfully());
            assertTrue(tree.isInteractEnabled());
            assertEquals(401, tree.getState());
            assertEquals(1, scene.getEntities().size());
        } finally {
            oldMonsters.forEach((key, value) -> {
                if (value == null) monsters.remove(key.intValue());
                else monsters.put(key.intValue(), value);
            });
            if (oldRule == null) rules.remove(51);
            else rules.put(51, oldRule);
            if (oldKey == null) gadgets.remove(70360010);
            else gadgets.put(70360010, oldKey);
            if (oldTree == null) gadgets.remove(70340013);
            else gadgets.put(70340013, oldTree);
            GameData.setConfigGlobalCombat(oldCombat);
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {4719, 4720, 4721, 4722})
    void usesSnezhnayaPayoutWithOnlyTheNewSets(int id) throws Exception {
        var drops = new Gson().fromJson(Files.readString(Path.of("data", "DungeonDrop.json")), DungeonDrop[].class);
        var actual = Arrays.stream(drops).filter(d -> d.getDungeonId() == id).findFirst().orElseThrow().getDrops();
        var reference = Arrays.stream(drops).filter(d -> d.getDungeonId() == id - 16).findFirst().orElseThrow().getDrops();
        assertEquals(reference.size(), actual.size());
        for (int i = 0; i < actual.size(); i++) {
            var old = reference.get(i);
            var entry = actual.get(i);
            assertEquals(old.getCounts(), entry.getCounts());
            assertEquals(old.getProbabilities(), entry.getProbabilities());
            assertEquals(old.isMpDouble(), entry.isMpDouble());
            assertEquals(old.getItems().stream().map(n -> n >= 47000 ? n + 2000 : n).toList(), entry.getItems());
        }
        for (int rolls = 1; rolls <= 3; rolls++) {
            var items = DomainDropRoller.roll(id, DungeonSubType.DUNGEON_SUB_RELIQUARY, actual, rolls, false);
            int count = 0;
            for (var item : items) {
                if (item.getId() < 20000) continue;
                int family = item.getId() / 100;
                assertTrue(id <= 4720 ? family == 494 || family == 504 : family == 495 || family == 505);
                count++;
            }
            int min = id == 4719 ? 1 : id == 4720 ? 2 : 6;
            int max = id == 4719 ? 2 : id == 4720 ? 3 : 10;
            assertTrue(count >= min * rolls && count <= max * rolls);
        }
    }
}
