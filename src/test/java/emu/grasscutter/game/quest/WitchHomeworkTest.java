package emu.grasscutter.game.quest;

import static emu.grasscutter.config.Configuration.GAME_OPTIONS;
import static emu.grasscutter.config.Configuration.SERVER;
import static emu.grasscutter.game.quest.enums.QuestState.*;
import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.common.PointData;
import emu.grasscutter.data.excels.avatar.AvatarData;
import emu.grasscutter.data.excels.avatar.AvatarSkillDepotData;
import emu.grasscutter.data.excels.quest.HexenzirkelTopicData;
import emu.grasscutter.data.excels.quest.QuestData;
import emu.grasscutter.game.avatar.Avatar;
import emu.grasscutter.game.entity.EntityAvatar;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.player.TeamManager;
import emu.grasscutter.game.quest.enums.QuestCond;
import emu.grasscutter.utils.JsonUtils;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
class WitchHomeworkTest {
    @Test
    void flattenedHandoffsIndexAgainstTheRealPredecessors() {
        int[][] handoffs = {
            {7069001, 39604},
            {1000704, 1000701},
            {1000708, 1000710},
            {1001003, 1001001},
            {1000905, 1000903},
            {1000908, 1000905}
        };
        var index = GameData.getBeginCondQuestMap();
        for (int[] handoff : handoffs) {
            var data = JsonUtils.decode(
                    """
                    {
                      "subId":%d, "mainId":%d,
                      "acceptCond":[{"type":"QUEST_COND_STATE_EQUAL","param":[0,3]}],
                      "finishCond":[], "failCond":[], "beginExec":[], "finishExec":[], "failExec":[]
                    }
                    """.formatted(handoff[0], handoff[0] / 100),
                    QuestData.class);
            var key = QuestData.questConditionKey(QuestCond.QUEST_COND_STATE_EQUAL, handoff[1], "");
            try {
                data.onLoad();
                assertArrayEquals(new int[] {handoff[1], 3}, data.getAcceptCond().getFirst().getParam());
                assertTrue(index.get(key).contains(data));
            } finally {
                var indexed = index.get(key);
                if (indexed != null) {
                    indexed.remove(data);
                    if (indexed.isEmpty()) index.remove(key);
                }
            }
        }
    }

    @Test
    void dictionaryParentIdStartsItsEligibleHomeworkOnlyOnce() {
        var definitions = GameData.getQuestDataMap();
        var topics = GameData.getHexenzirkelTopicDataMap();
        boolean scripts = SERVER.game.enableScriptInBigWorld;
        boolean enabled = GAME_OPTIONS.questing.enabled;
        var player = new Player();
        var intro = quest(player, 70690, 7069001);
        var starter = quest(player, 10010, 1001001);
        var oldIntro = definitions.put(7069001, intro.getQuestData());
        var oldStarter = definitions.put(1001001, starter.getQuestData());
        var oldTopic = topics.put(1001001, JsonUtils.decode(
                "{questId:1001001,avatarId:10000029,JIOBOGGBONI:70}", HexenzirkelTopicData.class));
        var startCalls = new java.util.concurrent.atomic.AtomicInteger();
        var testQuest = new GameQuest(starter.getMainQuest(), starter.getQuestData()) {
            @Override
            public void start() {
                startCalls.incrementAndGet();
                setState(QUEST_STATE_UNFINISHED);
            }
        };
        starter.getMainQuest().getChildQuests().put(1001001, testQuest);
        try {
            GAME_OPTIONS.questing.enabled = true;
            SERVER.game.enableScriptInBigWorld = true;
            assertFalse(WitchHomework.acceptFromDictionary(player, 10010));
            intro.setState(QUEST_STATE_FINISHED);
            assertFalse(WitchHomework.acceptFromDictionary(player, 10010));
            var klee = new Avatar();
            klee.setLevel(69);
            player.getAvatars().getAvatars().put(10000029, klee);
            assertFalse(WitchHomework.acceptFromDictionary(player, 10010));
            klee.setLevel(70);
            assertFalse(WitchHomework.acceptFromDictionary(player, 1001001));
            assertTrue(WitchHomework.acceptFromDictionary(player, 10010));
            testQuest.setState(QUEST_STATE_FINISHED);
            assertTrue(WitchHomework.acceptFromDictionary(player, 10010));
            assertEquals(1, startCalls.get());
        } finally {
            if (oldStarter == null) definitions.remove(1001001);
            else definitions.put(1001001, oldStarter);
            if (oldIntro == null) definitions.remove(7069001);
            else definitions.put(7069001, oldIntro);
            if (oldTopic == null) topics.remove(1001001);
            else topics.put(1001001, oldTopic);
            SERVER.game.enableScriptInBigWorld = scripts;
            GAME_OPTIONS.questing.enabled = enabled;
        }
    }

