package emu.grasscutter.game.quest.content;

import emu.grasscutter.data.excels.quest.QuestData;
import emu.grasscutter.game.quest.*;
import emu.grasscutter.game.quest.enums.QuestContent;

@QuestValueContent(QuestContent.QUEST_CONTENT_AVATAR_RENAME_COMPLETE)
public class ContentAvatarRenameComplete extends BaseContent {
    @Override
    public boolean execute(GameQuest quest, QuestData.QuestContentCondition condition,
            String paramStr, int... params) {
        return WandererRename.active(quest) && params.length > 0 && params[0] == 1
                && condition.getParam() != null && condition.getParam().length > 0
                && condition.getParam()[0] == 1 && quest.getOwner().getWandererName() != null;
    }
}
