package emu.grasscutter.game.dungeons;

import emu.grasscutter.data.GameData;
import emu.grasscutter.data.common.PointData;
import emu.grasscutter.data.excels.dungeon.DungeonData;
import emu.grasscutter.data.excels.dungeon.DungeonEntryData;
import emu.grasscutter.game.dungeons.enums.DungunEntryType;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.SceneType;
import java.util.Arrays;

/** Handbook entry into a weekly boss arena without unlocking its map point. */
public final class TrounceQuickChallenge {
    public static final int REQUIRED_RANK = 40;

    private TrounceQuickChallenge() {}

    public static boolean isListedTrounceEntry(DungeonEntryData entry) {
        return entry != null
                && entry.isShowInAdvHandbook()
                && entry.getType() == DungunEntryType.DUNGEON_ENTRY_TYPE_TRIAL;
    }

    public static boolean canOpen(Player player, DungeonEntryData entry, PointData point) {
        return isListedTrounceEntry(entry) && canStart(player) && isEntrance(point)
                && Arrays.stream(point.getDungeonIds())
                        .mapToObj(GameData.getDungeonDataMap()::get)
                        .anyMatch(dungeon -> eligibleTier(player, dungeon));
    }

    /** Validates the tier chosen in the client's domain selection screen. */
    public static boolean canEnterSelectedTier(Player player, int pointId, int dungeonId) {
        if (pointId <= 0
                || !canStart(player)
                || !eligibleTier(player, GameData.getDungeonDataMap().get(dungeonId))) return false;
        for (var entry : GameData.getDungeonEntryDataMap().values()) {
            if (entry.getDungeonEntryId() == pointId && containsTier(entry, dungeonId)) {
                return true;
            }
        }
        return false;
    }

    public static boolean canStartSelectedTier(Player player, int entryConfigId, int dungeonId) {
        return entryConfigId > 0
                && canStart(player)
                && eligibleTier(player, GameData.getDungeonDataMap().get(dungeonId))
                && containsTier(GameData.getDungeonEntryDataMap().get(entryConfigId), dungeonId);
    }

    private static boolean containsTier(DungeonEntryData entry, int dungeonId) {
        if (!isListedTrounceEntry(entry)) return false;
        var point =
                GameData.getScenePointEntryById(entry.getSceneId(), entry.getDungeonEntryId());
        return point != null
                && isEntrance(point.getPointData())
                && Arrays.stream(point.getPointData().getDungeonIds())
                        .anyMatch(id -> id == dungeonId);
    }

    private static boolean canStart(Player player) {
        return player != null
                && player.getLevel() >= REQUIRED_RANK
                && player.getWorld() != null
                && !player.isInMultiplayer()
                && player.getScene() != null
                && player.getScene().getSceneType() == SceneType.SCENE_WORLD;
    }

    private static boolean isEntrance(PointData point) {
        return point != null
                && "DungeonEntry".equals(point.getType())
                && point.getDungeonIds() != null;
    }

    private static boolean eligibleTier(Player player, DungeonData dungeon) {
        return DomainStatueDropService.isWeeklyBoss(dungeon)
                && dungeon.getLimitLevel() <= player.getLevel();
    }

}
