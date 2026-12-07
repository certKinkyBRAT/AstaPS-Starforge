package emu.grasscutter.game.player;

import emu.grasscutter.game.props.PlayerProperty;
import emu.grasscutter.game.quest.QuestManager;
import emu.grasscutter.game.quest.enums.ParentQuestState;
import java.util.List;
import java.util.function.IntPredicate;

/** Adventure Rank and World Level unlocks, in progression order. */
public final class AdventureRankAscension {
    private static final List<Unlock> UNLOCKS =
            List.of(
                    new Unlock(20, 1, 0),
                    new Unlock(25, 2, 25001),
                    new Unlock(30, 3, 0),
                    new Unlock(35, 4, 25005),
                    new Unlock(40, 5, 0),
                    new Unlock(45, 6, 25009),
                    new Unlock(50, 7, 25011),
                    new Unlock(55, 8, 0),
                    new Unlock(58, 9, 25015));

    private AdventureRankAscension() {}

    public static boolean isAscensionQuest(int questId) {
        return questId > 0 && UNLOCKS.stream().anyMatch(unlock -> unlock.questId() == questId);
    }

    public static void offerQuest(QuestManager quests) {
        if (!QuestManager.isQuestingActive()) return;

        int questId = nextQuest(quests.getPlayer().getLevel(), id -> isComplete(quests, id));
        if (questId != 0 && quests.getMainQuestById(questId) == null) {
            quests.startMainQuest(questId);
        }
    }

    public static boolean isComplete(QuestManager quests, int questId) {
        var quest = quests.getMainQuestById(questId);
        return quest != null && quest.getState() == ParentQuestState.PARENT_QUEST_STATE_FINISHED;
    }

    static int nextQuest(int rank, IntPredicate completed) {
        for (var unlock : UNLOCKS) {
            if (unlock.rank() > rank) break;
            if (unlock.questId() != 0 && !completed.test(unlock.questId())) return unlock.questId();
        }
        return 0;
    }

    static int rankCap(int rank, IntPredicate completed) {
        for (var unlock : UNLOCKS) {
            // WL9 is optional. Ranks already reached under the old progression are preserved.
            if (unlock.worldLevel() < 9
                    && unlock.rank() >= rank
                    && unlock.questId() != 0
                    && !completed.test(unlock.questId())) {
                return unlock.rank();
            }
        }
        return PlayerProperty.PROP_PLAYER_LEVEL.getMax();
    }

    static int worldLevel(int rank, IntPredicate completed) {
        int worldLevel = 0;
        for (var unlock : UNLOCKS) {
            if (unlock.rank() > rank
                    || (unlock.questId() != 0 && !completed.test(unlock.questId()))) {
                break;
            }
            worldLevel = unlock.worldLevel();
        }
        return worldLevel;
    }

    private record Unlock(int rank, int worldLevel, int questId) {}
}
