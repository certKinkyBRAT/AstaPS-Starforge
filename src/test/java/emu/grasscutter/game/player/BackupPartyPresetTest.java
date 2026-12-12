package emu.grasscutter.game.player;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.GameConstants;
import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.command.commands.TeamCommand;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.packet.PacketHandler;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.AddBackupAvatarTeamRspOuterClass.AddBackupAvatarTeamRsp;
import emu.grasscutter.net.proto.AvatarTeamAllDataNotifyOuterClass.AvatarTeamAllDataNotify;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.server.game.GameServerPacketHandler;
import emu.grasscutter.server.game.GameSession;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
final class BackupPartyPresetTest {
    @Test
    void plusButtonSavesOnePresetAndAcknowledgesEvenWhenFull() throws Exception {
        var router = new GameServerPacketHandler(PacketHandler.class);
        var player = new RecordingPlayer();
        var replies = new ArrayList<BasePacket>();
        var session =
                new GameSession(null) {
                    @Override
                    public void send(BasePacket packet) {
                        replies.add(packet);
                    }
                };
        session.setPlayer(player);
        session.setState(GameSession.SessionState.ACTIVE);

        assertEquals(29601, PacketOpcodes.AddBackupAvatarTeamReq);
        router.handle(session, 29601, new byte[0], new byte[0]);

        assertEquals(1, player.saves);
        assertEquals(1108, player.update.getOpcode());
        var update = AvatarTeamAllDataNotify.parseFrom(player.update.getData());
        assertEquals(1, update.getCurAvatarTeamId());
        assertEquals(List.of(5), update.getBackupAvatarTeamOrderListList());
        assertTrue(update.containsAvatarTeamMap(5));
        assertEquals(1, replies.size());
        assertEquals(28148, replies.getFirst().getOpcode());
        assertEquals(
                Retcode.RET_SUCC.getNumber(),
                AddBackupAvatarTeamRsp.parseFrom(replies.getFirst().getData()).getRetcode());

        for (int id = 6; id <= GameConstants.MAX_TEAMS; id++) {
            assertEquals(id, player.manager.addNewCustomTeam());
        }
        int saves = player.saves;
        player.update = null;
        router.handle(session, 29601, new byte[0], new byte[0]);
        assertEquals(saves, player.saves);
        assertNull(player.update);
        assertEquals(2, replies.size());
        assertEquals(28148, replies.getLast().getOpcode());
        assertEquals(
                Retcode.RET_FAIL.getNumber(),
                AddBackupAvatarTeamRsp.parseFrom(replies.getLast().getData()).getRetcode());
    }

    @Test
    void createCommandAddsFifthSlotAndAllocatorReusesDeletedSlots() throws Exception {
        var player = new RecordingPlayer();
        var command = new TeamCommand().createCommandLine(null, player);
        assertEquals(0, command.execute("create"));
        var update = AvatarTeamAllDataNotify.parseFrom(player.update.getData());
        assertTrue(update.containsAvatarTeamMap(5));
        assertEquals(List.of(5), update.getBackupAvatarTeamOrderListList());
        assertEquals(1, update.getCurAvatarTeamId());
        assertEquals(1, player.saves);

        for (int id = 6; id <= GameConstants.MAX_TEAMS; id++) {
            assertEquals(id, player.manager.addNewCustomTeam());
        }
        assertEquals(0, player.manager.addNewCustomTeam());
        assertEquals(GameConstants.MAX_TEAMS, player.manager.getTeams().size());
        player.manager.removeCustomTeam(7);
        assertEquals(7, player.manager.addNewCustomTeam());
    }

    private static final class RecordingPlayer extends Player {
        private final TeamManager manager = new TeamManager(this);
        private BasePacket update;
        private int saves;

        @Override public TeamManager getTeamManager() { return manager; }
        @Override public void save() { saves++; }
        @Override public void sendPacket(BasePacket packet) { update = packet; }
    }
}
