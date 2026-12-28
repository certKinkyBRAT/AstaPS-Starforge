package emu.grasscutter.game.quest;

import static emu.grasscutter.config.Configuration.*;
import static emu.grasscutter.game.quest.enums.QuestState.*;
import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.binout.AbilityModifier.AbilityModifierAction;
import emu.grasscutter.data.excels.GadgetData;
import emu.grasscutter.data.excels.monster.MonsterData;
import emu.grasscutter.data.excels.quest.QuestData;
import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.entity.GameEntity;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.SceneType;
import emu.grasscutter.game.quest.content.ContentCaptureAnimal;
import emu.grasscutter.game.quest.content.ContentLuaNotify;
import emu.grasscutter.game.quest.enums.QuestContent;
import emu.grasscutter.game.world.*;
import emu.grasscutter.net.proto.SelectWorktopOptionReqOuterClass.SelectWorktopOptionReq;
import emu.grasscutter.utils.JsonUtils;
import java.util.*;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
class NodKraiQuestsTest {
    private static void complete(Player player, int id) {
        player.getQuestManager().getMainQuests().put(id, new GameMainQuest(player, id) {
            @Override public boolean isFinished() { return true; }
        });
    }

    @Test
    void rankAndBothStoryParentsAreRequired() {
        var player = new TestWorld.TestPlayer();
        var manager = player.getQuestManager();
        complete(player, 8018);
        player.level = 27;
        assertTrue(NodKraiQuests.eligibleChapters(manager).isEmpty());
        player.level = 28;
        assertEquals(List.of(6004), NodKraiQuests.eligibleChapters(manager));
        complete(player, 6006);
        assertFalse(NodKraiQuests.eligibleChapters(manager).contains(6000));
        complete(player, 602);
        assertTrue(NodKraiQuests.eligibleChapters(manager).contains(6000));
        complete(player, 6020);
        assertTrue(NodKraiQuests.eligibleChapters(manager).contains(6025));
        complete(player, 75177);
        assertFalse(NodKraiQuests.eligibleChapters(manager).contains(16018));
        player.level = 40;
        assertTrue(NodKraiQuests.eligibleChapters(manager).contains(16018));
        assertEquals(0, NodKraiQuests.entry(manager, 7613205));
        player.getUnlockedScenePoints(3).add(1752);
        assertEquals(76132, NodKraiQuests.entry(manager, 7613205));
        assertEquals(76102, NodKraiQuests.entry(manager, 7609301));
        complete(player, 76102);
        assertEquals(76093, NodKraiQuests.entry(manager, 7609301));
        assertEquals(76014, NodKraiQuests.entry(manager, 7601402));
    }

    @Test
    void onlyRepairsKnownMissingAndCircularLinks() {
        assertEquals(600406, NodKraiQuests.predecessor(600407, 600414));
        assertEquals(600409, NodKraiQuests.predecessor(600410, 0));
        assertEquals(0, NodKraiQuests.predecessor(600410, 600408));
        assertEquals(0, NodKraiQuests.predecessor(601201, 0));
        assertEquals(603503, NodKraiQuests.predecessor(603504, 603526));
        assertEquals(603526, NodKraiQuests.predecessor(603508, 0));
        assertEquals(7600317, NodKraiQuests.predecessor(7600343, 7600320));
        assertEquals(7600317, NodKraiQuests.predecessor(7600345, 7600344));
        assertEquals(7600320, NodKraiQuests.predecessor(7600314, 7600345));
        assertEquals(601802, NodKraiQuests.predecessor(601832, 601831));
        assertEquals(7612724, NodKraiQuests.predecessor(7612726, 0));
        for (int id : new int[] {6002, 6011, 6006, 6014, 6020, 6026, 6028, 6023, 6017, 3036})
            assertEquals(10, QuestFateRewards.count(id));
        assertEquals(50, QuestFateRewards.count(6038));
        assertEquals(0, QuestFateRewards.count(76099));
    }

