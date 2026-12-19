package emu.grasscutter.game.tower;

import static emu.grasscutter.config.Configuration.GAME_OPTIONS;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.ItemData;
import emu.grasscutter.data.excels.dungeon.DungeonData;
import emu.grasscutter.data.excels.dungeon.DungeonChallengeConfigData;
import emu.grasscutter.game.dungeons.challenge.factory.KillAndGuardChallengeFactoryHandler;
import emu.grasscutter.game.dungeons.challenge.factory.KillMonsterTimeChallengeFactoryHandler;
import emu.grasscutter.scripts.SceneScriptManager;
import emu.grasscutter.scripts.data.SceneGroup;
import emu.grasscutter.data.excels.tower.TowerFloorData;
import emu.grasscutter.data.excels.tower.TowerLevelData;
import emu.grasscutter.data.excels.tower.TowerScheduleData;
import emu.grasscutter.game.dungeons.DungeonManager;
import emu.grasscutter.game.dungeons.TowerDungeonSettleListener;
import emu.grasscutter.game.dungeons.dungeon_results.BaseDungeonResult.DungeonEndReason;
import emu.grasscutter.game.inventory.GameItem;
import emu.grasscutter.game.inventory.Inventory;
import emu.grasscutter.game.inventory.InventoryAddResult;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.ActionReason;
import emu.grasscutter.game.props.SceneType;
import emu.grasscutter.game.world.TestWorld;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.packet.PacketHandler;
import emu.grasscutter.net.proto.PacketHeadOuterClass.PacketHead;
import emu.grasscutter.net.proto.TakeTowerSkipRewardRspOuterClass.TakeTowerSkipRewardRsp;
import emu.grasscutter.net.proto.TowerBriefDataNotifyOuterClass.TowerBriefDataNotify;
import emu.grasscutter.net.proto.TowerFinishLevelSettleRspOuterClass.TowerFinishLevelSettleRsp;
import emu.grasscutter.net.proto.TowerUpdateRedPointReqOuterClass.TowerUpdateRedPointReq;
import emu.grasscutter.net.proto.TowerUpdateRedPointRspOuterClass.TowerUpdateRedPointRsp;
import emu.grasscutter.server.game.GameServerPacketHandler;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.net.proto.DungeonSettleNotifyOuterClass.DungeonSettleNotify;
import emu.grasscutter.net.proto.TowerCurLevelRecordChangeNotifyOuterClass.TowerCurLevelRecordChangeNotify;
import emu.grasscutter.server.packet.send.PacketDungeonSettleNotify;
import emu.grasscutter.server.packet.send.PacketTowerCurLevelRecordChangeNotify;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.net.proto.TowerAllDataRspOuterClass.TowerAllDataRsp;
import emu.grasscutter.net.proto.TowerFloorRecordOuterClass.TowerFloorRecord;
import emu.grasscutter.scripts.ScriptLoader;
import emu.grasscutter.server.game.GameServer;
import emu.grasscutter.server.packet.send.PacketTowerAllDataRsp;
import emu.grasscutter.utils.FileUtils;
import emu.grasscutter.utils.JsonUtils;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import sun.misc.Unsafe;

import java.lang.reflect.Field;
import java.nio.file.Files;
import java.time.Instant;
import java.util.Collection;
import java.util.Date;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@ExtendWith(ServerResourceFixture.class)
@ResourceLock("GameData")
public final class TowerScheduleAvailabilityTest {
    private static final int SCHEDULE_ID = 45;
    private static final List<Integer> ENTRANCE_FLOORS =
            List.of(1001, 1002, 1003, 1004, 1005, 1006, 1007, 1008);
    private static final List<Integer> SCHEDULE_FLOORS = List.of(2009, 2010, 2011, 2012);
    private final Map<Map<Integer, ?>, Map<Integer, ?>> originalResources = new IdentityHashMap<>();
    private int originalScheduleId;
    private boolean originalRotate;
    private boolean originalCompletionReset;
    private int originalRotationPool;
    private boolean originalSkipEntranceFloors;

    @BeforeEach
    void prepareResources() {
        originalScheduleId = GAME_OPTIONS.tower.scheduleId;
        originalRotate = GAME_OPTIONS.tower.rotate;
        originalCompletionReset = GAME_OPTIONS.tower.resetOnFullClear;
        GAME_OPTIONS.tower.resetOnFullClear = false;
        originalRotationPool = GAME_OPTIONS.tower.rotationPool;
        originalSkipEntranceFloors = GAME_OPTIONS.tower.skipEntranceFloors;
        GAME_OPTIONS.tower.scheduleId = SCHEDULE_ID;
        GAME_OPTIONS.tower.rotate = false;
        GAME_OPTIONS.tower.skipEntranceFloors = true;
        isolate(GameData.getTowerScheduleDataMap());
        isolate(GameData.getTowerFloorDataMap());
        isolate(GameData.getTowerLevelDataMap());
        isolate(GameData.getDungeonDataMap());

        for (int index = 1; index <= 12; index++) {
            int floorId = index <= 8 ? 1000 + index : 2000 + index;
            int groupId = 3000 + index;
            int dungeonId = 4000 + index;
            var floor =
                    JsonUtils.decode(
                            "{\"floorId\":%d,\"floorIndex\":%d,\"levelGroupId\":%d}"
                                    .formatted(floorId, index, groupId),
                            TowerFloorData.class);
            GameData.getTowerFloorDataMap().put(floorId, floor);
            for (int chamber = 1; chamber <= 3; chamber++) {
                int levelId = index * 100 + chamber;
                var level =
                        JsonUtils.decode(
                                "{\"levelId\":%d,\"levelIndex\":%d,\"levelGroupId\":%d,\"dungeonId\":%d}"
                                        .formatted(levelId, chamber, groupId, dungeonId),
                                TowerLevelData.class);
                GameData.getTowerLevelDataMap().put(levelId, level);
            }
            var dungeon =
                    JsonUtils.decode(
                            "{\"id\":%d,\"sceneId\":%d}".formatted(dungeonId, 5000 + index),
                            DungeonData.class);
            GameData.getDungeonDataMap().put(dungeonId, dungeon);
        }
    }

    @AfterEach
    @SuppressWarnings({"rawtypes", "unchecked"})
    void restoreResources() {
        originalResources.forEach((resources, original) -> {
            resources.clear();
            ((Map) resources).putAll(original);
        });
        GAME_OPTIONS.tower.scheduleId = originalScheduleId;
        GAME_OPTIONS.tower.rotate = originalRotate;
        GAME_OPTIONS.tower.resetOnFullClear = originalCompletionReset;
        GAME_OPTIONS.tower.rotationPool = originalRotationPool;
        GAME_OPTIONS.tower.skipEntranceFloors = originalSkipEntranceFloors;
    }

