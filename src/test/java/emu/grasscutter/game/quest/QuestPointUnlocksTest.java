package emu.grasscutter.game.quest;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.binout.ScenePointEntry;
import emu.grasscutter.data.common.PointData;
import emu.grasscutter.data.excels.dungeon.DungeonEntryData;
import emu.grasscutter.data.excels.quest.QuestData;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.proto.ScenePointUnlockNotifyOuterClass.ScenePointUnlockNotify;
import emu.grasscutter.server.packet.send.PacketScenePointUnlockNotify;
import emu.grasscutter.game.quest.enums.ParentQuestState;
import emu.grasscutter.game.quest.enums.QuestState;
import emu.grasscutter.game.quest.exec.ExecUnlockPoint;
import emu.grasscutter.game.world.TestWorld;
import emu.grasscutter.utils.JsonUtils;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
class QuestPointUnlocksTest {
    private final List<Integer> calls = new ArrayList<>();
    private final TestWorld.TestPlayer player = new TestWorld.TestPlayer() {
        @Override public void save() {}
        @Override public void sendPacket(BasePacket packet) {
            if (!(packet instanceof PacketScenePointUnlockNotify)) return;
            try {
                var update = ScenePointUnlockNotify.parseFrom(packet.getData());
                assertEquals(3, update.getSceneId());
                calls.addAll(update.getPointListList());
            } catch (com.google.protobuf.InvalidProtocolBufferException error) {
                throw new AssertionError(error);
            }
        }
    };
    private final Map<Integer, ScenePointEntry> oldPoints = new HashMap<>();
    private final Map<Integer, DungeonEntryData> oldEntries = new HashMap<>();
    private boolean finished;

    @BeforeEach
    void setup() {
        for (int id : new int[] {218, 396, 416, 38}) {
            var data = JsonUtils.decode("{$type:'DungeonEntry',tranPos:{x:1,y:2,z:3}}", PointData.class);
            data.setId(id);
            int key = (3 << 16) + id;
            oldPoints.put(key, GameData.getScenePointEntryMap().put(key, new ScenePointEntry(3, data)));
        }
        Map.of(1016, 218, 1030, 396, 1006, 38).forEach((id, point) -> {
            var data = JsonUtils.decode("{id:" + id + ",sceneId:3,dungeonEntryId:" + point
                    + ",isShowInAdvHandbook:true,type:'DUNGEON_ENTRY_TYPE_TRIAL'}", DungeonEntryData.class);
            oldEntries.put(id, GameData.getDungeonEntryDataMap().put(id.intValue(), data));
        });
    }

    @AfterEach
    void restore() {
        oldPoints.forEach((id, value) -> {
            if (value == null) GameData.getScenePointEntryMap().remove(id.intValue());
            else GameData.getScenePointEntryMap().put(id.intValue(), value);
        });
        oldEntries.forEach((id, value) -> {
            if (value == null) GameData.getDungeonEntryDataMap().remove(id.intValue());
            else GameData.getDungeonEntryDataMap().put(id.intValue(), value);
        });
    }

    @Test
    void goldenHouseNeedsTheFinaleAndKeepsThePlotDoorLocked() {
        var main = new GameMainQuest(player, 1025) {
            @Override public boolean isFinished() { return finished; }
            @Override public ParentQuestState getState() {
                return finished ? ParentQuestState.PARENT_QUEST_STATE_FINISHED
                        : ParentQuestState.PARENT_QUEST_STATE_NONE;
            }
        };
        player.getQuestManager().getMainQuests().put(1025, main);
        player.getForceLockedScenePoints(3).add(183);
        player.getPlayerProgress().getCompletedDungeons().add(106);
        QuestPointUnlocks.onLogin(player.getQuestManager());
        assertTrue(calls.isEmpty());
        finished = true;
        QuestPointUnlocks.afterFinale(main);
        QuestPointUnlocks.onLogin(player.getQuestManager());
        assertEquals(List.of(218), calls);
        assertTrue(player.getForceLockedScenePoints(3).contains(183));
        assertTrue(player.getRewardedDungeonEntries(3).isEmpty());
        player.getUnlockedScenePoints(3).remove(218);
        player.getForceLockedScenePoints(3).add(218);
        QuestPointUnlocks.onLogin(player.getQuestManager());
        assertEquals(1, calls.size());
        player.getForceLockedScenePoints(3).remove(218);
        QuestPointUnlocks.onLogin(player.getQuestManager());
        assertEquals(List.of(218, 218), calls);
    }

    private GameQuest step(int id, String action, String points) {
        var main = new GameMainQuest(player, id / 100);
        player.getQuestManager().getMainQuests().put(id / 100, main);
        var data = JsonUtils.decode("{mainId:" + id / 100 + ",subId:" + id
                + ",acceptCond:[],finishCond:[],failCond:[]," + action
                + ":[{type:'QUEST_EXEC_UNLOCK_POINT',param:['3','" + points + "']}]}", QuestData.class);
        var step = new GameQuest(main, data);
        main.getChildQuests().put(id, step);
        return step;
    }

    @Test
    void wishesUnlocksBothPointsEvenWhenFirstAlreadyOpen() {
        var quest = step(202102, "finishExec", "396,416");
        var exec = new ExecUnlockPoint();
        assertFalse(exec.execute(quest, null, "3", "396,bad"));
        assertTrue(calls.isEmpty());
        player.getUnlockedScenePoints(3).add(396);
        assertTrue(exec.execute(quest, null, "3", "396, 416,416"));
        assertEquals(List.of(416), calls);
        assertTrue(player.getUnlockedScenePoints(3).containsAll(List.of(396, 416)));
    }

    @Test
    void loginOnlyRestoresWeeklyEntrancesOfCompletedSteps() {
        var stormterror = step(39401, "beginExec", "38");
        var signora = step(202102, "finishExec", "396,416");
        signora.setState(QuestState.QUEST_STATE_UNFINISHED);
        QuestPointUnlocks.onLogin(player.getQuestManager());
        assertTrue(calls.isEmpty());
        stormterror.setState(QuestState.QUEST_STATE_FINISHED);
        signora.setState(QuestState.QUEST_STATE_FINISHED);
        QuestPointUnlocks.onLogin(player.getQuestManager());
        QuestPointUnlocks.onLogin(player.getQuestManager());
        assertEquals(2, calls.size());
        assertEquals(Set.of(38, 396), new HashSet<>(calls));
    }
}
