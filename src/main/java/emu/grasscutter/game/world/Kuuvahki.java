package emu.grasscutter.game.world;

import static emu.grasscutter.game.world.NodKraiExploration.*;
import static emu.grasscutter.scripts.constants.ScriptGadgetState.*;

import emu.grasscutter.game.entity.*;
import emu.grasscutter.game.entity.gadget.platform.FontaineRoute;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.net.proto.MotionStateOuterClass.MotionState;
import emu.grasscutter.scripts.data.*;
import java.util.*;

/** Solo host controls. Only completed objectives persist, never a temporary charge or ride. */
final class Kuuvahki {
    private static final int LANE = 70294066, ENTRANCE = 70294053, JUMP = 73045226, SPIRIT = 73045151;
    private static final int BULB = 73070031, CRYSTAL = 70294052;
    private int pole, spiritUntil, light, lastTick, lastRideEnd;
    private boolean riding;
    private final Map<EntityGadget, Integer> contacts = new WeakHashMap<>();

    static boolean module(int id) {
        return id >= 73060001 && id <= 73060044;
    }

    static boolean source(int id) {
        return switch (id) {
            case RED, BLUE, CRYSTAL, 70294067, 70294068, SPIRIT, JUMP, LANE, ENTRANCE,
                    70950223, 70950225, BULB, 73070009, 73070030, 73070033, 73070011 -> true;
            default -> false;
        };
    }

    static boolean ranged(int id) {
        return switch (id) {
            case 73045085, 73124014, 73070063, 73070014, 73070001, 73070024,
                    73070007, 73070016, 73070088, 73074051, 73070010 -> true;
            default -> false;
        };
    }

    static boolean magnetic(int id) {
        return module(id) || switch (id) {
            case 70331578, 73045045, 73045113, 73045211, 73045076, 70294063,
                    70220226, 73045051, 73045146, 73045052, 73045007, 73045070,
                    73045071, 73058017, 73073047, 73045089, 73045126 -> true;
            default -> false;
        };
    }

    static boolean mirror(int id) {
        return switch (id) {
            case 73045101, 73045102, 73045116, 73045117, 73045148, 73045140,
                    73045160, 73045172, 73045173, 73045017 -> true;
            default -> false;
        };
    }

    static boolean needsLight(int id) {
        return ranged(id) && id != 73045085 && id != 73124014;
    }

    // Some placement exports omit all recharge points. Put a reusable source near the first target.
    static void supply(SceneGroup group) {
        var targets = group.nodTargets.stream().sorted().map(group.gadgets::get).toList();
        for (int source : new int[] {RED, BLUE, BULB}) {
            var first = targets.stream().filter(t -> source == BULB ? needsLight(t.gadget_id)
                    : magnetic(t.gadget_id) || mirror(t.gadget_id)).findFirst().orElse(null);
            if (first == null || first.pos == null) continue;
            int config = 989000 + source % 100;
            if (group.gadgets.containsKey(config) || group.suites.getFirst().sceneGadgets.stream()
                    .anyMatch(g -> g.gadget_id == source && g.pos.computeDistance(first.pos) < 25)) continue;
            NatlanExploration.add(group, config, source, first.pos.clone().addX(source == BLUE ? -3 : 3));
        }
    }

    void activate(Player p, EntityGadget g) {
        int id = g.getGadgetId(), now = g.getScene().getSceneTime();
        switch (id) {
            case RED, BLUE, CRYSTAL, 70294067, 70294068 -> {
                pole = id == BLUE || id == 70294068 ? -1 : 1;
                p.dropMessage(pole > 0 ? "Red Kuuvahki" : "Blue Kuuvahki");
            }
            case SPIRIT, JUMP, LANE, ENTRANCE, 70950223, 70950225 -> {
                if (id == 70950223) pole = 1;
                if (id == 70950225) pole = -1;
                if (pole == 0) pole = -1;
                spiritUntil = now + 30000;
                if (id == LANE || id == ENTRANCE || id == JUMP || id == SPIRIT) ride(p, g);
                else p.dropMessage("Kuuhenki active for 30 seconds.");
            }
            default -> {
                light = 3;
                p.dropMessage("Light charged. Strike a lamp, flower or corruption.");
            }
        }
    }

