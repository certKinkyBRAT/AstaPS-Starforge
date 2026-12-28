package emu.grasscutter.game.quest;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.binout.MainQuestData;
import emu.grasscutter.data.excels.quest.QuestData;
import emu.grasscutter.game.quest.content.ContentAvatarRenameComplete;
import emu.grasscutter.game.quest.enums.*;
import emu.grasscutter.game.world.TestWorld;
import emu.grasscutter.net.proto.QuestRenameAvatarReqOuterClass.QuestRenameAvatarReq;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
class SumeruStoryTest {
    private static QuestData row(int step, int previous, String key) {
        return new Gson().fromJson("""
                {mainId:%d,subId:%d,acceptCond:[{type:QUEST_COND_STATE_EQUAL,param:[%d,3]}],
                 finishCond:[{type:QUEST_CONTENT_LUA_NOTIFY,param:[0,0],param_str:'%s'}],
                 beginExec:[],finishExec:[],failExec:[],failCond:[]}
                """.formatted(step / 100, step, previous, key), QuestData.class);
    }

    @Test
    void openingRequiresBothStoriesAndAdventureRank() {
        var player = new TestWorld.TestPlayer();
        var manager = player.getQuestManager();
        var entry = new SumeruStory.Entry(3000, 35, 8007, 2021);
        for (int id : new int[] {2021, 8007}) {
            assertFalse(entry.eligible(manager));
            manager.getMainQuests().put(id, new GameMainQuest(player, id) {
                @Override public boolean isFinished() { return true; }
            });
        }
        player.level = 34;
        assertFalse(entry.eligible(manager));
        player.level = 35;
        assertTrue(entry.eligible(manager));
    }

    @Test
    void brokenGatesAreNarrowlyRepaired() {
        for (int[] item : new int[][] {
                {301917, 0, 301915, 3}, {301917, 881, 881, 3},
                {302901, 302921, 302921, 2}, {303102, 303125, 303116, 3},
                {302210, 302249, 302209, 3}, {7305509, 0, 7305507, 3},
                {7320706, 7320709, 7320709, 2}, {7328130, 7328103, 7328129, 2},
                {7328118, 7328139, 7328117, 3}, {7302404, 7302403, 7302402, 3}, {7305501, 0, 0, 3}}) {
            var data = row(item[0], item[1], "");
            SumeruStory.repairGate(data);
            assertArrayEquals(new int[] {item[2], item[3]}, data.getAcceptCond().getFirst().getParam());
        }
    }

    @Test
    void suiteFallbackRespectsNativeBeginCleanupAndItems() {
        var data = row(300603, 300602, "13330416001");
        var bin = new Gson().fromJson("""
                {finishExec:[{type:QUEST_EXEC_UNREGISTER_DYNAMIC_GROUP,param:['133304160','1']}],
                 gainItems:[{itemId:120016,itemCount:1}],finishParent:true}
                """, MainQuestData.SubQuestData.class);
        data.applyFrom(bin);
        assertArrayEquals(new String[] {"3","133304160,1"}, data.getBeginExec().getFirst().getParam());
        assertEquals(1, data.getFinishExec().size());
        assertEquals(QuestExec.QUEST_EXEC_UNREGISTER_DYNAMIC_GROUP, data.getFinishExec().getFirst().getType());
        assertTrue(data.isFinishParent());
        assertEquals(120016, data.getGainItems().getFirst().getId());
        var nativeRow = row(300603, 300602, "13330416001");
        var nativeAction = new QuestData.QuestExecParam();
        nativeAction.setType(QuestExec.QUEST_EXEC_REGISTER_DYNAMIC_GROUP);
        nativeRow.getBeginExec().add(nativeAction);
        assertSame(nativeAction, SumeruEncounters.begin(nativeRow).getFirst());
        assertTrue(SumeruEncounters.begin(row(300603, 300602, "different")).isEmpty());
    }

    @Test
    void sharedClearKeyRequiresTheActualGroupReport() {
        var data = row(800922, 800917, "13330272802");
        SumeruStory.repairGate(data);
        assertEquals("13330272801", data.getFinishCond().getFirst().getParamStr());
        var changed = row(800922, 800917, "future");
        SumeruStory.repairGate(changed);
        assertEquals("future", changed.getFinishCond().getFirst().getParamStr());
    }

