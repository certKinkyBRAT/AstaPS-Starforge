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
import emu.grasscutter.game.props.SceneType;
import emu.grasscutter.game.quest.enums.QuestContent;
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
        final TestWorld.TestScene scene;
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
            scene = new TestWorld.TestScene(world, objective.sceneId(), SceneType.SCENE_WORLD) {
                @Override
                public synchronized void addEntity(GameEntity entity) {
                    getEntities().put(entity.getId(), entity);
                }
            };
            player.setScene(scene);
            player.setSceneLoadState(Player.SceneLoadState.LOADED);
            player.getPosition().set(objective.position());
            objective.rounds().stream().flatMap(wave -> wave.enemies().stream()).distinct().forEach(id -> {
                var data = JsonUtils.decode("{id:%d,hpBase:50}".formatted(id), MonsterData.class);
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
