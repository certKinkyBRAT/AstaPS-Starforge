package emu.grasscutter.server.packet.recv;

import emu.grasscutter.game.dungeons.TrounceQuickChallenge;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.packet.Opcodes;
import emu.grasscutter.net.packet.PacketHandler;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.PlayerQuickEnterDungeonReqOuterClass.PlayerQuickEnterDungeonReq;
import emu.grasscutter.net.proto.PlayerQuickEnterDungeonRspOuterClass.PlayerQuickEnterDungeonRsp;
import emu.grasscutter.net.proto.PacketHeadOuterClass.PacketHead;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.server.game.GameSession;

@Opcodes(PacketOpcodes.PlayerQuickEnterDungeonReq)
public class HandlerDungeonQuickStartReq extends PacketHandler {
    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        int dungeonId = PlayerQuickEnterDungeonReq.parseFrom(payload).getDungeonId();
        int sequence = header == null ? 0 : PacketHead.parseFrom(header).getClientSequenceId();
        var player = session.getPlayer();
        // The native Start request carries only the tier, so bind it to the Handbook entry opened.
        boolean entered =
                TrounceQuickChallenge.canStartSelectedTier(
                                player, session.getTrounceQuickChallengeEntryId(), dungeonId)
                        && session.getServer()
                                .getDungeonSystem()
                                .enterDungeon(player, 0, dungeonId, true);
        if (entered) {
            session.setTrounceQuickChallengeEntryId(0);
        }
        var response = new BasePacket(PacketOpcodes.PlayerQuickEnterDungeonRsp);
        response.setData(
                PlayerQuickEnterDungeonRsp.newBuilder()
                        .setDungeonId(dungeonId)
                        .setRetcode(
                                entered ? Retcode.RET_SUCC_VALUE : Retcode.RET_DUNGEON_ENTER_FAIL_VALUE)
                        .build());
        session.send(response.buildHeader(sequence));
    }
}
