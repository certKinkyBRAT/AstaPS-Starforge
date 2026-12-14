package emu.grasscutter.game.dungeons;

import static emu.grasscutter.game.dungeons.enums.DungeonPassConditionType.DUNGEON_COND_FINISH_QUEST;
import static emu.grasscutter.game.props.FightProperty.FIGHT_PROP_CUR_HP;
import static emu.grasscutter.game.props.FightProperty.FIGHT_PROP_MAX_HP;
import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.GadgetData;
import emu.grasscutter.data.excels.dungeon.DungeonData;
import emu.grasscutter.data.excels.dungeon.DungeonPassConfigData;
import emu.grasscutter.data.excels.monster.MonsterData;
import emu.grasscutter.game.dungeons.challenge.WorldChallenge;
import emu.grasscutter.game.dungeons.challenge.trigger.ChallengeTrigger;
import emu.grasscutter.game.dungeons.challenge.trigger.GuardTrigger;
import emu.grasscutter.game.dungeons.challenge.trigger.InTimeTrigger;
import emu.grasscutter.game.dungeons.challenge.trigger.KillMonsterCountTrigger;
import emu.grasscutter.game.dungeons.challenge.trigger.KillMonsterTimeIncTrigger;
import emu.grasscutter.game.dungeons.dungeon_results.BaseDungeonResult.DungeonEndReason;
import emu.grasscutter.game.entity.EntityGadget;
import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.SceneType;
import emu.grasscutter.game.systems.TestPlayers;
import emu.grasscutter.game.tower.TowerManager;
import emu.grasscutter.game.world.Position;
import emu.grasscutter.game.world.TestWorld;
import emu.grasscutter.game.world.World;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.proto.ChallengeDataNotifyOuterClass.ChallengeDataNotify;
import emu.grasscutter.scripts.ScriptLib;
import emu.grasscutter.scripts.ScriptLoader;
import emu.grasscutter.scripts.data.SceneGroup;
import emu.grasscutter.server.game.GameServer;
import emu.grasscutter.server.packet.send.PacketChallengeDataNotify;
import emu.grasscutter.server.packet.send.PacketDungeonChallengeFinishNotify;
import emu.grasscutter.server.packet.send.PacketDungeonChallengeBeginNotify;
import emu.grasscutter.server.packet.send.PacketTowerCurLevelRecordChangeNotify;
import emu.grasscutter.utils.JsonUtils;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
final class DungeonAndChallengeLifecycleTest {
    private final GameServer server = TestPlayers.server();
    private final Player host = new TestPlayers.TestPlayer(server, 992091);
    private final RecordingScene scene = new RecordingScene(new World(host));

    @BeforeAll
    static void initializeLua() throws Exception {
        ScriptLoader.init();
    }

    @Test
    void timedPassConditionUsesTheFirstStartAndRechecksTheDeadline() throws Exception {
        var system = GameServer.class.getDeclaredField("dungeonSystem");
        system.setAccessible(true);
        system.set(server, new DungeonSystem(server));

        // The original pass rule for dungeon 1005 combines quest 30610 with a 480-second limit.
        int fixtureRuleId = 992092;
        var rules = GameData.getDungeonPassConfigDataMap();
        var previous =
                rules.put(
                        fixtureRuleId,
                        JsonUtils.decode(
                                """
                                {id:992092,logicType:'LOGIC_AND',conds:[
                                    {condType:'DUNGEON_COND_FINISH_QUEST',param:[30610,0,0]},
                                    {condType:'DUNGEON_COND_IN_TIME',param:[480,0,0]}
                                ]}
                                """,
                                DungeonPassConfigData.class));
        try {
            var data =
                    JsonUtils.decode(
                            "{id:1005,passCond:992092,type:'DUNGEON_PLOT'}", DungeonData.class);
            var manager = new DungeonManager(scene, data);
            var settlements = new ArrayList<DungeonEndReason>();
            scene.setDungeonManager(manager);
            scene.addDungeonSettleObserver((dungeon, reason) -> settlements.add(reason));

            scene.now = 100;
            manager.startDungeon();
            scene.now = 101;
            scene.triggerDungeonEvent(DUNGEON_COND_FINISH_QUEST, 30609);
            scene.now = 581;
            manager.startDungeon();
            scene.triggerDungeonEvent(DUNGEON_COND_FINISH_QUEST, 30610);
            assertFalse(manager.isFinishedSuccessfully());
            assertEquals(100, manager.getStartSceneTime());
            assertTrue(settlements.isEmpty());

            manager.restartDungeon();
            scene.now = 600;
            manager.startDungeon();
            scene.now = 1080;
            scene.triggerDungeonEvent(DUNGEON_COND_FINISH_QUEST, 30610);
            assertTrue(manager.isFinishedSuccessfully());
            assertEquals(List.of(DungeonEndReason.COMPLETED), settlements);
        } finally {
            if (previous == null) rules.remove(fixtureRuleId);
            else rules.put(fixtureRuleId, previous);
        }
    }

