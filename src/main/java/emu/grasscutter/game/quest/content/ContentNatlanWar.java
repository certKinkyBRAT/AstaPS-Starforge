package emu.grasscutter.game.quest.content;

import static emu.grasscutter.game.quest.enums.QuestContent.*;

import emu.grasscutter.data.excels.quest.QuestData;
import emu.grasscutter.game.quest.*;

@QuestValueContent(value = QUEST_CONTENT_ABYSS_WAR_LEVEL_STATE_EQUAL,
        aliases = {QUEST_CONTENT_ABYSS_WAR_LIMIT_REIGON_STATE_EQUAL})
public final class ContentNatlanWar extends BaseContent {
    @Override
    public boolean execute(GameQuest quest, QuestData.QuestContentCondition condition,
            String paramStr, int... params) {
        var expected = condition.getParam();
        var scene = quest.getOwner().getScene();
        return scene != null && scene.getId() == 20238
                && quest.getMainQuestId() >= 5011 && quest.getMainQuestId() <= 5013
                && params.length == 3 && params[0] == quest.getSubQuestId()
                && expected != null && expected.length == 2 && expected[0] == params[1]
                && expected[1] == 3 && params[2] == 3;
    }
}
