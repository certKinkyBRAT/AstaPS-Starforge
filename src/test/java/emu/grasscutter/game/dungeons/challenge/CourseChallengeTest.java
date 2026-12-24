package emu.grasscutter.game.dungeons.challenge;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.game.props.SceneType;
import emu.grasscutter.game.world.*;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.scripts.constants.EventType;
import emu.grasscutter.scripts.data.*;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
class CourseChallengeTest {
    static class CourseScene extends TestWorld.TestScene {
        int now = 100;
        CourseScene() { super(TestWorld.create(new TestWorld.TestPlayer()), 3, SceneType.SCENE_WORLD); }
        @Override public int getSceneTimeSeconds() { return now; }
        @Override public void broadcastPacket(BasePacket packet) {}
    }

    @Test
    void onlyMatchingFinishRegionCompletesFlight() {
        var scene = new CourseScene();
        var group = SceneGroup.of(133001435);
        group.timeTrial = true;
        var course = new CourseChallenge(scene, group, 2008, 2008, 181);
        scene.setChallenge(course);
        assertEquals(1, course.attach(2010, 2010, new int[]{0,2,888}));
        assertEquals(0, course.attach(2010, 2010, new int[]{0,2,888,5}));
        course.start();
        assertFalse(course.inProgress());
        assertEquals(0, course.attach(2009, 2009, new int[]{0,4,666,1}));
        course.start();
        assertTrue(course.inProgress());
        var finish = new SceneTrigger();
        finish.setCurrentGroup(group);
        finish.setTag("666");
        course.onGroupTriggerDeath(finish, new ScriptArgs(group.id, EventType.EVENT_ANY_GADGET_DIE));
        course.onGroupTriggerDeath(finish, new ScriptArgs(133107134, EventType.EVENT_ENTER_REGION));
        assertTrue(course.inProgress());
        course.onGroupTriggerDeath(finish, new ScriptArgs(group.id, EventType.EVENT_ENTER_REGION));
        assertTrue(course.isSuccess());
        assertEquals(0, course.coins());
    }

    @Test
    void enteringAfterDeadlineFailsParkourEvenBeforeNextTick() {
        var scene = new CourseScene();
        var group = SceneGroup.of(133001080);
        group.timeTrial = true;
        var course = new CourseChallenge(scene, group, 2010050, 1, 300);
        scene.setChallenge(course);
        assertEquals(0, course.attach(101, 2010051, new int[]{4,666,1,1}));
        assertEquals(0, course.attach(102, 2010052, new int[]{3,888,93}));
        course.start();
        assertTrue(course.inProgress());
        scene.now += 301;
        var finish = new SceneTrigger();
        finish.setCurrentGroup(group);
        finish.setTag("666");
        course.onGroupTriggerDeath(finish, new ScriptArgs(group.id, EventType.EVENT_ENTER_REGION));
        assertFalse(course.inProgress());
        assertFalse(course.isSuccess());
    }

    @Test
    void housekeepingNeedsTheHostAndSixClearedShrubs() {
        var scene = new CourseScene();
        var host = scene.getHost();
        host.setScene(scene);
        var guest = new TestWorld.TestPlayer();
        guest.setScene(scene);
        var group = SceneGroup.of(133220675);
        scene.getScriptManager().getCachedGroupInstances().put(group.id, new SceneGroupInstance(group, host));
        var trial = new WorldChallenge(scene, group, 253, 666, List.of(62), 62, 10, List.of());
        scene.setChallenge(trial);
        trial.start();
        var vars = scene.getScriptManager().getVariables(group.id);
        vars.put("variable1", 5);
        TimeTrial.finishHousekeeping(host);
        assertTrue(trial.inProgress());
        vars.put("variable1", 6);
        TimeTrial.finishHousekeeping(guest);
        assertTrue(trial.inProgress());
        TimeTrial.finishHousekeeping(host);
        assertTrue(trial.isSuccess());
    }
}
