package emu.grasscutter.server.packet.recv;

import com.google.protobuf.InvalidProtocolBufferException;
import emu.grasscutter.game.avatar.AvatarExtraLevelHelper;
import emu.grasscutter.net.packet.Opcodes;
import emu.grasscutter.net.packet.PacketHandler;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.AvatarExtraLevelUpgradeReqOuterClass.AvatarExtraLevelUpgradeReq;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.send.PacketAvatarExtraLevelUpgradeRsp;

@Opcodes(PacketOpcodes.AvatarExtraLevelUpgradeReq)
public class HandlerAvatarExtraLevelUpgradeReq extends PacketHandler {
    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) {
        var player = session.getPlayer();
        if (player == null) return;
        try {
            var request = AvatarExtraLevelUpgradeReq.parseFrom(payload);
            AvatarExtraLevelHelper.handleRequest(
                    player, request.getAvatarGuid(), request.getTargetLevel());
        } catch (InvalidProtocolBufferException invalid) {
            session.send(new PacketAvatarExtraLevelUpgradeRsp(0, 0, 0, Retcode.RET_FAIL_VALUE));
        }
    }
}
