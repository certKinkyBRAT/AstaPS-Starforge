package emu.grasscutter.game.world;

import static emu.grasscutter.scripts.InazumaScripts.defs;
import static emu.grasscutter.scripts.constants.ScriptGadgetState.*;

import emu.grasscutter.game.entity.*;
import emu.grasscutter.net.proto.EntityMoveInfoOuterClass.EntityMoveInfo;
import emu.grasscutter.net.proto.MotionInfoOuterClass.MotionInfo;
import emu.grasscutter.scripts.constants.EventType;
import emu.grasscutter.scripts.data.*;
import emu.grasscutter.server.packet.send.PacketSceneEntityMoveNotify;
import java.util.*;
import org.luaj.vm2.LuaValue;

/** Puzzle state belongs to the host's group instance. The Lua definitions are shared read-only. */
final class InazumaPuzzles {
    private InazumaPuzzles() {}

    static EntityGadget gadget(Scene scene, int group, int config) {
        return scene.getEntityByConfigId(config, group) instanceof EntityGadget g ? g : null;
    }

    static void move(GameEntity entity) {
        var scene = entity.getScene();
        scene.broadcastPacket(new PacketSceneEntityMoveNotify(EntityMoveInfo.newBuilder()
                .setSceneTime(scene.getSceneTime()).setEntityId(entity.getId())
                .setMotionInfo(MotionInfo.newBuilder().setPos(entity.getPosition().toProto())
                        .setRot(entity.getRotation().toProto()).setState(entity.getMotionState())).build()));
    }

    static void signal(Scene scene, SceneGroupInstance instance, String key) {
        var vars = instance.getCachedVariables();
        int old = vars.getOrDefault(key, 0);
        if (old == 1) return;
        vars.put(key, 1);
        scene.getScriptManager().callEvent(new ScriptArgs(instance.getGroupId(),
                EventType.EVENT_VARIABLE_CHANGE, 1, old).setEventSource(key));
    }

    static boolean solved(SceneGroupInstance instance) {
        return instance.getCachedVariables().getOrDefault("successed", 0) == 1;
    }

    static void finish(Scene scene, SceneGroupInstance instance) {
        synchronized (instance) {
            if (solved(instance)) return;
            var group = instance.getLuaGroup();
            signal(scene, instance, "successed");
            int suite = "ChargingPort".equals(group.inazuma) ? 3 : 2;
            // Some puzzles only open a door or signal another group.
            var reward = group.getSuiteByIndex(suite);
            if (reward != null) {
                scene.getScriptManager().addGroupSuite(instance, reward);
                instance.getCachedVariables().put("izReward", suite);
            }
            instance.save();
        }
    }

    static int[] pieces(LuaValue data) {
        return java.util.stream.IntStream.rangeClosed(1, 5)
                .map(i -> data.get("gadget_" + i).optint(0)).filter(i -> i > 0).toArray();
    }

    static boolean turn(int[] values, int index, boolean loop, int[] pieces, LuaValue links) {
        int modulus = links.istable() ? 4 : 3;
        for (int i = 0; i < values.length; i++) {
            int distance = Math.abs(i - index);
            boolean change = i == index;
            if (modulus == 3) change |= distance == 1 || (loop && distance == values.length - 1);
            else for (int j = 1; j <= links.length(); j++) change |= pieces[i] == links.get(j).toint();
            if (change) values[i] = (values[i] + 1) % modulus;
        }
        return Arrays.stream(values).distinct().count() == 1;
    }

    static void cube(Scene scene, SceneGroupInstance instance, EntityGadget target) {
        synchronized (instance) {
            if (solved(instance)) return;
            var group = instance.getLuaGroup();
            var data = defs(group);
            var ids = pieces(data);
            var cubes = new EntityGadget[ids.length];
            int[] values = new int[ids.length];
            int index = -1;
            boolean rotation = group.inazuma.equals("LightSquare");
            var vars = instance.getCachedVariables();
            for (int i = 0; i < ids.length; i++) {
                var part = cubes[i] = gadget(scene, group.id, ids[i]);
                if (part == null) return;
                if (target == part) index = i;
                values[i] = rotation ? vars.getOrDefault("izTurn" + ids[i],
                        data.get("rotation_" + (i + 1)).optint(0) / 90)
                        : Math.clamp(part.getState() - Action01, 0, 2);
            }
            if (index < 0) return;
            LuaValue links = rotation ? data.get("gadget_connect" + (index + 1)) : LuaValue.NIL;
            if (rotation && !links.istable()) return;
            boolean done = turn(values, index, data.get("loop_mode").optint(0) == 1, ids, links);
            for (int i = 0; i < ids.length; i++) {
                var part = cubes[i];
                if (rotation) {
                    vars.put("izTurn" + ids[i], values[i]);
                    part.getRotation().setY(part.getMetaGadget().rot.getY() + 90 * values[i]);
                    move(part);
                    if (done) part.updateState(Action01);
                } else if (part.getState() != Action01 + values[i]) part.updateState(Action01 + values[i]);
            }
            if (done) finish(scene, instance);
        }
    }

