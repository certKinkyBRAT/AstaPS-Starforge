package emu.grasscutter.server.packet.recv;

import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.PacketHeadOuterClass.PacketHead;
import emu.grasscutter.net.proto.TowerUpdateRedPointReqOuterClass.TowerUpdateRedPointReq;
import emu.grasscutter.net.proto.TowerUpdateRedPointRspOuterClass.TowerUpdateRedPointRsp;
import emu.grasscutter.server.game.GameSession;

@Opcodes(PacketOpcodes.TowerUpdateRedPointReq)
public final class HandlerTowerUpdateRedPointReq extends PacketHandler {
    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        var req = TowerUpdateRedPointReq.parseFrom(payload);
        var response = TowerUpdateRedPointRsp.newBuilder().setRetcode(0);
        if (req.hasRedPoint()) response.setRedPoint(req.getRedPoint());
        int sequence = header == null ? 0 : PacketHead.parseFrom(header).getClientSequenceId();
        var reply = new BasePacket(PacketOpcodes.TowerUpdateRedPointRsp, sequence);
        reply.setData(response);
        session.send(reply);
    }
}
