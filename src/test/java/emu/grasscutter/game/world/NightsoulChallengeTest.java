package emu.grasscutter.game.world;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.GadgetData;
import emu.grasscutter.data.excels.achievement.AchievementData;
import emu.grasscutter.data.excels.monster.MonsterData;
import emu.grasscutter.game.achievement.*;
import emu.grasscutter.game.entity.*;
import emu.grasscutter.game.props.SceneType;
import emu.grasscutter.game.props.WatcherTriggerType;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.proto.AchievementOuterClass.Achievement.Status;
import emu.grasscutter.utils.JsonUtils;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
class NightsoulChallengeTest {
    private static final int ALL = 81578;
    private static final int CAPYBARA = 82235;
    private static final class Participant extends TestWorld.TestPlayer {
        final TestAchievements progress = new TestAchievements(this);
        @Override public TestAchievements getAchievements() { return progress; }
    }

    private final Participant host = new Participant();
    private final TestWorld world = TestWorld.create(host);
    private final TestWorld.TestScene scene = new TestWorld.TestScene(world, 3, SceneType.SCENE_WORLD) {
        @Override public void broadcastPacket(BasePacket packet) {}
        @Override public void addEntity(GameEntity entity) { getEntities().put(entity.getId(), entity); }
        @Override public void killEntity(GameEntity entity, int attackerId) {
            getLocalLegends().onMonsterDeath(this, (EntityMonster) entity);
            getEntities().remove(entity.getId());
        }
    };
    private final LocalLegends legends = scene.getLocalLegends();
    private final List<Runnable> cleanup = new ArrayList<>();

    private <T> void install(Map<Integer, T> data, int id, T value) {
        T previous = data.put(id, value);
        cleanup.add(() -> {
            if (previous == null) data.remove(id);
            else data.put(id, previous);
        });
    }

    @BeforeEach
    void setup() {
        install(GameData.getSceneDataMap(), 3, scene.getSceneData());
        install(GameData.getGadgetDataMap(), 73002109,
                JsonUtils.decode("{id:73002109,type:UIInteractGadget}", GadgetData.class));
        install(GameData.getGadgetDataMap(), 70360002,
                JsonUtils.decode("{id:70360002,type:Worktop}", GadgetData.class));
        install(GameData.getAchievementDataMap(), ALL, JsonUtils.decode(
                "{id:81578,progress:1,triggerConfig:{triggerType:TRIGGER_GROUP_NOTIFY,paramList:['6244,3,1']}}",
                AchievementData.class));
        for (var trial : LocalLegends.TRIALS) {
            int monster = trial.monster();
            install(GameData.getMonsterDataMap(), monster, JsonUtils.decode(
                    "{id:" + monster + ",hpBase:500,hpDrops:[],affix:[2101],type:MONSTER_ORDINARY}", MonsterData.class));
            int first = trial.challenge().defeat;
            var group = List.of(first, first + 1, first + 2);
            for (int id : group) {
                install(GameData.getAchievementDataMap(), id, JsonUtils.decode(
                        "{id:" + id + ",progress:1,groupAchievementIdList:" + group
                        + ",triggerConfig:{triggerType:TRIGGER_COMBAT_CONFIG_COMMON,paramList:['Watcher']}}",
                        AchievementData.class));
            }
        }
        host.setScene(scene);
        scene.getPlayers().add(host);
        world.transferResult = true;
        world.transferEffect = (player, props) -> player.getPosition().set(props.getTeleportTo());
    }

    @AfterEach
    void restore() {
        cleanup.forEach(Runnable::run);
    }

    private EntityMonster enter(Participant player, LocalLegends.Trial trial) {
        var entry = new EntityGadget(scene, 73002109, new Position(player.getPosition()));
        entry.setGroupId(trial.portal());
        assertTrue(legends.interact(player, entry, null));
        legends.tick(scene);
        return (EntityMonster) scene.getEntityByConfigId(trial.config(), trial.group());
    }

    private void exit() {
        assertTrue(legends.interact(host, (EntityGadget) scene.getEntityByConfigId(990001, 133501980), null));
        legends.tick(scene);
    }

    private void report(int id) {
        AchievementWatchers.onWatcherEvent(host, id, 1);
    }

