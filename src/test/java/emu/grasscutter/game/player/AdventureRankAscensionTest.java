package emu.grasscutter.game.player;

import static org.junit.jupiter.api.Assertions.assertEquals;

import emu.grasscutter.data.excels.quest.QuestData;
import emu.grasscutter.game.quest.GameQuest;
import emu.grasscutter.game.quest.enums.QuestState;
import emu.grasscutter.utils.JsonUtils;
import it.unimi.dsi.fastutil.ints.IntIntImmutablePair;
import java.util.HashSet;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

final class AdventureRankAscensionTest {
    @ParameterizedTest
    @CsvSource({
        "25,25001,1,2,25,35",
        "35,25005,3,4,35,45",
        "45,25009,5,6,45,50",
        "50,25011,6,7,50,60",
        "58,25015,8,9,60,60"
    })
    void questTriggersAtRankAndGatesWorldLevel(
            int rank, int quest, int before, int after, int capBefore, int capAfter) {
        var completed = new HashSet<Integer>();
        for (int pending = AdventureRankAscension.nextQuest(rank - 1, completed::contains);
                pending != 0;
                pending = AdventureRankAscension.nextQuest(rank - 1, completed::contains)) {
            completed.add(pending);
        }
        assertEquals(0, AdventureRankAscension.nextQuest(rank - 1, completed::contains));
        assertEquals(quest, AdventureRankAscension.nextQuest(rank, completed::contains));
        assertEquals(before, AdventureRankAscension.worldLevel(rank, completed::contains));
        assertEquals(capBefore, AdventureRankAscension.rankCap(rank, completed::contains));

        completed.add(quest);
        assertEquals(0, AdventureRankAscension.nextQuest(rank, completed::contains));
        assertEquals(after, AdventureRankAscension.worldLevel(rank, completed::contains));
        assertEquals(capAfter, AdventureRankAscension.rankCap(rank, completed::contains));
    }

    @Test
    void earlierGatesStayAvailableAfterRankJumps() {
        assertEquals(25001, AdventureRankAscension.nextQuest(60, id -> false));
        assertEquals(25015, AdventureRankAscension.nextQuest(60, id -> id != 25015));
        assertEquals(60, AdventureRankAscension.rankCap(51, id -> false));
    }

    @Test
    void activeClearStepKeepsTheAscensionEntranceAvailable() {
        var data = JsonUtils.decode(
                """
                { "subId": 2501502, "mainId": 25015, "failCond": [], "finishCond": [
                  { "type": "QUEST_CONTENT_FINISH_DUNGEON", "param": [2017, 48] }
                ] }
                """,
                QuestData.class);
        var quest = new GameQuest(null, data);
        quest.setState(QuestState.QUEST_STATE_UNFINISHED);
        assertEquals(List.of(new IntIntImmutablePair(2017, 48)), quest.getDungeonIds());

        quest.setState(QuestState.QUEST_STATE_FINISHED);
        assertEquals(List.of(), quest.getDungeonIds());
    }
}
