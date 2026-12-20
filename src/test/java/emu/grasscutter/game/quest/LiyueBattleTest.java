package emu.grasscutter.game.quest;

import static emu.grasscutter.config.Configuration.*;
import static emu.grasscutter.game.quest.enums.QuestState.*;
import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.binout.MainQuestData;
import emu.grasscutter.data.excels.quest.QuestData;
import emu.grasscutter.game.props.SceneType;
import emu.grasscutter.game.quest.content.ContentInteractGadget;
import emu.grasscutter.game.quest.enums.QuestExec;
import emu.grasscutter.game.world.*;
import emu.grasscutter.scripts.data.SceneGroup;
import emu.grasscutter.utils.JsonUtils;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
class LiyueBattleTest {
    private static QuestData hunter() {
        return JsonUtils.decode("""
                {mainId:1003,subId:100314,acceptCond:[],failCond:[],beginExec:[{}],
                 finishCond:[{type:'QUEST_CONTENT_CLEAR_GROUP_MONSTER',param:[133104424,0]}],
                 finishExec:[{type:'QUEST_EXEC_REFRESH_GROUP_SUITE',param:['3','133104424,3']}]}
                """, QuestData.class);
    }

    @Test
    void missingBattleStartUsesQuestSuiteOnceAndKeepsNativeCleanup() {
        var data = hunter();
        var bin = JsonUtils.decode("{subId:100314,isRewind:true}", MainQuestData.SubQuestData.class);
        data.applyFrom(bin);
        data.applyFrom(bin);
        assertTrue(data.isRewind());
        assertEquals(1, data.getBeginExec().size());
        assertEquals(QuestExec.QUEST_EXEC_REFRESH_GROUP_SUITE, data.getBeginExec().getFirst().getType());
        assertArrayEquals(new String[] {"3", "133104424,2"}, data.getBeginExec().getFirst().getParam());
        assertEquals("133104424,3", data.getFinishExec().getFirst().getParam()[1]);
        var other = hunter();
        other.getFinishCond().getFirst().setParam(new int[] {123, 0});
        other.applyFrom(bin);
        assertTrue(other.getBeginExec().isEmpty());
    }

    @Test
    void hunterIsOnlyAvailableDuringCombatIncludingLoginWithAnEmptySavedSuite() {
        boolean scripts = SERVER.game.enableScriptInBigWorld;
        boolean questing = GAME_OPTIONS.questing.enabled;
        try {
            SERVER.game.enableScriptInBigWorld = false;
            var player = new TestWorld.TestPlayer();
            var scene = new TestWorld.TestScene(TestWorld.create(player), 3, SceneType.SCENE_WORLD);
            SERVER.game.enableScriptInBigWorld = true;
            GAME_OPTIONS.questing.enabled = true;
            int group = LiyueSceneGroupRecovery.WANGSHU_HUNTER;
            var instance = new SceneGroupInstance(SceneGroup.of(group), player);
            var main = new GameMainQuest(player, 1003);
            player.getQuestManager().getMainQuests().put(1003, main);
            var battle = new GameQuest(main, hunter());
            main.getChildQuests().put(100314, battle);
            assertFalse(OpenWorldSpawnHelper.maySpawnMonster(scene, group, 424001, 24010201));
            instance.getDeadEntities().add(424001);
            battle.setState(QUEST_STATE_UNFINISHED);
            assertEquals(2, LiyueSceneGroupRecovery.selectSuite(scene, instance));
            assertTrue(OpenWorldSpawnHelper.maySpawnMonster(scene, group, 424001, 24010201));
            assertFalse(LiyueSceneGroupRecovery.isActiveBattle(scene, 133107922));
            assertFalse(LiyueSceneGroupRecovery.isActiveBattle(scene, 133104425));
            instance.setActiveSuiteId(2);
            battle.setState(QUEST_STATE_FINISHED);
            assertEquals(3, LiyueSceneGroupRecovery.selectSuite(scene, instance));
            assertFalse(OpenWorldSpawnHelper.maySpawnMonster(scene, group, 424001, 24010201));
        } finally {
            SERVER.game.enableScriptInBigWorld = scripts;
            GAME_OPTIONS.questing.enabled = questing;
        }
    }

    @Test
    void wolvendomCluesAreNotInterchangeable() {
        var data = JsonUtils.decode("""
                {mainId:18000,subId:1800012,failCond:[],
                 finishCond:[{type:'QUEST_CONTENT_INTERACT_GADGET',param:[71700740,0]}]}
                """, QuestData.class);
        var clue = new GameQuest(new GameMainQuest(new TestWorld.TestPlayer(), 18000), data);
        var cond = data.getFinishCond().getFirst();
        var handler = new ContentInteractGadget();
        assertTrue(handler.execute(clue, cond, "", 71700740));
        assertTrue(handler.execute(clue, cond, "", 70710243));
        assertFalse(handler.execute(clue, cond, "", 70710245));
        assertFalse(handler.execute(clue, cond, ""));
        assertFalse(handler.execute(new GameQuest(), cond, "", 70710243));
    }
}
