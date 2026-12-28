package emu.grasscutter.server.packet.recv;

import emu.grasscutter.game.quest.SaurianName;
import emu.grasscutter.game.quest.enums.QuestContent;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.QuestRenameMiscReq._QuestRenameMiscReq;
import emu.grasscutter.net.proto.QuestRenameMiscRsp._QuestRenameMiscRsp;
import emu.grasscutter.server.game.GameSession;

@Opcodes(PacketOpcodes._QuestRenameMiscReq)
public final class HandlerQuestRenameMiscReq extends PacketHandler {
    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        var request = _QuestRenameMiscReq.parseFrom(payload);
        var info = request.getMiscRenameInfo();
        var player = session.getPlayer();
        // This echoed flag corresponds to isCheck on the parallel avatar naming request.
        boolean checkOnly = request.getCIJMBJBJAPO();
        boolean accepted = SaurianName.choose(player, info.getRenameId(), info.getName(), checkOnly);
        var response = new BasePacket(PacketOpcodes._QuestRenameMiscRsp);
        response.setData(_QuestRenameMiscRsp.newBuilder()
                .setRenameId(info.getRenameId()).setCIJMBJBJAPO(request.getCIJMBJBJAPO())
                .setRetcode(accepted ? 0 : -1).setName(accepted ? info.getName() : ""));
        session.send(response);
        if (accepted && !checkOnly) {
            SaurianName.sync(player);
            player.getQuestManager().queueEvent(QuestContent.QUEST_CONTENT_MISC_RENAME_COMPLETE, SaurianName.ID);
        }
    }
}
