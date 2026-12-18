package emu.grasscutter.server.packet.recv;

import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.PacketHeadOuterClass.PacketHead;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.net.proto.SavePartyPresetReqOuterClass.SavePartyPresetReq;
import emu.grasscutter.net.proto.SavePartyPresetRspOuterClass.SavePartyPresetRsp;
import emu.grasscutter.server.game.GameSession;

@Opcodes(PacketOpcodes.SavePartyPresetReq)
public class HandlerSavePartyPresetReq extends PacketHandler {
    public static final int LEGACY_REQUEST = 26362;
    private static final int LEGACY_RESPONSE = 27059;

    /** Preserve the deployed challenge picker's 7.2 fallback until native IDs are known. */
    public static boolean useLegacyOpcodes() {
        return PacketOpcodes.SavePartyPresetReq <= 0 && PacketOpcodes.SavePartyPresetRsp <= 0
                && Boolean.getBoolean("astaps.legacy72Packets")
                && "UNKNOWN".equals(PacketOpcodesUtils.getOpcodeName(LEGACY_REQUEST))
                && "UNKNOWN".equals(PacketOpcodesUtils.getOpcodeName(LEGACY_RESPONSE));
    }

    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        var guids = SavePartyPresetReq.parseFrom(payload).getAvatarGuidListList();
        int sequence = header == null ? 0 : PacketHead.parseFrom(header).getClientSequenceId();
        var result = session.getPlayer().getTeamManager().savePartyPreset(guids);
        var response = SavePartyPresetRsp.newBuilder().setRetcode(result.getNumber());
        if (result == Retcode.RET_SUCC) response.addAllAvatarGuidList(guids);
        int reply = useLegacyOpcodes() ? LEGACY_RESPONSE : PacketOpcodes.SavePartyPresetRsp;
        var packet = new BasePacket(reply, sequence);
        packet.setData(response);
        session.send(packet);
    }
}
