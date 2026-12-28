package emu.grasscutter.game.quest;

import static emu.grasscutter.config.Configuration.*;
import static emu.grasscutter.game.quest.enums.QuestContent.*;
import static emu.grasscutter.game.quest.enums.QuestState.*;
import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.binout.MainQuestData;
import emu.grasscutter.data.excels.quest.QuestData;
import emu.grasscutter.game.quest.content.ContentCurrentState;
import emu.grasscutter.game.quest.content.ContentSnezhnayaReset;
import emu.grasscutter.game.quest.enums.QuestCond;
import emu.grasscutter.game.world.TestWorld;
import emu.grasscutter.utils.JsonUtils;
import emu.grasscutter.utils.Utils;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
class SnezhnayaQuestsTest {
    @Test
    void onlyEarnedOpenersStartAndNeitherEventReplaysAnActiveStep() {
        var enabled = GAME_OPTIONS.questing.enabled;
        var scripts = SERVER.game.enableScriptInBigWorld;
        try {
            GAME_OPTIONS.questing.enabled = SERVER.game.enableScriptInBigWorld = true;
            checkStart(7015, 701518, 7009, true);
            checkStart(77102, 7710201, 77110, false);
        } finally {
            GAME_OPTIONS.questing.enabled = enabled;
            SERVER.game.enableScriptInBigWorld = scripts;
        }
    }

    private void checkStart(int parent, int first, int previous, boolean story) {
        var definitions = GameData.getQuestDataMap();
        var parents = GameData.getMainQuestDataMap();
        var data = JsonUtils.decode("""
                {mainId:%d,subId:%d,order:1,acceptCond:[{type:QUEST_COND_STATE_EQUAL,param:[0,3]}],
                 finishCond:[{type:QUEST_CONTENT_COMPLETE_TALK,param:[7710207,0]}],failCond:[]}
                """.formatted(parent, first), QuestData.class);
        var oldData = definitions.put(first, data);
        var oldParent = parents.put(parent, JsonUtils.decode(
                "{id:%d,subQuests:[{subId:%d,order:1}]}".formatted(parent, first), MainQuestData.class));
        try {
            var player = new TestWorld.TestPlayer();
            var manager = player.getQuestManager();
            var target = new GameMainQuest(player, parent);
            var calls = new AtomicInteger();
            target.getChildQuests().put(first, new GameQuest(target, data) {
                @Override public void start() {
                    calls.incrementAndGet();
                    setState(QUEST_STATE_UNFINISHED);
                }
            });
            manager.getMainQuests().put(parent, target);
            Runnable offer = story ? () -> SnezhnayaQuests.offerStory(manager)
                    : () -> SnezhnayaQuests.onInteraction(manager, QUEST_CONTENT_COMPLETE_TALK, 7710207);
            player.level = 18;
            offer.run();
            assertEquals(0, calls.get());
            manager.getMainQuests().put(previous, new GameMainQuest(player, previous) {
                @Override public boolean isFinished() { return true; }
            });
            if (story) {
                player.level = 17;
                offer.run();
                player.level = 18;
            } else {
                SnezhnayaQuests.onInteraction(manager, QUEST_CONTENT_FINISH_PLOT, 7710207);
                SnezhnayaQuests.onInteraction(manager, QUEST_CONTENT_COMPLETE_TALK, 7710208);
            }
            assertEquals(0, calls.get());
            offer.run();
            offer.run();
            assertEquals(1, calls.get());
        } finally {
            if (oldData == null) definitions.remove(first);
            else definitions.put(first, oldData);
            if (oldParent == null) parents.remove(parent);
            else parents.put(parent, oldParent);
        }
    }

