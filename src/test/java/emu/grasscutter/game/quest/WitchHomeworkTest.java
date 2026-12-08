package emu.grasscutter.game.quest;

import static emu.grasscutter.config.Configuration.GAME_OPTIONS;
import static emu.grasscutter.config.Configuration.SERVER;
import static emu.grasscutter.game.quest.enums.QuestState.*;
import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.common.PointData;
import emu.grasscutter.data.excels.ProudSkillData;
import emu.grasscutter.data.excels.avatar.AvatarData;
import emu.grasscutter.data.excels.avatar.AvatarSkillDepotData;
import emu.grasscutter.data.excels.quest.HexenzirkelTopicData;
import emu.grasscutter.data.excels.quest.QuestData;
import emu.grasscutter.game.avatar.Avatar;
import emu.grasscutter.game.entity.EntityAvatar;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.player.TeamManager;
import emu.grasscutter.game.quest.content.ContentCompleteTalk;
import emu.grasscutter.game.quest.enums.QuestCond;
import emu.grasscutter.game.world.Position;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.proto.AvatarSkillDepotChangeNotifyOuterClass.AvatarSkillDepotChangeNotify;
import emu.grasscutter.server.packet.send.PacketAvatarSkillDepotChangeNotify;
import emu.grasscutter.server.packet.send.PacketProudSkillChangeNotify;
import emu.grasscutter.utils.JsonUtils;
import java.util.ArrayList;
import java.util.List;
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
                "{questId:1001001,avatarId:10000029,JIOBOGGBONI:70,ILADHBPPBNA:[6017]}", HexenzirkelTopicData.class));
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
    void repeatedLoginKeepsHomeworkProgressWithoutRestartingTheQuest() {
        var player = new Player();
        var parent = new GameMainQuest(player, 10010) {
            @Override
            public List<Position> rewind() {
                throw new AssertionError("An accepted homework quest must not be rewound at login");
            }
        };
        var data = JsonUtils.decode(
                """
                {subId:1001001,mainId:10010,
                 finishCond:[{type:QUEST_CONTENT_ADD_QUEST_PROGRESS,param:[1,2]}],
                 failCond:[]}
                """,
                QuestData.class);
        var quest = new GameQuest(parent, data);
        quest.setState(QUEST_STATE_UNFINISHED);
        quest.setAcceptTime(123);
        quest.setStartTime(124);
        quest.setFinishProgress(0, 1);
        parent.getChildQuests().put(1001001, quest);
        var definitions = GameData.getQuestDataMap();
        var topics = GameData.getHexenzirkelTopicDataMap();
        var oldDefinition = definitions.put(1001001, data);
        var oldTopic = topics.put(1001001, JsonUtils.decode(
                "{questId:1001001,avatarId:10000029}", HexenzirkelTopicData.class));
        try {
            assertNull(parent.resumeOnLogin());
            assertNull(parent.resumeOnLogin());
            assertEquals(QUEST_STATE_UNFINISHED, quest.getState());
            assertEquals(123, quest.getAcceptTime());
            assertEquals(124, quest.getStartTime());
            assertArrayEquals(new int[] {1}, quest.getFinishProgressList());
        } finally {
            if (oldDefinition == null) definitions.remove(1001001);
            else definitions.put(1001001, oldDefinition);
            if (oldTopic == null) topics.remove(1001001);
            else topics.put(1001001, oldTopic);
        }
    }

    @Test
    void sucroseFinalDialogueUnlocksAndSendsTheProudSkill() throws Exception {
        var packets = new ArrayList<BasePacket>();
        var player = new Player() {
            private final TeamManager team = new TeamManager(this);

            @Override
            public TeamManager getTeamManager() {
                return team;
            }

            @Override
            public void sendPacket(BasePacket packet) {
                packets.add(packet);
            }
        };
        var depot = JsonUtils.decode(
                """
                {id:4301,skills:[],talents:[431],specialProudSkillOpens:[
                  {proudSkillGroupId:4351,LOFMEPDPLBL:[1000911]}]}
                """,
                AvatarSkillDepotData.class);
        depot.onLoad();
        var data = JsonUtils.decode(
                """
                {id:10000043,iconName:'UI_AvatarIcon_Sucrose',skillDepotId:4301,
                 tags:['AVATAR_TAG_HEXENZIRKEL'],propGrowCurves:[]}
                """,
                AvatarData.class);
        var skill = JsonUtils.decode(
                "{proudSkillId:435101,openConfig:'Sucrose_Hexenzirkel_1',addProps:[]}",
                ProudSkillData.class);
        var talk = JsonUtils.decode(
                """
                {subId:1000911,mainId:10009,finishParent:true,failCond:[],
                 finishCond:[{type:QUEST_CONTENT_COMPLETE_TALK,param:[1000911,0]}]}
                """,
                QuestData.class);
        var depots = GameData.getAvatarSkillDepotDataMap();
        var skills = GameData.getProudSkillDataMap();
        var quests = GameData.getQuestDataMap();
        var previousDepot = depots.put(4301, depot);
        var previousSkill = skills.put(435101, skill);
        var previousQuest = quests.put(1000911, talk);
        try {
            var parent = new GameMainQuest(player, 10009);
            var quest = new GameQuest(parent, talk);
            parent.getChildQuests().put(1000911, quest);
            player.getQuestManager().getMainQuests().put(10009, parent);
            quest.setState(QUEST_STATE_UNFINISHED);
            data.onLoad();
            var sucrose = new Avatar(data);
            sucrose.setOwner(player);
            player.getAvatars().getAvatars().put(10000043, sucrose);
            var condition = talk.getFinishCond().getFirst();
            var dialogue = new ContentCompleteTalk();

            assertFalse(dialogue.execute(quest, condition, "", 1000909));
            WitchHomework.onQuestFinished(player, 1000910);
            assertFalse(sucrose.getProudSkillList().contains(435101));
            assertFalse(WitchHomework.isHexerei(sucrose));
            assertTrue(sucrose.toProto().getSpecialProudSkillListList().isEmpty());

            assertTrue(talk.isFinishParent());
            assertTrue(dialogue.execute(quest, condition, "", 1000911));
            quest.setState(QUEST_STATE_FINISHED);
            WitchHomework.onQuestFinished(player, 1000911);
            assertTrue(sucrose.getProudSkillList().contains(435101));
            assertTrue(WitchHomework.isHexerei(sucrose));
            assertEquals(1, packets.stream().filter(PacketProudSkillChangeNotify.class::isInstance).count());
            var update = packets.stream().filter(PacketAvatarSkillDepotChangeNotify.class::isInstance)
                    .findFirst().orElseThrow();
            assertEquals(List.of(435101),
                    AvatarSkillDepotChangeNotify.parseFrom(update.getData()).getSpecialProudSkillListList());
            sucrose.recalcStats();
            var loginInfo = sucrose.toProto();
            assertEquals(List.of(435101), loginInfo.getSpecialProudSkillListList());
            assertFalse(loginInfo.getInherentProudSkillListList().contains(435101));
        } finally {
            if (previousDepot == null) depots.remove(4301);
            else depots.put(4301, previousDepot);
            if (previousSkill == null) skills.remove(435101);
            else skills.put(435101, previousSkill);
            if (previousQuest == null) quests.remove(1000911);
            else quests.put(1000911, previousQuest);
        }
    }

    @Test
    void nicoleTemporarilyExposesTheChessPointAndPreservesAnExistingIslandTag() {
        var player = new Player();
        var quests = GameData.getQuestDataMap();
        var first = quest(player, 76159, 7615901);
        var parent = first.getMainQuest();
        var nextData = JsonUtils.decode("{subId:7615902,mainId:76159,finishCond:[],failCond:[]}", QuestData.class);
        var second = new GameQuest(parent, nextData);
        parent.getChildQuests().put(7615902, second);
        var oldFirst = quests.put(7615901, first.getQuestData());
        var oldSecond = quests.put(7615902, nextData);
        try {
            first.setState(QUEST_STATE_UNFINISHED);
            assertTrue(NicoleHomework.hasTemporaryChessPoint(player, 3, 1576));
            assertFalse(NicoleHomework.hasTemporaryChessPoint(player, 3, 1577));
            assertFalse(NicoleHomework.hasTemporaryChessPoint(player, 20354, 1576));
            assertEquals(java.util.Set.of(190), NicoleHomework.sceneTags(player, 3));
            assertFalse(player.getSceneTags().containsKey(3));
            assertFalse(player.getUnlockedScenePoints(3).contains(1576));

            first.setState(QUEST_STATE_FINISHED);
            second.setState(QUEST_STATE_UNFINISHED);
            assertFalse(NicoleHomework.hasTemporaryChessPoint(player, 3, 1576));
            assertTrue(NicoleHomework.sceneTags(player, 3).contains(190));
            second.setState(QUEST_STATE_FINISHED);
            assertFalse(NicoleHomework.sceneTags(player, 3).contains(190));

            player.getSceneTags().put(3, java.util.Set.of(190));
            assertTrue(NicoleHomework.sceneTags(player, 3).contains(190));
        } finally {
            if (oldFirst == null) quests.remove(7615901);
            else quests.put(7615901, oldFirst);
            if (oldSecond == null) quests.remove(7615902);
            else quests.put(7615902, oldSecond);
        }
    }

    @Test
    void topicReadsTheSevenTwoCharacterLevelRequirement() {
        var topic = JsonUtils.decode(
                """
                {"questId":1000601,"avatarId":10000123,"JIOBOGGBONI":70,"ILADHBPPBNA":[16004]}
                """,
                HexenzirkelTopicData.class);
        assertEquals(1000601, topic.getId());
        assertEquals(10000123, topic.getAvatarId());
        assertEquals(70, topic.getRequiredAvatarLevel());
    }

    @Test
    void dungeonDoorsMatchTheAuthoredQuestObjectiveAndPoint() {
        int[][] destinations = {
            {1000316, 1766, 1277, 20299}, {1000404, 1798, 1278, 20300},
            {1000607, 1797, 1280, 20302},
            {1000812, 1809, 1279, 20301}, {1000810, 1809, 1279, 20301}, {1000811, 1809, 1279, 20301},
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
