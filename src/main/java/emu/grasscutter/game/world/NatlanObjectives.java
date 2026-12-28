package emu.grasscutter.game.world;

import static emu.grasscutter.scripts.constants.ScriptGadgetState.*;

import emu.grasscutter.game.entity.*;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.ElementType;
import emu.grasscutter.scripts.data.*;
import java.util.*;

/** Recover only audited groups with a locked prize and identifiable objectives. */
final class NatlanObjectives {
    private NatlanObjectives() {}

    // Static camps with decorative props that disqualify them from generic camp inference.
    // Keep the authored roster. Wildlife, indwellable dragons and mascot NPCs are never required.
    private static final Set<Integer> CAMPS = Set.of(
            133501122, 133504391, 133515001, 133515010, 133515027, 133515087, 133515163,
            133517017, 133517024, 133517035, 133517036, 133517053, 133518028, 133518042,
            133518107, 133520057, 133520178, 133521009, 133521032, 133521112, 133521132,
            133521144, 133522011, 133522025, 133522039, 133522114, 133523025);

    static boolean guard(int monster) {
        return switch (monster / 1000000) {
            case 21, 22, 23, 25 -> monster != 25560102;
            default -> false;
        };
    }

    static boolean objective(int group, int id) {
        return switch (group) {
            case 133501680, 133502694 -> id == 70900007;
            case 133501385, 133504611 -> id == 70331417 || id == 70331070;
            case 133501465, 133502189, 133518011 -> id == 70331082;
            case 133501694 -> id == 70331097;
            case 133502023, 133502108 -> id == 70331068;
            case 133503001 -> id == 70801003;
            case 133509129, 133509132, 133509134, 133509475, 133509476 ->
                    id == 73005201 || id == 73005203 || id == 70331268 || id == 70331270;
            case 133515041 -> id == 73019002;
            default -> false;
        };
    }

    static void prepare(SceneGroup group) {
        var suite = group.suites.getFirst();
        var chests = new HashSet<Integer>();
        for (var g : suite.sceneGadgets)
            if (g.state == ChestLocked && g.gadget_id >= 70211001 && g.gadget_id <= 70211202)
                chests.add(g.config_id);
        if (chests.isEmpty() || !group.campChests.isEmpty()) return;
        if (CAMPS.contains(group.id)) {
            var guards = new HashSet<Integer>();
            for (var mob : suite.sceneMonsters)
                if (guard(mob.monster_id)) guards.add(mob.config_id);
            if (guards.isEmpty()) return;
            group.campChestGuards = Set.copyOf(guards);
            group.campChests = Set.copyOf(chests);
        } else if (suite.sceneGadgets.stream().anyMatch(g -> objective(group.id, g.gadget_id))) {
            group.natlan = true;
        }
    }

    static boolean stone(int id) { return id >= 73005027 && id <= 73005030; }

    static boolean allowed(int id, int mount, ElementType element) {
        return switch (id) {
            case 70900007 -> element == ElementType.Fire;
            case 70331417, 70331070 -> mount == 45003011;
            case 70331097, 70331068 -> mount == 45003031;
            case 70801003 -> mount == 45003021;
            case 73005201, 73005203, 70331268, 70331270 -> mount == 45003051;
            case 73019002 -> mount == 45003060 || mount == 45003061;
            case 70331082 -> true;
            default -> false;
        };
    }

    static void credit(Player player, EntityGadget target, ElementType element) {
        var scene = target.getScene();
        int groupId = target.getGroupId(), id = target.getGadgetId();
        if (player != scene.getHost() || player.getScene() != scene || !objective(groupId, id)) return;
        var mount = scene.getEntities().get(player.getStaminaManager().getVehicleId());
        var rider = mount instanceof EntityVehicle v && v.getOwner() == player && v.isAlive() ? v : null;
        if (!allowed(id, rider == null ? 0 : rider.getGadgetId(), element)) return;
        var pos = rider == null ? player.getPosition() : rider.getPosition();
        if (pos.computeDistance(target.getPosition()) > (id == 70900007 || stoneScan(id) ? 40 : 6)) return;
        synchronized (scene) {
            var instance = scene.getScriptManager().getGroupInstanceById(groupId);
            if (instance == null || !instance.getLuaGroup().natlan
                    || scene.getEntities().get(target.getId()) != target) return;
            var vars = instance.getCachedVariables();
            if (vars.putIfAbsent("ntHit" + target.getConfigId(), 1) != null) return;
            if (id != 70331082) target.updateState(GearStart);
            if (stoneScan(id)) {
                for (var entity : scene.getEntities().values())
                    if (entity instanceof EntityGadget block && block.getGroupId() == groupId
                            && stone(block.getGadgetId())) block.updateState(GearStart);
            }
            for (var g : instance.getLuaGroup().suites.getFirst().sceneGadgets) {
                if (objective(groupId, g.gadget_id) && !vars.containsKey("ntHit" + g.config_id)) {
                    instance.save();
                    return;
                }
            }
            NatlanExploration.finish(scene, instance, 1);
        }
    }

    static boolean stoneScan(int id) {
        return id == 73005201 || id == 73005203 || id == 70331268 || id == 70331270;
    }
}
