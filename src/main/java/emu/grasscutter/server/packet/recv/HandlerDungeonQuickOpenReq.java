package emu.grasscutter.server.packet.recv;

import com.google.protobuf.CodedInputStream;
import com.google.protobuf.WireFormat;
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
import java.io.IOException;

@Opcodes(PacketOpcodes.DungeonQuickOpenReq)
public class HandlerDungeonQuickOpenReq extends PacketHandler {
    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        int entryConfigId = readEntryConfigId(payload);
        var player = session.getPlayer();
        boolean accepted = DomainDungeonHelper.handleQuickOpen(player, entryConfigId);
        var code = accepted ? Retcode.RET_SUCC : Retcode.RET_DUNGEON_ENTER_FAIL;
        var response = new BasePacket(PacketOpcodes.DungeonQuickOpenRsp);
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

    static int readEntryConfigId(byte[] payload) {
        if (payload == null) return 0;
        int documentedId = 0;
        int compatibleId = 0;
        boolean conflicting = false;
        try {
            var input = CodedInputStream.newInstance(payload);
            while (!input.isAtEnd()) {
                int tag = input.readTag();
                if (WireFormat.getTagWireType(tag) != WireFormat.WIRETYPE_VARINT) {
                    if (!input.skipField(tag)) return 0;
                    continue;
                }
                int id = input.readUInt32();
                var entry = GameData.getDungeonEntryDataMap().get(id);
                if (WireFormat.getTagFieldNumber(tag)
                                == _DungeonQuickOpenReq.DUNGEON_ENTRY_CONFIG_ID_FIELD_NUMBER
                        && entry != null) {
                    if (documentedId != 0 && documentedId != id) return 0;
                    documentedId = id;
                }
                // This opcode is verified for 7.2. The underscored descriptor still uses the
                // legacy field number, so accept an unambiguous Handbook Trounce entry by value.
                if (TrounceQuickChallenge.isListedTrounceEntry(entry)) {
                    conflicting |= compatibleId != 0 && compatibleId != id;
                    compatibleId = id;
                }
            }
        } catch (IOException malformed) {
            return 0;
        }
        if (conflicting || (documentedId != 0 && compatibleId != 0 && documentedId != compatibleId))
            return 0;
        return documentedId != 0 ? documentedId : compatibleId;
    }
}
