package emu.grasscutter.game.world;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.GadgetData;
import emu.grasscutter.data.excels.monster.MonsterData;
import emu.grasscutter.data.excels.quest.QuestData;
import emu.grasscutter.game.entity.*;
import emu.grasscutter.game.props.FightProperty;
import emu.grasscutter.game.props.SceneType;
import emu.grasscutter.game.quest.*;
import emu.grasscutter.game.quest.enums.QuestState;
import emu.grasscutter.net.proto.GadgetInteractReqOuterClass.GadgetInteractReq;
import emu.grasscutter.utils.JsonUtils;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
class LocalLegendsTest {
    private final TestWorld.TestPlayer host = new TestWorld.TestPlayer() {
        final QuestManager quests = new QuestManager(this);
        @Override public QuestManager getQuestManager() { return quests; }
    };
    private final TestWorld world = TestWorld.create(host);
    private int millis;
    private final TestWorld.TestScene scene = new TestWorld.TestScene(world, 3, SceneType.SCENE_WORLD) {
        @Override public void broadcastPacket(emu.grasscutter.net.packet.BasePacket packet) {}
        @Override public int getSceneTime() { return millis; }
        @Override public void addEntity(GameEntity entity) { getEntities().put(entity.getId(), entity); }
    };

    private MonsterData monster(int id) {
        return JsonUtils.decode("{id:" + id + ",hpBase:500,affix:[2101],type:MONSTER_ORDINARY}",
                MonsterData.class);
    }

    @Test
    void fateRollHasExclusiveQuantityBandsAndCannotRepeat() {
        int[] counts = new int[4];
        for(int roll=0;roll<100;roll++) {
            int value=roll;
            var rng=new Random() {
                @Override public int nextInt(int bound) { assertEquals(100,bound); return value; }
            };
            var mob=new EntityMonster(scene,monster(28022601),new Position(),new Position(),36);
            assertEquals(0, mob.rollLegendFate(rng));
            mob.setFightProperty(FightProperty.FIGHT_PROP_CUR_HP,0);
            mob.checkIfDead();
            counts[mob.rollLegendFate(rng)]++;
            assertEquals(0, mob.rollLegendFate(rng));
        }
        assertArrayEquals(new int[]{79, 15, 5, 1}, counts);
    }

    @Test
    void onlyWorldLegendsReceiveTheNewLevels() {
        var legend = monster(20012301);
        var ordinary = JsonUtils.decode("{id:20010101,affix:[]}", MonsterData.class);
        var tower = new TestWorld.TestScene(world, 33908, SceneType.SCENE_DUNGEON);
        int[] expected = {83, 100, 110, 130};
        for (int i = 0; i < expected.length; i++) {
            world.setWorldLevel(i + 6);
            assertEquals(expected[i], LocalLegends.level(scene, legend, 83));
            assertEquals(83, LocalLegends.level(scene, ordinary, 83));
            assertEquals(118, LocalLegends.level(tower, legend, 118));
            assertEquals(1f, LocalLegends.hpMultiplier(tower, legend));
            assertEquals(1f, LocalLegends.hpMultiplier(scene, ordinary));
        }
    }

    @Test
    void portalLegendHpScalesOnceAndRecalculationPreservesDamage() {
        float[] expected = {500f, 1500f, 2500f, 4000f};
        for (int i = 0; i < expected.length; i++) {
            world.setWorldLevel(i + 6);
            var capybara = new EntityMonster(scene, monster(28022601), new Position(), new Position(), 36);
            assertEquals(expected[i], capybara.getFightProperty(FightProperty.FIGHT_PROP_CUR_HP));
            capybara.damage(expected[i] / 4);
            capybara.recalcStats();
            assertEquals(expected[i], capybara.getFightProperty(FightProperty.FIGHT_PROP_BASE_HP));
            assertEquals(expected[i], capybara.getFightProperty(FightProperty.FIGHT_PROP_MAX_HP));
            assertEquals(expected[i] * .75f, capybara.getFightProperty(FightProperty.FIGHT_PROP_CUR_HP));
        }
    }

