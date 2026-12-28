package emu.grasscutter.game.world;

import com.google.gson.JsonArray;
import com.google.gson.JsonParser;
import emu.grasscutter.Grasscutter;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.world.WeatherData;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.ClimateType;
import emu.grasscutter.game.quest.enums.ParentQuestState;
import emu.grasscutter.game.quest.enums.QuestState;
import emu.grasscutter.utils.FileUtils;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.IntFunction;

/** Yashiori's wards change entire weather areas, independently of the local monsters. */
public final class OrobashiWeather {
    // QUEST_EXEC_SET_WEATHER_GADGET finish actions in Orobashi's Legacy.
    private static final Map<Integer, Set<Integer>> DISABLE = Map.of(
            7212906, Set.of(3008, 3137, 3015, 3014),
            7213006, Set.of(3009, 3136, 3141, 3181),
            7213106, Set.of(3010, 3016, 3141, 3056),
            7213204, Set.of(3017));
    private static final int FINAL = 7213205;
    private static final Set<Integer> AFTER = Set.of(3080, 3087, 3088, 3089);
    private static final Set<Integer> CLOUDS = Set.of(3018, 3019, 3020, 3021, 3022, 3023,
            3024, 3057, 3139, 3140);

    // Seirai Stormchasers and Through the Mists. These profiles have no gadget id.
    // Apply finish actions in story order so a later activation wins on re-entry.
    private record ChangeSet(int step, int[] disable, int... enable) {
        boolean matches(int area, int flag) {
            for (int id : flag == 0 ? disable : enable) if (area == id) return true;
            return false;
        }
    }

    private static final List<ChangeSet> ISLANDS = List.of(
            new ChangeSet(7215523, new int[]{3097}, 3098),
            new ChangeSet(7215605, new int[]{3098}, 3099),
            new ChangeSet(7215706, new int[]{3099}, 3100),
            new ChangeSet(7215801, new int[]{3100}, 3012),
            new ChangeSet(7215810, new int[]{3101,3201,3301}),
            new ChangeSet(7215811, new int[]{3119,3219}, 3065,3165),
            new ChangeSet(7215812, new int[]{3118,3218}, 3066,3166),
            new ChangeSet(7215813, new int[]{}, 3086,3186,3286),
            new ChangeSet(7215814, new int[]{3117,3217}, 3096,3196),
            new ChangeSet(7215815, new int[]{3120,3220}, 3093,3193),
            new ChangeSet(7215816, new int[]{3121,3221}, 3094,3194),
            new ChangeSet(7216630, new int[]{}, 3103),
            new ChangeSet(7216635, new int[]{3103}),
            new ChangeSet(7216705, new int[]{3103}),
            new ChangeSet(7216710, new int[]{3109}),
            new ChangeSet(7217205, new int[]{3110,3314,3414}),
            new ChangeSet(7217206, new int[]{3111}),
            new ChangeSet(7217207, new int[]{3112}),
            new ChangeSet(7217208, new int[]{3318}),
            new ChangeSet(7217213, new int[]{}, 3318),
            new ChangeSet(7217221, new int[]{3103}),
            new ChangeSet(7217230, new int[]{3109}),
            new ChangeSet(7217301, new int[]{}, 3328,3329),
            new ChangeSet(7217314, new int[]{}, 3315,3317,3319,3419),
            new ChangeSet(7217316, new int[]{}, 3316,3326,3426),
            new ChangeSet(7217321, new int[]{3316}),
            new ChangeSet(7217322, new int[]{}, 3037,3312,3412,3322,3422),
            new ChangeSet(7217347, new int[]{}, 3327,3427,3313,3413),
            new ChangeSet(7222502, new int[]{3110,3314,3414}),
            new ChangeSet(7222602, new int[]{3111}),
            new ChangeSet(7222702, new int[]{3112}));

    private static final Map<Integer, List<ChangeSet>> BY_AREA = new java.util.HashMap<>();
    static {
        for (var change : ISLANDS) {
            for (var ids : List.of(change.disable, change.enable))
                for (int id : ids) BY_AREA.computeIfAbsent(id, ignored -> new ArrayList<>()).add(change);
        }
    }

    public static boolean handles(int step, int area, int flag) {
        if (flag != 0 && flag != 1) return false;
        for (var change : BY_AREA.getOrDefault(area, List.of()))
            if (change.step == step && change.matches(area, flag)) return true;
        return flag == 1 ? step == FINAL && AFTER.contains(area)
                : flag == 0 && DISABLE.getOrDefault(step, Set.of()).contains(area);
    }

    static boolean finished(Player host, int step) {
        int parent = step / 100;
        if (host.getForcedFinishedQuests().contains(parent)) return true;
        var main = host.getQuestManager().getMainQuestById(parent);
        if (main == null) return false;
        if (main.isFinished() || main.getState() == ParentQuestState.PARENT_QUEST_STATE_FINISHED)
            return true;
        var child = main.getChildQuests() == null ? null : main.getChildQuests().get(step);
        return child != null && child.getState() == QuestState.QUEST_STATE_FINISHED;
    }

