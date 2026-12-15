package emu.grasscutter.command.commands;

import static emu.grasscutter.game.props.PlayerProperty.*;
import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.binout.ScenePointEntry;
import emu.grasscutter.data.common.PointData;
import emu.grasscutter.data.excels.world.WorldAreaData;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.quest.QuestEventRecorder;
import emu.grasscutter.game.quest.QuestManager;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.proto.PlayerDataNotifyOuterClass.PlayerDataNotify;
import emu.grasscutter.net.proto.PlayerPropNotifyOuterClass.PlayerPropNotify;
import emu.grasscutter.server.packet.send.PacketPlayerDataNotify;
import emu.grasscutter.server.packet.send.PacketPlayerPropNotify;
import java.util.*;
import org.junit.jupiter.api.*;

final class FontaineDivingTest {
    private final Map<Integer, ScenePointEntry> points = new HashMap<>(GameData.getScenePointEntryMap());
    private final Map<Integer, WorldAreaData> areas = new HashMap<>(GameData.getWorldAreaDataMap());
    private final Map<Integer, List<Integer>> scenes = new HashMap<>(GameData.getScenePointsPerScene());
    private final Diver player = new Diver();

    @BeforeEach
    void setup() {
        var gson = new Gson();
        GameData.getScenePointsPerScene().clear();
        GameData.getScenePointsPerScene().put(3, List.of(770, 4, 3));
        // Skip database-backed rewards in this fixture. The player's own unlock set starts empty.
        for (String json : List.of(
                "{\"id\":770,\"areaId\":33,\"maxSpringVolume\":5000,\"$type\":\"SceneTransPoint\",\"unlocked\":true}",
                "{\"id\":4,\"areaId\":33,\"$type\":\"SceneTransPoint\"}",
                "{\"id\":3,\"areaId\":3,\"maxSpringVolume\":5000}")) {
            var point = gson.fromJson(json, PointData.class);
            GameData.getScenePointEntryMap().put((3 << 16) + point.getId(), new ScenePointEntry(3, point));
        }
        for (String json : List.of(
                "{\"sceneID\":3,\"areaID1\":33,\"elementType\":\"Water\"}",
                "{\"sceneID\":3,\"areaID1\":3,\"elementType\":\"Wind\"}")) {
            var area = gson.fromJson(json, WorldAreaData.class);
            GameData.getWorldAreaDataMap().put(area.getId(), area);
        }
        player.setProperty(PROP_PLAYER_CAN_DIVE, 0, false);
    }

    @AfterEach
    void restore() {
        GameData.getScenePointEntryMap().clear();
        GameData.getScenePointEntryMap().putAll(points);
        GameData.getWorldAreaDataMap().clear();
        GameData.getWorldAreaDataMap().putAll(areas);
        GameData.getScenePointsPerScene().clear();
        GameData.getScenePointsPerScene().putAll(scenes);
    }

    @Test
    void statueActivationSendsPermissionOnce() throws Exception {
        var progress = player.getProgressManager();
        assertTrue(progress.unlockTransPoint(3, 770, false));
        assertFalse(progress.unlockTransPoint(3, 770, true));
        assertEquals(1, player.updates.size());
        var update = PlayerPropNotify.parseFrom(player.updates.getFirst().getData());
        assertEquals(1, update.getPropMapOrThrow(10048).getVal());
    }

    @Test
    void savedStatueRepairsLoginSnapshotWithoutReplayingActivation() throws Exception {
        player.getUnlockedScenePoints(3).add(770);
        player.setProperty(PROP_DIVE_MAX_STAMINA, 10000, false);
        player.getStaminaManager().onPlayerLogin();
        player.getProgressManager().unlockDivingFromStatues(false);
        var login = PlayerDataNotify.parseFrom(new PacketPlayerDataNotify(player).getData());
        assertEquals(1, login.getPropMapOrThrow(10048).getVal());
        assertEquals(10000, login.getPropMapOrThrow(10049).getVal());
        assertTrue(player.updates.isEmpty());
        assertTrue(player.events.types().isEmpty());
        assertTrue(player.getPendingTransPointRewards(3).isEmpty());
    }

    @Test
    void waypointOtherStatueAndWrongSceneDoNotQualify() {
        player.getUnlockedScenePoints(3).addAll(List.of(3, 4));
        player.getUnlockedScenePoints(4).add(770);
        player.getProgressManager().unlockDivingFromStatues(false);
        assertEquals(0, player.getProperty(PROP_PLAYER_CAN_DIVE));
    }

    @Test
    void bulkUnlockRespectsLockedStatueAndGrantsOnRelease() {
        player.getForceLockedScenePoints(3).add(770);
        player.getUnlockedScenePoints(3).add(770);
        UnlockAllCommand.unlockMap(player, false);
        assertEquals(0, player.getProperty(PROP_PLAYER_CAN_DIVE));
        UnlockAllCommand.unlockMap(player, true);
        assertEquals(1, player.getProperty(PROP_PLAYER_CAN_DIVE));
    }

    private static final class Diver extends Player {
        final QuestEventRecorder events = new QuestEventRecorder(this);
        final List<BasePacket> updates = new ArrayList<>();

        @Override public QuestManager getQuestManager() { return events.manager(); }
        @Override public String getNickname() { return "Diver"; }
        @Override public void save() {}
        @Override public void sendPacket(BasePacket packet) {
            if (packet instanceof PacketPlayerPropNotify) updates.add(packet);
        }
    }
}
