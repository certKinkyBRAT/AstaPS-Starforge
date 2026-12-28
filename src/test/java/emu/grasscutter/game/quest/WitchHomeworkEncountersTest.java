package emu.grasscutter.game.quest;

import static emu.grasscutter.config.Configuration.GAME_OPTIONS;
import static emu.grasscutter.config.Configuration.SERVER;
import static emu.grasscutter.game.quest.enums.QuestContent.QUEST_CONTENT_LUA_NOTIFY;
import static emu.grasscutter.game.quest.enums.QuestState.*;
import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.GadgetData;
import emu.grasscutter.data.excels.NpcData;
import emu.grasscutter.data.excels.monster.MonsterData;
import emu.grasscutter.data.excels.quest.QuestData;
import emu.grasscutter.game.entity.EntityGadget;
import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.entity.EntityNPC;
import emu.grasscutter.game.entity.GameEntity;
import emu.grasscutter.game.entity.gadget.GadgetWorktop;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.FightProperty;
import emu.grasscutter.game.props.SceneType;
import emu.grasscutter.game.quest.enums.QuestContent;
import emu.grasscutter.game.world.Position;
import emu.grasscutter.game.world.Scene;
import emu.grasscutter.game.world.TestWorld;
import emu.grasscutter.net.proto.GadgetInteractReqOuterClass.GadgetInteractReq;
import emu.grasscutter.net.proto.InterOpTypeOuterClass.InterOpType;
import emu.grasscutter.net.proto.SelectWorktopOptionReqOuterClass.SelectWorktopOptionReq;
import emu.grasscutter.utils.JsonUtils;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
class WitchHomeworkEncountersTest {
    @Test
    void natlanRequiresTheActiveStepAndEveryEnemyOrARealInteraction() throws Exception {
        var gadgets = GameData.getGadgetDataMap();
        var previous = gadgets.put(70360003, JsonUtils.decode("{id:70360003,type:Worktop}", GadgetData.class));
        try {
            for (var objective : NatlanEncounters.STEPS) {
                try (var f = new Fixture(WitchHomeworkEncounters.OBJECTIVES.indexOf(objective))) {
                    f.quest.setState(QUEST_STATE_UNSTARTED);
                    f.encounters.tick();
                    assertTrue(f.scene.getEntities().isEmpty());
                    f.quest.setState(QUEST_STATE_UNFINISHED);
                    f.player.getPosition().addX(objective.radius() + 2);
                    f.encounters.tick();
                    assertTrue(f.scene.getEntities().isEmpty());
                    f.player.getPosition().set(objective.position());
                    f.encounters.tick();
                    f.encounters.tick();
                    var entities = new ArrayList<>(f.scene.getEntities().values());
                    var round = objective.rounds().getFirst();
                    if (NatlanEncounters.INTERACTIONS.contains(objective.questId())) {
                        assertEquals(1, entities.size());
                        var clue = assertInstanceOf(EntityGadget.class, entities.getFirst());
                        assertTrue(f.completed.isEmpty());
                        f.scene.selectWorktopOptionWith(SelectWorktopOptionReq.newBuilder()
                                .setGadgetEntityId(clue.getId()).setOptionId(1000).build());
                    } else {
                        assertEquals(round.enemies().stream().sorted().toList(),
                                entities.stream().map(e -> ((EntityMonster) e).getEntityTypeId()).sorted().toList());
                        for (var target : entities) {
                            assertTrue(f.completed.isEmpty());
                            var monster = assertInstanceOf(EntityMonster.class, target);
                            assertTrue(monster.isQuestEncounter());
                            f.scene.getEntities().remove(target.getId());
                            monster.onDeath(0);
                            monster.onDeath(0);
                            awaitQuestEvents();
                        }
                    }
                    awaitQuestEvents();
                    f.encounters.tick();
                    assertEquals(List.of(round.signal()), f.completed);
                    assertEquals(1, f.player.getPlayerProgress().getCurrentProgress(round.signal()));
                    assertTrue(f.scene.getEntities().isEmpty());
                }
            }
        } finally {
            Fixture.restore(gadgets, 70360003, previous);
        }
    }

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
    void ventiWindRouteSpawnsOnceAndTheSundialReturnsThePlayerToTheIsland() throws Exception {
        var gadgets = GameData.getGadgetDataMap();
        var updraft = gadgets.put(40200001, JsonUtils.decode("{id:40200001,type:AirflowField}", GadgetData.class));
        var ring = gadgets.put(70690001, JsonUtils.decode("{id:70690001,type:SpeedupField}", GadgetData.class));
        try (var fixture = new Fixture(6)) {
            fixture.quest.setState(QUEST_STATE_UNSTARTED);
            var route = fixture.addVentiPlot(1000702);
            fixture.player.getPosition().set(new Position(2181.662f, 259.460f, -1735.252f));
            fixture.encounters.tick(0);
            int windGadgets = fixture.scene.getEntities().size();
            assertTrue(windGadgets > 30);
            assertEquals(1, fixture.scene.getEntities().values().stream()
                    .filter(entity -> entity.getEntityTypeId() == 40200001).count());
            fixture.encounters.tick(TimeUnit.SECONDS.toNanos(1));
            assertEquals(windGadgets, fixture.scene.getEntities().size());
            assertTrue(fixture.world.transfers.isEmpty());

            fixture.world.transferResult = true;
            fixture.world.transferEffect = (player, teleport) -> player.getPosition().set(teleport.getTeleportTo());
            fixture.player.getPosition().set(new Position(2180.980f, 258.766f, -1738.471f));
            fixture.encounters.tick(TimeUnit.SECONDS.toNanos(2));
            assertEquals(1, fixture.world.transfers.size());
            assertEquals(emu.grasscutter.server.event.player.PlayerTeleportEvent.TeleportType.SCRIPT,
                    fixture.world.transfers.getFirst().getTeleportType());
            assertTrue(fixture.player.getPosition().computeDistance(fixture.objective.position()) < 1);
            assertEquals(QUEST_STATE_UNFINISHED, route.getState());

            fixture.encounters.tick(TimeUnit.SECONDS.toNanos(3));
            fixture.encounters.tick(TimeUnit.SECONDS.toNanos(6));
            awaitQuestEvents();
            assertEquals(List.of(1000702), fixture.finishedPlots);
            fixture.encounters.tick(TimeUnit.SECONDS.toNanos(7));
            assertTrue(fixture.scene.getEntities().isEmpty());
        } finally {
            Fixture.restore(gadgets, 40200001, updraft);
            Fixture.restore(gadgets, 70690001, ring);
        }
    }

