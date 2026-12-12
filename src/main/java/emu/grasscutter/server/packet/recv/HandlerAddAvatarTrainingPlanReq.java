package emu.grasscutter.server.packet.recv;

import emu.grasscutter.game.player.TrainingPlans;
import emu.grasscutter.net.packet.Opcodes;
import emu.grasscutter.net.packet.PacketHandler;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.AddAvatarTrainingPlanReqOuterClass.AddAvatarTrainingPlanReq;
import emu.grasscutter.server.game.GameSession;

@Opcodes(PacketOpcodes.AddAvatarTrainingPlanReq)
public final class HandlerAddAvatarTrainingPlanReq extends PacketHandler {
    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        if (payload == null || payload.length > 64) return;
        int id = AddAvatarTrainingPlanReq.parseFrom(payload).getAvatarId();
        TrainingPlans.toggle(session.getPlayer(), id, true);
    }
}
