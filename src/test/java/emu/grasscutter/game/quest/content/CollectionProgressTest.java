package emu.grasscutter.game.quest.content;

import static emu.grasscutter.game.quest.enums.QuestContent.*;
import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.binout.MainQuestData;
import emu.grasscutter.data.excels.quest.QuestData;
import emu.grasscutter.game.inventory.Inventory;
import emu.grasscutter.game.quest.*;
import emu.grasscutter.game.quest.enums.*;
import emu.grasscutter.game.world.TestWorld;
import emu.grasscutter.net.proto.QuestProgressUpdateNotifyOuterClass.QuestProgressUpdateNotify;
import emu.grasscutter.server.packet.send.PacketQuestProgressUpdateNotify;
import emu.grasscutter.utils.JsonUtils;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
class CollectionProgressTest {
    private final Map<Integer, Integer> bag = new HashMap<>();
    private final TestWorld.TestPlayer player = new TestWorld.TestPlayer() {
        private final Inventory items = new Inventory(this) {
            @Override public int getItemCountById(int id) { return bag.getOrDefault(id, 0); }
        };
        @Override public Inventory getInventory() { return items; }
    };

    private GameQuest quest(String conditions) {
        var data = JsonUtils.decode("{mainId:11014,subId:1101403,beginExec:[{}],acceptCond:[],"
                + "failCond:[],finishCond:[" + conditions + "]}", QuestData.class);
        var parent = new GameMainQuest(player, 11014);
        player.getQuestManager().getMainQuests().put(11014, parent);
        var quest = new GameQuest(parent, data);
        parent.getChildQuests().put(1101403, quest);
        quest.setState(QuestState.QUEST_STATE_UNFINISHED);
        return quest;
    }

    private static void checkDisplay(GameQuest quest, Integer... counts) throws Exception {
        int[] before = quest.getFinishProgressList().clone();
        var update = QuestProgressUpdateNotify.parseFrom(new PacketQuestProgressUpdateNotify(quest).getData());
        assertEquals(quest.getSubQuestId(), update.getQuestId());
        assertEquals(List.of(counts), update.getFinishProgressListList());
        assertEquals(List.of(counts), quest.toProto().getFinishProgressListList());
        assertArrayEquals(before, quest.getFinishProgressList());
    }

    @Test
    void ironUsesDistinctMinesEvenWhenLuaRepeatsAndRestores() throws Exception {
        var q = quest("{type:'QUEST_CONTENT_LUA_NOTIFY',param:[0,0],param_str:'1331072051',count:2}");
        var data = q.getQuestData();
        var bin = JsonUtils.decode("{subId:1101403}", MainQuestData.SubQuestData.class);
        data.applyFrom(bin);
        data.applyFrom(bin);
        var actions = LiyueVillageSearch.beginActions(data);
        assertEquals(1, actions.size());
        assertEquals(QuestExec.QUEST_EXEC_REGISTER_DYNAMIC_GROUP_ONLY, actions.getFirst().getType());
        assertArrayEquals(new String[] {"133107205"}, actions.getFirst().getParam());
        var map = GameData.getQuestDataMap();
        var old = map.put(1101403, data);
        try {
            var mines = new HashMap<String, Integer>();
            checkDisplay(q, 0);
            mines.put("mine3", 1);
            assertTrue(CollectionProgress.recordIron(player, mines));
            assertFalse(CollectionProgress.recordIron(player, mines));
            assertTrue(CollectionProgress.matches(q, QUEST_CONTENT_LUA_NOTIFY, "1331072051", 0));
            assertFalse(CollectionProgress.matches(q, QUEST_CONTENT_LUA_NOTIFY, "unrelated", 0));
            checkDisplay(q, 1);
            assertFalse(LogicType.calculate(LogicType.LOGIC_NONE, q.getFinishProgressList()));
            var condition = data.getFinishCond().getFirst();
            assertFalse(new ContentLuaNotify().execute(q, condition, "1331072051", 0));
            mines.put("mine1", 1);
            assertTrue(CollectionProgress.recordIron(player, mines));
            assertTrue(new ContentLuaNotify().execute(q, condition, "1331072051", 0));
            mines.put("mine2", 1);
            assertFalse(CollectionProgress.recordIron(player, mines));
            assertEquals(2, player.getPlayerProgress().getCurrentProgress("1331072051"));
            q.setFinishProgress(0, 1);
            checkDisplay(q, 2);
            q.setState(QuestState.QUEST_STATE_FINISHED);
            player.getPlayerProgress().resetCurrentProgress("1331072051");
            checkDisplay(q, 2);
        } finally {
            if (old == null) map.remove(1101403); else map.put(1101403, old);
        }
    }

