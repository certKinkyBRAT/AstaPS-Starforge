package emu.grasscutter.server.packet.recv;

import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.PacketHeadOuterClass.PacketHead;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.net.proto.TakeTowerSkipRewardRspOuterClass.TakeTowerSkipRewardRsp;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.send.PacketTowerAllDataRsp;

@Opcodes(PacketOpcodes.TakeTowerSkipRewardReq)
public final class HandlerTakeTowerSkipRewardReq extends PacketHandler {
    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        int sequence = header == null ? 0 : PacketHead.parseFrom(header).getClientSequenceId();
        var tower = session.getPlayer().getTowerManager();
        var result = tower.claimSkipReward();
        var reply = new BasePacket(PacketOpcodes.TakeTowerSkipRewardRsp, sequence);
        reply.setData(TakeTowerSkipRewardRsp.newBuilder()
                .setRetcode(result.getNumber())
                .setIsBagFull(result == Retcode.RET_ITEM_EXCEED_LIMIT));
        session.send(reply);
        session.send(new PacketTowerAllDataRsp(session.getPlayer().getServer().getTowerSystem(), tower));
    }
}
