package emu.grasscutter.server.packet.send;

import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.LevelTagDataNotifyOuterClass.LevelTagDataNotify;

public final class PacketLevelTagDataNotify extends BasePacket {
    public PacketLevelTagDataNotify(int[] tags) {
        super(PacketOpcodes.LevelTagDataNotify);
        var packet = LevelTagDataNotify.newBuilder();
        for (int tag : tags) packet.addLevelTagIdList(tag);
        setData(packet);
    }
}
