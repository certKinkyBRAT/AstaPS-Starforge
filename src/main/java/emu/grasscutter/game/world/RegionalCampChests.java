package emu.grasscutter.game.world;

import static emu.grasscutter.scripts.constants.ScriptGadgetState.*;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import emu.grasscutter.data.GameData;
import emu.grasscutter.game.entity.EntityGadget;
import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.entity.gadget.chest.ChestTypeResolver;
import emu.grasscutter.game.props.MonsterType;
import emu.grasscutter.scripts.data.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Restores ordinary combat chest state to incomplete single-suite overworld groups. */
public final class RegionalCampChests {
    private RegionalCampChests() {}

    private static final Set<String> CAMP_PROPS = Set.of(
            "SceneObj_Level_Nt_Property_Ani_Prop_Mosasaurus_BreakablePlatform_01",
            "SceneObj_Level_Nt_Property_Ani_Prop_Mosasaurus_BreakableBox_02",
            "SceneObj_Area_Nt_Property_Ani_Prop_Hookwalker_FireBall_01",
            "SceneObj_Area_Common_Property_Ani_Prop_Hookwalker_NTBombbarrel_01",
            "SceneObj_Area_Common_Property_Ani_Prop_PumpkinBomb_04",
            "SceneObj_Property_Ani_Prop_NodkraiRobo_02_PlatformMove",
            "SceneObj_Event_QQPile", "SceneObj_Event_QQTarget");

    private record MissingCamp(int chest, Map<Integer, Integer> guards) {}

    // Scene 3 LevelDesign supplies missing monster config IDs. Types come from the group's
    // investigation family or the previous guard pool at its chest marker. Three standalone
    // chests retain their previous camp guards where LevelDesign omits the roster.
    private static final Map<Integer, MissingCamp> MISSING = loadMissingCamps();

