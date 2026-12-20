package emu.grasscutter.game.quest;

import emu.grasscutter.game.entity.EntityGadget;
import emu.grasscutter.game.world.*;
import emu.grasscutter.net.proto.EntityMoveInfoOuterClass.EntityMoveInfo;
import emu.grasscutter.net.proto.MotionInfoOuterClass.MotionInfo;
import emu.grasscutter.scripts.*;
import emu.grasscutter.scripts.constants.EventType;
import emu.grasscutter.scripts.data.ScriptArgs;
import emu.grasscutter.server.packet.send.PacketSceneEntityMoveNotify;
import java.util.Map;

/** Perilous Trail's cube. The exported Lua selects a wall but lacks the room turn helper. */
public final class LiyueRuneRoom {
    public static final int GROUP = 220128004;
    private LiyueRuneRoom() {}

    // Signed local axes facing world X, Y and Z. The original floor is -Y, the exit is +Y.
    record Frame(int x, int y, int z) {
        static Frame read(Map<String, Integer> vars) {
            return new Frame(vars.getOrDefault("cube_x", 1), vars.getOrDefault("cube_y", 2),
                    vars.getOrDefault("cube_z", 3));
        }

        Frame turn(int direction) {
            return switch (direction) {
                case 1 -> new Frame(x, z, -y);
                case 2 -> new Frame(-y, x, z);
                case 3 -> new Frame(x, -z, y);
                case 4 -> new Frame(y, -x, z);
                default -> throw new IllegalArgumentException("Unknown room direction");
            };
        }

        private static double component(int axis, double a, double b, double c) {
            return Integer.signum(axis) * switch (Math.abs(axis)) {
                case 1 -> a;
                case 2 -> b;
                default -> c;
            };
        }

        Position map(Position p) {
            float a = p.getX(), b = p.getY(), c = p.getZ();
            return new Position((float) component(x, a, b, c), (float) component(y, a, b, c),
                    (float) component(z, a, b, c));
        }

        // Apply the room basis to the authored Unity Z-X-Y rotation, including vertical faces.
        Position rotate(Position r) {
            double a = Math.toRadians(r.getX()), b = Math.toRadians(r.getY()), c = Math.toRadians(r.getZ());
            double sx = Math.sin(a), cx = Math.cos(a), sy = Math.sin(b), cy = Math.cos(b);
            double sz = Math.sin(c), cz = Math.cos(c);
            double m02 = component(x, sy*cx, -sx, cy*cx);
            double m12 = component(y, sy*cx, -sx, cy*cx);
            double m22 = component(z, sy*cx, -sx, cy*cx);
            double u = cy*cz + sy*sx*sz, v = cx*sz, w = cy*sx*sz - sy*cz;
            boolean vertical = Math.abs(m12) > 0.999999;
            double yaw = vertical ? Math.atan2(-component(z, u, v, w), component(x, u, v, w))
                    : Math.atan2(m02, m22);
            double roll = vertical ? 0 : Math.atan2(component(y, u, v, w),
                    component(y, sy*sx*cz - cy*sz, cx*cz, sy*sz + cy*sx*cz));
            return new Position((float) Math.toDegrees(Math.asin(Math.clamp(-m12, -1, 1))),
                    (float) Math.toDegrees(yaw), (float) Math.toDegrees(roll));
        }
    }

    private static boolean place(EntityGadget gadget, Frame frame) {
        var meta = gadget.getMetaGadget();
        // The four interaction points, center pivots and floor switch stay in player space.
        if (meta == null || meta.config_id < 4013 || meta.config_id > 4090) return false;
        gadget.move(frame.map(meta.pos), frame.rotate(meta.rot));
        return true;
    }

    public static void placeNew(EntityGadget gadget) {
        var vars = gadget.getScene().getScriptManager().getVariables(GROUP);
        if (vars.containsKey("cube_y")) place(gadget, Frame.read(vars));
    }

    public static void turn(SceneScriptManager manager, int direction) {
        var vars = manager.getVariables(GROUP);
        var frame = Frame.read(vars).turn(direction);
        int previous = vars.getOrDefault("Current_Room", -2);
        vars.put("cube_x", frame.x);
        vars.put("cube_y", frame.y);
        vars.put("cube_z", frame.z);
        vars.put("Current_Room", -frame.y);
        var scene = manager.getScene();
        for (var e : scene.getEntities().values()) {
            if (e.getGroupId() != GROUP || !(e instanceof EntityGadget gadget) || !place(gadget, frame))
                continue;
            var motion = MotionInfo.newBuilder().setPos(e.getPosition().toProto()).setRot(e.getRotation().toProto());
            scene.broadcastPacket(new PacketSceneEntityMoveNotify(EntityMoveInfo.newBuilder()
                    .setEntityId(e.getId()).setSceneTime(scene.getSceneTime()).setMotionInfo(motion).build()));
        }
        manager.callEvent(new ScriptArgs(GROUP, EventType.EVENT_VARIABLE_CHANGE, -frame.y, previous)
                .setEventSource("Current_Room"));
        vars.put("Turn", 0);
        manager.callEvent(new ScriptArgs(GROUP, EventType.EVENT_VARIABLE_CHANGE, 0, direction)
                .setEventSource("Turn"));
    }
}
