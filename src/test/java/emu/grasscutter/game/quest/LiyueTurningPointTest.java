package emu.grasscutter.game.quest;

import static emu.grasscutter.config.Configuration.*;
import static emu.grasscutter.game.quest.enums.QuestState.*;
import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.binout.ScenePointEntry;
import emu.grasscutter.data.common.PointData;
import emu.grasscutter.data.excels.dungeon.DungeonData;
import emu.grasscutter.data.excels.quest.QuestData;
import emu.grasscutter.game.dungeons.DomainDungeonHelper;
import emu.grasscutter.game.dungeons.DungeonManager;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.SceneType;
import emu.grasscutter.game.quest.content.ContentEnterMyWorld;
import emu.grasscutter.game.quest.enums.QuestContent;
import emu.grasscutter.game.world.TestWorld;
import emu.grasscutter.utils.JsonUtils;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
class LiyueTurningPointTest {
    private boolean scripts, quests;
    private TestWorld.TestPlayer player;
    private TestWorld world;
    private GameQuest talk;

    @BeforeEach
    void setUp() {
        scripts = SERVER.game.enableScriptInBigWorld;
        quests = GAME_OPTIONS.questing.enabled;
        SERVER.game.enableScriptInBigWorld = false;
        GAME_OPTIONS.questing.enabled = true;
        player = new TestWorld.TestPlayer();
        world = TestWorld.create(player);
        var golden = new GameMainQuest(player, 1023);
        player.getQuestManager().getMainQuests().put(1023, golden);
        talk = step(golden, 102305, "{type:'QUEST_CONTENT_COMPLETE_TALK',param:[102305,0]}");
        talk.setState(QUEST_STATE_FINISHED);
    }

    @AfterEach
    void restore() {
        SERVER.game.enableScriptInBigWorld = scripts;
        GAME_OPTIONS.questing.enabled = quests;
    }

    private static GameQuest step(GameMainQuest parent, int id, String condition) {
        var data = JsonUtils.decode("{mainId:" + parent.getParentQuestId() + ",subId:" + id
                + ",acceptCond:[],failCond:[],finishCond:[" + condition + "]}", QuestData.class);
        var step = new GameQuest(parent, data);
        parent.getChildQuests().put(id, step);
        return step;
    }

    @Test
    void onlyTheActivePostChildeTransferMayCrossDungeons() {
        var scene = new TestWorld.TestScene(world, 20101, SceneType.SCENE_DUNGEON);
        player.setScene(scene);
        player.setSceneId(20101);
        scene.setDungeonManager(new DungeonManager(scene,
                JsonUtils.decode("{id:101,sceneId:20101}", DungeonData.class)));
        var main = new GameMainQuest(player, 1024);
        player.getQuestManager().getMainQuests().put(1024, main);
        var entry = step(main, 102401, "{type:'QUEST_CONTENT_ENTER_DUNGEON',param:[102,185]}");
        var door = JsonUtils.decode("{$type:'DungeonEntry',dungeonIds:[102]}", PointData.class);
        door.setId(185);
        int key = (3 << 16) + 185;
        var points = GameData.getScenePointEntryMap();
        var dungeons = GameData.getDungeonDataMap();
        var oldPoint = points.put(key, new ScenePointEntry(3, door));
        var oldDungeon = dungeons.put(102, JsonUtils.decode("{id:102,sceneId:1051}", DungeonData.class));
        try {
            SERVER.game.enableScriptInBigWorld = true;
            player.getQuestGlobalVariables().put(10009, 1);
            assertFalse(DomainDungeonHelper.canEnterDungeonFromOpenWorld(player, 185, 102));
            entry.setState(QUEST_STATE_UNFINISHED);
            assertTrue(DomainDungeonHelper.canEnterDungeonFromOpenWorld(player, 185, 102));
            assertFalse(DomainDungeonHelper.canEnterDungeonFromOpenWorld(player, 183, 102));
            talk.setState(QUEST_STATE_UNFINISHED);
            assertFalse(DomainDungeonHelper.canEnterDungeonFromOpenWorld(player, 185, 102));
            talk.setState(QUEST_STATE_FINISHED);
            player.getQuestGlobalVariables().put(10009, 2);
            assertFalse(DomainDungeonHelper.canEnterDungeonFromOpenWorld(player, 185, 102));
            player.getQuestGlobalVariables().put(10009, 1);
            scene.setDungeonManager(null);
            assertFalse(DomainDungeonHelper.canEnterDungeonFromOpenWorld(player, 185, 102));
        } finally {
            if (oldPoint == null) points.remove(key); else points.put(key, oldPoint);
            if (oldDungeon == null) dungeons.remove(102); else dungeons.put(102, oldDungeon);
        }
    }

