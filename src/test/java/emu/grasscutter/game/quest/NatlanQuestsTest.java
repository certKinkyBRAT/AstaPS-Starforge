package emu.grasscutter.game.quest;

import static emu.grasscutter.config.Configuration.*;
import static emu.grasscutter.game.quest.enums.QuestState.*;
import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.binout.MainQuestData;
import emu.grasscutter.data.excels.GadgetData;
import emu.grasscutter.data.excels.quest.QuestData;
import emu.grasscutter.game.entity.GameEntity;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.SceneType;
import emu.grasscutter.game.quest.content.ContentMiscRenameComplete;
import emu.grasscutter.game.quest.content.ContentNatlanWar;
import emu.grasscutter.game.quest.enums.QuestContent;
import emu.grasscutter.game.world.TestWorld;
import emu.grasscutter.net.proto.SelectWorktopOptionReqOuterClass.SelectWorktopOptionReq;
import emu.grasscutter.utils.JsonUtils;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
class NatlanQuestsTest {
    private final boolean enabled = GAME_OPTIONS.questing.enabled;
    private final boolean scripts = SERVER.game.enableScriptInBigWorld;

    @BeforeEach
    void enable() {
        GAME_OPTIONS.questing.enabled = true;
        SERVER.game.enableScriptInBigWorld = true;
    }

    @AfterEach
    void reset() {
        GAME_OPTIONS.questing.enabled = enabled;
        SERVER.game.enableScriptInBigWorld = scripts;
    }

    private static QuestData data(int id, int previous, int talk) {
        return JsonUtils.decode("""
                {mainId:%d,subId:%d,order:1,
                acceptCond:[{type:QUEST_COND_STATE_EQUAL,param:[%d,3]}],
                finishCond:[{type:QUEST_CONTENT_COMPLETE_TALK,param:[%d,0]}],failCond:[]}
                """.formatted(id / 100, id, previous, talk), QuestData.class);
    }

    private static void complete(TestWorld.TestPlayer player, int parent) {
        player.getQuestManager().getMainQuests().put(parent, new GameMainQuest(player, parent) {
            @Override public boolean isFinished() { return true; }
        });
    }

    @Test
    void everyRequiredParentAndRankMustBeEarned() {
        for (var gate : NatlanQuests.GATES) {
            var player = new TestWorld.TestPlayer();
            player.level = 60;
            for (int id : gate.requires()) {
                assertFalse(gate.earned(player.getQuestManager()), "Early offer " + gate.parent());
                complete(player, id);
            }
            if (gate.rank() > 0) {
                player.level = gate.rank() - 1;
                assertFalse(gate.earned(player.getQuestManager()));
            }
            player.level = gate.rank();
            assertTrue(gate.earned(player.getQuestManager()));
        }
    }

    @Test
    void bedtimeStoryHandsOffAtRank28OnlyOnceEvenAfterRelog() {
        var first = data(500001, 0, 500001);
        var parents = GameData.getMainQuestDataMap();
        var rows = GameData.getQuestDataMap();
        var oldRow = rows.put(500001, first);
        var oldParent = parents.put(5000, JsonUtils.decode(
                "{id:5000,subQuests:[{subId:500001,order:1}]}", MainQuestData.class));
        try {
            var player = new TestWorld.TestPlayer();
            var manager = player.getQuestManager();
            var parent = new GameMainQuest(player, 5000);
            var starts = new AtomicInteger();
            var opening = new GameQuest(parent, first) {
                @Override public void start() {
                    starts.incrementAndGet();
                    setState(QUEST_STATE_UNFINISHED);
                }
            };
            parent.getChildQuests().put(500001, opening);
            manager.getMainQuests().put(5000, parent);
            player.level = 28;
            NatlanQuests.offer(manager);
            assertEquals(0, starts.get());
            player.level = 27;
            complete(player, 8021);
            NatlanQuests.offer(manager);
            assertEquals(0, starts.get());
            player.level = 28;
            manager.triggerEvent(QuestContent.QUEST_CONTENT_PARENT_QUEST_STATE_EQUAL, "", 8021);
            NatlanQuests.resume(manager);
            opening.setState(QUEST_STATE_FINISHED);
            NatlanQuests.offer(manager);
            assertEquals(1, starts.get());
        } finally {
            if (oldRow == null) rows.remove(500001); else rows.put(500001, oldRow);
            if (oldParent == null) parents.remove(5000); else parents.put(5000, oldParent);
        }
    }