    @Test
    void serverSceneLoadingAndGuestAcknowledgementsDoNotReleaseHostCallbacks() {
        var calls = new AtomicInteger();
        scene.runWhenHostInitialized(calls::incrementAndGet);
        scene.finishLoading();
        scene.runWhenHostInitialized(calls::incrementAndGet);
        scene.playerSceneInitialized(new Player());
        assertEquals(0, calls.get());

        scene.playerSceneInitialized(host);
        scene.playerSceneInitialized(host);
        assertEquals(2, calls.get());
        scene.runWhenHostInitialized(calls::incrementAndGet);
        assertEquals(3, calls.get());
    }

    @Test
    void towerMonolithTakesDamageOnlyDuringDefenseAndKeepsHpBetweenTeams() throws Exception {
        int id = 70350450;
        var name = "SceneObj_Gear_Operator_Mamolu_Entity";
        var gadgets = GameData.getGadgetDataMap();
        var configs = GameData.getGadgetConfigData();
        var oldData = gadgets.put(id, JsonUtils.decode(
                "{id:70350450,type:'Gadget',jsonName:'" + name + "'}", GadgetData.class));
        var oldConfig = configs.put(name, JsonUtils.decode(
                "{combat:{property:{HP:5000,isInvincible:true}}}",
                emu.grasscutter.data.binout.config.ConfigEntityGadget.class));
        try {
            var group = SceneGroup.of(233745003);
            var outside = new EntityGadget(scene, id, new Position());
            assertEquals(Float.POSITIVE_INFINITY, outside.getFightProperty(FIGHT_PROP_CUR_HP));
            var manager = new DungeonManager(scene,
                    JsonUtils.decode("{id:3105,type:'DUNGEON_TOWER'}", DungeonData.class));
            manager.setTowerDungeon(true);
            scene.setDungeonManager(manager);
            var guard = new EntityGadget(scene, id, new Position());
            guard.setConfigId(3024);
            guard.setGroupId(group.id);
            scene.getEntities().put(guard.getId(), guard);
            float max = guard.getFightProperty(FIGHT_PROP_MAX_HP);
            assertTrue(max > 0 && Float.isFinite(max));
            guard.damage(max);
            assertEquals(max, guard.getFightProperty(FIGHT_PROP_CUR_HP));

            var first = challenge(group, 188, 1, 0, List.of(new GuardTrigger(3024)));
            first.start();
            guard.damage(max / 2);
            assertEquals(50, first.getGuardEntityHpPercent());
            var update = scene.sent.stream().filter(PacketChallengeDataNotify.class::isInstance)
                    .toList().getLast();
            assertEquals(50, ChallengeDataNotify.parseFrom(update.getData()).getValue());
            first.finishSuccessQuiet();
            guard.damage(max);
            var second = challenge(group, 188, 2, 0, List.of(new GuardTrigger(3024)));
            second.start();
            assertEquals(50, second.getGuardEntityHpPercent());
            guard.damage(max);
            assertFalse(second.inProgress());
            assertFalse(second.isSuccess());
            assertEquals(0, second.getGuardEntityHpPercent());
        } finally {
            if (oldData == null) gadgets.remove(id);
            else gadgets.put(id, oldData);
            if (oldConfig == null) configs.remove(name);
            else configs.put(name, oldConfig);
        }
    }

