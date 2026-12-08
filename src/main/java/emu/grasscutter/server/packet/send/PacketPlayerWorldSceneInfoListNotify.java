package emu.grasscutter.server.packet.send;

import emu.grasscutter.data.GameData;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.quest.NicoleHomework;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.MapLayerInfo;
import emu.grasscutter.net.proto.PlayerWorldSceneInfoListNotifyOuterClass.PlayerWorldSceneInfoListNotify;
import emu.grasscutter.net.proto.PlayerWorldSceneInfoOuterClass.PlayerWorldSceneInfo;

public class PacketPlayerWorldSceneInfoListNotify extends BasePacket {

    public PacketPlayerWorldSceneInfoListNotify(Player player) {
        super(PacketOpcodes.PlayerWorldSceneInfoListNotify); // Rename opcode later


        PlayerWorldSceneInfoListNotify.Builder proto =
                PlayerWorldSceneInfoListNotify.newBuilder()
                        .addInfoList(
                                PlayerWorldSceneInfo.newBuilder()
                                        .setSceneId(1)
                                        .setIsLocked(false)
                                        .build());

        // Iterate over all scenes
        for (int scene : GameData.getSceneDataMap().keySet()) {
            var worldInfoBuilder =
                    PlayerWorldSceneInfo.newBuilder()
                            .setSceneId(scene)
                            .setIsLocked(false)
                            .setLimitedRegionInfo(
                                    emu.grasscutter.game.world.WorldRegions.unrestricted());

            /** Add scene-specific data */

            // Scenetags
            worldInfoBuilder.addAllSceneTagIdList(NicoleHomework.sceneTags(player, scene));

            // Map layer information (Big world)
            if (scene == 3) {
                var lockedLayers = player.getPlayerProgress().getLockedMapLayerIds();
                worldInfoBuilder.setMapLayerInfo(
                        MapLayerInfo._MapLayerInfo.newBuilder()
                                .addAllUnlockMapLayerList(
                                        GameData.getMapLayerDataMap().keySet().stream()
                                                .filter(id -> !lockedLayers.contains(id))
                                                .toList())
                                // the floor list is the one unnamed repeated field of 7.0's
                                // _MapLayerInfo
                                .addAllUnlockMapLayerGroupList(
                                        GameData.getMapLayerGroupDataMap()
                                                .keySet()) // will show MapLayer options when
                                // hovered over
                                .build()); // map layer test
            }

            proto.addInfoList(worldInfoBuilder.build());
        }

        // 7.2 的世界区域列表在字段 693，不能写入兼容占位字段。
        proto.addAllUnlockedAreaIdList(emu.grasscutter.game.world.WorldRegions.allAreaIds());

        this.setData(proto);
    }
}
