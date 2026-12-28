package emu.grasscutter.game.quest;

import static emu.grasscutter.config.Configuration.GAME_OPTIONS;
import static emu.grasscutter.config.Configuration.SERVER;
import static emu.grasscutter.game.quest.enums.QuestContent.*;
import static emu.grasscutter.game.quest.enums.QuestState.*;
import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.dungeon.DungeonData;
import emu.grasscutter.data.excels.monster.MonsterData;
import emu.grasscutter.data.excels.quest.QuestData;
import emu.grasscutter.game.dungeons.DungeonManager;
import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.entity.GameEntity;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.SceneType;
import emu.grasscutter.game.quest.content.ContentEventsItemStatus;
import emu.grasscutter.game.quest.enums.QuestContent;
import emu.grasscutter.game.world.Scene;
import emu.grasscutter.game.world.TestWorld;
import emu.grasscutter.utils.JsonUtils;
import java.util.*;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
class FontaineQuestTest {
    @Test
    void openingsAndActBonusesRespectPrerequisites() {
        assertNotEquals(QUEST_CONTENT_AVATAR_RENAME_COMPLETE.getValue(), QUEST_CONTENT_EVENTS_ITEM_STATUS.getValue());
        assertTrue(FontaineQuestSupport.eligible(39, id -> id == 8012, false).isEmpty());
        assertTrue(FontaineQuestSupport.eligible(60, id -> false, true).isEmpty());
        assertEquals(List.of(4004), FontaineQuestSupport.eligible(40, id -> id == 8012, false));
        assertEquals(List.of(8019), FontaineQuestSupport.eligible(40, id -> id == 4025, false));
        assertEquals(List.of(74668), FontaineQuestSupport.eligible(20, id -> id == 311, true));
        assertEquals(List.of(74667, 74034, 74037, 74800),
                FontaineQuestSupport.eligible(40, id -> id == 4002, false));
        for (int parent : List.of(4006, 4002, 4018, 4019, 8021))
            assertEquals(10, QuestFateRewards.count(parent));
        assertEquals(50, QuestFateRewards.count(4025));
        assertEquals(0, QuestFateRewards.count(74039));
    }

    @Test
    void onlyTheParentOwningAnEmptyDialogueStepCanRecoverIt() {
        assertTrue(FontaineQuestSupport.missingTalk(74116, 7411607));
        assertFalse(FontaineQuestSupport.missingTalk(74115, 7411607));
        assertFalse(FontaineQuestSupport.missingTalk(74116, 7411617));
    }

    @Test
    void editedGatesMatchOnlyTheReviewedExport() {
        for (var link : FontaineQuestSupport.LINKS) {
            var data = JsonUtils.decode("""
                    {subId:%d,mainId:%d,acceptCond:[{type:QUEST_COND_STATE_EQUAL,param:[%d,3]}]}
                    """.formatted(link.step(), link.step() / 100, link.exported()), QuestData.class);
            var gate = data.getAcceptCond().getFirst();
            FontaineQuestSupport.repairGate(data);
            assertArrayEquals(new int[] {link.after(), 3}, gate.getParam());
            gate.setParam(new int[] {link.exported(), 2});
            FontaineQuestSupport.repairGate(data);
            assertArrayEquals(new int[] {link.exported(), 2}, gate.getParam());
        }
    }

    @Test
    void sameNumberedCluesFromDifferentCasesAreIndependent() {
        var op = new QuestData.QuestContentCondition();
        op.setParam(new int[] {4004, 1});
        op.setParamStr("10101,10107,10109");
        var parent = new GameMainQuest(new TestWorld.TestPlayer(), 4006);
        var quest = new GameQuest(parent, JsonUtils.decode(
                "{subId:400625,mainId:4006,finishCond:[],failCond:[]}", QuestData.class));
        var handler = new ContentEventsItemStatus();
        for (int talk : List.of(400220, 400603, 400605))
            parent.getTalks().put(talk, new emu.grasscutter.data.binout.MainQuestData.TalkData(talk, ""));
        assertFalse(handler.execute(quest, op, ""));
        parent.getTalks().put(400602, new emu.grasscutter.data.binout.MainQuestData.TalkData(400602, ""));
        assertTrue(handler.execute(quest, op, ""));
        op.setParam(new int[] {4001, 1});
        assertFalse(handler.execute(quest, op, ""));
    }

    @Test
    void fightsRequireEveryEnemyAndEveryWave() throws Exception {
        for (var fight : FontaineEncounters.FIGHTS) simulate(fight.step());
    }