    @Test
    void beishtAcceptsTheCutsceneAndRetryMarkerOnlyDuringTheEntryStep() {
        player.setScene(new TestWorld.TestScene(world, 3, SceneType.SCENE_WORLD));
        player.setSceneId(3);
        var main = new GameMainQuest(player, 11015);
        player.getQuestManager().getMainQuests().put(11015, main);
        var guide = step(main, 1101506, "{type:'QUEST_CONTENT_COMPLETE_TALK',param:[1101502,0]}");
        var entry = step(main, 1101509, "{type:'QUEST_CONTENT_ENTER_DUNGEON',param:[1126,461]}");
        var door = JsonUtils.decode("""
                {$type:'DungeonEntry',dungeonIds:[1126],pos:{x:-464.3237,y:201.3633,z:-823.3459}}
                """, PointData.class);
        door.setId(461);
        int key = (3 << 16) + 461;
        var points = GameData.getScenePointEntryMap();
        var dungeons = GameData.getDungeonDataMap();
        var oldPoint = points.put(key, new ScenePointEntry(3, door));
        var oldDungeon = dungeons.put(1126, JsonUtils.decode("{id:1126,sceneId:20120}", DungeonData.class));
        var quests = GameData.getQuestDataMap();
        var oldGuide = quests.put(1101506, guide.getQuestData());
        var oldEntry = quests.put(1101509, entry.getQuestData());
        try {
            SERVER.game.enableScriptInBigWorld = true;
            player.getPosition().set(-778.075f, 301.118f, 405.67f);
            entry.setState(QUEST_STATE_UNFINISHED);
            assertFalse(DomainDungeonHelper.canEnterDungeonFromOpenWorld(player, 461, 1126));
            assertFalse(BeishtTransfer.ready(entry));
            guide.setState(QUEST_STATE_FINISHED);
            assertTrue(DomainDungeonHelper.canEnterDungeonFromOpenWorld(player, 461, 1126));
            assertTrue(BeishtTransfer.ready(entry));
            player.getPosition().set(-771.801f, 301.17f, 396.435f);
            assertFalse(BeishtTransfer.ready(entry));
            player.getPosition().set(-792.1946f, 237.45757f, 414.1063f);
            assertFalse(BeishtTransfer.ready(entry));
            assertTrue(DomainDungeonHelper.canEnterDungeonFromOpenWorld(player, 461, 1126));
            player.getForceLockedScenePoints(3).add(461);
            player.getPosition().set(-778.075f, 301.118f, 405.67f);
            assertFalse(BeishtTransfer.ready(entry));
            assertFalse(DomainDungeonHelper.canEnterDungeonFromOpenWorld(player, 461, 1126));
            player.getForceLockedScenePoints(3).remove(461);
            player.getPosition().set(-792f, 270f, 414f);
            assertFalse(DomainDungeonHelper.canEnterDungeonFromOpenWorld(player, 461, 1126));
            player.getPosition().set(-793f, 237f, 414f);
            entry.setState(QUEST_STATE_FINISHED);
            assertFalse(DomainDungeonHelper.canEnterDungeonFromOpenWorld(player, 461, 1126));
            player.getPosition().set(-778.075f, 301.118f, 405.67f);
            assertFalse(BeishtTransfer.ready(entry));
        } finally {
            if (oldPoint == null) points.remove(key); else points.put(key, oldPoint);
            if (oldDungeon == null) dungeons.remove(1126); else dungeons.put(1126, oldDungeon);
            if (oldGuide == null) quests.remove(1101506); else quests.put(1101506, oldGuide);
            if (oldEntry == null) quests.remove(1101509); else quests.put(1101509, oldEntry);
        }
    }

