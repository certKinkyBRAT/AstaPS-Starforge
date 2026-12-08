package emu.grasscutter.game.quest;

import static emu.grasscutter.config.Configuration.GAME_OPTIONS;
import static emu.grasscutter.config.Configuration.SERVER;
import static emu.grasscutter.game.quest.enums.QuestContent.QUEST_CONTENT_LUA_NOTIFY;
import static emu.grasscutter.game.quest.enums.QuestState.*;
import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.GadgetData;
import emu.grasscutter.data.excels.monster.MonsterData;
import emu.grasscutter.data.excels.quest.QuestData;
import emu.grasscutter.game.entity.EntityGadget;
import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.entity.GameEntity;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.FightProperty;
import emu.grasscutter.game.props.SceneType;
import emu.grasscutter.game.quest.enums.QuestContent;
import emu.grasscutter.game.world.Position;
import emu.grasscutter.game.world.Scene;
import emu.grasscutter.game.world.TestWorld;
import emu.grasscutter.net.proto.GadgetInteractReqOuterClass.GadgetInteractReq;
import emu.grasscutter.net.proto.InterOpTypeOuterClass.InterOpType;
import emu.grasscutter.utils.JsonUtils;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
class WitchHomeworkEncountersTest {
    @Test
    void kleeFightsRequireEverySpawnedEnemyAndBothWhisperingWoodsRounds() throws Exception {
        for (int encounter = 0; encounter < 2; encounter++) {
            try (var fixture = new Fixture(encounter)) {
                fixture.encounters.tick();
                for (int i = 0; i < fixture.objective.rounds().size(); i++) {
                    var monsters = new ArrayList<>(fixture.scene.getEntities().values());
                    assertEquals(fixture.objective.rounds().get(i).enemies().size(), monsters.size());
                    for (int j = 0; j < monsters.size(); j++) {
                        var monster = (EntityMonster) monsters.get(j);
                        assertTrue(monster.isQuestEncounter());
                        fixture.scene.getEntities().remove(monster.getId());
                        monster.onDeath(0);
                        awaitQuestEvents();
                        if (j + 1 < monsters.size()) assertTrue(fixture.completed.isEmpty());
                    }
                    if (i + 1 < fixture.objective.rounds().size()) assertTrue(fixture.completed.isEmpty());
                    fixture.encounters.tick();
                }
                assertEquals(List.of(fixture.objective.rounds().getFirst().signal()), fixture.completed);
                assertEquals(QUEST_STATE_FINISHED, fixture.quest.getState());
                assertTrue(fixture.scene.getEntities().isEmpty());
            }
        }
    }

    @Test
    void sucroseWindriseOnlyCreditsTheEyeSpawnedForTheActiveQuest() throws Exception {
        try (var fixture = new Fixture(3)) {
            int eyeOfTheStorm = 20020101;
            assertEquals(1000903, fixture.objective.questId());
            assertEquals(List.of(133001186), fixture.objective.nativeGroups());
            fixture.quest.setState(QUEST_STATE_UNSTARTED);
            fixture.encounters.tick();
            assertTrue(fixture.scene.getEntities().isEmpty());

            fixture.quest.setState(QUEST_STATE_UNFINISHED);
            fixture.player.getPosition().addX(55);
            fixture.encounters.tick();
            assertTrue(fixture.scene.getEntities().isEmpty());
            fixture.player.getPosition().set(fixture.objective.position());
            fixture.encounters.tick();
            fixture.encounters.tick();
            assertEquals(1, fixture.scene.getEntities().size());
            var target = (EntityMonster) fixture.scene.getEntities().values().iterator().next();
            assertTrue(target.isQuestEncounter());
            assertEquals(eyeOfTheStorm, target.getEntityTypeId());

            var regularEye = new EntityMonster(fixture.scene, GameData.getMonsterDataMap().get(eyeOfTheStorm),
                    new Position(1959.685f, 195.303f, -1276.604f), new Position(), 15);
            regularEye.onDeath(0);
            awaitQuestEvents();
            assertTrue(fixture.completed.isEmpty());
            assertEquals(QUEST_STATE_UNFINISHED, fixture.quest.getState());

            fixture.scene.getEntities().remove(target.getId());
            target.onDeath(0);
            target.onDeath(0);
            awaitQuestEvents();
            assertEquals(List.of("Q1000903"), fixture.completed);
            assertEquals(QUEST_STATE_FINISHED, fixture.quest.getState());
        }
    }

