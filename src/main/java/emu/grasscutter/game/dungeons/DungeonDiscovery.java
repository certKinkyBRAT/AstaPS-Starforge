package emu.grasscutter.game.dungeons;

import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.dungeon.DungeonEntryData;
import emu.grasscutter.game.dungeons.enums.DungeonEntryCondCombType;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.quest.enums.QuestState;
import java.util.Collection;
import java.util.List;

/** Eligibility to explore an entrance is separate from activating its teleport or entering a tier. */
public final class DungeonDiscovery {
    private DungeonDiscovery() {}

    public enum Block { NONE, LEVEL, QUEST }

    public static Block blockedBy(Player player, DungeonEntryData entry) {
        if (entry.isDefaultOpen()) return Block.NONE;
        int rank = entry.getLevelCondition();
        int questId = entry.getQuestCondition();
        boolean rankMet = rank <= 0 || player.getLevel() >= rank;
        boolean either = rank > 0 && questId > 0
                && entry.getCondComb() == DungeonEntryCondCombType.DUNGEON_ENTRY_COND_COMB_LOGIC_OR;
        if (either && rankMet) return Block.NONE;
        if (!either && !rankMet) return Block.LEVEL;
        if (questId <= 0) return Block.NONE;
        var quests = player.getQuestManager();
        var quest = quests == null ? null : quests.getQuestById(questId);
        if (quest != null && quest.getState() == QuestState.QUEST_STATE_FINISHED) return Block.NONE;
        return rankMet ? Block.QUEST : Block.LEVEL;
    }

    public static List<DungeonEntryData> pending(
            Player player, int sceneId, Collection<Integer> released) {
        var unlocked = player.getUnlockedScenePoints(sceneId);
        return GameData.getDungeonEntryDataMap().values().stream()
                .filter(entry -> entry.getSceneId() == sceneId && entry.isShowInAdvHandbook()
                        && !entry.isDefaultOpen() && entry.getLevelCondition() > 0)
                .filter(entry -> {
                    int id = entry.getDungeonEntryId();
                    if (unlocked.contains(id) || player.isScenePointForceLocked(sceneId, id)
                            || player.isScenePointHidden(sceneId, id)) return false;
                    var point = GameData.getScenePointEntryById(sceneId, id);
                    var data = point == null ? null : point.getPointData();
                    return data != null && "DungeonEntry".equals(data.getType())
                            && !"Never".equals(data.getMapVisibility())
                            && (!data.isGroupLimit() || released.contains(id))
                            && blockedBy(player, entry) == Block.NONE;
                })
                .toList();
    }
}
