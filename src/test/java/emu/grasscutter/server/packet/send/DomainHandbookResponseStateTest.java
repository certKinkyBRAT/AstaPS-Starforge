package emu.grasscutter.server.packet.send;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.binout.ScenePointEntry;
import emu.grasscutter.data.common.PointData;
import emu.grasscutter.data.excels.dungeon.DailyDungeonData;
import emu.grasscutter.data.excels.dungeon.DungeonData;
import emu.grasscutter.data.excels.dungeon.DungeonEntryData;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.PlayerProperty;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.DailyDungeonEntryInfoOuterClass.DailyDungeonEntryInfo;
import emu.grasscutter.net.proto.GetDailyDungeonEntryInfoReqOuterClass.GetDailyDungeonEntryInfoReq;
import emu.grasscutter.net.proto.GetDailyDungeonEntryInfoRspOuterClass.GetDailyDungeonEntryInfoRsp;
import emu.grasscutter.net.proto.PacketHeadOuterClass.PacketHead;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.recv.HandlerGetDailyDungeonEntryInfoReq;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.parallel.ResourceLock;

@ResourceLock("GameData")
@ExtendWith(ServerResourceFixture.class)
final class DomainHandbookResponseStateTest {
    private static final Gson GSON = new Gson();

    @Test
    void handbookResponseEchoesTheRequestSequence() throws Exception {
        var session = new CaptureSession();
        var request = GetDailyDungeonEntryInfoReq.newBuilder().setSceneId(3).build();
        var handler = new HandlerGetDailyDungeonEntryInfoReq();
        for (int sequence : List.of(340, 341)) {
            var header = PacketHead.newBuilder().setClientSequenceId(sequence).build();
            handler.handle(session, header.toByteArray(), request.toByteArray());
            assertEquals(PacketOpcodes.GetDailyDungeonEntryInfoRsp, session.reply.getOpcode());
            assertEquals(
                    sequence,
                    PacketHead.parseFrom(session.reply.getHeader()).getClientSequenceId());
        }
    }

    @Test
    void missingHandbookFlagDoesNotListDomain() {
        var unflagged =
                GSON.fromJson(
                        "{\"id\":99001,\"sceneId\":991,\"dungeonEntryId\":77}",
                        DungeonEntryData.class);
        var flagged =
                GSON.fromJson(
                        "{\"id\":99002,\"sceneId\":991,\"dungeonEntryId\":78,"
                                + "\"isShowInAdvHandbook\":true}",
                        DungeonEntryData.class);
        assertFalse(unflagged.isShowInAdvHandbook());
        assertTrue(flagged.isShowInAdvHandbook());
    }

    @Test
    void handbookReportsUnlockAndDungeonCompletionIndependently() throws Exception {
        int configId = 990882, sceneId = 991, pointId = 773, dungeonId = 990883;
        int pointKey = (sceneId << 16) + pointId;
        var entries = GameData.getDungeonEntryDataMap();
        var points = GameData.getScenePointEntryMap();
        var dungeons = GameData.getDungeonDataMap();
        var previousDungeon = dungeons.put(dungeonId, dungeon(dungeonId, 1));
        var previousEntry =
                entries.put(
                        configId,
                        GSON.fromJson(
                                "{\"id\":990882,\"sceneId\":991,\"dungeonEntryId\":773,"
                                        + "\"isShowInAdvHandbook\":true}",
                                DungeonEntryData.class));
        var previousPoint =
                points.put(
                        pointKey,
                        new ScenePointEntry(
                                sceneId,
                                GSON.fromJson(
                                        "{\"id\":773,\"$type\":\"DungeonEntry\",\"dungeonIds\":[990883]}",
                                        PointData.class)));
        try {
            var player = new Player();
            var locked = response(player, sceneId);
            assertEquals(1, locked.getDailyDungeonInfoListCount());
            var entry = locked.getDailyDungeonInfoList(0);
            assertEquals(pointId, entry.getDungeonEntryId());
            assertEquals(configId, entry.getDungeonEntryConfigId());
            assertEquals(List.of(dungeonId), entry.getDungeonIdListList());
            assertEquals(1, DailyDungeonEntryInfo.DUNGEON_ID_LIST_FIELD_NUMBER);
            assertEquals(12, DailyDungeonEntryInfo.FHAEFOBOCPA_FIELD_NUMBER);
            assertEquals(13, DailyDungeonEntryInfo.FKGGIKIPKOB_FIELD_NUMBER);
            assertTrue(entry.getFHAEFOBOCPA());
            assertTrue(entry.getFKGGIKIPKOB());
            assertFalse(locked.getDailyDungeonInfoList(0).getIsQuickOpen());
            assertFalse(
                    locked.getDailyDungeonInfoList(0).getRecommendDungeonEntryInfo().getIsPassed());

            player.getUnlockedScenePoints(sceneId).add(pointId);
            var unlocked = response(player, sceneId);
            assertTrue(unlocked.getDailyDungeonInfoList(0).getIsQuickOpen());
            assertFalse(
                    unlocked.getDailyDungeonInfoList(0)
                            .getRecommendDungeonEntryInfo()
                            .getIsPassed());

            player.getPlayerProgress().getCompletedDungeons().add(dungeonId);
            var cleared = response(player, sceneId);
            assertTrue(cleared.getDailyDungeonInfoList(0).getIsQuickOpen());
            assertTrue(
                    cleared.getDailyDungeonInfoList(0)
                            .getRecommendDungeonEntryInfo()
                            .getIsPassed());

            player.getForceLockedScenePoints(sceneId).add(pointId);
            assertFalse(response(player, sceneId).getDailyDungeonInfoList(0).getIsQuickOpen());
        } finally {
            if (previousEntry == null) entries.remove(configId);
            else entries.put(configId, previousEntry);
            if (previousPoint == null) points.remove(pointKey);
            else points.put(pointKey, previousPoint);
            if (previousDungeon == null) dungeons.remove(dungeonId);
            else dungeons.put(dungeonId, previousDungeon);
        }
    }

