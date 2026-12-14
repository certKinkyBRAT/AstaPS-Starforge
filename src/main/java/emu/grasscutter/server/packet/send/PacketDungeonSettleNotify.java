package emu.grasscutter.server.packet.send;

import emu.grasscutter.game.dungeons.dungeon_results.BaseDungeonResult;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.DungeonSettleNotifyOuterClass.DungeonSettleNotify;

public class PacketDungeonSettleNotify extends BasePacket {
    public PacketDungeonSettleNotify(BaseDungeonResult result) {
        this(result.getProto());
    }

    public PacketDungeonSettleNotify(DungeonSettleNotify.Builder settle) {
        super(PacketOpcodes.DungeonSettleNotify);
        this.setData(settle);
    }
}
