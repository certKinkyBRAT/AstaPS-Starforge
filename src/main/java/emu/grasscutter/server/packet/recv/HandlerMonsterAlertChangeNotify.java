package emu.grasscutter.server.packet.recv;

import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.MonsterAlertChangeNotifyOuterClass.MonsterAlertChangeNotify;
import emu.grasscutter.scripts.constants.EventType;
import emu.grasscutter.scripts.data.ScriptArgs;
import emu.grasscutter.server.game.GameSession;

@Opcodes(PacketOpcodes.MonsterAlertChangeNotify)
public class HandlerMonsterAlertChangeNotify extends PacketHandler {

    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        var notify = MonsterAlertChangeNotify.parseFrom(payload);

        var player = session.getPlayer();

        for (var monsterId : notify.getMonsterEntityListList()) {
            if (!(player.getScene().getEntityById(monsterId) instanceof EntityMonster monster)) continue;
            var participants = monster.getPlayerOnBattle();
            if (notify.getIsAlert() == 0) {
                if (monster.isUnderwaterFontemer()) participants.remove(player);
                continue;
            }
            if (participants.isEmpty()) {
                monster.getScene()
                        .getScriptManager()
                        .callEvent(
                                new ScriptArgs(
                                        monster.getGroupId(),
                                        EventType.EVENT_MONSTER_BATTLE,
                                        monster.getConfigId()));
            }
            if (!participants.contains(player)) participants.add(player);
        }

        // TODO: Research invisible monsters
    }
}
