package emu.grasscutter.game.dungeons;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.ResourceLoader.ScenePointConfig;
import emu.grasscutter.data.excels.DropTableData;
import emu.grasscutter.data.excels.ItemData;
import emu.grasscutter.data.excels.RewardPreviewData;
import emu.grasscutter.data.excels.dungeon.DungeonData;
import emu.grasscutter.data.excels.dungeon.DungeonEntryData;
import emu.grasscutter.data.excels.dungeon.DungeonPassConfigData;
import emu.grasscutter.data.excels.dungeon.DungeonRosterData;
import emu.grasscutter.game.drop.BossRewardPayout;
import emu.grasscutter.game.drop.DropSystem;
import emu.grasscutter.game.dungeons.enums.DungunEntryType;
import emu.grasscutter.scripts.ScriptLoader;
import emu.grasscutter.scripts.data.SceneGroup;
import emu.grasscutter.utils.JsonUtils;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
final class WeeklyBossDropResolverTest {
    @Test
    void solventDoesNotIdentifyABoss() {
        assertEquals(0, WeeklyBossDropResolver.bossIdentity(Set.of(102, 113021)));
        assertEquals(113017, WeeklyBossDropResolver.bossIdentity(Set.of(113019, 113017, 113021)));
    }

    @Test
    void azhdahaRosterCyclesAcrossItsFourPopulatedWeeksAtTheServerReset() {
        var roster =
                JsonUtils.decode(
                        """
                        {"id":1,"openTimeStr":"2021-02-22 04:00:00","cycleTime":10080,"rosterPool":[
                          {"dungeonList":[110,111,112,113]}, {"dungeonList":[114,115,116,117]},
                          {"dungeonList":[118,119,120,121]}, {"dungeonList":[122,123,124,125]},
                          {"dungeonList":[]}, {"dungeonList":[]}, {"dungeonList":[]}]}
                        """,
                        DungeonRosterData.class);
        roster.onLoad();
        Instant reset = Instant.parse("2021-02-21T20:00:00Z");
        assertArrayEquals(
                new int[] {110, 111, 112, 113}, roster.activeDungeons(reset.plusSeconds(604_799)));
        assertArrayEquals(
                new int[] {114, 115, 116, 117}, roster.activeDungeons(reset.plusSeconds(604_800)));
        assertArrayEquals(
                new int[] {110, 111, 112, 113},
                roster.activeDungeons(reset.plusSeconds(4 * 604_800)));
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "ASTAPS_TROUNCE_RESOURCES", matches = ".+")
    void everyReleasedDifficultyRollsPayableRewardsFromInstalledData() throws Exception {
        Path resources = Path.of(System.getenv("ASTAPS_TROUNCE_RESOURCES"));
        Path excel = resources.resolve("ExcelBinOutput");
        var dungeonMap = GameData.getDungeonDataMap();
        var previewMap = GameData.getRewardPreviewDataMap();
        var dropMap = GameData.getDropTableDataMap();
        var itemMap = GameData.getItemDataMap();
        var oldDungeons = new it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap<>(dungeonMap);
        var oldPreviews = new it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap<>(previewMap);
        var oldDrops = new it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap<>(dropMap);
        var oldItems = new it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap<>(itemMap);
        try {
            for (String name : Set.of("Material", "Reliquary", "Weapon")) {
                JsonUtils.loadToList(excel.resolve(name + "ExcelConfigData.json"), ItemData.class)
                        .forEach(item -> itemMap.put(item.getId(), item));
            }
            for (String name : Set.of("DropTable", "DropSubTable")) {
                JsonUtils.loadToList(
                                resources.resolve("Server/" + name + "ExcelConfigData.json"),
                                DropTableData.class)
                        .forEach(row -> {
                            row.onLoad();
                            dropMap.put(row.getId(), row);
                        });
            }
            JsonUtils.loadToList(
                            excel.resolve("RewardPreviewExcelConfigData.json"),
                            RewardPreviewData.class)
                    .forEach(row -> {
                        row.onLoad();
                        previewMap.put(row.getId(), row);
                    });
            var released =
                    JsonUtils.loadToList(
                                    excel.resolve("DungeonExcelConfigData.json"),
                                    com.google.gson.JsonObject.class)
                            .stream()
                            .filter(row ->
                                    "DUNGEON_STATE_RELEASE"
                                            .equals(row.get("stateType").getAsString()))
                            .map(row -> JsonUtils.decode(row.toString(), DungeonData.class))
                            .filter(DomainStatueDropService::isWeeklyBoss)
                            .toList();
            released.forEach(row -> dungeonMap.put(row.getId(), row));

            var drops = new DropSystem(null);
            var random = new Random(72);
            var identities = new HashSet<Integer>();
            for (var dungeon : released) {
                int boss = WeeklyBossDropResolver.bossIdentity(dungeon);
                assertTrue(boss > 0, "weekly identity for " + dungeon.getId());
                identities.add(boss);
                var preview =
                        previewMap.get(dungeon.getPassRewardPreviewID()).getAdvertisedItemIds();
                for (int roll = 0; roll < 10; roll++) {
                    var items = WeeklyBossDropResolver.roll(drops, dungeon);
                    assertFalse(
                            items.isEmpty(), "native or replacement payout for " + dungeon.getId());
                    var payout = BossRewardPayout.convert(items, random);
                    assertTrue(payout.stream().anyMatch(item -> item.getItemId() == 102));
                    assertTrue(
                            payout.stream()
                                    .filter(item -> {
                                        int id = item.getItemId();
                                        return id >= 113000 && id < 114000
                                                || id >= 101101 && id <= 101120;
                                    })
                                    .allMatch(item -> preview.contains(item.getItemId())),
                            "boss material and billet for " + dungeon.getId());
                }
            }
            assertEquals(70, released.size());
            assertEquals(14, identities.size());
            assertTrue(identities.contains(113094));
            verifyEncounterResources(resources, released);
        } finally {
            dungeonMap.clear();
            dungeonMap.putAll(oldDungeons);
            previewMap.clear();
            previewMap.putAll(oldPreviews);
            dropMap.clear();
            dropMap.putAll(oldDrops);
            itemMap.clear();
            itemMap.putAll(oldItems);
        }
    }

