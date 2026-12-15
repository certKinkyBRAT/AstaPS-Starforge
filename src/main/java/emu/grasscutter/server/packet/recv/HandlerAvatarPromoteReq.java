package emu.grasscutter.server.packet.recv;

import emu.grasscutter.game.avatar.AvatarGuidCodec;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.AvatarPromoteReqParser;
import emu.grasscutter.server.game.GameSession;

@Opcodes(PacketOpcodes.AvatarPromoteReq)
public class HandlerAvatarPromoteReq extends PacketHandler {

    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        long guid = AvatarPromoteReqParser.parseGuid(payload);
        if (guid <= 0) {
            return;
        }

        // Ascend avatar
        session.getServer()
                .getInventorySystem()
                .promoteAvatar(
                        session.getPlayer(), AvatarGuidCodec.resolve(session.getPlayer(), guid));
    }
}
