package emu.grasscutter.server.packet.recv;

import emu.grasscutter.game.reputation.ReputationPackets;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.server.game.GameSession;

@Opcodes(PacketOpcodes.TakeCityReputationParentQuestReq)
public class HandlerTakeCityReputationParentQuestReq extends PacketHandler {
    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) {
        ReputationPackets.claimQuests(session.getPlayer(), header, payload);
    }
}
