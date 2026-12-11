package emu.grasscutter.game.dungeons;

import emu.grasscutter.game.entity.GameEntity;
import emu.grasscutter.net.proto.AbilityInvokeEntryOuterClass.AbilityInvokeEntry;
import emu.grasscutter.net.proto.AbilityMetaModifierChangeOuterClass.AbilityMetaModifierChange;
import emu.grasscutter.net.proto.ForwardTypeOuterClass.ForwardType;
import emu.grasscutter.net.proto.ModifierActionOuterClass.ModifierAction;
import emu.grasscutter.server.packet.send.PacketAbilityInvocationsNotify;

public final class TrounceOpeningModifier {
    private TrounceOpeningModifier() {}

    public static void removeClientModifier(
            GameEntity boss, AbilityInvokeEntry added, AbilityMetaModifierChange change, int delayTicks) {
        var scene = boss.getScene();
        var removal = change.toBuilder().setAction(ModifierAction.ModifierAction_REMOVED).build();
        var invoke =
                added.toBuilder()
                        .setForwardType(ForwardType.ForwardType_FORWARD_TO_ALL)
                        .setAbilityData(removal.toByteString())
                        .build();
        // The client has already attached this modifier. Let it finish the add before removing it.
        scene.getScheduler().scheduleDelayedTask(() -> {
            if (scene.getEntityById(boss.getId()) == boss && boss.isAlive()) {
                scene.broadcastPacket(new PacketAbilityInvocationsNotify(invoke));
            }
        }, delayTicks);
    }
}
