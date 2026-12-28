package emu.grasscutter.game.managers.stamina;

import static emu.grasscutter.config.Configuration.GAME_OPTIONS;
import static emu.grasscutter.game.props.PlayerProperty.*;
import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.game.player.Player;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.proto.PlayerDataNotifyOuterClass.PlayerDataNotify;
import emu.grasscutter.server.packet.send.PacketPlayerDataNotify;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

final class DiveStaminaInitializationTest {
    private boolean oldQuesting;

    @BeforeEach
    void setup() {
        oldQuesting = GAME_OPTIONS.questing.enabled;
    }

    @AfterEach
    void restore() {
        GAME_OPTIONS.questing.enabled = oldQuesting;
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void newPlayersGetPositiveDiveStaminaRegardlessOfQuesting(boolean questing) throws Exception {
        GAME_OPTIONS.questing.enabled = questing;
        var player = new RecordingPlayer();
        var initialize = Player.class.getDeclaredMethod("applyProperties");
        initialize.setAccessible(true);
        initialize.invoke(player);
        assertEquals(12000, player.getProperty(PROP_DIVE_MAX_STAMINA));
        assertEquals(12000, player.getProperty(PROP_DIVE_CUR_STAMINA));
        assertEquals(questing ? 0 : 1, player.getProperty(PROP_PLAYER_CAN_DIVE));
    }

    @Test
    void legacyZeroStaminaIsRepairedInTheLoginSnapshotWithoutUnlockingDiving() throws Exception {
        var player = new RecordingPlayer();
        player.getProperties().put(PROP_DIVE_MAX_STAMINA.getId(), 0);
        player.getProperties().put(PROP_DIVE_CUR_STAMINA.getId(), 0);
        player.getStaminaManager().onPlayerLogin();
        var snapshot = PlayerDataNotify.parseFrom(new PacketPlayerDataNotify(player).getData());
        assertEquals(12000, snapshot.getPropMapOrThrow(10049).getVal());
        assertEquals(12000, snapshot.getPropMapOrThrow(10050).getVal());
        assertEquals(0, player.getProperty(PROP_PLAYER_CAN_DIVE));
    }

    @Test
    void validSavedCapacityIsPreservedAndCurrentStaminaCannotExceedIt() {
        var player = new RecordingPlayer();
        player.setProperty(PROP_DIVE_MAX_STAMINA, 8000, false);
        player.setProperty(PROP_DIVE_CUR_STAMINA, 0, false);
        player.getStaminaManager().onPlayerLogin();
        assertEquals(8000, player.getProperty(PROP_DIVE_MAX_STAMINA));
        assertEquals(8000, player.getProperty(PROP_DIVE_CUR_STAMINA));
        assertFalse(player.setProperty(PROP_DIVE_CUR_STAMINA, 8001, false));
        assertEquals(8000, player.getProperty(PROP_DIVE_CUR_STAMINA));
        assertFalse(player.setProperty(PROP_DIVE_CUR_STAMINA, -1, false));
    }

    @Test
    void divingUsesItsOwnPoolAndNeverBorrowsLandStamina() {
        var player = new RecordingPlayer();
        var manager = player.getStaminaManager();
        boolean usage = GAME_OPTIONS.staminaUsage;
        var dash = emu.grasscutter.net.proto.MotionStateOuterClass.MotionState.MotionState_MOTION_DIVE_DASH;
        var idle = emu.grasscutter.net.proto.MotionStateOuterClass.MotionState.MotionState_MOTION_DIVE_IDLE;
        try {
            GAME_OPTIONS.staminaUsage = true;
            manager.onPlayerLogin();
            int land = player.getProperty(PROP_CUR_PERSIST_STAMINA);
            manager.diveStep(dash, true);
            for (int i = 0; i < 5; i++) manager.diveStep(dash, false);
            assertEquals(11000, player.getProperty(PROP_DIVE_CUR_STAMINA));
            for (int i = 0; i < 120; i++) manager.diveStep(dash, false);
            assertEquals(0, player.getProperty(PROP_DIVE_CUR_STAMINA));
            for (int i = 0; i < 5; i++) manager.diveStep(idle, false);
            assertEquals(0, player.getProperty(PROP_DIVE_CUR_STAMINA));
            manager.diveStep(idle, false);
            assertEquals(400, player.getProperty(PROP_DIVE_CUR_STAMINA));
            manager.recoverDiveStamina(false, false);
            assertEquals(7900, player.getProperty(PROP_DIVE_CUR_STAMINA));
            manager.recoverDiveStamina(true, false);
            assertEquals(12000, player.getProperty(PROP_DIVE_CUR_STAMINA));
            GAME_OPTIONS.staminaUsage = false;
            manager.diveStep(dash, true);
            assertEquals(12000, player.getProperty(PROP_DIVE_CUR_STAMINA));
            assertEquals(land, player.getProperty(PROP_CUR_PERSIST_STAMINA));
        } finally {
            GAME_OPTIONS.staminaUsage = usage;
        }
    }

    private static final class RecordingPlayer extends Player {
        @Override
        public String getNickname() {
            return "Diver";
        }

        @Override
        public void sendPacket(BasePacket packet) {}
    }
}
