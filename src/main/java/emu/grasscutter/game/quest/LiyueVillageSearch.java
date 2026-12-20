package emu.grasscutter.game.quest;

import emu.grasscutter.data.excels.quest.QuestData;
import emu.grasscutter.data.excels.quest.QuestData.QuestExecParam;
import emu.grasscutter.game.quest.enums.QuestContent;
import emu.grasscutter.game.quest.enums.QuestExec;
import java.util.List;

/** The 7.3 quest export unregisters these groups but omits the matching start actions. */
public final class LiyueVillageSearch {
    private LiyueVillageSearch() {}

    public static List<QuestExecParam> beginActions(QuestData data) {
        var actions = data.getBeginExec();
        if (data.getMainId() != 11014 || (actions != null && !actions.isEmpty())) return actions;
        int group = switch (data.getSubId()) {
            case 1101403 -> 133107205; // Starsplinter Iron
            case 1101405 -> 133107206; // Both village records share one group.
            case 1101415 -> 133107207; // Unlocked after both conversations
            case 1101423 -> 133107243; // Approach the viewpoint
            case 1101407 -> 133107208; // Subrosium
            default -> 0;
        };
        var conditions = data.getFinishCond();
        if (group == 0 || conditions == null || conditions.size() != 1) return actions;
        var condition = conditions.getFirst();
        if (condition == null || condition.getType() != QuestContent.QUEST_CONTENT_LUA_NOTIFY
                || !(group + "1").equals(condition.getParamStr())
                || condition.getCount() != (group == 133107205 ? 2 : 1)) return actions;
        var register = new QuestExecParam();
        register.setType(QuestExec.QUEST_EXEC_REGISTER_DYNAMIC_GROUP_ONLY);
        register.setParam(new String[] {String.valueOf(group)});
        return List.of(register);
    }
}
