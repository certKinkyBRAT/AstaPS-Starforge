package emu.grasscutter.server.packet.recv;

import emu.grasscutter.game.player.TrainingPlans;
import emu.grasscutter.net.packet.Opcodes;
import emu.grasscutter.net.packet.PacketHandler;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.SetAvatarTrainingPlanReqOuterClass.SetAvatarTrainingPlanReq;
import emu.grasscutter.server.game.GameSession;

@Opcodes(PacketOpcodes.SetAvatarTrainingPlanReq)
public final class HandlerSetAvatarTrainingPlanReq extends PacketHandler {
    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        if (payload == null || payload.length > 512) return;
        var req = SetAvatarTrainingPlanReq.parseFrom(payload);
        var player = session.getPlayer();
        if (req.hasPlan() && TrainingPlans.update(player, req.getPlan())) player.save();
        session.send(TrainingPlans.snapshot(player));
    }
}
