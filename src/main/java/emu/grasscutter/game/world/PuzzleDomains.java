package emu.grasscutter.game.world;

import static emu.grasscutter.scripts.constants.ScriptGadgetState.*;

import emu.grasscutter.game.entity.EntityGadget;
import emu.grasscutter.game.props.ElementType;
import java.util.*;

/** Scene 3 group-limited entrances with an authored UnfreezeGroupLimit action. */
public final class PuzzleDomains {
    private PuzzleDomains() {}

    public static final int DREAMS = 133301187;
    private static final Map<Integer, Integer> ENTRANCES = Map.of(
            133004088, 50, 133102758, 107, 133103015, 131, 133008375, 221,
            133220567, 350, 133212525, 359, 133216006, 424, DREAMS, 607,
            133315103, 618, 133307090, 675);

    public static Set<Integer> groups() {
        return ENTRANCES.keySet();
    }

    // Only the final step qualifies. Several groups have a separate counter or
    // switch that merely makes the last monument interactable.
    public static int completedPoint(SceneGroupInstance group) {
        if (group == null) return 0;
        var states = group.getCachedGadgetStates();
        var vars = group.getCachedVariables();
        boolean done = switch (group.getGroupId()) {
            case 133004088 -> states.getOrDefault(342, 0) == GearStart;
            case 133102758 -> states.getOrDefault(758006, 0) == GearStart;
            case 133103015 -> vars.getOrDefault("waterlevel2", 0) == 1
                    || states.getOrDefault(15036, 0) == GearAction1;
            case 133008375 -> group.getActiveSuiteId() == 2
                    || group.isScriptGadgetDestroyed(375004) || group.getDeadEntities().contains(375004);
            case 133220567 -> vars.getOrDefault("successed", 0) == 1
                    && vars.getOrDefault("isFinished", 0) == 1;
            case 133212525 -> vars.getOrDefault("default", 0) == 2
                    || states.getOrDefault(525002, 0) == GearStart;
            case 133216006 -> vars.getOrDefault("succ", 0) == 3;
            case DREAMS -> group.getActiveSuiteId() == 3;
            case 133315103 -> vars.getOrDefault("open", 0) == 1
                    || vars.getOrDefault("trigger_output", 0) == 1;
            case 133307090 -> vars.getOrDefault("guard", 0) == 1
                    || vars.getOrDefault("trigger_output", 0) == 1;
            default -> false;
        };
        return done ? ENTRANCES.get(group.getGroupId()) : 0;
    }

    public static void release(Scene scene, int pointId) {
        if (scene.getId() == 3 && (ENTRANCES.containsValue(pointId)
                || DesertDomainPuzzles.supports(pointId))) {
            var host = scene.getHost();
            if (host.getSolvedDomainPuzzles().add(pointId)) host.save();
        }
        for (var player : scene.getPlayers())
            player.unfreezeDungeonEntrance(scene.getId(), pointId);
    }

    // Some scripts attempt a chest spawn or cutscene before notifying the
    // client. Recover from an early return without waiting for a scene reload.
    public static void checkLoaded(Scene scene) {
        if (scene.getId() != 3 || scene.getPlayers().isEmpty()) return;
        var solved = scene.getHost().getSolvedDomainPuzzles();
        for (var entry : ENTRANCES.entrySet()) {
            if (solved.contains(entry.getValue())) continue;
            var group = scene.getScriptManager().getGroupInstanceById(entry.getKey());
            int point = completedPoint(group);
            if (point != 0) release(scene, point);
        }
    }

    private static ElementType element(EntityGadget target) {
        int config = target.getConfigId();
        return switch (target.getGroupId()) {
            case 133004088 -> config == 342 ? ElementType.Wind : null;
            case 133102758 -> config == 758006 ? ElementType.Rock
                    : config >= 758002 && config <= 758005 ? ElementType.Fire : null;
            case 133216006 -> config >= 6001 && config <= 6003 ? ElementType.Electric : null;
            case DREAMS -> config == 187002 || config == 187003 ? ElementType.Grass : null;
            case 133315103 -> config >= 103001 && config <= 103005 ? ElementType.Grass : null;
            case 133307090 -> config >= 90001 && config <= 90005 ? ElementType.Fire : null;
            default -> DesertDomainPuzzles.element(target);
        };
    }

    // The Lua triggers still own order, resets and completion. Never turn a
    // GearStop into GearStart, even if the client sends an activation directly.
    public static boolean hit(EntityGadget target, ElementType attack) {
        var required = element(target);
        if (required == null) return false;
        if (DesertDomainPuzzles.element(target) != null) {
            if (required == attack) target.getScene().getDesertPuzzles().activate(target);
            return true;
        }
        if (required == attack && target.getState() == Default) target.updateState(GearStart);
        return true;
    }

    public static boolean clientActivation(EntityGadget target, int state) {
        var required = element(target);
        return state == GearStart && required != null && hit(target, required);
    }
}
