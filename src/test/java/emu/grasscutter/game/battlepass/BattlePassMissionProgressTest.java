package emu.grasscutter.game.battlepass;

import static emu.grasscutter.game.props.BattlePassMissionStatus.*;
import static emu.grasscutter.game.props.WatcherTriggerType.*;
import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.BattlePassMissionData;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.WatcherTriggerType;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.BattlePassAllDataNotifyOuterClass.BattlePassAllDataNotify;
import emu.grasscutter.net.proto.BattlePassMissionUpdateNotifyOuterClass.BattlePassMissionUpdateNotify;
import emu.grasscutter.net.proto.TakeBattlePassMissionPointReqOuterClass.TakeBattlePassMissionPointReq;
import emu.grasscutter.net.proto.TakeBattlePassMissionPointRspOuterClass.TakeBattlePassMissionPointRsp;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.recv.HandlerTakeBattlePassMissionPointReq;
import emu.grasscutter.server.packet.send.PacketBattlePassAllDataNotify;
import emu.grasscutter.utils.JsonUtils;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
class BattlePassMissionProgressTest {
    private final Map<Integer, BattlePassMissionData> originals = new HashMap<>();
    private final BattlePassSystem system = new BattlePassSystem(null);
    private final List<BasePacket> packets = new ArrayList<>();
    private final Player player = new Player() {
        final BattlePassManager pass = new BattlePassManager(this) {
            @Override public void save() {}
            @Override public void triggerMission(WatcherTriggerType type, int param, int count) {
                system.triggerMission(player, type, param, count);
            }
        };

        @Override public BattlePassManager getBattlePassManager() { return pass; }
        @Override public void sendPacket(BasePacket packet) { packets.add(packet); }
    };
    private final BattlePassManager pass = player.getBattlePassManager();

    private void define(int id, String type, int goal, String parameter, boolean weekly) {
        define(id, type, goal, parameter, weekly ? "CYCLE_CROSS_SCHEDULE" : "DAILY");
    }

    private void define(int id, String type, int goal, String parameter, String refresh) {
        var data = JsonUtils.decode("""
                {"id":%d,"progress":%d,"addPoint":450,"scheduleId":%d,
                 "refreshType":"BATTLE_PASS_MISSION_REFRESH_%s",
                 "triggerConfig":{"triggerType":"%s","paramList":["%s","","",""]}}
                """.formatted(id, goal, refresh.equals("SCHEDULE") ? 7300 : 0, refresh, type, parameter),
                BattlePassMissionData.class);
        data.onLoad();
        originals.put(id, GameData.getBattlePassMissionDataMap().put(id, data));
    }

    @AfterEach
    void restore() {
        var definitions = GameData.getBattlePassMissionDataMap();
        originals.forEach((id, previous) -> {
            if (previous == null) definitions.remove(id.intValue());
            else definitions.put(id.intValue(), previous);
        });
    }

    private List<Integer> claim(int... ids) throws Exception {
        var replies = new ArrayList<BasePacket>();
        var session = new GameSession(null) {
            @Override public Player getPlayer() { return BattlePassMissionProgressTest.this.player; }
            @Override public void send(BasePacket packet) { replies.add(packet); }
        };
        var req = TakeBattlePassMissionPointReq.newBuilder();
        for (int id : ids) req.addMissionIdList(id);
        new HandlerTakeBattlePassMissionPointReq().handle(session, new byte[0], req.build().toByteArray());
        return TakeBattlePassMissionPointRsp.parseFrom(replies.getFirst().getData()).getMissionIdListList();
    }

    @Test
    void startupBeforeResourcesStillCreditsLoginAndRecoveredDailyCommissions() throws Exception {
        define(72001, "TRIGGER_LOGIN", 1, "", false);
        define(72002, "TRIGGER_DAILY_TASK", 4, "", false);
        system.triggerMission(player, TRIGGER_LOGIN);
        pass.syncDailyCommissions(3);
        pass.syncDailyCommissions(3);
        assertEquals(3, pass.loadMissionById(72002).getProgress());
        system.triggerMission(player, TRIGGER_DAILY_TASK);
        assertEquals(List.of(72001, 72002), claim(72001, 72002));
        pass.syncDailyCommissions(4);
        system.triggerMission(player, TRIGGER_LOGIN);
        assertEquals(MISSION_STATUS_POINT_TAKEN, pass.loadMissionById(72001).getStatus());
        assertEquals(List.of(), claim(72001, 72002));
        assertEquals(900, pass.getCyclePoints());
    }