    @Test
    void ventiIslandPlotsWaitForArrivalAndTheAmbushRequiresAllFiveEnemies() throws Exception {
        try (var fixture = new Fixture(6)) {
            assertEquals(1000706, fixture.objective.questId());
            fixture.quest.setState(QUEST_STATE_UNSTARTED);
            var leadIn = fixture.addVentiPlot(1000709);
            fixture.player.getPosition().addX(60);
            fixture.encounters.tick(0);
            fixture.encounters.tick(TimeUnit.SECONDS.toNanos(4));
            awaitQuestEvents();
            assertTrue(fixture.finishedPlots.isEmpty());

            fixture.world.transferResult = true;
            fixture.world.transferEffect = (player, teleport) -> player.getPosition().set(teleport.getTeleportTo());
            fixture.player.getPosition().set(new Position(2179.310f, 259.047f, -1732.920f));
            fixture.encounters.tick(TimeUnit.SECONDS.toNanos(5));
            assertEquals(1, fixture.world.transfers.size());
            assertTrue(fixture.player.getPosition().computeDistance(fixture.objective.position()) < 1);

            fixture.encounters.tick(TimeUnit.SECONDS.toNanos(6));
            fixture.encounters.tick(TimeUnit.SECONDS.toNanos(9));
            awaitQuestEvents();
            assertEquals(QUEST_STATE_FINISHED, leadIn.getState());
            var intro = fixture.addVentiPlot(1000712);
            fixture.encounters.tick(TimeUnit.SECONDS.toNanos(10));
            fixture.encounters.tick(TimeUnit.SECONDS.toNanos(13));
            awaitQuestEvents();
            assertEquals(QUEST_STATE_FINISHED, intro.getState());
            assertEquals(List.of(1000709, 1000712), fixture.finishedPlots);

            fixture.quest.setState(QUEST_STATE_UNFINISHED);
            fixture.encounters.tick(TimeUnit.SECONDS.toNanos(14));
            var enemies = new ArrayList<>(fixture.scene.getEntities().values());
            assertEquals(List.of(20011101, 20011101, 22040201, 22040201, 22120401),
                    enemies.stream().map(GameEntity::getEntityTypeId).sorted().toList());
            for (var enemy : enemies.subList(0, 4)) fixture.scene.killEntity(enemy);
            awaitQuestEvents();
            assertTrue(fixture.completed.isEmpty());
            fixture.scene.killEntity(enemies.getLast());
            awaitQuestEvents();
            assertEquals(List.of("Q1000706"), fixture.completed);
            assertEquals(QUEST_STATE_FINISHED, fixture.quest.getState());

            var ending = fixture.addVentiPlot(1000711);
            fixture.encounters.tick(TimeUnit.SECONDS.toNanos(15));
            fixture.encounters.tick(TimeUnit.SECONDS.toNanos(18));
            awaitQuestEvents();
            assertEquals(QUEST_STATE_FINISHED, ending.getState());
            assertEquals(List.of(1000709, 1000712, 1000711), fixture.finishedPlots);
        }
    }

