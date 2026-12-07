package emu.grasscutter.server.packet.recv;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.binout.ScenePointEntry;
import emu.grasscutter.data.common.PointData;
import emu.grasscutter.data.excels.dungeon.DungeonData;
import emu.grasscutter.data.excels.dungeon.DungeonEntryData;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.GetDailyDungeonEntryInfoReqOuterClass.GetDailyDungeonEntryInfoReq;
import emu.grasscutter.net.proto.GetDailyDungeonEntryInfoRspOuterClass.GetDailyDungeonEntryInfoRsp;
import emu.grasscutter.net.proto.PacketHeadOuterClass.PacketHead;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.utils.JsonUtils;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.parallel.ResourceLock;

@ResourceLock("GameData")
@ExtendWith(ServerResourceFixture.class)
class DomainHandbookRefreshTest {
    @Test
    void skipsUnchangedPollsAndSendsAgainAfterAnIdleGapOrReconnect() throws Exception {
        var elapsed = new AtomicLong();
        var handler = new HandlerGetDailyDungeonEntryInfoReq(elapsed::get);
        var session = new CaptureSession();
        request(handler, session, 3, 340);
        for (int sequence = 341; sequence < 345; sequence++) {
            elapsed.addAndGet(Duration.ofSeconds(6).toNanos());
            request(handler, session, 3, sequence);
        }
        assertEquals(1, session.replies.size());
        assertSequence(340, session.replies.getFirst());

        var reconnected = new CaptureSession();
        request(handler, reconnected, 3, 345);
        assertEquals(1, reconnected.replies.size());
        assertSequence(345, reconnected.replies.getFirst());

        elapsed.addAndGet(Duration.ofSeconds(11).toNanos());
        request(handler, session, 3, 346);
        assertEquals(2, session.replies.size());
        assertSequence(346, session.replies.getLast());
    }

    @Test
    void sendsChangedDiscoveryStateDuringPolling() throws Exception {
        int scene = 993, pointId = 775, configId = 990898, dungeonId = 990899;
        int pointKey = (scene << 16) + pointId;
        var entries = GameData.getDungeonEntryDataMap();
        var points = GameData.getScenePointEntryMap();
        var dungeons = GameData.getDungeonDataMap();
        try {
            entries.put(
                    configId,
                    JsonUtils.decode(
                            """
                            {"id":990898,"sceneId":993,"dungeonEntryId":775,"isShowInAdvHandbook":true}
                            """,
                            DungeonEntryData.class));
            var point =
                    JsonUtils.decode(
                            "{\"id\":775,\"$type\":\"DungeonEntry\",\"dungeonIds\":[990899]}",
                            PointData.class);
            points.put(pointKey, new ScenePointEntry(scene, point));
            dungeons.put(dungeonId, JsonUtils.decode("{\"id\":990899}", DungeonData.class));

            var elapsed = new AtomicLong();
            var handler = new HandlerGetDailyDungeonEntryInfoReq(elapsed::get);
            var session = new CaptureSession();
            request(handler, session, scene, 340);
            session.player.getUnlockedScenePoints(scene).add(pointId);
            elapsed.addAndGet(Duration.ofSeconds(6).toNanos());
            request(handler, session, scene, 341);
            assertEquals(2, session.replies.size());
            assertSequence(341, session.replies.getLast());
            var response = GetDailyDungeonEntryInfoRsp.parseFrom(session.replies.getLast().getData());
            assertTrue(response.getDailyDungeonInfoList(0).getIsQuickOpen());
        } finally {
            entries.remove(configId);
            points.remove(pointKey);
            dungeons.remove(dungeonId);
        }
    }

    private static void request(
            HandlerGetDailyDungeonEntryInfoReq handler,
            CaptureSession session,
            int scene,
            int sequence)
            throws Exception {
        var payload = GetDailyDungeonEntryInfoReq.newBuilder().setSceneId(scene).build();
        var header = PacketHead.newBuilder().setClientSequenceId(sequence).build();
        handler.handle(session, header.toByteArray(), payload.toByteArray());
    }

    private static void assertSequence(int sequence, BasePacket reply) throws Exception {
        assertEquals(PacketOpcodes.GetDailyDungeonEntryInfoRsp, reply.getOpcode());
        assertEquals(sequence, PacketHead.parseFrom(reply.getHeader()).getClientSequenceId());
    }

    private static final class CaptureSession extends GameSession {
        private final Player player = new Player();
        private final List<BasePacket> replies = new ArrayList<>();

        CaptureSession() {
            super(null);
        }

        @Override
        public Player getPlayer() {
            return player;
        }

        @Override
        public void send(BasePacket packet) {
            replies.add(packet);
        }
    }
}