    private void simulate(int id) throws Exception {
        var fight = FontaineEncounters.FIGHTS.stream().filter(f -> f.step() == id).findFirst().orElseThrow();
        boolean scripts = SERVER.game.enableScriptInBigWorld;
        boolean questing = GAME_OPTIONS.questing.enabled;
        var combat = GameData.getConfigGlobalCombat();
        var previous = GameData.getQuestDataMap().get(id);
        Map<Integer, MonsterData> monsters = new HashMap<>();
        try {
            SERVER.game.enableScriptInBigWorld = GAME_OPTIONS.questing.enabled = true;
            var player = new TestWorld.TestPlayer() {
                @Override public void save() {}
            };
            var world = TestWorld.create(player);
            int sceneId = id == 402415 ? 20198 : id == 802005 ? 20222 : 3;
            boolean domain = sceneId != 3;
            var scene = new Scene(world, TestWorld.sceneData(sceneId,
                    domain ? SceneType.SCENE_DUNGEON : SceneType.SCENE_WORLD)) {
                @Override public synchronized void addEntity(GameEntity entity) {
                    getEntities().put(entity.getId(), entity);
                }
            };
            player.setScene(scene);
            player.setSceneLoadState(Player.SceneLoadState.LOADED);
            player.getPosition().set(100, 20, 50);
            var events = new ArrayList<String>();
            var parent = new GameMainQuest(player, id / 100) {
                @Override public void tryFinishSubQuests(QuestContent type, String key, int... params) {
                    if (type == QUEST_CONTENT_LUA_NOTIFY) events.add(key);
                    if (type == QUEST_CONTENT_GADGET_STATE_CHANGE) events.add(Arrays.toString(params));
                }
            };
            String condition = fight.gadget() == 0
                    ? "{type:QUEST_CONTENT_LUA_NOTIFY,param:[0,0],param_str:'%s',count:1}".formatted(fight.signal())
                    : "{type:QUEST_CONTENT_GADGET_STATE_CHANGE,param:[%d,%d],param_str:'201'}"
                            .formatted(fight.group(), fight.gadget());
            var data = JsonUtils.decode("""
                    {subId:%d,mainId:%d,guide:{guideScene:3,param:['[3_12:100,20,50]']},
                    finishCond:[%s],failCond:[]}
                    """.formatted(id, id / 100, condition), QuestData.class);
            GameData.getQuestDataMap().put(id, data);
            var quest = new GameQuest(parent, data);
            parent.getChildQuests().put(id, quest);
            player.getQuestManager().getMainQuests().put(id / 100, parent);
            fight.waves().stream().flatMap(List::stream).distinct().forEach(m -> monsters.put(m,
                    GameData.getMonsterDataMap().put(m.intValue(), JsonUtils.decode(
                            "{id:%d,hpBase:50,type:MONSTER_ORDINARY}".formatted(m), MonsterData.class))));
            var encounters = new FontaineEncounters(player);
            encounters.tick();
            assertTrue(scene.getEntities().isEmpty());
            quest.setState(QUEST_STATE_UNFINISHED);
            encounters.tick();
            if (domain) {
                assertTrue(scene.getEntities().isEmpty());
                scene.setDungeonManager(new DungeonManager(scene, JsonUtils.decode(
                        "{id:1}", DungeonData.class)));
                encounters.tick();
                assertTrue(scene.getEntities().isEmpty());
                scene.setDungeonManager(new DungeonManager(scene, JsonUtils.decode(
                        "{id:%d}".formatted(id == 402415 ? 143 : 1207), DungeonData.class)));
                encounters.tick();
            }
            var stale = (EntityMonster) scene.getEntities().values().iterator().next();
            if (domain) player.setSceneLoadState(Player.SceneLoadState.NONE);
            else player.getPosition().addX(100);
            encounters.tick();
            stale.onDeath(0);
            assertTrue(scene.getEntities().isEmpty());
            if (domain) player.setSceneLoadState(Player.SceneLoadState.LOADED);
            else player.getPosition().addX(-100);
            for (var wave : fight.waves()) {
                encounters.tick();
                encounters.tick();
                assertEquals(wave.size(), scene.getEntities().size());
                for (var entity : new ArrayList<>(scene.getEntities().values())) {
                    assertTrue(events.isEmpty());
                    var monster = (EntityMonster) entity;
                    assertTrue(monster.isQuestEncounter());
                    scene.getEntities().remove(monster.getId());
                    monster.onDeath(0);
                    monster.onDeath(0);
                    QuestManager.eventExecutor.submit(() -> {}).get(5, TimeUnit.SECONDS);
                }
            }
            assertEquals(List.of(fight.gadget() == 0 ? fight.signal()
                    : "[%d, %d, 201]".formatted(fight.group(), fight.gadget())), events);
        } finally {
            SERVER.game.enableScriptInBigWorld = scripts;
            GAME_OPTIONS.questing.enabled = questing;
            GameData.setConfigGlobalCombat(combat);
            if (previous == null) GameData.getQuestDataMap().remove(id);
            else GameData.getQuestDataMap().put(id, previous);
            monsters.forEach((m, old) -> {
                if (old == null) GameData.getMonsterDataMap().remove(m.intValue());
                else GameData.getMonsterDataMap().put(m.intValue(), old);
            });
        }
    }
}