    @Test
    void activeTowerObjectiveOpensItsDependencyBeforeTheParentEnds() {
        var p = new TestWorld.TestPlayer();
        var manager = p.getQuestManager();
        var data = JsonUtils.decode("{subId:7609306,mainId:76093,finishCond:[],failCond:[]}", QuestData.class);
        var old = GameData.getQuestDataMap().put(7609306, data);
        try {
            var parent = new GameMainQuest(p, 76093);
            manager.getMainQuests().put(76093, parent);
            var step = new GameQuest(parent, data);
            parent.getChildQuests().put(7609306, step);
            assertFalse(NodKraiQuests.eligibleChapters(manager).contains(76099));
            step.setState(QUEST_STATE_UNFINISHED);
            assertTrue(NodKraiQuests.eligibleChapters(manager).contains(76099));
            complete(p, 76099);
            assertFalse(NodKraiQuests.eligibleChapters(manager).contains(76100));
            complete(p, 76093);
            assertTrue(NodKraiQuests.eligibleChapters(manager).contains(76100));
        } finally {
            restore(GameData.getQuestDataMap(), 7609306, old);
        }
    }

    @Test
    void costumeParentMatchesTheTravelerAndDoesNotPayBothBranches() {
        for (int id : new int[] {10000005, 10000007}) {
            var p = new TestWorld.TestPlayer();
            p.setMainCharacterId(id);
            var manager = p.getQuestManager();
            var data = JsonUtils.decode("{subId:601708,mainId:6017,finishCond:[],failCond:[]}", QuestData.class);
            var old = GameData.getQuestDataMap().put(601708, data);
            try {
                var parent = new GameMainQuest(p, 6017);
                manager.getMainQuests().put(6017, parent);
                var step = new GameQuest(parent, data);
                parent.getChildQuests().put(601708, step);
                step.setState(QUEST_STATE_UNFINISHED);
                int selected = id == 10000005 ? 6031 : 6032;
                assertEquals(List.of(selected), NodKraiQuests.eligibleChapters(manager));
                complete(p, selected);
                assertTrue(NodKraiQuests.eligibleChapters(manager).isEmpty());
            } finally {
                restore(GameData.getQuestDataMap(), 601708, old);
            }
        }
    }

    private static void drain() throws Exception {
        QuestManager.eventExecutor.submit(() -> {}).get(10, TimeUnit.SECONDS);
    }

    @Test
    void animalResearchRequiresLinneaAndTheSpecifiedLiveTarget() throws Exception {
        assertEquals(AbilityModifierAction.Type.AvatarCaptureAnimal,
                JsonUtils.decode("{'$type':'BLKKLNOOIEB'}", AbilityModifierAction.class).type);
        boolean enabled = GAME_OPTIONS.questing.enabled;
        boolean scripts = SERVER.game.enableScriptInBigWorld;
        var combat = GameData.getConfigGlobalCombat();
        try {
            GAME_OPTIONS.questing.enabled = true;
            SERVER.game.enableScriptInBigWorld = true;
            for (int id : new int[] {7618903, 7619003, 7619109}) {
                int species = ContentCaptureAnimal.species(id);
                var player = new TestWorld.TestPlayer();
                var scene = new Scene(TestWorld.create(player), TestWorld.sceneData(3, SceneType.SCENE_WORLD)) {
                    @Override public synchronized void addEntity(GameEntity e) {
                        getEntities().put(e.getId(), e);
                    }
                };
                player.setScene(scene);
                player.setSceneLoadState(Player.SceneLoadState.LOADED);
                player.getPosition().set(new Position(100, 30, 100));
                var data = JsonUtils.decode("""
                        {subId:%d,mainId:%d,guide:{guideScene:3,param:['[3_12:100,30,100]']},
                          finishCond:[{type:QUEST_CONTENT_AVATAR_CAPTURE_ANIMAL,param:[0,0],
                            param_str:'10000130;%d'}],failCond:[]}
                        """.formatted(id, id / 100, species), QuestData.class);
                var old = GameData.getQuestDataMap().put(id, data);
                var mob = GameData.getMonsterDataMap().put(species,
                        JsonUtils.decode("{id:%d,hpBase:50,type:MONSTER_ORDINARY}".formatted(species),
                                MonsterData.class));
                try {
                    var parent = new GameMainQuest(player, id / 100) {
                        @Override public void tryFinishSubQuests(QuestContent type, String key, int... args) {
                            if (type != QuestContent.QUEST_CONTENT_AVATAR_CAPTURE_ANIMAL) return;
                            var child = getChildQuestById(id);
                            if (new ContentCaptureAnimal().execute(child, data.getFinishCond().getFirst(), key, args))
                                child.setState(QUEST_STATE_FINISHED);
                        }
                    };
                    player.getQuestManager().getMainQuests().put(id / 100, parent);
                    var quest = parent.getChildQuests().computeIfAbsent(id, ignored -> new GameQuest(parent, data));
                    quest.setState(QUEST_STATE_UNFINISHED);
                    var encounters = new WitchHomeworkEncounters(player);
                    encounters.tick();
                    encounters.tick();
                    assertEquals(1, scene.getEntities().size());
                    var target = (EntityMonster) scene.getEntities().values().iterator().next();
                    assertEquals(species, target.getEntityTypeId());
                    assertFalse(ContentCaptureAnimal.report(player, 10000005, target));
                    assertFalse(ContentCaptureAnimal.matches(data, 10000130, species + 1));
                    player.getPosition().addX(100);
                    assertFalse(ContentCaptureAnimal.report(player, 10000130, target));
                    player.getPosition().addX(-100);
                    assertTrue(ContentCaptureAnimal.report(player, 10000130, target));
                    drain();
                    assertEquals(QUEST_STATE_FINISHED, quest.getState());
                    assertFalse(ContentCaptureAnimal.report(player, 10000130, target));
                    encounters.tick();
                    assertTrue(scene.getEntities().isEmpty());
                } finally {
                    restore(GameData.getQuestDataMap(), id, old);
                    restore(GameData.getMonsterDataMap(), species, mob);
                }
            }
        } finally {
            GAME_OPTIONS.questing.enabled = enabled;
            SERVER.game.enableScriptInBigWorld = scripts;
            GameData.setConfigGlobalCombat(combat);
        }
    }

