import emu.grasscutter.data.GameData;
import emu.grasscutter.data.ResourceLoader;
import emu.grasscutter.game.world.WorldBossSpawnHelper;
import emu.grasscutter.scripts.ScriptLoader;
import emu.grasscutter.utils.FileUtils;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.GZIPOutputStream;

/** Run with the patched server JAR and its installed resource configuration. */
class ExportHandbookSpawns {
    public static void main(String[] args) throws Exception {
        ResourceLoader.loadResources(true);
        ScriptLoader.init();
        var types = new HashSet<Integer>();
        for (var entry : GameData.getInvestigationMonsterDataMap().values()) {
            if (!"Boss".equals(entry.getMonsterCategory()) && entry.getMonsterIdList() != null)
                types.addAll(emu.grasscutter.game.world.HandbookMonsterFamilies.types(entry));
        }
        var camps = new HashSet<Integer>();
        var gson = new com.google.gson.Gson();
        for (String file : List.of("regional-chest-guards.json", "regional-camp-population.json")) {
            try (var reader = new InputStreamReader(ExportHandbookSpawns.class.getResourceAsStream("/" + file))) {
                var object = gson.fromJson(reader, com.google.gson.JsonObject.class);
                var keys = file.startsWith("regional-chest") ? object.keySet()
                        : object.getAsJsonObject("unguardedChests").keySet();
                for (var key : keys) camps.add(Integer.parseInt(key));
            }
        }
        int count = 0;
        try (var out = new DataOutputStream(new BufferedOutputStream(new GZIPOutputStream(
                Files.newOutputStream(Path.of(args[0])))))) {
            for (int scene : List.of(3, 4, 5, 6)) {
                var meta = ScriptLoader.getSceneMeta(scene);
                if (meta == null || meta.blocks == null) continue;
                for (var block : new TreeMap<>(meta.blocks).values()) {
                    block.load(scene, meta.context);
                    for (var group : new TreeMap<>(block.groups).values()) {
                        if (group.dynamic_load || WorldBossSpawnHelper.isWorldBossGroup(group.id)) continue;
                        var source = FileUtils.getScriptPath("Scene/%d/scene%d_group%d.lua".formatted(scene, scene, group.id));
                        if (!Files.isRegularFile(source)) continue;
                        if (!camps.contains(group.id) && !Files.readString(source).contains("monster_id")) continue;
                        group.load(scene);
                        if (group.suites == null || group.init_config == null || group.init_config.rand_suite) continue;
                        var suite = group.getSuiteByIndex(group.init_config.suite);
                        if (suite == null) continue;
                        for (var monster : suite.sceneMonsters) {
                            if (monster.pos == null || !types.contains(monster.monster_id)) continue;
                            out.writeInt(scene);
                            out.writeInt(group.id);
                            out.writeInt(monster.config_id);
                            out.writeInt(monster.monster_id);
                            out.writeInt(monster.level);
                            out.writeFloat(monster.pos.getX());
                            out.writeFloat(monster.pos.getY());
                            out.writeFloat(monster.pos.getZ());
                            count++;
                        }
                    }
                }
            }
        }
        System.out.println("Exported " + count + " handbook spawns.");
    }
}
