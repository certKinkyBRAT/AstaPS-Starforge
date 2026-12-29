package emu.grasscutter.game.world;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import dev.morphia.Datastore;
import emu.grasscutter.Grasscutter;
import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.GadgetData;
import emu.grasscutter.database.DatabaseManager;
import emu.grasscutter.game.entity.EntityGadget;
import emu.grasscutter.game.props.SceneType;
import emu.grasscutter.scripts.ScriptLoader;
import emu.grasscutter.scripts.data.*;
import emu.grasscutter.utils.JsonUtils;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
class WindrestPeakTest {
    private static boolean bigWorld;
    private static final Map<Integer, GadgetData> saved = new HashMap<>();

    @BeforeAll static void init() throws Exception {
        ScriptLoader.init();
        bigWorld = Grasscutter.getConfig().server.game.enableScriptInBigWorld;
        Grasscutter.getConfig().server.game.enableScriptInBigWorld = false;
        for (int id : List.of(70290150, 70360024, 70211012, 70350083, 70211032, 70350081,
                73124014, 70710010, 70710113, 70360001, 73190024, 70217045)) {
            String type = id == 70350083 || id == 70350081 ? "Worktop"
                    : id == 70211012 || id == 70211032 || id == 73190024 || id == 70217045 ? "Chest" : "Gadget";
            saved.put(id, GameData.getGadgetDataMap().put(id, JsonUtils.decode(
                    "{id:" + id + ",type:'" + type + "',jsonName:'Test'}", GadgetData.class)));
        }
    }

    @AfterAll static void restore() {
        Grasscutter.getConfig().server.game.enableScriptInBigWorld = bigWorld;
        saved.forEach((id, value) -> {
            if (value == null) GameData.getGadgetDataMap().remove(id.intValue());
            else GameData.getGadgetDataMap().put(id.intValue(), value);
        });
    }

    private SceneGroup group(int id, int config, int type) {
        var group = SceneGroup.of(id);
        group.setLoaded(true);
        group.gadgets = new HashMap<>();
        group.monsters = new HashMap<>();
        group.triggers = new HashMap<>();
        group.regions = new HashMap<>();
        group.variables = List.of();
        group.suites = List.of(new SceneSuite());
        var g = WindrestPeak.add(group, config, type, new Position(3000, 250, -500));
        if (WindrestPeak.ordinary(type)) g.state = 101;
        return group;
    }

    @Test void harpastumAndRoyalSealsUseTheArea77Outline() {
        Assumptions.assumeTrue(WorldAreaIndex.forScene(3).hasArea(77), "requires the scene 3 outlines");
        var host = new TestWorld.TestPlayer() {
            final emu.grasscutter.game.player.TeamManager team = new emu.grasscutter.game.player.TeamManager();
            @Override public emu.grasscutter.game.player.TeamManager getTeamManager() { return team; }
        };
        var scene = new TestWorld.TestScene(TestWorld.create(host), 3, SceneType.SCENE_WORLD);
        host.setScene(scene);
        host.getPosition().set(new Position(3755, 298, -284));
        WindrestPeak.syncAbilities(host, false);
        assertEquals(4, host.getTeamManager().getTeamAbilityEmbryos().size());
        assertTrue(host.getTeamManager().getTeamAbilityEmbryos().contains("DynamicAbility_V6_5_QuickMove"));
        var chest = new EntityGadget(scene, 70211032, new Position(2831, 198, -779));
        chest.setGroupId(133009146);
        var items = GameData.getItemDataMap();
        var old = items.put(121601, JsonUtils.decode("{id:121601,itemType:'ITEM_MATERIAL',stackLimit:2}",
                emu.grasscutter.data.excels.ItemData.class));
        try {
            assertEquals(121601, WindrestTreasury.bonus(host, chest, "luxurious"));
            assertEquals(121601, WindrestTreasury.bonus(host, chest, "precious"));
            assertEquals(0, WindrestTreasury.bonus(host, chest, "exquisite"));
            assertEquals(0, WindrestTreasury.bonus(new TestWorld.TestPlayer(), chest, "precious"));
            host.getPosition().set(new Position(0, 0, 0));
            chest.getPosition().set(host.getPosition());
            WindrestPeak.syncAbilities(host, true);
            assertTrue(host.getTeamManager().getTeamAbilityEmbryos().isEmpty());
            assertEquals(0, WindrestTreasury.bonus(host, chest, "precious"));
        } finally {
            if (old == null) items.remove(121601);
            else items.put(121601, old);
        }
    }

