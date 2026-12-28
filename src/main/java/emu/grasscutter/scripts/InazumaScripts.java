package emu.grasscutter.scripts;

import emu.grasscutter.game.world.SceneGroupInstance;
import emu.grasscutter.scripts.data.SceneGroup;
import javax.script.*;
import org.luaj.vm2.LuaTable;

/** The 7.3 pack has empty common modules and exports some routes as flow suites only. */
public final class InazumaScripts {
    private InazumaScripts() {}

    public static boolean region(int id) {
        return id >= 133200000 && id < 133300000;
    }

    static String prepare(String path, String source) {
        if (!path.contains("scene3_group1332")) return source;
        String kind = null;
        for (var name : new String[]{"LightResonanceStone", "LightSquare", "ChargingPort",
                "MagneticGear", "TeleportHighway", "TemariChallenge", "TsurumiBirdFather"}) {
            if (source.contains("/" + name + "\"") || source.contains("/" + name + "_V2\"")) {
                kind = name;
                break;
            }
        }
        if (kind == null && source.contains("gadget_id = 70350292")) kind = "Seelie";
        if (kind == null && source.contains("monster_id = 28020801") && source.contains("suite_disk"))
            kind = "Tanuki";
        if (kind == null && path.endsWith("_group133210350.lua")) kind = "Barrier";
        if (kind == null) return source;
        // V2 also reads defs at require time. Keep the binding private to this group.
        if (kind.equals("LightSquare")) source = source.replaceFirst("(?m)^local defs\\s*=", "defs =");
        return source + "\niz_kind = '" + kind + "'\niz_defs = defs or {}\n";
    }

    public static void install(SceneGroup group) throws ScriptException {
        var bindings = group.getBindings();
        if (!region(group.id) || !bindings.containsKey("iz_kind")) return;
        group.inazuma = bindings.get("iz_kind").toString();
        if (bindings.containsKey("suite_disk") && !bindings.containsKey("suites")) {
            ScriptLoader.evalSource("InazumaRoutes", """
                    FlowSuiteOperatePolicy = { DEFAULT = 0, COMPLETE = 1 }
                    suites = {}
                    for i, disk in ipairs(suite_disk) do
                        local ids, enemies = {}, {}
                        for _, v in ipairs(disk.gadgets or {}) do table.insert(ids,v.config_id) end
                        for _, v in ipairs(disk.monsters or {}) do table.insert(enemies,v.config_id) end
                        suites[i] = {gadgets=ids, monsters=enemies, triggers=disk.triggers or {},
                            regions=disk.regions or {}, npcs=disk.npcs or {}}
                    end
                    variables = suite_disk[1].variables or variables or {}
                    """, bindings);
        }
    }

    public static LuaTable defs(SceneGroup group) {
        return (LuaTable) group.getBindings().get("iz_defs");
    }

    public static boolean flow(SceneGroupInstance instance) {
        if (instance == null || instance.getLuaGroup() == null) return false;
        var group = instance.getLuaGroup();
        return group.inazuma != null && group.getBindings().containsKey("suite_disk");
    }

    // SetFlowSuite records the checkpoint. AddExtraFlowSuite adds its objects. A Seelie
    // creates its own reward before saving, so never reset dead entities or replay its loot.
    public static int checkpoint(SceneGroupInstance instance, int index) {
        if (instance.getLuaGroup().getSuiteByIndex(index) == null) return -1;
        instance.setActiveSuiteId(index);
        instance.save();
        return 0;
    }
}