    @Test
    void fischlCluesCreditOnlyTheirExactNearbyInvestigation() throws Exception {
        var gadgets = GameData.getGadgetDataMap();
        var oldClue = gadgets.put(70360003, JsonUtils.decode("{id:70360003,type:Worktop}", GadgetData.class));
        var signals = List.of("Q1000303", "Q100304", "Q100305", "Q100307");
        try {
            for (int i = 0; i < signals.size(); i++) {
                try (var fixture = new Fixture(7 + i)) {
                    fixture.encounters.tick();
                    assertEquals(1, fixture.scene.getEntities().size());
                    var clue = (EntityGadget) fixture.scene.getEntities().values().iterator().next();
                    assertEquals(fixture.objective.questId(), clue.getConfigId());
                    var worktop = assertInstanceOf(GadgetWorktop.class, clue.getContent());
                    assertEquals(java.util.Set.of(1000), worktop.getWorktopOptions());
                    var selection = SelectWorktopOptionReq.newBuilder()
                            .setGadgetEntityId(clue.getId()).setOptionId(1000).build();

                    fixture.player.getPosition().addX(7);
                    fixture.scene.selectWorktopOptionWith(selection);
                    fixture.player.getPosition().set(fixture.objective.position());
                    fixture.scene.selectWorktopOptionWith(selection.toBuilder().setOptionId(999).build());
                    awaitQuestEvents();
                    assertTrue(fixture.completed.isEmpty());
                    assertSame(clue, fixture.scene.getEntityById(clue.getId()));

                    fixture.scene.selectWorktopOptionWith(selection);
                    fixture.scene.selectWorktopOptionWith(selection);
                    awaitQuestEvents();
                    var signal = signals.get(i);
                    assertEquals(List.of(signal), fixture.completed);
                    assertEquals(1, fixture.player.getPlayerProgress().getCurrentProgress(signal));
                    assertEquals(QUEST_STATE_FINISHED, fixture.quest.getState());
                    assertNull(fixture.scene.getEntityById(clue.getId()));
                }
            }
        } finally {
            Fixture.restore(gadgets, 70360003, oldClue);
        }
    }

    @Test
    void fischlNodKraiEncounterRequiresBothExiles() throws Exception {
        try (var fixture = new Fixture(11)) {
            assertEquals(1000310, fixture.objective.questId());
            assertEquals(20299, fixture.scene.getId());
            fixture.encounters.tick();
            var enemies = new ArrayList<>(fixture.scene.getEntities().values());
            assertEquals(List.of(22130005, 22130110), enemies.stream().map(GameEntity::getEntityTypeId).sorted().toList());
            fixture.scene.killEntity(enemies.getFirst());
            awaitQuestEvents();
            assertTrue(fixture.completed.isEmpty());
            fixture.scene.killEntity(enemies.getLast());
            awaitQuestEvents();
            assertEquals(List.of("Q1000310"), fixture.completed);
            assertEquals(QUEST_STATE_FINISHED, fixture.quest.getState());
        }
    }

    @Test
    void monaAbyssalFightSpawnsAtTheMarkedArenaAndRequiresAllThreeDefeats() throws Exception {
        try (var fixture = new Fixture(12)) {
            assertEquals(1000405, fixture.objective.questId());
            assertEquals(20300, fixture.scene.getId());
            fixture.player.getPosition().addZ(30);
            fixture.encounters.tick();
            assertTrue(fixture.scene.getEntities().isEmpty());

            fixture.player.getPosition().set(fixture.objective.position());
            fixture.encounters.tick();
            fixture.encounters.tick();
            var enemies = new ArrayList<>(fixture.scene.getEntities().values());
            assertEquals(List.of(22120201, 22120201, 22120401),
                    enemies.stream().map(GameEntity::getEntityTypeId).sorted().toList());
            fixture.scene.killEntity(enemies.getFirst());
            fixture.scene.killEntity(enemies.get(1));
            awaitQuestEvents();
            assertTrue(fixture.completed.isEmpty());
            fixture.scene.killEntity(enemies.getLast());
            awaitQuestEvents();
            assertEquals(List.of("Q1000405"), fixture.completed);
            assertEquals(QUEST_STATE_FINISHED, fixture.quest.getState());
        }
    }

