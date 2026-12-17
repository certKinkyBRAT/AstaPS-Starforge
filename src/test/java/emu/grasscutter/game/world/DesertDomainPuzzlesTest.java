package emu.grasscutter.game.world;

import static emu.grasscutter.game.world.DesertDomainPuzzles.*;
import static emu.grasscutter.scripts.constants.ScriptGadgetState.*;
import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.binout.ScenePointEntry;
import emu.grasscutter.data.binout.routes.Route;
import emu.grasscutter.data.common.PointData;
import emu.grasscutter.data.excels.GadgetData;
import emu.grasscutter.game.entity.EntityGadget;
import emu.grasscutter.game.entity.gadget.GadgetWorktop;
import emu.grasscutter.game.entity.gadget.platform.ConfigRoute;
import emu.grasscutter.game.props.*;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.utils.JsonUtils;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
class DesertDomainPuzzlesTest {
    private final List<Integer> sent = new ArrayList<>();
    private final TestWorld.TestPlayer host = new TestWorld.TestPlayer() {
        @Override public void save() {}
        @Override public void sendPacket(BasePacket packet) { sent.add(packet.getOpcode()); }
    };
    private final List<Runnable> cleanup = new ArrayList<>();
    private Scene scene;

    private void reload() {
        scene = new TestWorld.TestScene(TestWorld.create(host), 3, SceneType.SCENE_WORLD) {
            @Override public void broadcastPacket(BasePacket packet) {}
        };
        host.setScene(scene);
        scene.getPlayers().add(host);
        scene.getDesertPuzzles().tick(scene);
    }

    private void setup(int id) {
        int key = (3 << 16) + id;
        var data = JsonUtils.decode("{id:" + id + ",$type:'DungeonEntry',groupLimit:true,"
                + "tranPos:{x:100,y:10,z:50}}", PointData.class);
        var map = GameData.getScenePointEntryMap();
        var prev = map.put(key, new ScenePointEntry(3, data));
        cleanup.add(() -> { if (prev == null) map.remove(key); else map.put(key, prev); });
        host.getUnlockedScenePoints(3).add(id);
        host.getPosition().set(data.getTranPos());
        reload();
        assertTrue(host.releasedDungeonEntrances(3).isEmpty());
    }

    @BeforeEach
    void gadgets() {
        var map = GameData.getGadgetDataMap();
        Map.of(70350081, "Worktop", 70710006, "Worktop", 70710010, "Platform",
                70900050, "Gear", 70330394, "Gadget").forEach((key, type) -> {
            int id = key;
            var prev = map.put(id, JsonUtils.decode("{id:" + id + ",type:'" + type + "'}", GadgetData.class));
            cleanup.add(() -> { if (prev == null) map.remove(id); else map.put(id, prev); });
        });
    }

    @AfterEach void restore() { cleanup.forEach(Runnable::run); }

    private EntityGadget gadget(int group, int config) {
        return assertInstanceOf(EntityGadget.class, scene.getEntityByConfigId(config, group));
    }

    private void check(int point) {
        assertEquals(1, sent.stream().filter(id -> id == emu.grasscutter.net.packet.PacketOpcodes.UnfreezeGroupLimitNotify).count());
        assertEquals(Set.of(point), host.getSolvedDomainPuzzles());
        reload();
        assertEquals(List.of(point), host.releasedDungeonEntrances(3));
        assertTrue(host.getRewardedDungeonEntries(3).isEmpty());
        assertTrue(scene.getEntities().isEmpty());
    }

    @Test void fourDistinctTorchesThenSwitch() {
        setup(CITY);
        var controller = scene.getDesertPuzzles();
        var button = gadget(CITY_GROUP, 727001);
        for (int i = 0; i < 4; i++) {
            assertFalse(controller.useSwitch(host, button, 7));
            var torch = new EntityGadget(scene, 70330394, new Position());
            torch.setGroupId(TORCH_GROUP);
            torch.setConfigId(305001 + i);
            scene.getEntities().put(torch.getId(), torch);
            PuzzleDomains.hit(torch, ElementType.Grass);
            assertEquals(Default, torch.getState());
            PuzzleDomains.hit(torch, ElementType.Fire);
            PuzzleDomains.clientActivation(torch, GearStart);
            assertEquals((1 << (i + 1)) - 1, host.getCityTorchMask());
        }
        controller.tick(scene);
        assertTrue(((GadgetWorktop) button.getContent()).getWorktopOptions().contains(7));
        assertTrue(host.releasedDungeonEntrances(3).isEmpty());
        assertFalse(controller.useSwitch(host, button, 1));
        assertTrue(controller.useSwitch(host, button, 7));
        assertFalse(controller.useSwitch(host, button, 7));
        check(CITY);
    }

    @Test void wrongOrderResetsThenCorrectOrderSurvivesReload() {
        setup(SEA);
        var first = gadget(SEA_GROUP, 807001);
        PuzzleDomains.hit(first, ElementType.Fire);
        assertEquals(0, host.getSomalataMonuments());
        PuzzleDomains.hit(first, ElementType.Grass);
        PuzzleDomains.hit(gadget(SEA_GROUP, 807003), ElementType.Grass);
        assertEquals(0, host.getSomalataMonuments());
        assertEquals(Default, first.getState());
        for (int i = 0; i < 4; i++) {
            assertTrue(host.getSolvedDomainPuzzles().isEmpty());
            PuzzleDomains.hit(gadget(SEA_GROUP, 807001 + i), ElementType.Grass);
            assertEquals(i + 1, host.getSomalataMonuments());
            if (i == 1) {
                reload();
                assertEquals(GearStart, gadget(SEA_GROUP, 807002).getState());
            }
        }
        check(SEA);
    }

    @Test void bothSeelieMustArriveAtTheirOwnDestinations() {
        var map = GameData.getSceneRoutes(3);
        for (int route : List.of(331400187, 331400195)) {
            var old = map.put(route, JsonUtils.decode("{localId:" + route
                    + ",points:[{pos:{x:80,y:10,z:50}},{pos:{x:97,y:10,z:51}}]}", Route.class));
            cleanup.add(() -> { if (old == null) map.remove(route); else map.put(route, old); });
        }
        setup(FANE);
        for (int i = 0; i < 2; i++) {
            var guide = gadget(FANE_GROUP, 729001 + i);
            var route = (ConfigRoute) guide.getRouteConfig();
            assertEquals(i == 0 ? 331400187 : 331400195, route.getRouteId());
            route.setStartIndex(1);
            scene.getDesertPuzzles().tick(scene);
            assertTrue(host.getSolvedDomainPuzzles().isEmpty());
            guide.getPosition().set(map.get(route.getRouteId()).getPoints()[1].getPos());
            scene.getDesertPuzzles().tick(scene);
            assertEquals((1 << (i+1)) - 1, host.getPanjvaheSeelieMask());
            if (i == 0) reload();
        }
        check(FANE);
    }
}
