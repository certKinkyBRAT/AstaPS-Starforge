package emu.grasscutter.server.packet.recv;

import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.PacketHeadOuterClass.PacketHead;
import emu.grasscutter.net.proto.ToTheMoonQueryPathReqOuterClass.ToTheMoonQueryPathReq;
import emu.grasscutter.net.proto.ToTheMoonQueryPathRspOuterClass.ToTheMoonQueryPathRsp;
import emu.grasscutter.net.proto.ToTheMoonQueryPathRspOuterClass.ToTheMoonQueryPathRsp.PathStatusType;
import emu.grasscutter.net.proto.VectorOuterClass.Vector;
import emu.grasscutter.server.game.GameSession;

@Opcodes(PacketOpcodes.ToTheMoonQueryPathReq)
public class HandlerToTheMoonQueryPathReq extends PacketHandler {
    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        var request = ToTheMoonQueryPathReq.parseFrom(payload);
        var head = PacketHead.parseFrom(header);
        var packet = new BasePacket(PacketOpcodes.ToTheMoonQueryPathRsp, head.getClientSequenceId());
        var player = session.getPlayer();
        var scene = player == null ? null : player.getScene();
        packet.setData(route(request, scene == null ? 0 : scene.getId()));
        session.send(packet);
    }

    // Like QueryPath, return a direct segment until navigation data is available.
    // Swimmers need both depths preserved and a terminal response even on failure.
    static ToTheMoonQueryPathRsp route(ToTheMoonQueryPathReq request, int sceneId) {
        var response = ToTheMoonQueryPathRsp.newBuilder().setQueryId(request.getQueryId());
        if ((sceneId != 0 && request.getSceneId() != 0 && request.getSceneId() != sceneId)
                || !request.hasSourcePos() || !finite(request.getSourcePos())) {
            return response.build();
        }

        var target = request.hasDestinationPos() ? request.getDestinationPos()
                : request.getFBGIMHKFEAMList().stream()
                        .filter(HandlerToTheMoonQueryPathReq::finite).findFirst().orElse(null);
        if (target != null && finite(target)) {
            response.addCorners(request.getSourcePos()).addCorners(target)
                    .setQueryStatus(PathStatusType.PathStatusType_STATUS_SUCC);
        }
        return response.build();
    }

    private static boolean finite(Vector point) {
        return Float.isFinite(point.getX()) && Float.isFinite(point.getY())
                && Float.isFinite(point.getZ());
    }
}
