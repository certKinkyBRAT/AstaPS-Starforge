package emu.grasscutter.game.dungeons;

import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.world.Position;
import emu.grasscutter.net.proto.EntityMoveInfoOuterClass.EntityMoveInfo;
import emu.grasscutter.net.proto.MotionInfoOuterClass.MotionInfo;
import emu.grasscutter.server.packet.send.PacketSceneEntityMoveNotify;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;

/** Restore the inward turn after a dive without overriding the moving attack animation. */
public final class BeishtArena {
    private BeishtArena() {}

    // Platform action point and RoundStart's InnerRadius and OuterRadius.
    private static final float X = 524.89f, Z = 460.01f, INNER = 18.41f, OUTER = 36f;
    private record Sample(Position pos, float yaw, int time) {}
    private static final Map<EntityMonster, Sample> samples =
            Collections.synchronizedMap(new WeakHashMap<>());

    public static void correctLanding(EntityMonster head) {
        var scene = head.getScene();
        if (scene.getId() != 20120 || head.getGroupId() != 220120001
                || head.getEntityTypeId() != 26080101 || head.getConfigId() < 1001
                || head.getConfigId() > 1003 || scene.getDungeonManager() == null
                || scene.getDungeonManager().getDungeonData().getId() != 1126
                || scene.getDungeonManager().isEnded() || scene.getEntityById(head.getId()) != head)
            return;
        var pos = head.getPosition();
        var rot = head.getRotation();
        var values = head.getGlobalAbilityValues();
        if (head.isModifierInvincible()
                || values.getOrDefault("_MONSTER_Eldritch_Minor_BillBoard_Active", 0f) != 1f
                || Math.abs(pos.getY() - 55.37f) > 1.5f) {
            samples.remove(head);
            return;
        }
        int now = scene.getSceneTime();
        var sample = samples.get(head);
        if (sample == null || pos.computeDistance(sample.pos) > .6f
                || Math.abs(Math.IEEEremainder(rot.getY() - sample.yaw, 360)) > 8) {
            samples.put(head, new Sample(new Position(pos), rot.getY(), now));
            return;
        }
        if (now - sample.time < 900) return;
        var landing = new Position(pos);
        var facing = new Position(rot);
        if (!adjust(landing, facing)) return;
        samples.put(head, new Sample(landing, facing.getY(), now));
        head.move(landing, facing);
        var motion = MotionInfo.newBuilder().setPos(landing.toProto()).setRot(facing.toProto())
                .setState(head.getMotionState());
        scene.broadcastPacket(new PacketSceneEntityMoveNotify(EntityMoveInfo.newBuilder()
                .setEntityId(head.getId()).setSceneTime(now).setReliableSeq(head.getLastMoveReliableSeq())
                .setMotionInfo(motion).build()));
    }

    static boolean adjust(Position pos, Position rot) {
        double dx = pos.getX() - X, dz = pos.getZ() - Z;
        double distance = Math.hypot(dx, dz);
        if (!Double.isFinite(distance) || distance < .01 || !Float.isFinite(rot.getY())) return false;
        double yaw = Math.toDegrees(Math.atan2(-dx, -dz));
        // Keep the skill's chosen bearing and leave room for tracking a player off center.
        boolean outside = distance < INNER - 2 || distance > OUTER + 2;
        if (!outside && Math.abs(Math.IEEEremainder(rot.getY() - yaw, 360)) <= 65) return false;
        if (outside) {
            double scale = (distance < INNER ? INNER : OUTER) / distance;
            pos.set((float) (X + dx * scale), pos.getY(), (float) (Z + dz * scale));
        }
        rot.set(rot.getX(), (float) ((yaw + 360) % 360), rot.getZ());
        return true;
    }
}