    @Test
    void everyReconstructedFightRequiresTheLastEnemyAndDispatchesOnlyOnce() throws Exception {
        boolean enabled = GAME_OPTIONS.questing.enabled;
        boolean scripts = SERVER.game.enableScriptInBigWorld;
        var combat = GameData.getConfigGlobalCombat();
        Map<Integer, MonsterData> monsters = new HashMap<>();
        var gadgets = GameData.getGadgetDataMap();
        var oldClue = gadgets.put(70360003, JsonUtils.decode("{id:70360003,type:Worktop}", GadgetData.class));
        Map<Integer, QuestData> guides = new HashMap<>();
        try {
            GAME_OPTIONS.questing.enabled = true;
            SERVER.game.enableScriptInBigWorld = true;
            for (int id : new int[] {600606, 600607, 600609, 7600002, 7601402}) {
                int sceneId = id / 100 == 6006 ? 20274 : 3;
                guides.put(id, GameData.getQuestDataMap().put(id, JsonUtils.decode("""
                        {subId:%d,mainId:%d,guide:{guideScene:%d,param:['[%d_6:%d,30,100]']}}
                        """.formatted(id, id / 100, sceneId, sceneId, id == 600607 ? 900 : 100), QuestData.class)));
            }
            for (var step : NodKraiObjectives.STEPS) {
                for (int id : step.enemies()) {
                    if (monsters.containsKey(id)) continue;
                    monsters.put(id, GameData.getMonsterDataMap().put(id,
                            JsonUtils.decode("{id:%d,hpBase:50,type:MONSTER_ORDINARY}".formatted(id),
                                    MonsterData.class)));
                }
                verifyStep(step, false);
                if (step.group() / 1000 == 220321 || step.id() == 7600306)
                    verifyStep(step, true);
            }
        } finally {
            GAME_OPTIONS.questing.enabled = enabled;
            SERVER.game.enableScriptInBigWorld = scripts;
            GameData.setConfigGlobalCombat(combat);
            monsters.forEach((id, old) -> restore(GameData.getMonsterDataMap(), id, old));
            guides.forEach((id, old) -> restore(GameData.getQuestDataMap(), id, old));
            restore(gadgets, 70360003, oldClue);
        }
    }

