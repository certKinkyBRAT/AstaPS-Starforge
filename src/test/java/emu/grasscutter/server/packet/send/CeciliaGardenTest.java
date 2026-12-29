package emu.grasscutter.server.packet.send;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.binout.ScenePointEntry;
import emu.grasscutter.data.common.PointData;
import emu.grasscutter.game.props.SceneType;
import emu.grasscutter.game.world.*;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.proto.GetScenePointRspOuterClass.GetScenePointRsp;
import emu.grasscutter.scripts.ScriptLib;
import emu.grasscutter.scripts.constants.ScriptGadgetState;
import emu.grasscutter.scripts.data.SceneGroup;
import emu.grasscutter.utils.JsonUtils;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
class CeciliaGardenTest {
    private final List<BasePacket> sent = new ArrayList<>();
    private final TestWorld.TestPlayer player = new TestWorld.TestPlayer() {
        @Override public void save() {}
        @Override public void sendPacket(BasePacket packet) {
            sent.add(packet);
        }
    };
    private ScenePointEntry previous;
    private SceneGroupInstance garden;
    private static final int KEY = (3 << 16) + 50;

    @BeforeEach
    void setup() {
        var scene = new TestWorld.TestScene(TestWorld.create(player), 3, SceneType.SCENE_WORLD);
        player.setScene(scene);
        scene.getPlayers().add(player);
        var group = new SceneGroup();
        group.id = 133004088;
        garden = new SceneGroupInstance(group, player);
        scene.getScriptManager().getCachedGroupInstances().put(group.id, garden);
        var data = JsonUtils.decode("{id:50,$type:'DungeonEntry',groupLimit:true}", PointData.class);
        previous = GameData.getScenePointEntryMap().put(KEY, new ScenePointEntry(3, data));
        sent.clear();
    }

    @AfterEach
    void restore() {
        if (previous == null) GameData.getScenePointEntryMap().remove(KEY);
        else GameData.getScenePointEntryMap().put(KEY, previous);
    }

    private void assertReleased() {
        assertEquals(1, sent.size());
        assertEquals(emu.grasscutter.net.packet.PacketOpcodes.UnfreezeGroupLimitNotify, sent.getFirst().getOpcode());
        assertArrayEquals(new byte[] {0x38, 50, 0x40, 3}, sent.getFirst().getData());
    }

    @Test
    void activationReleasesTheDoorWithoutGrantingTheInteractionReward() {
        var lib = new ScriptLib();
        lib.setSceneScriptManager(player.getScene().getScriptManager());
        assertEquals(0, lib.UnfreezeGroupLimit(50));
        assertReleased();
        assertFalse(player.getRewardedDungeonEntries(3).contains(50));
        sent.clear();
        player.getScene().getScriptManager().getCachedGroupInstances().clear();
        player.unfreezeUnlockedScenePoints();
        assertReleased();
    }

    @Test
    void preUnlockedMapNeedsTheFinalMonumentAndSurvivesResetOfSeelieCounter() throws Exception {
        player.getUnlockedScenePoints(3).add(50);
        garden.getCachedVariables().put("unlock_1", 4);
        for (int state : new int[] {ScriptGadgetState.GearStop, ScriptGadgetState.Default}) {
            garden.getCachedGadgetStates().put(342, state);
            player.unfreezeUnlockedScenePoints();
            assertTrue(sent.isEmpty());
            assertEquals(0, GetScenePointRsp.parseFrom(new PacketGetScenePointRsp(player, 3).getData())
                    .getGroupUnlimitPointListCount());
        }
        garden.getCachedGadgetStates().put(342, ScriptGadgetState.GearStart);
        garden.getCachedVariables().put("unlock_1", 0);
        player.unfreezeUnlockedScenePoints();
        assertReleased();
        assertEquals(List.of(50), GetScenePointRsp.parseFrom(new PacketGetScenePointRsp(player, 3).getData())
                .getGroupUnlimitPointListList());
        assertTrue(player.getRewardedDungeonEntries(3).isEmpty());
    }

    @Test
    void paidDoorRespectsSceneAndQuestLocks() {
        player.getRewardedDungeonEntries(3).add(50);
        player.unfreezeUnlockedScenePoints(1);
        player.getForceLockedScenePoints(3).add(50);
        player.unfreezeUnlockedScenePoints();
        player.getForceLockedScenePoints(3).clear();
        player.getScenePointVisibility(3).put(50, false);
        player.unfreezeUnlockedScenePoints();
        assertTrue(sent.isEmpty());
        player.getScenePointVisibility(3).put(50, true);
        player.unfreezeUnlockedScenePoints();
        assertReleased();
    }
}
