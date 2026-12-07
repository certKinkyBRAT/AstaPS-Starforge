package emu.grasscutter.server.packet.recv;

import com.google.protobuf.UnknownFieldSet;
import emu.grasscutter.game.quest.QuestManager;
import emu.grasscutter.game.quest.WitchHomework;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.packet.Opcodes;
import emu.grasscutter.net.packet.PacketHandler;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.server.game.GameSession;

@Opcodes(PacketOpcodes._UnlockExternalSystemQuestReq)
public final class HandlerUnlockExternalSystemQuestReq extends PacketHandler {
    private static final int WITCH_HOMEWORK = 1;

    record Request(int parentQuestId, int system) {}

    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        var request = decode(payload);
        var player = session.getPlayer();
        QuestManager.eventExecutor.execute(() -> {
            int retcode = request.system() == WITCH_HOMEWORK
                    && WitchHomework.acceptFromDictionary(player, request.parentQuestId())
                    ? 0 : Retcode.RET_QUEST_QUICK_LAUNCH_OPENSTATE_OFF_VALUE;
            var packet = new BasePacket(PacketOpcodes._UnlockExternalSystemQuestRsp);
            packet.setData(encode(request, retcode).toByteArray());
            session.send(packet);
        });
    }

    static Request decode(byte[] payload) throws com.google.protobuf.InvalidProtocolBufferException {
        // Global 7.2 sends one request per parent quest, including when Accept All is used.
        var fields = UnknownFieldSet.parseFrom(payload);
        return new Request(readUint32(fields, 12), readUint32(fields, 13));
    }

    static UnknownFieldSet encode(Request request, int retcode) {
        var response = UnknownFieldSet.newBuilder()
                .addField(12, varint(Integer.toUnsignedLong(request.parentQuestId())))
                .addField(10, varint(Integer.toUnsignedLong(request.system())));
        if (retcode != 0) response.addField(15, varint(retcode));
        return response.build();
    }

    private static int readUint32(UnknownFieldSet fields, int number) {
        var values = fields.getField(number).getVarintList();
        long value = values.isEmpty() ? 0 : values.getLast();
        return value > 0 && value <= Integer.MAX_VALUE ? (int) value : 0;
    }

    private static UnknownFieldSet.Field varint(long value) {
        return UnknownFieldSet.Field.newBuilder().addVarint(value).build();
    }
}
