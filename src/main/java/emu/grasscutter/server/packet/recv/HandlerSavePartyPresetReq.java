package emu.grasscutter.server.packet.recv;

import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.PacketHeadOuterClass.PacketHead;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.net.proto.SavePartyPresetReqOuterClass.SavePartyPresetReq;
import emu.grasscutter.net.proto.SavePartyPresetRspOuterClass.SavePartyPresetRsp;
import emu.grasscutter.server.game.GameSession;

@Opcodes(PacketOpcodes.SavePartyPresetReq)
public class HandlerSavePartyPresetReq extends PacketHandler {
    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        var guids = SavePartyPresetReq.parseFrom(payload).getAvatarGuidListList();
        int sequence = header == null ? 0 : PacketHead.parseFrom(header).getClientSequenceId();
        var result = session.getPlayer().getTeamManager().savePartyPreset(guids);
        var response = SavePartyPresetRsp.newBuilder().setRetcode(result.getNumber());
        if (result == Retcode.RET_SUCC) response.addAllAvatarGuidList(guids);
        var packet = new BasePacket(PacketOpcodes.SavePartyPresetRsp, sequence);
        packet.setData(response);
        session.send(packet);
    }
}
