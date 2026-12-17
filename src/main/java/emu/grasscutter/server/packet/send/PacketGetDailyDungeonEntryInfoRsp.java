package emu.grasscutter.server.packet.send;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.common.PointData;
import emu.grasscutter.data.excels.dungeon.DungeonData;
import emu.grasscutter.data.excels.dungeon.DungeonEntryData;
import emu.grasscutter.game.dungeons.TrounceQuickChallenge;
import emu.grasscutter.game.dungeons.enums.DungunEntryType;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.DailyDungeonEntryInfoOuterClass.DailyDungeonEntryInfo;
import emu.grasscutter.net.proto.DungeonEntryInfoOuterClass.DungeonEntryInfo;
import emu.grasscutter.net.proto.GetDailyDungeonEntryInfoRspOuterClass.GetDailyDungeonEntryInfoRsp;
import emu.grasscutter.utils.GameDay;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;

/** Adventurer Handbook domain entries and their native reward configurations. */
public class PacketGetDailyDungeonEntryInfoRsp extends BasePacket {
    private static final Comparator<DungeonData> DIFFICULTY =
            Comparator.comparingInt(DungeonData::getLimitLevel)
                    .thenComparingInt(DungeonData::getShowLevel);

    public PacketGetDailyDungeonEntryInfoRsp(Player player, int sceneId) {
        this(player, sceneId, Instant.now());
    }

    PacketGetDailyDungeonEntryInfoRsp(Player player, int sceneId, Instant now) {
        super(PacketOpcodes.GetDailyDungeonEntryInfoRsp);
        // DailyDungeonData uses Calendar numbering, with Sunday at 1.
        int day = GameDay.date(now.getEpochSecond()).getDayOfWeek().getValue() % 7 + 1;
        this.setData(buildPayload(player, sceneId, day));
    }

    public static void send(Player player, int sceneId) {
        if (player == null || player.getSession() == null) {
            return;
        }
        player.getSession().send(new PacketGetDailyDungeonEntryInfoRsp(player, sceneId));
    }

    private static GetDailyDungeonEntryInfoRsp buildPayload(Player player, int sceneId, int day) {
        int playerLevel = player.getLevel();
        var rsp = GetDailyDungeonEntryInfoRsp.newBuilder();

        for (DungeonEntryData data : GameData.getDungeonEntryDataMap().values()) {
            if (data.getSceneId() != sceneId) {
                continue;
            }
            // Listing eligibility is independent of whether the map point is unlocked.
            if (!data.isShowInAdvHandbook()) {
                continue;
            }
            var entry = buildEntry(data, player, playerLevel, day);
            if (entry != null) {
                rsp.addDailyDungeonInfoList(entry);
            }
        }

        Grasscutter.getLogger()
                .debug(
                        "GetDailyDungeonEntryInfoRsp sceneId={} level={} entries={}",
                        sceneId,
                        playerLevel,
                        rsp.getDailyDungeonInfoListCount());
        return rsp.build();
    }

    private static DailyDungeonEntryInfo buildEntry(
            DungeonEntryData data, Player player, int playerLevel, int day) {
        var point = GameData.getScenePointEntryById(data.getSceneId(), data.getDungeonEntryId());
        if (point == null || point.getPointData() == null) {
            return null;
        }
        PointData pointData = point.getPointData();
        var dungeons = new LinkedHashSet<DungeonData>();
        addDungeons(dungeons, pointData.getDungeonIds());
        if (dungeons.isEmpty()) {
            return null;
        }

        var dailyDungeons = new LinkedHashSet<DungeonData>();
        // Material entrances expose all rotations through PointData.updateDailyDungeon().
        // Training Guide needs those same stage IDs to match each missing material.
        boolean allWeek = data.getType() == DungunEntryType.DUNGEN_ENTRY_TYPE_WEAPON_PROMOTE
                || data.getType() == DungunEntryType.DUNGEN_ENTRY_TYPE_AVATAR_TALENT;
        if (!allWeek && pointData.getDungeonRandomList() != null) {
            for (int rotationId : pointData.getDungeonRandomList()) {
                var rotation = GameData.getDailyDungeonDataMap().get(rotationId);
                if (rotation != null) {
                    addDungeons(dailyDungeons, rotation.getDungeonsByDay(day));
                }
            }
        }
        dailyDungeons.retainAll(dungeons);
        var previewDungeons = dailyDungeons.isEmpty() ? dungeons : dailyDungeons;
        int recommend =
                previewDungeons.stream()
                        .filter(dungeon -> dungeon.getLimitLevel() <= playerLevel)
                        .max(DIFFICULTY)
                        .orElseGet(() -> previewDungeons.stream().min(DIFFICULTY).orElseThrow())
                        .getId();

        List<Integer> ordered = new ArrayList<>(previewDungeons.size());
        ordered.add(recommend);
        for (var dungeon : previewDungeons) {
            int id = dungeon.getId();
            if (id != recommend) {
                ordered.add(id);
            }
        }

        boolean unlocked =
                player.getUnlockedScenePoints(data.getSceneId())
                                .contains(data.getDungeonEntryId())
                        && !player.isScenePointForceLocked(
                                data.getSceneId(), data.getDungeonEntryId());
        boolean quickChallenge = !unlocked
                && TrounceQuickChallenge.canOpen(player, data, pointData);
        boolean passed =
                player.getPlayerProgress() != null
                        && player.getPlayerProgress().getCompletedDungeons() != null
                        && player.getPlayerProgress().getCompletedDungeons().contains(recommend);

        return DailyDungeonEntryInfo.newBuilder()
                .setIsOpen(true)
                .setIsQuickOpen(unlocked)
                .setRecommendDungeonId(recommend)
                .setRecommendDungeonEntryInfo(
                        DungeonEntryInfo.newBuilder().setDungeonId(recommend).setIsPassed(passed))
                .setOONKFEGJOMM(!quickChallenge)
                .setDungeonEntryId(data.getDungeonEntryId())
                .setDungeonEntryConfigId(data.getId())
                .addAllDungeonIdList(ordered)
                .build();
    }

    private static void addDungeons(LinkedHashSet<DungeonData> dungeons, int[] dungeonIds) {
        if (dungeonIds == null) {
            return;
        }
        for (int id : dungeonIds) {
            DungeonData dungeon = GameData.getDungeonDataMap().get(id);
            if (dungeon != null) {
                dungeons.add(dungeon);
            }
        }
    }
}
