package emu.grasscutter.scripts;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.config.Configuration;
import emu.grasscutter.data.excels.quest.QuestData;
import emu.grasscutter.game.dungeons.challenge.ShogunTraining;
import emu.grasscutter.game.props.SceneType;
import emu.grasscutter.game.quest.InazumaStory;
import emu.grasscutter.game.quest.enums.QuestExec;
import emu.grasscutter.game.world.TestWorld;
import emu.grasscutter.scripts.data.SceneGroup;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
class InazumaStoryTest {
    private TestWorld.TestScene scene(int id) {
        return new TestWorld.TestScene(TestWorld.create(new TestWorld.TestPlayer()), id,
                id == 3 ? SceneType.SCENE_WORLD : SceneType.SCENE_DUNGEON);
    }

    @Test
    void storyGatesRequireTheTeahouseAndKeepAlternativeEndings() {
        assertEquals(200711, InazumaStory.predecessor(1200401, 0));
        assertEquals(200711, InazumaStory.predecessor(1201001, 0));
        assertEquals(1200507, InazumaStory.predecessor(1200517, 0));
        assertEquals(1200511, InazumaStory.predecessor(1200514, 0));
        assertEquals(0, InazumaStory.predecessor(1200601, 0));
        assertEquals(0, InazumaStory.predecessor(200805, 0));
        assertEquals(1200702, InazumaStory.predecessor(1200703, 1200710));
        assertEquals(1200703, InazumaStory.predecessor(1200710, 1200711));
        assertEquals(1200703, InazumaStory.predecessor(1200711, 1200702));
        assertEquals(0, InazumaStory.predecessor(1200703, 1200702));
    }

    @Test
    void emptyActionsSelectTheNativeSuitesAndPreserveNewerData() {
        var nativeActions = List.of(new QuestData.QuestExecParam());
        assertSame(nativeActions, InazumaStory.begin(201602, nativeActions));
        assertTrue(InazumaStory.begin(201601, List.of()).isEmpty());
        int[][] cases = {{200502,133221001,2},{200918,133212160,1},{201309,133209024,1},
                {200907,133212144,2},{200928,133212144,3},{200930,133212144,4},
                {201401,133211001,1},{201602,133220353,2},{201603,133220353,3},
                {1200703,133220078,2},{800704,166001127,1},{800707,166001130,1}};
        for (var row : cases) {
            var a = InazumaStory.begin(row[0], List.of()).getFirst();
            assertEquals(QuestExec.QUEST_EXEC_REFRESH_GROUP_SUITE, a.getType());
            assertArrayEquals(new String[] {row[0] / 100 == 8007 ? "6" : "3", row[1]+","+row[2]}, a.getParam());
        }
    }

    @Test
    void dialogueFinishesBeforeSignoraAndEiSpawnsOnlyAtBattleStart() {
        assertTrue(InazumaStory.begin(201901, List.of()).isEmpty());
        assertTrue(InazumaStory.begin(202003, List.of()).isEmpty());
        var signora = InazumaStory.finish(201901, List.of()).getFirst();
        var ei = InazumaStory.begin(202004, List.of()).getFirst();
        assertEquals(QuestExec.QUEST_EXEC_NOTIFY_GROUP_LUA, signora.getType());
        assertArrayEquals(new String[] {"20114","220114001"}, signora.getParam());
        assertEquals(QuestExec.QUEST_EXEC_NOTIFY_GROUP_LUA, ei.getType());
        assertArrayEquals(new String[] {"20117","220117001"}, ei.getParam());
    }

    @Test
    void transformationNeedsTheMatchingAcknowledgement() {
        var m = scene(20114).getScriptManager();
        var axis = new SceneTimeAxis(m, 220114001, "MovieEventSolo", new int[] {2}, false);
        m.registerCutscene(201901, 220114001);
        m.finishCutscene(25);
        for (int i = 0; i <= 2000 / Math.max(1, Configuration.GAME_INFO.tickRateMs); i++)
            assertFalse(axis.tick());
        m.finishCutscene(201901);
        assertTrue(axis.tick());
    }

