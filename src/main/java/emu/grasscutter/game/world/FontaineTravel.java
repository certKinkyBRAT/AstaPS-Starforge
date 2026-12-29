package emu.grasscutter.game.world;

import static emu.grasscutter.game.world.FontaineExploration.active;
import static emu.grasscutter.scripts.constants.ScriptGadgetState.*;

import emu.grasscutter.game.entity.*;
import emu.grasscutter.game.entity.gadget.GadgetWorktop;
import emu.grasscutter.game.entity.gadget.platform.FontaineRoute;
import emu.grasscutter.game.entity.gadget.platform.TrialRoute;
import emu.grasscutter.game.player.*;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.AvatarFollowRouteNotifyOuterClass.AvatarFollowRouteNotify;
import emu.grasscutter.net.proto.EntityMoveInfoOuterClass.EntityMoveInfo;
import emu.grasscutter.net.proto.MotionInfoOuterClass.MotionInfo;
import emu.grasscutter.net.proto.MotionStateOuterClass.MotionState;
import emu.grasscutter.scripts.data.*;
import emu.grasscutter.server.packet.send.PacketPlatformChangeRouteNotify;
import emu.grasscutter.server.packet.send.PacketSceneEntityMoveNotify;
import java.util.*;

/** Transport fallbacks for the scene 3 export without client spline IDs. */
public final class FontaineTravel {
    private static final int USE = 7;
    private final Aquabus bus = new Aquabus();
    private final Map<EntityAvatar, Ride> rides = new HashMap<>();
    private final Map<EntityAvatar, Integer> cooldown = new WeakHashMap<>();

    private record Ride(FontaineRoute route, EntityGadget vessel, Position lastPosition, boolean lane) {
        boolean diving() { return vessel == null && !lane; }
    }

    public synchronized boolean board(Player player, EntityGadget prompt, int option) {
        var scene = prompt.getScene();
        if (option != USE || player.getScene() != scene || scene.getId() != 3
                || scene.getEntityById(prompt.getId()) != prompt || scene.getFontaineTravel() != this)
            return false;
        int stop = bus.boardingStop(player, prompt);
        if (stop < 0) return false;
        var avatar = player.getTeamManager().getCurrentAvatarEntity();
        if (avatar == null || !avatar.isAlive() || rides.containsKey(avatar)
                || scene.getEntityById(avatar.getId()) != avatar) return false;
        var points = Aquabus.path(scene, stop);
        if (points.isEmpty()) return false;
        // Start at the boarding player's feet to avoid snapping to the prompt.
        points.set(0, avatar.getPosition().clone());
        return vehicle(avatar, points, Aquabus.model(stop));
    }

    synchronized boolean vehicle(EntityAvatar avatar, List<Position> points, int model) {
        var scene = avatar.getScene();
        if (!avatar.isAlive() || rides.containsKey(avatar) || scene.getEntityById(avatar.getId()) != avatar
                || points.size() < 2) return false;
        var route = new FontaineRoute(points, 10, false);
        var vessel = new EntityGadget(scene, model, avatar.getPosition().clone(),
                route.getStartRot().clone());
        vessel.setRouteConfig(route);
        route.startRoute(scene);
        scene.addEntity(vessel);
        scene.broadcastPacket(new PacketPlatformChangeRouteNotify(vessel));
        start(avatar, route, vessel);
        return true;
    }

    static boolean entrance(int id) {
        return id == 70330487 || id == 70291444 || id == 70330671 || id == 70330672;
    }

    public synchronized boolean enter(EntityGadget inlet, Player player) {
        if (player == null || !active(inlet) || !entrance(inlet.getGadgetId())
                || inlet.getScene() != player.getScene() || !DiveAbilityHelper.isAttached(player)
                || player.getPosition().computeDistance(inlet.getPosition()) > 3) return false;
        var avatar = player.getTeamManager().getCurrentAvatarEntity();
        if (avatar == null || !avatar.isAlive() || FontaineCombat.shielded(avatar)) return false;
        int now = inlet.getScene().getSceneTime();
        if (rides.containsKey(avatar) || now - cooldown.getOrDefault(avatar, now) < 0) return true;
        var points = FontaineCurrents.path(inlet.getMetaGadget(), avatar.getRotation());
        if (points.isEmpty()) return false;
        points.addFirst(avatar.getPosition().clone());
        var route = new FontaineRoute(points, 24, true);
        route.startRoute(inlet.getScene());
        start(avatar, route, null);
        return true;
    }