    private void ride(Player p, EntityGadget g) {
        var avatar = p.getTeamManager().getCurrentAvatarEntity();
        if (avatar == null) return;
        var start = p.getPosition().clone();
        var path = new ArrayList<Position>();
        path.add(start);
        if (g.getGadgetId() == LANE || g.getGadgetId() == ENTRANCE) {
            // Only link surveyed nodes in the same group. Face the desired direction at forks.
            double yaw = Math.toRadians(p.getRotation().getY());
            var next = g.getMetaGadget().group.suites.getFirst().sceneGadgets.stream()
                    .filter(a -> a.gadget_id == LANE && a.config_id != g.getConfigId()
                            && a.pos.computeDistance(start) <= 90 && a.pos.computeDistance(start) > 3)
                    .min(Comparator.comparingDouble(a -> {
                        var d = a.pos.clone().subtract(start);
                        return a.pos.computeDistance(start) - .8 * (d.getX() * Math.sin(yaw) + d.getZ() * Math.cos(yaw));
                    })).orElse(null);
            // A single node (or stacked nodes) has no exported spline. Release in midair.
            var end = next != null ? next.pos.clone().addY(1)
                    : start.clone().addX((float) Math.sin(yaw) * 22)
                            .addZ((float) Math.cos(yaw) * 22).addY(3);
            path.add(start.clone().add(end).multiply(.5f).addY(4));
            path.add(end);
        } else {
            // Approximate an upward launch with a short arc, then return control in mid-air.
            float h = g.getGadgetId() == JUMP ? 14 : 7;
            double yaw = Math.toRadians(p.getRotation().getY());
            for (int i = 1; i <= 5; i++) {
                float t = i / 5f;
                path.add(start.clone().addX((float) Math.sin(yaw) * t * 5)
                        .addZ((float) Math.cos(yaw) * t * 5).addY(h * t * (2 - t)));
            }
        }
        g.getScene().getFontaineTravel().moonlane(avatar, path);
    }

    // Provide a short, cancellable ride towards the part the player faces.
    void boardRobot(Player p, EntityGadget controller) {
        var avatar = p.getTeamManager().getCurrentAvatarEntity();
        if (avatar == null || !emu.grasscutter.data.GameData.getGadgetDataMap().containsKey(73045091)) return;
        var start = p.getPosition().clone();
        double yaw = Math.toRadians(p.getRotation().getY());
        var endpoint = controller.getMetaGadget().group.suites.getFirst().sceneGadgets.stream()
                .filter(g -> g.gadget_id == 73045070 || g.gadget_id == 73045071 || g.gadget_id == 73045089)
                .map(g -> g.pos).filter(pos -> pos.computeDistance(start) > 4 && pos.computeDistance(start) < 60)
                .max(Comparator.comparingDouble(pos -> (pos.getX() - start.getX()) * Math.sin(yaw)
                        + (pos.getZ() - start.getZ()) * Math.cos(yaw))).orElse(null);
        if (endpoint == null) return;
        controller.getScene().getFontaineTravel().vehicle(avatar,
                List.of(start, endpoint.clone().addY(1), start.clone()), 73045091);
    }

    static Position shift(Position object, Position player, int charge, int face) {
        var delta = object.clone().subtract(player);
        delta.setY(0);
        double length = Math.hypot(delta.getX(), delta.getZ());
        if (length < .01 || charge == 0) return object.clone();
        float step = charge == face ? 2 : -(float) Math.min(2, length);
        return object.clone().add(delta.multiply(step / (float) length));
    }

    static int face(int config) { return config % 2 == 0 ? 1 : -1; }

