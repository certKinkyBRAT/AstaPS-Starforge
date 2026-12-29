package emu.grasscutter.game.world;

import com.google.gson.JsonParser;
import emu.grasscutter.Grasscutter;
import emu.grasscutter.data.GameData;
import emu.grasscutter.game.entity.EntityGadget;
import emu.grasscutter.utils.FileUtils;
import java.nio.file.Files;
import java.util.*;

/** Only the map Cryoculi without a native placement. Chests belong to their authored groups. */
final class SnezhnayaExploreSpawnHelper {
    // Each of the 107 scene-3 Cryoculi has a distinct nearest map marker within 14 m in XZ.
    // Keep only the unmatched markers from this export. Y on the old map is approximate.
    static final Set<Integer> SUPPLEMENT = Set.of(
            10003, 10005, 10006, 10009, 10016, 10019, 10020, 10025, 10027, 10028, 10030,
            10038, 10052, 10054, 10061, 10062, 10065, 10074, 10075, 10077, 10078, 10094,
            10098, 10099, 10100, 10113, 10114, 10115, 10127, 10133, 10134, 10135, 10137);
    private static final int BASE = 910800000;
    private int last = -1;

    private static class Points {
        static final Map<Integer, Position> ALL = load();

        static Map<Integer, Position> load() {
            var points = new HashMap<Integer, Position>();
            var file = FileUtils.getDataPath("snezhnaya_explore_points.json");
            if (!Files.isRegularFile(file)) return Map.of();
            try (var reader = Files.newBufferedReader(file)) {
                for (var entry : JsonParser.parseReader(reader).getAsJsonArray()) {
                    var o = entry.getAsJsonObject();
                    if (!"ice_oculus".equals(o.get("kind").getAsString())) continue;
                    int id = o.get("id").getAsInt();
                    if (SUPPLEMENT.contains(id))
                        points.put(id, new Position(o.get("x").getAsFloat(),
                                o.get("y").getAsFloat(), o.get("z").getAsFloat()));
                }
            } catch (Exception e) {
                Grasscutter.getLogger().warn("Could not read supplemental Cryoculi", e);
            }
            return Map.copyOf(points);
        }
    }

    // SnezBookOffering.markId points to virtual map pins. None of these five
    // OfferingGadgets has a group placement in 7.3.
    static final Map<Integer, Integer> MEETINGS = Map.of(
            2132, 73176074, 2133, 73176075, 2131, 73176076, 2280, 73151096, 2281, 73151097);

    private static void meeting(Scene scene, Position player, int mark, int id) {
        var entry = GameData.getScenePointEntryById(3, mark);
        if (entry == null || entry.getPointData() == null || !GameData.getGadgetDataMap().containsKey(id)) return;
        var point = entry.getPointData();
        var pos = point.getPos();
        if (pos == null || player.computeDistance(pos) > 100) return;
        for (var e : scene.getEntities().values())
            if (e instanceof EntityGadget g && g.getGadgetId() == id) return;
        var station = new EntityGadget(scene, id, pos.clone(),
                point.getRot() == null ? new Position() : point.getRot().clone());
        station.setGroupId(BASE + mark);
        station.setConfigId(mark);
        station.setInteractEnabled(true);
        station.buildContent();
        scene.addEntity(station);
    }

    // Successful gathers already record (host, scene, group, config) in OpenWorldSpawnHelper.
    // The legacy global claim file tracked a different item (107033) across unrelated worlds.
    synchronized void ensureNearby(Scene scene) {
        if (scene.getId() != 3 || scene.getHost() == null || !scene.getPlayers().contains(scene.getHost())) return;
        int now = scene.getSceneTime();
        if (last >= 0 && now - last < 2000) return;
        last = now;
        var pos = scene.getHost().getPosition();
        MEETINGS.forEach((mark, id) -> meeting(scene, pos, mark, id));
        for (var entry : Points.ALL.entrySet()) {
            int id = entry.getKey(), group = BASE + id;
            double distance = pos.computeDistance(entry.getValue());
            if (distance > 120 || scene.getEntityByConfigId(id, group) != null
                    || OpenWorldSpawnHelper.isEntityRespawnBlocked(scene, group, id)) continue;
            var gadget = new EntityGadget(scene, 73094157, entry.getValue().clone(), new Position());
            gadget.setGroupId(group);
            gadget.setConfigId(id);
            gadget.setPointType(4023);
            gadget.setInteractEnabled(true);
            gadget.buildContent();
            scene.addEntity(gadget);
        }
    }
}