    @Test
    void durinLibraryRestoresBothDialogueActorsAndPreservesTheNativeTalks() {
        var npcs = GameData.getNpcDataMap();
        var quests = GameData.getQuestDataMap();
        var oldDurin = npcs.put(2624, JsonUtils.decode("{id:2624}", NpcData.class));
        var oldSebas = npcs.put(15861, JsonUtils.decode("{id:15861}", NpcData.class));
        var oldIntro = quests.get(1000602);
        var oldEnding = quests.get(1000606);
        try (var fixture = new Fixture(13)) {
            fixture.quest.setState(QUEST_STATE_UNSTARTED);
            var intro = addDurinTalk(fixture, 1000602, 1000605);
            fixture.player.getPosition().set(new Position(1.160f, 56.703f, -21.727f));
            fixture.encounters.tick();
            fixture.encounters.tick();
            assertEquals(List.of(2624, 15861),
                    fixture.scene.getEntities().values().stream().map(GameEntity::getEntityTypeId).sorted().toList());
            var durin = fixture.scene.getEntities().values().stream()
                    .filter(entity -> entity.getEntityTypeId() == 2624).findFirst().orElseThrow();
            assertInstanceOf(EntityNPC.class, durin);
            assertTrue(DurinHomework.matchesChainedIntro(fixture.player, 1000605, durin));
            assertFalse(DurinHomework.matchesChainedIntro(fixture.player, 1000604, durin));
            fixture.player.getPosition().addX(13);
            assertFalse(DurinHomework.matchesChainedIntro(fixture.player, 1000605, durin));
            assertEquals(QUEST_STATE_UNFINISHED, intro.getState());

            intro.setState(QUEST_STATE_FINISHED);
            fixture.encounters.tick();
            assertTrue(fixture.scene.getEntities().isEmpty());
            var ending = addDurinTalk(fixture, 1000606, 1000609);
            fixture.encounters.tick();
            assertEquals(List.of(2624, 15861),
                    fixture.scene.getEntities().values().stream().map(GameEntity::getEntityTypeId).sorted().toList());
            assertEquals(QUEST_STATE_UNFINISHED, ending.getState());
        } finally {
            Fixture.restore(npcs, 2624, oldDurin);
            Fixture.restore(npcs, 15861, oldSebas);
            Fixture.restore(quests, 1000602, oldIntro);
            Fixture.restore(quests, 1000606, oldEnding);
        }
    }

    private static GameQuest addDurinTalk(Fixture fixture, int id, int talkId) {
        var data = JsonUtils.decode(
                """
                {subId:%d,mainId:10006,
                 finishCond:[{type:QUEST_CONTENT_COMPLETE_TALK,param:[%d,0]}],failCond:[]}
                """.formatted(id, talkId),
                QuestData.class);
        GameData.getQuestDataMap().put(id, data);
        var quest = new GameQuest(fixture.quest.getMainQuest(), data);
        quest.setState(QUEST_STATE_UNFINISHED);
        quest.getMainQuest().getChildQuests().put(id, quest);
        return quest;
    }

    @Test
    void durinWavesRespawnAfterReentryAndCreditTheirOwnQuestStep() throws Exception {
        var expected = List.of(
                List.of(20010901, 20010901, 26090501, 26090501, 26090501),
                List.of(21040201),
                List.of(20051101, 20051101));
        for (int wave = 0; wave < expected.size(); wave++) {
            try (var fixture = new Fixture(13 + wave)) {
                fixture.encounters.tick();
                assertEquals(expected.get(wave).size(), fixture.scene.getEntities().size());
                fixture.player.setSceneLoadState(Player.SceneLoadState.LOADING);
                fixture.encounters.tick();
                assertTrue(fixture.scene.getEntities().isEmpty());
                fixture.player.setSceneLoadState(Player.SceneLoadState.LOADED);
                fixture.encounters.tick();
                fixture.encounters.tick();
                var enemies = new ArrayList<>(fixture.scene.getEntities().values());
                assertEquals(expected.get(wave), enemies.stream().map(GameEntity::getEntityTypeId).sorted().toList());
                for (var enemy : enemies.subList(0, enemies.size() - 1)) fixture.scene.killEntity(enemy);
                awaitQuestEvents();
                assertTrue(fixture.completed.isEmpty());
                fixture.scene.killEntity(enemies.getLast());
                awaitQuestEvents();
                assertEquals(List.of("Q" + (1000603 + wave)), fixture.completed);
                assertEquals(QUEST_STATE_FINISHED, fixture.quest.getState());
            }
        }
    }

    @Test
    void razorRifthoundFightsCreditOnlyTheirOwnClearedEncounter() throws Exception {
        var enemiesByStep = List.of(
                List.of(22050201), List.of(22050201),
                List.of(22040101, 22040201, 22040201, 22040201, 22050201));
        var signals = List.of("Q1000802", "Q1000808", "Q1000805");
        for (int step = 0; step < signals.size(); step++) {
            try (var fixture = new Fixture(16 + step)) {
                assertEquals(20301, fixture.scene.getId());
                fixture.encounters.tick();
                fixture.encounters.tick();
                var enemies = new ArrayList<>(fixture.scene.getEntities().values());
                assertEquals(enemiesByStep.get(step),
                        enemies.stream().map(GameEntity::getEntityTypeId).sorted().toList());
                for (var enemy : enemies.subList(0, enemies.size() - 1)) fixture.scene.killEntity(enemy);
                awaitQuestEvents();
                assertTrue(fixture.completed.isEmpty());
                fixture.scene.killEntity(enemies.getLast());
                awaitQuestEvents();
                assertEquals(List.of(signals.get(step)), fixture.completed);
                assertEquals(QUEST_STATE_FINISHED, fixture.quest.getState());
            }
        }
    }