    @Test
    void topicReadsTheSevenTwoLevelAndStoryPrerequisites() {
        var topic = JsonUtils.decode(
                """
                {"questId":1000601,"avatarId":10000123,"JIOBOGGBONI":70,"ILADHBPPBNA":[16004]}
                """,
                HexenzirkelTopicData.class);
        assertEquals(1000601, topic.getId());
        assertEquals(10000123, topic.getAvatarId());
        assertEquals(70, topic.getRequiredAvatarLevel());
        assertArrayEquals(new int[] {16004}, topic.getRequiredMainQuestIds());
    }

    @Test
    void dungeonDoorsMatchTheAuthoredQuestObjectiveAndPoint() {
        int[][] destinations = {
            {1000404, 1798, 1278, 20300}, {1000607, 1797, 1280, 20302},
            {7009204, 2049, 1324, 20355}, {7009608, 2112, 1337, 20369},
            {7615905, 1998, 1323, 20354}
        };
        for (int[] door : destinations) {
            String objective = door[0] == 1000607
                    ? "{type:QUEST_CONTENT_ENTER_DUNGEON,param:[%d,%d],param_str:'3'}"
                            .formatted(door[2], door[1])
                    : "{type:QUEST_CONTENT_PRESENT_AT_SPECIFIC_SCENE,param:[%d,0]}"
                            .formatted(door[3]);
            var quest = JsonUtils.decode("{subId:%d,finishCond:[%s]}".formatted(door[0], objective),
                    QuestData.class);
            var point = JsonUtils.decode(
                    "{'$type':DungeonEntry,forbidSimpleUnlock:true,dungeonIds:[%d]}".formatted(door[2]),
                    PointData.class);
            assertTrue(WitchHomework.matchesDungeonEntrance(quest, point, door[3]));
            assertFalse(WitchHomework.matchesDungeonEntrance(quest, point, door[3] + 1));
        }
    }

    @Test
    void teamCountsOnlyDistinctUnlockedHexereiAndUpdatesWhenQuestStateChanges() {
        var player = new Player();
        var team = new TeamManager(player);
        var quests = GameData.getQuestDataMap();
        var ventiQuest = quest(player, 10007, 1000707);
        var razorQuest = quest(player, 10008, 1000806);
        var oldVenti = quests.put(1000707, ventiQuest.getQuestData());
        var oldRazor = quests.put(1000806, razorQuest.getQuestData());
        try {
            var venti = candidate(player, 10000022, 2251, 1000707);
            var razor = candidate(player, 10000020, 2051, 1000806);
            team.getActiveTeam().add(new EntityAvatar(venti));
            team.getActiveTeam().add(new EntityAvatar(razor));
            team.getActiveTeam().add(new EntityAvatar(razor));

            assertFalse(WitchHomework.isHexerei(venti));
            assertEquals(0, team.getHexereiLevel());
            ventiQuest.setState(QUEST_STATE_UNFINISHED);
            assertEquals(0, team.getHexereiLevel());
            ventiQuest.setState(QUEST_STATE_FINISHED);
            assertTrue(WitchHomework.isHexerei(venti));
            assertEquals(1, team.getHexereiLevel());
            razorQuest.setState(QUEST_STATE_FINISHED);
            assertEquals(2, team.getHexereiLevel());
            team.getActiveTeam().removeFirst();
            assertEquals(1, team.getHexereiLevel());
        } finally {
            if (oldVenti == null) quests.remove(1000707);
            else quests.put(1000707, oldVenti);
            if (oldRazor == null) quests.remove(1000806);
            else quests.put(1000806, oldRazor);
        }
    }

    private static GameQuest quest(Player player, int mainId, int subId) {
        var parent = new GameMainQuest(player, mainId);
        var data = JsonUtils.decode(
                "{subId:%d, mainId:%d, finishCond:[], failCond:[]}".formatted(subId, mainId),
                QuestData.class);
        var quest = new GameQuest(parent, data);
        parent.getChildQuests().put(subId, quest);
        player.getQuestManager().getMainQuests().put(mainId, parent);
        return quest;
    }

    private static Avatar candidate(Player owner, int avatarId, int skillGroup, int endQuest) {
        var data = JsonUtils.decode("{tags:['AVATAR_TAG_HEXENZIRKEL']}", AvatarData.class);
        var depot = JsonUtils.decode(
                """
                {"specialProudSkillOpens":[{"proudSkillGroupId":%d,"LOFMEPDPLBL":[%d]}]}
                """.formatted(skillGroup, endQuest),
                AvatarSkillDepotData.class);
        return new Avatar() {
            @Override
            public AvatarData getAvatarData() {
                return data;
            }

            @Override
            public AvatarSkillDepotData getSkillDepot() {
                return depot;
            }

            @Override
            public int getAvatarId() {
                return avatarId;
            }

            @Override
            public Player getPlayer() {
                return owner;
            }

            @Override
            public void setCurrentEnergy() {}
        };
    }
}
