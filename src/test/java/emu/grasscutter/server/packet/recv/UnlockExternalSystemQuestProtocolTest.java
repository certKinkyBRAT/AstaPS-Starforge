package emu.grasscutter.server.packet.recv;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.HexFormat;
import java.util.List;
import org.junit.jupiter.api.Test;

class UnlockExternalSystemQuestProtocolTest {
    @Test
    void decodesDictionaryClicksUsingTheCapturedParentQuestFields() throws Exception {
        var k = HandlerUnlockExternalSystemQuestReq.decode(HexFormat.of().parseHex("609a4e6801"));
        var n = HandlerUnlockExternalSystemQuestReq.decode(HexFormat.of().parseHex("60ffd2046801"));
        assertEquals(new HandlerUnlockExternalSystemQuestReq.Request(10010, 1), k);
        assertEquals(new HandlerUnlockExternalSystemQuestReq.Request(76159, 1), n);
    }

    @Test
    void responseEchoesTheParentAndSystemAtTheNativeResponseTags() {
        var request = new HandlerUnlockExternalSystemQuestReq.Request(76159, 1);
        var success = HandlerUnlockExternalSystemQuestReq.encode(request, 0);
        assertEquals(List.of(76159L), success.getField(12).getVarintList());
        assertEquals(List.of(1L), success.getField(10).getVarintList());
        assertEquals(List.of(), success.getField(15).getVarintList());
        var failure = HandlerUnlockExternalSystemQuestReq.encode(request, 425);
        assertEquals(List.of(425L), failure.getField(15).getVarintList());
    }
}
