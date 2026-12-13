package emu.grasscutter.server.packet.recv;

import emu.grasscutter.game.battlepass.SafeBattlePassSchedule;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.SetBattlePassViewedReqOuterClass.SetBattlePassViewedReq;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.send.PacketBattlePassCurScheduleUpdateNotify;
import emu.grasscutter.server.packet.send.PacketSetBattlePassViewedRsp;

@Opcodes(PacketOpcodes.SetBattlePassViewedReq)
public class HandlerSetBattlePassViewedReq extends PacketHandler {
    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        var player = session.getPlayer();
        if (player == null || player.getBattlePassManager() == null) return;
        int id = SetBattlePassViewedReq.parseFrom(payload).getScheduleId();
        player.getBattlePassManager().updateViewed();
        if (PacketOpcodes.SetBattlePassViewedRsp > 0) {
            session.send(
                    new PacketSetBattlePassViewedRsp(
                            id == 0 ? SafeBattlePassSchedule.SCHEDULE_ID : id));
        } else {
            // The 7.2 response opcode is unmapped. Send the viewed state on the known update.
            session.send(new PacketBattlePassCurScheduleUpdateNotify(player));
        }
    }
}