    @Test
    void recoverBinConditionsAndReindexWithoutOverwritingAnExistingCondition() {
        var definitions = GameData.getQuestDataMap();
        var index = GameData.getBeginCondQuestMap();
        var zero = QuestData.questConditionKey(QuestCond.QUEST_COND_STATE_EQUAL, 0, "");
        var key = QuestData.questConditionKey(QuestCond.QUEST_COND_STATE_EQUAL, 703721, "");
        var oldZero = index.put(zero, new ArrayList<>());
        var oldKey = index.put(key, new ArrayList<>());
        var saved = new ArrayList<QuestData>();
        try {
            for (int id : List.of(703721, 703722)) {
                var data = JsonUtils.decode("""
                        {mainId:7037,subId:%d,acceptCond:[{type:QUEST_COND_STATE_EQUAL,param:[0,3]}],
                         finishCond:%s,failCond:[],beginExec:[],finishExec:[],failExec:[]}
                        """.formatted(id, id == 703721
                                ? "[{type:QUEST_CONTENT_COMPLETE_TALK,param:[703721,0]}]" : "[]"),
                        QuestData.class);
                saved.add(definitions.put(id, data));
                data.onLoad();
            }
            var parent = JsonUtils.decode("""
                    {id:7037,subQuests:[
                      {order:26,subId:703722,finishParent:true,
                       finishCond:[{type:QUEST_CONTENT_COMPLETE_TALK,param:[703722,0]}],
                       failCond:[{type:QUEST_CONTENT_LEAVE_SCENE,param:[1162,0]}]},
                      {order:25,subId:703721,finishCond:[{type:QUEST_CONTENT_FINISH_PLOT,param:[9,0]}]}]}
                    """, MainQuestData.class);
            parent.onLoad();
            parent.onLoad();
            var end = definitions.get(703722);
            assertEquals(List.of(definitions.get(703721)), index.get(zero));
            assertEquals(List.of(end), index.get(key));
            assertTrue(end.isFinishParent());
            assertEquals(703722, end.getFinishCond().getFirst().getParam()[0]);
            assertEquals(QUEST_CONTENT_LEAVE_SCENE, end.getFailCond().getFirst().getType());
            assertEquals(QUEST_CONTENT_COMPLETE_TALK, definitions.get(703721).getFinishCond().getFirst().getType());
        } finally {
            for (int i = 0; i < saved.size(); i++) {
                if (saved.get(i) == null) definitions.remove(703721 + i);
                else definitions.put(703721 + i, saved.get(i));
            }
            if (oldZero == null) index.remove(zero);
            else index.put(zero, oldZero);
            if (oldKey == null) index.remove(key);
            else index.put(key, oldKey);
        }
    }

    @Test
    void trainRequiresACallWithinTheSpecifiedSceneAndRadius() {
        var gate = JsonUtils.decode("""
                {type:QUEST_CONTENT_CALL_PLAYER_TRAIN_IN_RANGE,param:[3,9],param_str:'[3_16407:100,200,300]'}
                """, QuestData.QuestContentCondition.class);
        var handler = new ContentCurrentState();
        int x = Float.floatToIntBits(100), y = Float.floatToIntBits(200), z = Float.floatToIntBits(300);
        assertFalse(handler.execute(null, gate, ""));
        assertFalse(handler.execute(null, gate, "", 2, x, y, z));
        assertFalse(handler.execute(null, gate, "", 3, Float.floatToIntBits(110), y, z));
        assertTrue(handler.execute(null, gate, "", 3, x, y, z));
        assertTrue(SnezhnayaQuests.keepTrainWidget(701211, 220133));
        assertFalse(SnezhnayaQuests.keepTrainWidget(701211, 220132));
        assertFalse(SnezhnayaQuests.keepTrainWidget(701212, 220133));
    }

    @Test
    void shadowsNeedsACompletedCheckpointFromAnEarlierServerDay() {
        var parent = new GameMainQuest(new TestWorld.TestPlayer(), 77659);
        var data = JsonUtils.decode("""
                {mainId:77659,subId:7765905,finishCond:[{type:QUEST_CONTENT_TIME_VAR_PASS_REFRESH_POLICY,
                 param:[77659,1],param_str:'200005'}],failCond:[]}
                """, QuestData.class);
        var wait = new GameQuest(parent, data);
        var checkpoint = new GameQuest(parent, JsonUtils.decode(
                "{mainId:77659,subId:7765904,finishCond:[],failCond:[]}", QuestData.class));
        parent.getChildQuests().put(7765904, checkpoint);
        var handler = new ContentSnezhnayaReset();
        var gate = data.getFinishCond().getFirst();
        assertFalse(handler.execute(wait, gate, ""));
        checkpoint.setState(QUEST_STATE_FINISHED);
        checkpoint.setFinishTime(Utils.getCurrentSeconds());
        assertFalse(handler.execute(wait, gate, ""));
        checkpoint.setFinishTime(Utils.getCurrentSeconds() - 86400);
        assertTrue(handler.execute(wait, gate, ""));
    }
}
