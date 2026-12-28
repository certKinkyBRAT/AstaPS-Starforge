package emu.grasscutter.scripts;

import emu.grasscutter.game.entity.EntityGadget;
import emu.grasscutter.game.props.ElementType;
import emu.grasscutter.net.proto.AbilityScalarValueEntryOuterClass.AbilityScalarValueEntry;
import emu.grasscutter.net.proto.AbilityStringOuterClass.AbilityString;
import emu.grasscutter.scripts.constants.ScriptGadgetState;
import emu.grasscutter.scripts.data.SceneGroup;
import java.util.*;
import org.luaj.vm2.LuaTable;

/** Sumeru groups pass local configuration to common Lua chunks. Keep it local to each group. */
public final class SumeruScripts {
    private SumeruScripts() {}

    private static final List<String> MODULES = List.of(
            "V3_0/DeathField", "V3_0/HookLook", "V3_0/VisualizationPlantOne",
            "V3_0/ContinuousTrampoline", "V3_0/TitanEnergy", "V3_0/TitanElevator",
            "V3_1/PermissonOperator", "V3_1/SetChainLevel", "V3_1/Desert_HourGlass",
            "V3_1/DeshretElevator", "V3_1/DesertRoseFlower_Quest", "V3_4/OasisTimebackControl",
            "V3_6/DrumSingle", "V3_6/CodedLock");

    static boolean needsLocals(String path, String source) {
        return path.contains("scene3_group1333") && MODULES.stream().anyMatch(source::contains);
    }

    static String module(String path, String name, String source) {
        if (!path.contains("scene3_group1333")) return source;
        return switch (name) {
            // A previous correct answer cannot enable the next worktop. A finished rune
            // has no next leg, even when the last answer is correct.
            case "V3_4/OasisTimebackControl" -> source
                    .replace("name = \"is_finished\", value = 0", "name = \"is_finished\", value = 0, no_refresh = true")
                    .replace("LF_Set_Rune_State(context,rune_states.moving)",
                            "ScriptLib.SetGroupVariableValue(context,'is_currect_checkpoint_success',0)\n"
                                    + "    LF_Set_Rune_State(context,rune_states.moving)")
                    .replace("ScriptLib.SetGroupVariableValue(context,\"is_success\",is_correct)",
                            "ScriptLib.SetGroupVariableValue(context,'is_success',is_correct)\n        return 0");
            // The event already carries the hit flower's config id.
            case "V3_0/HookLook" -> source.replace(
                    "ScriptLib.GetGadgetConfigId(context, { gadget_eid = context.target_entity_id })",
                    "evt.param1").replace("LF_Owner_is_Nearby(context)", "LF_Owner_is_Nearby(context,evt)");
            // These clocks run independently of the scene's single combat challenge.
            // Keep the native single-switch behavior, locked reminder and reward triggers.
            case "V3_1/Desert_HourGlass" -> DesertHourglasses.bind(source);
            case "V3_0/ContinuousTrampoline" -> source
                    .replace("context.owner_uid", "ScriptLib.GetSceneOwnerUid(context)")
                    .replace("ScriptLib.StartChallenge(context, challengeId, challengeId, {3, 99, defs.maxJumpTimes})",
                            "ScriptLib.StartSumeruTrampoline(context, defs.maxJumpTimes)")
                    .replace("ScriptLib.StopChallenge(context, challengeId, 0)",
                            "ScriptLib.StopSumeruTrampoline(context)")
                    .replace("local lastOne = false",
                            "ScriptLib.RecordTrampolineJump(context, curJumpTimes)\n    local lastOne = false");
            case "V3_0/TitanEnergy" ->
                    source.replace("context.owner_uid", "ScriptLib.GetSceneOwnerUid(context)");
            // Upgrade notifications are dispatched to all loaded consoles by SetChainLevel.
            case "V3_1/SetChainLevel" -> "local notifyGroupList = {}\n" + source;
            // Three groups copied 45001, the config ID of a different drum. Each
            // DrumSingle group has a single playable drum alongside any reward chest.
            case "V3_6/DrumSingle" -> """
                    for _, gadget in pairs(gadgets) do
                        if gadget.gadget_id == 70900431 then defs.drum = gadget.config_id end
                    end
                    """ + source.replace("context.uid", "ScriptLib.GetSceneOwnerUid(context)");
            // Branch states persist independently of the counter. Keep the counter across
            // a partial reload as well, except in the explicitly resettable quest variants.
            case "V3_0/DeathFieldPlay" -> source.replace(
                    "name = \"DeathPointNum\", value = 0, no_refresh = false",
                    "name = \"DeathPointNum\", value = 0, no_refresh = not DeathField.NoProtect");
            default -> source;
        };
    }

