package emu.grasscutter.scripts;

import emu.grasscutter.config.Configuration;
import emu.grasscutter.game.entity.EntityGadget;
import emu.grasscutter.scripts.constants.EventType;
import emu.grasscutter.scripts.data.ScriptArgs;
import java.util.*;

/** One clock per turned glass. A puzzle succeeds only while all three clocks overlap. */
final class DesertHourglasses {
    private final Map<Integer, Set<EntityGadget>> running = new HashMap<>();
    private static final String ACTIVE = "SGV_HourGlass_Active";

    static String bind(String source) {
        // Reuse the authored load, success, failure and single-switch callbacks. The native
        // parent/child challenge APIs cannot run multiple independent countdowns here.
        int start = source.indexOf("function actiong_group_unload");
        int end = source.indexOf("function LF_Initialize_Group()", start);
        if (start < 0 || end < 0) return source;
        return source.substring(0, start) + """
                function actiong_group_unload(context,evt) return 0 end
                function SLC_HourGlass_SetSGV(context, value)
                    if ScriptLib.GetGroupVariableValue(context, "HourGlass_Success") == 1 then return 0 end
                    local target = ScriptLib.GetGadgetConfigId(context, { gadget_eid = 0 })
                    local found = false
                    for _, id in ipairs(HourGlass_ConfigIDList) do
                        if id == target then found = true end
                        if value ~= 0 and ScriptLib.GetGadgetStateByConfigId(context, 0, id) == 204 then
                            ScriptLib.ShowReminderByUid(context, {ScriptLib.GetSceneOwnerUid(context)}, 33010076)
                            return 0
                        end
                    end
                    if not found then return -1 end
                    if value == 0 or value == 3 then
                        local active = value == 3 and 1 or 0
                        ScriptLib.SetEntityServerGlobalValueByConfigId(context, target, "SGV_HourGlass_Active", active)
                        ScriptLib.SetGroupVariableValue(context, "HourGlass_InTime", active)
                        return 0
                    end
                    return ScriptLib.TurnDesertHourglass(context, HourGlass_ConfigIDList, value)
                end
                """ + source.substring(end);
    }

    synchronized void unload(int group) {
        running.remove(group);
    }

    synchronized int turn(ScriptLib lib, EntityGadget target, int[] ids, int duration) {
        var scene = target.getScene();
        int group = target.getGroupId();
        if (scene.getId() != 3 || group / 100000 != 1333 || ids.length != 3
                || (duration != 1 && duration != 2) || lib.GetGroupVariableValue("HourGlass_Success") != 0)
            return -1;
        var glasses = new HashSet<EntityGadget>();
        for (int id : ids) {
            if (!(scene.getEntityByConfigId(id, group) instanceof EntityGadget g)
                    || g.getState() == 204 || g.getState() == 901 || g.getState() == 203
                    || !Set.of(70330227, 70330228, 70330310).contains(g.getGadgetId())) return -1;
            glasses.add(g);
        }
        if (glasses.size() != ids.length || !glasses.contains(target)) return -1;
        var manager = scene.getScriptManager();
        if (!running.containsKey(group)) {
            // Two neighboring routes explicitly cancel one another in forceStopGroup.
            int other = switch (group) {
                case 133309372 -> 133309435;
                case 133309435 -> 133309372;
                default -> 0;
            };
            if (other != 0 && running.remove(other) != null) finish(manager, other, false);
            running.put(group, new HashSet<>());
            lib.SetGroupVariableValue("HourGlass_InChallenge", 1);
            for (var glass : glasses) if (glass != target) glass.updateState(201);
        }
        var active = running.get(group);
        if (!active.add(target)) return 0;
        target.updateState(202);
        lib.SetEntityServerGlobalValueByConfigId(target.getConfigId(), ACTIVE, 1);
        if (active.containsAll(glasses)) {
            running.remove(group);
            finish(manager, group, true);
        } else {
            int ticks = (int) Math.ceil(duration * 30000.0 / Math.max(1, Configuration.GAME_INFO.tickRateMs));
            scene.getScheduler().scheduleDelayedTask(() -> expire(manager, group, active, target), ticks);
        }
        return 0;
    }

    private synchronized void expire(SceneScriptManager manager, int group,
            Set<EntityGadget> run, EntityGadget glass) {
        if (running.get(group) != run || !run.remove(glass)) return;
        if (run.isEmpty()) {
            running.remove(group);
            finish(manager, group, false);
        } else {
            glass.updateState(201);
            manager.getScene().broadcastPacket(
                    new emu.grasscutter.server.packet.send.PacketServerGlobalValueChangeNotify(glass, ACTIVE, 0));
        }
    }

    private static void finish(SceneScriptManager manager, int group, boolean success) {
        int event = success ? EventType.EVENT_CHALLENGE_SUCCESS : EventType.EVENT_CHALLENGE_FAIL;
        manager.callEvent(new ScriptArgs(group, event, 2010066).setEventSource(1));
    }
}
