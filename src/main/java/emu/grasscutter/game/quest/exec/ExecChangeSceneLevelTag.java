package emu.grasscutter.game.quest.exec;

import emu.grasscutter.data.excels.quest.QuestData;
import emu.grasscutter.game.quest.*;
import emu.grasscutter.game.quest.enums.QuestExec;
import emu.grasscutter.game.quest.handlers.QuestExecHandler;

@QuestValueExec(QuestExec.QUEST_EXEC_CHANGE_SCENE_LEVEL_TAG)
public class ExecChangeSceneLevelTag extends QuestExecHandler {
    @Override
    public boolean execute(GameQuest quest, QuestData.QuestExecParam condition, String... params) {
        if (params == null || params.length != 1) return false;
        int tag;
        try {
            tag = Integer.parseInt(params[0]);
        } catch (NumberFormatException e) {
            return false;
        }
        var dream = SumeruDream.forTag(tag);
        return dream != null && dream.apply(quest.getOwner(), tag);
    }
}
