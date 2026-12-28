package emu.grasscutter.game.world;

import static emu.grasscutter.game.world.FontaineExploration.active;
import static emu.grasscutter.scripts.constants.ScriptGadgetState.*;

import emu.grasscutter.game.entity.*;
import emu.grasscutter.game.entity.gadget.GadgetWorktop;
import emu.grasscutter.game.entity.gadget.platform.TrialRoute;
import emu.grasscutter.game.player.*;
import emu.grasscutter.net.proto.EntityMoveInfoOuterClass.EntityMoveInfo;
import emu.grasscutter.net.proto.MotionInfoOuterClass.MotionInfo;
import emu.grasscutter.net.proto.MotionStateOuterClass.MotionState;
import emu.grasscutter.server.packet.send.PacketSceneEntityMoveNotify;
import java.util.*;

/** Transport fallbacks for the scene 3 export without client spline IDs. */
public final class FontaineTravel {
    private static final int USE = 7;
    // Quest locations 400414/400415 and 400506/400507, in outbound/return pairs.
    private static final List<Position> STOPS = List.of(
            new Position(1713.533f, 483.292f, 4979.088f),
            new Position(3231.220f, 483.676f, 4261.957f),
            new Position(3545.622f, 495.261f, 4548.838f),
            new Position(3793.502f, 491.209f, 3800.054f));
    private final EntityGadget[] operators = new EntityGadget[STOPS.size()];
    private final Map<Player, Integer> boarded = new WeakHashMap<>();
    private final Map<EntityAvatar, Current> currents = new WeakHashMap<>();
    private final Map<EntityAvatar, Integer> cooldown = new WeakHashMap<>();
    private int nextScan;

    static Position destination(int stop) {
        return STOPS.get(stop ^ 1).clone();
    }

    private void stations(Scene scene) {
        if (!emu.grasscutter.data.GameData.getGadgetDataMap().containsKey(70360001)) return;
        for (int i = 0; i < operators.length; i++) {
            Position stop = STOPS.get(i);
            boolean nearby = scene.getPlayers().stream()
                    .anyMatch(p -> p.getPosition().computeDistance(stop) < 75);
            var op = operators[i];
            if (op != null && scene.getEntityById(op.getId()) != op) operators[i] = op = null;
            if (!nearby && op != null) {
                operators[i] = null;
                scene.removeEntity(op);
            } else if (nearby && op == null) {
                var prompt = new EntityGadget(scene, 70360001, stop.clone(), new Position());
                var top = new GadgetWorktop(prompt);
                top.getWorktopOptions().add(USE);
                prompt.replaceContent(top);
                operators[i] = prompt;
                scene.addEntity(prompt);
            }
        }
    }

    // Use the selecting player, never the host by default. Do not fake plot completion.
    public boolean board(Player player, EntityGadget g, int option) {
        var scene = g.getScene();
        int stop = -1;
        synchronized (this) {
            for (int i = 0; i < operators.length; i++) if (operators[i] == g) stop = i;
            if (stop < 0 || option != USE || player.getScene() != scene || scene.getId() != 3
                    || scene.getEntityById(g.getId()) != g || scene.getFontaineTravel() != this
                    || player.getPosition().computeDistance(STOPS.get(stop)) > 5) return false;
            var avatar = player.getTeamManager().getCurrentAvatarEntity();
            int now = scene.getSceneTime();
            if (avatar == null || !avatar.isAlive() || now - boarded.getOrDefault(player, now) < 0)
                return false;
            boarded.put(player, now + 3000);
        }
        return scene.getWorld().transferPlayerToScene(player, 3, destination(stop));
    }

