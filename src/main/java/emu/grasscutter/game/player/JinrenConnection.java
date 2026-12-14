package emu.grasscutter.game.player;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.data.GameData;
import emu.grasscutter.game.entity.EntityAvatar;
import emu.grasscutter.net.proto.AbilityInvokeArgumentOuterClass.AbilityInvokeArgument;
import emu.grasscutter.net.proto.AbilityInvokeEntryHeadOuterClass.AbilityInvokeEntryHead;
import emu.grasscutter.net.proto.AbilityInvokeEntryOuterClass.AbilityInvokeEntry;
import emu.grasscutter.net.proto.AbilityMetaModifierChangeOuterClass.AbilityMetaModifierChange;
import emu.grasscutter.net.proto.AbilityStringOuterClass.AbilityString;
import emu.grasscutter.net.proto.ForwardTypeOuterClass.ForwardType;
import emu.grasscutter.net.proto.ModifierActionOuterClass.ModifierAction;
import emu.grasscutter.server.packet.send.PacketAbilityInvocationsNotify;
import emu.grasscutter.utils.Utils;
import java.util.ArrayList;
import java.util.List;

/** The three attachments of SceneObj_Electric_Core that expose the line and controller button. */
final class JinrenConnection {
    private static final String CORE = "SceneObj_Electric_Core";
    private static final int HASH = Utils.abilityHash(CORE);
    private static final List<String> EFFECTS =
            List.of("LinePre", "UNIQUE_Electric_Core_Ability", "Electric_Core_SwitchAirSkill");

    private EntityAvatar rider;
    private final List<AbilityInvokeEntry> removals = new ArrayList<>();

    // The buff manager serializes these calls. Leave native attachments owned by the client.
    boolean update(Player player, EntityAvatar current) {
        if (current == rider) return false;
        clear(player);
        if (current == null) return false;
        var data = GameData.getAbilityData(CORE);
        if (data == null) return false;
        int slot = current.getAbilityControlBlock().getAbilityEmbryoListList().stream()
                .filter(e -> e.getAbilityNameHash() == HASH)
                .mapToInt(e -> e.getAbilityId()).findFirst().orElse(0);
        if (slot == 0) return false;

        rider = current;
        var adds = new ArrayList<AbilityInvokeEntry>();
        var ordered = data.orderedModifiers();
        var supplied = new ArrayList<String>();
        // AbilityManager accepts client modifier ids up to 2000. Keep our handles separate.
        int handle = 2001;
        for (int local = 0; local < ordered.size(); local++) {
            var effect = ordered.get(local);
            if (!EFFECTS.contains(effect.getKey())) continue;
            if (current.getInstancedModifiers().values().stream().anyMatch(m ->
                    m.getAbilityData() == data && m.getModifierData() == effect.getValue())) continue;
            while (current.getInstancedModifiers().containsKey(handle)) handle++;
            var header = AbilityInvokeEntryHead.newBuilder()
                    .setInstancedAbilityId(slot).setInstancedModifierId(handle++)
                    .setModifierConfigLocalId(local).setTargetId(current.getId()).build();
            var change = AbilityMetaModifierChange.newBuilder()
                    .setParentAbilityName(AbilityString.newBuilder().setStr(CORE))
                    .setParentAbilityOverride(AbilityString.newBuilder().setStr("Default"))
                    .setModifierLocalId(local).setApplyEntityId(current.getId())
                    .setIsAttachedParentAbility(true);
            adds.add(invoke(header, change.setAction(ModifierAction.ModifierAction_ADDED).build()));
            removals.add(invoke(header, change.setAction(ModifierAction.ModifierAction_REMOVED).build()));
            supplied.add(effect.getKey());
        }
        Grasscutter.getLogger().info("Inazuma connection avatar={} abilitySlot={} supplied={}",
                current.getEntityTypeId(), slot, supplied);
        if (!adds.isEmpty()) player.sendPacket(new PacketAbilityInvocationsNotify(adds));
        return true;
    }

    private static AbilityInvokeEntry invoke(AbilityInvokeEntryHead header, AbilityMetaModifierChange change) {
        return AbilityInvokeEntry.newBuilder().setEntityId(header.getTargetId()).setHead(header)
                .setArgumentType(AbilityInvokeArgument.AbilityInvokeArgument_ABILITY_META_MODIFIER_CHANGE)
                .setForwardType(ForwardType.ForwardType_FORWARD_TO_ALL)
                .setAbilityData(change.toByteString()).build();
    }

    void clear(Player player) {
        if (rider != null && rider.getScene() == player.getScene() && !removals.isEmpty()) {
            player.sendPacket(new PacketAbilityInvocationsNotify(removals));
        }
        rider = null;
        removals.clear();
    }
}
