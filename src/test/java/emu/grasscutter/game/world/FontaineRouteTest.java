package emu.grasscutter.game.world;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.GadgetData;
import emu.grasscutter.data.excels.avatar.*;
import emu.grasscutter.game.avatar.Avatar;
import emu.grasscutter.game.entity.*;
import emu.grasscutter.game.entity.gadget.platform.FontaineRoute;
import emu.grasscutter.game.props.SceneType;
import emu.grasscutter.game.systems.TestPlayers;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.proto.MotionStateOuterClass.MotionState;
import emu.grasscutter.scripts.data.*;
import emu.grasscutter.utils.JsonUtils;
import it.unimi.dsi.fastutil.ints.IntSet;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
class FontaineRouteTest {
    private int now;
    private final TestPlayers.TestPlayer player = new TestPlayers.TestPlayer(TestPlayers.server(), 74927);
    private final TestWorld world = TestWorld.create(player);
    private final Scene scene = new TestWorld.TestScene(world, 3, SceneType.SCENE_WORLD) {
        @Override public int getSceneTime() { return now; }
        @Override public void broadcastPacket(BasePacket packet) {}
    };
    private final FontaineTravel travel = scene.getFontaineTravel();

    @Test
    void sharedAircraftAndRemoteDockStayReachableWithoutDuplicates() {
        var groups = new HashSet<>(List.of(133403427, 133403561, 133403617, 133403250, 133403428));
        travel.includeAircraft(scene, groups);
        assertEquals(Set.of(133403427, 133403250, 133403428, 133403468), groups);
        scene.getPlayers().add(player);
        player.getPosition().set(2922, 472, 4708);
        groups.clear();
        travel.includeAircraft(scene, groups);
        assertEquals(Set.of(133403250), groups);
        groups.clear();
        player.getPosition().set(2641, 449, 4645);
        travel.includeAircraft(scene, groups);
        assertEquals(Set.of(133403428, 133403468), groups);
    }

    @Test
    void routeUsesSceneTimeAndRetainsTheVerticalLegAcrossClockWrap() {
        now = Integer.MAX_VALUE - 400;
        var route = new FontaineRoute(List.of(new Position(), new Position(0, 24, 0),
                new Position(48, 24, 0)), 24, true);
        route.startRoute(scene);
        assertEquals(0, route.sample(now).velocity().getY());
        assertEquals(1, route.path().getRoutePoints(1).getTime());
        assertEquals(2, route.path().getRoutePoints(2).getTime());
        assertEquals(12, route.sample(now + 800).position().getY());
        assertEquals(24, route.sample(now + 2300).position().getX());
        assertFalse(route.sample(now + 3299).done());
        assertTrue(route.sample(now + 3300).done());
        assertEquals(48, route.sample(now + 4000).position().getX());
    }

    @Test
    void ringChainPassesThroughEveryAnchorAndResumesAtTheEnteredRing() {
        var group = SceneGroup.of(133402161);
        group.gadgets = new HashMap<>();
        for (int id : List.of(161001, 161006, 161007, 161008, 161002)) {
            var g = new SceneGadget();
            g.group = group;
            g.config_id = id;
            g.pos = new Position(group.gadgets.size() * 10, 0, 0);
            g.gadget_id = id == 161001 ? 70330487 : id == 161002 ? 70330527 : 70330671;
            group.gadgets.put(id, g);
        }
        group.gadgets.get(161007).pos.setX(4);
        var inlet = group.gadgets.get(161001);
        var path = FontaineCurrents.path(inlet, new Position());
        assertEquals(10, path.get(7).getX());
        assertEquals(4, path.get(15).getX());
        assertEquals(30, path.get(23).getX());
        assertEquals(40, path.getLast().getX());
        inlet = group.gadgets.get(161007);
        var resumed = FontaineCurrents.path(inlet, new Position());
        assertEquals(30, resumed.get(7).getX());
        assertEquals(40, resumed.getLast().getX());
        group.gadgets.remove(161008);
        assertTrue(FontaineCurrents.path(inlet, new Position()).isEmpty());
    }

