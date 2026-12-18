package emu.grasscutter.game.world;

import emu.grasscutter.config.Configuration;
import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.BeginCameraSceneLookNotifyOuterClass.BeginCameraSceneLookNotify;
import emu.grasscutter.net.proto.EntityMoveInfoOuterClass.EntityMoveInfo;
import emu.grasscutter.net.proto.MotionInfoOuterClass.MotionInfo;
import emu.grasscutter.net.proto.MotionStateOuterClass.MotionState;
import emu.grasscutter.server.packet.send.PacketEndCameraSceneLookNotify;
import emu.grasscutter.server.packet.send.PacketSceneEntityMoveNotify;
import emu.grasscutter.server.packet.send.PacketShowCommonTipsNotify;

/** In-arena fallback for the weekly entrance, absent from CutsceneExcelConfigData. */
public final class WanderingTideEntrance {
    public static final String NAME = "Matrix of Eternally Transcendent Algorithms";
    public static final String SUBTITLE = "Totalitarian Regulatory Overseer Network";
    private static final Position LANDING = new Position(22, 1292, -15120.94f);
    private static final int DURATION = 7000;
    private int started = -1;
    private boolean finished;

    public boolean pending(EntityMonster boss) {
        return !finished && !Configuration.GAME_OPTIONS.disableCutscenes
                && (started >= 0 || boss.getPosition().computeDistance(LANDING) < 4);
    }

    public void tick(EntityMonster boss, int now) {
        if (finished) return;
        var scene = boss.getScene();
        if (!pending(boss) || boss.getPosition().computeDistance(LANDING) > 30) {
            if (started >= 0) scene.broadcastPacket(new PacketEndCameraSceneLookNotify());
            finished = true;
            return;
        }
        if (started < 0) {
            var host = scene.getHost();
            if (host == null || host.getScene() != scene
                    || host.getSceneLoadState() != Player.SceneLoadState.LOADED
                    || host.getPosition().computeDistance(LANDING) > 40) return;
            started = now;
            var look = new BasePacket(PacketOpcodes.BeginCameraSceneLookNotify);
            var focus = new Position(22, 1297, -15120.94f).toProto();
            look.setData(BeginCameraSceneLookNotify.newBuilder()
                    .setEntityId(boss.getId()).setDuration(DURATION / 1000f)
                    .setADJIFOPNMJI(focus).setDNGFKLILKFG(focus));
            scene.broadcastPacket(look);
            scene.broadcastPacket(new PacketShowCommonTipsNotify(NAME,
                    "Identifying... Prioritizing capture protocol for this target.", 6));
        }
        // Keep the combat spawn on the platform. Only the visual descends.
        float t = Math.clamp((now - started) / 6500f, 0f, 1f);
        float y = LANDING.getY() + 12f * (1 - t * t * (3 - 2 * t));
        var motion = MotionInfo.newBuilder()
                .setPos(new Position(LANDING.getX(), y, LANDING.getZ()).toProto())
                .setRot(boss.getRotation().toProto())
                .setSpeed(new Position(0, -72f * t * (1 - t) / 6.5f, 0).toProto())
                .setState(t < 1 ? MotionState.MotionState_MOTION_FLY : MotionState.MotionState_MOTION_STANDBY);
        scene.broadcastPacket(new PacketSceneEntityMoveNotify(EntityMoveInfo.newBuilder()
                .setEntityId(boss.getId()).setSceneTime(now).setMotionInfo(motion).build()));
        if (now - started >= DURATION) {
            finished = true;
            scene.broadcastPacket(new PacketEndCameraSceneLookNotify());
        }
    }
}
