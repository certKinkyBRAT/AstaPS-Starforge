package emu.grasscutter.game.dungeons;

import emu.grasscutter.data.GameData;
import emu.grasscutter.data.common.PointData;
import emu.grasscutter.data.excels.dungeon.DungeonData;
import emu.grasscutter.data.excels.dungeon.DungeonEntryData;
import emu.grasscutter.game.dungeons.enums.DungunEntryType;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.SceneType;
import java.util.Arrays;
import java.util.Comparator;

/** Handbook entry into a weekly boss arena without unlocking its map point. */
public final class TrounceQuickChallenge {
    public static final int REQUIRED_RANK = 40;

    private TrounceQuickChallenge() {}

    public static boolean isListedTrounceEntry(DungeonEntryData entry) {
        return entry != null
                && entry.isShowInAdvHandbook()
                && entry.getType() == DungunEntryType.DUNGEON_ENTRY_TYPE_TRIAL;
    }

    public static DungeonData eligibleDungeon(
            Player player, DungeonEntryData entry, PointData point) {
        if (!isListedTrounceEntry(entry) || !canStart(player) || !isEntrance(point)) return null;
        return Arrays.stream(point.getDungeonIds())
                .mapToObj(GameData.getDungeonDataMap()::get)
                .filter(dungeon -> eligibleTier(player, dungeon))
                .max(Comparator.comparingInt(DungeonData::getShowLevel))
                .orElse(null);
    }

    /** Also accepts clients that submit the selected difficulty through PlayerEnterDungeonReq. */
    public static boolean canEnterSelectedTier(Player player, int pointId, int dungeonId) {
        if (pointId <= 0
                || !canStart(player)
                || !eligibleTier(player, GameData.getDungeonDataMap().get(dungeonId))) return false;
        for (var entry : GameData.getDungeonEntryDataMap().values()) {
            if (!isListedTrounceEntry(entry) || entry.getDungeonEntryId() != pointId) continue;
            var point = GameData.getScenePointEntryById(entry.getSceneId(), pointId);
            if (point != null
                    && isEntrance(point.getPointData())
                    && Arrays.stream(point.getPointData().getDungeonIds())
                            .anyMatch(id -> id == dungeonId)) {
                return true;
            }
        }
        return false;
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

    static boolean enter(Player player, DungeonEntryData entry, PointData point) {
        var dungeon = eligibleDungeon(player, entry, point);
        if (dungeon == null) return false;
        // A remote challenge has no arrival door. Quit returns to the recorded origin.
        return player.getServer().getDungeonSystem().enterDungeon(player, 0, dungeon.getId(), true);
    }
}