    private void start(EntityAvatar avatar, FontaineRoute route, EntityGadget vessel) {
        start(avatar, route, vessel, false);
    }

    synchronized boolean moonlane(EntityAvatar avatar, List<Position> points) {
        if (rides.containsKey(avatar) || points.size() < 2 || !avatar.isAlive()
                || avatar.getScene().getEntityById(avatar.getId()) != avatar) return false;
        var route = new FontaineRoute(points, 22, false);
        route.startRoute(avatar.getScene());
        start(avatar, route, null, true);
        return true;
    }

    private void start(EntityAvatar avatar, FontaineRoute route, EntityGadget vessel, boolean lane) {
        rides.put(avatar, new Ride(route, vessel, avatar.getPosition().clone(), lane));
        var packet = new BasePacket(PacketOpcodes.AvatarFollowRouteNotify);
        packet.setData(AvatarFollowRouteNotify.newBuilder().setEntityId(avatar.getId())
                .setStartSceneTimeMs(route.getStartSceneTime()).setRoute(route.path()));
        avatar.getScene().broadcastPacket(packet);
    }

    public synchronized boolean controls(GameEntity entity) {
        if (entity instanceof EntityGadget vessel)
            return vessel.getRouteConfig() instanceof FontaineRoute && vessel.getRouteConfig().isStarted();
        return entity instanceof EntityAvatar avatar && rides.containsKey(avatar);
    }

    // The server owns motion during the ride. Allow a deliberate jump/dash to dismount.
    public synchronized boolean controls(GameEntity entity, Player sender, MotionState motion) {
        if (!(entity instanceof EntityAvatar avatar)) return controls(entity);
        var ride = rides.get(avatar);
        if (ride == null) return false;
        if (sender != avatar.getPlayer() || motion != (ride.diving() ? MotionState.MotionState_MOTION_DIVE_DASH
                : MotionState.MotionState_MOTION_JUMP)) return true;
        finish(avatar.getScene(), avatar, ride, true);
        return false;
    }

    private void finish(Scene scene, EntityAvatar avatar, Ride ride, boolean cancelled) {
        rides.remove(avatar);
        ride.route.stopRoute(scene);
        if (ride.diving()) cooldown.put(avatar, scene.getSceneTime() + 1500);
        if (ride.vessel != null && scene.getEntityById(ride.vessel.getId()) == ride.vessel)
            scene.removeEntity(ride.vessel);
        if (!cancelled || avatar.getPlayer().getScene() != scene || !avatar.isAlive()
                || scene.getEntityById(avatar.getId()) != avatar) return;
        var state = ride.diving() && DiveAbilityHelper.isAttached(avatar.getPlayer())
                ? MotionState.MotionState_MOTION_DIVE_IDLE : MotionState.MotionState_MOTION_STANDBY;
        move(scene, avatar, scene.getSceneTime(), new FontaineRoute.Sample(avatar.getPosition(),
                avatar.getRotation(), new Position(), true), state, null);
    }

    synchronized void tick(Scene scene) {
        int now = scene.getSceneTime();
        bus.stations(scene, now);
        if (rides.isEmpty()) return;
        for (var avatar : List.copyOf(rides.keySet())) {
            var ride = rides.get(avatar);
            if (ride == null) continue;
            var player = avatar.getPlayer();
            if (player.getScene() != scene || !avatar.isAlive()
                    || player.getTeamManager().getCurrentAvatarEntity() != avatar
                    || scene.getEntityById(avatar.getId()) != avatar
                    || avatar.getPosition().computeDistance(ride.lastPosition) > 12
                    || (ride.diving() && (!DiveAbilityHelper.isAttached(player) || FontaineCombat.shielded(avatar)))
                    || (ride.vessel != null && scene.getEntityById(ride.vessel.getId()) != ride.vessel)) {
                finish(scene, avatar, ride, true);
                continue;
            }
            var sample = ride.route.sample(now);
            ride.lastPosition.set(sample.position());
            MotionState state;
            if (ride.diving()) {
                state = sample.done() ? MotionState.MotionState_MOTION_DIVE_IDLE
                        : MotionState.MotionState_MOTION_OCEAN_CURRENT;
            } else {
                if (ride.vessel != null)
                    move(scene, ride.vessel, now, sample, MotionState.MotionState_MOTION_STANDBY, null);
                state = sample.done() ? MotionState.MotionState_MOTION_STANDBY
                        : MotionState.MotionState_MOTION_FOLLOW_ROUTE;
            }
            move(scene, avatar, now, sample, state, sample.done() ? null : ride.vessel);
            if (sample.done()) finish(scene, avatar, ride, false);
        }
    }

