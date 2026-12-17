package emu.grasscutter.server.packet.recv;

import emu.grasscutter.net.proto.GetDungeonEntryFirstPassRewardStatusRsp._GetDungeonEntryFirstPassRewardStatusRsp;
import emu.grasscutter.data.GameData;
import emu.grasscutter.game.dungeons.TrounceFirstClear;
import emu.grasscutter.game.player.PlayerProgress;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.PacketHeadOuterClass.PacketHead;
import emu.grasscutter.server.game.GameSession;

@Opcodes(PacketOpcodes._GetDungeonEntryFirstPassRewardStatusReq)
public class HandlerGetDungeonEntryFirstPassRewardStatusReq extends PacketHandler {
    public static BasePacket reply(PlayerProgress progress) {
        var response = _GetDungeonEntryFirstPassRewardStatusRsp.newBuilder();
        for (var entry : GameData.getDungeonEntryDataMap().values()) {
            switch (TrounceFirstClear.status(progress, entry)) {
                case TrounceFirstClear.READY -> response.addMEPEHGFAPNO(entry.getId());
                case TrounceFirstClear.TAKEN -> response.addPJILIACLKCP(entry.getId());
            }
        }
        var packet = new BasePacket(PacketOpcodes._GetDungeonEntryFirstPassRewardStatusRsp);
        packet.setData(response.build());
        return packet;
    }

    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        int sequence = header == null ? 0 : PacketHead.parseFrom(header).getClientSequenceId();
        session.send(reply(session.getPlayer().getPlayerProgress()).buildHeader(sequence));
    }
}
