package emu.grasscutter.server.packet.recv;

import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.GetDailyDungeonEntryInfoReqOuterClass;
import emu.grasscutter.net.proto.PacketHeadOuterClass.PacketHead;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.send.PacketGetDailyDungeonEntryInfoRsp;
import java.time.Duration;
import java.util.Arrays;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.LongSupplier;

@Opcodes(PacketOpcodes.GetDailyDungeonEntryInfoReq)
public class HandlerGetDailyDungeonEntryInfoReq extends PacketHandler {
    // The client polls every six seconds while the Handbook is open.
    private static final long POLL_IDLE_NANOS = Duration.ofSeconds(10).toNanos();
    private final Map<GameSession, Snapshot> snapshots = new WeakHashMap<>();
    private final LongSupplier nanoTime;

    private record Snapshot(int sceneId, byte[] data, long lastRequest) {}

    public HandlerGetDailyDungeonEntryInfoReq() {
        this(System::nanoTime);
    }

    HandlerGetDailyDungeonEntryInfoReq(LongSupplier nanoTime) {
        this.nanoTime = nanoTime;
    }

    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        var req =
                GetDailyDungeonEntryInfoReqOuterClass.GetDailyDungeonEntryInfoReq.parseFrom(
                        payload);
        int sceneId = req.getSceneId();
        if (sceneId <= 0) {
            sceneId = 3;
        }
        int sequence = header == null ? 0 : PacketHead.parseFrom(header).getClientSequenceId();
        var reply = new PacketGetDailyDungeonEntryInfoRsp(session.getPlayer(), sceneId);
        if (shouldRefresh(session, sceneId, reply.getData())) {
            session.send(reply.buildHeader(sequence));
        }
    }

    private synchronized boolean shouldRefresh(GameSession session, int sceneId, byte[] data) {
        long now = nanoTime.getAsLong();
        var previous = snapshots.put(session, new Snapshot(sceneId, data, now));
        // A successful duplicate response rebuilds the client's list and resets its scroll.
        return session.consumeDomainHandbookRefresh()
                || previous == null
                || previous.sceneId() != sceneId
                || now - previous.lastRequest() >= POLL_IDLE_NANOS
                || !Arrays.equals(previous.data(), data);
    }
}