    @ParameterizedTest
    @ValueSource(strings = {"schedules", "LHOGNLPBILP"})
    void decodesMoonFloorsAndDropsEmptyScheduleSlots(String scheduleKey) {
        var schedule = schedule(scheduleKey);

        assertEquals(SCHEDULE_ID, schedule.getId());
        assertEquals(ENTRANCE_FLOORS, schedule.getEntranceFloorId());
        assertEquals(1, schedule.getSchedules().size());
        assertEquals(SCHEDULE_FLOORS, schedule.getSchedules().get(0).getFloorList());
    }

    @Test
    void obfuscatedScheduleOpensMoonFloorsInTheAllDataResponse() throws Exception {
        var system = system(schedule("LHOGNLPBILP"));
        var player = player(system);
        var manager = new TowerManager(player);

        var response =
                TowerAllDataRsp.parseFrom(new PacketTowerAllDataRsp(system, manager).getData());
        var records = records(response);

        assertTrue(response.getIsFinishedEntranceFloor());
        assertEquals(SCHEDULE_ID, response.getTowerScheduleId());
        assertEquals(4, response.getFloorOpenTimeMapCount());
        assertEquals(
                SCHEDULE_FLOORS.stream().collect(Collectors.toSet()),
                response.getFloorOpenTimeMapMap().keySet());
        for (int floorId : ENTRANCE_FLOORS) {
            var record = records.get(floorId);
            assertNotNull(record);
            assertEquals(3, record.getPassedLevelMapCount());
            assertEquals(
                    9,
                    record.getPassedLevelMapMap().values().stream()
                            .mapToInt(Integer::intValue)
                            .sum());
        }
        var firstMoonFloor = records.get(2009);
        assertNotNull(firstMoonFloor);
        assertEquals(0, firstMoonFloor.getPassedLevelMapCount());
        assertEquals(0, firstMoonFloor.getFloorStarRewardProgress());
        assertEquals(9, response.getSkipToFloorIndex());
        assertEquals(2009, system.getNextFloorId(1008));
        assertEquals(2010, system.getNextFloorId(2009));
        assertEquals(2011, system.getNextFloorId(2010));
        assertEquals(2012, system.getNextFloorId(2011));
        assertEquals(0, system.getNextFloorId(2012));
    }

    @Test
    void existingScheduleRepairsMalformedEntranceRecordsAndSeedsFloorNine() throws Exception {
        var system = system(schedule("LHOGNLPBILP"));
        var player = player(system);
        var data = player.getTowerData();
        data.lastScheduleId = SCHEDULE_ID;
        data.recordMap = new HashMap<>();
        var oldRecord = new TowerLevelRecord(1008).setLevelStars(0, 6);
        oldRecord.setFloorStarRewardProgress(9);
        data.recordMap.put(1008, oldRecord);
        var missingMap = new TowerLevelRecord(1007);
        missingMap.setPassedLevelMap(null);
        data.recordMap.put(1007, missingMap);
        data.currentFloorId = 2009;
        data.currentLevel = 2;

        var manager = new TowerManager(player);
        var records = manager.getRecordMap();

        assertEquals(9, records.get(1008).getStarCount());
        assertEquals(Map.of(801, 3, 802, 3, 803, 3), records.get(1008).getPassedLevelMap());
        assertEquals(9, records.get(1007).getStarCount());
        assertTrue(records.containsKey(2009));
        assertTrue(records.get(2009).getPassedLevelMap().isEmpty());
        assertTrue(manager.canEnterScheduleFloor());
        assertEquals(2009, data.currentFloorId);
        assertEquals(2, data.currentLevel);
        assertEquals(0, player.saves);
    }

    @Test
    void expiredConfiguredWindowIsActiveOnWireAndKeepsSameScheduleProgress() throws Exception {
        var system = system(schedule("LHOGNLPBILP"));
        var config = system.getTowerScheduleConfig();
        config.setScheduleStartTime(Date.from(Instant.parse("2022-06-01T00:00:00Z")));
        config.setNextScheduleChangeTime(Date.from(Instant.parse("2022-06-16T00:00:00Z")));
        var player = player(system);
        var data = player.getTowerData();
        data.lastScheduleId = SCHEDULE_ID;
        data.recordMap = new HashMap<>();
        var previousProgress = new TowerLevelRecord(2009).setLevelStars(901, 3);
        previousProgress.setFloorStarRewardProgress(3);
        data.recordMap.put(2009, previousProgress);
        data.currentFloorId = 2009;
        data.currentLevel = 1;
        var manager = new TowerManager(player);

        var response =
                TowerAllDataRsp.parseFrom(new PacketTowerAllDataRsp(system, manager).getData());
        long now = Instant.now().getEpochSecond();

        assertTrue(response.getScheduleStartTime() <= now);
        assertTrue(now < response.getNextScheduleChangeTime());
        var brief =
                new emu.grasscutter.server.packet.send.PacketTowerBriefDataNotify(
                        SCHEDULE_ID, system.getScheduleWindow(), true);
        var fields = emu.grasscutter.utils.ProtoWire.parse(brief.getData());
        assertEquals(List.of((long) response.getNextScheduleChangeTime()), fields.get(13));
        assertEquals(List.of((long) response.getScheduleStartTime()), fields.get(14));
        assertEquals(List.of((long) SCHEDULE_ID), fields.get(11));
        assertEquals(3, TowerAllDataRsp.NEXT_SCHEDULE_CHANGE_TIME_FIELD_NUMBER);
        assertEquals(4, response.getFloorOpenTimeMapCount());
        for (int openTime : response.getFloorOpenTimeMapMap().values()) {
            assertEquals(response.getScheduleStartTime(), openTime);
        }
        var moonRecord = records(response).get(2009);
        assertNotNull(moonRecord);
        assertEquals(Map.of(901, 3), moonRecord.getPassedLevelMapMap());
        assertEquals(3, moonRecord.getFloorStarRewardProgress());
        assertEquals(SCHEDULE_ID, data.lastScheduleId);
        assertEquals(2009, data.currentFloorId);
        assertEquals(1, data.currentLevel);
        assertEquals(0, player.saves);
    }

    @Test
    void playingEntranceFloorsStillRequiresSixStarsOnFloorEight() throws Exception {
        GAME_OPTIONS.tower.skipEntranceFloors = false;
        var system = system(schedule("schedules"));
        var player = player(system);
        var data = player.getTowerData();
        data.lastScheduleId = SCHEDULE_ID;
        data.recordMap = new HashMap<>();
        var manager = new TowerManager(player);
        assertFalse(manager.canEnterScheduleFloor());

        var entranceRecord = new TowerLevelRecord(1008).setLevelStars(801, 3).setLevelStars(802, 2);
        data.recordMap.put(1008, entranceRecord);
        assertFalse(manager.canEnterScheduleFloor());

        entranceRecord.setLevelStars(802, 3);
        assertTrue(manager.canEnterScheduleFloor());
    }

