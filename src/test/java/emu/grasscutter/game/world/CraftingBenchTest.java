package emu.grasscutter.game.world;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.data.GameData;
import emu.grasscutter.data.binout.SceneNpcBornData;
import emu.grasscutter.data.binout.SceneNpcBornEntry;
import emu.grasscutter.game.player.Player.SceneLoadState;
import emu.grasscutter.game.props.SceneType;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.proto.GroupSuiteNotifyOuterClass.GroupSuiteNotify;
import emu.grasscutter.scripts.SceneIndexManager;
import emu.grasscutter.server.packet.send.PacketGroupSuiteNotify;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

final class CraftingBenchTest {
    private static final int GROUP = 133004082;
    private static final Position BENCH = new Position(2267.259f, 215.99f, -889.284f);
    private final Visitor host = new Visitor();
    private final List<BasePacket> broadcasts = new ArrayList<>();
    private final Scene scene = new TestWorld.TestScene(TestWorld.create(host), 3, SceneType.SCENE_WORLD) {
        @Override
        public void broadcastPacket(BasePacket packet) {
            broadcasts.add(packet);
        }
    };
    private SceneNpcBornData previous;

    private static class Visitor extends TestWorld.TestPlayer {
        final List<BasePacket> received = new ArrayList<>();

        @Override
        public void sendPacket(BasePacket packet) {
            received.add(packet);
        }
    }

    @BeforeEach
    void setUp() {
        var bench = new SceneNpcBornEntry();
        bench.setConfigId(10256);
        bench.setGroupId(GROUP);
        bench.setSuiteIdList(List.of(1));
        bench.setPos(BENCH);
        var data = new SceneNpcBornData();
        data.setBornPosList(List.of(bench));
        data.setIndex(SceneIndexManager.buildIndex(3, data.getBornPosList(), e -> e.getPos().toPoint()));
        previous = GameData.getSceneNpcBornData().put(3, data);
        host.setUid(1);
        host.setScene(scene);
        host.getPosition().set(BENCH);
        scene.getPlayers().add(host);
    }

    @AfterEach
    void restore() {
        if (previous == null) GameData.getSceneNpcBornData().remove(3);
        else GameData.getSceneNpcBornData().put(3, previous);
    }

    private static void assertBench(List<BasePacket> packets) throws Exception {
        assertEquals(1, packets.size());
        var packet = assertInstanceOf(PacketGroupSuiteNotify.class, packets.getFirst());
        assertEquals(java.util.Map.of(GROUP, 1), GroupSuiteNotify.parseFrom(packet.getData()).getGroupMapMap());
    }

    @Test
    void initialSceneBroadcastDuringLoadingDoesNotSuppressTheReadyClient() throws Exception {
        host.setSceneLoadState(SceneLoadState.LOADING);
        scene.checkNpcGroup();
        assertBench(broadcasts);
        assertTrue(host.received.isEmpty());
        host.setSceneLoadState(SceneLoadState.LOADED);
        scene.loadNpcForPlayerEnter(host);
        scene.checkNpcGroup();
        scene.checkNpcGroup();
        assertBench(host.received);
        assertBench(broadcasts);
    }

    @Test
    void sameSceneTeleportRearmsThePrompt() throws Exception {
        host.setSceneLoadState(SceneLoadState.LOADED);
        scene.loadNpcForPlayerEnter(host);
        scene.checkNpcGroup();
        assertBench(host.received);
        host.received.clear();
        scene.loadNpcForPlayerEnter(host);
        scene.checkNpcGroup();
        assertBench(host.received);
    }

    @Test
    void noExtraPromptForTimaeusOrAnUnresolvedMultiSuiteGroup() {
        var entry = GameData.getSceneNpcBornData().get(3).getBornPosList().getFirst();
        entry.setConfigId(1587);
        host.setSceneLoadState(SceneLoadState.LOADED);
        scene.checkNpcGroup();
        assertTrue(host.received.isEmpty());
        entry.setConfigId(11004);
        entry.setSuiteIdList(List.of(1, 2, 5));
        scene.checkNpcGroup();
        assertTrue(host.received.isEmpty());
    }

    @Test
    void returningToTheTableInsideTheSameStreamingAreaRefreshesOnlyTheVisitor() throws Exception {
        host.setSceneLoadState(SceneLoadState.LOADED);
        host.getPosition().addX(60);
        scene.checkNpcGroup();
        assertBench(broadcasts);
        assertTrue(host.received.isEmpty());
        host.getPosition().set(BENCH);
        scene.checkNpcGroup();
        assertBench(host.received);
        var guest = new Visitor();
        guest.setUid(2);
        guest.setScene(scene);
        guest.setSceneLoadState(SceneLoadState.LOADED);
        guest.getPosition().set(BENCH);
        scene.getPlayers().add(guest);
        scene.checkNpcGroup();
        assertBench(guest.received);
        host.received.clear();
        host.getPosition().addX(60);
        scene.checkNpcGroup();
        host.getPosition().set(BENCH);
        scene.checkNpcGroup();
        assertBench(host.received);
        assertBench(guest.received);
        assertBench(broadcasts);
    }
}