    private static void verifyStep(NodKraiObjectives.Step step, boolean placed) throws Exception {
        int id = step.id();
        int sceneId = step.group() < 200000000 ? 3 : (step.group() - 200000000) / 1000;
        var data = JsonUtils.decode("""
                {subId:%d,mainId:%d,guide:{guideScene:%d,param:['[%d_12:100,30,100]']},
                  finishCond:[{type:QUEST_CONTENT_LUA_NOTIFY,param:[0,0],param_str:'%s',count:1}],failCond:[]}
                """.formatted(id, id / 100, sceneId, sceneId, step.signal()), QuestData.class);
        var old = GameData.getQuestDataMap().put(id, data);
        try {
            assertNotNull(NodKraiObjectives.objective(step, data));
            data.getFinishCond().getFirst().setParamStr("unrelated");
            assertNull(NodKraiObjectives.objective(step, data));
            data.getFinishCond().getFirst().setParamStr(step.signal());
            var player = new TestWorld.TestPlayer() {
                @Override public void save() {}
            };
            var world = TestWorld.create(player);
            var scene = new Scene(world, TestWorld.sceneData(sceneId, SceneType.SCENE_WORLD)) {
                @Override public synchronized void addEntity(GameEntity e) {
                    getEntities().put(e.getId(), e);
                }
            };
            player.setScene(scene);
            player.setSceneLoadState(Player.SceneLoadState.LOADED);
            var events = new ArrayList<String>();
            var parent = new GameMainQuest(player, id / 100) {
                @Override public void tryFinishSubQuests(QuestContent type, String key, int... params) {
                    if (type != QuestContent.QUEST_CONTENT_LUA_NOTIFY) return;
                    var child = getChildQuestById(id);
                    if (new ContentLuaNotify().execute(child, data.getFinishCond().getFirst(), key, params)) {
                        events.add(key);
                        child.setState(QUEST_STATE_FINISHED);
                    }
                }
            };
            player.getQuestManager().getMainQuests().put(id / 100, parent);
            var quest = parent.getChildQuests().computeIfAbsent(id, ignored -> new GameQuest(parent, data));
            var encounters = new WitchHomeworkEncounters(player);
            player.getPosition().set(new Position(100, 30, 100));
            encounters.tick();
            assertTrue(scene.getEntities().isEmpty());
            quest.setState(QUEST_STATE_UNFINISHED);
            player.getPosition().addX(100);
            encounters.tick();
            assertTrue(scene.getEntities().isEmpty());
            player.getPosition().addX(-100);
            if (placed) {
                for (int enemy : step.enemies()) {
                    var existing = new EntityMonster(scene, GameData.getMonsterDataMap().get(enemy),
                            player.getPosition(), new Position(), 12);
                    existing.setGroupId(step.group());
                    scene.addEntity(existing);
                }
            }
            encounters.tick();
            encounters.tick();
            var wave = new ArrayList<>(scene.getEntities().values());
            if (step.kind() == NodKraiObjectives.Kind.INVESTIGATE) {
                assertEquals(1, wave.size());
                var clue = wave.removeFirst();
                var selection = SelectWorktopOptionReq.newBuilder()
                        .setGadgetEntityId(clue.getId()).setOptionId(1000).build();
                world.transferResult = false;
                player.getPosition().addX(7);
                scene.selectWorktopOptionWith(selection);
                player.getPosition().addX(-7);
                assertTrue(world.transfers.isEmpty());
                if (id == 600625) scene.selectWorktopOptionWith(selection);
                drain();
                assertTrue(events.isEmpty());
                world.transferResult = true;
                scene.selectWorktopOptionWith(selection);
                scene.selectWorktopOptionWith(selection);
                if (id == 600625) {
                    assertEquals(2, world.transfers.size());
                    assertEquals(20274, world.transfers.getLast().getSceneId());
                    assertEquals(900, world.transfers.getLast().getTeleportTo().getX());
                } else assertTrue(world.transfers.isEmpty());
            }
            assertEquals(step.enemies().stream().sorted().toList(),
                    wave.stream().map(GameEntity::getEntityTypeId).sorted().toList(), "step " + id);
            for (var entity : wave) {
                assertTrue(events.isEmpty());
                var monster = (EntityMonster) entity;
                assertEquals(!placed, monster.isQuestEncounter());
                scene.getEntities().remove(entity.getId());
                if (placed) {
                    monster.setGroupId(0);
                    NodKraiObjectives.onDeath(monster);
                    drain();
                    assertTrue(events.isEmpty());
                    monster.setGroupId(step.group());
                    NodKraiObjectives.onDeath(monster);
                } else monster.onDeath(0);
                drain();
            }
            drain();
            encounters.tick();
            assertEquals(List.of(step.signal()), events);
            assertEquals(1, player.getPlayerProgress().getCurrentProgress(step.signal()));
            assertTrue(scene.getEntities().isEmpty());
        } finally {
            restore(GameData.getQuestDataMap(), id, old);
        }
    }

    private static <T> void restore(Map<Integer, T> map, int id, T old) {
        if (old == null) map.remove(id);
        else map.put(id, old);
    }
}
