package emu.grasscutter.server.packet.recv;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.data.GameData;
import emu.grasscutter.game.dungeons.DomainDungeonHelper;
import emu.grasscutter.game.dungeons.TrounceQuickChallenge;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.packet.Opcodes;
import emu.grasscutter.net.packet.PacketHandler;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.DungeonQuickOpenReq._DungeonQuickOpenReq;
import emu.grasscutter.net.proto.DungeonQuickOpenRsp._DungeonQuickOpenRsp;
import emu.grasscutter.net.proto.PacketHeadOuterClass.PacketHead;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.server.game.GameSession;

@Opcodes(PacketOpcodes._DungeonQuickOpenReq)
public class HandlerDungeonQuickOpenReq extends PacketHandler {
    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        int entryConfigId = _DungeonQuickOpenReq.parseFrom(payload).getDungeonEntryConfigId();
        var player = session.getPlayer();
        boolean accepted = DomainDungeonHelper.handleQuickOpen(player, entryConfigId);
        var entry = GameData.getDungeonEntryDataMap().get(entryConfigId);
        session.setTrounceQuickChallengeEntryId(
                accepted && TrounceQuickChallenge.isListedTrounceEntry(entry) ? entryConfigId : 0);
        if (accepted) {
            // The client rebuilds the Handbook list when it returns from the picker.
            session.requestDomainHandbookRefresh();
        }
        var code = accepted ? Retcode.RET_SUCC : Retcode.RET_DUNGEON_ENTER_FAIL;
        var response = new BasePacket(PacketOpcodes._DungeonQuickOpenRsp);
        response.setData(
                _DungeonQuickOpenRsp.newBuilder()
                        .setRetcode(code.getNumber())
                        .setDungeonEntryConfigId(entryConfigId)
                        .build());
        int sequence = header == null ? 0 : PacketHead.parseFrom(header).getClientSequenceId();
        session.send(response.buildHeader(sequence));
        if (player != null) {
            Grasscutter.getLogger()
                    .info(
                            "Dungeon quick challenge uid={} entryConfig={} accepted={}",
                            player.getUid(),
                            entryConfigId,
                            accepted);
        }
    }
}
