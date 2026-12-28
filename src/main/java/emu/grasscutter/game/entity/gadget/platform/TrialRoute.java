package emu.grasscutter.game.entity.gadget.platform;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.config.Configuration;
import emu.grasscutter.game.entity.EntityGadget;
import emu.grasscutter.game.world.Position;
import emu.grasscutter.net.proto.PlatformInfoOuterClass.PlatformInfo;
import emu.grasscutter.net.proto.RouteOuterClass.Route;
import emu.grasscutter.net.proto.RoutePointOuterClass.RoutePoint;
import emu.grasscutter.scripts.constants.EventType;
import emu.grasscutter.scripts.data.ScriptArgs;
import emu.grasscutter.server.packet.send.PacketPlatformChangeRouteNotify;
import emu.grasscutter.utils.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** One Lua-requested leg of a moving light or a particle trial platform. */
public final class TrialRoute extends PointArrayRoute {
    private record Point(int pointId, Position position, Position rotation, float velocity,
                         boolean isReachEvent, float arriveRange) {}
    private record Points(int pointArrayId, List<Point> platformPointList) {}
    private static final Map<Integer, Map<Integer, Map<Integer, Point>>> scenes = new ConcurrentHashMap<>();
    private final Route path;
    private final Position start;
    private Position current;

    private static Map<Integer, Map<Integer, Point>> load(int sceneId) {
        var arrays = new HashMap<Integer, Map<Integer, Point>>();
        try {
            var file = FileUtils.getScriptPath("Scene/%d/scene%d_point_array.json".formatted(sceneId, sceneId));
            for (var array : JsonUtils.loadToClass(file, Points[].class)) {
                var points = new HashMap<Integer, Point>();
                for (var point : array.platformPointList) points.put(point.pointId, point);
                arrays.put(array.pointArrayId, points);
            }
        } catch (Exception e) {
            Grasscutter.getLogger().error("Could not load time trial routes for scene {}", sceneId, e);
        }
        return arrays;
    }

    private TrialRoute(EntityGadget gadget, int array, List<Point> points) {
        super(gadget.getRotation().clone(), false, false, array);
        start = current = gadget.getPosition().clone();
        var route = Route.newBuilder();
        route.addRoutePoints(RoutePoint.newBuilder().setPosition(start.toProto())
                .setRotation(getStartRot().toProto()));
        var from = start;
        for (var point : points) {
            float seconds = (float) (from.computeDistance(point.position) / Math.max(1f, point.velocity));
            route.addRoutePoints(RoutePoint.newBuilder().setPosition(point.position.toProto())
                    .setRotation(point.rotation.toProto()).setTime(Math.max(0.05f, seconds))
                    .setArriveRange(point.arriveRange).setHasReachEvent(point.isReachEvent));
            from = point.position;
        }
        path = route.build();
    }

    public static int move(EntityGadget gadget, int array, int[] ids) {
        var scene = gadget.getScene();
        var points = scenes.computeIfAbsent(scene.getId(), TrialRoute::load).get(array);
        if (points == null || ids == null || ids.length == 0) return 1;
        var leg = new ArrayList<Point>();
        for (int id : ids) {
            var p = points.get(id);
            if (p == null) return 1;
            // This group references another area's array. Follow its own eleven grapple points.
            if (gadget.getGroupId() == 133314136 && array == 330300003) {
                int[] anchors = {136003,136004,136005,136006,136010,136011,136012,136017,136018,136019,136020};
                if (id < 1 || id > anchors.length) return 1;
                var anchor = gadget.getMetaGadget().group.gadgets.get(anchors[id - 1]);
                if (anchor == null) return 1;
                p = new Point(id, anchor.pos, p.rotation, p.velocity, p.isReachEvent, p.arriveRange);
            }
            leg.add(p);
        }
        return travel(gadget, array, leg);
    }

