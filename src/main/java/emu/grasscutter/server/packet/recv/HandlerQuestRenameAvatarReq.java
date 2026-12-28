package emu.grasscutter.server.packet.recv;

import emu.grasscutter.game.quest.WandererRename;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.QuestRenameAvatarReqOuterClass.QuestRenameAvatarReq;
import emu.grasscutter.server.game.GameSession;

@Opcodes(PacketOpcodes.QuestRenameAvatarReq)
public class HandlerQuestRenameAvatarReq extends PacketHandler {
    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        WandererRename.handle(session.getPlayer(), QuestRenameAvatarReq.parseFrom(payload));
    }
}
