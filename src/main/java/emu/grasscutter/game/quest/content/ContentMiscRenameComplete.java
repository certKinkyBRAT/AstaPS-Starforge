package emu.grasscutter.game.quest.content;

import emu.grasscutter.data.excels.quest.QuestData;
import emu.grasscutter.game.quest.*;
import emu.grasscutter.game.quest.enums.QuestContent;

@QuestValueContent(QuestContent.QUEST_CONTENT_MISC_RENAME_COMPLETE)
public final class ContentMiscRenameComplete extends BaseContent {
    @Override
    public boolean execute(GameQuest quest, QuestData.QuestContentCondition condition,
            String paramStr, int... params) {
        return quest.getSubQuestId() == SaurianName.STEP
                && params.length > 0 && params[0] == SaurianName.ID
                && condition.getParam() != null && condition.getParam().length > 0
                && condition.getParam()[0] == SaurianName.ID
                && quest.getOwner().getSaurianName() != null;
    }
}
