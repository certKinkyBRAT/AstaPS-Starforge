package emu.grasscutter.game.battlepass;

import static emu.grasscutter.config.Configuration.GAME_OPTIONS;
import static emu.grasscutter.game.props.BattlePassMissionStatus.*;
import static emu.grasscutter.game.props.WatcherTriggerType.*;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.GameConstants;
import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.BattlePassMissionData;
import emu.grasscutter.game.dailytask.DailyTask;
import emu.grasscutter.game.dailytask.DailyTaskManager;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.PlayerProperty;
import emu.grasscutter.game.props.WatcherTriggerType;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.BattlePassAllDataNotifyOuterClass.BattlePassAllDataNotify;
import emu.grasscutter.net.proto.BattlePassCurScheduleUpdateNotifyOuterClass.BattlePassCurScheduleUpdateNotify;
import emu.grasscutter.net.proto.SetBattlePassViewedReqOuterClass.SetBattlePassViewedReq;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.recv.HandlerSetBattlePassViewedReq;
import emu.grasscutter.server.packet.send.PacketBattlePassAllDataNotify;
import emu.grasscutter.utils.JsonUtils;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

@ExtendWith(ServerResourceFixture.class)
class BattlePassGameplayTest {
    @Test
    void configuredScheduleMissionIsShownAndCanEarnPoints() throws Exception {
        var definitions = GameData.getBattlePassMissionDataMap();
        var current = seasonMission(40011, 7300);
        var previous = seasonMission(49998, 6700);
        var originalCurrent = definitions.put(current.getId(), current);
        var originalPrevious = definitions.put(previous.getId(), previous);
        try {
            var player = new RecordingPlayer();
            var pass = player.getBattlePassManager();

            var data =
                    BattlePassAllDataNotify.parseFrom(
                            new PacketBattlePassAllDataNotify(player).getData());
            var visible =
                    data.getMissionListList().stream()
                            .map(mission -> mission.getMissionId())
                            .toList();
            assertTrue(visible.contains(40011));
            assertFalse(visible.contains(49998));

            new BattlePassSystem(null).triggerMission(player, TRIGGER_GACHA_NUM, 0, 50);
            assertEquals(MISSION_STATUS_FINISHED, pass.loadMissionById(40011).getStatus());
            assertFalse(pass.hasMission(49998));
            pass.loadMissionById(49998).setStatus(MISSION_STATUS_FINISHED);

            pass.takeMissionPoint(List.of(49998, 40011));
            assertEquals(MISSION_STATUS_POINT_TAKEN, pass.loadMissionById(40011).getStatus());
            assertEquals(MISSION_STATUS_FINISHED, pass.loadMissionById(49998).getStatus());
        } finally {
            if (originalCurrent == null) definitions.remove(current.getId());
            else definitions.put(current.getId(), originalCurrent);
            if (originalPrevious == null) definitions.remove(previous.getId());
            else definitions.put(previous.getId(), originalPrevious);
        }
    }

    @Test
    void weeklyPointsContinuePastTenThousandAndExcludeSeasonPoints() {
        var pass = new BattlePassManager();
        int cap = 10_000;
        pass.addPointsDirectly(cap - 100, true);
        pass.addPointsDirectly(1200, false);
        assertEquals(cap - 100, pass.getCyclePoints());
        pass.addPointsDirectly(500, true);
        assertEquals(cap + 400, pass.getCyclePoints());
        assertEquals(
                cap + 400 + 1200,
                pass.getLevel() * GameConstants.BATTLE_PASS_POINT_PER_LEVEL + pass.getPoint());
    }

    @Test
    void missionCycleSwitchesAtTheShanghaiWeeklyReset() {
        long mondayReset = OffsetDateTime.parse("2026-12-07T04:00:00+08:00").toEpochSecond();
        var before = SafeBattlePassSchedule.build(null, mondayReset - 1).getCurCycle();
        var after = SafeBattlePassSchedule.build(null, mondayReset).getCurCycle();

        assertEquals(mondayReset - 1, before.getEndTime());
        assertEquals(mondayReset, after.getBeginTime());
        assertEquals(mondayReset + 7 * 24 * 3600 - 1, after.getEndTime());
    }