    @Test
    void villageSearchLoadsEachGroupAtItsOwnStepAndRespectsNativeActions() {
        Map.of(1101405, 133107206, 1101415, 133107207, 1101423, 133107243, 1101407, 133107208)
                .forEach((step, group) -> {
                    String raw = "{mainId:11014,subId:" + step + ",beginExec:[],finishCond:["
                            + "{type:'QUEST_CONTENT_LUA_NOTIFY',param_str:'" + group + "1',count:1}]}";
                    var data = JsonUtils.decode(raw, QuestData.class);
                    var actions = LiyueVillageSearch.beginActions(data);
                    assertEquals(1, actions.size());
                    assertArrayEquals(new String[] {group.toString()}, actions.getFirst().getParam());
                    var wrong = JsonUtils.decode(raw.replace("count:1", "count:2"), QuestData.class);
                    assertTrue(LiyueVillageSearch.beginActions(wrong).isEmpty());
                    var nativeData = JsonUtils.decode(raw.replace("[]",
                            "[{type:'QUEST_EXEC_REGISTER_DYNAMIC_GROUP_ONLY',param:['123']}]"), QuestData.class);
                    assertSame(nativeData.getBeginExec(), LiyueVillageSearch.beginActions(nativeData));
                });
    }

    @Test
    void inventoryUpdatesAndFullListAgreeWithoutCompletingAnAndObjective() throws Exception {
        var q = quest("""
                {type:'QUEST_CONTENT_OBTAIN_ITEM',param:[100026,0],count:3},
                {type:'QUEST_CONTENT_OBTAIN_ITEM',param:[100027,0],count:3},
                {type:'QUEST_CONTENT_COMPLETE_TALK',param:[123,0]}
                """);
        assertFalse(CollectionProgress.matches(q, QUEST_CONTENT_OBTAIN_ITEM, "", 123));
        assertTrue(CollectionProgress.matches(q, QUEST_CONTENT_OBTAIN_ITEM, "", 100026));
        bag.put(100026, 1);
        bag.put(100027, 2);
        checkDisplay(q, 1, 2, 0);
        bag.put(100026, 5);
        q.setFinishProgress(0, 1);
        bag.clear();
        checkDisplay(q, 3, 0, 0);
        assertFalse(LogicType.calculate(LogicType.LOGIC_AND, q.getFinishProgressList()));
    }

    @Test
    void separateCountersTypesAndThresholds() throws Exception {
        var q = quest("""
                {type:'QUEST_CONTENT_ADD_QUEST_PROGRESS',param:[123,0],count:5},
                {type:'QUEST_CONTENT_OBTAIN_VARIOUS_ITEM',param_str:'42,42,43,44',count:3},
                {type:'QUEST_CONTENT_ITEM_NUM_GREATER',param:[42,2]},
                {type:'QUEST_CONTENT_ITEM_NUM_EQUAL',param:[43,4]},
                {type:'QUEST_CONTENT_LUA_NOTIFY',param_str:'other',count:1}
                """);
        player.getPlayerProgress().addToCurrentProgress("123", 2);
        bag.put(42, 8);
        bag.put(43, 2);
        checkDisplay(q, 2, 2, 3, 2, 0);
        assertTrue(CollectionProgress.matches(q, QUEST_CONTENT_OBTAIN_VARIOUS_ITEM, "", 44));
        assertFalse(CollectionProgress.matches(q, QUEST_CONTENT_OBTAIN_VARIOUS_ITEM, "", 45));
        assertFalse(CollectionProgress.matches(q, QUEST_CONTENT_ADD_QUEST_PROGRESS, "", 124));
        assertFalse(CollectionProgress.matches(q, QUEST_CONTENT_LUA_NOTIFY, "other", 0));
        assertTrue(CollectionProgress.matches(q, QUEST_CONTENT_ADD_QUEST_PROGRESS, "", 123));
        q.setState(QuestState.QUEST_STATE_UNSTARTED);
        checkDisplay(q, 0, 0, 0, 0, 0);
    }
}