    @Test
    void razorRouteContinuesOnlyAtTheMarkerAndRestoresTheFinalDialogueActor() throws Exception {
        var npcs = GameData.getNpcDataMap();
        var previous = npcs.put(1011, JsonUtils.decode("{id:1011}", NpcData.class));
        try (var fixture = new Fixture(16)) {
            fixture.quest.setState(QUEST_STATE_UNSTARTED);
            var route = fixture.addPlot(1000807, 10008);
            fixture.encounters.tick(0);
            fixture.encounters.tick(TimeUnit.SECONDS.toNanos(4));
            awaitQuestEvents();
            assertTrue(fixture.finishedPlots.isEmpty());
            fixture.player.getPosition().set(new Position(2109.359f, 253.681f, -401.219f));
            fixture.encounters.tick(TimeUnit.SECONDS.toNanos(5));
            fixture.encounters.tick(TimeUnit.SECONDS.toNanos(8));
            awaitQuestEvents();
            assertEquals(List.of(1000807), fixture.finishedPlots);
            assertEquals(QUEST_STATE_FINISHED, route.getState());

            var parent = fixture.quest.getMainQuest();
            var data = JsonUtils.decode(
                    """
                    {subId:1000806,mainId:10008,finishParent:true,
                     finishCond:[{type:QUEST_CONTENT_COMPLETE_TALK,param:[1000806,0]}],failCond:[]}
                    """,
                    QuestData.class);
            var talk = new GameQuest(parent, data);
            parent.getChildQuests().put(1000806, talk);
            talk.setState(QUEST_STATE_UNFINISHED);
            fixture.encounters.tick(TimeUnit.SECONDS.toNanos(9));
            fixture.encounters.tick(TimeUnit.SECONDS.toNanos(10));
            assertEquals(1, fixture.scene.getEntities().size());
            var razor = fixture.scene.getEntities().values().iterator().next();
            assertInstanceOf(EntityNPC.class, razor);
            assertEquals(1011, razor.getEntityTypeId());
            assertEquals(1000806, razor.getConfigId());
            assertEquals(QUEST_STATE_UNFINISHED, talk.getState());
        } finally {
            Fixture.restore(npcs, 1011, previous);
        }
    }

    @Test
    void varkaTrainingResumesAtTheGroundAndRequiresBothDummyRounds() throws Exception {
        var gadgets = GameData.getGadgetDataMap();
        var standard = gadgets.put(70300111, JsonUtils.decode("{id:70300111,type:Gadget,jsonName:SceneObj_Event_QQTotem}", GadgetData.class));
        var special = gadgets.put(70300113, JsonUtils.decode("{id:70300113,type:Gadget,jsonName:SceneObj_Event_QQTotem}", GadgetData.class));
        try (var fixture = new Fixture(0)) {
            fixture.quest.setState(QUEST_STATE_UNSTARTED);
            fixture.player.getQuestManager().getMainQuests().remove(10010);
            var parent = new GameMainQuest(fixture.player, 70074) {
                @Override
                public void tryFinishSubQuests(QuestContent type, String key, int... params) {
                    if (type == QuestContent.QUEST_CONTENT_FINISH_PLOT) {
                        getChildQuestById(params[0]).setState(QUEST_STATE_FINISHED);
                        fixture.finishedPlots.add(params[0]);
                    } else if (type == QUEST_CONTENT_LUA_NOTIFY) {
                        getChildQuestById(Integer.parseInt(key.substring(1))).setState(QUEST_STATE_FINISHED);
                        fixture.completed.add(key);
                    }
                }
            };
            fixture.player.getQuestManager().getMainQuests().put(70074, parent);
            var intro = addVarkaStep(parent, 7007412);
            fixture.encounters.tick(0);
            fixture.encounters.tick(TimeUnit.SECONDS.toNanos(4));
            awaitQuestEvents();
            assertEquals(QUEST_STATE_UNFINISHED, intro.getState());

            fixture.player.getPosition().set(new Position(2264.657f, 236.351f, -733.673f));
            fixture.encounters.tick(TimeUnit.SECONDS.toNanos(5));
            fixture.encounters.tick(TimeUnit.SECONDS.toNanos(8));
            awaitQuestEvents();
            assertEquals(List.of(7007412), fixture.finishedPlots);

            addVarkaStep(parent, 7007411);
            fixture.encounters.tick(TimeUnit.SECONDS.toNanos(9));
            fixture.encounters.tick(TimeUnit.SECONDS.toNanos(12));
            awaitQuestEvents();
            assertEquals(List.of(7007412, 7007411), fixture.finishedPlots);

            addVarkaStep(parent, 7007403);
            fixture.encounters.tick();
            fixture.encounters.tick();
            var targets = new ArrayList<>(fixture.scene.getEntities().values());
            assertEquals(5, targets.size());
            for (var dummy : targets.subList(0, 4)) fixture.scene.killEntity(dummy);
            awaitQuestEvents();
            assertTrue(fixture.completed.isEmpty());
            fixture.scene.killEntity(targets.getLast());
            awaitQuestEvents();
            assertEquals(List.of("Q7007403"), fixture.completed);

            addVarkaStep(parent, 7007410);
            fixture.encounters.tick();
            var specialDummy = assertInstanceOf(EntityGadget.class,
                    fixture.scene.getEntities().values().iterator().next());
            assertEquals(70300113, specialDummy.getGadgetId());
            assertTrue(specialDummy.getFightProperty(FightProperty.FIGHT_PROP_CUR_HP) > 80);
            fixture.scene.killEntity(specialDummy);
            awaitQuestEvents();
            assertEquals(List.of("Q7007403", "Q7007410"), fixture.completed);
        } finally {
            Fixture.restore(gadgets, 70300111, standard);
            Fixture.restore(gadgets, 70300113, special);
        }
    }

