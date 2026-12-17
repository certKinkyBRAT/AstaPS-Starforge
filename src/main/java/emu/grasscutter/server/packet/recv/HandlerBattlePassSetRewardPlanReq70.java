package emu.grasscutter.server.packet.recv;

import emu.grasscutter.game.battlepass.BattlePassCompatHelper;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.packet.Opcodes;
import emu.grasscutter.net.packet.PacketHandler;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.BattlePassSetRewardPlanReq._BattlePassSetRewardPlanReq;
import emu.grasscutter.net.proto.BattlePassSetRewardPlanRsp._BattlePassSetRewardPlanRsp;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.send.PacketBattlePassCurScheduleUpdateNotify;
import emu.grasscutter.server.packet.send.PacketBeyondBattlePassCurScheduleUpdateNotify;

@Opcodes(PacketOpcodes._BattlePassSetRewardPlanReq)
public class HandlerBattlePassSetRewardPlanReq70 extends PacketHandler {
    @Override
    public void handle(GameSession gameSession, byte[] header, byte[] payload) throws Exception {
        Player player = gameSession.getPlayer();
        if (player == null || player.getBattlePassManager() == null) return;
        var pass = player.getBattlePassManager();
        var req = _BattlePassSetRewardPlanReq.parseFrom(payload);
        pass.setSelectedPlan(req.getBattlePassPlan(), req.getIsNoRemind());

        // 7.2 shares this plan flag between the reply and both schedule notifications.
        var rsp =
                _BattlePassSetRewardPlanRsp.newBuilder()
                        .setBattlePassPlan(pass.getSelectedPlan())
                        .setABLMPALDOFI(pass.isAutoUsePlan());
        for (int tier = 1; tier <= BattlePassCompatHelper.PLAN_SEGMENT_COUNT; ++tier)
            rsp.addAffectedTierIdList(tier);
        var packet = new BasePacket(PacketOpcodes._BattlePassSetRewardPlanRsp);
        packet.setData(rsp.build());
        gameSession.send(packet);
        player.sendPacket(new PacketBattlePassCurScheduleUpdateNotify(player));
        player.sendPacket(new PacketBeyondBattlePassCurScheduleUpdateNotify(player));
    }
}
