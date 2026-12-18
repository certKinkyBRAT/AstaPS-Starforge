package emu.grasscutter.game.player;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.GameConstants;
import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.command.commands.TeamCommand;
import emu.grasscutter.game.avatar.Avatar;
import emu.grasscutter.game.avatar.AvatarStorage;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.packet.PacketHandler;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.AddBackupAvatarTeamRspOuterClass.AddBackupAvatarTeamRsp;
import emu.grasscutter.net.proto.AvatarTeamAllDataNotifyOuterClass.AvatarTeamAllDataNotify;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.net.proto.SavePartyPresetRspOuterClass.SavePartyPresetRsp;
import emu.grasscutter.server.game.GameServerPacketHandler;
import emu.grasscutter.server.game.GameSession;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
final class BackupPartyPresetTest {
    @Test
    void challengePickerSavesTheSelectedHalfOnceWithoutSwitchingTeams() throws Exception {
        var player = new RecordingPlayer();
        var guids = List.of(0x300000001L, 0x300000071L, 0x300000073L, 0x30000003bL);
        for (long guid : guids) {
            int id = 10000000 + (int) guid;
            player.storage.getAvatars().put(id, new Avatar() {
                @Override public long getGuid() { return guid; }
                @Override public int getAvatarId() { return id; }
            });
        }
        var replies = new ArrayList<BasePacket>();
        var session = new GameSession(null) {
            @Override public void send(BasePacket packet) { replies.add(packet); }
        };
        session.setPlayer(player);
        session.setState(GameSession.SessionState.ACTIVE);
        var router = new GameServerPacketHandler(PacketHandler.class);
        byte[] tap = java.util.HexFormat.of().parseHex("7a148180808030f180808030f380808030bb80808030");
        for (int i = 0; i < 2; i++) {
            assertTrue(PacketOpcodes.SavePartyPresetReq <= 0);
            if (Boolean.getBoolean("astaps.legacy72Packets")) {
                router.handle(session, 26362, new byte[0], tap);
                assertEquals(27059, replies.getLast().getOpcode());
            } else {
                router.handle(session, 26362, new byte[0], tap);
                assertEquals(i, replies.size(), "legacy route is disabled by default");
                new emu.grasscutter.server.packet.recv.HandlerSavePartyPresetReq()
                        .handle(session, new byte[0], tap);
                assertEquals(PacketOpcodes.SavePartyPresetRsp, replies.getLast().getOpcode());
            }
            var result = SavePartyPresetRsp.parseFrom(replies.getLast().getData());
            assertEquals(0, result.getRetcode());
            assertEquals(guids, result.getAvatarGuidListList());
        }
        var update = AvatarTeamAllDataNotify.parseFrom(player.update.getData());
        assertEquals(1, update.getCurAvatarTeamId());
        assertEquals(List.of(5), update.getBackupAvatarTeamOrderListList());
        assertEquals(guids, update.getAvatarTeamMapOrThrow(5).getAvatarGuidListList());
        assertEquals(List.of(10000001, 10000113, 10000115, 10000059),
                player.manager.getTeams().get(5).getAvatars());
        assertEquals(Retcode.RET_FAIL, player.manager.savePartyPreset(List.of()));
        assertEquals(Retcode.RET_FAIL, player.manager.savePartyPreset(List.of(42L)));
        assertEquals(Retcode.RET_FAIL, player.manager.savePartyPreset(List.of(guids.getFirst(), guids.getFirst())));
        player.storage.getAvatarByGuid(guids.getFirst()).setTrialAvatarId(12);
        assertEquals(Retcode.RET_FAIL, player.manager.savePartyPreset(guids));
        assertEquals(1, player.saves);
    }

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

        assertEquals(2763, PacketOpcodes.AddBackupAvatarTeamReq);
        router.handle(session, 2763, new byte[0], new byte[0]);

        assertEquals(1, player.saves);
        assertEquals(2930, player.update.getOpcode());
        var update = AvatarTeamAllDataNotify.parseFrom(player.update.getData());
        assertEquals(1, update.getCurAvatarTeamId());
        assertEquals(List.of(5), update.getBackupAvatarTeamOrderListList());
        assertTrue(update.containsAvatarTeamMap(5));
        assertEquals(1, replies.size());
        assertEquals(29527, replies.getFirst().getOpcode());
        assertEquals(
                Retcode.RET_SUCC.getNumber(),
                AddBackupAvatarTeamRsp.parseFrom(replies.getFirst().getData()).getRetcode());

        for (int id = 6; id <= GameConstants.MAX_TEAMS; id++) {
            assertEquals(id, player.manager.addNewCustomTeam());
        }
        int saves = player.saves;
        player.update = null;
        router.handle(session, 2763, new byte[0], new byte[0]);
        assertEquals(saves, player.saves);
        assertNull(player.update);
        assertEquals(2, replies.size());
        assertEquals(29527, replies.getLast().getOpcode());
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
        private final AvatarStorage storage = new AvatarStorage(this) {
            @Override public Avatar getAvatarByGuid(long guid) {
                return getAvatars().values().stream().filter(a -> a.getGuid() == guid).findFirst().orElse(null);
            }
        };
        @Override public AvatarStorage getAvatars() { return storage; }
        private final TeamManager manager = new TeamManager(this);
        private BasePacket update;
        private int saves;

        @Override public TeamManager getTeamManager() { return manager; }
        @Override public void save() { saves++; }
        @Override public void sendPacket(BasePacket packet) { update = packet; }
    }
}
