package emu.grasscutter.game.quest;

import emu.grasscutter.game.quest.WitchHomeworkEncounters.Objective;
import emu.grasscutter.game.quest.WitchHomeworkEncounters.Round;
import emu.grasscutter.game.world.Position;
import emu.grasscutter.utils.FileUtils;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.Set;

/**
 * Solo substitutes for absent 7.3 scene callbacks. Guide coordinates and signals are from
 * BinOutput/Quest. Enemy compositions are approximations where the export lacks a roster.
 */
final class SnezhnayaEncounters {
    private SnezhnayaEncounters() {}

    private static final int RONOVA = 29160101;
    private static final int FURIOSA = 25133802;
    private static final int RAIDER = 25131401, MARKSMAN = 25131601, BASHER = 25131201;
    private static final int REFLECTION = 20090101;
    private static final int GANG_LOBBER = 25131008, GANG_BASHER = 25131309, GANG_RAIDER = 25131507;
    private static final int TRAIN = 51327;
    private static final Set<Integer> INTERACTIONS = Set.of(
            701104, 701114, 701116, 701118, 701122, 701224, 701230, 701255, 701245, 701244);

    static boolean isInteraction(int step) {
        return INTERACTIONS.contains(step);
    }

    static final List<Objective> OBJECTIVES = List.of(
            // Without the construction scripts, require a local interaction at the marker.
            at(701104, 3, 7191.207f, 209.571f, 8575.136f, 133700006, "Q70110401"),
            at(701114, 3, 7510.101f, 207.910f, 8305.221f, 133704017, "Q70111401"),
            at(701116, 3, 7530.195f, 204.210f, 8326.852f, 133704017, "Q70111601"),
            at(701118, 3, 7567.11f, 215.961f, 8359.606f, 133700021, "Q70111801"),
            at(701122, 3, 7603.89f, 236.113f, 8269.463f, 133700014, "Q700113"),
            at(701213, TRAIN, 508.159f, -783.904f, 618.203f, 0, "Q70121301", RAIDER, BASHER),
            at(701224, TRAIN, 509.839f, -781.772f, 598.776f, 0, "Q70122401"),
            at(701230, TRAIN, 537.776f, -783.899f, 351.357f, 0, "Q70123001"),
            at(701231, TRAIN, 545.796f, -786.910f, 310.897f, 0, "Q70123101", RAIDER, MARKSMAN),
            at(701255, TRAIN, 518.262f, -799.831f, -73.580f, 0, "Q70125501"),
            at(701245, TRAIN, 466.199f, -780.050f, -389.169f, 0, "Q70124501"),
            at(701237, TRAIN, 465.959f, -784.108f, -408.659f, 0, "Q70123701", BASHER, MARKSMAN),
            at(701244, TRAIN, 498.956f, -832.449f, -869.164f, 0, "Q70124401"),
            at(701239, TRAIN, 501.259f, -833.568f, -906.366f, 0, "Q70123901", REFLECTION, RAIDER),
            at(701228, TRAIN, 489.284f, -830.666f, -1012.327f, 0, "Q70122801", BASHER, REFLECTION),
            at(701311, 3, 8724.646f, 131.680f, 6499.260f, 133709368, "Q70131101", REFLECTION),
            at(701713, 20373, 411.930f, 190.410f, 926.273f, 0, "Q701713", REFLECTION),
            at(702005, 20366, 379.765f, 203.512f, 578.085f, 0, "702005", RONOVA),
            at(702010, 20366, 379.765f, 203.512f, 578.085f, 0, "702010", RONOVA),
            // Looming Shadows I–VI have no fight marker. Use each scene's born_point_list,
            // which has valid floor coordinates even where born_pos is zero or malformed.
            at(7765804, 51334, 385.476f, 502.064f, 342.846f, 0, "7765804", RAIDER, MARKSMAN),
            at(7765906, 51341, 387.738f, 506.284f, 371.637f, 0, "7765906", BASHER, RAIDER),
            at(7766006, 51342, 362.197f, 499.702f, 339.685f, 0, "7766006", BASHER, MARKSMAN),
            at(7766106, 51343, 414.348f, 499.603f, 312.066f, 0, "7766106", RAIDER, REFLECTION),
            at(7766206, 51344, 404.292f, 506.234f, 355.647f, 0, "7766206", BASHER, REFLECTION),
            at(7766306, 51345, 365.808f, 506.227f, 352.822f, 0, "7766306", BASHER, MARKSMAN, REFLECTION),
            at(7710229, 3, 8836.877f, 75.241f, 8461.724f, 133707072, "Q7710229", FURIOSA),
            at(7711505, 3, 9231.953f, 175f, 7886.075f, 133707029, "Q7711505", RAIDER, BASHER),
            at(7765004, 3, 7771.853f, 202.363f, 8064.778f, 133705100, "7765004",
                    GANG_LOBBER, GANG_BASHER, GANG_RAIDER),
            at(7765012, 3, 7848.952f, 158.998f, 8097.777f, 133705119, "7765012",
                    GANG_RAIDER, GANG_BASHER),
            at(7710139, 3, 10300.440f, 463.743f, 5507.464f, 133726051, "Q7710139",
                    REFLECTION, REFLECTION));

    private static Objective at(int step, int scene, float x, float y, float z, int group,
            String signal, Integer... monsters) {
        return new Objective(step, scene, new Position(x, y, z), monsters.length == 0 ? 20 : 40,
                group == 0 ? List.of() : List.of(group), List.of(new Round(signal, List.of(monsters))));
    }

    static boolean hasScript(Objective objective) {
        int scene = objective.sceneId();
        if (scene != 3) return Files.isRegularFile(FileUtils.getResourcePath(
                "Scripts/Scene/%d/scene%d_block%d.lua".formatted(scene, scene, scene)));
        for (int group : objective.nativeGroups()) {
            var file = FileUtils.getResourcePath("Scripts/Scene/3/scene3_group%d.lua".formatted(group));
            if (!Files.isRegularFile(file)) continue;
            try {
                // Several groups are auto-generated gadget lists with no triggers.
                var script = Files.readString(file);
                if (!script.startsWith("-- Auto-generated spawn data")
                        || script.contains("monster_id") || script.contains("AddQuestProgress")) return true;
            } catch (IOException e) {
                return true;
            }
        }
        return false;
    }
}
