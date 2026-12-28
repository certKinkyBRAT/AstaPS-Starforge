package emu.grasscutter.game.quest.content;

import static emu.grasscutter.game.quest.enums.QuestContent.QUEST_CONTENT_AVATAR_CAPTURE_ANIMAL;

import emu.grasscutter.data.excels.quest.QuestData;
import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.quest.*;
import emu.grasscutter.game.quest.enums.QuestState;

@QuestValueContent(QUEST_CONTENT_AVATAR_CAPTURE_ANIMAL)
public final class ContentCaptureAnimal extends BaseContent {
    public static int species(int step) {
        return switch (step) {
            case 7618903 -> 28021403;
            case 7619003 -> 28010223;
            case 7619109 -> 28022205;
            default -> 0;
        };
    }

    public static boolean matches(QuestData data, int avatar, int animal) {
        if (data == null || data.getMainId() != data.getSubId() / 100
                || avatar != 10000130 || animal == 0 || animal != species(data.getSubId())
                || data.getFinishCond().size() != 1) return false;
        var cond = data.getFinishCond().getFirst();
        return cond.getType() == QUEST_CONTENT_AVATAR_CAPTURE_ANIMAL
                && (avatar + ";" + animal).equals(cond.getParamStr());
    }

    public static boolean report(Player player, int avatar, EntityMonster animal) {
        var scene = player.getScene();
        if (!QuestManager.isQuestingActive() || scene == null || scene.getId() != 3
                || scene.getWorld().getHost() != player || scene.getWorld().isMultiplayer()
                || scene.getEntityById(animal.getId()) != animal || !animal.isAlive()) return false;
        for (int id : new int[] {7618903, 7619003, 7619109}) {
            var quest = player.getQuestManager().getQuestById(id);
            if (quest == null || quest.getState() != QuestState.QUEST_STATE_UNFINISHED
                    || quest.getMainQuest().isFinished()
                    || !matches(quest.getQuestData(), avatar, animal.getEntityTypeId())) continue;
            var guide = quest.getQuestData().getGuide();
            var pos = ContentLeaveSceneRange.parseGuidePoint(guide);
            if (pos == null || guide.getGuideScene() != 3 || pos.computeDistance(animal.getPosition()) > 30
                    || pos.computeDistance(player.getPosition()) > 35) return false;
            player.getQuestManager().queueEvent(QUEST_CONTENT_AVATAR_CAPTURE_ANIMAL, avatar, animal.getEntityTypeId());
            return true;
        }
        return false;
    }

    @Override
    public boolean execute(GameQuest quest, QuestData.QuestContentCondition condition, String key, int... params) {
        return params.length == 2 && matches(quest.getQuestData(), params[0], params[1]);
    }
}