    record Region(WorldAreaIndex.Area outline, WeatherData data, float ceiling) {
        boolean enabled(Player host, boolean complete) {
            int id = outline.id;
            var changes = BY_AREA.get(id);
            if (changes != null) {
                for (int i = changes.size() - 1; i >= 0; i--) {
                    var change = changes.get(i);
                    if (finished(host, change.step)) return change.matches(id, 1);
                }
                return data.isDefaultValid();
            }
            if (complete) return AFTER.contains(id);
            if (!data.isDefaultValid() || AFTER.contains(id)) return false;
            for (var entry : DISABLE.entrySet()) {
                if (entry.getValue().contains(id) && finished(host, entry.getKey())) return false;
            }
            return true;
        }
    }

    private static final class Index {
        static final List<Region> REGIONS = load();

        private static List<Region> load() {
            var path = FileUtils.getScriptPath("Scene/3/scene3_weather_areas.json");
            try (var reader = Files.newBufferedReader(path)) {
                return parse(JsonParser.parseReader(reader).getAsJsonArray(),
                        GameData.getWeatherDataMap()::get);
            } catch (Exception e) {
                Grasscutter.getLogger().warn("Cannot load Yashiori weather areas from {}", path, e);
                return List.of();
            }
        }
    }

    static List<Region> parse(JsonArray areas, IntFunction<WeatherData> lookup) {
        var regions = new ArrayList<Region>();
        for (var value : areas) {
            var area = value.getAsJsonObject();
            int id = area.get("area_id").getAsInt();
            if (!BY_AREA.containsKey(id) && !AFTER.contains(id) && !CLOUDS.contains(id)
                    && DISABLE.values().stream().noneMatch(ids -> ids.contains(id))) continue;
            var data = lookup.apply(id);
            var points = area.getAsJsonArray("points");
            if (data == null || data.getSceneID() != 3 || data.getDefaultClimate() == null
                    || points == null || points.size() < 3) continue;
            float[] xs = new float[points.size()], zs = new float[points.size()];
            for (int i = 0; i < points.size(); i++) {
                var point = points.get(i).getAsJsonObject();
                xs[i] = point.get("x").getAsFloat();
                zs[i] = point.get("y").getAsFloat();
            }
            var height = data.getMaxHeightStr();
            regions.add(new Region(new WorldAreaIndex.Area(id, xs, zs, xs.length), data,
                    height == null || height.isBlank() ? Float.POSITIVE_INFINITY : Float.parseFloat(height)));
        }
        // At equal priority the boss's cloudy area (3139) supersedes the adjacent pit.
        regions.sort(Comparator.comparingInt((Region r) -> r.data.getPriority())
                .thenComparingInt(r -> r.outline.id).reversed());
        return List.copyOf(regions);
    }

    static WeatherData select(List<Region> regions, Player host, Position pos) {
        if (host == null || host.getQuestManager() == null) return null;
        Boolean complete = null;
        for (var region : regions) {
            if (pos.getY() > region.ceiling || !region.outline.contains(pos.getX(), pos.getZ())) continue;
            if (complete == null) complete = finished(host, FINAL);
            if (region.enabled(host, complete)) return region.data;
        }
        return null;
    }

    private record Change(int previousId, ClimateType previousClimate, WeatherData applied) {
        boolean current(Player player) {
            return player.getWeatherId() == applied.getAreaID()
                    && player.getClimate() == applied.getDefaultClimate();
        }
    }

    private final Map<Integer, Change> active = new ConcurrentHashMap<>();

    void update(Scene scene, Player player) {
        if (scene.getId() != 3 || player.getScene() != scene
                || player.getSceneLoadState() != Player.SceneLoadState.LOADED)
            return;
        apply(player, select(Index.REGIONS, scene.getWorld().getHost(), player.getPosition()));
    }

    void apply(Player player, WeatherData next) {
        if (next == null) {
            leave(player);
            return;
        }
        int uid = player.getUid();
        var last = active.get(uid);
        if (last != null && !last.current(player)) {
            // Another weather action took over. Resume only once it releases the area.
            if (player.getWeatherId() != 0 || player.getClimate() != ClimateType.CLIMATE_SUNNY)
                return;
            last = null;
        }
        if (last != null && last.applied == next) return;
        if (last == null) {
            var existing = GameData.getWeatherDataMap().get(player.getWeatherId());
            if (existing != null && existing.getGadgetID() > 0) return;
            active.put(uid, new Change(player.getWeatherId(), player.getClimate(), next));
        } else {
            active.put(uid, new Change(last.previousId, last.previousClimate, next));
        }
        player.setWeather(next.getAreaID(), next.getDefaultClimate());
    }

    void leave(Player player) {
        var last = active.remove(player.getUid());
        if (last != null && last.current(player))
            player.setWeather(last.previousId, last.previousClimate);
    }
}