    @Test
    void nameCheckAndInactiveRequestsCannotGrantCredit() {
        var player = new TestWorld.TestPlayer();
        var parent = new GameMainQuest(player, 3032);
        parent.setAddedByCommand(true);
        var data = row(303202, 303201, "");
        var condition = data.getFinishCond().getFirst();
        condition.setType(QuestContent.QUEST_CONTENT_AVATAR_RENAME_COMPLETE);
        condition.setParam(new int[] {1, 0});
        var quest = new GameQuest(parent, data);
        parent.getChildQuests().put(303202, quest);
        player.getQuestManager().getMainQuests().put(3032, parent);
        var map = GameData.getQuestDataMap();
        var old = map.put(303202, data);
        try {
            var request = QuestRenameAvatarReq.newBuilder().setRenameId(1).setAvatarName("Kaze").setIsCheck(true);
            assertEquals(Retcode.RET_RENAME_INVALID_QUEST_STATE, WandererRename.validate(player, request.build()));
            quest.setState(QuestState.QUEST_STATE_UNFINISHED);
            assertEquals(Retcode.RET_SUCC, WandererRename.validate(player, request.build()));
            WandererRename.handle(player, request.build());
            assertNull(player.getWandererName());
            assertEquals(Retcode.RET_NICKNAME_IS_EMPTY,
                    WandererRename.validate(player, request.setAvatarName(" ").build()));
            assertEquals(Retcode.RET_RENAME_INVALID_QUEST_STATE,
                    WandererRename.validate(player, request.setRenameId(3).setAvatarName("Kaede").build()));
            var handler = new ContentAvatarRenameComplete();
            assertFalse(handler.execute(quest, condition, "", 1));
            player.setWandererName("Kaze");
            assertFalse(handler.execute(quest, condition, "", 3));
            assertTrue(handler.execute(quest, condition, "", 1));
            quest.setState(QuestState.QUEST_STATE_FINISHED);
            assertFalse(handler.execute(quest, condition, "", 1));
        } finally {
            if (old == null) map.remove(303202);
            else map.put(303202, old);
        }
    }

    @Test
    void riddleChestsWaitForThePreviousCallback() {
        var third = row(7350209, 7350208, "");
        SumeruStory.repairGate(third);
        assertArrayEquals(new int[] {7350204, 3}, third.getAcceptCond().getFirst().getParam());
        assertArrayEquals(new String[] {"1073", "201073002,2"},
                SumeruEncounters.begin(third).getFirst().getParam());
        var fourth = row(7350210, 7350209, "");
        SumeruStory.repairGate(fourth);
        assertArrayEquals(new int[] {7350205, 3}, fourth.getAcceptCond().getFirst().getParam());
        assertArrayEquals(new String[] {"3", "133302266,2"},
                SumeruEncounters.begin(fourth).getFirst().getParam());
    }

    @Test
    void staticViewsRequiresTheSeedAndKeepsTheFinalConversation() {
        var seed = row(7309901, 0, "");
        seed.getFinishCond().clear();
        var gate = SumeruStory.collectionConditions(seed).getFirst();
        assertEquals(QuestContent.QUEST_CONTENT_ITEM_NUM_GREATER, gate.getType());
        assertArrayEquals(new int[] {101643, 0}, gate.getParam());
        var end = row(7309905, 0, "native");
        SumeruStory.repairGate(end);
        assertArrayEquals(new int[] {7309903, 3}, end.getAcceptCond().getFirst().getParam());
        assertSame(end.getFinishCond(), SumeruStory.collectionConditions(end));
        assertArrayEquals(new String[] {"3", "133301172,1"},
                SumeruEncounters.begin(row(7309702, 7309701, "")).getFirst().getParam());
    }

    @Test
    void dreamStonesOnlyUseTheirOwnLevelTags() {
        assertSame(SumeruDream.VANARANA, SumeruDream.forGroup(133301306));
        assertSame(SumeruDream.CAVE, SumeruDream.forTag(55));
        assertSame(SumeruDream.GARDEN, SumeruDream.forTag(58));
        assertEquals("3.0_Reality", SumeruDream.VANARANA.nameOf(39));
        assertEquals("", SumeruDream.CAVE.nameOf(39));
        assertNull(SumeruDream.forGroup(220127002));
        assertNull(SumeruDream.forTag(0));
    }

    @Test
    void finaleAndActRewardsStayOnTheParent() {
        for (int id : new int[] {3006,3012,3018,3021,3032,8012})
            assertEquals(10, QuestFateRewards.count(id));
        assertEquals(50, QuestFateRewards.count(3026));
        assertEquals(0, QuestFateRewards.count(3013));
        assertEquals(0, QuestFateRewards.count(73055));
    }
}