    @Test
    void curvedPassageUsesTheOpeningBetweenOutletEffects() {
        var group = SceneGroup.of(133403172);
        group.gadgets = new HashMap<>();
        for (int x : List.of(-6, 6)) {
            var outlet = new SceneGadget();
            outlet.gadget_id = 70330527;
            outlet.pos = new Position(x, 60, 80);
            outlet.rot = new Position(270, 0, 0);
            group.gadgets.put(x, outlet);
        }
        var inlet = new SceneGadget();
        inlet.gadget_id = 70330487;
        inlet.pos = new Position();
        inlet.rot = new Position(0, 180, 0);
        inlet.group = group;
        var path = FontaineCurrents.path(inlet, new Position());
        assertTrue(path.getFirst().getZ() > path.getFirst().getY());
        assertEquals(0, path.getLast().computeDistance(new Position(0, 60, 80)), .001);
        assertTrue(path.get(path.size() - 2).getZ() > 79);
    }

    @Test
    void naviaCarriesRiderAndVesselBothWaysAndReleasesOnJump() {
        var data = GameData.getGadgetDataMap();
        var oldTop = data.put(70360001, JsonUtils.decode("{id:70360001,type:'Worktop'}", GadgetData.class));
        var oldShip = data.put(707111116, JsonUtils.decode("{id:707111116,type:'CurveMoveGadget'}", GadgetData.class));
        try {
            player.setScene(scene);
            scene.getPlayers().add(player);
            player.getTeamManager().setEntity(new EntityTeam(player));
            var avatar = new EntityAvatar(scene, new Avatar() {
                @Override public int getAvatarId() { return 10000015; }
                @Override public AvatarData getAvatarData() {
                    return JsonUtils.decode("{id:10000015,name:'Test'}", AvatarData.class);
                }
                @Override public AvatarSkillDepotData getSkillDepot() { return new AvatarSkillDepotData(); }
                @Override public IntSet getTalentIdList() { return IntSet.of(); }
                @Override public TestPlayers.TestPlayer getPlayer() { return player; }
            });
            player.getTeamManager().getActiveTeam().add(avatar);
            scene.getEntities().put(avatar.getId(), avatar);
            world.transferResult = true;
            player.getPosition().set(Aquabus.stop(2));
            for (int trip = 0; trip < 3; trip++) {
                int stop = 2 + trip % 2;
                now += 2000;
                travel.tick(scene);
                var prompt = gadget(70360001);
                assertFalse(travel.board(player, prompt, 3));
                assertTrue(travel.board(player, prompt, 7));
                assertFalse(travel.board(player, prompt, 7));
                var boat = gadget(707111116);
                assertTrue(boat.getPlatformInfo().getIsStarted());
                assertEquals(33, boat.getPlatformInfo().getRoute().getRoutePointsCount());
                now += 5300;
                travel.tick(scene);
                assertEquals(50, player.getPosition().computeDistance(Aquabus.stop(stop)), .1);
                assertEquals(0, player.getPosition().computeDistance(boat.getPosition()), .01);
                assertTrue(travel.controls(avatar, player, MotionState.MotionState_MOTION_STANDBY));
                if (trip == 2) {
                    assertFalse(travel.controls(avatar, player, MotionState.MotionState_MOTION_JUMP));
                    assertNull(scene.getEntityById(boat.getId()));
                    break;
                }
                now += 80000;
                travel.tick(scene);
                assertEquals(0, player.getPosition().computeDistance(Aquabus.stop(stop ^ 1)), .01);
                assertNull(scene.getEntityById(boat.getId()));
                assertFalse(travel.controls(avatar, player, MotionState.MotionState_MOTION_STANDBY));
            }
            assertTrue(world.transfers.isEmpty());
        } finally {
            if (oldTop == null) data.remove(70360001); else data.put(70360001, oldTop);
            if (oldShip == null) data.remove(707111116); else data.put(707111116, oldShip);
        }
    }

    private EntityGadget gadget(int id) {
        return scene.getEntities().values().stream().filter(e -> e instanceof EntityGadget g && g.getGadgetId() == id)
                .map(EntityGadget.class::cast).findFirst().orElseThrow();
    }
}
