package emu.grasscutter.server.packet.recv;

import com.google.protobuf.UnknownFieldSet;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.server.game.GameSession;

/** 7.2 sends a separate result choice before TowerEnterLevelReq on Retry. */
@Opcodes(PacketOpcodes.TowerResultChoiceNotify)
public class HandlerTowerResultChoiceNotify extends PacketHandler {
    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        var fields = UnknownFieldSet.parseFrom(payload);
        // Tag 12 shares its name with TowerEnterLevelReq's restart flag in the 7.2 schema.
        // Tag 3 is the other, result-only boolean. Never start a transfer from this notify.
        session.getPlayer().getTowerManager().recordResultChoice(
                fields.getField(12).getVarintList().contains(1L),
                fields.getField(3).getVarintList().contains(1L));
    }
}