    @Test
    void finishedSubquestOrArchivedParentUnlocksEachGatedSite() {
        for (var site : LocalLegends.SITES) {
            int id = LocalLegends.prerequisite(site.monster());
            if (id == 0) continue;
            var data = JsonUtils.decode("{subId:" + id + ",mainId:" + id / 100
                    + ",finishCond:[],failCond:[]}", QuestData.class);
            var old = GameData.getQuestDataMap().put(id, data);
            try {
                var parent = new GameMainQuest() {
                    final Map<Integer, GameQuest> children = new HashMap<>();
                    @Override public Map<Integer, GameQuest> getChildQuests() { return children; }
                };
                var child = new GameQuest(parent, data);
                parent.getChildQuests().put(id, child);
                var parents = host.getQuestManager().getMainQuests();
                parents.put(id / 100, parent);
                child.setState(QuestState.QUEST_STATE_UNFINISHED);
                assertFalse(LocalLegends.eligible(scene, site.monster()));
                child.setState(QuestState.QUEST_STATE_FINISHED);
                assertTrue(LocalLegends.eligible(scene, site.monster()));
                parents.put(id / 100, new GameMainQuest() {
                    @Override public boolean isFinished() { return true; }
                });
                assertTrue(LocalLegends.eligible(scene, site.monster()));
                parents.remove(id / 100);
            } finally {
                if (old == null) GameData.getQuestDataMap().remove(id);
                else GameData.getQuestDataMap().put(id, old);
            }
        }
    }

    @Test
    void blinkExpiresButNormalInvincibilityRemains() {
        world.setWorldLevel(9);
        var furiosa = new EntityMonster(scene, monster(25133801), new Position(), new Position(), 36);
        assertEquals(130, furiosa.getLevel());
        assertEquals(4000f, furiosa.getFightProperty(FightProperty.FIGHT_PROP_MAX_HP));
        furiosa.setModifierInvincible(true);
        furiosa.damage(11000);
        millis = 2999;
        furiosa.damage(11000);
        assertTrue(furiosa.isAlive());
        millis++;
        furiosa.damage(11000);
        assertFalse(furiosa.isAlive());
        assertEquals(1, scene.kills);
        var normal = new EntityMonster(scene,
                JsonUtils.decode("{id:20010101,hpBase:500,affix:[]}", MonsterData.class),
                new Position(), new Position(), 36);
        normal.setModifierInvincible(true);
        normal.damage(600);
        millis += 60000;
        normal.damage(600);
        assertTrue(normal.isAlive());
    }

