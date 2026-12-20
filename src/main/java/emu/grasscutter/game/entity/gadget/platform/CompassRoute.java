package emu.grasscutter.game.entity.gadget.platform;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.config.Configuration;
import emu.grasscutter.game.entity.EntityGadget;
import emu.grasscutter.game.world.*;
import emu.grasscutter.net.proto.PlatformInfoOuterClass.PlatformInfo;
import emu.grasscutter.net.proto.RouteOuterClass.Route;
import emu.grasscutter.net.proto.RoutePointOuterClass.RoutePoint;
import emu.grasscutter.scripts.constants.EventType;
import emu.grasscutter.scripts.data.ScriptArgs;
import emu.grasscutter.server.packet.send.PacketPlatformChangeRouteNotify;
import emu.grasscutter.utils.*;
import java.util.*;

/** One movement of either pointer in a Fantastic Compass room. */
public final class CompassRoute extends PointArrayRoute {
    private record Point(int pointId, Position position, Position rotation, boolean isReachEvent,
                         float rotSpeed, float arriveRange) {}
    private record Points(int pointArrayId, List<Point> platformPointList) {}

    private static final Map<Integer, Map<Integer, Point>> POINTS = loadPoints();
    private final Point from;
    private final Point to;
    private final float duration;

    private static Map<Integer, Map<Integer, Point>> loadPoints() {
        var result = new HashMap<Integer, Map<Integer, Point>>();
        try {
            var path = FileUtils.getScriptPath("Scene/20129/scene20129_point_array.json");
            for (var array : JsonUtils.loadToClass(path, Points[].class)) {
                var points = new HashMap<Integer, Point>();
                for (var p : array.platformPointList) points.put(p.pointId, p);
                result.put(array.pointArrayId, points);
            }
        } catch (Exception e) {
            Grasscutter.getLogger().error("Could not load Fantastic Compass points", e);
        }
        return result;
    }

    private CompassRoute(Scene scene, int array, Point from, Point to) {
        super(from.rotation.clone(), false, false, array);
        this.from = from;
        this.to = to;
        float angle = Math.abs(to.rotation.getZ() - from.rotation.getZ()) % 360;
        duration = Math.min(angle, 360 - angle) / Math.max(1f, to.rotSpeed);
        setCurrentPoint(from.pointId);
        if (from != to) startRoute(scene);
    }

    public static int move(Scene scene, int group, int config, int array, int[] ids) {
        var points = POINTS.get(array);
        if (scene.getId() != 20129 || group < 220129016 || group > 220129019
                || points == null || ids == null || ids.length < 1 || ids.length > 2
                || !(scene.getEntityByConfigId(config, group) instanceof EntityGadget gadget)) return 1;
        var from = points.get(ids[0]);
        var to = points.get(ids[ids.length - 1]);
        if (from == null || to == null) return 1;
        synchronized (gadget) {
            var route = new CompassRoute(scene, array, from, to);
            gadget.setRouteConfig(route);
            scene.broadcastPacket(new PacketPlatformChangeRouteNotify(gadget));
            int ticks = ids.length == 1 ? 1 : Math.max(1, (int) Math.ceil(
                    (route.duration * 1000 + 300) / Math.max(1, Configuration.GAME_INFO.tickRateMs)));
            scene.getScheduler().scheduleDelayedTask(() -> route.arrive(gadget), ticks);
        }
        return 0;
    }

    private void arrive(EntityGadget gadget) {
        var scene = gadget.getScene();
        synchronized (gadget) {
            // Another turn or a room reload invalidates this callback.
            if (gadget.getRouteConfig() != this || scene.getEntities().get(gadget.getId()) != gadget) return;
            stopRoute(scene);
            setCurrentPoint(to.pointId);
            setStartRot(to.rotation.clone());
            gadget.getRotation().set(to.rotation);
            scene.broadcastPacket(new PacketPlatformChangeRouteNotify(gadget));
            if (to.isReachEvent) {
                scene.getScriptManager().callEvent(new ScriptArgs(gadget.getGroupId(),
                        EventType.EVENT_PLATFORM_REACH_POINT, gadget.getConfigId(), getPointArrayId())
                        .setParam3(to.pointId).setSourceEntityId(gadget.getId()));
            }
        }
    }

    @Override
    public PlatformInfo.Builder toProto() {
        var route = Route.newBuilder();
        if (isStarted()) route.addRoutePoints(point(from, 0));
        route.addRoutePoints(point(to, isStarted() ? duration : 0));
        return super.toProto().setRoute(route).setPointId(getCurrentPoint())
                .setStartPos((isStarted() ? from : to).position.toProto());
    }

    private static RoutePoint.Builder point(Point p, float seconds) {
        return RoutePoint.newBuilder().setPosition(p.position.toProto()).setRotation(p.rotation.toProto())
                .setTime(seconds).setArriveRange(p.arriveRange).setHasReachEvent(p.isReachEvent);
    }
}
