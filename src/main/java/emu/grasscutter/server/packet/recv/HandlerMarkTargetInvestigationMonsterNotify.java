package emu.grasscutter.server.packet.recv;

import emu.grasscutter.game.world.HandbookNavigation;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.MarkTargetInvestigationMonsterNotifyOuterClass.MarkTargetInvestigationMonsterNotify;
import emu.grasscutter.server.game.GameSession;

@Opcodes(PacketOpcodes.MarkTargetInvestigationMonsterNotify)
public class HandlerMarkTargetInvestigationMonsterNotify extends PacketHandler {
    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        var mark = MarkTargetInvestigationMonsterNotify.parseFrom(payload);
        int group = mark.getConfigListCount() == 0 ? mark.getInvestigationMonsterConfig().getGroupId()
                : mark.getConfigList(0).getGroupId();
        // 7.2 moved the singular config to field 5. Older generated schemas retain it as unknown.
        var configs = mark.getUnknownFields().getField(5).getLengthDelimitedList();
        if (group == 0 && !configs.isEmpty()) {
            group = emu.grasscutter.net.proto.InvestigationMonsterConfig._InvestigationMonsterConfig
                    .parseFrom(configs.getFirst()).getGroupId();
        }
        HandbookNavigation.mark(session.getPlayer(), mark.getInvestigationMonsterId(), group);
    }
}
