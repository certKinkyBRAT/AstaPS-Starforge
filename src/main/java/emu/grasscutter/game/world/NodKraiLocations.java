package emu.grasscutter.game.world;

import emu.grasscutter.database.DatabaseHelper;
import emu.grasscutter.game.entity.EntityGadget;
import emu.grasscutter.game.entity.gadget.OfferingHelper;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.scripts.data.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.stream.Collectors;

/** Stable scene/config pairs from Resource 0dbdecb. Coordinates are for hints and grid recovery. */
public final class NodKraiLocations {
    private NodKraiLocations() {}
    static final int OCULUS = 70590088;
    public static final int COMPASS = 220123;
    record Site(int group, int config, int gadget, int area, Position pos, int legacy) {
        boolean extra() { return config > 980000 && gadget == OCULUS; }

        boolean previouslyTaken() {
            return legacy > 0 && (NodKraiExploreSpawnHelper.wasPointClaimed(legacy)
                    || legacy == 27 && NodKraiExploreSpawnHelper.wasPointClaimed(95)
                    || legacy == 2 && NodKraiExploreSpawnHelper.wasPointClaimed(114));
        }
    }

    static List<String[]> rows(String file) {
        try (var input = NodKraiLocations.class.getResourceAsStream("/nod-krai-" + file + ".csv");
             var reader = new BufferedReader(new InputStreamReader(Objects.requireNonNull(input), StandardCharsets.UTF_8))) {
            return reader.lines().skip(1).map(line -> line.split(",")).toList();
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    static final List<Site> SITES = rows("locations").stream().map(v ->
            new Site(Integer.parseInt(v[0]), Integer.parseInt(v[1]), Integer.parseInt(v[2]),
                    Integer.parseInt(v[3]), new Position(Float.parseFloat(v[4]), Float.parseFloat(v[5]),
                    Float.parseFloat(v[6])), Integer.parseInt(v[7]))).toList();
    private static final Map<Integer, List<Site>> GROUPS =
            SITES.stream().collect(Collectors.groupingBy(Site::group));
    private static final List<Site> EXTRAS = SITES.stream().filter(Site::extra).toList();

    // These seven files exist but scene3_block*.lua omits the group entries.
    private static final Map<Integer, Position> RECOVERED = Map.of(
            133610007, new Position(6324.21f, 235.973f, 10094.77f),
            133610025, new Position(6319.353f, 237.552f, 10205.32f),
            133611077, new Position(5266.508f, 342.514f, 9431.977f),
            133611625, new Position(5878.883f, 195.856f, 9857.368f),
            133606149, new Position(1818.025f, 240.364f, 10363.75f),
            133611447, new Position(5482.127f, 195.924f, 9718.47f),
            133610070, new Position(6052.015f, 232.431f, 9922.142f));

    public static void index(SceneBlock block) {
        if (block.sceneId != 3) return;
        RECOVERED.forEach((id, pos) -> {
            if (id / 1000 % 10000 != block.id) return;
            var group = SceneGroup.of(id);
            group.pos = pos.clone();
            block.groups.putIfAbsent(id, group);
        });
    }

    // Also cover installations with a cached scene3_grid from an earlier server.
    static void nearby(Position player, Set<Integer> visible) {
        if (player.getZ() < 8000) return;
        RECOVERED.forEach((id, pos) -> {
            if (player.computeDistance(pos) < 150) visible.add(id);
        });
        for (var s : EXTRAS) if (player.computeDistance(s.pos) < 150) visible.add(s.group);
    }

    static Site site(int group, int config) {
        for (var s : GROUPS.getOrDefault(group, List.of())) if (s.config == config) return s;
        return null;
    }

    static void supplement(SceneGroup group) {
        var locations = GROUPS.get(group.id);
        if (locations == null || group.gadgets.values().stream().noneMatch(g -> g.gadget_id == OCULUS)) return;
        for (var s : locations)
            if (s.extra() && !group.gadgets.containsKey(s.config))
                NatlanExploration.add(group, s.config, OCULUS, s.pos.clone());
    }

    static boolean replacedMarker(String kind, int id) {
        return "moon_oculus".equals(kind) && id >= 1 && id <= 114
                || "shrine".equals(kind) && id >= 421 && id <= 424;
    }

    // Scene 102 ships only scene102.lua and dummy points. Use the two configured virtual points.
    static void moonMeetings(Scene scene) {
        var p = scene.getHost();
        if (p == null || p.getScene() != scene) return;
        for (int point : new int[] {14, 55}) {
            var entry = emu.grasscutter.data.GameData.getScenePointEntryById(102, point);
            if (entry == null || entry.getPointData() == null || entry.getPointData().getPos() == null) continue;
            var pos = entry.getPointData().getPos();
            int group = point == 14 ? 610227017 : 610201004;
            int id = point == 14 ? 73138054 : 73138055;
            if (pos.computeDistance(p.getPosition()) > 90 || scene.getEntityByConfigId(point, group) != null
                    || !emu.grasscutter.data.GameData.getGadgetDataMap().containsKey(id)) continue;
            var e = new EntityGadget(scene, id, pos);
            e.setConfigId(point);
            e.setGroupId(group);
            e.buildContent();
            scene.addEntity(e);
        }
    }

    static int limit(int level) {
        return level >= 5 ? Integer.MAX_VALUE : level >= 3 ? 250 : level >= 1 ? 100 : 0;
    }

    public static boolean search(Player p) {
        var scene = p.getScene();
        if (scene == null || scene.getId() != 3 || scene.getHost() != p
                || p.getInventory().getItemCountById(COMPASS) == 0) return false;
        var pos = p.getPosition().clone();
        int area = WorldAreaIndex.forScene(3).level1AreaAt(pos.getX(), pos.getZ());
        if (area < 70 || area > 75) return false;
        int level = OfferingHelper.getLevel(p, area - 60);
        if (level < 1) {
            p.dropMessage("Raise the local Meeting Point to level 1.");
            return false;
        }
        int found = 0;
        var manager = scene.getScriptManager();
        var candidates = SITES.stream().filter(s -> s.area == area && pos.computeDistance(s.pos) <= limit(level))
                .sorted(Comparator.comparingDouble(s -> pos.computeDistance(s.pos))).toList();
        // One read for unloaded groups. A compass search must not register or save a distant group.
        var missing = candidates.stream().map(Site::group)
                .filter(id -> !manager.getCachedGroupInstances().containsKey(id)).collect(Collectors.toSet());
        var saved = new HashMap<Integer, SceneGroupInstance>();
        if (!missing.isEmpty())
            for (var instance : DatabaseHelper.loadGroupInstances(p, missing))
                saved.put(instance.getGroupId(), instance);
        for (var s : candidates) {
            if (s.previouslyTaken()) continue;
            var state = manager.getGroupInstanceById(s.group);
            if (state == null) state = manager.getCachedGroupInstances().getOrDefault(s.group, saved.get(s.group));
            if (state != null && (state.isScriptGadgetDestroyed(s.config)
                    || state.getDeadEntities().contains(s.config))) continue;
            var live = scene.getEntityByConfigId(s.config, s.group);
            if (live instanceof EntityGadget g && g.getState() == 102) continue;
            p.dropMessage(String.format(Locale.ROOT, "%s  %.0f m  (%.0f, %.0f, %.0f)",
                    s.gadget == OCULUS ? "Lunoculus" : "Chest", pos.computeDistance(s.pos),
                    s.pos.getX(), s.pos.getY(), s.pos.getZ()));
            if (++found >= (level >= 5 ? 6 : level >= 3 ? 3 : 1)) break;
        }
        if (found == 0) p.dropMessage("No remaining indexed treasure in compass range.");
        return true;
    }
}