    @Test
    void guideRetryAtTheDialoguePositionSurvivesLoginWithoutOpeningRemoteAccess() {
        player.setScene(new TestWorld.TestScene(world, 3, SceneType.SCENE_WORLD));
        player.setSceneId(3);
        player.getPosition().set(-660.073f, 257.62515f, 416.58f);
        var main = new GameMainQuest(player, 1024);
        player.getQuestManager().getMainQuests().put(1024, main);
        var guide = step(main, 102408, "{type:'QUEST_CONTENT_COMPLETE_TALK',param:[102408,0]}");
        var entry = step(main, 102401, "{type:'QUEST_CONTENT_ENTER_DUNGEON',param:[102,185]}");
        var arrival = step(main, 102407, "{type:'QUEST_CONTENT_ENTER_MY_WORLD',param:[3,0]}");
        var worldEntry = arrival.getQuestData().getFinishCond().getFirst();
        var door = JsonUtils.decode("""
                {$type:'DungeonEntry',dungeonIds:[102],pos:{x:-512.8938,y:209.7568,z:306.6029}}
                """, PointData.class);
        door.setId(185);
        int key = (3 << 16) + 185;
        var points = GameData.getScenePointEntryMap();
        var dungeons = GameData.getDungeonDataMap();
        var oldPoint = points.put(key, new ScenePointEntry(3, door));
        var oldDungeon = dungeons.put(102, JsonUtils.decode("{id:102,sceneId:1051}", DungeonData.class));
        try {
            SERVER.game.enableScriptInBigWorld = true;
            player.getQuestGlobalVariables().put(10009, 1);
            entry.setState(QUEST_STATE_UNFINISHED);
            assertFalse(DomainDungeonHelper.canEnterDungeonFromOpenWorld(player, 185, 102));
            guide.setState(QUEST_STATE_FINISHED);
            assertNull(main.resumeOnLogin());
            assertEquals(QUEST_STATE_FINISHED, guide.getState());
            assertEquals(QUEST_STATE_UNFINISHED, entry.getState());
            assertFalse(new ContentEnterMyWorld().execute(entry, worldEntry, "", 3));
            assertTrue(new ContentEnterMyWorld().execute(arrival, worldEntry, "", 3));
            assertTrue(DomainDungeonHelper.canEnterDungeonFromOpenWorld(player, 185, 102));
            player.getForceLockedScenePoints(3).add(185);
            assertFalse(DomainDungeonHelper.canEnterDungeonFromOpenWorld(player, 185, 102));
            player.getForceLockedScenePoints(3).remove(185);
            entry.setState(QUEST_STATE_FINISHED);
            assertFalse(DomainDungeonHelper.canEnterDungeonFromOpenWorld(player, 185, 102));
            entry.setState(QUEST_STATE_UNFINISHED);
            player.getPosition().set(-660f, 290f, 416f);
            assertFalse(DomainDungeonHelper.canEnterDungeonFromOpenWorld(player, 185, 102));
            assertTrue(new ContentEnterMyWorld().execute(entry, worldEntry, "", 3));
            player.getPosition().set(door.getPos());
            assertTrue(DomainDungeonHelper.canEnterDungeonFromOpenWorld(player, 185, 102));
        } finally {
            if (oldPoint == null) points.remove(key); else points.put(key, oldPoint);
            if (oldDungeon == null) dungeons.remove(102); else dungeons.put(102, oldDungeon);
        }
    }

    @Test
    void delayedRollbackRechecksOnlyTheLoadedOverworldOnce() throws Exception {
        player.setScene(new TestWorld.TestScene(world, 3, SceneType.SCENE_WORLD));
        player.setSceneId(3);
        player.getQuestGlobalVariables().put(10009, 2);
        var system = new QuestSystem(null);
        var main = new GameMainQuest(player, 1024) {
            int returns;
            @Override public void tryFinishSubQuests(QuestContent event, String text, int... params) {
                returns++;
                var step = getChildQuestById(102407);
                if (updateContentProgress(system, step, step.getQuestData().getFinishCond(),
                        step.getFinishProgressList(), event, text, params))
                    step.setState(QUEST_STATE_FINISHED);
            }
        };
        player.getQuestManager().getMainQuests().put(1024, main);
        var arrival = step(main, 102407, "{type:'QUEST_CONTENT_ENTER_MY_WORLD',param:[3,0]}");
        arrival.setState(QUEST_STATE_UNFINISHED);
        SERVER.game.enableScriptInBigWorld = true;
        LiyueTurningPoint.recheckReturn(arrival);
        assertEquals(0, main.returns);
        player.setSceneLoadState(Player.SceneLoadState.LOADED);
        player.getQuestManager().checkQuestAlreadyFulfilled(arrival);
        QuestManager.eventExecutor.submit(() -> {}).get(10, TimeUnit.SECONDS);
        assertEquals(QUEST_STATE_FINISHED, arrival.getState());
        LiyueTurningPoint.recheckReturn(arrival);
        assertEquals(1, main.returns);
    }
}
