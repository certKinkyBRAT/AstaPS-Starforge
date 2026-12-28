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

/** One sliding wall movement in the Masakatsu rescue domain. */
public final class PoliceStationWall extends PointArrayRoute {
    private record Point(int pointId, Position position, Position rotation, float time,
                         boolean isReachEvent, float arriveRange) {}
    private record Points(int pointArrayId, List<Point> platformPointList) {}
    private static final Map<Integer, Map<Integer, Point>> ARRAYS = loadPoints();
    private final Position origin;
    private final Point destination;

    private static Map<Integer, Map<Integer, Point>> loadPoints() {
        try {
            var path = FileUtils.getScriptPath("Scene/20111/scene20111_point_array.json");
            var arrays = new HashMap<Integer, Map<Integer, Point>>();
            for (var array : JsonUtils.loadToClass(path, Points[].class)) {
                var points = new HashMap<Integer, Point>();
                for (var point : array.platformPointList) points.put(point.pointId, point);
                arrays.put(array.pointArrayId, points);
            }
            return arrays;
        } catch (Exception e) {
            Grasscutter.getLogger().error("Cannot read Inazuma Police Station wall routes", e);
            return Map.of();
        }
    }

    private PoliceStationWall(EntityGadget wall, int array, Point destination) {
        super(wall.getRotation().clone(), false, false, array);
        this.origin = wall.getPosition().clone();
        this.destination = destination;
        startRoute(wall.getScene());
    }

    public static int move(Scene scene, int group, int config, int array, int[] ids) {
        if (scene.getId() != 20111 || ids == null || ids.length != 1
                || !(scene.getEntityByConfigId(config, group) instanceof EntityGadget wall)
                || wall.getGadgetId() != 70350293) return 1;
        if (!(group == 220111004 && config == 4011 && array == 2)
                && !(group == 220111008 && config >= 8003 && config <= 8006 && array == 1)) return 1;
        var point = ARRAYS.getOrDefault(array, Map.of()).get(ids[0]);
        if (point == null || point.position == null || point.rotation == null || point.time <= 0) return 1;
        synchronized (wall) {
            var run = new PoliceStationWall(wall, array, point);
            wall.setRouteConfig(run);
            scene.broadcastPacket(new PacketPlatformChangeRouteNotify(wall));
            int ticks = (int) Math.ceil((point.time * 1000 + 300) / Math.max(1, Configuration.GAME_INFO.tickRateMs));
            scene.getScheduler().scheduleDelayedTask(() -> run.arrive(wall), ticks);
        }
        return 0;
    }

    private void arrive(EntityGadget wall) {
        var scene = wall.getScene();
        synchronized (wall) {
            if (wall.getRouteConfig() != this || scene.getEntities().get(wall.getId()) != wall) return;
            stopRoute(scene);
            wall.getPosition().set(destination.position);
            wall.getRotation().set(destination.rotation);
            setStartRot(destination.rotation.clone());
            setCurrentPoint(destination.pointId);
            scene.broadcastPacket(new PacketPlatformChangeRouteNotify(wall));
            if (destination.isReachEvent)
                scene.getScriptManager().callEvent(new ScriptArgs(wall.getGroupId(),
                        EventType.EVENT_PLATFORM_REACH_POINT, wall.getConfigId(), getPointArrayId())
                        .setParam3(destination.pointId).setSourceEntityId(wall.getId())
                        .setEventSource(wall.getConfigId()));
        }
    }

    @Override
    public PlatformInfo.Builder toProto() {
        var route = Route.newBuilder();
        if (isStarted()) route.addRoutePoints(RoutePoint.newBuilder()
                .setPosition(origin.toProto()).setRotation(getStartRot().toProto()));
        route.addRoutePoints(RoutePoint.newBuilder()
                .setPosition(destination.position.toProto()).setRotation(destination.rotation.toProto())
                .setTime(isStarted() ? destination.time : 0).setArriveRange(destination.arriveRange)
                .setHasReachEvent(destination.isReachEvent));
        return super.toProto().setRoute(route).setPointId(getCurrentPoint())
                .setStartPos((isStarted() ? origin : destination.position).toProto());
    }
}
