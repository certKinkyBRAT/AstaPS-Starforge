package emu.grasscutter.game.quest.exec;

import emu.grasscutter.data.GameData;
import emu.grasscutter.data.common.PointData;
import emu.grasscutter.data.excels.quest.QuestData;
import emu.grasscutter.game.managers.StatueTalkQuests;
import emu.grasscutter.game.quest.*;
import emu.grasscutter.game.quest.enums.QuestExec;
import emu.grasscutter.game.quest.handlers.QuestExecHandler;

@QuestValueExec(QuestExec.QUEST_EXEC_UNLOCK_POINT)
public class ExecUnlockPoint extends QuestExecHandler {
    @Override
    public boolean execute(
            GameQuest quest, QuestData.QuestExecParam condition, String... paramStr) {
        if (paramStr == null || paramStr.length < 2) return false;
        int sceneId;
        try {
            sceneId = Integer.parseInt(paramStr[0]);
        } catch (NumberFormatException invalid) {
            return false;
        }
        var points = QuestPointUnlocks.pointIds(paramStr[1]);
        boolean changed = false;
        for (int pointId : points) {
            if (LiyueActFourEntrySupport.isEntryAction(quest, sceneId, pointId)) {
                changed |= LiyueActFourEntrySupport.enable(quest);
            } else if (LiyueGoldenHouseEntrySupport.isEntryAction(quest, sceneId, pointId)) {
                changed |= LiyueGoldenHouseEntrySupport.enable(quest);
            } else if (LiyueCloudDungeonEntryRecovery.isEntryAction(quest, sceneId, pointId)) {
                changed |= LiyueCloudDungeonEntryRecovery.enable(quest);
            } else {
                var entry = GameData.getScenePointEntryById(sceneId, pointId);
                if (entry != null) changed |= quest.getOwner().getProgressManager()
                        .unlockTransPoint(sceneId, pointId, isStatuePoint(entry.getPointData()));
            }
        }
        return changed;
    }

    static boolean isStatuePoint(PointData pointData) {
        return StatueTalkQuests.isStatuePoint(pointData);
    }
}