    @Test
    void repeatableResourceDomainsCountOnCompletion() {
        assertTrue(emu.grasscutter.game.dungeons.enums.DungeonType.DUNGEON_DAILY_FIGHT
                .isCountsToBattlepass());
        define(73008, "TRIGGER_FINISH_DUNGEON", 10, "", true);
        for (int i = 0; i < 10; i++) system.triggerMission(player, TRIGGER_FINISH_DUNGEON);
        assertEquals(MISSION_STATUS_FINISHED, pass.loadMissionById(73008).getStatus());
    }

    @Test
    void domainMissionResetsOnlyAfterSuccessfulClaimAndCanBeEarnedAgain() throws Exception {
        define(73008, "TRIGGER_FINISH_DUNGEON", 10, "", true);
        define(73007, "TRIGGER_COST_MATERIAL", 500000, "202", true);
        system.triggerMission(player, TRIGGER_FINISH_DUNGEON, 0, 10);
        system.triggerMission(player, TRIGGER_COST_MATERIAL, 202, 250000);
        var weekly = pass.loadMissionById(73008);
        assertEquals(MISSION_STATUS_FINISHED, weekly.getStatus());
        assertEquals(List.of(), claim(73007));
        system.triggerMission(player, TRIGGER_FINISH_DUNGEON);
        assertEquals(10, weekly.getProgress());
        assertEquals(List.of(73008), claim(73008, 73008));
        assertEquals(MISSION_STATUS_UNFINISHED, weekly.getStatus());
        assertEquals(0, weekly.getProgress());
        assertEquals(250000, pass.loadMissionById(73007).getProgress());
        var last = packets.stream().filter(p -> p.getOpcode() == PacketOpcodes.BattlePassMissionUpdateNotify)
                .reduce((a, b) -> b).orElseThrow();
        var update = BattlePassMissionUpdateNotify.parseFrom(last.getData()).getMissionList(0);
        assertEquals(73008, update.getMissionId());
        assertEquals(0, update.getCurProgress());
        assertEquals(1, update.getMissionStatusValue());
        assertEquals(List.of(), claim(73008));
        system.triggerMission(player, TRIGGER_FINISH_DUNGEON, 0, 10);
        assertEquals(List.of(73008), claim(73008));
        assertEquals(900, pass.getCyclePoints());
    }

    @Test
    void twelveNewAbyssStarsCanBeClaimedAgainWithoutAddingWeeklyPoints() throws Exception {
        int id = 40413;
        define(id, "TRIGGER_TOWER_STARS_NUM_CROSS_BP_SCHEDULE", 12, "", "SCHEDULE");
        define(40414, "TRIGGER_TOWER_STARS_NUM_CROSS_BP_SCHEDULE", 6, "", "SCHEDULE");
        var mission = pass.loadMissionById(id);
        // A save from before the fix already received the first payout.
        mission.setStatus(MISSION_STATUS_POINT_TAKEN);
        mission.setProgress(12);
        pass.setPlayer(player);
        assertEquals(MISSION_STATUS_UNFINISHED, mission.getStatus());
        assertEquals(0, mission.getProgress());
        assertTrue(claim(id).isEmpty());
        assertEquals(0, pass.getPoint());

        system.triggerMission(player, TRIGGER_TOWER_STARS_NUM, 0, 11);
        assertTrue(claim(id).isEmpty());
        pass.setPlayer(player);
        pass.resetWeeklyProgress();
        assertEquals(11, mission.getProgress());
        system.triggerMission(player, TRIGGER_TOWER_STARS_NUM, 0, 1);
        assertEquals(List.of(id), claim(id, id));
        assertEquals(0, mission.getProgress());
        assertEquals(MISSION_STATUS_UNFINISHED, mission.getStatus());
        assertTrue(claim(id).isEmpty());
        system.triggerMission(player, TRIGGER_TOWER_STARS_NUM, 0, 12);
        assertEquals(List.of(id), claim(id));
        assertEquals(2 * mission.getData().getAddPoint(), pass.getPoint());
        assertEquals(0, pass.getCyclePoints());
        assertFalse(pass.loadMissionById(40414).getData().repeatsAfterClaim());
    }