    @Test
    void thirtyDayPeriodsKeepTheCurrentStartAndClipPartialGameWeeks() {
        long start = OffsetDateTime.parse("2026-11-30T04:00:00+08:00").toEpochSecond();
        long now = OffsetDateTime.parse("2026-12-13T12:00:00+08:00").toEpochSecond();
        assertEquals(start, SafeBattlePassSchedule.beginTime(now));
        // Successive 30-day windows cover every possible starting weekday.
        for (int period = 0; period < 7; period++, start += 30L * 86400) {
            long next = start + 30L * 86400;
            long cursor = start;
            int index = 0;
            while (cursor < next) {
                var schedule = SafeBattlePassSchedule.build(null, cursor);
                var cycle = schedule.getCurCycle();
                assertEquals(start, schedule.getBeginTime());
                assertEquals(next - 1, schedule.getEndTime());
                assertEquals(++index, cycle.getCycleIdx());
                assertEquals(cursor, cycle.getBeginTime());
                long monday = emu.grasscutter.utils.GameDay.nextWeeklyResetTime(cursor);
                assertEquals(Math.min(monday, next) - 1, cycle.getEndTime());
                cursor = cycle.getEndTime() + 1L;
            }
            assertTrue(index == 5 || index == 6);
            assertEquals(start, SafeBattlePassSchedule.beginTime(next - 1));
            assertEquals(next, SafeBattlePassSchedule.beginTime(next));
        }
    }

    @Test
    void loginAndViewedUpdateSendTheSelectedPlanAndFiveWireTiers() throws Exception {
        var player = new RecordingPlayer();
        var packets = new ArrayList<BasePacket>();
        var session =
                new GameSession(null) {
                    @Override
                    public Player getPlayer() {
                        return player;
                    }

                    @Override
                    public void send(BasePacket packet) {
                        packets.add(packet);
                    }
                };
        var plan =
                emu.grasscutter.net.proto.BattlePassSetRewardPlanReq._BattlePassSetRewardPlanReq
                        .newBuilder()
                        .setBattlePassPlan(4)
                        .setIsNoRemind(true)
                        .build();
        new emu.grasscutter.server.packet.recv.HandlerBattlePassSetRewardPlanReq70()
                .handle(session, new byte[0], plan.toByteArray());
        var response =
                emu.grasscutter.net.proto.BattlePassSetRewardPlanRsp._BattlePassSetRewardPlanRsp
                        .parseFrom(packets.getFirst().getData());
        assertTrue(response.getABLMPALDOFI());
        assertEquals(4, response.getBattlePassPlan());
        packets.clear();
        BattlePassCompatHelper.clearPlayerState(player.getUid());
        assertEquals(402, BattlePassCompatHelper.rewardDataKey(player.pass, 2));
        try {
            var login =
                    BattlePassAllDataNotify.parseFrom(
                            new PacketBattlePassAllDataNotify(player).getData());
            assertTrue(login.getHaveCurSchedule() && login.getIsViewed());
            assertTrue(login.getABLMPALDOFI());
            assertEquals(4, login.getBattlePassPlan());
            assertEquals(5, login.getCurSchedule().getRewardPlanOptionListCount());
            for (int i = 0; i < 5; i++) {
                var tier = login.getCurSchedule().getRewardPlanOptionList(i);
                var fields = com.google.protobuf.UnknownFieldSet.parseFrom(tier.toByteArray());
                assertEquals(List.of(i + 1L), fields.getField(9).getVarintList());
                assertEquals(List.of(4L), fields.getField(15).getVarintList());
            }
            var request = SetBattlePassViewedReq.newBuilder().setScheduleId(7300).build();
            new HandlerSetBattlePassViewedReq().handle(session, new byte[0], request.toByteArray());
            assertTrue(player.pass.isViewed());
            assertEquals(1, packets.size());
            assertEquals(
                    PacketOpcodes.SetBattlePassViewedRsp,
                    packets.getFirst().getOpcode());
            var viewed = emu.grasscutter.net.proto.SetBattlePassViewedRspOuterClass.SetBattlePassViewedRsp.parseFrom(packets.getFirst().getData());
            assertEquals(7300, viewed.getScheduleId());
            var update = BattlePassCurScheduleUpdateNotify.parseFrom(
                    new emu.grasscutter.server.packet.send.PacketBattlePassCurScheduleUpdateNotify(player).getData());
            assertTrue(update.getHaveCurSchedule() && update.getIsViewed());
            assertTrue(update.getABLMPALDOFI());
            assertEquals(4, update.getBattlePassPlan());
            assertEquals(
                    login.getCurSchedule().getRewardPlanOptionListList(),
                    update.getCurSchedule().getRewardPlanOptionListList());
        } finally {
            BattlePassCompatHelper.clearPlayerState(player.getUid());
        }
    }

