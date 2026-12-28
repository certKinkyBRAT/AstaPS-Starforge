package emu.grasscutter.game.world;

import com.google.gson.JsonParser;
import emu.grasscutter.Grasscutter;
import emu.grasscutter.game.entity.*;
import emu.grasscutter.game.entity.gadget.Electrogranum;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.FightProperty;
import emu.grasscutter.utils.FileUtils;
import java.nio.file.Files;
import java.util.*;

/** Scene 3 TatariRegion polygons and electric water surfaces. One clock per exposed avatar. */
final class InazumaHazards {
    record Zone(WorldAreaIndex.Area area, float bottom, float top) {
        boolean contains(Position pos) {
            return pos.getY() >= bottom && pos.getY() <= top && area.contains(pos.getX(), pos.getZ());
        }
    }

    private static class Index {
        static final List<Zone> zones = load();
        private static List<Zone> load() {
            var result = new ArrayList<Zone>();
            var path = FileUtils.getScriptPath("Scene/3/scene3_climate_areas.json");
            try (var reader = Files.newBufferedReader(path)) {
                for (var value : JsonParser.parseReader(reader).getAsJsonArray()) {
                    var row = value.getAsJsonObject();
                    if (!"TatariRegion".equals(row.get("climateType").getAsString())) continue;
                    var points = row.getAsJsonArray("points");
                    float[] xs = new float[points.size()], zs = new float[points.size()];
                    for (int i = 0; i < points.size(); i++) {
                        var point = points.get(i).getAsJsonObject();
                        xs[i] = point.get("x").getAsFloat();
                        zs[i] = point.get("y").getAsFloat();
                    }
                    result.add(new Zone(new WorldAreaIndex.Area(row.get("area_id").getAsInt(), xs, zs, xs.length),
                            row.get("bottom").getAsFloat(), row.get("top").getAsFloat()));
                }
            } catch (Exception error) {
                Grasscutter.getLogger().warn("Cannot load Inazuma climate areas from {}", path, error);
            }
            return List.copyOf(result);
        }
    }

    static boolean cleared(Player host, int id) {
        return switch (id) {
            case 2, 3 -> OrobashiWeather.finished(host, 7212225);
            case 6 -> OrobashiWeather.finished(host, 7210510);
            case 9 -> OrobashiWeather.finished(host, 7213006);
            case 10 -> OrobashiWeather.finished(host, 7215523) || OrobashiWeather.finished(host, 7215531);
            case 11 -> OrobashiWeather.finished(host, 7215605) || OrobashiWeather.finished(host, 7215608);
            case 12 -> OrobashiWeather.finished(host, 7215708);
            case 13 -> OrobashiWeather.finished(host, 7215801);
            default -> false;
        };
    }

    private record Exposure(boolean water, int next, int ticks) {}
    private final Map<Player, Exposure> exposures = new WeakHashMap<>();

    static int radius(int gadget) {
        return switch (gadget) {
            case 70380276 -> 60;
            case 70380280, 70380286 -> 20;
            case 70380294 -> 120;
            default -> 0;
        };
    }

    static boolean waterAt(Position p, Position center, int radius) {
        return Math.abs(center.getY() - p.getY()) <= 3
                && Math.hypot(center.getX() - p.getX(), center.getZ() - p.getZ()) <= radius;
    }

    private static boolean swimming(EntityAvatar avatar) {
        if (avatar.getMotionState() == null) return false;
        return switch (avatar.getMotionState()) {
            case MotionState_MOTION_SWIM_IDLE, MotionState_MOTION_SWIM_MOVE, MotionState_MOTION_SWIM_DASH -> true;
            default -> false;
        };
    }

    static boolean inBoat(Player player) {
        var stamina = player.getStaminaManager();
        return stamina != null && stamina.getVehicleId() > 0
                && player.getScene().getEntities().get(stamina.getVehicleId()) instanceof EntityVehicle;
    }

    static boolean inWater(EntityAvatar avatar, List<EntityGadget> water) {
        if (!swimming(avatar)) return false;
        for (var surface : water) {
            if (waterAt(avatar.getPosition(), surface.getPosition(), radius(surface.getGadgetId()))) return true;
        }
        return false;
    }

    // ConfigAbility_Climate and ConfigAbility_Scene_Weather both use two-second intervals.
    static float loss(boolean water, int ticks, float hp) {
        if (!water) return (150 + 0.01f * hp) * (ticks > 30 ? 3 : 1);
        int level = Math.min(6, ticks);
        return 20 + 20.47f * level + (0.10f + 0.0315f * level) * hp;
    }

    void update(Scene scene, Player player, int now, List<EntityGadget> surfaces) {
        if (player.getSceneLoadState() != Player.SceneLoadState.LOADED || player.getTeamManager() == null
                || player.getScene() != scene) {
            exposures.remove(player);
            return;
        }
        var avatar = player.getTeamManager().getCurrentAvatarEntity();
        if (avatar == null || !avatar.isAlive() || inBoat(player) || Electrogranum.isCarrying(player)) {
            exposures.remove(player);
            return;
        }
        boolean water = inWater(avatar, surfaces);
        if (!water && Index.zones.stream().noneMatch(z -> z.contains(avatar.getPosition())
                && !cleared(scene.getHost(), z.area.id))) {
            exposures.remove(player);
            return;
        }
        var previous = exposures.get(player);
        if (previous == null || previous.water != water) {
            exposures.put(player, new Exposure(water, now + 2000, 0));
        } else if (now >= previous.next) {
            int ticks = previous.ticks + 1;
            exposures.put(player, new Exposure(water, now + 2000, ticks));
            avatar.loseHpByAbility(loss(water, ticks, avatar.getFightProperty(FightProperty.FIGHT_PROP_MAX_HP)), true);
        }
    }

    // The scene clock owns Tatari damage. Preserve native water reports for other water
    // surfaces that have no loaded radius gadget, but never charge twice in a covered pool.
    boolean handles(EntityAvatar avatar, String name) {
        if ("ClimateAbility_TatariRegion".equals(name)) return !Index.zones.isEmpty();
        if (!"SceneAbility_ElectricWaterArea".equals(name)) return false;
        var player = avatar.getPlayer();
        if (inBoat(player) || Electrogranum.isCarrying(player)) return true;
        for (var entity : avatar.getScene().getEntities().values()) {
            if (entity instanceof EntityGadget g && radius(g.getGadgetId()) > 0 && g.getState() == 0
                    && waterAt(avatar.getPosition(), g.getPosition(), radius(g.getGadgetId()))) return true;
        }
        return false;
    }
}