    // Array 340100001 is missing. Its two ride controls are mounted at equal deck height.
    public static Position liftStop(emu.grasscutter.scripts.data.SceneGadget lift, int point) {
        if (lift.group == null || lift.group.id != 133401005 || lift.config_id != 5001
                || (point != 1 && point != 2)) return null;
        var top = lift.group.gadgets.get(5004);
        var bottom = lift.group.gadgets.get(5005);
        if (top == null || bottom == null || top.pos == null || bottom.pos == null) return null;
        var position = lift.pos.clone();
        if (point == 1) position.setY(position.getY() + top.pos.getY() - bottom.pos.getY());
        return position;
    }

    public static int lift(EntityGadget gadget, int point) {
        var stop = liftStop(gadget.getMetaGadget(), point);
        if (stop == null) return 1;
        return travel(gadget, 340100001,
                List.of(new Point(point, stop, gadget.getRotation().clone(), 6f, true, 0.2f)));
    }

    public static void flight(EntityGadget ship, List<Position> path) {
        var points = new ArrayList<Point>();
        for (var position : path) {
            points.add(new Point(points.size() + 1, position, ship.getRotation().clone(), 9f, false, .2f));
        }
        travel(ship, 0, points);
    }

    private static int travel(EntityGadget gadget, int array, List<Point> leg) {
        var scene = gadget.getScene();
        synchronized (gadget) {
            var route = new TrialRoute(gadget, array, leg);
            gadget.setRouteConfig(route);
            route.startRoute(scene);
            scene.broadcastPacket(new PacketPlatformChangeRouteNotify(gadget));
            double ms = 300;
            int index = 0;
            for (var point : leg) {
                ms += route.path.getRoutePoints(++index).getTime() * 1000;
                int ticks = (int) Math.ceil(ms / Math.max(1, Configuration.GAME_INFO.tickRateMs));
                boolean last = index == leg.size();
                scene.getScheduler().scheduleDelayedTask(() -> route.arrive(gadget, point, last), ticks);
            }
        }
        return 0;
    }

    private void arrive(EntityGadget gadget, Point point, boolean last) {
        var scene = gadget.getScene();
        synchronized (gadget) {
            if (gadget.getRouteConfig() != this || !isStarted()
                    || scene.getEntities().get(gadget.getId()) != gadget) return;
            current = point.position;
            gadget.getPosition().set(current);
            setCurrentPoint(point.pointId);
            if (last) {
                stopRoute(scene);
                if (gadget.getGadgetId() == 70330490 && getPointArrayId() == 0)
                    emu.grasscutter.game.world.FontaineTravel.arrived(gadget);
                scene.broadcastPacket(new PacketPlatformChangeRouteNotify(gadget));
            }
            // The Oasis scripts slice their routes at each worktop. Reach flags in the
            // point arrays refer to other points, and their Lua triggers filter on source.
            if (emu.grasscutter.scripts.SumeruScripts.oasis(gadget.getGroupId())) {
                if (last) scene.getScriptManager().callEvent(
                        new ScriptArgs(gadget.getGroupId(), EventType.EVENT_PLATFORM_ARRIVAL,
                                gadget.getConfigId(), getPointArrayId()).setParam3(point.pointId)
                                .setEventSource(gadget.getConfigId()).setSourceEntityId(gadget.getId()));
                return;
            }
            // Several Inazuma arrays omit the reach flag on a scripted stopping point.
            // Only the last point of each requested leg can advance the Seelie.
            boolean seelie = gadget.getGadgetId() == 70350292;
            boolean arrival = gadget.getGroupId() == 133314136 || gadget.getGroupId() == 133401005;
            if (seelie ? last : point.isReachEvent) scene.getScriptManager().callEvent(
                    new ScriptArgs(gadget.getGroupId(), arrival
                            ? EventType.EVENT_PLATFORM_ARRIVAL : EventType.EVENT_PLATFORM_REACH_POINT,
                            gadget.getConfigId(), getPointArrayId())
                            .setParam3(point.pointId).setSourceEntityId(gadget.getId()));
        }
    }

    @Override
    public PlatformInfo.Builder toProto() {
        var info = super.toProto().setPointId(getCurrentPoint());
        if (isStarted()) return info.setStartPos(start.toProto()).setRoute(path);
        return info.setStartPos(current.toProto()).setRoute(Route.newBuilder()
                .addRoutePoints(RoutePoint.newBuilder().setPosition(current.toProto())));
    }
}
