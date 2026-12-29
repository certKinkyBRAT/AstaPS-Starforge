package emu.grasscutter.game.world;

import emu.grasscutter.game.entity.EntityGadget;
import emu.grasscutter.game.entity.gadget.platform.TrialRoute;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.scripts.constants.ScriptGadgetState;
import java.util.List;

/** The export has the destinations but omits the dig, cage and hot-pot scripts. */
enum WindrestSeelie {
    // Sampled bends on LevelDesign routes 300900032, 300900034 and 300900036.
    DIG(133009341, 341012, 133009143, 1, new Position(2898, 232, -646),
            new Position(2893, 240, -662), new Position(2877, 242, -705), new Position(2860, 235, -732)),
    CAGE(133009342, 342019, 133009353, 2, new Position(2995, 252, -712),
            new Position(2991, 253, -731), new Position(2982, 245, -746), new Position(2957, 233, -762),
            new Position(2926, 231, -776)),
    POT(133009352, 0, 133009128, 4, new Position(3019, 220, -943),
            new Position(3011, 217, -953), new Position(2986, 219, -931), new Position(2963, 224, -864),
            new Position(2933, 230, -825), new Position(2917, 231, -813));

    static final int MASK = 910679;
    private final int group, control, guards, bit;
    private final Position origin;
    private final List<Position> path;

    WindrestSeelie(int group, int control, int guards, int bit, Position origin, Position... path) {
        this.group = group;
        this.control = control;
        this.guards = guards;
        this.bit = bit;
        this.origin = origin;
        this.path = List.of(path);
    }

    static boolean drained(Player host) {
        return (host.getQuestGlobalVariables().getOrDefault(MASK, 0) & 7) == 7;
    }

    private boolean returned(Player host) {
        return (host.getQuestGlobalVariables().getOrDefault(MASK, 0) & bit) != 0;
    }

    static boolean control(int id, int config) {
        return id == DIG.group && config == DIG.control || id == CAGE.group && config == CAGE.control;
    }

    static boolean setup(EntityGadget g, Player host) {
        for (var route : values()) {
            if (route.group != g.getGroupId()) continue;
            if (route.returned(host)) {
                if (g.getGadgetId() == 70710010 || g.getGadgetId() == 70710007) return false;
                if (g.getGadgetId() == 70710006 || g.getConfigId() == route.control)
                    g.setState(ScriptGadgetState.GearStart);
            } else if (g.getGadgetId() == 70710010) g.getPosition().set(route.origin);
        }
        return true;
    }

    static void prepare(emu.grasscutter.scripts.data.SceneGroup group) {
        if (group.id == DIG.group && !group.gadgets.containsKey(341002))
            WindrestPeak.add(group, 341002, 70710010, DIG.origin.clone());
    }

    static boolean start(Scene scene, SceneGroupInstance instance) {
        for (var route : values()) if (route.group == instance.getGroupId()) return route.launch(scene);
        return false;
    }

    private boolean launch(Scene scene) {
        var scripts = scene.getScriptManager();
        var host = scene.getHost();
        var camp = scripts.getGroupInstanceById(guards);
        if (camp == null || !camp.isCampChestsUnlocked()) {
            if (control != 0) host.dropMessage("Defeat the nearby guards to release the Seelie.");
            return false;
        }
        int base = group % 1000 * 1000;
        if (returned(host) || !(scene.getEntityByConfigId(base + 2, group) instanceof EntityGadget spirit)
                || spirit.getRouteConfig() != null && spirit.getRouteConfig().isStarted()) return false;
        if (control != 0 && scene.getEntityByConfigId(control, group) instanceof EntityGadget gate)
            WindrestPeak.retireControl(gate);
        var court = spirit.getMetaGadget().group.gadgets.get(base + 3);
        if (court == null) return false;
        var points = new java.util.ArrayList<>(path);
        points.add(court.pos.clone());
        TrialRoute.flight(spirit, points);
        host.dropMessage("Follow the Seelie to its court.");
        return true;
    }

    static void tick(Scene scene) {
        var host = scene.getHost();
        if (host == null || host.getPosition() == null) return;
        var pos = host.getPosition();
        if (pos.getX() < 2750 || pos.getX() > 3100 || pos.getZ() < -1010 || pos.getZ() > -600) return;
        for (var route : values()) {
            int base = route.group % 1000 * 1000;
            if (route.returned(host) || !(scene.getEntityByConfigId(base + 2, route.group)
                    instanceof EntityGadget spirit) || spirit.getMetaGadget() == null
                    || !spirit.getMetaGadget().group.windrest) continue;
            if (route == POT && pos.computeDistance(route.origin) < 6 && spirit.getRouteConfig() == null)
                route.launch(scene);
            if (spirit.getRouteConfig() == null || spirit.getRouteConfig().isStarted()) continue;
            var court = spirit.getMetaGadget().group.gadgets.get(base + 3);
            if (court == null || pos.computeDistance(court.pos) > 6
                    || spirit.getPosition().computeDistance(court.pos) > 2) continue;
            host.getQuestGlobalVariables().merge(MASK, route.bit, (a, b) -> a | b);
            host.save();
            scene.removeEntity(spirit);
            if (scene.getEntityByConfigId(base + 1, route.group) instanceof EntityGadget lamp)
                lamp.updateState(ScriptGadgetState.GearStart);
            if (!drained(host)) continue;
            host.dropMessage("The water has receded. Defeat the two guardians below.");
            var cave = scene.getScriptManager().getGroupInstanceById(WindrestPeak.CAVE);
            if (cave != null && cave.getLuaGroup().windrest) {
                var water = scene.getEntityByConfigId(146001, WindrestPeak.CAVE);
                if (water != null) scene.removeEntity(water);
                scene.getScriptManager().addGroupSuite(cave, cave.getLuaGroup().suites.getFirst());
            }
        }
    }
}
