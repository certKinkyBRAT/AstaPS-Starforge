package emu.grasscutter.game.quest;

import static emu.grasscutter.game.quest.enums.QuestState.*;

import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.quest.QuestData;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.quest.enums.*;
import emu.grasscutter.game.world.Position;
import java.util.Arrays;
import java.util.List;

/** Missing 7.3 links only. A real prerequisite in a newer resource pack always wins. */
public final class NatlanQuests {
    private NatlanQuests() {}

    // MainQuestFmtQuestRelate and ChapterFmtQuestRelate (Mavuika). Ordinary links within
    // acts are already handled by GameMainQuest. The first tribal acts use reputation gates.
    record Gate(int parent, int rank, int... requires) {
        boolean earned(QuestManager manager) {
            return manager.getPlayer().getLevel() >= rank
                    && Arrays.stream(requires).allMatch(manager::finishedStory);
        }
    }

    static final List<Gate> GATES = List.of(
            new Gate(5000, 28, 8021),
            new Gate(8016, 28, 5029),
            new Gate(5032, 28, 5029),
            new Gate(15001, 28, 15000),
            new Gate(15002, 28, 15001, 5007),
            new Gate(15006, 28, 15005),
            new Gate(15007, 28, 15006, 5006),
            new Gate(15017, 28, 15012),
            new Gate(15013, 28, 15017, 5014),
            new Gate(15020, 28, 15019),
            new Gate(15021, 28, 15020, 5014),
            new Gate(15025, 28, 15024),
            new Gate(15026, 28, 15025, 5029),
            new Gate(15033, 28, 15018, 5001, 5002),
            new Gate(15030, 28, 15033, 5029),
            // World quest continuations without a suggestTrackMainQuestList link.
            new Gate(75004, 0, 75001),
            new Gate(75011, 0, 75006),
            new Gate(75019, 0, 75011, 75004, 75016),
            new Gate(75002, 0, 75019),
            new Gate(75008, 0, 75002),
            new Gate(75014, 0, 75079),
            new Gate(75086, 0, 75014),
            new Gate(75087, 0, 75086),
            new Gate(75070, 0, 75064),
            new Gate(75071, 0, 75070),
            new Gate(75247, 0, 75246),
            new Gate(75650, 0, 5001));

    // These are hidden listeners, not visible commissions. The player must still trigger
    // the actual conversation, plot, gadget or Lua event in the world.
    static final int[] COMPANION_FOLLOWUPS = {
        75001, 75006, 75009, 75010, 75015, 75016, 75017, 75018, 75022, 75024, 75025,
        75028, 75029, 75030, 75032, 75034, 75035, 75036, 75048, 75079, 75094, 75104,
        75107, 75178, 75179, 75233, 75252
    };

    static void offer(QuestManager manager) {
        if (!QuestManager.isQuestingActive()) return;
        for (var gate : GATES) {
            if (gate.earned(manager)) manager.startMainQuestIfUnlinked(gate.parent());
        }
        if (manager.finishedStory(75000)) {
            for (int parent : COMPANION_FOLLOWUPS) {
                if (!QuestManager.canResumeUnlinkedParent(manager.getMainQuestById(parent))) continue;
                var opening = QuestManager.openingStep(parent);
                if (opening != null && opening.isHidden())
                    manager.startMainQuestIfUnlinked(parent);
            }
            if (manager.finishedStory(75016)) manager.startMainQuestIfUnlinked(75023);
        }
    }

    // Surface path between the two "Go deeper into Natlan" markers, and the quest cave.
    private static final Position ENTRANCE = new Position(-1409.003f, 134.388f, 7397.680f);
    private static final Position CAVE = new Position(-1323.463f, -6.230f, 7516.612f);

    static void checkEntrance(Player player) {
        if (!QuestManager.isQuestingActive() || player.getSceneId() != 3
                || player.getSceneLoadState() != Player.SceneLoadState.LOADED
                || player.getWorld().getHost() != player || player.getWorld().isMultiplayer()
                || (player.getPosition().computeDistance(ENTRANCE) > 60
                        && player.getPosition().computeDistance(CAVE) > 45)) return;
        var manager = player.getQuestManager();
        if (manager.canStartMainQuestIfUnlinked(75000))
            QuestManager.eventExecutor.execute(() -> manager.startMainQuestIfUnlinked(75000));
    }

    // Each mapped pair is consecutive in QuestExcel, BinOutput and the quest share config.
    // Do not infer dependencies for discarded tails or parallel chapter controllers.
    static int predecessor(int id) {
        return switch (id) {
            case 500210 -> 500209;
            case 500310 -> 500308;
            case 500406 -> 500404;
            case 500505 -> 500502;
            case 500510 -> 500508;
            case 500602 -> 500601;
            case 501402 -> 501401;
            case 502902 -> 502901;
            case 503320 -> 503304;
            case 1500305 -> 1500319;
            case 1500807 -> 1500806;
            case 1502518 -> 1502517;
            case 1502710 -> 1502706;
            case 1502707 -> 1502710;
            default -> 0;
        };
    }

    public static void repairGate(QuestData row) {
        int id = row.getSubId();
        if (row.getMainId() != id / 100 || row.getAcceptCond().size() != 1) return;
        var gate = row.getAcceptCond().getFirst();
        if (gate.getType() != QuestCond.QUEST_COND_STATE_EQUAL) return;
        int before = predecessor(id);
        if (before != 0 && Arrays.equals(gate.getParam(), new int[] {0, 3})) {
            gate.setParam(new int[] {before, 3});
        } else if (id == 7500001 && Arrays.equals(gate.getParam(), new int[] {7500012, 3})) {
            // The hidden controller itself waits for plot 7500001 to finish.
            gate.setParam(new int[] {7500012, QUEST_STATE_UNFINISHED.getValue()});
        }
    }
}