    @Test
    void onlySelectedClaimsResetAndOrdinaryWeekliesStayClaimedThroughLogin() throws Exception {
        define(73003, "TRIGGER_MONSTER_DIE", 10, "", true);
        define(73008, "TRIGGER_FINISH_DUNGEON", 10, "", true);
        define(73009, "TRIGGER_FINISH_BLOSSOM_PROGRESS", 15, "", true);
        define(73020, "TRIGGER_WEEKLY_BOSS_KILL", 3, "", true);
        define(40012, "TRIGGER_ROLE_COMBAT_FINISH_ROUND", 1, "8", "SCHEDULE");
        define(40413, "TRIGGER_TOWER_STARS_NUM_CROSS_BP_SCHEDULE", 12, "", "SCHEDULE");
        define(73006, "TRIGGER_CONSUME_RESIN", 1200, "", true);
        define(40011, "TRIGGER_GACHA_NUM", 50, "", "SCHEDULE");
        var repeatable = List.of(73003, 73008, 73009, 73020, 40012, 40413);
        var batch = new ArrayList<>(repeatable);
        batch.addAll(List.of(73006, 40011));
        for (int id : batch) {
            var mission = pass.loadMissionById(id);
            mission.setProgress(mission.getData().getProgress());
            mission.setStatus(MISSION_STATUS_FINISHED);
        }
        int[] ids = batch.stream().mapToInt(Integer::intValue).toArray();
        assertEquals(batch, claim(ids));
        assertEquals(5 * 450, pass.getCyclePoints());
        assertTrue(claim(ids).isEmpty());
        for (int id : repeatable) {
            var mission = pass.loadMissionById(id);
            assertEquals(MISSION_STATUS_UNFINISHED, mission.getStatus());
            assertEquals(0, mission.getProgress());
            // Simulate an older saved claim on login.
            mission.setStatus(MISSION_STATUS_POINT_TAKEN);
            mission.setProgress(mission.getData().getProgress());
        }
        pass.setPlayer(player);
        for (int id : repeatable) {
            assertEquals(MISSION_STATUS_UNFINISHED, pass.loadMissionById(id).getStatus());
            assertEquals(0, pass.loadMissionById(id).getProgress());
        }
        system.triggerMission(player, TRIGGER_COST_MATERIAL, 106, 1200);
        assertEquals(MISSION_STATUS_POINT_TAKEN, pass.loadMissionById(73006).getStatus());
        assertEquals(MISSION_STATUS_POINT_TAKEN, pass.loadMissionById(40011).getStatus());
        assertTrue(claim(ids).isEmpty());
        system.triggerMission(player, TRIGGER_TOWER_STARS_NUM, 0, 6);
        pass.resetWeeklyProgress();
        assertEquals(6, pass.loadMissionById(40413).getProgress());
        assertEquals(MISSION_STATUS_POINT_TAKEN, pass.loadMissionById(40011).getStatus());
        system.triggerMission(player, TRIGGER_COST_MATERIAL, 106, 1200);
        assertEquals(List.of(73006), claim(73006));
        assertEquals(MISSION_STATUS_POINT_TAKEN, pass.loadMissionById(73006).getStatus());
    }

    @Test
    void removedMissionsCannotAppearProgressOrPayFromAnOldSave() throws Exception {
        var blocked = List.of(73017, 73018, 73019, 73021);
        for (int id : blocked) define(id, "TRIGGER_DO_COOK", 1, "1", true);
        define(73010, "TRIGGER_DO_COOK", 20, "1", true);
        system.triggerMission(player, TRIGGER_DO_COOK, 1, 4);
        assertEquals(4, pass.loadMissionById(73010).getProgress());
        for (int id : blocked) {
            assertFalse(pass.hasMission(id));
            pass.loadMissionById(id).setStatus(MISSION_STATUS_FINISHED);
        }
        assertTrue(claim(73017, 73018, 73019, 73021).isEmpty());
        var visible = BattlePassAllDataNotify.parseFrom(new PacketBattlePassAllDataNotify(player).getData());
        assertTrue(visible.getMissionListList().stream().noneMatch(m -> blocked.contains(m.getMissionId())));
        assertEquals(0, pass.getCyclePoints());
    }
}