    @Test
    void onlyKnownCyclicAndPlaceholderGatesChange() {
        NatlanQuests.CONTROLLERS.forEach((id, controller) -> {
            var row = data(id, controller, 1);
            NatlanQuests.repairGate(row);
            assertArrayEquals(new int[] {controller, 2}, row.getAcceptCond().getFirst().getParam());
            var custom = data(id, 12345, 1);
            NatlanQuests.repairGate(custom);
            assertArrayEquals(new int[] {12345, 3}, custom.getAcceptCond().getFirst().getParam());
        });
        var row = data(500210, 0, 500210);
        NatlanQuests.repairGate(row);
        assertArrayEquals(new int[] {500209, 3}, row.getAcceptCond().getFirst().getParam());
        var discarded = data(500305, 0, 500305);
        NatlanQuests.repairGate(discarded);
        assertArrayEquals(new int[] {0, 3}, discarded.getAcceptCond().getFirst().getParam());
    }

    @Test
    void aSharedTalkRequiresTheExactSavedConversationAndPreviousStep() {
        var parent = new GameMainQuest(new TestWorld.TestPlayer(), 5000);
        var before = new GameQuest(parent, data(500019, 500006, 500029));
        var after = new GameQuest(parent, data(500007, 500019, 500029));
        parent.getChildQuests().put(500019, before);
        after.setState(QUEST_STATE_UNFINISHED);
        assertEquals(0, NatlanQuests.sharedTalk(after));
        parent.getTalks().put(500029, new MainQuestData.TalkData(500029, ""));
        assertEquals(0, NatlanQuests.sharedTalk(after));
        before.setState(QUEST_STATE_FINISHED);
        assertEquals(500029, NatlanQuests.sharedTalk(after));
        after.setState(QUEST_STATE_FINISHED);
        assertEquals(0, NatlanQuests.sharedTalk(after));
    }