    @Test
    void varkaPigeonApproachRequiresTheClearingAndRestoresTheRemainingTalkActors() throws Exception {
        var monsters = GameData.getMonsterDataMap();
        var oldPigeon = monsters.put(28030307,
                JsonUtils.decode("{id:28030307,type:MONSTER_ORDINARY,hpBase:50}", MonsterData.class));
        var npcs = GameData.getNpcDataMap();
        var oldVarka = npcs.put(1310, JsonUtils.decode("{id:1310}", NpcData.class));
        var oldElla = npcs.put(1565, JsonUtils.decode("{id:1565}", NpcData.class));
        try (var fixture = new Fixture(0)) {
            fixture.player.getQuestManager().getMainQuests().remove(10010);
            var parent = new GameMainQuest(fixture.player, 70074) {
                @Override
                public void tryFinishSubQuests(QuestContent type, String key, int... params) {
                    if (type == QUEST_CONTENT_LUA_NOTIFY && key.equals("Q7007407")) {
                        getChildQuestById(7007407).setState(QUEST_STATE_FINISHED);
                        fixture.completed.add(key);
                    }
                }
            };
            fixture.player.getQuestManager().getMainQuests().put(70074, parent);
            var approach = addVarkaStep(parent, 7007407);
            fixture.player.getPosition().set(new Position(1925, 220.867f, -1100.694f));
            fixture.encounters.tick(0);
            fixture.encounters.tick(TimeUnit.SECONDS.toNanos(5));
            awaitQuestEvents();
            assertEquals(QUEST_STATE_UNFINISHED, approach.getState());
            assertEquals(3, fixture.scene.getEntities().size());

            fixture.player.getPosition().set(new Position(1910.726f, 220.867f, -1100.694f));
            fixture.encounters.tick(TimeUnit.SECONDS.toNanos(6));
            fixture.encounters.tick(TimeUnit.SECONDS.toNanos(7));
            awaitQuestEvents();
            assertTrue(fixture.completed.isEmpty());
            fixture.encounters.tick(TimeUnit.SECONDS.toNanos(8));
            awaitQuestEvents();
            assertEquals(List.of("Q7007407"), fixture.completed);
            assertEquals(1, fixture.player.getPlayerProgress().getCurrentProgress("Q7007407"));

            var windriseTalk = addVarkaStep(parent, 7007408);
            fixture.player.getPosition().set(new Position(1933.467f, 220.590f, -1097.357f));
            fixture.encounters.tick();
            assertEquals(List.of(1310), fixture.scene.getEntities().values().stream()
                    .map(GameEntity::getEntityTypeId).toList());
            assertEquals(QUEST_STATE_UNFINISHED, windriseTalk.getState());
            windriseTalk.setState(QUEST_STATE_FINISHED);

            var gorgeTalk = addVarkaStep(parent, 7007409);
            fixture.player.getPosition().set(new Position(1597.282f, 245.475f, -1592.992f));
            fixture.encounters.tick();
            assertEquals(List.of(1310, 1565), fixture.scene.getEntities().values().stream()
                    .map(GameEntity::getEntityTypeId).sorted().toList());
            assertEquals(QUEST_STATE_UNFINISHED, gorgeTalk.getState());
        } finally {
            Fixture.restore(monsters, 28030307, oldPigeon);
            Fixture.restore(npcs, 1310, oldVarka);
            Fixture.restore(npcs, 1565, oldElla);
        }

        var crouch = emu.grasscutter.net.proto.MotionStateOuterClass.MotionState.MotionState_MOTION_CROUCH_MOVE;
        var run = emu.grasscutter.net.proto.MotionStateOuterClass.MotionState.MotionState_MOTION_RUN;
        assertTrue(VarkaHomework.isQuietMotion(crouch));
        assertFalse(VarkaHomework.isQuietMotion(run));
    }

