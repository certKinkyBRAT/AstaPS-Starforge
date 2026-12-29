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
import java.lang.reflect.Type;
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
    private static final Map<Integer, MissingCamp> MISSING = readResource(
            "/regional-chest-guards.json", new TypeToken<Map<Integer, MissingCamp>>() {}.getType());

    // Static scene groups audited against the 7.2 block and suite exports. Each entry
    // identifies the original chest or patrol member used to position reinforcements.
    private record Population(Map<Integer, Integer> unguardedChests, Map<Integer, Integer> patrolLeaders) {}
    private static final Population POPULATION = readResource("/regional-camp-population.json", Population.class);

    private static <T> T readResource(String path, Type type) {
        try (var input = RegionalCampChests.class.getResourceAsStream(path);
                var reader = new InputStreamReader(Objects.requireNonNull(input), StandardCharsets.UTF_8)) {
            return new Gson().fromJson(reader, type);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static void prepare(int sceneId, SceneGroup group) {
        if (sceneId != 3) return;
        if (group.gadgets.isEmpty()) {
            var leaderId = POPULATION.patrolLeaders().get(group.id);
            if (leaderId != null && isSimpleCamp(group)) {
                var suite = group.suites.getFirst();
                var leader = group.monsters.get(leaderId);
                if (leader != null && leader.pos != null && suite.monsters.contains(leaderId)
                        && regionForArea(WorldAreaIndex.forScene(sceneId).level1AreaAt(
                                leader.pos.getX(), leader.pos.getZ())) != null) {
                    reinforce(group, suite, leader, leader.monster_id, suite.sceneMonsters.size());
                }
            }
            return;
        }
        var chests = new HashSet<Integer>();
        for (var gadget : group.gadgets.values()) {
            var data = GameData.getGadgetDataMap().get(gadget.gadget_id);
            if (data == null || gadget.pos == null
                    || !"normal".equals(ChestTypeResolver.fromNativeJsonName(data.getJsonName()))) continue;
            int area = WorldAreaIndex.forScene(sceneId).level1AreaAt(gadget.pos.getX(), gadget.pos.getZ());
            String region = NodKraiExploration.region(group.id) ? "nodkrai"
                    : SnezhnayaExploration.region(group.id) ? "snezhnaya" : regionForArea(area);
            if (region == null) continue;
            if (gadget.rewardRegion == null) gadget.rewardRegion = region;
            if (gadget.level <= 0) gadget.level = 1;
            String name = data.getJsonName();
            if ((gadget.state == Default || gadget.state == ChestLocked)
                    && (name.contains("_Locked_Lv") || name.contains("_Default_Lv"))) {
                if (!(SnezhnayaExploration.combatCamp(group.id) || NodKraiExploration.region(group.id))
                        || gadget.state == ChestLocked)
                    chests.add(gadget.config_id);
            }
        }
        if (chests.isEmpty() || !isSimpleCamp(group)) return;
        var suite = group.suites.getFirst();
        if (!suite.gadgets.containsAll(chests) || !suite.triggers.isEmpty()
                || !suite.regions.isEmpty()) return;
        // A puzzle controller or quest gadget may own the chest even when the export lost its Lua.
        for (var gadget : suite.sceneGadgets) {
            if (chests.contains(gadget.config_id)) continue;
            var data = GameData.getGadgetDataMap().get(gadget.gadget_id);
            String name = data == null ? null : data.getJsonName();
            // These single-suite Fontaine camps also contain pots, an amplifier or an
            // underwater search point. Keep the authored roster and wait for every guard.
            if (FontaineExploration.combatCamp(group.id) || SnezhnayaExploration.combatCamp(group.id)) continue;
            if (name == null || !(name.startsWith("SceneObj_Gather_") || name.equals("SearchPoint")
                    || name.startsWith("SceneObj_Environment_WoodenMaterial_")
                    || CAMP_PROPS.contains(name))) return;
        }
        if (group.monsters.isEmpty()) {
            var missing = MISSING.get(group.id);
            if (missing != null && chests.contains(missing.chest())
                    && group.gadgets.get(missing.chest()).state == ChestLocked) {
                restoreGuards(group, suite, missing);
            } else {
                var chestId = POPULATION.unguardedChests().get(group.id);
                if (chestId == null || !chests.contains(chestId)) return;
                var chest = group.gadgets.get(chestId);
                if (chest.state != ChestLocked) return;
                int type = switch (chest.rewardRegion) {
                    case "fontaine" -> GameData.getGadgetDataMap().get(chest.gadget_id)
                            .getJsonName().endsWith("_UnderWater") ? 26151001 : 24060101;
                    case "natlan" -> 25500101;
                    case "nodkrai" -> 23080102;
                    case "snezhnaya" -> 23020101;
                    default -> 0;
                };
                reinforce(group, suite, chest, type, 0);
            }
        }
        var guards = new HashSet<Integer>();
        for (var monster : suite.sceneMonsters) {
            var data = GameData.getMonsterDataMap().get(monster.monster_id);
            if (data != null && (data.getType() == MonsterType.MONSTER_ORDINARY
                    || data.getType() == MonsterType.MONSTER_LITTLE_MONSTER)) guards.add(monster.config_id);
        }
        if (guards.isEmpty()) return;
        var leader = group.monsters.get(Collections.min(guards));
        if (!FontaineExploration.combatCamp(group.id) && !SnezhnayaExploration.combatCamp(group.id))
            guards.addAll(reinforce(group, suite, leader, leader.monster_id, guards.size()));
        group.campChestGuards = Set.copyOf(guards);
        group.campChests = Set.copyOf(chests);
    }

    private static boolean isSimpleCamp(SceneGroup group) {
        return group.suites.size() == 1 && group.triggers.isEmpty() && group.regions.isEmpty()
                && group.npcs.isEmpty() && group.variables.isEmpty();
    }

    /** Stable group-local IDs let existing host saves and ordinary respawn timers survive reloads. */
    private static List<Integer> reinforce(SceneGroup group, SceneSuite suite, SceneObject anchor,
            int monsterId, int present) {
        if (present >= 3 || anchor.pos == null) return List.of();
        var data = GameData.getMonsterDataMap().get(monsterId);
        if (data == null || (data.getType() != MonsterType.MONSTER_ORDINARY
                && data.getType() != MonsterType.MONSTER_LITTLE_MONSTER)) return List.of();
        var additions = new ArrayList<Integer>();
        var configs = new ArrayList<>(suite.monsters);
        for (int i = present; i < 3; i++) {
            int config = (group.id % 1000) * 1000 + 990 + i;
            if (group.monsters.containsKey(config) || group.gadgets.containsKey(config)) continue;
            double angle = (2 * Math.PI / 3) * i;
            addGuard(group, anchor, config, monsterId, angle);
            configs.add(config);
            additions.add(config);
        }
        suite.monsters = configs;
        suite.init(group);
        return additions;
    }

    private static void addGuard(SceneGroup group, SceneObject anchor, int config, int monsterId,
            double angle) {
        var guard = new SceneMonster();
        guard.config_id = config;
        guard.group = group;
        guard.monster_id = monsterId;
        guard.level = Math.max(1, anchor.level);
        guard.area_id = anchor.area_id;
        guard.pos = new Position(anchor.pos.getX() + 3 * (float) Math.cos(angle),
                anchor.pos.getY(), anchor.pos.getZ() + 3 * (float) Math.sin(angle));
        guard.rot = new Position();
        guard.pose_id = 201;
        guard.drop_id = GameData.getMonsterDataMap().get(monsterId).getKillDropId();
        group.monsters.put(config, guard);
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
        var chest = group.gadgets.get(camp.chest());
        var configs = new ArrayList<Integer>();
        for (var slot : camp.guards().entrySet()) {
            int config = slot.getKey();
            double angle = 2 * Math.PI * configs.size() / camp.guards().size();
            addGuard(group, chest, config, slot.getValue(), angle);
            configs.add(config);
        }
        suite.monsters = configs;
        suite.init(group);
    }

    /** Honor native guards already on a recorded kill cooldown when upgrading an existing world. */
    public static void restoreRecordedKills(Scene scene, SceneGroupInstance instance) {
        var group = instance.getLuaGroup();
        if (group.campChestGuards.isEmpty() || instance.isCampChestsUnlocked()) return;
        // Reconcile expired partial clears before counting any still-cooling guards.
        boolean changed = false;
        for (int config : group.campChestGuards) {
            if (instance.isDefeatedChestGuard(config)
                    && !OpenWorldSpawnHelper.isEntityRespawnBlocked(scene, group.id, config))
                changed |= instance.reviveChestGuard(config);
        }
        if (changed) instance.save();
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
        if (group.nodKrai) {
            NodKraiExploration.reveal(scene, instance);
            return;
        }
        if (group.natlan) NatlanLocks.activated(scene, group.id);
        for (int config : group.campChests) {
            var entity = scene.getEntityByConfigId(config, group.id);
            if (entity instanceof EntityGadget chest && chest.getState() == ChestLocked)
                chest.updateState(Default);
        }
    }
}
