package emu.grasscutter.server.packet.send;

import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.packet.PacketOpcodesUtils;
import emu.grasscutter.net.proto.ServerRedPointStateNotifyOuterClass.ServerRedPointStateNotify;

public final class PacketServerRedPointStateNotify extends BasePacket {
    // ServerRedPointIdExcelConfigData maps the transmuter guide (554000) to bit 396.
    private static final int TRANSMUTER_GUIDE_BIT = 396;
    // GDPEDKNONPA in the 7.3 command table. Its payload still needs client confirmation.
    private static final int GUIDE_CANDIDATE_73 = 7248;

    private static int guideOpcode() {
        int opcode = PacketOpcodes.ServerRedPointStateNotify;
        if (opcode <= 0 && Boolean.getBoolean("astaps.legacy72Packets")
                && "UNKNOWN".equals(PacketOpcodesUtils.getOpcodeName(GUIDE_CANDIDATE_73))) {
            return GUIDE_CANDIDATE_73;
        }
        return opcode;
    }

    public PacketServerRedPointStateNotify() {
        super(guideOpcode());
        var state = ServerRedPointStateNotify.newBuilder().setClientVersion("7.3");
        int wordIndex = TRANSMUTER_GUIDE_BIT / Integer.SIZE;
        for (int i = 0; i < wordIndex; i++) {
            state.addCompletedWords(0);
        }
        state.addCompletedWords(1 << (TRANSMUTER_GUIDE_BIT % Integer.SIZE));
        setData(state);
    }
}
