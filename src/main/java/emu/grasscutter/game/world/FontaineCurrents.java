package emu.grasscutter.game.world;

import emu.grasscutter.scripts.data.SceneGadget;
import java.util.*;

/** Directed courses. A boost encountered partway through a course starts at that leg. */
final class FontaineCurrents {
    private static final Map<Integer, List<Integer>> CHAINS = Map.of(
            133401009, List.of(9004, 9006, 9008, 9009, 9003),
            133402161, List.of(161001, 161006, 161007, 161008),
            133402191, List.of(191006, 191007),
            133405053, List.of(53001, 53002, 53005, 53008, 53010, 53011));

    static List<Position> path(SceneGadget meta, Position heading) {
        var points = new ArrayList<Position>();
        points.add(meta.pos.clone());
        var chain = CHAINS.get(meta.group.id);
        if (chain != null) {
            int index = chain.indexOf(meta.config_id);
            if (index < 0) return List.of();
            for (int i = index + 1; i < chain.size(); i++) {
                var next = meta.group.gadgets.get(chain.get(i));
                if (next == null || next.gadget_id != 70330671) return List.of();
                points.add(next.pos.clone());
            }
        }
        // Multiple outlet effects mark the perimeter of one opening.
        var outlets = meta.group.gadgets.values().stream().filter(g -> g.gadget_id == 70330527).toList();
        if (!outlets.isEmpty()) {
            var center = new Position();
            for (var outlet : outlets) center.add(outlet.pos);
            center.multiply(1f / outlets.size());
            if (points.size() == 1) return passage(meta, center, outlets.getFirst());
            points.add(center);
        } else {
            // Cross-group outlets and inferred exits for inlets whose spline is absent.
            switch (meta.group.id) {
                case 133401009 -> points.add(new Position(3823.488f, 399.757f, 4164.456f)); // 64001
                case 133401107 -> points.add(meta.pos.clone().setY(-126)); // elevator shaft
                case 133401252 -> points.add(new Position(4011, 440, 4701));
                case 133403008 -> {
                    points.add(new Position(2747, 303, 4776));
                    points.add(new Position(2674, 332, 4809)); // fish school
                }
                case 133403189 -> points.add(new Position(2742.634f, 218.895f, 4986.589f)); // 150001
                case 133404408 -> {
                    points.add(meta.pos.clone().setY(220));
                    points.add(new Position(2632, 256, 3628));
                }
                case 133405090 -> points.add(new Position(1231, 81, 4043));
                case 133402851 -> {
                    var ring = new Position(3496.813f, 437.096f, 3358.370f);
                    points.add(ring);
                    points.add(ring.clone().add(ring.clone().subtract(meta.pos)));
                }
                case 133405053 -> {
                    var last = meta.group.gadgets.get(53011);
                    points.add(last.pos.clone().add(direction(last.rot).multiply(24)));
                }
                default -> {
                    if (points.size() == 1 && (meta.gadget_id == 70330671 || meta.gadget_id == 70330672))
                        points.add(impulse(meta, heading));
                }
            }
        }
        return smooth(points);
    }

    private static Position direction(Position rotation) {
        double yaw = Math.toRadians(rotation.getY()), pitch = Math.toRadians(rotation.getX());
        return new Position((float) (Math.sin(yaw) * Math.cos(pitch)), (float) -Math.sin(pitch),
                (float) (Math.cos(yaw) * Math.cos(pitch)));
    }

    private static Position impulse(SceneGadget ring, Position heading) {
        var axis = direction(ring.rot);
        double facing = Math.toRadians(heading.getY());
        boolean reverse = Math.abs(axis.getY()) < .95
                && axis.getX() * Math.sin(facing) + axis.getZ() * Math.cos(facing) < 0;
        return ring.pos.clone().add(axis.multiply(reverse ? -24 : 24));
    }

    // The normals on entrance and outlet effects can face either end of the tube.
    private static Position along(Position rotation, Position delta, float length) {
        var axis = direction(rotation);
        float dot = axis.getX() * delta.getX() + axis.getY() * delta.getY() + axis.getZ() * delta.getZ();
        return axis.multiply(dot < 0 ? -length : length);
    }

    private static List<Position> passage(SceneGadget inlet, Position end, SceneGadget outlet) {
        var a = inlet.pos;
        var delta = end.clone().subtract(a);
        float length = (float) Math.min(45, a.computeDistance(end) / 3);
        var b = a.clone().add(along(inlet.rot, delta, length));
        var c = end.clone().subtract(along(outlet.rot, delta, length));
        var path = new ArrayList<Position>();
        for (int i = 1; i <= 24; i++) {
            float t = i / 24f, u = 1 - t;
            path.add(a.clone().multiply(u * u * u).add(b.clone().multiply(3 * t * u * u))
                    .add(c.clone().multiply(3 * t * t * u)).add(end.clone().multiply(t * t * t)));
        }
        return path;
    }

    // Interpolate through each ring. Limit tangents on short legs next to long ones.
    static List<Position> smooth(List<Position> points) {
        var path = new ArrayList<Position>();
        for (int i = 1; i < points.size(); i++) {
            var a = points.get(i - 1);
            var b = points.get(i);
            if (points.size() > 2) {
                double length = a.computeDistance(b);
                var ab = tangent(points.get(Math.max(0, i - 2)), b, length);
                var bc = tangent(a, points.get(Math.min(points.size() - 1, i + 1)), length);
                for (int j = 1; j < 8; j++) {
                    float t = j / 8f, u = 1 - t;
                    path.add(a.clone().multiply((1 + 2 * t) * u * u)
                            .add(b.clone().multiply((1 + 2 * u) * t * t))
                            .add(ab.clone().multiply(t * u * u)).subtract(bc.clone().multiply(t * t * u)));
                }
            }
            path.add(b.clone());
        }
        return path;
    }

    private static Position tangent(Position a, Position b, double length) {
        return b.clone().subtract(a).multiply((float) Math.min(1, length / Math.max(.01, a.computeDistance(b))));
    }
}
