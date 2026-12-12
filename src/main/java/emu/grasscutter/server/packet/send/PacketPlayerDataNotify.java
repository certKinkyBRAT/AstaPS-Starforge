package emu.grasscutter.server.packet.send;

import emu.grasscutter.game.player.Player;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.PlayerDataNotifyOuterClass.PlayerDataNotify;
import emu.grasscutter.utils.helpers.ProtoHelper;

public class PacketPlayerDataNotify extends BasePacket {

    public PacketPlayerDataNotify(Player player) {
        super(PacketOpcodes.PlayerDataNotify, 2);

        PlayerDataNotify.Builder p =
                PlayerDataNotify.newBuilder()
                        .setNickName(player.getNickname())
                        .setServerTime(System.currentTimeMillis())
                        .setIsFirstLoginToday(true)
                        .setRegionId(player.getRegionId());

        player.getProperties()
                .forEach((key, value) -> p.putPropMap(key, ProtoHelper.newPlayerPropValue(key, value)));

        this.setData(p.build());
    }
}
