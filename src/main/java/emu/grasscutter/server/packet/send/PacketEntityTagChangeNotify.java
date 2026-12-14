package emu.grasscutter.server.packet.send;

import com.google.protobuf.CodedOutputStream;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.packet.PacketOpcodes;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

/** EntityTagChangeNotify, OSRELWin 7.2 message IFCKGFHCNBH (23837). */
public final class PacketEntityTagChangeNotify extends BasePacket {
    public PacketEntityTagChangeNotify(int entityId, String tag, boolean add) {
        super(PacketOpcodes.EntityTagChangeNotify);
        try {
            var bytes = new ByteArrayOutputStream();
            var output = CodedOutputStream.newInstance(bytes);
            output.writeString(3, tag);
            output.writeBool(4, add);
            output.writeUInt32(12, entityId);
            output.flush();
            setData(bytes.toByteArray());
        } catch (IOException e) {
            throw new IllegalStateException("Failed to encode EntityTagChangeNotify", e);
        }
    }
}
