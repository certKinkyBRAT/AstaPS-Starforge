package emu.grasscutter.game.entity.gadget.platform;

import emu.grasscutter.game.world.Position;
import emu.grasscutter.net.proto.PlatformInfoOuterClass.PlatformInfo;
import emu.grasscutter.net.proto.RouteOuterClass.Route;
import emu.grasscutter.net.proto.RoutePointOuterClass.RoutePoint;
import java.util.*;

/** One timeline for the platform, rider notification and server movement. */
public final class FontaineRoute extends PointArrayRoute {
    public record Sample(Position position, Position rotation, Position velocity, boolean done) {}

    private final Route route;
    private final int[] arrival;

    public FontaineRoute(List<Position> points, float speed, boolean dive) {
        super(new Position(), false, false, 0);
        if (points.size() < 2 || speed <= 0) throw new IllegalArgumentException("Empty route");
        var builder = Route.newBuilder();
        arrival = new int[points.size()];
        var rot = new Position();
        for (int i = 0; i < points.size(); i++) {
            var point = points.get(i);
            if (i + 1 < points.size()) {
                var d = points.get(i + 1).clone().subtract(point);
                double horizontal = Math.hypot(d.getX(), d.getZ());
                if (horizontal > .001) rot.setY((float) Math.toDegrees(Math.atan2(d.getX(), d.getZ())));
                if (dive) rot.setX((float) -Math.toDegrees(Math.atan2(d.getY(), horizontal)));
            }
            if (i == 0) setStartRot(rot.clone());
            int ms = i == 0 ? 0 : Math.max(1,
                    (int) Math.round(point.computeDistance(points.get(i - 1)) * 1000 / speed));
            if (i > 0) arrival[i] = arrival[i - 1] + ms;
            builder.addRoutePoints(RoutePoint.newBuilder().setPosition(point.toProto())
                    .setRotation(rot.toProto()).setTime(ms / 1000f));
        }
        route = builder.build();
    }

    public Route path() { return route; }

    public Sample sample(int now) {
        int elapsed = now - getStartSceneTime();
        int last = arrival.length - 1;
        if (elapsed >= arrival[last]) {
            var end = route.getRoutePoints(last);
            return new Sample(new Position(end.getPosition()), new Position(end.getRotation()), new Position(), true);
        }
        int i = 0;
        while (arrival[i + 1] <= elapsed) i++;
        var from = route.getRoutePoints(i);
        var pos = new Position(from.getPosition());
        var delta = new Position(route.getRoutePoints(i + 1).getPosition()).subtract(pos);
        var velocity = delta.multiply(1000f / (arrival[i + 1] - arrival[i]));
        if (elapsed < 0) velocity.multiply(0);
        else pos.add(velocity.clone().multiply((elapsed - arrival[i]) / 1000f));
        return new Sample(pos, new Position(from.getRotation()), velocity, false);
    }

    @Override
    public PlatformInfo.Builder toProto() {
        var info = super.toProto();
        if (isStarted()) return info.setStartPos(route.getRoutePoints(0).getPosition()).setRoute(route);
        var end = route.getRoutePoints(arrival.length - 1);
        return info.setStartPos(end.getPosition()).setRoute(Route.newBuilder().addRoutePoints(end));
    }
}