    public static void applyGadgetValues(EntityGadget entity) {
        entity.getMetaGadget().sumeruValues.forEach((key, value) -> {
            int hash = emu.grasscutter.utils.Utils.abilityHash(key);
            entity.getExtraGlobalValues().put(hash, AbilityScalarValueEntry.newBuilder()
                    .setKey(AbilityString.newBuilder().setHash(hash).setStr(key))
                    .setFloatValue(value).build());
        });
    }

    public static boolean hit(EntityGadget gadget, ElementType element) {
        if (gadget.getScene().getId() != 3 || gadget.getGroupId() < 133301000
                || gadget.getGroupId() >= 133319000) return false;
        if (gadget.getGadgetId() == 70330229) {
            if (element == ElementType.Grass && gadget.getState() == ScriptGadgetState.Default)
                gadget.updateState(ScriptGadgetState.GearStart);
            return true;
        }
        // These mechanisms advance via their own ability or worktop, never ordinary damage.
        return switch (gadget.getGadgetId()) {
            case 70310193, 70310194, 70310195 -> withering(gadget);
            case 70330283 -> gadget.getMetaGadget() != null && !gadget.getMetaGadget().sumeruValues.isEmpty();
            case 70290606 -> oasis(gadget.getGroupId());
            default -> false;
        };
    }

    public static boolean withering(EntityGadget gadget) {
        var meta = gadget.getMetaGadget();
        return meta != null && withering(meta.group);
    }

    public static boolean sequenced(SceneGroup group) {
        return group != null && group.triggers != null && group.id / 100000 == 1333
                && (withering(group) || group.triggers.containsKey("Chain_Level_Change")
                        || group.id == 133317049 || group.id == 133301508 || trampoline(group.id)
                        || group.triggers.containsKey("challenge_Success") || oasis(group.id));
    }

    public static boolean withering(SceneGroup group) {
        return group != null && group.triggers != null && group.triggers.containsKey("tri_DeathField_PointDie");
    }

    // SetGadgetState.lua accepts arbitrary client requests. The server owns console,
    // rune and core transitions. A single Withering branch can contribute only once.
    static boolean allowClientState(EntityGadget gadget, int state) {
        return switch (gadget.getGadgetId()) {
            case 70330283 -> gadget.getMetaGadget() == null || gadget.getMetaGadget().sumeruValues.isEmpty();
            case 70290606 -> !oasis(gadget.getGroupId());
            case 70310193, 70310194 -> !withering(gadget);
            case 70310195 -> !withering(gadget) || (state == 202 && gadget.getState() != 202);
            default -> true;
        };
    }

    public static boolean trampoline(int id) {
        return switch (id) {
            case 133301159, 133301488, 133302369, 133304451, 133315172, 133315173, 133315174 -> true;
            default -> false;
        };
    }

    public static boolean oasis(int id) {
        return id == 133313024 || id == 133313127 || id == 133313128;
    }

    public static void readGadgetValues(SceneGroup group) {
        if (group.id < 133307000 || group.id >= 133316000
                || !(group.getBindings().get("gadgets") instanceof LuaTable gadgets)) return;
        for (var key : gadgets.keys()) {
            var entry = gadgets.get(key);
            if (!entry.istable() || !(entry.get("server_global_value_config") instanceof LuaTable values))
                continue;
            var gadget = group.gadgets.get(entry.get("config_id").toint());
            if (gadget == null || (!oasis(group.id) && gadget.gadget_id != 70330283)) continue;
            var map = new HashMap<String, Float>();
            for (var field : values.keys()) {
                if (values.get(field).isnumber()) map.put(field.tojstring(), values.get(field).tofloat());
            }
            gadget.sumeruValues = Map.copyOf(map);
        }
    }
}