    @Test void nativeOverridesAndOtherScenesArePreserved() {
        var g = group(133009095, 95002, 70350083);
        WindrestPeak.prepare(4, g);
        assertFalse(g.windrest);
        g.suites.getFirst().triggers = List.of("Custom");
        WindrestPeak.prepare(3, g);
        assertFalse(g.windrest);
        var search = group(133009076, 76001, 73077271);
        search.gadgets.get(76001).drop_tag = "custom";
        WindrestPeak.prepare(3, search);
        assertEquals("custom", search.gadgets.get(76001).drop_tag);
    }

    // Isolate the group writer just as ChestConsumptionPersistenceTest does.
    private final BlockingQueue<SceneGroupInstance> snapshots = new LinkedBlockingQueue<>();
    private java.lang.reflect.Field datastore;
    private Object previous;

    @BeforeEach void captureSaves(TestInfo test) throws Exception {
        if (!test.getTags().contains("integration")) return;
        datastore = DatabaseManager.class.getDeclaredField("gameDatastore");
        datastore.setAccessible(true);
        previous = datastore.get(null);
        datastore.set(null, java.lang.reflect.Proxy.newProxyInstance(Datastore.class.getClassLoader(),
                new Class<?>[]{Datastore.class}, (proxy, method, args) -> {
                    if (method.getName().equals("save") && args[0] instanceof SceneGroupInstance instance) {
                        var gson = new Gson();
                        snapshots.add(gson.fromJson(gson.toJson(instance), SceneGroupInstance.class));
                        return instance;
                    }
                    throw new UnsupportedOperationException(method.getName());
                }));
    }

    @AfterEach void restoreStore() throws Exception {
        if (datastore != null) datastore.set(null, previous);
    }

