package emu.grasscutter.net;

import static org.junit.jupiter.api.Assertions.*;

import com.google.protobuf.ByteString;
import com.google.protobuf.UnknownFieldSet;
import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.player.TeamManager;
import emu.grasscutter.server.packet.send.PacketAvatarDataNotify;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
final class AvatarDataNotifyTest {
    private final Player player = new Player() {
        private final TeamManager teams = new TeamManager(this);

        @Override
        public TeamManager getTeamManager() {
            return teams;
        }
    };

    // Read packed IDs by wire number so a mislabeled schema cannot validate itself.
    private static List<Integer> ids(UnknownFieldSet packet, int field) throws IOException {
        var result = new ArrayList<Integer>();
        for (ByteString bytes : packet.getField(field).getLengthDelimitedList()) {
            var input = bytes.newCodedInput();
            while (!input.isAtEnd()) result.add(input.readUInt32());
        }
        return result;
    }

    @Test
    void characterArchiveReceivesOnlyCostumesOnFieldNine() throws IOException {
        player.getCostumeList().add(200201);
        player.getTraceEffectList().add(215001);
        player.getFlyCloakList().add(140002);
        var notify = new PacketAvatarDataNotify(player);
        assertEquals(3249, notify.getOpcode());
        var packet = UnknownFieldSet.parseFrom(notify.getData());
        assertEquals(List.of(200201), ids(packet, 9));
        assertEquals(List.of(215001), ids(packet, 1));
        assertEquals(List.of(140002), ids(packet, 13));
    }

    @Test
    void traceEffectsDoNotCreateArchiveEntriesForPlayersWithoutOutfits() throws IOException {
        for (int id = 215001; id <= 215025; id++) player.getTraceEffectList().add(id);
        var packet = UnknownFieldSet.parseFrom(new PacketAvatarDataNotify(player).getData());
        assertFalse(packet.hasField(9));
        var effects = ids(packet, 1);
        assertEquals(25, effects.size());
        assertTrue(effects.containsAll(player.getTraceEffectList()));
    }
}
