package emu.grasscutter.game.world;

import static emu.grasscutter.scripts.constants.ScriptGadgetState.*;
import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.binout.ScenePointEntry;
import emu.grasscutter.data.common.PointData;
import emu.grasscutter.data.excels.GadgetData;
import emu.grasscutter.game.entity.EntityGadget;
import emu.grasscutter.game.props.*;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.proto.GetScenePointRspOuterClass.GetScenePointRsp;
import emu.grasscutter.scripts.data.SceneGroup;
import emu.grasscutter.server.packet.send.PacketGetScenePointRsp;
import emu.grasscutter.utils.JsonUtils;
import java.util.*;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
final class PuzzleDomainsTest {
    private final List<BasePacket> sent = new ArrayList<>();
    private final TestWorld.TestPlayer host = new TestWorld.TestPlayer() {
        @Override public void save() {}
        @Override public void sendPacket(BasePacket packet) { sent.add(packet); }
    };
    private final Scene scene = new TestWorld.TestScene(TestWorld.create(host), 3, SceneType.SCENE_WORLD);

    private void stages(int group, int point, Consumer<SceneGroupInstance> partial,
                        Consumer<SceneGroupInstance> finish) {
        var instance = new SceneGroupInstance(SceneGroup.of(group), host);
        assertEquals(0, PuzzleDomains.completedPoint(instance));
        partial.accept(instance);
        assertEquals(0, PuzzleDomains.completedPoint(instance), "premature " + point);
        finish.accept(instance);
        assertEquals(point, PuzzleDomains.completedPoint(instance));
        scene.getScriptManager().getCachedGroupInstances().put(group, instance);
    }

    @Test
    void onlyFinalStatesReleaseAndMapReportsEverySolvedPointOnce() throws Exception {
        host.setScene(scene);
        var previous = new HashMap<Integer, ScenePointEntry>();
        var points = List.of(50, 107, 131, 221, 350, 359, 424, 607, 618, 675);
        try {
            for (int id : List.of(50,107,131,221,350,359,424,607,618,675,727,729,807)) {
                int key = (3 << 16) + id;
                var data = JsonUtils.decode("{id:" + id + ",$type:'DungeonEntry',groupLimit:true}", PointData.class);
                previous.put(key, GameData.getScenePointEntryMap().put(key, new ScenePointEntry(3, data)));
                host.getUnlockedScenePoints(3).add(id);
            }
            assertTrue(host.releasedDungeonEntrances(3).isEmpty());
            stages(133004088, 50, g -> g.getCachedVariables().put("unlock_1", 4),
                    g -> g.getCachedGadgetStates().put(342, GearStart));
            stages(133102758, 107, g -> g.getCachedVariables().put("State_Flag", 4),
                    g -> g.getCachedGadgetStates().put(758006, GearStart));
            stages(133103015, 131, g -> g.getCachedGadgetStates().put(15036, GearStart),
                    g -> g.getCachedGadgetStates().put(15036, GearAction1));
            stages(133008375, 221, g -> g.getCachedVariables().put("is_rollback", 1),
                    g -> g.setActiveSuiteId(2));
            stages(133220567, 350, g -> g.getCachedVariables().put("successed", 1),
                    g -> g.getCachedVariables().put("isFinished", 1));
            stages(133212525, 359, g -> g.getCachedVariables().put("default", 1),
                    g -> g.getCachedVariables().put("default", 2));
            stages(133216006, 424, g -> g.getCachedVariables().put("succ", 2),
                    g -> g.getCachedVariables().put("succ", 3));
            stages(PuzzleDomains.DREAMS, 607, g -> {
                g.setActiveSuiteId(2);
                g.getCachedGadgetStates().put(187002, GearStart);
            }, g -> g.setActiveSuiteId(3));
            stages(133315103, 618, g -> g.getCachedVariables().put("trigger_output", -1),
                    g -> g.getCachedVariables().put("open", 1));
            stages(133307090, 675, g -> g.getCachedVariables().put("trigger_output", -1),
                    g -> g.getCachedVariables().put("guard", 1));
            host.getRewardedDungeonEntries(3).add(131);
            host.getSolvedDomainPuzzles().add(221);
            var rsp = GetScenePointRsp.parseFrom(new PacketGetScenePointRsp(host, 3).getData());
            assertEquals(points, rsp.getGroupUnlimitPointListList().stream().sorted().toList());
            assertEquals(Set.of(131), host.getRewardedDungeonEntries(3));
            host.unfreezeUnlockedScenePoints();
            assertEquals(10, sent.stream().filter(p -> p.getOpcode() == emu.grasscutter.net.packet.PacketOpcodes.UnfreezeGroupLimitNotify).count());
        } finally {
            previous.forEach((key, entry) -> {
                if (entry == null) GameData.getScenePointEntryMap().remove(key.intValue());
                else GameData.getScenePointEntryMap().put(key.intValue(), entry);
            });
        }
    }

    @Test
    void lockedOrWrongElementMonumentsStayInactive() {
        int id = 70900051;
        var data = GameData.getGadgetDataMap();
        var previous = data.put(id, JsonUtils.decode("{id:70900051,type:'Gear'}", GadgetData.class));
        try {
            var geo = new EntityGadget(scene, id, new Position());
            geo.setGroupId(133102758);
            geo.setConfigId(758006);
            geo.setState(GearStop);
            PuzzleDomains.hit(geo, ElementType.Rock);
            PuzzleDomains.clientActivation(geo, GearStart);
            assertEquals(GearStop, geo.getState());
            geo.setState(Default);
            PuzzleDomains.hit(geo, ElementType.Fire);
            assertEquals(Default, geo.getState());
            PuzzleDomains.hit(geo, ElementType.Rock);
            assertEquals(GearStart, geo.getState());
            geo.setGroupId(999);
            assertFalse(PuzzleDomains.clientActivation(geo, GearStart));
        } finally {
            if (previous == null) data.remove(id);
            else data.put(id, previous);
        }
    }
}
