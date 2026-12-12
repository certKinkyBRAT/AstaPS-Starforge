package emu.grasscutter.server.packet.recv;

import emu.grasscutter.game.player.TrainingPlans;
import emu.grasscutter.net.packet.Opcodes;
import emu.grasscutter.net.packet.PacketHandler;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.RemoveAvatarTrainingPlanReqOuterClass.RemoveAvatarTrainingPlanReq;
import emu.grasscutter.server.game.GameSession;

@Opcodes(PacketOpcodes.RemoveAvatarTrainingPlanReq)
public final class HandlerRemoveAvatarTrainingPlanReq extends PacketHandler {
    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        if (payload == null || payload.length > 64) return;
        int id = RemoveAvatarTrainingPlanReq.parseFrom(payload).getAvatarId();
        TrainingPlans.toggle(session.getPlayer(), id, false);
    }
}
