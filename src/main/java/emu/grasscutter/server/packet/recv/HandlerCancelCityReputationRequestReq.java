package emu.grasscutter.server.packet.recv;

import emu.grasscutter.game.reputation.ReputationPackets;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.server.game.GameSession;

@Opcodes(PacketOpcodes.CancelCityReputationRequestReq)
public class HandlerCancelCityReputationRequestReq extends PacketHandler {
    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) {
        ReputationPackets.request(session.getPlayer(), header, payload, true);
    }
}
