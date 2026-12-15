package emu.grasscutter.game.quest;

import static emu.grasscutter.config.Configuration.GAME_OPTIONS;
import static emu.grasscutter.config.Configuration.SERVER;
import static emu.grasscutter.game.quest.enums.QuestState.*;
import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.binout.MainQuestData;
import emu.grasscutter.data.excels.quest.QuestData;
import emu.grasscutter.game.quest.enums.QuestContent;
import emu.grasscutter.game.world.TestWorld;
import emu.grasscutter.utils.JsonUtils;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
class ReputationGuideTest {
    @Test
    void restoresEachEarnedGuideWithoutRequiringAnotherLevelOrReplayingIt() {
        boolean enabled = GAME_OPTIONS.questing.enabled;
        boolean scripts = SERVER.game.enableScriptInBigWorld;
        try {
            GAME_OPTIONS.questing.enabled = true;
            SERVER.game.enableScriptInBigWorld = true;
            checkGuide(309, 70650, 800);
            checkGuide(1016, 71650, 801);
            checkGuide(2007, 72657, 803);
            checkGuide(3013, 73673, 3000);
            checkGuide(4002, 74650, 4000);
        } finally {
            GAME_OPTIONS.questing.enabled = enabled;
            SERVER.game.enableScriptInBigWorld = scripts;
        }
    }

    private static void completeStory(TestWorld.TestPlayer player, int storyId) {
        var story = new GameMainQuest(player, storyId) {
            @Override
            public boolean isFinished() {
                return true;
            }
        };
        player.getQuestManager().getMainQuests().put(storyId, story);
    }

    @Test
    void natlanRequiresPilgrimageAndRankAndChecksTheNightWindWaypoint() {
        var player = new TestWorld.TestPlayer();
        var manager = player.getQuestManager();
        assertTrue(manager.eligibleReputationGuides().isEmpty());
        completeStory(player, 5001);
        player.level = 27;
        assertTrue(manager.eligibleReputationGuides().isEmpty());
        player.level = 28;
        assertEquals(List.of(15000, 15005, 15012, 15019, 15018), manager.eligibleReputationGuides());
        player.getUnlockedScenePoints(3).add(1232);
        assertTrue(manager.eligibleReputationGuides().contains(15024));
        player.getUnlockedScenePoints(3).remove(1232);
        player.getQuestGlobalVariables().put(7509702, 1);
        assertTrue(manager.eligibleReputationGuides().contains(15024));
    }

    @Test
    void northernIntroductionsRespectTheirSeparateStoryAndGuideGates() {
        var player = new TestWorld.TestPlayer();
        var manager = player.getQuestManager();
        completeStory(player, 6008);
        assertEquals(List.of(76006), manager.eligibleReputationGuides());
        completeStory(player, 76006);
        assertEquals(List.of(76006, 76035), manager.eligibleReputationGuides());
        completeStory(player, 7009);
        completeStory(player, 7017);
        assertEquals(List.of(76006, 76035, 77657), manager.eligibleReputationGuides());
        completeStory(player, 77657);
        assertEquals(List.of(76006, 76035, 77657, 77664), manager.eligibleReputationGuides());
    }

    private void checkGuide(int storyId, int guideId, int openState) {
        int first = guideId * 100 + 1;
        var definitions = GameData.getQuestDataMap();
        var parents = GameData.getMainQuestDataMap();
        var data = JsonUtils.decode(
                """
                {mainId:%d,subId:%d,order:1,isRewind:true,
                 acceptCond:[{type:QUEST_COND_STATE_EQUAL,param:[0,3]}],
                 finishCond:[{type:QUEST_CONTENT_COMPLETE_TALK,param:[%d,0]}],failCond:[]}
                """.formatted(guideId, first, first),
                QuestData.class);
        var oldQuest = definitions.put(first, data);
        var oldParent = parents.put(
                guideId,
                JsonUtils.decode(
                        "{id:%d,subQuests:[{subId:%d,order:1}]}".formatted(guideId, first),
                        MainQuestData.class));
        try {
            var player = new TestWorld.TestPlayer();
            player.getOpenStates().put(openState, 1);
            var manager = player.getQuestManager();
            var guide = new GameMainQuest(player, guideId);
            var calls = new AtomicInteger();
            var step = new GameQuest(guide, data) {
                @Override
                public void start() {
                    calls.incrementAndGet();
                    setState(QUEST_STATE_UNFINISHED);
                }
            };
            guide.getChildQuests().put(first, step);
            manager.getMainQuests().put(guideId, guide);
            player.level = 58;
            manager.offerReputationGuides();
            assertEquals(0, calls.get());
            completeStory(player, storyId);
            player.level = 24;
            manager.offerReputationGuides();
            assertEquals(0, calls.get());
            player.level = 25;
            if (guideId == 70650) {
                manager.triggerEvent(QuestContent.QUEST_CONTENT_PARENT_QUEST_STATE_EQUAL, "", storyId);
            } else {
                manager.offerReputationGuides();
            }
            assertEquals(1, calls.get());
            assertEquals(QUEST_STATE_UNFINISHED, step.getState());
            assertNull(guide.resumeOnLogin());
            manager.offerReputationGuides();
            step.setState(QUEST_STATE_FINISHED);
            manager.offerReputationGuides();
            assertEquals(1, calls.get());
        } finally {
            if (oldQuest == null) definitions.remove(first);
            else definitions.put(first, oldQuest);
            if (oldParent == null) parents.remove(guideId);
            else parents.put(guideId, oldParent);
        }
    }
}
