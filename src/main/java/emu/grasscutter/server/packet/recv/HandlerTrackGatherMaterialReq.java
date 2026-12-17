package emu.grasscutter.server.packet.recv;

import emu.grasscutter.game.world.OpenWorldSpawnHelper;
import emu.grasscutter.game.world.SpecialtyMaterialTrackHelper;
import emu.grasscutter.net.packet.Opcodes;
import emu.grasscutter.net.packet.PacketHandler;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.CraftingAuxInitReqOuterClass.CraftingAuxInitReq;
import emu.grasscutter.server.game.GameSession;

// 7.3 command 21761 is named CraftingAuxInitReq in the imported schema.
@Opcodes(PacketOpcodes.CraftingAuxInitReq)
public final class HandlerTrackGatherMaterialReq extends PacketHandler {
    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        if (session.getPlayer() == null || payload == null || payload.length > 256) return;
        var request = CraftingAuxInitReq.parseFrom(payload);
        if (!OpenWorldSpawnHelper.isLocalSpecialty(request.getItemId())) return;
        SpecialtyMaterialTrackHelper.trackFromInventory(
                session.getPlayer(), request.getItemId(), request.getClientParams());
    }
}
