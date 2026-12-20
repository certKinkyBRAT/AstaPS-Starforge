package emu.grasscutter.game.quest.content;

import emu.grasscutter.data.excels.quest.QuestData.QuestContentCondition;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.quest.GameQuest;
import emu.grasscutter.game.quest.enums.QuestContent;
import emu.grasscutter.game.quest.enums.QuestState;
import java.util.Arrays;
import java.util.Map;

/** Client quantities are separate from the 0/1 predicates consumed by LogicType. */
public final class CollectionProgress {
    private CollectionProgress() {}

    /** Each mine's Lua trigger fires again when another mine changes or the group reloads. */
    public static boolean recordIron(Player player, Map<String, Integer> variables) {
        var step = player.getQuestManager().getQuestById(1101403);
        if (step == null || step.getState() != QuestState.QUEST_STATE_UNFINISHED) return false;
        var progress = player.getPlayerProgress();
        synchronized (progress) {
            int count = 0;
            for (int i = 1; i <= 4; i++) {
                if (variables.getOrDefault("mine" + i, 0) == 1) count++;
            }
            count = Math.min(2, count);
            if (count == 0 || progress.getCurrentProgress("1331072051") == count) return false;
            progress.getQuestProgressCountMap().put("1331072051", count);
            return true;
        }
    }

    private static int target(QuestContentCondition c) {
        if (c == null || c.getType() == null) return 0;
        int[] p = c.getParam();
        return switch (c.getType()) {
            case QUEST_CONTENT_LUA_NOTIFY, QUEST_CONTENT_OBTAIN_VARIOUS_ITEM ->
                    c.getParamStr() == null || c.getParamStr().isBlank() ? 0 : c.getCount();
            case QUEST_CONTENT_ADD_QUEST_PROGRESS, QUEST_CONTENT_OBTAIN_ITEM ->
                    p != null && p.length > 0 && p[0] > 0 ? c.getCount() : 0;
            case QUEST_CONTENT_ITEM_NUM_GREATER, QUEST_CONTENT_ITEM_NUM_EQUAL -> {
                if (p == null || p.length < 2 || p[0] <= 0 || p[1] < 0 || p[1] == Integer.MAX_VALUE)
                    yield 0;
                yield c.getType() == QuestContent.QUEST_CONTENT_ITEM_NUM_GREATER ? p[1] + 1 : p[1];
            }
            default -> 0;
        };
    }

    private static int current(Player player, QuestContentCondition c, int goal) {
        return switch (c.getType()) {
            case QUEST_CONTENT_LUA_NOTIFY ->
                    player.getPlayerProgress().getCurrentProgress(c.getParamStr());
            case QUEST_CONTENT_ADD_QUEST_PROGRESS ->
                    player.getPlayerProgress().getCurrentProgress(String.valueOf(c.getParam()[0]));
            case QUEST_CONTENT_OBTAIN_VARIOUS_ITEM ->
                    (int) Arrays.stream(ContentCurrentState.parseIds(c.getParamStr()))
                            .distinct().filter(id -> player.getInventory().getItemCountById(id) > 0)
                            .limit(goal).count();
            default -> player.getInventory().getItemCountById(c.getParam()[0]);
        };
    }

    public static int[] forClient(GameQuest quest) {
        var flags = quest.getFinishProgressList();
        var data = quest.getQuestData();
        if (flags == null || data == null || data.getFinishCond() == null
                || quest.getState() == QuestState.QUEST_STATE_UNSTARTED) return flags;
        int[] result = flags;
        var conditions = data.getFinishCond();
        for (int i = 0; i < Math.min(flags.length, conditions.size()); i++) {
            var c = conditions.get(i);
            int goal = target(c);
            if (goal <= 1) continue;
            int amount = flags[i];
            if (flags[i] == 1) amount = goal; // Items may already have been handed in.
            else if (quest.getState() == QuestState.QUEST_STATE_UNFINISHED
                    && quest.getMainQuest() != null && quest.getOwner() != null) {
                amount = Math.max(0, current(quest.getOwner(), c, goal));
                // An equality condition can be unsatisfied because the player has too many.
                if (c.getType() != QuestContent.QUEST_CONTENT_ITEM_NUM_EQUAL)
                    amount = Math.min(goal, amount);
            }
            if (amount == flags[i]) continue;
            if (result == flags) result = flags.clone();
            result[i] = amount;
        }
        return result;
    }

    /** A pickup below the target does not flip a predicate, but still needs a HUD update. */
    public static boolean matches(GameQuest quest, QuestContent event, String key, int... params) {
        var conditions = quest.getQuestData().getFinishCond();
        var flags = quest.getFinishProgressList();
        for (int i = 0; i < conditions.size(); i++) {
            var c = conditions.get(i);
            if (c == null || c.getType() != event || target(c) <= 1 || flags[i] != 0) continue;
            if (event == QuestContent.QUEST_CONTENT_LUA_NOTIFY) {
                if (c.getParamStr().equals(key)) return true;
            } else if (params != null && params.length > 0) {
                if (event == QuestContent.QUEST_CONTENT_OBTAIN_VARIOUS_ITEM) {
                    if (Arrays.stream(ContentCurrentState.parseIds(c.getParamStr()))
                            .anyMatch(id -> id == params[0])) return true;
                } else if (c.getParam()[0] == params[0]) return true;
            }
        }
        return false;
    }
}