    @Test
    void sucroseSpringvaleRequiresTheFinishedFightAndArrivalAtTheMarker() throws Exception {
        try (var fixture = new Fixture(4)) {
            assertEquals(1000905, fixture.objective.questId());
            assertEquals(List.of(133002178), fixture.objective.nativeGroups());
            var parent = fixture.quest.getMainQuest();
            var fightData = JsonUtils.decode(
                    "{subId:1000903,mainId:10009,finishCond:[],failCond:[]}", QuestData.class);
            var fight = new GameQuest(parent, fightData);
            fight.setState(QUEST_STATE_UNFINISHED);
            parent.getChildQuests().put(1000903, fight);

            fixture.encounters.tick();
            awaitQuestEvents();
            assertTrue(fixture.completed.isEmpty());

            fight.setState(QUEST_STATE_FINISHED);
            fixture.player.getPosition().addX(15);
            fixture.encounters.tick();
            awaitQuestEvents();
            assertTrue(fixture.completed.isEmpty());

            fixture.player.getPosition().set(fixture.objective.position());
            fixture.encounters.tick();
            fixture.encounters.tick();
            awaitQuestEvents();
            assertEquals(List.of("Q1000905"), fixture.completed);
            assertEquals(1, fixture.player.getPlayerProgress().getCurrentProgress("Q1000905"));
            assertEquals(QUEST_STATE_FINISHED, fixture.quest.getState());
            assertTrue(fixture.scene.getEntities().isEmpty());
        }
    }

    @Test
    void sucroseDragonspineFightRequiresDefeatingTheQuestWhopperflower() throws Exception {
        try (var fixture = new Fixture(5)) {
            assertEquals(1000910, fixture.objective.questId());
            assertEquals(List.of(133002177), fixture.objective.nativeGroups());
            fixture.encounters.tick();
            assertTrue(fixture.completed.isEmpty());
            assertEquals(1, fixture.scene.getEntities().size());
            var target = (EntityMonster) fixture.scene.getEntities().values().iterator().next();
            assertTrue(target.isQuestEncounter());
            assertEquals(26010105, target.getEntityTypeId());
            assertEquals(10544, target.getMetaMonster().title_id);
            assertEquals(10455, target.getMetaMonster().special_name_id);
            target.setFightProperty(FightProperty.FIGHT_PROP_MAX_HP, 1000);
            target.setFightProperty(FightProperty.FIGHT_PROP_CUR_HP, 31);
            fixture.encounters.tick(0);
            fixture.encounters.tick(TimeUnit.SECONDS.toNanos(5));
            assertTrue(fixture.completed.isEmpty());
            target.setFightProperty(FightProperty.FIGHT_PROP_CUR_HP, 29);
            fixture.encounters.tick(TimeUnit.SECONDS.toNanos(6));
            fixture.encounters.tick(TimeUnit.SECONDS.toNanos(10));
            assertTrue(fixture.completed.isEmpty());

            fixture.encounters.tick(TimeUnit.SECONDS.toNanos(11));
            awaitQuestEvents();
            assertNull(fixture.scene.getEntityById(target.getId()));
            assertEquals(List.of("Q1000910"), fixture.completed);
            assertEquals(QUEST_STATE_FINISHED, fixture.quest.getState());
        }
    }

    @Test
    void nicoleChestCreditsOnlyTheNearbyOwnerFinishingTheInteraction() throws Exception {
        try (var fixture = new Fixture(2)) {
            fixture.encounters.tick();
            var chest = (EntityGadget) fixture.scene.getEntities().values().iterator().next();
            var start = GadgetInteractReq.newBuilder()
                    .setOpType(InterOpType.InterOpType_INTER_OP_START).build();
            var finish = GadgetInteractReq.newBuilder()
                    .setOpType(InterOpType.InterOpType_INTER_OP_FINISH).build();
            chest.getContent().onInteract(new TestWorld.TestPlayer(), finish);
            fixture.player.getPosition().addX(10);
            chest.getContent().onInteract(fixture.player, finish);
            fixture.player.getPosition().addX(-10);
            chest.getContent().onInteract(fixture.player, start);
            awaitQuestEvents();
            assertTrue(fixture.completed.isEmpty());

            chest.getContent().onInteract(fixture.player, finish);
            chest.getContent().onInteract(fixture.player, finish);
            awaitQuestEvents();
            assertEquals(List.of("Q7615906"), fixture.completed);
            assertEquals(1, fixture.player.getPlayerProgress().getCurrentProgress("Q7615906"));
            fixture.encounters.tick();
            assertTrue(fixture.scene.getEntities().isEmpty());
        }
    }

