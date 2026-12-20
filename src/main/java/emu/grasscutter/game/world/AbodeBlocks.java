package emu.grasscutter.game.world;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.config.Configuration;
import emu.grasscutter.game.entity.EntityGadget;
import emu.grasscutter.game.entity.gadget.platform.PointArrayRoute;
import emu.grasscutter.net.proto.PlatformInfoOuterClass.PlatformInfo;
import emu.grasscutter.net.proto.RouteOuterClass.Route;
import emu.grasscutter.net.proto.RoutePointOuterClass.RoutePoint;
import emu.grasscutter.server.packet.send.PacketPlatformChangeRouteNotify;
import emu.grasscutter.utils.FileUtils;
import emu.grasscutter.utils.JsonUtils;
import java.util.*;

/** The 7.3 BoxPusher module is empty. Use group 220121004's point_map and authored positions. */
final class AbodeBlocks extends PointArrayRoute {
    private record Point(int pointId, Position position, float velocity) {}
    private record Points(int pointArrayId, List<Point> platformPointList) {}

    // Rows run toward -X, columns toward -Z. Zero is a wall or the edge of the board.
    private static final int[][] GRID = {
        {0, 0, 0, 1, 2, 3, 4, 0},
        {0, 0, 0, 0, 5, 6, 7, 8},
        {0, 9, 10, 0, 11, 0, 0, 0},
        {0, 0, 12, 0, 13, 0, 0, 0},
        {0, 0, 14, 0, 15, 0, 0, 0}
    };
    private static final class Board {
        static final Map<Integer, Point> POINTS = readPoints();
        private static Map<Integer, Point> readPoints() {
            try {
                var path = FileUtils.getScriptPath("Scene/20121/scene20121_point_array.json");
                for (var a : JsonUtils.loadToClass(path, Points[].class)) {
                    if (a.pointArrayId != 1) continue;
                    var cells = new HashMap<Integer, Point>();
                    for (var p : a.platformPointList) cells.put(p.pointId, p);
                    return cells;
                }
            } catch (Exception ex) {
                Grasscutter.getLogger().error("Cannot load Sea Gazer block positions", ex);
            }
            return Map.of();
        }
    }

    private final Point from, to;
    private final float duration;

    private AbodeBlocks(EntityGadget g, Point from, Point to) {
        super(g.getRotation().clone(), false, false, 1);
        this.from = from;
        this.to = to;
        duration = (float) from.position.computeDistance(to.position) / Math.max(1f, to.velocity);
        setCurrentPoint(from.pointId);
        startRoute(g.getScene());
    }

    static boolean isBlock(EntityGadget g) {
        return g.getGroupId() == 220121004 && g.getGadgetId() == 70290241
                && switch (g.getConfigId()) {
                    case 4005, 4006, 4008, 4009 -> true;
                    default -> false;
                };
    }

    static int destination(int point, float dx, float dz) {
        if (point <= 0 || Math.max(Math.abs(dx), Math.abs(dz)) < 0.1f) return 0;
        for (int row = 0; row < GRID.length; row++) {
            for (int col = 0; col < GRID[row].length; col++) {
                if (GRID[row][col] != point) continue;
                if (Math.abs(dx) > Math.abs(dz)) row += dx > 0 ? 1 : -1;
                else col += dz > 0 ? 1 : -1;
                return row < 0 || row >= GRID.length || col < 0 || col >= GRID[row].length
                        ? 0 : GRID[row][col];
            }
        }
        return 0;
    }

    static void push(EntityGadget g, Position player) {
        var scene = g.getScene();
        synchronized (scene) {
            var pos = g.getPosition();
            if (pos.computeDistance(player) > 6 || g.getRouteConfig() instanceof AbodeBlocks r && r.isStarted())
                return;
            for (var cell : Board.POINTS.values()) {
                if (cell.position.computeDistance(pos) > 1) continue;
                var target = Board.POINTS.get(destination(cell.pointId,
                        player.getX() - pos.getX(), player.getZ() - pos.getZ()));
                if (target == null) return;
                for (var e : scene.getEntities().values()) {
                    if (!(e instanceof EntityGadget other) || other == g || !isBlock(other)) continue;
                    if (other.getPosition().computeDistance(target.position) < 1
                            || other.getRouteConfig() instanceof AbodeBlocks move
                                    && move.to.pointId == target.pointId) return;
                }
                var route = new AbodeBlocks(g, cell, target);
                g.setRouteConfig(route);
                scene.broadcastPacket(new PacketPlatformChangeRouteNotify(g));
                int ticks = (int) Math.ceil((route.duration * 1000 + 300) / Math.max(1, Configuration.GAME_INFO.tickRateMs));
                scene.getScheduler().scheduleDelayedTask(() -> route.arrive(g), Math.max(1, ticks));
                return;
            }
        }
    }

    private void arrive(EntityGadget g) {
        var scene = g.getScene();
        synchronized (scene) {
            if (g.getRouteConfig() != this || scene.getEntityById(g.getId()) != g) return;
            stopRoute(scene);
            setCurrentPoint(to.pointId);
            g.getPosition().set(to.position);
            scene.broadcastPacket(new PacketPlatformChangeRouteNotify(g));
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

    private RoutePoint.Builder point(Point p, float time) {
        return RoutePoint.newBuilder().setPosition(p.position.toProto())
                .setRotation(getStartRot().toProto()).setTime(time).setArriveRange(2);
    }
}