    @Test
    void previewUsesTodaysHighestEligibleTierAtTheServerReset() throws Exception {
        int sceneId = 992, pointId = 774, configId = 990892, rotationId = 990893;
        int pointKey = (sceneId << 16) + pointId;
        var rotation =
                GSON.fromJson(
                        """
                        {"id":990893,"sunday":[990894,990895,990896,990897],
                         "monday":[990894,990895],"tuesday":[990896,990897],
                         "wednesday":[],"thursday":[],"friday":[],"saturday":[]}
                        """,
                        DailyDungeonData.class);
        rotation.onLoad();
        var point = GSON.fromJson(
                "{\"id\":774,\"$type\":\"DungeonEntry\",\"dungeonRandomList\":[990893]}",
                PointData.class);
        var entries = GameData.getDungeonEntryDataMap();
        var points = GameData.getScenePointEntryMap();
        var rotations = GameData.getDailyDungeonDataMap();
        var dungeons = GameData.getDungeonDataMap();
        try {
            entries.put(
                    configId,
                    GSON.fromJson(
                            "{\"id\":990892,\"sceneId\":992,\"dungeonEntryId\":774,"
                                    + "\"isShowInAdvHandbook\":true}",
                            DungeonEntryData.class));
            rotations.put(rotationId, rotation);
            dungeons.put(990894, dungeon(990894, 20));
            dungeons.put(990895, dungeon(990895, 45));
            dungeons.put(990896, dungeon(990896, 20));
            dungeons.put(990897, dungeon(990897, 45));
            point.updateDailyDungeon();
            points.put(pointKey, new ScenePointEntry(sceneId, point));

            var player = new Player();
            player.setProperty(PlayerProperty.PROP_PLAYER_LEVEL, 40, false);
            var sunday = response(player, sceneId, "2026-12-06T19:59:59Z");
            assertEquals(4, sunday.getDungeonIdListCount());
            var monday = response(player, sceneId, "2026-12-06T20:00:00Z");
            assertEquals(List.of(990894, 990895), monday.getDungeonIdListList());
            assertEquals(990894, monday.getRecommendDungeonEntryInfo().getDungeonId());

            player.setProperty(PlayerProperty.PROP_PLAYER_LEVEL, 45, false);
            var tuesday = response(player, sceneId, "2026-12-07T20:00:00Z");
            assertEquals(List.of(990897, 990896), tuesday.getDungeonIdListList());
            assertEquals(990897, tuesday.getRecommendDungeonId());
            assertEquals(4, point.getDungeonIds().length);
        } finally {
            entries.remove(configId);
            points.remove(pointKey);
            rotations.remove(rotationId);
            for (int id : List.of(990894, 990895, 990896, 990897)) {
                dungeons.remove(id);
            }
        }
    }

    private static DungeonData dungeon(int id, int rank) {
        return GSON.fromJson(
                "{\"id\":%d,\"limitLevel\":%d}".formatted(id, rank), DungeonData.class);
    }

    private static DailyDungeonEntryInfo response(Player player, int sceneId, String instant)
            throws Exception {
        return GetDailyDungeonEntryInfoRsp.parseFrom(
                        new PacketGetDailyDungeonEntryInfoRsp(player, sceneId, Instant.parse(instant))
                                .getData())
                .getDailyDungeonInfoList(0);
    }

    private static GetDailyDungeonEntryInfoRsp response(Player player, int sceneId)
            throws Exception {
        return GetDailyDungeonEntryInfoRsp.parseFrom(
                new PacketGetDailyDungeonEntryInfoRsp(player, sceneId).getData());
    }

    private static final class CaptureSession extends GameSession {
        private final Player player = new Player();
        private BasePacket reply;

        CaptureSession() {
            super(null);
        }

        @Override
        public Player getPlayer() {
            return player;
        }

        @Override
        public void send(BasePacket packet) {
            reply = packet;
        }
    }
}