    static double bearing(Position from, Position target) {
        return Math.toDegrees(Math.atan2(target.getX() - from.getX(), target.getZ() - from.getZ()));
    }

    static boolean aligned(double a, double b, double tolerance) {
        return Math.abs(Math.IEEEremainder(a - b, 360)) <= tolerance;
    }

    static void probes(Scene scene, SceneGroupInstance instance, List<Position> charges) {
        var data = defs(instance.getLuaGroup());
        int count = 0;
        boolean ready = true, attracted = false;
        for (int i = 1; i <= 5; i++) {
            int handId = data.get("gadget_hand0" + i).optint(0);
            if (handId == 0) continue;
            var hand = gadget(scene, instance.getGroupId(), handId);
            var base = gadget(scene, instance.getGroupId(), data.get("gadget_fundation0" + i).optint(0));
            if (base == null || hand == null || hand.getState() == GearStop) return;
            count++;
            Position center = hand.getPosition();
            var charge = charges.stream().filter(p -> p.computeDistance(center) <= 10)
                    .min(Comparator.comparingDouble(p -> p.computeDistance(center))).orElse(null);
            if (charge != null) {
                attracted = true;
                float angle = (float) bearing(center, charge);
                if (!aligned(angle, hand.getRotation().getY(), 1)) {
                    hand.getRotation().setY(angle);
                    move(hand);
                }
            }
            boolean correct = aligned(hand.getRotation().getY(), base.getRotation().getY(),
                    data.get("minDiscrapancy").optint(15));
            if (base.getState() != (correct ? GearStart : Default))
                base.updateState(correct ? GearStart : Default);
            ready &= correct;
        }
        if (count > 0 && ready && attracted) finish(scene, instance);
    }

    // Every source needs a continuous path to the collector. A disconnected cycle cannot power it.
    static boolean connected(List<Position> sources, List<Position> relays, Position collector) {
        if (sources.isEmpty()) return false;
        var powered = new ArrayList<Position>();
        powered.add(collector);
        var available = new ArrayList<>(relays);
        for (int i = 0; i < powered.size(); i++) {
            var point = powered.get(i);
            available.removeIf(p -> {
                if (p.computeDistance(point) > 20) return false;
                powered.add(p);
                return true;
            });
        }
        return sources.stream().allMatch(s -> powered.stream().anyMatch(p -> s.computeDistance(p) <= 20));
    }

    static void relay(Scene scene, SceneGroupInstance instance, List<Position> charges, EntityGadget held) {
        var group = instance.getLuaGroup();
        var collector = gadget(scene, group.id, defs(group).get("gadget_1").optint(0));
        if (collector == null) return;
        var sources = new ArrayList<Position>();
        var relays = new ArrayList<>(charges);
        int required = switch (collector.getGadgetId()) {
            case 70950070 -> 1;
            case 70290116 -> 2;
            case 70290117 -> 3;
            default -> 0;
        };
        if (required == 0) return;
        for (var meta : group.gadgets.values()) {
            if (meta.gadget_id != 70950068 && meta.gadget_id != 70950069) continue;
            var part = gadget(scene, group.id, meta.config_id);
            if (part == null || part == held) continue;
            if (meta.gadget_id == 70950068 && part.getState() == GearStart) sources.add(part.getPosition());
            if (meta.gadget_id == 70950069 && part.getState() != GearAction1) relays.add(part.getPosition());
        }
        if (instance.getCachedVariables().getOrDefault("izPlaced", 0) == 0
                && charges.stream().noneMatch(p -> p.computeDistance(collector.getPosition()) <= 20
                        || sources.stream().anyMatch(source -> p.computeDistance(source) <= 20))) return;
        if (sources.size() == required && connected(sources, relays, collector.getPosition())) {
            collector.updateState(GearStart);
            finish(scene, instance);
        }
    }
}