    @Test
    void aLivingGuardTargetNeverReportsZeroPercent() {
        int gadgetId = 992093;
        var gadgets = GameData.getGadgetDataMap();
        var previous =
                gadgets.put(
                        gadgetId, JsonUtils.decode("{id:992093,type:'Gadget'}", GadgetData.class));
        try {
            var group = SceneGroup.of(234101003);
            var guard = new EntityGadget(scene, gadgetId, new Position());
            guard.setGroupId(group.id);
            guard.setConfigId(3030);
            guard.setFightProperty(FIGHT_PROP_MAX_HP, 1000f);
            guard.setFightProperty(FIGHT_PROP_CUR_HP, 1000f);
            scene.getEntities().put(guard.getId(), guard);
            var challenge = challenge(group, 188, 1, 0, List.of(new GuardTrigger(3030)));
            challenge.start();

            guard.setFightProperty(FIGHT_PROP_CUR_HP, 0.5f);
            challenge.onGadgetDamage(guard);
            assertEquals(1, challenge.getGuardEntityHpPercent());
            assertTrue(challenge.inProgress());

            guard.setFightProperty(FIGHT_PROP_CUR_HP, 0f);
            challenge.onGadgetDamage(guard);
            assertFalse(challenge.inProgress());
            assertFalse(challenge.isSuccess());
        } finally {
            if (previous == null) gadgets.remove(gadgetId);
            else gadgets.put(gadgetId, previous);
        }
    }

    @Test
    void finalKillSendsTheResultWithoutAStaleTimerUpdate() throws Exception {
        var group = SceneGroup.of(242001001);
        var data = JsonUtils.decode("{id:992094,hpBase:10}", MonsterData.class);
        var monster =
                new EntityMonster(scene, data, new Position(), new Position(), 1) {
                    @Override
                    public void initAbilities() {}
                };
        monster.setGroupId(group.id);
        var challenge =
                challenge(
                        group,
                        5,
                        1001,
                        15,
                        List.of(
                                new KillMonsterCountTrigger(),
                                new KillMonsterTimeIncTrigger(15, 0)));
        challenge.start();
        scene.sent.clear();

        scene.now = 3;
        challenge.onMonsterDeath(monster);
        assertEquals(18, challenge.getTimeLimit());
        assertEquals(List.of(1, 2), challengeDataIndexes());
        scene.sent.clear();

        scene.now = 5;
        challenge.onMonsterDeath(monster);
        assertTrue(challenge.isSuccess());
        assertEquals(18, challenge.getTimeLimit());
        assertEquals(List.of(1), challengeDataIndexes());
        assertInstanceOf(PacketDungeonChallengeFinishNotify.class, scene.sent.getLast());
    }

    @Test
    void abyssMonsterHealthAppliesTheExtraMultiplierOnEveryFloor() {
        class TowerParticipant extends Player {
            int floor;
            private final TowerManager tower = new TowerManager(this) {
                @Override
                public int getCurrentFloorNumber() {
                    return floor;
                }
            };

            @Override
            public TowerManager getTowerManager() {
                return tower;
            }
        }
        var participant = new TowerParticipant();
        var dungeon = JsonUtils.decode("{id:3407,type:'DUNGEON_TOWER'}", DungeonData.class);
        var monsterData = JsonUtils.decode("{id:992094,hpBase:10}", MonsterData.class);
        var dungeonManager = new DungeonManager(scene, dungeon);
        dungeonManager.setTowerDungeon(true);
        scene.setDungeonManager(dungeonManager);
        scene.getPlayers().add(participant);
        float[] previousMultipliers = {1f, 1f, 1.5f, 1.5f, 1.5f, 1.5f, 1.5f, 2f, 4f, 4f, 4f, 5f};
        for (int floor = 1; floor <= previousMultipliers.length; floor++) {
            participant.floor = floor;
            var monster = new EntityMonster(scene, monsterData, new Position(), new Position(), 1) {
                @Override
                public void initAbilities() {}
            };
            float expected = 10f * previousMultipliers[floor - 1] * 5f;
            assertEquals(expected, monster.getFightProperty(FIGHT_PROP_MAX_HP), "Floor " + floor);
            assertEquals(expected, monster.getFightProperty(FIGHT_PROP_CUR_HP), "Floor " + floor);
            monster.setFightProperty(FIGHT_PROP_CUR_HP, expected / 2f);
            monster.recalcStats();
            assertEquals(expected, monster.getFightProperty(FIGHT_PROP_MAX_HP));
            assertEquals(expected / 2f, monster.getFightProperty(FIGHT_PROP_CUR_HP));
        }
    }

