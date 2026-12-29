package emu.grasscutter.game.world;

import static emu.grasscutter.game.quest.enums.QuestState.*;

import emu.grasscutter.game.entity.EntityGadget;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.quest.QuestManager;
import emu.grasscutter.game.quest.enums.*;

/** Hidden quest 77161. The exported groups lack the operators that report the three site visits. */
final class SnezhnayaQuestSites {
    private SnezhnayaQuestSites() {}

    // QuestExcel order, then the matching BinOutput talk or group Lua callback.
    private record Visit(int step, int site, int talk, String next) {}
    private static final Visit[] VISITS = {
        new Visit(7716105, 1, 7716101, "Visit the lower platform at 8626, 251, 6569."),
        new Visit(7716107, 2, 7716104, "Visit the third site at 8599, 242, 6488."),
        new Visit(7716109, 3, 7716107, "Return to the ice cubes at 8646, 301, 6465."),
        new Visit(7716101, 1, 0, "Check the lower platform at 8626, 251, 6569."),
        new Visit(7716102, 2, 0, "Check the third site at 8599, 242, 6488."),
        new Visit(7716103, 3, 0, "Return to the ice cubes at 8646, 301, 6465."),
        new Visit(7716106, 1, 7716103, "Return to the lower platform at 8626, 251, 6569."),
        new Visit(7716108, 2, 7716106, "Collect the chest and return to 8599, 242, 6488."),
        new Visit(7716110, 3, 7716108, "All three sites checked.")
    };

    static int site(EntityGadget g) {
        return switch (g.getGroupId()) {
            case 133712068 -> g.getConfigId() == 68029 && g.getGadgetId() == 70710787 ? 1 : 0;
            case 133712069 -> g.getConfigId() == 69044 && g.getGadgetId() == 70710787 ? 2 : 0;
            case 133709158 -> g.getConfigId() == 158002 && g.getGadgetId() == 70710135 ? 3 : 0;
            default -> 0;
        };
    }

    // 7716108 writes global 7716102 and notifies group 133712069. Parent-only
    // saves and players who already completed that step must still get the chest.
    static boolean earned(Player p) {
        if (p == null || p.getQuestManager() == null) return false;
        if (p.getQuestGlobalVariables().getOrDefault(7716102, 0) == 1) return true;
        var parent = p.getQuestManager().getMainQuestById(77161);
        if (parent == null) return false;
        var local = parent.getChildQuestById(7716108);
        return parent.isFinished() || parent.getState() == ParentQuestState.PARENT_QUEST_STATE_FINISHED
                || local != null && local.getState() == QUEST_STATE_FINISHED;
    }

    static boolean visit(Player p, int site) {
        var manager = p.getQuestManager();
        if (site == 0 || manager == null || !QuestManager.isQuestingActive()
                || p.getScene().getWorld().isMultiplayer()) return false;
        if (site == 1) manager.startMainQuestIfUnlinked(77161);
        var parent = manager.getMainQuestById(77161);
        if (parent == null) {
            p.dropMessage("Start at the ice cubes at 8646, 301, 6465.");
            return false;
        }
        if (parent.isFinished() || parent.getState() == ParentQuestState.PARENT_QUEST_STATE_FINISHED)
            return false;
        for (int i = 0; i < VISITS.length; i++) {
            var visit = VISITS[i];
            var step = parent.getChildQuestById(visit.step);
            if (step == null) return false;
            if (step.getState() == QUEST_STATE_FINISHED) continue;
            if (site != visit.site) {
                p.dropMessage(i == 0 ? "Start at the ice cubes at 8646, 301, 6465." : VISITS[i - 1].next);
                return false;
            }
            // The second sequence has a placeholder prerequisite (quest 0).
            if (visit.step == 7716106 && step.getState() == QUEST_STATE_UNSTARTED)
                manager.addQuest(visit.step);
            if (step.getState() != QUEST_STATE_UNFINISHED) return false;
            if (visit.talk != 0) {
                manager.queueEvent(QuestContent.QUEST_CONTENT_COMPLETE_TALK, visit.talk);
            } else {
                String signal = "q" + visit.step;
                if (p.getPlayerProgress().getCurrentProgress(signal) < 1) {
                    p.getPlayerProgress().addToCurrentProgress(signal, 1);
                    p.save();
                }
                manager.queueEvent(QuestContent.QUEST_CONTENT_LUA_NOTIFY, signal, 0);
            }
            p.dropMessage(visit.next);
            return true;
        }
        return false;
    }
}