    @Test
    void scriptedEntranceFloorsDoNotMakeAnEmptyMoonSchedulePlayable() throws Exception {
        var empty =
                JsonUtils.decode(
                        "{\"scheduleId\":45,\"entranceFloorId\":[1001,1002,1003,1004,1005,1006,1007,1008]}",
                        TowerScheduleData.class);
        empty.onLoad();
        var system = system(empty);
        markFixtureScenesScripted(system);
        var isPlayable = TowerSystem.class.getDeclaredMethod("isPlayable", TowerScheduleData.class);
        isPlayable.setAccessible(true);

        assertEquals(true, isPlayable.invoke(system, schedule("schedules")));
        assertEquals(false, isPlayable.invoke(system, empty));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void repeatedRotationResetsMoonProgressOncePerDay(boolean completionReset) throws Exception {
        GAME_OPTIONS.tower.resetOnFullClear = completionReset;
        var system = system(schedule("schedules"));
        markFixtureScenesScripted(system);
        GAME_OPTIONS.tower.scheduleId = 0;
        GAME_OPTIONS.tower.rotate = true;
        GAME_OPTIONS.tower.rotationPool = 1;
        var player = player(system);
        var manager = new TowerManager(player);
        var data = player.getTowerData();
        data.lastScheduleId = SCHEDULE_ID;
        data.lastRotationPeriod = system.rotationPeriod(new Date()) - 86_400_000L;
        data.recordMap = new HashMap<>();
        data.recordMap.put(2009, new TowerLevelRecord(2009).setLevelStars(901, 3));
        assertEquals(0, manager.getRecordMap().get(2009).getStarCount());
        manager.getRecordMap().get(2009).setLevelStars(901, 3);
        assertEquals(3, manager.getRecordMap().get(2009).getStarCount());
    }

    @Test
    void trialKeepsNormalProgressAndRepeatsOnlyThePlayableTestLineup() throws Exception {
        var system = system(schedule("schedules"));
        var test = schedule("schedules", 125, SCHEDULE_FLOORS);
        GameData.getTowerScheduleDataMap().put(125, test);
        markFixtureScenesScripted(system);
        var player = player(system);
        var normal = player.getTowerData();
        normal.lastScheduleId = SCHEDULE_ID;
        normal.currentFloorId = 2009;
        normal.currentLevel = 2;
        GAME_OPTIONS.tower.rotate = true;
        GAME_OPTIONS.tower.resetOnFullClear = true;
        int previous = GAME_OPTIONS.tower.trialScheduleId;
        try {
            GAME_OPTIONS.tower.trialScheduleId = 125;
            var trial = player.getTowerData();
            assertNotSame(normal, trial);
            assertEquals(0, trial.currentFloorId);
            var now = new Date();
            assertSame(test, system.getPlayerSchedule(trial, now));
            assertSame(test, system.getNextPersonalSchedule(test));
            assertTrue(system.rotationPeriod(now) > 0);
            assertTrue(TowerSystem.hasResetDeadline());
            trial.currentFloorId = 2011;
            assertSame(trial, player.getTowerData());
            GAME_OPTIONS.tower.trialScheduleId = 9999;
            assertNull(system.getCurrentTowerScheduleData());
        } finally {
            GAME_OPTIONS.tower.trialScheduleId = previous;
        }
        assertSame(normal, player.getTowerData());
        assertEquals(2009, normal.currentFloorId);
        assertEquals(2, normal.currentLevel);
    }

    @Test
    void dailyPoolExcludesIncompleteRotationsAndAppliesLimitAfterFiltering() throws Exception {
        var system = system(schedule("schedules"));
        var complete = schedule("schedules", 46, SCHEDULE_FLOORS);
        var incomplete = schedule("schedules", 47, List.of(2009, 2010, 2011, 2013));
        GameData.getTowerScheduleDataMap().put(46, complete);
        GameData.getTowerScheduleDataMap().put(47, incomplete);
        markFixtureScenesScripted(system);

        GAME_OPTIONS.tower.scheduleId = 0;
        GAME_OPTIONS.tower.rotate = true;
        GAME_OPTIONS.tower.rotationPool = 1;
        var day = Instant.parse("2026-11-30T12:00:00Z");

        assertEquals(List.of(45, 46), system.getPlayableSchedules());
        assertSame(complete, system.getCurrentTowerScheduleData(Date.from(day)));

        GAME_OPTIONS.tower.rotationPool = 0;
        int today = system.getCurrentTowerScheduleData(Date.from(day)).getScheduleId();
        int tomorrow =
                system.getCurrentTowerScheduleData(Date.from(day.plusSeconds(86_400)))
                        .getScheduleId();
        assertEquals(46, today);
        assertEquals(today, tomorrow, "identical chamber scenes are one lineup");
    }

    @Test
    void incompleteChamberGroupNeverOpensViaAConfiguredFallback() throws Exception {
        var system = system(schedule("schedules"));
        markFixtureScenesScripted(system);
        GameData.getTowerLevelDataMap().remove(1203);
        system.getTowerScheduleConfig().setScheduleId(SCHEDULE_ID);
        GAME_OPTIONS.tower.scheduleId = 0;
        GAME_OPTIONS.tower.rotate = true;

        assertTrue(system.getPlayableSchedules().isEmpty());
        assertNull(system.getCurrentTowerScheduleData());
        var response = TowerAllDataRsp.parseFrom(new PacketTowerAllDataRsp(system, null).getData());
        assertEquals(Retcode.RET_TOWER_NOT_OPEN_VALUE, response.getRetcode());

        GAME_OPTIONS.tower.scheduleId = SCHEDULE_ID;
        assertEquals(SCHEDULE_ID, system.getCurrentTowerScheduleData().getScheduleId());
    }

    @Test
    void sceneValidationRejectsAMissingDeclaredGroupEvenWithAnotherGroupPresent() throws Exception {
        ScriptLoader.init();
        var dir = FileUtils.getScriptPath("Scene");
        Files.createDirectories(dir);
        // Use a unique, non-game scene ID with an isolated script directory.
        int sceneId =
                java.util.concurrent.ThreadLocalRandom.current().nextInt(990_000_000, 999_000_000);
        var sceneDir = Files.createDirectory(dir.resolve(Integer.toString(sceneId)));
        String prefix = "scene" + sceneId;
        var root = sceneDir.resolve(prefix + ".lua");
        var block = sceneDir.resolve(prefix + "_block1.lua");
        var first = sceneDir.resolve(prefix + "_group101.lua");
        var second = sceneDir.resolve(prefix + "_group102.lua");
        try {
            Files.writeString(root, "blocks = { 1 }");
            Files.writeString(block, "groups = { { id = 101 }, { id = 102 } }");
            Files.writeString(first, "monsters = {}");
            assertFalse(TowerSystem.hasChamberScripts(sceneId));
            Files.writeString(second, "monsters = {}");
            assertTrue(TowerSystem.hasChamberScripts(sceneId));
        } finally {
            Files.deleteIfExists(second);
            Files.deleteIfExists(first);
            Files.deleteIfExists(block);
            Files.deleteIfExists(root);
            Files.delete(sceneDir);
        }
    }

    @SuppressWarnings("unchecked")
    private static void markFixtureScenesScripted(TowerSystem system) throws Exception {
        var scenes = (Map<Integer, Boolean>) field(TowerSystem.class, "scriptedScenes").get(system);
        for (int index = 1; index <= 12; index++) scenes.put(5000 + index, true);
    }

    @Test
    void exitForNowKeepsTheNextChamberAndBothTeamsEvenAfterAZeroStarClear() throws Exception {
        var system = system(schedule("schedules"));
        var player = player(system);
        var data = player.getTowerData();
        data.lastScheduleId = SCHEDULE_ID;
        data.currentFloorId = 2009;
        var manager = new TowerManager(player);
        manager.rememberAbyssTeams(List.of(List.of(11L), List.of(22L)), 1);

        manager.notifyCurLevelRecordChangeWhenDone(0);
        assertEquals(902, manager.resolveCurrentLevelData().getId());
        manager.leaveChamber();
        manager.clearEntry();

        var restored = new TowerManager(player);
        var response =
                TowerAllDataRsp.parseFrom(new PacketTowerAllDataRsp(system, restored).getData());
        var record = response.getCurLevelRecord();
        assertFalse(record.getIsEmpty());
        assertTrue(record.getIsUpperPart());
        assertEquals(2009, record.getCurFloorId());
        assertEquals(2, record.getCurLevelIndex());
        assertEquals(List.of(11L), record.getTowerTeamList(0).getAvatarGuidListList());
        assertEquals(List.of(22L), record.getTowerTeamList(1).getAvatarGuidListList());
        assertFalse(data.resumeAbyssOnLogin);
    }

    private RecordingPlayer inTower(int floor) throws Exception {
        var player = player(system(schedule("schedules")));
        player.packets = new java.util.ArrayList<>();
        var scene = new TestWorld.TestScene(TestWorld.create(player), 5000 + floor, SceneType.SCENE_DUNGEON) {
            @Override
            public void broadcastPacket(BasePacket packet) {
                player.sendPacket(packet);
            }
        };
        player.setScene(scene);
        scene.getPlayers().add(player);
        var dungeon = new DungeonManager(scene, GameData.getDungeonDataMap().get(4000 + floor));
        dungeon.setTowerDungeon(true);
        scene.setDungeonManager(dungeon);
        field(GameServer.class, "scheduler").set(player.server,
                new emu.grasscutter.server.scheduler.ServerTaskScheduler());
        var tower = new TowerManager(player);
        field(Player.class, "towerManager").set(player, tower);
        player.getTowerData().lastScheduleId = SCHEDULE_ID;
        tower.applyFloorStart(2000 + floor);
        return player;
    }

    @Test
    void lowerHalfIsBoundBeforeReplacingTheParty() throws Exception {
        var player = inTower(9);
        var tower = player.getTowerManager();
        player.getTowerData().currentLevel = 2;
        tower.rememberAbyssTeams(List.of(List.of(11L), List.of(22L)), 0);
        player.packets.clear();

        tower.publishHalfBeforeTeamChange(1);

        var snapshot = assertInstanceOf(PacketTowerAllDataRsp.class, player.packets.get(0));
        var change = assertInstanceOf(PacketTowerCurLevelRecordChangeNotify.class, player.packets.get(1));
        var record = TowerAllDataRsp.parseFrom(snapshot.getData()).getCurLevelRecord();
        assertEquals(2009, record.getCurFloorId());
        assertEquals(3, record.getCurLevelIndex());
        assertFalse(record.getIsUpperPart());
        assertEquals(record, TowerCurLevelRecordChangeNotify.parseFrom(change.getData()).getCurLevelRecord());
        assertEquals(1, player.getTowerData().abyssTempTeamIndex);
    }

    @Test
    void loadedChamberAndHalfMatchTheMenuBeforeCombatAndAfterTeamChanges() throws Exception {
        var player = inTower(12);
        var tower = player.getTowerManager();
        var teams = List.of(List.of(11L), List.of(22L));
        for (int half : List.of(0, 1, 0)) {
            player.getTowerData().currentLevel = 1;
            tower.rememberAbyssTeams(teams, half);
            player.packets.clear();
            tower.refreshChamberHud();
            var packet = assertInstanceOf(PacketTowerCurLevelRecordChangeNotify.class,
                    player.packets.getFirst());
            var record = TowerCurLevelRecordChangeNotify.parseFrom(packet.getData()).getCurLevelRecord();
            assertEquals(2012, record.getCurFloorId());
            assertEquals(2, record.getCurLevelIndex());
            assertEquals(half == 0, record.getIsUpperPart());
            assertEquals(record, tower.getChamberRecordForMenu());
        }
        player.packets.clear();
        player.getScene().getDungeonManager().endDungeon(DungeonEndReason.QUIT);
        tower.refreshChamberHud();
        assertTrue(player.packets.isEmpty());
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
        "9,1,true", "9,2,true", "9,3,true", "12,3,true", "12,2,false", "11,3,false"
    })
    void retryTargetsTheDisplayedChamberAndPreservesTheBestClear(
            int floor, int chamber, boolean settled) throws Exception {
        var player = inTower(floor);
        var tower = player.getTowerManager();
        player.getTowerData().currentLevel = chamber - 1;
        tower.rememberAbyssTeams(List.of(List.of(11L), List.of(22L)), 1);
        int level = tower.getCurrentLevelId();
        var record = tower.getRecordMap().computeIfAbsent(2000 + floor, TowerLevelRecord::new);
        record.setLevelStars(level, 3);
        if (settled) {
            tower.notifyCurLevelRecordChangeWhenDone(2);
            assertFalse(tower.isChamberRetry(false));
            tower.recordResultChoice(false, true);
        }
        boolean retry = tower.isChamberRetry(!settled);
        assertTrue(retry);
        assertEquals(level, tower.prepareRequestedLevel(retry).getId());
        assertEquals(chamber, tower.getCurrentLevel());
        assertEquals(2000 + floor, tower.getCurrentFloorId());
        assertEquals(3, record.getLevelStars(level));
        assertTrue(record.hasPassedLevel(level));
    }

