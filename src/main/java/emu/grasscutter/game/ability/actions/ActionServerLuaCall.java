package emu.grasscutter.game.ability.actions;

import com.google.protobuf.ByteString;
import emu.grasscutter.Grasscutter;
import emu.grasscutter.data.binout.AbilityModifier.AbilityModifierAction;
import emu.grasscutter.data.binout.AbilityModifier.AbilityModifierAction.LuaCallType;
import emu.grasscutter.game.ability.Ability;
import emu.grasscutter.game.entity.GameEntity;
import emu.grasscutter.game.dungeons.challenge.ShogunTraining;
import emu.grasscutter.scripts.ScriptLoader;
import java.util.concurrent.TimeUnit;
import javax.script.Bindings;
import org.luaj.vm2.LuaFunction;
import org.luaj.vm2.LuaValue;

@AbilityAction(AbilityModifierAction.Type.ServerLuaCall)
public final class ActionServerLuaCall extends AbilityActionHandler {
    private static final MissingFunctionWarningLimiter missingFunctionWarnings =
            new MissingFunctionWarningLimiter(TimeUnit.MINUTES.toNanos(1));

    @Override
    public boolean execute(
            Ability ability,
            AbilityModifierAction action,
            ByteString abilityData,
            GameEntity target) {
        if (ability != null && "SLC_EnterOceanCurrent".equals(action.funcName)
                && ability.getOwner() instanceof emu.grasscutter.game.entity.EntityGadget inlet
                && inlet.getScene().getId() == 3
                && inlet.getScene().getFontaineTravel().enter(inlet, ability.getPlayerOwner())) return true;
        if (target == null || target.getScene() == null) return false;
        var scene = target.getScene();
        var scriptManager = scene.getScriptManager();

        var functionName = action.funcName;
        if (scene.getId() == 3 && ability != null && functionName != null
                && scene.getFontaine().callback(ability.getOwner(), target, functionName)) return true;
        if (scene.getId() == 3 && ("SquareBeHit".equals(functionName) || "Stone_Behit".equals(functionName))
                && target instanceof emu.grasscutter.game.entity.EntityGadget gadget
                && scene.getInazuma().strike(gadget)) return true;

        // Set the script library's manager.
        var scriptLib = ScriptLoader.getScriptLib();
        scriptLib.setCurrentEntity(target);
        scriptLib.setSceneScriptManager(scriptManager);

        // Configs without a call type (the Ice Creature SLC_IceCreature_ReportInteract calls) mean
        // the gadget's own controller, the same as Gadget.
        var callType = action.luaCallType == null ? LuaCallType.Gadget : action.luaCallType;

        // Attempt to call the function.
        return switch (callType) {
            default -> false;
            case CurChallengeGroup -> {
                var active = scene.getChallenge();
                if (active != null && active.inProgress() && active.getChallengeIndex() == 84
                        && active.getGroup() != null
                        && emu.grasscutter.scripts.SumeruScripts.trampoline(active.getGroup().id)
                        && ("SLC_Jump_Succeed_Once".equals(functionName)
                                || "SLC_Fall_Onto_Ground".equals(functionName))) {
                    scriptLib.setCurrentGroup(active.getGroup());
                    yield callFunction(active.getGroup().getBindings(), functionName, ability, action);
                }
                if (!(scene.getChallenge() instanceof ShogunTraining training)
                        || !training.inProgress() || !"ShogunChallengeBeHit".equals(functionName))
                    yield false;
                scriptLib.setCurrentGroup(training.getGroup());
                yield callFunction(training.getGroup().getBindings(), functionName, ability, action);
            }
            case FromGroup -> {
                var groupId = target.getGroupId();
                var group = scriptManager.getGroupById(groupId);
                if (group == null) yield false;
                var script = group.getBindings();

                // Set the script library's group.
                scriptLib.setCurrentGroup(group);

                yield ActionServerLuaCall.callFunction(script, functionName, ability, action);
            }
            case SpecificGroup -> {
                if (action.callParamList == null || action.callParamList.length == 0) yield false;
                var groupId = action.callParamList[0];
                var group = scriptManager.getGroupById(groupId);
                if (group == null) yield false;
                var script = group.getBindings();

                // Set the script library's group.
                scriptLib.setCurrentGroup(group);

                yield ActionServerLuaCall.callFunction(script, functionName, ability, action);
            }
            case Gadget -> {
                var controller = target.getEntityController();
                if (controller == null || functionName == null || functionName.isBlank())
                    yield false;

                // Hand off the function handling to the controller.
                //    controller.callControllerScriptFunc(target, functionName, ability, action);

                yield true;
            }
        };
    }

