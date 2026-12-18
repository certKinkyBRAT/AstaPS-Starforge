package emu.grasscutter.server.packet.recv;

import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.PacketHeadOuterClass.PacketHead;
import emu.grasscutter.net.proto.TowerFinishLevelSettleReqOuterClass.TowerFinishLevelSettleReq;
import emu.grasscutter.net.proto.TowerFinishLevelSettleRspOuterClass.TowerFinishLevelSettleRsp;
import emu.grasscutter.server.game.GameSession;

/** Acknowledge the result button. Only TowerEnterLevelReq performs the transfer. */
@Opcodes(PacketOpcodes.TowerFinishLevelSettleReq)
public final class HandlerTowerFinishLevelSettleReq extends PacketHandler {
    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        var req = TowerFinishLevelSettleReq.parseFrom(payload == null ? new byte[0] : payload);
        int sequence = header == null ? 0 : PacketHead.parseFrom(header).getClientSequenceId();
        // The other boolean has no verified meaning on 7.3. It must not turn Continue into Retry.
        session.getPlayer().getTowerManager().recordResultChoice(req.getIsRestartFloor(), false);
        var reply = new BasePacket(PacketOpcodes.TowerFinishLevelSettleRsp, sequence);
        reply.setData(TowerFinishLevelSettleRsp.newBuilder().setRetcode(0));
        session.send(reply);
    }
}
