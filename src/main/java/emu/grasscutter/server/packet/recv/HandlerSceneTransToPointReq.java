package emu.grasscutter.server.packet.recv;

import emu.grasscutter.data.GameData;
import emu.grasscutter.game.entity.gadget.Electrogranum;
import emu.grasscutter.game.quest.NicoleHomework;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.SceneTransToPointReqOuterClass.SceneTransToPointReq;
import emu.grasscutter.server.event.player.PlayerTeleportEvent.TeleportType;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.send.PacketSceneTransToPointRsp;

@Opcodes(PacketOpcodes.SceneTransToPointReq)
public class HandlerSceneTransToPointReq extends PacketHandler {

    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        SceneTransToPointReq req = SceneTransToPointReq.parseFrom(payload);
        var player = session.getPlayer();

        var pointId = req.getPointId();
        var scenePointEntry =
                pointId > 0 && pointId <= 0xffff
                        ? GameData.getScenePointEntryById(req.getSceneId(), pointId)
                        : null;
        var point = scenePointEntry == null ? null : scenePointEntry.getPointData();
        var destination = point == null ? null : point.getTeleportDestination();

        // Only points the player has unlocked and that no quest has locked again, or a waypoint
        // active in the dungeon the player is in.
        var scene = player.getScene();
        var dungeonManager = scene == null ? null : scene.getDungeonManager();
        boolean dungeonPoint =
                dungeonManager != null
                        && player.getSceneId() == req.getSceneId()
                        && dungeonManager.isWayPointActive(req.getPointId());
        boolean unlocked =
                player.getUnlockedScenePoints(req.getSceneId()).contains(req.getPointId());
        // Fly-through portals have no waypoint activation request. Check the entrance in 3D.
        boolean capeOath = req.getSceneId() == 3 && pointId == 25;
        boolean jinren = req.getSceneId() == 3 && pointId == 356;
        boolean flyThrough = capeOath || jinren;
        boolean enteringPortal =
                flyThrough
                        && scene != null && scene.getId() == 3
                        && point != null
                        && "PORTAL".equals(point.getPointType())
                        && point.isUnlocked()
                        && point.getPos() != null
                        && point.getTranPos() != null
                        && player.getPosition().computeDistance(point.getPos()) <= (jinren ? 20 : 35)
                        && (capeOath ? scene.isCapeOathSolved() : Electrogranum.isCarrying(player));
        boolean questPoint = NicoleHomework.hasTemporaryChessPoint(player, req.getSceneId(), pointId);
        if (destination != null
                && player.getWorld() != null
                && (questPoint || (!player.isScenePointHidden(req.getSceneId(), req.getPointId())
                        && !player.isScenePointForceLocked(req.getSceneId(), req.getPointId())
                        && (flyThrough ? enteringPortal : dungeonPoint || unlocked)))) {
            var pos = destination.clone();
            var home = player.getCurHomeWorld();
            boolean moved =
                    home != null && home.isInHome(player)
                            ? session.getServer()
                                    .getHomeWorldMPSystem()
                                    .leaveCoop(player, req.getSceneId(), pos)
                            : player.getWorld()
                                    .transferPlayerToScene(
                                            player, req.getSceneId(), TeleportType.WAYPOINT, pos);
            if (moved) {
                emu.grasscutter.game.managers.SotSManager.replenishNatlanPhlogistonAtPoint(
                        player, req.getSceneId(), req.getPointId());
                session.send(
                        new PacketSceneTransToPointRsp(player, req.getPointId(), req.getSceneId()));
                return;
            }
        }

        session.send(new PacketSceneTransToPointRsp());
    }
}