    private static Map<Integer, MissingCamp> loadMissingCamps() {
        try (var input = RegionalCampChests.class.getResourceAsStream("/regional-chest-guards.json");
                var reader = new InputStreamReader(Objects.requireNonNull(input), StandardCharsets.UTF_8)) {
            var type = new TypeToken<Map<Integer, MissingCamp>>() {};
            return new Gson().fromJson(reader, type.getType());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static void prepare(int sceneId, SceneGroup group) {
        if (sceneId != 3 || group.gadgets.isEmpty()) return;
        var chests = new HashSet<Integer>();
        for (var gadget : group.gadgets.values()) {
            var data = GameData.getGadgetDataMap().get(gadget.gadget_id);
            if (data == null || gadget.pos == null
                    || !"normal".equals(ChestTypeResolver.fromNativeJsonName(data.getJsonName()))) continue;
            int area = WorldAreaIndex.forScene(sceneId).level1AreaAt(gadget.pos.getX(), gadget.pos.getZ());
            String region = regionForArea(area);
            if (region == null) continue;
            if (gadget.rewardRegion == null) gadget.rewardRegion = region;
            if (gadget.level <= 0) gadget.level = 1;
            String name = data.getJsonName();
            if ((gadget.state == Default || gadget.state == ChestLocked)
                    && (name.contains("_Locked_Lv") || name.contains("_Default_Lv"))) {
                chests.add(gadget.config_id);
            }
        }
        if (chests.isEmpty() || group.suites.size() != 1 || !group.triggers.isEmpty()
                || !group.regions.isEmpty() || !group.npcs.isEmpty() || !group.variables.isEmpty()) return;
        var suite = group.suites.getFirst();
        if (!suite.gadgets.containsAll(chests) || !suite.triggers.isEmpty()
                || !suite.regions.isEmpty()) return;
        // A puzzle controller or quest gadget may own the chest even when the export lost its Lua.
        for (var gadget : suite.sceneGadgets) {
            if (chests.contains(gadget.config_id)) continue;
            var data = GameData.getGadgetDataMap().get(gadget.gadget_id);
            String name = data == null ? null : data.getJsonName();
            if (name == null || !(name.startsWith("SceneObj_Gather_") || name.equals("SearchPoint")
                    || name.startsWith("SceneObj_Environment_WoodenMaterial_")
                    || CAMP_PROPS.contains(name))) return;
        }
        if (group.monsters.isEmpty()) {
            var missing = MISSING.get(group.id);
            if (missing == null || !chests.contains(missing.chest())
                    || group.gadgets.get(missing.chest()).state != ChestLocked) return;
            restoreGuards(group, suite, missing);
        }
        var guards = new HashSet<Integer>();
        for (var monster : suite.sceneMonsters) {
            var data = GameData.getMonsterDataMap().get(monster.monster_id);
            if (data != null && (data.getType() == MonsterType.MONSTER_ORDINARY
                    || data.getType() == MonsterType.MONSTER_LITTLE_MONSTER)) guards.add(monster.config_id);
        }
        if (guards.isEmpty()) return;
        group.campChestGuards = Set.copyOf(guards);
        group.campChests = Set.copyOf(chests);
    }

    private static String regionForArea(int area) {
        if (area == 0) return null;
        for (var city : GameData.getCityDataMap().values()) {
            if (city.getAreaIdVec() == null || !city.getAreaIdVec().contains(area)) continue;
            return switch (city.getCityId()) {
                case 5 -> "fontaine";
                case 6 -> "natlan";
                case 7 -> "nodkrai";
                case 8 -> "snezhnaya";
                default -> null;
            };
        }
        return null;
    }

    private static void restoreGuards(SceneGroup group, SceneSuite suite, MissingCamp camp) {
        if (!camp.guards().values().stream().allMatch(GameData.getMonsterDataMap()::containsKey)) return;
        var center = group.gadgets.get(camp.chest()).pos;
        var configs = new ArrayList<Integer>();
        for (var slot : camp.guards().entrySet()) {
            int config = slot.getKey();
            var data = GameData.getMonsterDataMap().get(slot.getValue().intValue());
            double angle = 2 * Math.PI * configs.size() / camp.guards().size();
            var monster = new SceneMonster();
            monster.group = group;
            monster.config_id = config;
            monster.monster_id = data.getId();
            monster.level = 1;
            monster.pos = new Position(center.getX() + 3 * (float) Math.cos(angle),
                    center.getY(), center.getZ() + 3 * (float) Math.sin(angle));
            monster.rot = new Position();
            monster.pose_id = 201;
            monster.drop_id = data.getKillDropId();
            group.monsters.put(config, monster);
            configs.add(config);
        }
        suite.monsters = configs;
        suite.init(group);
    }

    /** Honor native guards already on a recorded kill cooldown when upgrading an existing world. */
    public static void restoreRecordedKills(Scene scene, SceneGroupInstance instance) {
        var group = instance.getLuaGroup();
        if (group.campChestGuards.isEmpty() || instance.isCampChestsUnlocked()) return;
        for (int config : group.campChestGuards) {
            if (!instance.isDefeatedChestGuard(config)
                    && scene.getEntityByConfigId(config, group.id) == null
                    && OpenWorldSpawnHelper.isEntityRespawnBlocked(scene, group.id, config)) {
                recordDeath(scene, instance, config);
            }
        }
    }

    public static void onDeath(EntityMonster monster) {
        var meta = monster.getMetaMonster();
        if (meta == null || meta.group == null
                || !meta.group.campChestGuards.contains(monster.getConfigId())) return;
        var scene = monster.getScene();
        var instance = scene.getScriptManager().getGroupInstanceById(monster.getGroupId());
        if (instance != null) recordDeath(scene, instance, monster.getConfigId());
    }

    private static void recordDeath(Scene scene, SceneGroupInstance instance, int guardConfig) {
        synchronized (instance) {
            if (!instance.defeatChestGuard(guardConfig)) return;
            instance.save();
            if (!instance.isCampChestsUnlocked()) return;
        }
        var group = instance.getLuaGroup();
        for (int config : group.campChests) {
            var entity = scene.getEntityByConfigId(config, group.id);
            if (entity instanceof EntityGadget chest && chest.getState() == ChestLocked)
                chest.updateState(Default);
        }
    }
}