    @Test
    void abyssSendsTheActiveChamberBeforeTheTimersForBothHalves() throws Exception {
        var participant =
                new Player() {
                    private final TowerManager tower =
                            new TowerManager(this) {
                                @Override
                                public void onBegin() {
                                    scene.broadcastPacket(
                                            new PacketTowerCurLevelRecordChangeNotify(1044, 1));
                                }
                            };

                    @Override
                    public TowerManager getTowerManager() {
                        return tower;
                    }
                };
        scene.getPlayers().add(participant);
        var data = JsonUtils.decode("{id:3407,type:'DUNGEON_TOWER'}", DungeonData.class);
        var manager = new DungeonManager(scene, data);
        manager.setTowerDungeon(true);
        scene.setDungeonManager(manager);
        var group = SceneGroup.of(233737003);

        for (int half : List.of(1, 2)) {
            scene.sent.clear();
            scene.now = half == 1 ? 100 : 140;
            int timeLimit = half == 1 ? 600 : 560;
            var challenge =
                    challenge(
                            group,
                            196 + half,
                            half,
                            timeLimit,
                            List.of(new KillMonsterCountTrigger(), new InTimeTrigger()));
            challenge.start();

            assertInstanceOf(PacketTowerCurLevelRecordChangeNotify.class, scene.sent.get(0));
            assertInstanceOf(PacketDungeonChallengeBeginNotify.class, scene.sent.get(1));
            var timer = ChallengeDataNotify.parseFrom(scene.sent.getLast().getData());
            assertEquals(2, timer.getParamIndex());
            assertEquals(half, timer.getChallengeIndex());
            assertEquals(700, timer.getValue());
        }
    }

    @Test
    void scriptedStopUsesTheLiveChallengeIndexAndTheLuaResult() {
        // Scene 1055 starts a 60-second challenge with ID 56 and ends it via index 100.
        var group = SceneGroup.of(201055005);
        var lib = new ScriptLib();
        lib.setSceneScriptManager(scene.getScriptManager());
        try {
            var challenge = challenge(group, 56, 100, 60, List.of());
            challenge.start();
            assertNotEquals(0, lib.StopChallenge(challenge.getChallengeId(), 1));
            assertNotEquals(0, lib.StopChallenge(100, 2));
            assertTrue(challenge.inProgress());

            assertEquals(0, lib.StopChallenge(100, 1));
            assertTrue(challenge.isSuccess());
            assertFalse(challenge.inProgress());
            assertNotEquals(0, lib.StopChallenge(100, 0));

            var retry = challenge(group, 56, 100, 60, List.of());
            retry.start();
            assertEquals(0, lib.StopChallenge(100, 0));
            assertFalse(retry.isSuccess());
            assertFalse(retry.inProgress());
        } finally {
            lib.removeSceneScriptManager();
        }
    }

    private List<Integer> challengeDataIndexes() throws Exception {
        var indexes = new ArrayList<Integer>();
        for (BasePacket packet : scene.sent) {
            if (packet instanceof PacketChallengeDataNotify) {
                indexes.add(ChallengeDataNotify.parseFrom(packet.getData()).getParamIndex());
            }
        }
        return indexes;
    }

    private WorldChallenge challenge(
            SceneGroup group, int id, int index, int timeLimit, List<ChallengeTrigger> triggers) {
        var challenge =
                new WorldChallenge(scene, group, id, index, List.of(), timeLimit, 2, triggers);
        scene.setChallenge(challenge);
        return challenge;
    }

    private static final class RecordingScene extends TestWorld.TestScene {
        private final List<BasePacket> sent = new ArrayList<>();
        private int now;

        RecordingScene(World world) {
            super(world, 992090, SceneType.SCENE_DUNGEON);
        }

        @Override
        public int getSceneTimeSeconds() {
            return now;
        }

        @Override
        public void broadcastPacket(BasePacket packet) {
            sent.add(packet);
        }
    }
}