    private static GameSession session(RecordingPlayer player) {
        var session = new GameSession(null) {
            @Override public void send(BasePacket packet) { player.packets.add(packet); }
        };
        session.setState(GameSession.SessionState.ACTIVE);
        session.setPlayer(player);
        return session;
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3})
    void nativeResultChoiceAcknowledgesWithoutMovingOrPayingAgain(int chamber) throws Exception {
        var player = inTower(9);
        var session = session(player);
        var router = new GameServerPacketHandler(PacketHandler.class);
        var tower = player.getTowerManager();
        player.getTowerData().currentLevel = chamber - 1;
        int level = tower.getCurrentLevelId();
        byte[] header = PacketHead.newBuilder().setClientSequenceId(123).build().toByteArray();
        byte[] retry = {0x40, 1}; // 7.3 restart field 8
        router.handle(session, 7643, header, retry);
        assertFalse(tower.isChamberRetry(false));
        tower.notifyCurLevelRecordChangeWhenDone(3);
        int saves = player.saves;
        router.handle(session, 7643, header, retry);
        var reply = player.packets.getLast();
        assertEquals(9916, reply.getOpcode());
        assertEquals(123, PacketHead.parseFrom(reply.getHeader()).getClientSequenceId());
        assertEquals(0, TowerFinishLevelSettleRsp.parseFrom(reply.getData()).getRetcode());
        assertTrue(tower.isChamberRetry(false));
        router.handle(session, 7643, header, new byte[0]);
        assertFalse(tower.isChamberRetry(false));
        router.handle(session, 7643, header, retry);
        assertEquals(chamber + 1, tower.getCurrentLevel());
        assertEquals(saves, player.saves);
        assertEquals(level, tower.prepareRequestedLevel(tower.isChamberRetry(false)).getId());
        assertEquals(3, tower.getRecordMap().get(2009).getLevelStars(level));
        tower.leaveChamber();
        router.handle(session, 7643, header, retry);
        assertFalse(tower.isChamberRetry(false));
    }

    @Test
    void briefCountsOnlyCurrentRotationAndAcknowledgesRedPoint() throws Exception {
        var player = inTower(9);
        var tower = player.getTowerManager();
        var records = tower.getRecordMap();
        records.get(2009).setLevelStars(901, 3).setLevelStars(902, 2).setLevelStars(903, 3);
        records.put(2010, new TowerLevelRecord(2010).setLevelStars(1001, 0));
        tower.refreshScheduleBrief(System.currentTimeMillis());
        var brief = TowerBriefDataNotify.parseFrom(player.packets.getLast().getData());
        assertEquals(8, brief.getTotalStarNum());
        assertEquals(10, brief.getLastFloorIndex());
        assertEquals(1, brief.getLastLevelIndex());
        var router = new GameServerPacketHandler(PacketHandler.class);
        router.handle(session(player), 2594, new byte[0],
                TowerUpdateRedPointReq.newBuilder().setRedPoint(7).build().toByteArray());
        var reply = player.packets.getLast();
        assertEquals(2560, reply.getOpcode());
        assertEquals(7, TowerUpdateRedPointRsp.parseFrom(reply.getData()).getRedPoint());
    }

    @Test
    void skipButtonOnlyPaysPendingItemsOnceAfterCapacityReturns() throws Exception {
        var player = inTower(9);
        var tower = player.getTowerManager();
        var session = session(player);
        var router = new GameServerPacketHandler(PacketHandler.class);
        var data = player.getTowerData();
        var paid = new java.util.ArrayList<GameItem>();
        var owner = player;
        isolate(GameData.getItemDataMap());
        GameData.getItemDataMap().put(105005, JsonUtils.decode(
                "{id:105005,itemType:'ITEM_MATERIAL'}", ItemData.class));
        player.inventory = new Inventory(player) {
            @Override public InventoryAddResult addItems(Collection<GameItem> items, ActionReason reason) {
                if (!owner.acceptRewards) return InventoryAddResult.rejected(
                        items, InventoryAddResult.Status.CAPACITY_FULL);
                paid.addAll(items);
                return new InventoryAddResult(items.stream().map(i -> new InventoryAddResult.Entry(
                        i.getItemId(), i.getCount(), i.getCount(), InventoryAddResult.Status.ADDED)).toList());
            }
        };
        assertEquals(Retcode.RET_TOWER_NO_SKIP_REWARD, tower.claimSkipReward());
        data.skipFloorState = 2;
        data.skipFloorGrantedRewards = Map.of(105005, 2);
        for (int status : List.of(617, 0, 1535)) {
            player.packets.clear();
            router.handle(session, 25502, new byte[0], new byte[0]);
            assertEquals(25865, player.packets.getFirst().getOpcode());
            var reply = TakeTowerSkipRewardRsp.parseFrom(player.packets.getFirst().getData());
            assertEquals(status, reply.getRetcode());
            assertEquals(status == 617, reply.getIsBagFull());
            var menu = TowerAllDataRsp.parseFrom(player.packets.getLast().getData());
            assertEquals(status == 617 ? 0 : 2, menu.getSkipFloorGrantedRewardItemMapOrDefault(105005, 0));
            player.acceptRewards = true;
        }
        assertEquals(1, paid.size());
        assertEquals(2, paid.getFirst().getCount());
    }

    @Test
    void resultChoiceOnlyAffectsTheCurrentSettlement() throws Exception {
        var player = inTower(9);
        var tower = player.getTowerManager();
        var session = new emu.grasscutter.server.game.GameSession(null);
        session.setPlayer(player);
        var handler = new emu.grasscutter.server.packet.recv.HandlerTowerResultChoiceNotify();
        byte[] retry = {0x18, 1};
        handler.handle(session, null, retry);
        assertFalse(tower.isChamberRetry(false));
        tower.notifyCurLevelRecordChangeWhenDone(2);
        assertFalse(tower.isChamberRetry(false));
        handler.handle(session, null, new byte[] {0x60, 1});
        assertTrue(tower.isChamberRetry(false));
        handler.handle(session, null, new byte[0]);
        assertFalse(tower.isChamberRetry(false));
        handler.handle(session, null, retry);
        assertTrue(tower.isChamberRetry(false));
        assertEquals(2, tower.getCurrentLevel(), "the choice alone must not transfer");
        tower.leaveChamber();
        assertFalse(tower.isChamberRetry(false));
        assertEquals(2, tower.prepareRequestedLevel(false).getLevelIndex());
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
        "9,1,true,1,0", "9,2,true,1,0", "9,3,true,2,2010",
        "11,1,true,1,0", "11,2,true,1,0", "11,3,true,2,2012",
        "12,1,true,1,0", "12,2,true,1,0", "12,3,true,0,0", "11,1,false,0,0"
    })
    void sendsOneNativeResultAndWaitsForThePlayer(
            int floor, int chamber, boolean won, int action, int nextFloor) throws Exception {
        var player = inTower(floor);
        var tower = player.getTowerManager();
        player.getTowerData().currentLevel = chamber - 1;
        tower.rememberAbyssTeams(List.of(List.of(11L), List.of(22L)), 1);
        // A repeat clear must still show success, without another inventory grant.
        var record = tower.getRecordMap().computeIfAbsent(2000 + floor, TowerLevelRecord::new);
        for (int i = 1; i <= chamber; i++) record.setLevelStars(floor * 100 + i, 3);
        var entered = new java.util.ArrayList<Integer>();
        tower = new TowerManager(player) {
            @Override
            public boolean enterLevel(int point, boolean restart) {
                entered.add(getCurrentLevel());
                return true;
            }

            @Override
            public int getCurLevelStars() {
                return won ? 3 : 0;
            }
        };
        field(Player.class, "towerManager").set(player, tower);
        var scene = player.getScene();
        scene.addDungeonSettleObserver(new TowerDungeonSettleListener());
        var result = won ? DungeonEndReason.COMPLETED : DungeonEndReason.FAILED;
        scene.getDungeonManager().endDungeon(result);
        scene.getDungeonManager().endDungeon(result);
        var results = player.packets.stream().filter(PacketDungeonSettleNotify.class::isInstance).toList();
        assertEquals(1, results.size());
        var settle = DungeonSettleNotify.parseFrom(results.getFirst().getData());
        assertEquals(4000 + floor, settle.getDungeonId());
        assertEquals(won, settle.getIsSuccess());
        assertEquals(won, settle.hasTowerLevelEndNotify());
        if (won) {
            var detail = settle.getTowerLevelEndNotify();
            assertTrue(detail.getIsSuccess());
            assertEquals(action, detail.getContinueState());
            assertEquals(nextFloor, detail.getNextFloorId());
            // Check the wire tags independently of our generated getter names.
            var fields = com.google.protobuf.UnknownFieldSet.parseFrom(detail.toByteArray());
            assertEquals(nextFloor == 0 ? List.of() : List.of((long) nextFloor),
                    fields.getField(8).getVarintList());
            assertEquals(action == 0 ? List.of() : List.of((long) action),
                    fields.getField(9).getVarintList());
            assertEquals(List.of(1, 2, 3), detail.getFinishedStarCondListList());
            assertEquals(chamber, tower.getChamberRecordForMenu().getCurLevelIndex());
        }
        for (int tick = 0; tick < 31_000; tick++) player.server.getScheduler().runTasks();
        assertTrue(entered.isEmpty());
        assertSame(scene, player.getScene());
        if (won) {
            var destination = tower.prepareRequestedLevel(false);
            if (action == 0) {
                assertNull(destination);
            } else {
                assertNotNull(destination);
                assertEquals(action == 1 ? 2000 + floor : nextFloor, tower.getCurrentFloorId());
                assertEquals(action == 1 ? chamber + 1 : 1, destination.getLevelIndex());
                assertEquals(action == 1 ? 4000 + floor : 4000 + floor + 1, destination.getDungeonId());
            }
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void waveCountsAndObjectivesComeFromTheChamberScripts() throws Exception {
        isolate(GameData.getDungeonChallengeConfigDataMap());
        GameData.getDungeonChallengeConfigDataMap().put(197, JsonUtils.decode(
                "{id:197,challengeType:'CHALLENGE_KILL_COUNT_IN_TIME'}", DungeonChallengeConfigData.class));
        var scene = inTower(9).getScene();
        var group = SceneGroup.of(233737003);
        var groups = (Map<Integer, SceneGroup>) field(SceneScriptManager.class, "sceneGroups")
                .get(scene.getScriptManager());
        groups.put(group.id, group);
        for (int count : List.of(18, 15, 16, 7, 10, 3)) {
            var timed = new KillMonsterTimeChallengeFactoryHandler()
                    .build(1, 197, 600, group.id, count, 0, scene, group);
            assertEquals(count, timed.getGoal());
            assertEquals(List.of(count, 600), timed.getParamList());
            assertEquals(2, timed.getChallengeTriggers().size());
        }
        scene.getPlayers().getFirst().getTowerManager().applyFloorStart(2011);
        var defense = new KillAndGuardChallengeFactoryHandler()
                .build(2, 188, group.id, 4, 3024, 0, scene, group);
        assertEquals(4, defense.getGoal());
        assertEquals(List.of(4, 3024), defense.getParamList());
        assertEquals(2, defense.getChallengeTriggers().size());
    }

    @Test
    void floorUnlockNeedsAllChambersAndSixBestStars() throws Exception {
        var tower = inTower(9).getTowerManager();
        var record = tower.getRecordMap().get(2009);
        record.setLevelStars(901, 3).setLevelStars(902, 3);
        assertEquals(0, tower.getNextFloorId());
        record.setLevelStars(902, 2).setLevelStars(903, 0);
        assertEquals(0, tower.getNextFloorId());
        record.setLevelStars(902, 3);
        var menu = PacketTowerAllDataRsp.toFloorProto(record);
        assertEquals(3, menu.getPassedLevelRecordListCount());
        assertEquals(0, menu.getPassedLevelMapOrThrow(903));
        assertEquals(2010, tower.getNextFloorId());
    }

    @Test
    void refreshesTheMenuDeadlineOnlyOncePerDay() throws Exception {
        GAME_OPTIONS.tower.scheduleId = 0;
        GAME_OPTIONS.tower.rotate = true;
        var schedule = schedule("schedules");
        var system =
                new TowerSystem(null) {
                    @Override
                    TowerScheduleData getCurrentTowerScheduleData(Date now) {
                        return schedule;
                    }
                };
        var player = player(system);
        var manager = new TowerManager(player);
        long end = system.getScheduleWindow().endTime().getTime();
        manager.refreshScheduleBrief(end - 2_000);
        manager.refreshScheduleBrief(end - 1_000);
        assertEquals(1, player.briefCount);
        assertEquals(List.of(end / 1000), player.briefFields.get(13));

        manager.refreshScheduleBrief(end);
        assertEquals(2, player.briefCount);
        assertEquals(List.of(system.getScheduleWindow(new Date(end)).endTime().getTime() / 1000), player.briefFields.get(13));
        assertEquals(List.of(end / 1000), player.briefFields.get(14));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void completionResetRequiresAll36StarsAndOnlyResetsTheClearingPlayer(boolean daily)
            throws Exception {
        GAME_OPTIONS.tower.resetOnFullClear = true;
        GAME_OPTIONS.tower.rotate = daily;
        GAME_OPTIONS.tower.scheduleId = 0;
        var system = system(schedule("schedules"));
        markFixtureScenesScripted(system);
        var winnerPlayer = player(system);
        var winner = new TowerManager(winnerPlayer);
        var otherPlayer = new TowerManager(player(system));
        var expectedBonus = java.util.Set.of(224);
        var paid = new HashMap<Integer, Integer>();
        isolate(GameData.getItemDataMap());
        for (int id : expectedBonus) {
            GameData.getItemDataMap().put(id, JsonUtils.decode(
                    "{id:%d,itemType:'ITEM_MATERIAL'}".formatted(id), ItemData.class));
        }
        winnerPlayer.inventory = new Inventory(winnerPlayer) {
            @Override
            public InventoryAddResult addItems(Collection<GameItem> items, ActionReason reason) {
                if (!winnerPlayer.acceptRewards) {
                    return InventoryAddResult.rejected(items, InventoryAddResult.Status.CAPACITY_FULL);
                }
                for (var item : items) {
                    paid.merge(item.getItemId(), item.getCount(), Integer::sum);
                }
                return new InventoryAddResult(items.stream()
                        .map(item -> new InventoryAddResult.Entry(
                                item.getItemId(), item.getCount(), item.getCount(),
                                InventoryAddResult.Status.ADDED))
                        .toList());
            }
        };
        long period = system.rotationPeriod(new Date());
        assertEquals(daily, period != 0);
        var records = winner.getRecordMap();
        var otherRecords = otherPlayer.getRecordMap();
        otherRecords.get(2009).setLevelStars(901, 2);

        for (int i = 9; i <= 12; i++) {
            var record = new TowerLevelRecord(2000 + i);
            for (int chamber = 1; chamber <= 3; chamber++) {
                record.setLevelStars(i * 100 + chamber, 3);
            }
            record.setFloorStarRewardProgress(9);
            records.put(2000 + i, record);
        }
        records.get(2012).setLevelStars(1203, 2);
        winner.resetCompletedSchedule();
        assertEquals(8, records.get(2012).getStarCount());
        assertTrue(paid.isEmpty());

        records.get(2012).setLevelStars(1203, 3);
        winner.resetCompletedSchedule();
        assertEquals(9, records.get(2012).getStarCount());
        assertTrue(paid.isEmpty());

        winnerPlayer.acceptRewards = true;
        winner.resetCompletedSchedule();
        winner.resetCompletedSchedule();
        assertEquals(expectedBonus, paid.keySet());
        assertTrue(paid.get(224) >= 4 && paid.get(224) <= 6);
        assertFalse(records.containsKey(2012));
        assertEquals(0, records.get(2009).getStarCount());
        assertEquals(9, records.get(1008).getStarCount());
        assertEquals(2, otherRecords.get(2009).getStarCount());

        var response =
                TowerAllDataRsp.parseFrom(new PacketTowerAllDataRsp(system, winner).getData());
        assertEquals(daily, response.getNextScheduleChangeTime() > Instant.now().getEpochSecond());
        assertEquals(period, winner.getTowerData().lastRotationPeriod);
    }

    @Test
    void personalScheduleExpiresAtTheNextDailyReset() throws Exception {
        GAME_OPTIONS.tower.scheduleId = 0;
        GAME_OPTIONS.tower.rotate = true;
        GAME_OPTIONS.tower.resetOnFullClear = true;
        var personal = schedule("schedules");
        var system = system(personal);
        var global = schedule("schedules", 46, SCHEDULE_FLOORS);
        GameData.getTowerScheduleDataMap().put(global.getScheduleId(), global);
        markFixtureScenesScripted(system);

        var now = Date.from(Instant.parse("2026-12-02T12:00:00Z"));
        long period = system.rotationPeriod(now);
        var data = new TowerData();
        data.lastScheduleId = personal.getScheduleId();
        data.lastRotationPeriod = period;
        assertSame(personal, system.getPlayerSchedule(data, new Date(period + 86_399_999)));
        assertSame(global, system.getPlayerSchedule(data, new Date(period + 86_400_000)));
    }

    @Test
    void orderedCycleStartsAtElevenAfterEveryTimeoutAndWrap() throws Exception {
        var original = GAME_OPTIONS.tower.orderedScheduleIds;
        try {
            GAME_OPTIONS.tower.scheduleId = 0;
            GAME_OPTIONS.tower.orderedScheduleIds = new int[] {46, 45};
            var system = system(schedule("schedules"));
            GameData.getTowerScheduleDataMap().put(46, schedule("schedules", 46, SCHEDULE_FLOORS));
            markFixtureScenesScripted(system);
            var owner = player(system);
            owner.getTowerData().lastScheduleId = 123;
            var tower = new TowerManager(owner);
            var records = tower.getRecordMap();
            var data = tower.getTowerData();
            assertEquals(46, data.lastScheduleId);
            assertEquals(2011, system.getNextFloorId(1008));
            assertTrue(tower.canSelectFloor(2011));
            assertFalse(tower.canSelectFloor(2012));
            owner.packets = new java.util.ArrayList<>();
            tower.refreshScheduleBrief(System.currentTimeMillis());
            var start = TowerBriefDataNotify.parseFrom(owner.packets.getLast().getData());
            assertEquals(18, start.getTotalStarNum());
            assertEquals(10, start.getLastFloorIndex());
            assertEquals(3, start.getLastLevelIndex());
            assertEquals(46, tower.getRotation().scheduleId());
            assertEquals(data.cycleStartMillis + 86_400_000L, tower.getRotation().endsAt());
            records.get(2011).setLevelStars(1101, 3);
            var menu = TowerAllDataRsp.parseFrom(new PacketTowerAllDataRsp(system, tower).getData());
            assertEquals(11, menu.getSkipToFloorIndex());
            assertEquals(3, menu.getTowerSkipFloorStateValue());
            assertEquals(0, menu.getSkipFloorGrantedRewardItemMapCount());
            assertEquals(Retcode.RET_TOWER_SKIP_REWARD_ALREADY_TAKEN, tower.claimSkipReward());
            for (int floor : List.of(2009, 2010)) {
                assertEquals(9, records(menu).get(floor).getFloorStarRewardProgress());
                assertEquals(9, records.get(floor).getStarCount());
                assertFalse(tower.claimFloorStarReward(floor));
                assertFalse(tower.canSelectFloor(floor));
            }
            assertEquals(86_400, menu.getNextScheduleChangeTime() - menu.getScheduleStartTime());
            data.cycleStartMillis -= 3 * 86_400_000L;
            menu = TowerAllDataRsp.parseFrom(new PacketTowerAllDataRsp(system, tower).getData());
            assertEquals(45, menu.getTowerScheduleId());
            assertEquals(11, menu.getSkipToFloorIndex());
            assertEquals(0, records.get(2011).getStarCount());
            assertEquals(9, records.get(2009).getStarCount());
            assertEquals(9, records.get(2010).getStarCount());
            assertEquals(9, records.get(1008).getStarCount());
            assertEquals(123, owner.getTowerData().lastScheduleId);
            data.cycleStartMillis -= 86_400_000L;
            tower.getRecordMap();
            assertEquals(46, data.lastScheduleId);
            assertEquals(11, tower.getSkipToFloorIndex());
            GAME_OPTIONS.tower.orderedScheduleIds = new int[] {46, 47};
            assertNull(tower.getCurrentSchedule());
        } finally {
            GAME_OPTIONS.tower.orderedScheduleIds = original;
        }
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
        "0,10,3,18", "1,11,1,20", "2,11,2,23"
    })
    void handbookSeparatesAbsoluteFloorFromStars(
            int clears, int floor, int chamber, int stars) throws Exception {
        var original = GAME_OPTIONS.tower.orderedScheduleIds;
        try {
            GAME_OPTIONS.tower.scheduleId = 0;
            GAME_OPTIONS.tower.orderedScheduleIds = new int[] {45};
            var system = system(schedule("schedules"));
            markFixtureScenesScripted(system);
            var owner = player(system);
            owner.packets = new java.util.ArrayList<>();
            var tower = new TowerManager(owner);
            var records = tower.getRecordMap();
            if (clears > 0) records.get(2011).setLevelStars(1101, 2);
            if (clears > 1) records.get(2011).setLevelStars(1102, 3);
            tower.refreshScheduleBrief(System.currentTimeMillis());
            var wire = com.google.protobuf.UnknownFieldSet.parseFrom(owner.packets.getLast().getData());
            assertEquals(List.of((long) floor), wire.getField(7).getVarintList());
            assertEquals(List.of((long) chamber), wire.getField(1).getVarintList());
            assertEquals(List.of((long) stars), wire.getField(6).getVarintList());
        } finally {
            GAME_OPTIONS.tower.orderedScheduleIds = original;
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {2009, 2010, 2011, 2012})
    void migratingOrderedRunsKeepsUpperFloorProgressAndExpiresLowerClaims(int current) throws Exception {
        var original = GAME_OPTIONS.tower.orderedScheduleIds;
        try {
            GAME_OPTIONS.tower.scheduleId = 0;
            GAME_OPTIONS.tower.orderedScheduleIds = new int[] {45};
            var system = system(schedule("schedules"));
            markFixtureScenesScripted(system);
            var owner = player(system);
            owner.packets = new java.util.ArrayList<>();
            var tower = new TowerManager(owner);
            var data = tower.getTowerData();
            data.lastScheduleId = 45;
            long start = System.currentTimeMillis() - 123_000;
            data.cycleStartMillis = start;
            data.currentFloorId = current;
            data.chamberCheckpoint = true;
            data.currentLevel = 1;
            data.skipFloorState = 2;
            data.skipFloorGrantedRewards = Map.of(201, 500);
            data.recordMap = new HashMap<>();
            var lower = new TowerLevelRecord(2009).setLevelStars(901, 1);
            lower.setChamberRewardPending(901, true);
            data.recordMap.put(2009, lower);
            var upper = new TowerLevelRecord(2011).setLevelStars(1101, 3);
            upper.setFloorStarRewardProgress(3);
            data.recordMap.put(2011, upper);
            var records = tower.getRecordMap();
            assertEquals(start, data.cycleStartMillis);
            assertEquals(current < 2011 ? 0 : current, data.currentFloorId);
            assertEquals(current >= 2011, data.chamberCheckpoint);
            assertSame(upper, records.get(2011));
            assertEquals(3, upper.getFloorStarRewardProgress());
            assertFalse(records.get(2009).isChamberRewardPending(901));
            assertTrue(tower.getSkipFloorGrantedRewards().isEmpty());
            assertEquals(Retcode.RET_TOWER_SKIP_REWARD_ALREADY_TAKEN, tower.claimSkipReward());
            tower.refreshScheduleBrief(System.currentTimeMillis());
            var brief = TowerBriefDataNotify.parseFrom(owner.packets.getLast().getData());
            assertEquals(21, brief.getTotalStarNum());
            assertEquals(11, brief.getLastFloorIndex());
        } finally {
            GAME_OPTIONS.tower.orderedScheduleIds = original;
        }
    }

    private static TowerScheduleData schedule(String key) {
        return schedule(key, SCHEDULE_ID, SCHEDULE_FLOORS);
    }

    private static TowerScheduleData schedule(String key, int scheduleId, List<Integer> floors) {
        var data =
                JsonUtils.decode(
"""
{"scheduleId":%d,"entranceFloorId":[1001,1002,1003,1004,1005,1006,1007,1008],
 "%s":[null,{}, {"floorList":[]}, {"floorList":%s}]}
"""
                                .formatted(scheduleId, key, floors),
                        TowerScheduleData.class);
        data.onLoad();
        return data;
    }

    private static TowerSystem system(TowerScheduleData schedule) {
        GameData.getTowerScheduleDataMap().put(schedule.getId(), schedule);
        var system = new TowerSystem(null);
        var config = system.getTowerScheduleConfig();
        config.setScheduleStartTime(new Date(0));
        config.setNextScheduleChangeTime(new Date(2_000_000_000_000L));
        return system;
    }

    private static RecordingPlayer player(TowerSystem system) throws Exception {
        var server = allocate(GameServer.class);
        field(GameServer.class, "towerSystem").set(server, system);
        var player = allocate(RecordingPlayer.class);
        player.server = server;
        return player;
    }

    private static Map<Integer, TowerFloorRecord> records(TowerAllDataRsp response) {
        return response.getTowerFloorRecordListList().stream()
                .collect(Collectors.toMap(TowerFloorRecord::getFloorId, record -> record));
    }

    private void isolate(Map<Integer, ?> resources) {
        originalResources.put(resources, new HashMap<>(resources));
        resources.clear();
    }

    private static Field field(Class<?> type, String name) throws Exception {
        var field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static <T> T allocate(Class<T> type) throws Exception {
        var unsafe = (Unsafe) field(Unsafe.class, "theUnsafe").get(null);
        return type.cast(unsafe.allocateInstance(type));
    }

    private static final class RecordingPlayer extends Player {
        private GameServer server;
        private int saves;
        private Inventory inventory;
        private boolean acceptRewards;

        @Override
        public Inventory getInventory() {
            return inventory;
        }

        @Override
        public void dropMessage(Object message) {}

        private List<BasePacket> packets;
        private int briefCount;
        private Map<Integer, List<Object>> briefFields;

        @Override
        public void sendPacket(emu.grasscutter.net.packet.BasePacket packet) {
            if (packets != null) {
                packets.add(packet);
            } else if (packet instanceof emu.grasscutter.server.packet.send.PacketTowerBriefDataNotify) {
                briefCount++;
                briefFields = emu.grasscutter.utils.ProtoWire.parse(packet.getData());
            } else {
                super.sendPacket(packet);
            }
        }

        @Override
        public boolean isOnline() {
            return true;
        }

        @Override
        public GameServer getServer() {
            return server;
        }

        @Override
        public void save() {
            saves++;
        }
    }
}
