package emu.grasscutter.game.dungeons;

import com.google.protobuf.InvalidProtocolBufferException;
import emu.grasscutter.Grasscutter;
import emu.grasscutter.game.entity.EntityBaseGadget;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.net.proto.AbilityInvokeArgumentOuterClass.AbilityInvokeArgument;
import emu.grasscutter.net.proto.AbilityInvokeEntryOuterClass.AbilityInvokeEntry;
import emu.grasscutter.net.proto.AbilityScalarValueEntryOuterClass.AbilityScalarValueEntry;
import emu.grasscutter.net.proto.AbilityStringOuterClass.AbilityString;
import emu.grasscutter.net.proto.ForwardTypeOuterClass.ForwardType;
import emu.grasscutter.server.packet.send.PacketAbilityInvocationsNotify;
import emu.grasscutter.utils.Utils;

/** Adjusts the charge bar belonging to Joururi Workshop's terminal controller. */
public final class NeoAkashaTerminal {
    public static final String CHARGE_KEY = "_CHARGEBAR_VALUE";
    private static final int CHARGE_HASH = Utils.abilityHash(CHARGE_KEY);
    private static final int CONTROLLER_ID = 42907901;
    private static final int GAIN_MULTIPLIER = 3;

    private NeoAkashaTerminal() {}

    public static boolean isChargeKey(AbilityString key) {
        return (key.hasStr() && CHARGE_KEY.equals(key.getStr()))
                || (key.hasHash() && key.getHash() == CHARGE_HASH);
    }

    public static AbilityInvokeEntry boostCharge(Player player, AbilityInvokeEntry invoke)
            throws InvalidProtocolBufferException {
        var scene = player.getScene();
        if (!JoururiWorkshop.isArena(scene)
                || invoke.getArgumentType()
                        != AbilityInvokeArgument.AbilityInvokeArgument_ABILITY_META_GLOBAL_FLOAT_VALUE
                || !(scene.getEntityById(invoke.getEntityId()) instanceof EntityBaseGadget gadget)
                || gadget.getGadgetId() != CONTROLLER_ID) {
            return invoke;
        }
        var change = AbilityScalarValueEntry.parseFrom(invoke.getAbilityData());
        if (!isChargeKey(change.getKey())) return invoke;

        float previous = gadget.getGlobalAbilityValues().getOrDefault(CHARGE_KEY, 0f);
        float reported = change.getFloatValue();
        float adjusted = adjustedCharge(previous, reported, scene.isJoururiPhaseTwo());
        if (adjusted == reported || !Float.isFinite(adjusted)) return invoke;

        var replacement =
                invoke.toBuilder()
                        .setAbilityData(change.toBuilder().setFloatValue(adjusted).build().toByteString())
                        .setForwardType(ForwardType.ForwardType_FORWARD_TO_ALL_EXCEPT_CUR)
                        .build();
        // The sender has already applied the native gain. Send the corrected value to that client.
        player.sendPacket(new PacketAbilityInvocationsNotify(replacement.toBuilder()
                .setForwardType(ForwardType.ForwardType_FORWARD_TO_ALL)
                .build()));
        if (adjusted > previous) {
            Grasscutter.getLogger()
                    .info(
                            "Joururi terminal charge entity={} previous={} reported={} adjusted={}",
                            gadget.getId(), previous, reported, adjusted);
        }
        return replacement;
    }

    static float adjustedCharge(float previous, float reported, boolean phaseTwo) {
        if (!Float.isFinite(reported) || reported <= 0f) return reported;
        float cap = phaseTwo ? 200f : 100f;
        // The terminal spends its entire charge. A smaller positive report can precede our echo.
        float gain = Math.max(0f, reported - previous);
        return Math.min(cap, previous + GAIN_MULTIPLIER * gain);
    }
}
