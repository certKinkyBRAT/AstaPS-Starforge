package emu.grasscutter.server.packet.send;

import com.google.protobuf.UnknownFieldSet;
import emu.grasscutter.game.ability.QiqiEHealHelper;
import emu.grasscutter.game.entity.EntityAvatar;
import emu.grasscutter.game.entity.GameEntity;
import emu.grasscutter.game.systems.CombatSequence;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.CombatInvocationsNotifyOuterClass.CombatInvocationsNotify;
import emu.grasscutter.net.proto.CombatInvokeEntryOuterClass.CombatInvokeEntry;
import emu.grasscutter.net.proto.CombatTypeArgumentOuterClass.CombatTypeArgument;
import emu.grasscutter.net.proto.EvtBeingHealedNotifyOuterClass.EvtBeingHealedNotify;
import emu.grasscutter.net.proto.ForwardTypeOuterClass.ForwardType;

public class PacketEvtBeingHealedNotify extends BasePacket {
    public PacketEvtBeingHealedNotify(
            GameEntity source, GameEntity target, float healAmount, float realHealAmount) {
        this(source, target, healAmount, realHealAmount, null);
    }

    public PacketEvtBeingHealedNotify(
            GameEntity source,
            GameEntity target,
            float healAmount,
            float realHealAmount,
            String healTag) {
        this(source, target, healAmount, realHealAmount, healTag, "");
    }

    public PacketEvtBeingHealedNotify(
            GameEntity source,
            GameEntity target,
            float healAmount,
            float realHealAmount,
            String healTag,
            String abilityName) {
        super(PacketOpcodes.CombatInvocationsNotify, true);

        var healed =
                EvtBeingHealedNotify.newBuilder()
                        .setTargetId(target.getId())
                        .setHealTag(healTag != null ? healTag : "")
                        .setSourceId(source != null ? source.getId() : target.getId());
        // A field can own the action even when its caster has left the field.
        boolean qiqi = source instanceof EntityAvatar caster
                && caster.getAvatar() != null
                && caster.getEntityTypeId() == QiqiEHealHelper.QIQI_AVATAR_ID;
        if (qiqi || "Avatar_Diona_IceWine_Fog".equals(abilityName)
                || (abilityName != null && abilityName.startsWith("Avatar_Qiqi_"))) {
            // 7.2 reads floats 9 and 12, not the parked fields 20001/20003. Until a
            // capped-heal capture resolves their order, report the HP gained in both
            // slots so the popup cannot exceed the amount restored.
            var restored = UnknownFieldSet.Field.newBuilder()
                    .addFixed32(Float.floatToRawIntBits(realHealAmount))
                    .build();
            healed.setUnknownFields(UnknownFieldSet.newBuilder()
                    .addField(9, restored)
                    .addField(12, restored)
                    .build());
        } else {
            healed.setHealAmount(healAmount).setRealHealAmount(realHealAmount);
        }
        CombatInvokeEntry entry =
                CombatInvokeEntry.newBuilder()
                        .setArgumentType(
                                CombatTypeArgument.CombatTypeArgument_COMBAT_BEING_HEALED_NTF)
                        .setForwardType(ForwardType.ForwardType_FORWARD_TO_ALL)
                        .setCombatData(healed.build().toByteString())
                        .build();

        CombatInvocationsNotify proto =
                CombatInvocationsNotify.newBuilder()
                        .setClientSequenceId(CombatSequence.next())
                        .addInvokeList(entry)
                        .build();

        this.setData(proto);
    }
}
