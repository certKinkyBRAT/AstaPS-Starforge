package emu.grasscutter.server.packet.recv;

import com.google.protobuf.InvalidProtocolBufferException;
import emu.grasscutter.game.avatar.AvatarExtraLevelHelper;
import emu.grasscutter.game.avatar.AvatarGuidCodec;
import emu.grasscutter.net.packet.Opcodes;
import emu.grasscutter.net.packet.PacketHandler;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.AvatarPromotionLevelReqOuterClass.AvatarPromotionLevelReq;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.send.PacketAvatarExtraLevelUpgradeRsp;

@Opcodes(PacketOpcodes.AvatarPromotionLevelReq)
public class HandlerAvatarExtraLevelUpgradeReq extends PacketHandler {
    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) {
        var player = session.getPlayer();
        if (player == null) return;
        try {
            var request = AvatarPromotionLevelReq.parseFrom(payload);
            AvatarExtraLevelHelper.handleRequest(
                    player, AvatarGuidCodec.resolve(player, request.getAvatarGuid()), request.getTargetLevel() - 5);
        } catch (InvalidProtocolBufferException invalid) {
            session.send(new PacketAvatarExtraLevelUpgradeRsp(0, 0, 0, Retcode.RET_FAIL_VALUE));
        }
    }
}