    @Test
    void commissionCompletionCountsOnceEvenIfRepeated() {
        var player = new RecordingPlayer();
        var commissions =
                new DailyTaskManager() {
                    @Override
                    public boolean hasCurrentBoard() {
                        return true;
                    }

                    @Override
                    public void save() {}
                };
        commissions.setPlayer(player);
        commissions
                .getDailyTasks()
                .add(JsonUtils.decode("{\"taskId\":10102,\"finishProgress\":3}", DailyTask.class));

        assertTrue(commissions.finishDailyTask(10102));
        assertFalse(commissions.finishDailyTask(10102));
        assertFalse(commissions.finishDailyTask(10103));
        assertEquals(List.of(new Trigger(TRIGGER_DAILY_TASK, 0, 1)), player.triggers);
    }

    @Test
    void spendingOriginalResinCreditsItsMissionOnlyForSuccessfulPayments() {
        var options = GAME_OPTIONS.resinOptions;
        boolean previous = options.resinUsage;
        var definitions = GameData.getBattlePassMissionDataMap();
        var resin =
                JsonUtils.decode(
                        """
                        {"id":72004,"addPoint":225,"progress":150,
                        "triggerConfig":{"triggerType":"TRIGGER_CONSUME_RESIN","paramList":["","","",""]}}
                        """,
                        BattlePassMissionData.class);
        resin.onLoad();
        var original = definitions.put(resin.getId(), resin);
        var player = new RecordingPlayer();
        player.missionSystem = new BattlePassSystem(null);
        player.getProperties().put(PlayerProperty.PROP_PLAYER_RESIN.getId(), 80);
        try {
            options.resinUsage = true;
            player.missionSystem.triggerMission(player, TRIGGER_COST_MATERIAL, 202, 100);
            assertFalse(player.getBattlePassManager().hasMission(resin.getId()));
            assertTrue(player.getResinManager().useResin(20));
            assertEquals(60, player.getProperty(PlayerProperty.PROP_PLAYER_RESIN));
            assertFalse(player.getResinManager().useResin(61));
            options.resinUsage = false;
            assertTrue(player.getResinManager().useResin(20));
            assertEquals(List.of(new Trigger(TRIGGER_COST_MATERIAL, 106, 20)), player.triggers);
            assertEquals(
                    20, player.getBattlePassManager().loadMissionById(resin.getId()).getProgress());
        } finally {
            options.resinUsage = previous;
            if (original == null) definitions.remove(resin.getId());
            else definitions.put(resin.getId(), original);
        }
    }

    private static BattlePassMissionData seasonMission(int id, int scheduleId) {
        var mission =
                JsonUtils.decode(
                        """
                        {"id":%d,"scheduleId":%d,"addPoint":1200,"progress":50,
                        "refreshType":"BATTLE_PASS_MISSION_REFRESH_SCHEDULE",
                        "triggerConfig":{"triggerType":"TRIGGER_GACHA_NUM","paramList":["","","",""]}}
                        """
                                .formatted(id, scheduleId),
                        BattlePassMissionData.class);
        mission.onLoad();
        return mission;
    }

    private record Trigger(WatcherTriggerType type, int param, int amount) {}

    private static final class RecordingPlayer extends Player {
        final List<Trigger> triggers = new ArrayList<>();
        BattlePassSystem missionSystem;
        private final BattlePassManager pass =
                new BattlePassManager(this) {
                    @Override
                    public void triggerMission(WatcherTriggerType type) {
                        triggerMission(type, 0, 1);
                    }

                    @Override
                    public void triggerMission(WatcherTriggerType type, int param, int progress) {
                        triggers.add(new Trigger(type, param, progress));
                        if (missionSystem != null)
                            missionSystem.triggerMission(
                                    RecordingPlayer.this, type, param, progress);
                    }

                    @Override
                    public void save() {}
                };

        @Override
        public BattlePassManager getBattlePassManager() {
            return pass;
        }

        @Override
        public void sendPacket(BasePacket packet) {}
    }
}