    private static GameQuest addVarkaStep(GameMainQuest parent, int id) {
        var data = JsonUtils.decode("{subId:%d,mainId:70074,finishCond:[],failCond:[]}".formatted(id),
                QuestData.class);
        var step = new GameQuest(parent, data);
        step.setState(QUEST_STATE_UNFINISHED);
        parent.getChildQuests().put(id, step);
        return step;
    }

    @Test
    void lohenRuinGuardCreditsOnlyItsQuestAndRestoresTheLaterTalkActors() throws Exception {
        var npcs = GameData.getNpcDataMap();
        var ids = List.of(1312, 1313, 1320, 1322, 1326);
        var previous = ids.stream().map(id -> npcs.put(id,
                JsonUtils.decode("{id:%d}".formatted(id), NpcData.class))).toList();
        try (var fixture = new Fixture(19)) {
            assertEquals(7009604, fixture.objective.questId());
            fixture.quest.setState(QUEST_STATE_UNSTARTED);
            var retry = fixture.addPlot(7009609, 70096);
            fixture.encounters.tick(0);
            fixture.encounters.tick(TimeUnit.SECONDS.toNanos(3));
            awaitQuestEvents();
            assertEquals(QUEST_STATE_FINISHED, retry.getState());
            assertTrue(fixture.scene.getEntities().isEmpty());
            fixture.quest.setState(QUEST_STATE_UNFINISHED);
            fixture.player.getPosition().addX(46);
            fixture.encounters.tick();
            assertTrue(fixture.scene.getEntities().isEmpty());
            fixture.player.getPosition().set(fixture.objective.position());
            fixture.encounters.tick();
            fixture.encounters.tick();
            var guard = assertInstanceOf(EntityMonster.class,
                    fixture.scene.getEntities().values().iterator().next());
            assertEquals(24010101, guard.getEntityTypeId());
            assertEquals(1, fixture.scene.getEntities().size());
            assertTrue(fixture.completed.isEmpty());
            fixture.scene.killEntity(guard);
            awaitQuestEvents();
            assertEquals(List.of("Q7009604"), fixture.completed);
            assertEquals(QUEST_STATE_FINISHED, fixture.quest.getState());

            var parent = fixture.quest.getMainQuest();
            var canyon = addLohenDialogue(parent, 7009607, 7009604);
            fixture.encounters.tick();
            assertEquals(List.of(1312, 1313, 1326), fixture.scene.getEntities().values().stream()
                    .map(GameEntity::getEntityTypeId).sorted().toList());
            assertEquals(QUEST_STATE_UNFINISHED, canyon.getState());
            canyon.setState(QUEST_STATE_FINISHED);

            var mountain = addLohenDialogue(parent, 7009605, 7009605);
            var storyScene = new Scene(fixture.world, TestWorld.sceneData(20369, SceneType.SCENE_WORLD)) {
                @Override
                public synchronized void addEntity(GameEntity entity) {
                    getEntities().put(entity.getId(), entity);
                }
            };
            fixture.player.setScene(storyScene);
            fixture.player.getPosition().set(new Position(1138.801f, 506.244f, -832.067f));
            fixture.encounters.tick();
            assertEquals(List.of(1320, 1326), storyScene.getEntities().values().stream()
                    .map(GameEntity::getEntityTypeId).sorted().toList());
            assertEquals(QUEST_STATE_UNFINISHED, mountain.getState());
            mountain.setState(QUEST_STATE_FINISHED);

            var lair = addLohenDialogue(parent, 7009606, 7009606);
            fixture.player.setScene(fixture.scene);
            fixture.player.getPosition().set(new Position(2522.423f, 225.434f, 85.843f));
            fixture.encounters.tick();
            assertEquals(List.of(1322, 1326), fixture.scene.getEntities().values().stream()
                    .map(GameEntity::getEntityTypeId).sorted().toList());
            assertEquals(QUEST_STATE_UNFINISHED, lair.getState());
        } finally {
            for (int i = 0; i < ids.size(); i++) Fixture.restore(npcs, ids.get(i), previous.get(i));
        }
    }