    // Two ships were exported at their upper stop. Their matching seed and call switch
    // are at the lower dock. Use the sky walkway for the third arrival.
    static Position otherStop(EntityGadget ship) {
        var group = ship.getMetaGadget().group;
        // These two launch sites have a sky oculus, but no second docking platform.
        // Finish below the collectible without granting it, then bring the ship home.
        if (group.id == 133401619) return new Position(3770.713f, 563.093f, 4999.773f);
        if (group.id == 133401639) return new Position(3971.727f, 555.330f, 4268.099f);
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
            TrialRoute.flight(ship, path);
            return true;
        }
    }

    public static void arrived(EntityGadget ship) {
        var origin = ship.getMetaGadget();
        boolean home = ship.getPosition().computeDistance(origin.pos) < 1;
        ship.updateState(origin.state == Default && !home ? FontaineCombat.OUSIA : origin.state);
        if (home || (ship.getGroupId() != 133401619 && ship.getGroupId() != 133401639)) return;
        var route = ship.getRouteConfig();
        int delay = 12000 / Math.max(1, emu.grasscutter.config.Configuration.GAME_INFO.tickRateMs);
        ship.getScene().getScheduler().scheduleDelayedTask(() -> {
            if (ship.getRouteConfig() == route) fly(ship, true);
        }, delay);
    }

    public static void installCallSwitch(EntityGadget g) {
        if (!(g.getContent() instanceof GadgetWorktop top) || g.getGadgetId() != 70360286
                || !Set.of(133403250, 133403469, 133402562, 133401619).contains(g.getGroupId())) return;
        top.getWorktopOptions().add(USE);
        top.setOnSelectWorktopOptionEvent((ignored, option) -> {
            if (option != USE || !active(g)) return false;
            for (var meta : g.getMetaGadget().group.gadgets.values()) {
                if (meta.gadget_id == 70330490 && g.getScene().getEntityByConfigId(
                        meta.config_id, g.getGroupId()) instanceof EntityGadget ship) fly(ship, true);
            }
            return false;
        });
    }

    static boolean entrance(int id) {
        return id == 70330487 || id == 70291444 || id == 70330671 || id == 70330672;
    }

    static List<Position> path(EntityGadget inlet, Position heading) {
        var stops = new ArrayList<Position>();
        var meta = inlet.getMetaGadget();
        if (inlet.getGadgetId() == 70330487) {
            var group = meta.group.gadgets.values();
            var boosts = group.stream().filter(g -> g.gadget_id == 70330671)
                    .sorted(Comparator.comparingDouble(g -> g.pos.computeDistance(meta.pos))).toList();
            for (var boost : boosts) stops.add(boost.pos.clone());
            var last = stops.isEmpty() ? meta.pos : stops.getLast();
            group.stream().filter(g -> g.gadget_id == 70330527)
                    .min(Comparator.comparingDouble(g -> g.pos.computeDistance(last)))
                    .ifPresent(g -> stops.add(g.pos.clone()));
        }
        // A free-standing boost has no remote destination. Follow the diver's approach
        // through the ring, including its pitch, for a short impulse.
        if (stops.isEmpty()) {
            double yaw = Math.toRadians(meta.rot.getY()), pitch = Math.toRadians(meta.rot.getX());
            double x = Math.sin(yaw) * Math.cos(pitch), y = -Math.sin(pitch);
            double z = Math.cos(yaw) * Math.cos(pitch);
            double facing = Math.toRadians(heading.getY());
            int speed = Math.abs(y) < .95 && x * Math.sin(facing) + z * Math.cos(facing) < 0 ? -12 : 12;
            stops.add(new Position((float) (meta.pos.getX() + speed * x),
                    (float) (meta.pos.getY() + speed * y), (float) (meta.pos.getZ() + speed * z)));
        }
        return stops;
    }

    private static final class Current {
        final Deque<Position> stops;
        final Position pos;
        int last;
        Current(Position start, List<Position> path, int now) {
            pos = start.clone();
            stops = new ArrayDeque<>(path);
            last = now;
        }

        void advance(int now) {
            float budget = Math.clamp(now - last, 0, 400) * .024f;
            last = now;
            while (!stops.isEmpty() && budget > 0) {
                var end = stops.getFirst();
                double dist = pos.computeDistance(end);
                if (dist <= budget) {
                    pos.set(stops.removeFirst());
                    budget -= (float) dist;
                } else {
                    float f = (float) (budget / dist);
                    pos.set(pos.getX() + f * (end.getX() - pos.getX()),
                            pos.getY() + f * (end.getY() - pos.getY()),
                            pos.getZ() + f * (end.getZ() - pos.getZ()));
                    break;
                }
            }
        }
    }

    public synchronized boolean enter(EntityGadget inlet, Player player) {
        if (player == null || !active(inlet) || !entrance(inlet.getGadgetId())
                || inlet.getScene() != player.getScene() || !DiveAbilityHelper.isAttached(player)
                || player.getPosition().computeDistance(inlet.getPosition()) > 3) return false;
        var avatar = player.getTeamManager().getCurrentAvatarEntity();
        if (avatar == null || !avatar.isAlive() || FontaineCombat.shielded(avatar)) return false;
        int now = inlet.getScene().getSceneTime();
        if (currents.containsKey(avatar) || now - cooldown.getOrDefault(avatar, now) < 0) return true;
        currents.put(avatar, new Current(avatar.getPosition(), path(inlet, avatar.getRotation()), now));
        return true;
    }

    synchronized void tick(Scene scene) {
        int now = scene.getSceneTime();
        if (now - nextScan >= 0) {
            nextScan = now + 1000;
            stations(scene);
        }
        for (var avatar : new ArrayList<>(currents.keySet())) {
            if (avatar == null) continue;
            var ride = currents.get(avatar);
            if (ride == null) continue;
            var player = avatar.getPlayer();
            if (player.getScene() != scene || !avatar.isAlive() || !DiveAbilityHelper.isAttached(player)
                    || player.getTeamManager().getCurrentAvatarEntity() != avatar
                    || scene.getEntityById(avatar.getId()) != avatar
                    || avatar.getPosition().computeDistance(ride.pos) > 12 || FontaineCombat.shielded(avatar)) {
                currents.remove(avatar);
                if (avatar.getMotionState() == MotionState.MotionState_MOTION_OCEAN_CURRENT)
                    avatar.setMotionState(MotionState.MotionState_MOTION_DIVE_IDLE);
                continue;
            }
            ride.advance(now);
            var state = MotionState.MotionState_MOTION_OCEAN_CURRENT;
            if (ride.stops.isEmpty()) {
                state = MotionState.MotionState_MOTION_DIVE_IDLE;
                currents.remove(avatar);
                cooldown.put(avatar, now + 1500);
            }
            avatar.getPosition().set(ride.pos);
            avatar.setMotionState(state);
            var motion = MotionInfo.newBuilder().setPos(ride.pos.toProto())
                    .setRot(avatar.getRotation().toProto()).setState(state);
            scene.broadcastPacket(new PacketSceneEntityMoveNotify(EntityMoveInfo.newBuilder()
                    .setEntityId(avatar.getId()).setSceneTime(now).setReliableSeq(avatar.getLastMoveReliableSeq())
                    .setMotionInfo(motion).build()));
        }
    }
}
