package emu.grasscutter.server.packet.recv;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.proto.PacketHeadOuterClass.PacketHead;
import emu.grasscutter.net.proto.ToTheMoonQueryPathReqOuterClass.ToTheMoonQueryPathReq;
import emu.grasscutter.net.proto.ToTheMoonQueryPathRspOuterClass.ToTheMoonQueryPathRsp;
import emu.grasscutter.net.proto.VectorOuterClass.Vector;
import emu.grasscutter.server.game.GameSession;
import java.util.HexFormat;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
class ToTheMoonQueryPathTest {
    private static final HexFormat HEX = HexFormat.of();

    @Test
    void underwaterQueryReturnsBothCornersAndOriginalSequence() throws Exception {
        var session = new GameSession(null) {
            BasePacket sent;
            @Override public void send(BasePacket packet) { sent = packet; }
        };
        var header = PacketHead.newBuilder().setClientSequenceId(481).build().toByteArray();
        var query = HEX.parseHex("500358c0197a0f0d96545045154662d1431de5188045"
                + "4a0f0d9e9f554515989bc8431d84da8245");
        new HandlerToTheMoonQueryPathReq().handle(session, header, query);
        assertEquals(6118, session.sent.getOpcode());
        assertEquals(481, PacketHead.parseFrom(session.sent.getHeader()).getClientSequenceId());
        // Check wire tags independently of the generated classes, especially status (14).
        assertEquals("10c019620f0d96545045154662d1431de5188045620f0d9e9f554515989bc8431d84da82457001",
                HEX.formatHex(session.sent.getData()));
    }

    @Test
    void missingInvalidOrStaleEndpointsFailWithTheSameQueryId() {
        var point = Vector.newBuilder().setY(400).build();
        var query = ToTheMoonQueryPathReq.newBuilder().setQueryId(7).setSceneId(3);
        assertFailed(query.setDestinationPos(point).build());
        assertFailed(query.clearDestinationPos().setSourcePos(point).build());
        assertFailed(query.setDestinationPos(point.toBuilder().setX(Float.NaN)).build());
        assertFailed(query.setDestinationPos(point).setSceneId(9).build());
        assertFailed(query.setSceneId(3).setSourcePos(point.toBuilder().setZ(Float.POSITIVE_INFINITY)).build());
    }

    private void assertFailed(ToTheMoonQueryPathReq query) {
        var response = HandlerToTheMoonQueryPathReq.route(query, 3);
        assertEquals(7, response.getQueryId());
        assertEquals(ToTheMoonQueryPathRsp.PathStatusType.PathStatusType_STATUS_FAIL, response.getQueryStatus());
        assertEquals(0, response.getCornersCount());
    }

    @Test
    void acceptsFirstFiniteCandidateWhenThereIsNoSingleDestination() {
        var target = Vector.newBuilder().setY(403).build();
        var request = ToTheMoonQueryPathReq.newBuilder().setSourcePos(Vector.newBuilder().setY(410))
                .addFBGIMHKFEAM(target.toBuilder().setX(Float.NaN))
                .addFBGIMHKFEAM(target).build();
        var response = HandlerToTheMoonQueryPathReq.route(request, 3);
        assertEquals(1, response.getQueryStatusValue());
        assertEquals(target, response.getCorners(1));
    }
}