    @Test
    void moonSwitchWaitsForQuestAndBothWaves() {
        var moon = new TestWorld.TestScene(world, 102, SceneType.SCENE_WORLD) {
            @Override public void broadcastPacket(emu.grasscutter.net.packet.BasePacket packet) {}
            @Override public void addEntity(GameEntity entity) { getEntities().put(entity.getId(), entity); }
        };
        var site = LocalLegends.SITES.stream().filter(s -> s.monster() == 24090701).findFirst().orElseThrow();
        var legends = moon.getLocalLegends();
        var monsters = GameData.getMonsterDataMap();
        var gadgets = GameData.getGadgetDataMap();
        var oldOperator = gadgets.put(70360002, JsonUtils.decode("{id:70360002,type:Worktop}", GadgetData.class));
        var oldBoss = monsters.put(24090701, monster(24090701));
        var oldGuard = monsters.put(24090601, monster(24090601));
        try {
            host.getPosition().set(site.position());
            host.setScene(moon);
            moon.getPlayers().add(host);
            legends.tick(moon);
            assertTrue(moon.getEntities().isEmpty());
            host.getQuestManager().getMainQuests().put(76133, new GameMainQuest() {
                @Override public boolean isFinished() { return true; }
            });
            legends.tick(moon);
            var button = (EntityGadget) moon.getEntityByConfigId(990001, site.group());
            assertNotNull(button);
            for (int n = 1; n <= 2; n++) {
                assertTrue(legends.interact(host, button, null));
                assertTrue(legends.interact(host, button, null));
                var guards = moon.getEntities().values().stream()
                        .filter(e -> e instanceof EntityMonster).toList();
                assertEquals(n, guards.size());
                for (var guard : guards) {
                    assertEquals(24090601, guard.getEntityTypeId());
                    guard.setFightProperty(emu.grasscutter.game.props.FightProperty.FIGHT_PROP_CUR_HP, 0);
                    moon.getEntities().remove(guard.getId());
                }
            }
            assertTrue(legends.interact(host, button, null));
            legends.tick(moon);
            assertEquals(1, moon.getEntities().size());
            assertEquals(24090701, moon.getEntityByConfigId(site.config(), site.group()).getEntityTypeId());
        } finally {
            if (oldOperator == null) gadgets.remove(70360002); else gadgets.put(70360002, oldOperator);
            if (oldBoss == null) monsters.remove(24090701); else monsters.put(24090701, oldBoss);
            if (oldGuard == null) monsters.remove(24090601); else monsters.put(24090601, oldGuard);
        }
    }

    @Test
    void eachTotemTransfersToOnlyItsOwnLegendAndReturns() {
        assertEquals(12, LocalLegends.TRIALS.size());
        var gadgets = GameData.getGadgetDataMap();
        var monsters = GameData.getMonsterDataMap();
        var oldPillar = gadgets.put(73002109, JsonUtils.decode("{id:73002109,type:UIInteractGadget}", GadgetData.class));
        var oldExit = gadgets.put(70360002, JsonUtils.decode("{id:70360002,type:Worktop}", GadgetData.class));
        var oldScene = GameData.getSceneDataMap().put(3, scene.getSceneData());
        host.getPosition().set(new Position());
        host.setScene(scene);
        scene.getPlayers().add(host);
        world.transferResult = true;
        world.transferEffect = (player, props) -> player.getPosition().set(props.getTeleportTo());
        try {
            for (var t : LocalLegends.TRIALS) {
                var old = monsters.put(t.monster(), monster(t.monster()));
                try {
                    assertFalse(LocalLegends.maySpawn(scene, t.group(), t.monster()));
                    assertEquals(t, LocalLegends.trial(t.portal(), 70294002));
                    var entry = new EntityGadget(scene, 73002109, new Position());
                    entry.setGroupId(t.portal());
                    var legends = scene.getLocalLegends();
                    assertTrue(legends.interact(host, entry, GadgetInteractReq.getDefaultInstance()));
                    legends.tick(scene);
                    legends.tick(scene);
                    assertEquals(2, scene.getEntities().size());
                    assertEquals(t.monster(), scene.getEntityByConfigId(t.config(), t.group()).getEntityTypeId());
                    var exit = (EntityGadget) scene.getEntityByConfigId(990001, 133501980);
                    assertTrue(legends.interact(host, exit, null));
                    assertEquals(0, host.getPosition().computeDistance(new Position()));
                    legends.tick(scene);
                    assertTrue(scene.getEntities().isEmpty());
                } finally {
                    if (old == null) monsters.remove(t.monster());
                    else monsters.put(t.monster(), old);
                }
            }
        } finally {
            if (oldScene == null) GameData.getSceneDataMap().remove(3); else GameData.getSceneDataMap().put(3, oldScene);
            if (oldPillar == null) gadgets.remove(73002109); else gadgets.put(73002109, oldPillar);
            if (oldExit == null) gadgets.remove(70360002); else gadgets.put(70360002, oldExit);
        }
    }
}
