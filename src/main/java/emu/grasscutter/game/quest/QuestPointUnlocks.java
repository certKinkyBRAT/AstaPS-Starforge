package emu.grasscutter.game.quest;

import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.quest.QuestData;
import emu.grasscutter.game.dungeons.TrounceQuickChallenge;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.quest.enums.ParentQuestState;
import emu.grasscutter.game.quest.enums.QuestExec;
import emu.grasscutter.game.quest.enums.QuestState;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Quest-authored map points, independent of Handbook access and boss rewards. */
public final class QuestPointUnlocks {
    private QuestPointUnlocks() {}

    // Wishes supplies "396,416". Decode the entire list before changing any points.
    public static Set<Integer> pointIds(String value) {
        if (value == null) return Set.of();
        var ids = new LinkedHashSet<Integer>();
        try {
            for (String part : value.split(",", -1)) {
                int id = Integer.parseInt(part.trim());
                if (id <= 0) return Set.of();
                ids.add(id);
            }
        } catch (NumberFormatException invalid) {
            return Set.of();
        }
        return ids;
    }

    // The Fond Farewell ends Act III without an unlock action. The temporary
    // Heart of Glaze point (183) must remain locked after the story fight.
    static void afterFinale(GameMainQuest main) {
        if (main == null || main.getParentQuestId() != 1025 || !main.isFinished()
                || main.getState() != ParentQuestState.PARENT_QUEST_STATE_FINISHED) return;
        var entry = GameData.getDungeonEntryDataMap().get(1016);
        if (TrounceQuickChallenge.isListedTrounceEntry(entry)
                && entry.getSceneId() == 3 && entry.getDungeonEntryId() == 218) {
            unlockMissing(main.getOwner(), 218);
        }
    }

    static void onLogin(QuestManager manager) {
        afterFinale(manager.getMainQuestById(1025));
        // Restore only the weekly points from completed steps. Never replay a
        // sibling story portal, an entire quest action list, or a reward.
        var weekly = new LinkedHashSet<Integer>();
        for (var entry : GameData.getDungeonEntryDataMap().values()) {
            if (TrounceQuickChallenge.isListedTrounceEntry(entry) && entry.getSceneId() == 3)
                weekly.add(entry.getDungeonEntryId());
        }
        weekly.remove(218);
        weekly.removeAll(manager.getPlayer().getUnlockedScenePoints(3));
        if (weekly.isEmpty()) return;
        var eligible = new LinkedHashSet<Integer>();
        for (var main : manager.getMainQuests().values()) {
            for (var step : main.getChildQuests().values()) {
                if (step.getState() != QuestState.QUEST_STATE_FINISHED) continue;
                var data = step.getQuestData();
                if (data == null) continue;
                // Stormterror's first encounter opens its point on entry.
                if (step.getSubQuestId() == 39401) collect(data.getBeginExec(), eligible);
                collect(data.getFinishExec(), eligible);
            }
        }
        eligible.retainAll(weekly);
        for (int point : eligible) unlockMissing(manager.getPlayer(), point);
    }

    private static void collect(List<QuestData.QuestExecParam> actions, Set<Integer> result) {
        if (actions == null) return;
        for (var action : actions) {
            if (action == null || action.getType() != QuestExec.QUEST_EXEC_UNLOCK_POINT) continue;
            var params = action.getParam();
            if (params != null && params.length >= 2 && "3".equals(params[0]))
                result.addAll(pointIds(params[1]));
        }
    }

    private static void unlockMissing(Player player, int point) {
        var entry = GameData.getScenePointEntryById(3, point);
        var data = entry == null ? null : entry.getPointData();
        if (player == null || data == null || !"DungeonEntry".equals(data.getType())
                || data.getTeleportDestination() == null || "Never".equals(data.getMapVisibility())
                || data.isGroupLimit()) return;
        synchronized (player) {
            if (player.getUnlockedScenePoints(3).contains(point)
                    || player.isScenePointForceLocked(3, point)
                    || player.isScenePointHidden(3, point)) return;
            player.getProgressManager().unlockTransPoint(3, point, false);
        }
    }
}
