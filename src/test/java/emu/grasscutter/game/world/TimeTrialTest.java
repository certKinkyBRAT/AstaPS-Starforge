package emu.grasscutter.game.world;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.GadgetData;
import emu.grasscutter.game.dungeons.challenge.WorldChallenge;
import emu.grasscutter.game.dungeons.challenge.factory.TriggerInTimeChallengeFactoryHandler;
import emu.grasscutter.game.entity.*;
import emu.grasscutter.game.props.*;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.proto.ChallengeDataNotifyOuterClass.ChallengeDataNotify;
import emu.grasscutter.scripts.constants.EventType;
import emu.grasscutter.scripts.data.*;
import emu.grasscutter.server.packet.send.PacketChallengeDataNotify;
import emu.grasscutter.utils.JsonUtils;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
class TimeTrialTest {
    static class Arena extends TestWorld.TestScene {
        int now = 1000;
        final Map<Integer, Integer> hud = new HashMap<>();

        Arena() {
            super(TestWorld.create(new TestWorld.TestPlayer()), 3, SceneType.SCENE_WORLD);
        }

        @Override public int getSceneTimeSeconds() { return now; }

        @Override public void broadcastPacket(BasePacket packet) {
            if (packet instanceof PacketChallengeDataNotify) {
                var data = assertDoesNotThrow(() -> ChallengeDataNotify.parseFrom(packet.getData()));
                hud.put(data.getParamIndex(), data.getValue());
            }
        }

        @Override public void killEntity(GameEntity target, int attacker) {
            assertSame(target, getEntities().remove(target.getId()));
            kills++;
        }
    }

    Arena scene;
    SceneGroup group;

    @BeforeEach void init() {
        scene = new Arena();
        group = SceneGroup.of(133217283);
        group.timeTrial = true;
        group.gadgets = new HashMap<>();
    }

    WorldChallenge start(int id) {
        var trial = new TriggerInTimeChallengeFactoryHandler().build(56, id, 30, 2, 201, 2, scene, group);
        scene.setChallenge(trial);
        trial.start();
        return trial;
    }

    EntityGadget target(int config, int id) {
        var meta = new SceneGadget();
        meta.group = group;
        meta.gadget_id = id;
        meta.config_id = config;
        group.gadgets.put(config, meta);
        var defs = GameData.getGadgetDataMap();
        var old = defs.put(id, JsonUtils.decode("{id:" + id + ",type:'Gadget'}", GadgetData.class));
        try {
            var g = new EntityGadget(scene, id, new Position(3, 1, 0));
            g.setConfigId(config);
            g.setGroupId(group.id);
            scene.getEntities().put(g.getId(), g);
            return g;
        } finally {
            if (old == null) defs.remove(id);
            else defs.put(id, old);
        }
    }

    void death(WorldChallenge trial, int config, String tag) {
        var trigger = new SceneTrigger();
        trigger.setTag(tag);
        trigger.setCurrentGroup(group);
        trial.onGroupTriggerDeath(trigger, new ScriptArgs(group.id, EventType.EVENT_ANY_GADGET_DIE, config));
    }

    @Test void timerAndProgressStaySeparateAndIgnoreNonTargetsAndDuplicateTriggers() {
        var trial = start(201);
        target(1, 70360001);
        target(2, 70220005);
        target(3, 70290308);
        death(trial, 1, "201");
        death(trial, 2, "999");
        assertEquals(Map.of(1, 1030, 2, 0), scene.hud);
        death(trial, 2, "201");
        death(trial, 2, "201");
        assertEquals(Map.of(1, 1030, 2, 1), scene.hud);
        death(trial, 3, "201");
        assertTrue(trial.isSuccess());
        assertFalse(trial.inProgress());
    }

    @Test void hitNeedsActiveTrialAndMatchingLiveTarget() {
        var barrel = target(1, 70220043);
        assertFalse(TimeTrial.hit(barrel, 1, ElementType.Fire));
        start(201);
        assertFalse(TimeTrial.hit(target(2, 70360001), 1, ElementType.Fire));
        barrel.setGroupId(group.id + 1);
        assertFalse(TimeTrial.hit(barrel, 1, ElementType.Fire));
        barrel.setGroupId(group.id);
        assertTrue(TimeTrial.hit(barrel, 1, ElementType.Fire));
        assertFalse(TimeTrial.hit(barrel, 1, ElementType.Fire));
        assertEquals(1, scene.kills);
    }

    @Test void pickupsUseTheMatchingElementAndThreeDimensionalPath() {
        var trial = start(218);
        target(1, 70360094);
        target(2, 70290501);
        var start = new Position(0, 0, 0);
        TimeTrial.move(trial, start, new Position(30, 0, 0));
        TimeTrial.move(trial, new Position(0, 6, 0), new Position(7, 6, 0));
        assertEquals(0, scene.kills);
        TimeTrial.move(trial, start, new Position(7, 0, 0));
        assertEquals(1, scene.kills);
    }

    @Test void lateFinishFailsAndRetryGetsItsOwnCounter() {
        target(1, 70220045);
        target(2, 70220072);
        var first = start(201);
        death(first, 1, "201");
        scene.now += 31;
        death(first, 2, "201");
        assertFalse(first.isSuccess());
        assertFalse(first.inProgress());
        var second = start(201);
        death(second, 1, "201");
        assertEquals(1, second.getScore().get());
        scene.now += 31;
        second.onCheckTimeOut();
        assertFalse(second.inProgress());
        assertFalse(second.isSuccess());
    }
}
