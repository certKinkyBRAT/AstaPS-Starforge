package emu.grasscutter.game.world;

import emu.grasscutter.data.GameData;
import emu.grasscutter.game.entity.EntityGadget;
import emu.grasscutter.game.entity.gadget.GadgetWorktop;
import emu.grasscutter.game.player.Player;
import java.util.*;

final class Aquabus {
    // Harbor, Court, Navia departure, Marcotte, and the earlier 400415 boarding point.
    private static final List<Position> STOPS = List.of(
            new Position(1713.533f, 483.292f, 4979.088f),
            new Position(3452.164f, 483.676f, 4459.897f),
            new Position(3545.622f, 495.261f, 4548.838f),
            new Position(3792.550f, 494.797f, 3865.404f),
            new Position(3231.220f, 483.676f, 4261.957f));

    private final EntityGadget[] operators = new EntityGadget[STOPS.size()];
    private int nextScan;

    static Position stop(int i) { return STOPS.get(i).clone(); }
    static int destination(int i) { return i == 4 ? 0 : i ^ 1; }
    static int model(int i) { return i == 2 || i == 3 ? 707111116 : 70330500; }

    void stations(Scene scene, int now) {
        if (now - nextScan < 0) return;
        nextScan = now + 1000;
        if (!GameData.getGadgetDataMap().containsKey(70360001)) return;
        for (int i = 0; i < operators.length; i++) {
            var stop = STOPS.get(i);
            boolean nearby = scene.getPlayers().stream()
                    .anyMatch(p -> p.getPosition().computeDistance(stop) < 75);
            var op = operators[i];
            if (op != null && scene.getEntityById(op.getId()) != op) operators[i] = op = null;
            if (!nearby && op != null) {
                operators[i] = null;
                scene.removeEntity(op);
            } else if (nearby && op == null && GameData.getGadgetDataMap().containsKey(model(i))) {
                var prompt = new EntityGadget(scene, 70360001, stop.clone(), new Position());
                var top = new GadgetWorktop(prompt);
                top.getWorktopOptions().add(7);
                prompt.replaceContent(top);
                operators[i] = prompt;
                scene.addEntity(prompt);
            }
        }
    }

    int boardingStop(Player player, EntityGadget prompt) {
        for (int i = 0; i < operators.length; i++) {
            if (operators[i] == prompt && player.getPosition().computeDistance(STOPS.get(i)) <= 5)
                return i;
        }
        return -1;
    }

    static List<Position> path(Scene scene, int stop) {
        var points = new ArrayList<Position>();
        if (stop == 2 || stop == 3) {
            // Navia has station anchors (400506, 7480007) but no exported vessel route.
            // Leave the Court diagonally and approach the Marcotte pontoon from the north.
            var a = stop(2);
            var b = stop(3);
            for (int i = 0; i <= 32; i++) {
                float t = i / 32f;
                points.add(new Position(
                        a.getX() + (b.getX() - a.getX()) * t * (2 - t),
                        a.getY() + (b.getY() - a.getY()) * t,
                        a.getZ() + (b.getZ() - a.getZ()) * t));
            }
            if (stop == 3) Collections.reverse(points);
        } else {
            // Scene 3 group 133401034 supplies the waterway in Court -> Harbor order.
            var route = scene.getSceneRouteById(340100013);
            if (route == null || route.getPoints() == null || route.getPoints().length < 2)
                return List.of();
            points.add(stop(stop == 4 ? 4 : 1));
            for (var point : route.getPoints()) {
                if (point == null || point.getPos() == null) return List.of();
                // The first export point sits ten metres behind the Court boarding spot.
                if (point == route.getPoints()[0] && point.getPos().computeDistance(STOPS.get(1)) < 15) continue;
                if (stop == 4 && point.getPos().getX() > STOPS.get(4).getX()) continue;
                points.add(point.getPos().clone());
            }
            points.add(stop(0));
            if (stop == 0) Collections.reverse(points);
        }
        return points;
    }
}
