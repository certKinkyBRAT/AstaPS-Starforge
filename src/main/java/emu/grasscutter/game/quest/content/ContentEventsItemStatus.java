package emu.grasscutter.game.quest.content;

import static emu.grasscutter.game.quest.enums.QuestContent.QUEST_CONTENT_EVENTS_ITEM_STATUS;

import emu.grasscutter.data.excels.quest.QuestData;
import emu.grasscutter.game.quest.GameQuest;
import emu.grasscutter.game.quest.QuestValueContent;
import java.util.Map;
import java.util.Set;

/** The investigation clues are TALK_EXEC_UNLOCK_EVENTS_ITEM receipts in TalkExcel. */
@QuestValueContent(QUEST_CONTENT_EVENTS_ITEM_STATUS)
public final class ContentEventsItemStatus extends BaseContent {
    private static final Map<String, Integer> OPERA = Map.of(
            "10101", 400602, "10107", 400603, "10108", 400604, "10109", 400605,
            "10110", 400606, "10105", 400611, "10103", 400612, "10104", 400613, "10113", 400614);
    private static final Map<String, Integer> HEADQUARTERS = Map.of(
            "10101", 400220, "10102", 400221, "10103", 400222,
            "10104", 400223, "10112", 400224, "10105", 400215);

    @Override
    public boolean execute(GameQuest quest, QuestData.QuestContentCondition condition,
            String paramStr, int... params) {
        var talks = quest.getMainQuest().getTalks();
        return talks != null && collected(quest.getMainQuestId(), condition, talks.keySet());
    }

    static boolean collected(int parent, QuestData.QuestContentCondition condition, Set<Integer> talks) {
        int[] p = condition.getParam();
        if (p == null || p.length != 2 || p[1] != 1 || condition.getParamStr() == null) return false;
        Map<String, Integer> source;
        if (parent == 4006 && p[0] == 4004) source = OPERA;
        else if (parent == 4002 && p[0] == 4001) source = HEADQUARTERS;
        else return false;
        for (String clue : condition.getParamStr().split(",", -1)) {
            var talk = source.get(clue);
            if (talk == null || !talks.contains(talk)) return false;
        }
        return true;
    }
}