    /**
     * Handles fetching and calling a function.
     *
     * @param bindings The bindings to fetch the function from.
     * @param functionName The name of the function to call.
     * @param ability The ability data.
     * @param action The ability action data.
     * @return Whether the function was called successfully.
     */
    private static boolean callFunction(
            Bindings bindings, String functionName, Ability ability, AbilityModifierAction action) {
        try {
            // Resolve the function from the script.
            var function = bindings.get(functionName);
            if (!(function instanceof LuaFunction luaFunction)) {
                long suppressed = missingFunctionWarnings.acquireWarning(System.nanoTime());
                if (suppressed >= 0) {
                    Grasscutter.getLogger()
                            .warn(
                                    "Unable to invoke {}: binding is not a LuaFunction ({});"
                                            + " suppressed {} repeated missing-function warnings.",
                                    functionName,
                                    function == null
                                            ? "missing"
                                            : function.getClass().getSimpleName(),
                                    suppressed);
                }
                return false;
            }

            // Convert parameters to Lua values.
            var lParam1 = LuaValue.valueOf(action.param1.getInt(ability));
            var lParam2 = LuaValue.valueOf(action.param2.getInt(ability));
            var lParam3 = LuaValue.valueOf(action.param3.getInt(ability));

            // Invoke the function with the parameters.
            var context = ScriptLoader.getScriptLibLua();
            var params = switch (action.paramNum) {
                case 1 -> new LuaValue[] {lParam1};
                case 2 -> new LuaValue[] {lParam1, lParam2};
                case 3 -> new LuaValue[] {lParam1, lParam2, lParam3};
                default -> new LuaValue[0];
            };
            // Native group functions declare context before the numeric arguments.
            // Older scripts and Java vararg callbacks can accept just the values.
            if (params.length == 0 || luaFunction instanceof org.luaj.vm2.LuaClosure closure
                    && closure.p.numparams > params.length) {
                luaFunction.invoke(LuaValue.varargsOf(context, LuaValue.varargsOf(params)));
            } else {
                luaFunction.invoke(params);
            }
            return true;
        } catch (Exception exception) {
            Grasscutter.getLogger().warn("Unable to invoke {}.", functionName, exception);
            return false;
        }
    }

    // One global warning sample per interval; never retain players, bindings or missing names.
    static final class MissingFunctionWarningLimiter {
        private final long intervalNanos;
        private long lastWarningNanos = Long.MIN_VALUE;
        private long suppressedWarnings;

        MissingFunctionWarningLimiter(long intervalNanos) {
            this.intervalNanos = intervalNanos;
        }

        // Protect both the window transition and the suppressed count. A successful
        // timestamp CAS followed by a counter reset could otherwise discard concurrent
        // misses while the winning thread was paused between the two operations.
        synchronized long acquireWarning(long nowNanos) {
            if (this.lastWarningNanos != Long.MIN_VALUE
                    && nowNanos - this.lastWarningNanos < this.intervalNanos) {
                this.suppressedWarnings++;
                return -1;
            }
            long suppressed = this.suppressedWarnings;
            this.suppressedWarnings = 0;
            this.lastWarningNanos = nowNanos;
            return suppressed;
        }
    }
}