    static void move(Scene scene, GameEntity entity, int now, FontaineRoute.Sample sample,
            MotionState state, EntityGadget vessel) {
        entity.getPosition().set(sample.position());
        entity.getRotation().set(sample.rotation());
        entity.setMotionState(state);
        var motion = MotionInfo.newBuilder().setPos(sample.position().toProto()).setRot(sample.rotation().toProto())
                .setSpeed(sample.velocity().toProto()).setState(state).setSceneTime(now);
        if (vessel != null) motion.setRefId(vessel.getId()).setRefPos(new Position().toProto());
        scene.broadcastPacket(new PacketSceneEntityMoveNotify(EntityMoveInfo.newBuilder()
                .setEntityId(entity.getId()).setSceneTime(now).setReliableSeq(entity.getLastMoveReliableSeq())
                .setMotionInfo(motion).build()));
    }

    // Travel and pickup cooldowns are transient. Never respawn a stopped ship as in-flight.
    public static boolean atDock(SceneGadget g) {
        if (g.group == null || (g.gadget_id != 70330490 && g.gadget_id != 70330511)) return false;
        return switch (g.group.id) {
            case 133401619, 133401639, 133402562, 133403250, 133403427, 133403428, 133403468,
                    133403469, 133403561, 133403617 -> true;
            default -> false;
        };
    }

    private static final Map<Integer, Position> LOWER_DOCKS = Map.of(
            133403250, new Position(2920.239f, 474.294f, 4720.806f),
            133403469, new Position(2952.394f, 545.985f, 5157.405f),
            133403468, new Position(2640.399f, 456.226f, 4666.929f));
    private final Set<EntityGadget> flights = java.util.concurrent.ConcurrentHashMap.newKeySet();

    // 561/427 and 617/250 are coincident placements, including heading modulo 360.
    // Load the version with dock controls once, even when both grid entries are visible.
    void includeAircraft(Scene scene, Set<Integer> visible) {
        if (visible.remove(133403561)) visible.add(133403427);
        if (visible.remove(133403617)) visible.add(133403250);
        // Some call switches are farther from the registered group origin than the vision range.
        for (var player : scene.getPlayers()) {
            for (var dock : LOWER_DOCKS.entrySet()) {
                if (player.getPosition().computeDistance(dock.getValue()) < 90) {
                    visible.add(dock.getKey());
                    if (dock.getKey() == 133403468) visible.add(133403428);
                }
            }
        }
        if (visible.contains(133403428)) visible.add(133403468);
        flights.removeIf(ship -> scene.getEntityById(ship.getId()) != ship);
        for (var ship : flights) visible.add(ship.getGroupId());
    }

    static void prepareAircraft(SceneGroup group) {
        if (group.id != 133403427 && group.id != 133403561) return;
        var ship = group.gadgets.get((group.id % 1000) * 1000 + 1);
        if (ship == null || ship.gadget_id != 70330490 || group.gadgets.size() != 1) return;
        // The isolated launch has no power block within pickup range.
        var seed = new SceneGadget();
        seed.group = group;
        seed.config_id = ship.config_id + 8;
        seed.gadget_id = 70330511;
        seed.level = 1;
        seed.state = FontaineCombat.PNEUMA;
        seed.pos = ship.pos.clone().addX(-3).addY(-2);
        seed.rot = new Position();
        group.gadgets.put(seed.config_id, seed);
        var suite = group.suites.getFirst();
        suite.gadgets = new ArrayList<>(suite.gadgets);
        suite.gadgets.add(seed.config_id);
        suite.sceneGadgets.add(seed);
    }