    @Test
    void twelveDistinctDefeatsIncludingClaimedTiersUnlockAllTotemsOnce() {
        report(ALL);
        AchievementWatchers.onTypeEvent(host, WatcherTriggerType.TRIGGER_GROUP_NOTIFY.getValue(), List.of(), 1);
        AchievementWatchers.onTypeEvent(host, WatcherTriggerType.TRIGGER_COMBAT_CONFIG_COMMON.getValue(), List.of(), 1);
        assertEquals(0, host.progress.saves);
        var seen = new HashSet<Integer>();
        for (var trial : LocalLegends.TRIALS) {
            int first = trial.challenge().defeat;
            assertTrue(seen.add(first));
            var boss = enter(host, trial);
            report(first);
            report(first + 1);
            assertFalse(host.progress.isFinished(first));
            boss.damage(1000);
            assertTrue(host.progress.isRewardLeft(first));
            report(first + 1);
            report(first + 2);
            legends.onMonsterDeath(scene, boss);
            assertFalse(host.progress.isFinished(first + 1));
            assertFalse(host.progress.isFinished(first + 2));
            assertEquals(seen.size() == 12, host.progress.isFinished(ALL));
            host.progress.getAchievement(first).setStatus(Status.Status_REWARD_TAKEN);
            exit();
        }
        assertEquals(12, seen.size());
        assertTrue(host.progress.isRewardLeft(ALL));
        assertEquals(13, host.progress.getFinishedAchievementNum());
        assertEquals(13, host.progress.saves);
    }

    @Test
    void eachSpecialTierRequiresItsOwnReportAndItsOwnKillInEitherPacketOrder() {
        for (var trial : LocalLegends.TRIALS) {
            int first = trial.challenge().defeat;
            enter(host, trial).damage(1000);
            exit();
            var pending = AchievementWatchers.unfinishedIds(host.progress);
            assertTrue(pending.contains(first + 1));
            assertFalse(pending.contains(first + 2));
            enter(host, trial).damage(1000);
            report(first + 2);
            exit();
            assertFalse(host.progress.isFinished(first + 1));
            var second = enter(host, trial);
            report(first + 1);
            assertFalse(host.progress.isFinished(first + 1));
            second.damage(1000);
            report(first + 2);
            assertTrue(host.progress.isRewardLeft(first + 1));
            assertFalse(host.progress.isFinished(first + 2));
            exit();
            enter(host, trial).damage(1000);
            assertFalse(host.progress.isFinished(first + 2));
            report(first + 2);
            report(first + 2);
            assertTrue(host.progress.isRewardLeft(first + 2));
            exit();
        }
        assertEquals(37, host.progress.getFinishedAchievementNum());
        assertEquals(37, host.progress.saves);
    }

    @Test
    void wrongMonsterAbandonedRunAndLateReportsCannotAdvanceNextEncounter() {
        var trial = LocalLegends.trial(133503086, 73002109);
        var boss = enter(host, trial);
        var copy = new EntityMonster(scene, boss.getMonsterData(), boss.getPosition(), new Position(), 36);
        copy.setGroupId(boss.getGroupId());
        copy.setConfigId(boss.getConfigId());
        scene.addEntity(copy);
        copy.damage(1000);
        legends.onMonsterDeath(scene, boss);
        assertFalse(host.progress.isFinished(CAPYBARA));
        boss.damage(1000);
        exit();
        enter(host, trial);
        report(CAPYBARA + 1);
        exit();
        enter(host, trial).damage(1000);
        report(82233);
        exit();
        report(CAPYBARA + 1);
        assertTrue(host.progress.isRewardLeft(CAPYBARA));
        assertEquals(1, host.progress.saves);
    }

    @Test
    void loginRecognizesPreviousClearsWithoutReopeningRewards() {
        for (var trial : LocalLegends.TRIALS) host.progress.grant(trial.challenge().defeat);
        var first = host.progress.getAchievement(CAPYBARA);
        first.setStatus(Status.Status_REWARD_TAKEN);
        assertFalse(host.progress.isFinished(ALL));
        host.progress.onLogin(host);
        assertTrue(host.progress.isRewardLeft(ALL));
        host.progress.getAchievement(ALL).setStatus(Status.Status_REWARD_TAKEN);
        host.progress.onLogin(host);
        assertFalse(host.progress.isRewardLeft(ALL));
        assertFalse(host.progress.isRewardLeft(CAPYBARA));
        assertEquals(13, host.progress.getFinishedAchievementNum());
    }

    @Test
    void eachParticipantHasAnIndependentTierAndDistantPlayersGetNothing() {
        var trial = LocalLegends.trial(133503086, 73002109);
        var guest = new Participant();
        var remote = new Participant();
        for (var player : List.of(guest, remote)) {
            player.setScene(scene);
            scene.getPlayers().add(player);
        }
        guest.progress.grant(CAPYBARA);
        var boss = enter(host, trial);
        assertSame(boss, enter(guest, trial));
        AchievementWatchers.onWatcherEvent(guest, CAPYBARA + 1, 1);
        boss.damage(1000);
        assertTrue(host.progress.isRewardLeft(CAPYBARA));
        assertFalse(host.progress.isFinished(CAPYBARA + 1));
        assertTrue(guest.progress.isRewardLeft(CAPYBARA + 1));
        assertFalse(remote.progress.isFinished(CAPYBARA));
    }
}
