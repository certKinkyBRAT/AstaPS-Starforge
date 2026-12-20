package emu.grasscutter.game.quest;

import emu.grasscutter.data.binout.MainQuestData;
import emu.grasscutter.data.common.ItemParamData;
import emu.grasscutter.game.quest.enums.QuestType;

/** Calculate at payout time so retries and other uses of the resource keep the base count. */
public final class QuestRewardAmounts {
    private static final int ADVENTURE_EXP = 102;
    // 7.3 through Nod-Krai: 216 Archon + 243 Story payouts total 1,880,201 after rounding.
    private static final int STORY_RATE = 655_242;
    private static final int RATE_SCALE = 100_000;

    private QuestRewardAmounts() {}

    public static int count(MainQuestData quest, ItemParamData item) {
        int count = item.getCount();
        if (item.getId() != ADVENTURE_EXP || count <= 0) return count;

        // BinOutput omits the zero-valued AQ type. Preserve the existing rate for other quests.
        if (quest != null) {
            QuestType type = quest.getType();
            if (type == null || type == QuestType.AQ || type == QuestType.LQ) {
                return Math.toIntExact(((long) count * STORY_RATE + RATE_SCALE / 2) / RATE_SCALE);
            }
        }
        return Math.multiplyExact(count, 15);
    }
}
