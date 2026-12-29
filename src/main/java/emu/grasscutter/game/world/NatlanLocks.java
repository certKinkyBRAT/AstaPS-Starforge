package emu.grasscutter.game.world;

import static emu.grasscutter.scripts.constants.ScriptGadgetState.*;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import emu.grasscutter.game.entity.*;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.scripts.data.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Missing single-suite controllers in the 7.3 scene 3 export. Config IDs are group-local. */
final class NatlanLocks {
    private NatlanLocks() {}

    enum Kind { CAMP, SHRINE, TRIAL, BATTLE, TRAIL }
    record Plan(Kind kind, List<Integer> chests, int anchor, List<Integer> guards,
                List<Integer> targets, String hint) {}

    // The three arena rewards are at successive QuestExcel steps in 75240.
    static final int ARENA = 133521037;
    static final int KEY = 107027, GATE = 73003002, MARKER = 980005;
    static final Map<Integer, Plan> PLANS;
    static {
        try (var reader = new InputStreamReader(Objects.requireNonNull(
                NatlanLocks.class.getResourceAsStream("/natlan-locks.json")), StandardCharsets.UTF_8)) {
            PLANS = Map.copyOf(new Gson().fromJson(reader, new TypeToken<Map<Integer, Plan>>() {}.getType()));
        } catch (IOException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    // LevelDesign/Gadgets supplies the missing Normal_Chest_Icon config IDs but no
    // destination coordinates. Use local landing points near the exported scenery.
    record Landing(int reward, float x, float y, float z) {}
    static final Map<Integer, Landing> LANDINGS = Map.of(
            133501455, new Landing(455003, -1958.6f, 105.8f, 8673.5f),
            133502524, new Landing(524002, -2432.5f, 206.6f, 8863.8f),
            133509083, new Landing(83017, -1096.2f, 202f, 9438.5f),
            133509090, new Landing(90030, -1063f, 200.9f, 9403.6f),
            133509327, new Landing(327037, -1080.6f, 200.2f, 9516.5f));

    static boolean prepare(SceneGroup group) {
        var suite = group.suites.getFirst();
        var landing = LANDINGS.get(group.id);
        if (landing != null && suite.sceneGadgets.stream().anyMatch(g -> NatlanExploration.spirit(g.gadget_id))
                && suite.sceneGadgets.stream().noneMatch(g -> NatlanExploration.mural(g.gadget_id)
                        || isChest(g.gadget_id)) && !group.gadgets.containsKey(landing.reward)) {
            for (var g : suite.sceneGadgets) {
                if (!NatlanExploration.spirit(g.gadget_id)) continue;
                // The exported platform routes loop or have only a single point.
                g.route_id = 0;
                g.start_route = false;
                g.state = Default;
            }
            NatlanExploration.add(group, MARKER, 70801091,
                    new Position(landing.x, landing.y, landing.z));
            return false; // standard Monetoo controller creates the reward
        }
        var plan = PLANS.get(group.id);
        if (plan == null || !group.campChests.isEmpty() || !suite.gadgets.containsAll(plan.chests)
                || plan.anchor != 0 && !suite.gadgets.contains(plan.anchor)
                || plan.targets != null && !suite.gadgets.containsAll(plan.targets)
                || plan.guards != null && !suite.monsters.containsAll(plan.guards)) return false;
        // Do not partially apply a plan to a different export or take over a new quest chest.
        var actual = new HashSet<Integer>();
        for (var g : suite.sceneGadgets) {
            if (!isChest(g.gadget_id)) continue;
            if (g.state != ChestLocked || g.boss_chest != null) return false;
            actual.add(g.config_id);
        }
        if (!actual.equals(Set.copyOf(plan.chests))) return false;
        var anchor = group.gadgets.get(plan.anchor != 0 ? plan.anchor : plan.chests.getFirst());
        if (anchor == null || anchor.pos == null || group.gadgets.containsKey(markerConfig(group.id)))
            return false;
        switch (plan.kind) {
            case SHRINE -> {
                if (anchor.gadget_id != GATE) return false;
            }
            case CAMP -> {
                group.campChestGuards = Set.copyOf(plan.guards);
                group.campChests = Set.copyOf(plan.chests);
            }
            case TRIAL, BATTLE, TRAIL -> NatlanExploration.add(group, markerConfig(group.id),
                    plan.kind == Kind.BATTLE ? 70350082 : 70350083,
                    new Position(anchor.pos).addX(1.8f));
        }
        for (int config : plan.chests) {
            var chest = group.gadgets.get(config);
            if (chest.rewardRegion == null) chest.rewardRegion = "natlan";
            chest.level = Math.max(1, chest.level);
            chest.isOneoff = true;
        }
        group.natlan = true;
        return true;
    }

    static boolean isChest(int id) { return id >= 70211001 && id <= 70211202; }

    static boolean barrier(int id) {
        return id == GATE || id == 70801079 || id == 73003030 || id == 70801107 || id == 73009024;
    }

    static boolean shrine(EntityGadget gate) {
        var plan = PLANS.get(gate.getGroupId());
        return gate.getGadgetId() == GATE && plan != null && plan.kind == Kind.SHRINE
                && gate.getConfigId() == plan.anchor;
    }

    static boolean unlock(Player host, EntityGadget gate, SceneGroupInstance instance) {
        var plan = PLANS.get(instance.getGroupId());
        int config = plan.chests.getFirst();
        if (complete(instance) || instance.isScriptGadgetDestroyed(config)
                || !(gate.getScene().getEntityByConfigId(config, instance.getGroupId())
                        instanceof EntityGadget chest) || chest.getState() != ChestLocked) return false;
        if (!host.getInventory().removeItemById(KEY, 1)) {
            host.dropMessage("This shrine requires a Natlan Shrine of Depths Key.");
            return false;
        }
        NatlanExploration.finish(gate.getScene(), instance, 1);
        return true;
    }

    static boolean complete(SceneGroupInstance instance) {
        return instance.getCachedVariables().getOrDefault("ntBest", 0) > 0;
    }

    static void clearBarriers(Scene scene, SceneGroupInstance instance) {
        if (!PLANS.containsKey(instance.getGroupId())) return;
        for (var entity : new ArrayList<>(scene.getEntities().values())) {
            if (entity.getGroupId() == instance.getGroupId() && entity instanceof EntityGadget g
                    && barrier(g.getGadgetId())) scene.removeEntity(g);
        }
    }

    // QuestExcel 7522901 listens for the missing worktop's state change.
    private static int markerConfig(int group) {
        return group == 133522021 ? 21102 : MARKER;
    }

    static void activated(Scene scene, int group) {
        // Use the exported gadget event path. Group refresh / notify links alone
        // do not prove a quest's independent Lua objective has been completed.
        int config = switch (group) {
            case 133508163 -> 163007;
            case 133522021 -> 21102;
            default -> 0;
        };
        if (config != 0 && scene.getEntityByConfigId(config, group) instanceof EntityGadget g)
            g.updateState(GearStart);
    }

    static boolean earned(int group, int config, int best) {
        if (group != ARENA) return best > 0;
        int index = PLANS.get(group).chests.indexOf(config);
        return index >= 0 && index < best;
    }
}