    private static void move(EntityGadget g, Position pos, Position rotation) {
        FontaineTravel.move(g.getScene(), g, g.getScene().getSceneTime(),
                new FontaineRoute.Sample(pos, rotation, new Position(), true),
                MotionState.MotionState_MOTION_STANDBY, null);
    }

    boolean resolve(Player p, EntityGadget g, SceneGroupInstance state) {
        int id = g.getGadgetId();
        var group = state.getLuaGroup();
        var vars = state.getCachedVariables();
        if ((id == 73045014 || id == 73045119) && group.nodTargets.stream()
                .anyMatch(c -> c != g.getConfigId() && !vars.containsKey(key(c)))) {
            p.dropMessage("Assemble the robot parts before starting the controller.");
            return false;
        }
        if (id == 73045001 && group.nodTargets.stream().anyMatch(c ->
                mirror(group.gadgets.get(c).gadget_id) && !vars.containsKey(key(c)))) {
            p.dropMessage("Align the mirrors before activating the statue.");
            return false;
        }
        if (needsLight(id)) {
            if (light == 0) {
                p.dropMessage("Collect light from a bulb, flower or ram first.");
                return false;
            }
            light--;
            if (id == 73070024) move(g, g.getPosition().clone(), new Position(0, p.getRotation().getY(), 0));
        }
        if (!magnetic(id) && !mirror(id)) return true;
        boolean mole = id == 73045051 || id == 73045146 || id == 73045052;
        int face = face(g.getConfigId());
        int required = mole ? 1 : -face;
        if (pole != required) {
            if (pole != 0 && module(id))
                move(g, shift(g.getMetaGadget().pos, p.getPosition(), pole, face), g.getRotation().clone());
            p.dropMessage(mole ? "Feed the mole red Kuuvahki." :
                    required > 0 ? "Use red Kuuvahki here." : "Use blue Kuuvahki here.");
            return false;
        }
        if (module(id) || id == 73045113 || id == 73045211 || id == 73045089)
            move(g, shift(g.getPosition(), p.getPosition(), pole, face), g.getRotation().clone());
        if (mirror(id)) move(g, g.getPosition().clone(), g.getRotation().clone().addY(pole * 90));
        if (mole) pole = 0;
        return true;
    }

    // Particle crossings, moving targets and source prefabs without client F prompts.
    void tick(Scene scene) {
        synchronized (scene.getNodKrai()) {
            int now = scene.getSceneTime();
            if (now - lastTick < 200) return;
            lastTick = now;
            var p = scene.getHost();
            if (p == null || p.getScene() != scene || p.getTeamManager() == null) return;
            var avatar = p.getTeamManager().getCurrentAvatarEntity();
            if (avatar == null || !avatar.isAlive()) return;
            NodKraiAbilities.refresh(p);
            if (p.getPosition().getZ() < 8000) {
                pole = spiritUntil = light = 0;
                contacts.clear();
                return;
            }
            boolean moving = scene.getFontaineTravel().controls(avatar);
            if (!moving && riding) lastRideEnd = now;
            riding = moving;
            for (var entity : scene.getEntities().values()) {
                if (!(entity instanceof EntityGadget g) || !placed(g) || !usable(g)) continue;
                int id = g.getGadgetId();
                boolean contact = id == 70294064 || id == 70294048 || id == 70950221 || id == 70950222
                        || id == LANE || id == BULB || id == 73070011 || id == 73070009
                        || id == 73070030 || id == 73070033;
                if (!contact || !near(p, g, 3)) {
                    contacts.remove(g);
                    continue;
                }
                if (contacts.putIfAbsent(g, now) != null) continue;
                // Mark arrivals as visited so the destination cannot immediately send us back.
                if (id == LANE && (moving || lastRideEnd > 0 && now - lastRideEnd < 800)) continue;
                if (id == LANE && now >= spiritUntil) {
                    if (!g.getMetaGadget().group.nodTargets.contains(g.getConfigId())) continue;
                    spiritUntil = now + 30000;
                }
                scene.getNodKrai().use(p, g);
            }
        }
    }
}
