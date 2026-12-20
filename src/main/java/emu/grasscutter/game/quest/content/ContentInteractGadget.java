package emu.grasscutter.game.quest.content;

import static emu.grasscutter.game.quest.enums.QuestContent.QUEST_CONTENT_INTERACT_GADGET;

import emu.grasscutter.data.excels.quest.QuestData;
import emu.grasscutter.game.quest.*;

@QuestValueContent(QUEST_CONTENT_INTERACT_GADGET)
public class ContentInteractGadget extends BaseContent {

    @Override
    public boolean execute(
            GameQuest quest,
            QuestData.QuestContentCondition condition,
            String paramStr,
            int... params) {
        if (params.length == 0 || condition.getParam() == null || condition.getParam().length == 0)
            return false;
        int expected = condition.getParam()[0];
        if (params[0] == expected) return true;
        // Q18000ShareConfig places 70710243 at Q18000investigate1 after the enemies
        // are cleared. The quest export references the other ID for this same clue.
        return quest.getMainQuestId() == 18000 && quest.getSubQuestId() == 1800012
                && expected == 71700740 && params[0] == 70710243;
    }
}