    private static boolean skyStop(int group) {
        return group == 133401619 || group == 133401639 || group == 133403427 || group == 133403561;
    }

    static Position otherStop(EntityGadget ship) {
        var group = ship.getMetaGadget().group;
        // These launch sites have a sky oculus, but no second docking platform.
        // Finish below the collectible without granting it, then bring the ship home.
        if (group.id == 133401619) return new Position(3770.713f, 563.093f, 4999.773f);
        if (group.id == 133401639) return new Position(3971.727f, 555.330f, 4268.099f);
        if (group.id == 133403427 || group.id == 133403561)
            return new Position(2471.816f, 624.360f, 4077.685f);
        // The unpaired upper ship and the ground controls in 428 face along the same axis.
        if (group.id == 133403468) return LOWER_DOCKS.get(133403468).clone();
        if (group.id == 133403617) return LOWER_DOCKS.get(133403250).clone();
        int anchor = switch (group.id) {
            case 133403250, 133403469 -> 70330511;
            case 133402562 -> 70291493;
            default -> 0;
        };
        if (anchor == 0) return null;
        return group.gadgets.values().stream().filter(g -> g.gadget_id == anchor)
                .min(Comparator.comparingDouble(g -> g.pos.computeDistance(ship.getMetaGadget().pos)))
                .map(g -> g.pos.clone().setY(g.pos.getY() + (anchor == 70330511 ? 3 : 1)))
                .orElse(null);
    }

    static boolean fly(EntityGadget ship, boolean recall) {
        if (ship.getGadgetId() != 70330490 || !active(ship)) return false;
        synchronized (ship) {
            if (ship.getRouteConfig() != null && ship.getRouteConfig().isStarted()) return false;
            var start = ship.getMetaGadget().pos;
            var other = otherStop(ship);
            if (other == null) return false;
            boolean atStart = ship.getPosition().computeDistance(start) < 1;
            boolean lowerAtStart = other.getY() > start.getY();
            if (recall && lowerAtStart == atStart) return false;
            var end = atStart ? other : start;
            var takeoff = ship.getPosition().clone();
            // Climb before crossing a cliff. Descend only on approach to the lower stop.
            float clearance = Math.max(start.getY(), other.getY()) + 4;
            var path = List.of(takeoff.setY(clearance), end.clone().setY(clearance), end.clone());
            ship.updateState(GearStart);
            ship.getScene().getFontaineTravel().flights.add(ship);
            TrialRoute.flight(ship, path);
            return true;
        }
    }

    public static void arrived(EntityGadget ship) {
        var origin = ship.getMetaGadget();
        boolean home = ship.getPosition().computeDistance(origin.pos) < 1;
        int state = ship.getGroupId() == 133403617 ? Default : origin.state;
        ship.updateState(state == Default && !home ? FontaineCombat.OUSIA : state);
        if (home || !skyStop(ship.getGroupId())) {
            ship.getScene().getFontaineTravel().flights.remove(ship);
            return;
        }
        var route = ship.getRouteConfig();
        int delay = 12000 / Math.max(1, emu.grasscutter.config.Configuration.GAME_INFO.tickRateMs);
        ship.getScene().getScheduler().scheduleDelayedTask(() -> {
            if (ship.getRouteConfig() == route) fly(ship, true);
        }, delay);
    }

    public static void installCallSwitch(EntityGadget g) {
        if (!(g.getContent() instanceof GadgetWorktop top) || g.getGadgetId() != 70360286
                || !Set.of(133403250, 133403428, 133403469, 133402562, 133401619).contains(g.getGroupId())) return;
        top.getWorktopOptions().add(USE);
        top.setOnSelectWorktopOptionEvent((ignored, option) -> {
            if (option != USE || !active(g)) return false;
            if (g.getGroupId() == 133403428 && g.getScene().getEntityByConfigId(
                    468001, 133403468) instanceof EntityGadget ship) fly(ship, true);
            for (var meta : g.getMetaGadget().group.gadgets.values()) {
                if (meta.gadget_id == 70330490 && g.getScene().getEntityByConfigId(
                        meta.config_id, g.getGroupId()) instanceof EntityGadget ship) fly(ship, true);
            }
            return false;
        });
    }

}
