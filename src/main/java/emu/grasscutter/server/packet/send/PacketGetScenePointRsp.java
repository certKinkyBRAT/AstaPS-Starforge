package emu.grasscutter.server.packet.send;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.data.GameData;
import emu.grasscutter.game.dungeons.DungeonDiscovery;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.quest.NicoleHomework;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.GetScenePointRspOuterClass.GetScenePointRsp;
import java.util.LinkedHashSet;

/**
 * Per-scene unlock+unhide+areas. Only points in the player's unlocked set are unlocked; everything
 * else stays locked (so map fog / waypoints follow statue & manual unlocks).
 */
public class PacketGetScenePointRsp extends BasePacket {

    public PacketGetScenePointRsp(Player player, int sceneId) {
        super(PacketOpcodes.GetScenePointRsp);

        // belong_uid names whose points these are; left at 0 the client matched it to nobody and
        // drew no waypoint or statue at all, unlocked or not.
        GetScenePointRsp.Builder p =
                GetScenePointRsp.newBuilder().setSceneId(sceneId).setBelongUid(player.getUid());

        LinkedHashSet<Integer> pointIds = new LinkedHashSet<>();
        var perScene = GameData.getScenePointsPerScene();
        if (perScene != null) {
            var scenePoints = perScene.get(sceneId);
            if (scenePoints != null) {
                pointIds.addAll(scenePoints);
            }
        }
        if (pointIds.isEmpty()) {
            var unlocked = player.getUnlockedScenePoints(sceneId);
            if (unlocked != null && !unlocked.isEmpty()) {
                pointIds.addAll(unlocked);
            }
        }
        if (pointIds.isEmpty()) {
            var all = GameData.getScenePointIdList();
            if (all != null) {
                pointIds.addAll(all);
            }
        }

        var unlockedSet = player.getUnlockedScenePoints(sceneId);
        boolean has7 = false;
        int unlockedCount = 0;
        int lockedCount = 0;
        for (int pointId : pointIds) {
            boolean locked =
                    !NicoleHomework.hasTemporaryChessPoint(player, sceneId, pointId)
                            && (player.isScenePointForceLocked(sceneId, pointId)
                                    || !unlockedSet.contains(pointId));

            // A locked point is simply left out of the unlocked list, which the client draws as a
            // locked waypoint. Putting it on hide_point_list as well took it off the map entirely.
            if (locked) {
                lockedCount++;
            } else {
                p.addUnlockedPointList(pointId);
                unlockedCount++;
            }
            if (pointId == 7) has7 = unlockedSet.contains(7);
        }

        var released = player.releasedDungeonEntrances(sceneId);
        p.addAllGroupUnlimitPointList(released);
        // An existing account may already meet the requirement when a new domain is added.
        for (var entry : DungeonDiscovery.pending(player, sceneId, released)) {
            p.addToBeExploreDungeonEntryList(entry.getDungeonEntryId());
        }
        p.addAllLockedPointList(
                player.getForceLockedScenePoints(sceneId).stream()
                        .filter(pointId -> !NicoleHomework.hasTemporaryChessPoint(player, sceneId, pointId))
                        .sorted()
                        .toList());
        synchronized (player) {
            var visibility = new java.util.TreeMap<>(player.getScenePointVisibility(sceneId));
            // Activation and visibility are separate client states, including model-hidden
            // waypoints. Repair old snapshots without replacing quest hide/unhide flags.
            for (int pointId : pointIds) {
                if (NicoleHomework.hasTemporaryChessPoint(player, sceneId, pointId)) {
                    visibility.put(pointId, true);
                } else if (ScenePointVisibility.shouldRevealOnUnlock(player, sceneId, pointId)) {
                    visibility.putIfAbsent(pointId, true);
                }
            }
            visibility.forEach((pointId, visible) -> {
                if (visible) p.addUnhidePointList(pointId);
                else p.addHidePointList(pointId);
            });
        }

        // Scene-point and scene-area snapshots must agree about visible map regions.
        // Fog-off mode does not unlock points or persist additional area flags.
        p.addAllUnlockAreaList(SceneAreaVisibility.forPlayer(player, sceneId));

        Grasscutter.getLogger()
                .debug(
                        "GetScenePointRsp sceneId={} total={} unlocked={} locked={} hasStatue7={} uid={}",
                        sceneId,
                        pointIds.size(),
                        unlockedCount,
                        lockedCount,
                        has7,
                        player.getUid());

        this.setData(p);
    }
}