    private static GameQuest addLohenDialogue(GameMainQuest parent, int id, int talk) {
        var data = JsonUtils.decode("""
                {subId:%d,mainId:70096,
                 finishCond:[{type:QUEST_CONTENT_COMPLETE_TALK,param:[%d,0]}],failCond:[]}
                """.formatted(id, talk), QuestData.class);
        var step = new GameQuest(parent, data);
        step.setState(QUEST_STATE_UNFINISHED);
        parent.getChildQuests().put(id, step);
        return step;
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

    @Test
    void snezhnayaRequiresAnActiveStepAndAllKillsOrAnInvestigation() throws Exception {
        var gadgets = GameData.getGadgetDataMap();
        var previous = gadgets.put(70360003, JsonUtils.decode("{id:70360003,type:Worktop}", GadgetData.class));
        try {
            for (var objective : SnezhnayaEncounters.OBJECTIVES) {
                try (var fixture = new Fixture(objective)) {
                    var wave = objective.rounds().getFirst();
                    fixture.quest.setState(QUEST_STATE_UNSTARTED);
                    fixture.encounters.tick();
                    assertTrue(fixture.scene.getEntities().isEmpty());
                    fixture.quest.setState(QUEST_STATE_UNFINISHED);
                    fixture.player.getPosition().addX(100);
                    fixture.encounters.tick();
                    assertTrue(fixture.scene.getEntities().isEmpty());
                    fixture.player.getPosition().set(objective.position());
                    fixture.encounters.tick();
                    fixture.encounters.tick();
                    var entities = new ArrayList<>(fixture.scene.getEntities().values());
                    if (SnezhnayaEncounters.isInteraction(objective.questId())) {
                        assertEquals(1, entities.size());
                        var clue = assertInstanceOf(EntityGadget.class, entities.getFirst());
                        var selection = SelectWorktopOptionReq.newBuilder()
                                .setGadgetEntityId(clue.getId()).setOptionId(1000).build();
                        assertTrue(fixture.completed.isEmpty());
                        fixture.scene.selectWorktopOptionWith(selection);
                    } else {
                        assertFalse(wave.enemies().isEmpty());
                        assertEquals(wave.enemies().stream().sorted().toList(),
                                entities.stream().map(GameEntity::getEntityTypeId).sorted().toList());
                        for (var entity : entities) {
                            assertTrue(fixture.completed.isEmpty());
                            var enemy = assertInstanceOf(EntityMonster.class, entity);
                            assertTrue(enemy.isQuestEncounter());
                            fixture.scene.getEntities().remove(enemy.getId());
                            enemy.onDeath(0);
                            enemy.onDeath(0);
                            awaitQuestEvents();
                        }
                    }
                    awaitQuestEvents();
                    assertEquals(List.of(wave.signal()), fixture.completed);
                    assertEquals(1, fixture.player.getPlayerProgress().getCurrentProgress(wave.signal()));
                }
            }
        } finally {
            Fixture.restore(gadgets, 70360003, previous);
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
        final TestWorld world;
        final Scene scene;
        final List<String> completed = new ArrayList<>();
        final List<Integer> finishedPlots = new ArrayList<>();
        final GameQuest quest;
        final QuestData previousQuest;
        final GadgetData previousGadget;
        final it.unimi.dsi.fastutil.ints.Int2ObjectMap<MonsterData> previousMonsters =
                new it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap<>();

        Fixture(int index) {
            this(WitchHomeworkEncounters.OBJECTIVES.get(index));
        }

        Fixture(WitchHomeworkEncounters.Objective selected) {
            SERVER.game.enableScriptInBigWorld = true;
            GAME_OPTIONS.questing.enabled = true;
            objective = selected;
            world = TestWorld.create(player);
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
                    } else if (type == QuestContent.QUEST_CONTENT_FINISH_PLOT
                            && (id == 1000706 || id == 1000802 || id == 7009604)) {
                        var plot = getChildQuestById(params[0]);
                        if (plot != null && plot.getState() == QUEST_STATE_UNFINISHED) {
                            finishedPlots.add(params[0]);
                            plot.setState(QUEST_STATE_FINISHED);
                        }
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

        GameQuest addVentiPlot(int id) {
            return addPlot(id, 10007);
        }

        GameQuest addPlot(int id, int mainId) {
            var data = JsonUtils.decode(
                    """
                    {subId:%d,mainId:%d,
                     finishCond:[{type:QUEST_CONTENT_FINISH_PLOT,param:[%d,0],param_str:''}],failCond:[]}
                    """.formatted(id, mainId, id),
                    QuestData.class);
            var plot = new GameQuest(quest.getMainQuest(), data);
            plot.setState(QUEST_STATE_UNFINISHED);
            quest.getMainQuest().getChildQuests().put(id, plot);
            return plot;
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
