package emu.grasscutter.server.packet.send;

import emu.grasscutter.game.entity.GameEntity;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.EvtBeingHealedNotifyOuterClass.EvtBeingHealedNotify;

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
        // The 7.2 client has a dedicated receive path for this event. Send it once,
        // independently of the combat invocation sequence.
        super(PacketOpcodes.EvtBeingHealedNotify);
        setData(EvtBeingHealedNotify.newBuilder()
                .setSourceId(source != null ? source.getId() : target.getId())
                .setTargetId(target.getId())
                .setHealTag(healTag != null ? healTag : "")
                .setHealAmount(healAmount)
                .setRealHealAmount(realHealAmount));
    }
}