    private ShogunTraining start(int seconds, int limit) {
        var scene = scene(3);
        var lib = new ScriptLib();
        lib.setSceneScriptManager(scene.getScriptManager());
        lib.setCurrentGroup(SceneGroup.of(133220353));
        assertEquals(0, lib.CreateFatherChallenge(20010010, 2001001, seconds, null));
        assertEquals(1, lib.StartFatherChallenge(20010010));
        assertEquals(0, lib.AttachChildChallenge(20010010, 20010030, 2001003,
                new int[] {3,777,1,0,0}, null, null));
        assertEquals(0, lib.AttachChildChallenge(20010010, 20010020, 2001002,
                new int[] {3,666,limit,0,0}, null, null));
        assertEquals(0, lib.StartFatherChallenge(20010010));
        return assertInstanceOf(ShogunTraining.class, scene.getChallenge());
    }

    @Test
    void onlyTheCurrentTrainingGroupCanAdvanceTheChallenge() {
        var scene = scene(3);
        var lib = new ScriptLib();
        lib.setSceneScriptManager(scene.getScriptManager());
        var group = SceneGroup.of(ShogunTraining.GROUP);
        lib.setCurrentGroup(group);
        assertEquals(0, lib.CreateFatherChallenge(ShogunTraining.PARENT, 2001001, 70, null));
        lib.setCurrentGroup(SceneGroup.of(ShogunTraining.GROUP));
        assertEquals(1, lib.AttachChildChallenge(ShogunTraining.PARENT, 20010020, 2001002,
                new int[] {3, 666, 10, 0, 0}, null, null));
        lib.setCurrentGroup(group);
        assertEquals(0, lib.AttachChildChallenge(ShogunTraining.PARENT, 20010020, 2001002,
                new int[] {3, 666, 10, 0, 0}, null, null));
        assertEquals(0, lib.AttachChildChallenge(ShogunTraining.PARENT, 20010030, 2001003,
                new int[] {3, 777, 1, 0, 0}, null, null));
        lib.removeCurrentGroup();
        assertEquals(1, lib.StartFatherChallenge(ShogunTraining.PARENT));
        lib.setCurrentGroup(group);
        assertEquals(0, lib.StartFatherChallenge(ShogunTraining.PARENT));
        lib.removeCurrentGroup();
        assertEquals(1, lib.StopChallenge(20010020, 1));
        assertEquals(1, lib.StopChallenge(ShogunTraining.PARENT, 1));
        assertTrue(scene.getChallenge().inProgress());
        lib.setCurrentGroup(group);
        assertEquals(0, lib.StopChallenge(20010020, 1));
        assertEquals(0, lib.StopChallenge(20010030, 1));
        assertTrue(scene.getChallenge().isSuccess());
    }

    @Test
    void hitLimitsAreTenAndThreeAndOneDuringTheFinalAttack() {
        for (int limit : new int[] {10,3}) {
            var run = start(limit == 10 ? 70 : 95, limit);
            for (int i=1; i<limit; i++) run.hit();
            assertTrue(run.inProgress());
            run.hit();
            assertFalse(run.inProgress());
            assertFalse(run.isSuccess());
            assertEquals(1, run.stopChild(20010030,1));
        }
        var run = start(70,10);
        assertEquals(0, run.stopChild(20010020,1));
        run.hit();
        assertFalse(run.inProgress());
        assertFalse(run.isSuccess());
    }

    @Test
    void finalMarkerCannotSkipTheDodgePeriodOrAwardCreditTwice() {
        var run = start(95,3);
        assertEquals(1, run.stopChild(20010030,1));
        run.hit();
        assertEquals(0, run.stopChild(20010020,1));
        assertTrue(run.inProgress());
        assertEquals(0, run.stopChild(20010030,1));
        assertTrue(run.isSuccess());
        assertEquals(1, run.stopChild(20010030,1));
    }
}
