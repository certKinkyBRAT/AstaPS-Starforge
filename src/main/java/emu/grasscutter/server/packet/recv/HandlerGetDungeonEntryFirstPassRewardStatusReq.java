package emu.grasscutter.server.packet.recv;

import com.google.protobuf.UnknownFieldSet;
import emu.grasscutter.data.GameData;
import emu.grasscutter.game.dungeons.TrounceFirstClear;
import emu.grasscutter.game.player.PlayerProgress;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.PacketHeadOuterClass.PacketHead;
import emu.grasscutter.server.game.GameSession;

@Opcodes(PacketOpcodes.GetDungeonEntryFirstPassRewardStatusReq)
public class HandlerGetDungeonEntryFirstPassRewardStatusReq extends PacketHandler {
    // PPKPAHADMDB in 7.2, two repeated uint32 lists and retcode at field 6.
    public static BasePacket reply(PlayerProgress progress) {
        var ready = UnknownFieldSet.Field.newBuilder();
        var taken = UnknownFieldSet.Field.newBuilder();
        for (var entry : GameData.getDungeonEntryDataMap().values()) {
            switch (TrounceFirstClear.status(progress, entry)) {
                case TrounceFirstClear.READY -> ready.addVarint(entry.getId());
                case TrounceFirstClear.TAKEN -> taken.addVarint(entry.getId());
            }
        }
        var packet = new BasePacket(PacketOpcodes.GetDungeonEntryFirstPassRewardStatusRsp);
        packet.setData(UnknownFieldSet.newBuilder()
                .addField(13, ready.build()).addField(11, taken.build()).build().toByteArray());
        return packet;
    }

    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        int sequence = header == null ? 0 : PacketHead.parseFrom(header).getClientSequenceId();
        session.send(reply(session.getPlayer().getPlayerProgress()).buildHeader(sequence));
    }
}
