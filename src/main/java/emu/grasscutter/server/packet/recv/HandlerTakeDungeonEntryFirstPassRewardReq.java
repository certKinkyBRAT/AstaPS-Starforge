package emu.grasscutter.server.packet.recv;

import com.google.protobuf.CodedInputStream;
import emu.grasscutter.data.GameData;
import emu.grasscutter.game.dungeons.TrounceFirstClear;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.net.packet.Opcodes;
import emu.grasscutter.net.packet.PacketHandler;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.PacketHeadOuterClass.PacketHead;
import emu.grasscutter.server.game.GameSession;
import java.io.IOException;
import java.util.LinkedHashSet;
import java.util.Set;

@Opcodes(PacketOpcodes.TakeDungeonEntryFirstPassRewardReq)
public final class HandlerTakeDungeonEntryFirstPassRewardReq extends PacketHandler {
    // 7.2 EHCPCHKPCDH carries repeated uint32 entrance IDs in field 15.
    // Decode the entire list before granting anything, including packed batches.
    static Set<Integer> requestIds(byte[] payload) throws IOException {
        var input = CodedInputStream.newInstance(payload);
        var ids = new LinkedHashSet<Integer>();
        for (int tag; (tag = input.readTag()) != 0; ) {
            switch (tag) {
                case 120 -> ids.add(input.readUInt32());
                case 122 -> {
                    int previous = input.pushLimit(input.readRawVarint32());
                    while (input.getBytesUntilLimit() > 0) ids.add(input.readUInt32());
                    input.popLimit(previous);
                }
                default -> {
                    if (!input.skipField(tag)) return Set.of();
                }
            }
        }
        return ids;
    }

    public static int claim(Player player, byte[] payload) throws IOException {
        int granted = 0;
        for (int id : requestIds(payload)) {
            var entry = GameData.getDungeonEntryDataMap().get(id);
            if (TrounceFirstClear.claim(player, entry)) granted++;
        }
        return granted;
    }

    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        var player = session.getPlayer();
        int sequence = header == null ? 0 : PacketHead.parseFrom(header).getClientSequenceId();
        claim(player, payload);
        // Refresh the same per-entry state used when opening the Handbook.
        session.send(HandlerGetDungeonEntryFirstPassRewardStatusReq
                .reply(player.getPlayerProgress()).buildHeader(sequence));
    }
}