    @Test
    void hotspotRequiresASelectionThenArrivalInTheRightRegion() throws Exception {
        var previousCombat = GameData.getConfigGlobalCombat();
        var gadgets = GameData.getGadgetDataMap();
        var old = gadgets.put(70360003, JsonUtils.decode("{id:70360003,type:Worktop}", GadgetData.class));
        try {
            var player = new TestWorld.TestPlayer();
            var scene = new TestWorld.TestScene(TestWorld.create(player), 20238, SceneType.SCENE_WORLD) {
                @Override public synchronized void addEntity(GameEntity entity) {
                    getEntities().put(entity.getId(), entity);
                }
            };
            player.setScene(scene);
            player.setSceneLoadState(Player.SceneLoadState.LOADED);
            var handler = new ContentNatlanWar();
            var parent = new GameMainQuest(player, 5011) {
                @Override public void tryFinishSubQuests(QuestContent type, String str, int... args) {
                    for (var step : getActiveQuests()) {
                        var c = step.getQuestData().getFinishCond().getFirst();
                        if (c.getType() == type && handler.execute(step, c, str, args))
                            step.setState(QUEST_STATE_FINISHED);
                    }
                }
            };
            player.getQuestManager().getMainQuests().put(5011, parent);
            var select = new GameQuest(parent, JsonUtils.decode("""
                    {mainId:5011,subId:501129,finishCond:[
                    {type:QUEST_CONTENT_ABYSS_WAR_LEVEL_STATE_EQUAL,param:[1,3]}],failCond:[]}
                    """, QuestData.class));
            var arrive = new GameQuest(parent, JsonUtils.decode("""
                    {mainId:5011,subId:501132,finishCond:[
                    {type:QUEST_CONTENT_ABYSS_WAR_LIMIT_REIGON_STATE_EQUAL,param:[20238002,3]}],
                    guide:{guideScene:20238,param:['[20238_1:-1699.890,135.803,8674.450,0.000,243.216,0.000]']},
                    failCond:[]}
                    """, QuestData.class));
            parent.getChildQuests().put(501129, select);
            parent.getChildQuests().put(501132, arrive);
            select.setState(QUEST_STATE_UNFINISHED);
            var war = new NatlanWar();
            war.tick(player);
            war.tick(player);
            assertEquals(1, scene.getEntities().size());
            var marker = scene.getEntities().values().iterator().next();
            var req = SelectWorktopOptionReq.newBuilder().setGadgetEntityId(marker.getId()).setOptionId(1000).build();
            player.getPosition().addX(12);
            scene.selectWorktopOptionWith(req);
            QuestManager.eventExecutor.submit(() -> {}).get(5, TimeUnit.SECONDS);
            assertEquals(QUEST_STATE_UNFINISHED, select.getState());
            player.getPosition().set(marker.getPosition());
            scene.selectWorktopOptionWith(req);
            QuestManager.eventExecutor.submit(() -> {}).get(5, TimeUnit.SECONDS);
            assertEquals(QUEST_STATE_FINISHED, select.getState());
            arrive.setState(QUEST_STATE_UNFINISHED);
            war.tick(player);
            QuestManager.eventExecutor.submit(() -> {}).get(5, TimeUnit.SECONDS);
            assertEquals(QUEST_STATE_UNFINISHED, arrive.getState());
            player.getPosition().set(new emu.grasscutter.game.world.Position(-1699.890f, 135.803f, 8674.450f));
            war.tick(player);
            QuestManager.eventExecutor.submit(() -> {}).get(5, TimeUnit.SECONDS);
            assertEquals(QUEST_STATE_FINISHED, arrive.getState());
        } finally {
            GameData.setConfigGlobalCombat(previousCombat);
            if (old == null) gadgets.remove(70360003); else gadgets.put(70360003, old);
        }
    }

    @Test
    void namingIsScopedToTheCompanionStepAndPersistsForEventRetry() {
        var player = new TestWorld.TestPlayer() { @Override public void save() {} };
        var row = data(7500007, 7500006, 2);
        var condition = row.getFinishCond().getFirst();
        condition.setType(QuestContent.QUEST_CONTENT_MISC_RENAME_COMPLETE);
        var old = GameData.getQuestDataMap().put(7500007, row);
        try {
            var parent = new GameMainQuest(player, 75000);
            player.getQuestManager().getMainQuests().put(75000, parent);
            var step = new GameQuest(parent, row);
            parent.getChildQuests().put(7500007, step);
            assertFalse(SaurianName.choose(player, 2, "Pebble", false));
            step.setState(QUEST_STATE_UNFINISHED);
            var handler = new ContentMiscRenameComplete();
            assertFalse(handler.execute(step, condition, "", 2));
            for (String invalid : List.of(" ", "<b>", "a\nb", "x".repeat(80)))
                assertFalse(SaurianName.choose(player, 2, invalid, false));
            assertFalse(SaurianName.choose(player, 1, "Pebble", false));
            assertTrue(SaurianName.choose(player, 2, "Pebble", true));
            assertNull(player.getSaurianName());
            assertTrue(SaurianName.choose(player, 2, "Pebble", false));
            assertFalse(SaurianName.choose(player, 2, "Replacement", false));
            assertEquals("Pebble", player.getSaurianName());
            assertFalse(handler.execute(step, condition, "", 1));
            assertTrue(handler.execute(step, condition, "", 2));
        } finally {
            if (old == null) GameData.getQuestDataMap().remove(7500007);
            else GameData.getQuestDataMap().put(7500007, old);
        }
    }
}