    private void assertSaved(int group) throws Exception {
        // Group load and gadget state changes may have queued earlier writes.
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() < deadline) {
            var copy = snapshots.poll(deadline - System.nanoTime(), TimeUnit.NANOSECONDS);
            if (copy == null) break;
            if (copy.getGroupId() == group && WindrestPeak.done(copy)) return;
        }
        fail("No completion snapshot for " + group);
    }

    @Test @Tag("integration")
    void eachStarterAndTheMonumentsCanFailRetryAndFinishOnlyOnce() throws Exception {
        var groups = new ArrayList<>(WindrestTrial.TRIALS.keySet());
        groups.add(WindrestPeak.MONUMENTS);
        for (int id : groups) {
            var host = new TestWorld.TestPlayer();
            var scene = new TestWorld.TestScene(TestWorld.create(host), 3, SceneType.SCENE_WORLD);
            host.setScene(scene);
            boolean rings = id == WindrestPeak.MONUMENTS;
            var g = rings ? group(id, 186001, 70211022) : group(id, 900001, 70350083);
            WindrestPeak.prepare(3, g);
            WindrestPeak.prepare(3, g);
            assertTrue(g.timeTrial);
            int config = WindrestTrial.TRIALS.getOrDefault(id, 186001);
            var meta = g.gadgets.get(config);
            assertEquals(101, meta.state);
            assertTrue(meta.isOneoff);
            assertEquals("mondstadt", meta.rewardRegion);
            var instance = new SceneGroupInstance(g, host);
            scene.getScriptManager().getCachedGroupInstances().put(g.id, instance);
            scene.getScriptManager().loadGroupFromScript(g);
            var chest = new EntityGadget(scene, 70211012, meta.pos);
            chest.setConfigId(config);
            chest.setGroupId(id);
            chest.setState(101);
            scene.getEntities().put(chest.getId(), chest);
            var origin = new Position(3000, 250, -500);
            var route = WindrestTrial.course(id, origin);
            if (rings) assertTrue(WindrestTrial.start(scene, instance, origin));
            else {
                var board = new EntityGadget(scene, 70350083, origin);
                board.setGroupId(g.id);
                board.setConfigId(900001);
                board.setMetaGadget(g.gadgets.get(900001));
                board.buildContent();
                assertTrue(WindrestPeak.setup(board, instance));
                assertTrue(((emu.grasscutter.game.entity.gadget.GadgetWorktop) board.getContent())
                        .getWorktopOptions().contains(7));
                scene.getEntities().put(board.getId(), board);
                host.getPosition().set(new Position(origin).addZ(10));
                assertFalse(WindrestPeak.use(host, board));
                host.getPosition().set(origin);
                assertTrue(WindrestPeak.use(host, board));
                scene.getEntities().remove(board.getId());
            }
            assertFalse(WindrestTrial.start(scene, instance, origin));
            var trial = scene.getChallenge();
            trial.done();
            assertTrue(trial.inProgress());
            var first = route.getFirst().clone().addY(-.8f);
            TimeTrial.move(trial, first, first);
            assertEquals(1, trial.getScore().get());
            trial.setStartedAt(-200);
            trial.onCheckTimeOut();
            assertFalse(trial.inProgress());
            assertFalse(WindrestPeak.done(instance));
            assertEquals(101, chest.getState());
            assertEquals(1, scene.getEntities().size());
            assertTrue(WindrestTrial.start(scene, instance, origin));
            for (var point : route) {
                var feet = point.clone().addY(-.8f);
                TimeTrial.move(scene.getChallenge(), feet, feet);
            }
            assertTrue(scene.getChallenge().isSuccess());
            assertSaved(id);
            assertEquals(0, chest.getState());
            assertTrue(WindrestPeak.done(instance));
            assertFalse(WindrestTrial.start(scene, instance, origin));
            assertEquals(1, scene.getEntities().size());
        }
    }

    @Test @Tag("integration")
    void shootingTheSameTargetCannotCompleteThePortChallenge() throws Exception {
        var host = new TestWorld.TestPlayer();
        var scene = new TestWorld.TestScene(TestWorld.create(host), 3, SceneType.SCENE_WORLD);
        host.setScene(scene);
        var g = group(133004237, 237001, 73124014);
        for (int i = 2; i <= 5; i++) WindrestPeak.add(g, 237000 + i, 73124014, new Position());
        WindrestPeak.prepare(3, g);
        var instance = new SceneGroupInstance(g, host);
        var targets = new ArrayList<EntityGadget>();
        for (int i = 1; i <= 5; i++) {
            var target = new EntityGadget(scene, 73124014, new Position());
            target.setGroupId(g.id);
            target.setConfigId(237000 + i);
            scene.getEntities().put(target.getId(), target);
            targets.add(target);
        }
        for (int i = 0; i < 5; i++) WindrestTrial.shoot(scene, instance, targets.getFirst());
        assertEquals(1, scene.getChallenge().getScore().get());
        scene.getChallenge().fail();
        assertEquals(0, targets.getFirst().getState());
        assertFalse(WindrestPeak.done(instance));
        targets.forEach(target -> WindrestTrial.shoot(scene, instance, target));
        assertTrue(scene.getChallenge().isSuccess());
        assertSaved(g.id);
        assertTrue(WindrestPeak.done(instance));
    }

    @Test void bothCaveGuardsAndAllThreeCourtsAreRequiredAcrossReloads() {
        var host = new TestWorld.TestPlayer();
        for (int mask = 0; mask <= 7; mask++) {
            host.getQuestGlobalVariables().put(WindrestSeelie.MASK, mask);
            assertEquals(mask == 7, WindrestPeak.drained(host));
        }
        var g = group(133009146, 146005, 70211012);
        WindrestPeak.add(g, 146006, 70211012, new Position()).state = 101;
        WindrestPeak.add(g, 146007, 70211032, new Position()).state = 101;
        g.suites.getFirst().monsters = List.of(146009, 146010);
        WindrestPeak.prepare(3, g);
        assertEquals(Set.of(146005, 146006, 146007), g.campChests);
        var instance = new SceneGroupInstance(g, host);
        assertTrue(instance.defeatChestGuard(146009));
        assertFalse(instance.defeatChestGuard(146009));
        assertFalse(instance.isCampChestsUnlocked());
        var gson = new Gson();
        var reloaded = gson.fromJson(gson.toJson(instance), SceneGroupInstance.class);
        reloaded.setLuaGroup(g);
        assertTrue(reloaded.defeatChestGuard(146010));
        assertTrue(reloaded.isCampChestsUnlocked());
    }

    @Test void missingTreasuryLoadsItsGateAndSeparateRewardSuites() {
        var map = new HashMap<Integer, SceneGroup>();
        map.put(133009076, SceneGroup.of(133009076));
        WindrestTreasury.register(map);
        var g = map.get(WindrestTreasury.GROUP);
        WindrestTreasury.register(map);
        assertSame(g, map.get(WindrestTreasury.GROUP));
        g.load(3);
        assertTrue(g.windrest);
        assertNotNull(g.getScript());
        assertEquals(List.of(16001), g.suites.getFirst().gadgets);
        assertEquals(11, g.getSuiteByIndex(2).sceneGadgets.size());
        assertEquals(List.of(16003), g.getSuiteByIndex(3).gadgets);
        assertEquals("windrest", g.gadgets.get(16003).chestType);
        assertTrue(g.monsters.isEmpty());
        var visible = new HashSet<Integer>();
        WindrestPeak.nearby(new Position(3120, 208, -200), visible);
        assertTrue(visible.contains(g.id));
    }

    private static final List<Integer> TREASURY_ITEMS = List.of(
            105006, 43513, 43523, 43533, 43543, 43553, 44513, 44523, 44533, 44543, 44553);

    @Test void explicitTreasuryScriptTakesPriority(@org.junit.jupiter.api.io.TempDir Path dir)
            throws Exception {
        var file = java.nio.file.Files.writeString(dir.resolve("scene3_group133009016.lua"), """
                gadgets = {{config_id=16001, gadget_id=70350081, pos={x=1,y=2,z=3}, rot={x=0,y=0,z=0}}}
                init_config = {suite=1,end_suite=0,rand_suite=false}
                suites = {{monsters={},gadgets={16001},regions={},triggers={},rand_weight=100}}
                """);
        var group = SceneGroup.of(WindrestTreasury.GROUP);
        group.overrideScriptPath = file.toString();
        group.load(3);
        assertFalse(group.windrest);
        assertEquals(1, group.suites.size());
        assertEquals(1, group.gadgets.get(16001).pos.getX());
    }

    @Test @Tag("integration")
    void treasuryChecksRankChargesOnceAndRestoresOutstandingPickups() {
        class Owner extends TestWorld.TestPlayer {
            int seals = 2;
            final emu.grasscutter.game.inventory.Inventory bag =
                    new emu.grasscutter.game.inventory.Inventory(this) {
                @Override public int getItemCountById(int item) { return item == 121601 ? seals : 0; }
                @Override public boolean removeItem(int item, int count) {
                    if (item != 121601 || count > seals) return false;
                    seals -= count;
                    return true;
                }
            };
            @Override public emu.grasscutter.game.inventory.Inventory getInventory() { return bag; }
            @Override public void save() {}
            @Override public void dropMessage(Object message) {}
        }
        var player = new Owner();
        var scene = new TestWorld.TestScene(TestWorld.create(player), 3, SceneType.SCENE_WORLD);
        player.setScene(scene);
        var group = SceneGroup.of(WindrestTreasury.GROUP).load(3);
        var manager = scene.getScriptManager();
        var instance = new SceneGroupInstance(group, player);
        manager.getCachedGroupInstances().put(group.id, instance);
        manager.loadGroupFromScript(group);
        assertEquals(1, manager.restoreGroup(instance, 0));
        var gate = (EntityGadget) scene.getEntityByConfigId(16001, group.id);
        assertNotNull(gate);
        assertTrue(((emu.grasscutter.game.entity.gadget.GadgetWorktop) gate.getContent())
                .getWorktopOptions().contains(7));
        assertNull(scene.getEntityByConfigId(16003, group.id));
        var items = GameData.getItemDataMap();
        var added = new HashSet<Integer>();
        try {
            assertFalse(WindrestPeak.use(player, gate));
            player.getPosition().set(gate.getPosition());
            for (int id : TREASURY_ITEMS) {
                if (items.containsKey(id)) continue;
                String fields = id == 105006 ? "itemType:'ITEM_MATERIAL'"
                        : "itemType:'ITEM_RELIQUARY',rankLevel:5,setId:" + (id < 44000 ? 15043 : 15044);
                items.put(id, JsonUtils.decode("{id:" + id + "," + fields + "}",
                        emu.grasscutter.data.excels.ItemData.class));
                added.add(id);
            }
            player.level = 44;
            assertFalse(WindrestPeak.use(player, gate));
            assertEquals(2, player.seals);
            player.level = 45;
            var missing = items.remove(44553);
            try {
                assertFalse(WindrestPeak.use(player, gate));
                assertEquals(2, player.seals);
            } finally {
                items.put(44553, missing);
            }
            group.gadgets.get(16012).gadget_id = 0;
            assertFalse(WindrestPeak.use(player, gate));
            assertEquals(2, player.seals);
            group.gadgets.get(16012).gadget_id = 70217045;
            assertTrue(WindrestPeak.use(player, gate));
            assertEquals(0, player.seals);
            assertNull(scene.getEntityByConfigId(16001, group.id));
            assertFalse(WindrestPeak.use(player, gate));
            for (int i = 0; i < TREASURY_ITEMS.size(); i++) {
                var pickup = (EntityGadget) scene.getEntityByConfigId(16002 + i, group.id);
                assertNotNull(pickup);
                assertEquals(0, pickup.getState());
                assertTrue(emu.grasscutter.game.entity.gadget.GatherInteractHelper.safeClientInteractEnabled(pickup));
                assertTrue(emu.grasscutter.game.entity.gadget.chest.ChestTypeResolver.isNativeInteract(pickup));
                assertEquals(Map.of(TREASURY_ITEMS.get(i), 1), WindrestTreasury.loot(pickup, player));
                assertThrows(IllegalStateException.class, () -> WindrestTreasury.loot(pickup, new Owner()));
            }
            instance.markGadgetConsumed(16003);
            manager.removeGroupSuite(group, group.getSuiteByIndex(2));
            var gson = new Gson();
            instance = gson.fromJson(gson.toJson(instance), SceneGroupInstance.class);
            manager.getCachedGroupInstances().put(group.id, instance);
            manager.loadGroupFromScript(group);
            instance.setActiveSuiteId(1);
            assertEquals(2, manager.restoreGroup(instance, 0));
            assertNull(scene.getEntityByConfigId(16003, group.id));
            assertNotNull(scene.getEntityByConfigId(16002, group.id));
            assertNotNull(scene.getEntityByConfigId(16012, group.id));
            assertEquals(0, player.seals);
        } finally {
            for (int id : added) items.remove(id);
        }
    }

    @Test @Tag("integration")
    void oldTreasurySavesKeepOnlyTheirOriginalClaim() {
        var player = new TestWorld.TestPlayer();
        var scene = new TestWorld.TestScene(TestWorld.create(player), 3, SceneType.SCENE_WORLD);
        player.setScene(scene);
        var group = SceneGroup.of(WindrestTreasury.GROUP).load(3);
        var manager = scene.getScriptManager();
        var instance = new SceneGroupInstance(group, player);
        manager.getCachedGroupInstances().put(group.id, instance);
        manager.loadGroupFromScript(group);
        instance.setActiveSuiteId(1);
        player.getQuestGlobalVariables().put(910677, 1);
        assertEquals(3, manager.restoreGroup(instance, 0));
        var cache = (EntityGadget) scene.getEntityByConfigId(16003, group.id);
        assertNotNull(cache);
        assertNull(scene.getEntityByConfigId(16002, group.id));
        assertNull(scene.getEntityByConfigId(16012, group.id));
        var loot = WindrestTreasury.loot(cache, player);
        assertEquals(Set.copyOf(TREASURY_ITEMS), loot.keySet());
        assertTrue(loot.values().stream().allMatch(n -> n == 1));
        instance.markScriptGadgetDestroyed(16003);
        manager.removeGroupSuite(group, group.getSuiteByIndex(3));
        assertEquals(3, manager.restoreGroup(instance, 0));
        assertNull(scene.getEntityByConfigId(16003, group.id));
    }

    @Test @Tag("integration")
    @EnabledIfEnvironmentVariable(named = "WINDREST_RESOURCES", matches = ".+")
    void followExportedSeeliesFromTheirGuardedStartsToThreeSeparateCourts() {
        var host = new TestWorld.TestPlayer() {
            @Override public void save() {}
            @Override public void dropMessage(Object message) {}
        };
        var scene = new TestWorld.TestScene(TestWorld.create(host), 3, SceneType.SCENE_WORLD);
        host.setScene(scene);
        var manager = scene.getScriptManager();
        var path = Path.of(System.getenv("WINDREST_RESOURCES"), "Scripts", "Scene", "3");
        for (int[] pair : List.of(new int[]{341, 143}, new int[]{342, 353}, new int[]{352, 128})) {
            for (int suffix : pair) {
                var group = SceneGroup.of(133009000 + suffix);
                group.overrideScriptPath = path.resolve("scene3_group" + group.id + ".lua").toString();
                manager.getCachedGroupInstances().put(group.id, new SceneGroupInstance(group, host));
                manager.loadGroupFromScript(group);
            }
            var route = manager.getGroupInstanceById(133009000 + pair[0]);
            var guards = manager.getGroupInstanceById(133009000 + pair[1]);
            var platform = route.getLuaGroup().gadgets.get(pair[0] * 1000 + 2);
            var spirit = manager.createGadget(route.getGroupId(), 3009, platform);
            assertNotNull(spirit);
            scene.getEntities().put(spirit.getId(), spirit);
            host.getPosition().set(spirit.getPosition());
            assertFalse(WindrestSeelie.start(scene, route));
            for (var guard : guards.getLuaGroup().campChestGuards) guards.defeatChestGuard(guard);
            assertTrue(guards.isCampChestsUnlocked());
            if (pair[0] == 352) WindrestSeelie.tick(scene);
            else assertTrue(WindrestSeelie.start(scene, route));
            assertTrue(spirit.getRouteConfig().isStarted());
            for (int i = 0; i < 5000 && spirit.getRouteConfig().isStarted(); i++) scene.getScheduler().runTasks();
            assertFalse(spirit.getRouteConfig().isStarted());
            WindrestSeelie.tick(scene);
            assertFalse(WindrestPeak.drained(host));
            host.getPosition().set(route.getLuaGroup().gadgets.get(pair[0] * 1000 + 3).pos);
            WindrestSeelie.tick(scene);
            assertNull(scene.getEntityById(spirit.getId()));
            assertEquals(pair[0] == 352, WindrestPeak.drained(host));
        }
    }

    @Test @EnabledIfEnvironmentVariable(named = "WINDREST_RESOURCES", matches = ".+")
    void loadExportedGroupsWithTheProductionScriptLoader() {
        var path = Path.of(System.getenv("WINDREST_RESOURCES"), "Scripts", "Scene", "3");
        int guards = 0, campChests = 0, trials = 0, pickups = 0, searches = 0;
        var ids = new ArrayList<>(List.of(133004176, 133004185, 133004187, 133004220, 133004226, 133004237));
        for (int id = 133009001; id <= 133009551; id++) ids.add(id);
        for (int id : ids) {
            var file = path.resolve("scene3_group" + id + ".lua");
            if (!java.nio.file.Files.isRegularFile(file)) continue;
            var g = SceneGroup.of(id);
            g.overrideScriptPath = file.toString();
            g.load(3);
            assertNotNull(g.suites, "group " + id);
            if (id == 133009050) assertEquals(24111101, g.monsters.get(50001).monster_id);
            if (g.timeTrial) trials++;
            guards += g.campChestGuards.size();
            campChests += g.campChests.size();
            for (var m : g.suites.getFirst().sceneGadgets) {
                if (WindrestPeak.ordinary(m.gadget_id)) {
                    assertTrue(m.isOneoff, "group " + id);
                    assertEquals("mondstadt", m.rewardRegion);
                    if (m.state == 101) assertTrue(g.campChests.contains(m.config_id)
                            || g.timeTrial || Set.of(133009185, 133004185, 133004237).contains(id), "group " + id);
                }
                if (m.gadget_id == 70217013 || m.gadget_id == 70217014) {
                    assertNotNull(m.chestType);
                    pickups++;
                }
                if (m.gadget_id == 70210101 || m.gadget_id == 73077271 || m.gadget_id == 70210105) {
                    assertNotNull(m.drop_tag);
                    searches++;
                }
            }
        }
        assertEquals(13, trials);
        assertEquals(19, campChests);
        assertEquals(22, pickups);
        assertEquals(124, searches);
        assertEquals(53, guards);
    }
}
