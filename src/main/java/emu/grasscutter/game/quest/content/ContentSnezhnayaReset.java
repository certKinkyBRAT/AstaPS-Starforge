package emu.grasscutter.game.quest.content;

import emu.grasscutter.data.excels.quest.QuestData;
import emu.grasscutter.game.quest.GameQuest;
import emu.grasscutter.game.quest.QuestValueContent;
import emu.grasscutter.game.quest.enums.QuestContent;
import emu.grasscutter.game.quest.enums.QuestState;
import emu.grasscutter.utils.GameDay;
import emu.grasscutter.utils.Utils;

/** The two 7.3 policies have no RefreshPolicy row. Use the next server reset for these waits. */
@QuestValueContent(QuestContent.QUEST_CONTENT_TIME_VAR_PASS_REFRESH_POLICY)
public final class ContentSnezhnayaReset extends BaseContent {
    @Override
    public boolean execute(GameQuest quest, QuestData.QuestContentCondition condition,
            String paramStr, int... params) {
        int id = quest.getSubQuestId();
        int parent = id / 100;
        var target = condition.getParam();
        if (target == null || target.length != 2 || target[0] != parent || target[1] != 1)
            return false;
        boolean shadows = parent >= 77659 && parent <= 77663 && id % 100 == 5
                && "200005".equals(condition.getParamStr());
        boolean palace = parent >= 77260 && parent <= 77264 && id % 100 == 2
                && "200007".equals(condition.getParamStr());
        if (!shadows && !palace) return false;
        var start = quest.getMainQuest().getChildQuestById(id - 1);
        return start != null && start.getState() == QuestState.QUEST_STATE_FINISHED
                && start.getFinishTime() > 0
                && GameDay.date(Utils.getCurrentSeconds()).isAfter(GameDay.date(start.getFinishTime()));
    }
}