    private static void verifyEncounterResources(Path resources, List<DungeonData> dungeons)
            throws Exception {
        ScriptLoader.init();
        Path excel = resources.resolve("ExcelBinOutput");
        Path points = resources.resolve("BinOutput/Scene/Point");
        var entrances =
                JsonUtils.loadToList(
                                excel.resolve("DungeonEntryExcelConfigData.json"),
                                DungeonEntryData.class)
                        .stream()
                        .filter(entry ->
                                entry.getType() == DungunEntryType.DUNGEON_ENTRY_TYPE_TRIAL)
                        .toList();
        var worldPoints =
                JsonUtils.loadToClass(points.resolve("scene3_point.json"), ScenePointConfig.class)
                        .points;
        var rosterMap = GameData.getDungeonRosterDataMap();
        var oldRosters = new it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap<>(rosterMap);
        var activeEntries = new HashSet<Integer>();
        try {
            JsonUtils.loadToList(
                            excel.resolve("DungeonRosterConfigData.json"), DungeonRosterData.class)
                    .forEach(row -> {
                        row.onLoad();
                        rosterMap.put(row.getId(), row);
                    });
            for (var entrance : entrances) {
                var point = worldPoints.get(entrance.getDungeonEntryId());
                assertNotNull(point.getTranPos(), "return point " + entrance.getDungeonEntryId());
                assertTrue(point.getDungeonIds().length >= 4);
                for (int id : point.getDungeonIds()) activeEntries.add(id);
            }
        } finally {
            rosterMap.clear();
            rosterMap.putAll(oldRosters);
        }
        // Only one set of four Azhdaha difficulties appears in the entrance menu at a time.
        assertEquals(58, activeEntries.size());

        var passRules = new java.util.HashMap<Integer, DungeonPassConfigData>();
        JsonUtils.loadToList(
                        excel.resolve("DungeonPassExcelConfigData.json"),
                        DungeonPassConfigData.class)
                .forEach(row -> {
                    row.onLoad();
                    passRules.put(row.getId(), row);
                });
        var scenes =
                dungeons.stream()
                        .collect(java.util.stream.Collectors.groupingBy(DungeonData::getSceneId));
        for (Map.Entry<Integer, List<DungeonData>> entry : scenes.entrySet()) {
            int sceneId = entry.getKey();
            Path scripts = resources.resolve("Scripts/Scene/" + sceneId);
            var sceneScript =
                    ScriptLoader.getScript(
                            scripts.resolve("scene" + sceneId + ".lua").toString(), true);
            assertNotNull(sceneScript, "arena scene " + sceneId);
            var bindings = ScriptLoader.getEngine().createBindings();
            ScriptLoader.eval(sceneScript, bindings);
            assertNotNull(bindings.get("scene_config"), "spawn location for " + sceneId);
            var exit =
                    JsonUtils.loadToClass(
                            points.resolve("scene" + sceneId + "_point.json"),
                            ScenePointConfig.class);
            assertTrue(
                    exit.points.values().stream()
                            .anyMatch(point ->
                                    "DungeonQuitPoint".equals(point.getType())
                                            && point.getGadgetId() == 70120004),
                    "exit portal for " + sceneId);

            var groups = new java.util.HashMap<Integer, SceneGroup>();
            try (var files = Files.list(scripts)) {
                for (Path file :
                        files.filter(path ->
                                        path.getFileName()
                                                .toString()
                                                .matches("scene\\d+_group\\d+\\.lua"))
                                .toList()) {
                    String name = file.getFileName().toString();
                    int id =
                            Integer.parseInt(
                                    name.substring(name.indexOf("group") + 5, name.length() - 4));
                    var group = SceneGroup.of(id);
                    group.overrideScriptPath = file.toString();
                    groups.put(id, group.load(sceneId));
                }
            }
            assertTrue(
                    groups.values().stream()
                            .anyMatch(group ->
                                    group.gadgets.values().stream()
                                            .anyMatch(gadget ->
                                                    gadget.gadget_id == 70210106
                                                            && gadget.boss_chest != null
                                                            && gadget.boss_chest.resin == 60
                                                            && group.monsters.containsKey(
                                                                    gadget.boss_chest
                                                                            .monster_config_id))),
                    "reward blossom linked to an authored monster for " + sceneId);
            var rule = passRules.get(entry.getValue().getFirst().getPassCond());
            assertTrue(
                    rule.getConds().stream()
                            .anyMatch(condition ->
                                    switch (condition.getCondType()) {
                                        case DUNGEON_COND_KILL_MONSTER ->
                                                groups.values().stream()
                                                        .flatMap(group ->
                                                                group.monsters.values().stream())
                                                        .anyMatch(monster ->
                                                                monster.monster_id
                                                                        == condition.getParam()[0]);
                                        case DUNGEON_COND_KILL_GROUP_MONSTER ->
                                                groups.containsKey(condition.getParam()[0]);
                                        default -> false;
                                    }),
                    "completion target for " + sceneId);
        }
        assertEquals(17, scenes.size());
    }
}