    private static void awaitQuestEvents() throws Exception {
        QuestManager.eventExecutor.submit(() -> {}).get(5, TimeUnit.SECONDS);
    }

    private static final class Fixture implements AutoCloseable {
        final boolean scripts = SERVER.game.enableScriptInBigWorld;
        final boolean questing = GAME_OPTIONS.questing.enabled;
        final emu.grasscutter.data.binout.config.ConfigGlobalCombat combat = GameData.getConfigGlobalCombat();
        final TestWorld.TestPlayer player = new TestWorld.TestPlayer() {
            @Override
            public void save() {}
        };
        final WitchHomeworkEncounters encounters = new WitchHomeworkEncounters(player);
        final WitchHomeworkEncounters.Objective objective;
        final Scene scene;
        final List<String> completed = new ArrayList<>();
        final GameQuest quest;
        final QuestData previousQuest;
        final GadgetData previousGadget;
        final it.unimi.dsi.fastutil.ints.Int2ObjectMap<MonsterData> previousMonsters =
                new it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap<>();

        Fixture(int index) {
            SERVER.game.enableScriptInBigWorld = true;
            GAME_OPTIONS.questing.enabled = true;
            objective = WitchHomeworkEncounters.OBJECTIVES.get(index);
            var world = TestWorld.create(player);
            scene = new Scene(world, TestWorld.sceneData(objective.sceneId(), SceneType.SCENE_WORLD)) {
                @Override
                public synchronized void addEntity(GameEntity entity) {
                    getEntities().put(entity.getId(), entity);
                }
            };
            player.setScene(scene);
            player.setSceneLoadState(Player.SceneLoadState.LOADED);
            player.getPosition().set(objective.position());
            objective.rounds().stream().flatMap(wave -> wave.enemies().stream()).distinct().forEach(id -> {
                var data = JsonUtils.decode("{id:%d,hpBase:50,type:MONSTER_ORDINARY}".formatted(id),
                        MonsterData.class);
                previousMonsters.put(id, GameData.getMonsterDataMap().put(id, data));
            });
            previousGadget = GameData.getGadgetDataMap().put(70211101,
                    JsonUtils.decode("{id:70211101,type:Chest}", GadgetData.class));
            int id = objective.questId();
            int parentId = id / 100;
            var parent = new GameMainQuest(player, parentId) {
                @Override
                public void tryFinishSubQuests(QuestContent type, String key, int... params) {
                    if (type == QUEST_CONTENT_LUA_NOTIFY) {
                        completed.add(key);
                        getChildQuestById(id).setState(QUEST_STATE_FINISHED);
                    }
                }
            };
            var conditions = objective.rounds().stream().map(wave ->
                    "{type:QUEST_CONTENT_LUA_NOTIFY,param:[0,0],param_str:'%s',count:1}"
                            .formatted(wave.signal())).toList();
            var data = JsonUtils.decode("{subId:%d,mainId:%d,finishCond:[%s],failCond:[]}"
                    .formatted(id, parentId, String.join(",", conditions)), QuestData.class);
            previousQuest = GameData.getQuestDataMap().put(id, data);
            quest = new GameQuest(parent, data);
            quest.setState(QUEST_STATE_UNFINISHED);
            parent.getChildQuests().put(id, quest);
            player.getQuestManager().getMainQuests().put(parentId, parent);
        }

        @Override
        public void close() {
            SERVER.game.enableScriptInBigWorld = scripts;
            GAME_OPTIONS.questing.enabled = questing;
            GameData.setConfigGlobalCombat(combat);
            restore(GameData.getQuestDataMap(), objective.questId(), previousQuest);
            restore(GameData.getGadgetDataMap(), 70211101, previousGadget);
            previousMonsters.forEach((id, data) -> restore(GameData.getMonsterDataMap(), id, data));
        }

        private static <T> void restore(it.unimi.dsi.fastutil.ints.Int2ObjectMap<T> map, int id, T old) {
            if (old == null) map.remove(id);
            else map.put(id, old);
        }
    }
}
