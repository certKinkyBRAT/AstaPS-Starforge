package emu.grasscutter.game.quest;

import emu.grasscutter.data.GameData;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.quest.content.ContentLeaveSceneRange;
import emu.grasscutter.game.quest.enums.*;
import java.util.*;

/** Missing links in the 7.3 QuestExcel export. Keep the normal quest dispatcher and rewards. */
public final class NodKraiQuests {
    private NodKraiQuests() {}

    // Only change a matching single FINISHED gate. Zero means that the export lost the link.
    // Some controller steps wait for a later child, so that child must start alongside them.
    private record Link(int step, int exported, int previous) {}

    private static final Map<Integer, Link> LINKS = new LinkedHashMap<>();
    static {
        for (var link : List.of(
                new Link(600009, 0, 600007),
                new Link(600141, 600128, 600124),
                new Link(600210, 0, 600244),
                new Link(600304, 600302, 600303),
                new Link(600308, 0, 600305),
                new Link(600407, 600414, 600406),
                new Link(600410, 0, 600409),
                new Link(600907, 600917, 600920),
                new Link(601113, 601112, 601111),
                new Link(601210, 0, 601204),
                new Link(601505, 0, 601514),
                new Link(601520, 601521, 601518),
                new Link(601631, 0, 601630),
                // Talk 601720 requires the spaceship step. The costume controllers
                // and the actor that presents the dialogue must be active together.
                new Link(601708, 601715, 601713),
                new Link(601715, 601714, 601713),
                new Link(601831, 601830, 601802),
                new Link(601832, 601831, 601802),
                new Link(601803, 601832, 601802),
                new Link(601811, 601850, 601810),
                new Link(602022, 0, 602016),
                new Link(602023, 602022, 602016),
                new Link(602024, 602023, 602016),
                new Link(602203, 0, 602202),
                new Link(602507, 0, 602505),
                new Link(602632, 602637, 602630),
                new Link(602637, 0, 602630),
                // Two of the five plaza conversations unlock the rest prompt (603526).
                new Link(603504, 603526, 603503),
                new Link(603508, 0, 603526),
                new Link(1601034, 1601016, 1601004),
                new Link(7600343, 7600320, 7600317),
                new Link(7600344, 7600343, 7600317),
                new Link(7600345, 7600344, 7600317),
                new Link(7600314, 7600345, 7600320),
                new Link(7605906, 7605904, 7605901),
                new Link(7609505, 7609506, 7609503),
                new Link(7610041, 7610051, 7610030),
                new Link(7610044, 7610052, 7610010),
                new Link(7612704, 0, 7612702),
                new Link(7612707, 0, 7612736),
                new Link(7612708, 0, 7612707),
                new Link(7612718, 0, 7612715),
                new Link(7612726, 0, 7612724),
                new Link(7614302, 0, 7614312))) {
            LINKS.put(link.step, link);
        }
    }

    public static int predecessor(int step, int previous) {
        var link = LINKS.get(step);
        return link != null && link.exported == previous ? link.previous : 0;
    }

    static void resume(QuestManager manager) {
        if (!QuestManager.isQuestingActive()) return;
        offerChapters(manager);
        offerWaypoints(manager);
        for (var link : LINKS.values()) {
            var parent = manager.getMainQuestById(link.step / 100);
            if (parent == null || parent.isFinished()
                    || parent.getState() == ParentQuestState.PARENT_QUEST_STATE_FINISHED) continue;
            var before = parent.getChildQuestById(link.previous);
            var next = parent.getChildQuestById(link.step);
            if (before == null || before.getState() != QuestState.QUEST_STATE_FINISHED
                    || next == null || next.getState() != QuestState.QUEST_STATE_UNSTARTED) continue;
            var data = GameData.getQuestDataMap().get(link.step);
            if (data == null || data.getAcceptCond().size() != 1) continue;
            var gate = data.getAcceptCond().getFirst();
            if (gate.getType() == QuestCond.QUEST_COND_STATE_EQUAL
                    && Arrays.equals(gate.getParam(), new int[] {link.previous, 3})) {
                manager.addQuest(data);
            }
        }
    }

    static void offerWaypoints(QuestManager manager) {
        var points = manager.getPlayer().getUnlockedScenePoints().get(102);
        if (points == null || !points.contains(6)) return;
        manager.startMainQuestIfUnlinked(76070);
        var controller = manager.getQuestById(7607002);
        var first = manager.getQuestById(7607004);
        if (controller != null && controller.getState() == QuestState.QUEST_STATE_UNFINISHED
                && !controller.getMainQuest().isFinished() && first != null
                && first.getState() == QuestState.QUEST_STATE_UNSTARTED) {
            manager.queueEvent(QuestCond.QUEST_COND_STATE_EQUAL, 7607002, QuestState.QUEST_STATE_UNFINISHED.getValue());
        }
    }

    // MainQuestFmtQuestRelate and ChapterFmtQuestRelate. The other transitions already have
    // suggestTrackMainQuestList. Do not substitute a single prerequisite for a multi-parent gate.
    static List<Integer> eligibleChapters(QuestManager manager) {
        List<Integer> ids = new ArrayList<>();
        int level = manager.getPlayer().getLevel();
        if (level >= 28) {
            if (manager.finishedStory(8018)) ids.add(6004);
            if (manager.finishedStory(6004)) ids.add(6005);
            if (manager.finishedStory(6006) && manager.finishedStory(602)) ids.add(6000);
            if (manager.finishedStory(6011)) ids.add(6012);
            if (manager.finishedStory(6020)) ids.add(6025);
            if (manager.finishedStory(6028)) ids.add(6003);
            if (manager.finishedStory(6017)) ids.add(3034);
        }
        if (level >= 40) {
            if (manager.finishedStory(6028)) ids.add(16000);
            if (manager.finishedStory(16000)) ids.add(16001);
            if (manager.finishedStory(16001)) ids.add(16002);
            if (manager.finishedStory(16002)) ids.add(16003);
            if (manager.finishedStory(16003)) ids.add(16004);
            if (manager.finishedStory(6017)) ids.add(16009);
            if (manager.finishedStory(6020) && manager.finishedStory(75177)) ids.add(16018);
        }

        // These hidden parents own Aino and the matching Traveler costume. Only
        // attach them to live story steps. Existing paid or completed saves stay closed.
        var workshop = manager.getQuestById(600021);
        if (workshop != null && !manager.finishedStory(6000)
                && workshop.getState() == QuestState.QUEST_STATE_FINISHED) ids.add(6029);
        var ship = manager.getQuestById(601708);
        if (ship != null && !manager.finishedStory(6017)
                && ship.getState() == QuestState.QUEST_STATE_UNFINISHED
                && manager.getMainQuestById(6031) == null && manager.getMainQuestById(6032) == null) {
            switch (manager.getPlayer().getMainCharacterId()) {
                case 10000005 -> ids.add(6031);
                case 10000007 -> ids.add(6032);
            }
        }

        // Investigate the Tower waits for global 7609901, set by the tower finale.
        var tower = manager.getQuestById(7609306);
        if (tower != null && tower.getState() == QuestState.QUEST_STATE_UNFINISHED
                && !manager.finishedStory(76093)) ids.add(76099);
        if (manager.finishedStory(76093) && manager.finishedStory(76099)) ids.add(76100);
        if (manager.finishedStory(76100)) ids.add(76101);
        if (manager.finishedStory(76132)) ids.add(76127);
        if (manager.finishedStory(76127)) ids.add(76133);
        if (manager.finishedStory(76133)) ids.add(76062);
        if (manager.finishedStory(76062)) ids.add(76131);
        if (manager.finishedStory(76131)) ids.add(76143);
        var retrieval = manager.getQuestById(7600008);
        if (retrieval != null && retrieval.getState() == QuestState.QUEST_STATE_UNFINISHED
                && !manager.finishedStory(76000)) ids.add(76109);
        if (manager.finishedStory(76000)) ids.add(76058);
        if (manager.finishedStory(76005) && manager.finishedStory(76009)
                && manager.finishedStory(76010) && manager.finishedStory(76014)) ids.add(76011);
        if (manager.finishedStory(76042) && manager.finishedStory(76043)
                && manager.finishedStory(76044) && manager.finishedStory(76114)) ids.add(76115);
        if (manager.finishedStory(76675)) ids.add(76677);
        return ids;
    }

    // When a hidden opening has no location, use its first guided objective. Leave
    // actual talk, plot, timer and reward checks to the corresponding handlers.
    private static final int[] WORLD_ENTRIES = {
        7600002, 7600355, 7600402, 7600501, 7600903, 7601001, 7601402, 7601802, 7609003, 7609301,
        7609804, 7611003,
        7613205, 7616001, 7616101, 7616201, 7618902, 7619002, 7619102, 7620201, 7620308, 7620406, 7620508,
        7665001, 7665111, 7665210, 7667104, 7667301
    };

    static boolean nearby(QuestManager manager, int guideId) {
        var player = manager.getPlayer();
        var scene = player.getScene();
        if (!QuestManager.isQuestingActive() || scene == null || scene.getId() != 3
                || scene.getWorld().getHost() != player || scene.getWorld().isMultiplayer()
                || player.getSceneLoadState() != Player.SceneLoadState.LOADED) return false;
        var data = GameData.getQuestDataMap().get(guideId);
        if (data == null || data.getMainId() != guideId / 100 || data.getGuide() == null
                || data.getGuide().getGuideScene() != 3) return false;
        var pos = ContentLeaveSceneRange.parseGuidePoint(data.getGuide());
        return pos != null && player.getPosition().computeDistance(pos) <= 30;
    }

    static int entry(QuestManager manager, int guideId) {
        int parent = guideId / 100;
        return switch (parent) {
            case 76003, 76090, 76110, 76189, 76190, 76191 -> parent;
            case 76000, 76004, 76005, 76009, 76010, 76014, 76018, 76093, 76098 ->
                    manager.finishedStory(76102) ? parent : 76102;
            case 76132 -> manager.getPlayer().getUnlockedScenePoints(3).contains(1752) ? parent : 0;
            case 76160, 76161, 76162 -> manager.finishedStory(76100) ? parent : 0;
            case 76202 -> manager.finishedStory(76673) ? parent : 0;
            case 76203, 76204, 76205 -> manager.finishedStory(parent + 12) ? parent : 0;
            case 76650, 76651, 76652, 76671 -> manager.finishedStory(6000) ? parent : 0;
            case 76673 -> !manager.finishedStory(6000) ? 0 : manager.finishedStory(76137) ? parent : 76137;
            default -> 0;
        };
    }

    static void checkEntries(QuestManager manager) {
        for (int guide : WORLD_ENTRIES) {
            if (!QuestManager.canResumeUnlinkedParent(manager.getMainQuestById(guide / 100))
                    || !nearby(manager, guide)) continue;
            int id = entry(manager, guide);
            if (id == 0 || !manager.canStartMainQuestIfUnlinked(id)) continue;
            QuestManager.eventExecutor.execute(() -> {
                if (nearby(manager, guide) && entry(manager, guide) == id)
                    manager.startMainQuestIfUnlinked(id);
            });
        }
    }

    static int reportedTalk(GameQuest quest) {
        var parent = quest.getMainQuest();
        if (parent == null || parent.isFinished() || quest.getState() != QuestState.QUEST_STATE_UNFINISHED
                || parent.getTalks() == null) return 0;
        int previous = switch (quest.getSubQuestId()) {
            case 600303 -> 600301;
            case 7609930 -> 7609910;
            default -> 0;
        };
        if (previous == 0) return 0;
        var before = parent.getChildQuestById(previous);
        if (before == null || before.getState() != QuestState.QUEST_STATE_FINISHED) return 0;
        for (var cond : quest.getQuestData().getFinishCond()) {
            if (cond.getType() != QuestContent.QUEST_CONTENT_COMPLETE_TALK
                    || cond.getParam() == null || cond.getParam().length == 0) continue;
            int talk = cond.getParam()[0];
            if ((previous == 600301 ? talk == 600306 : talk == 7609910 || talk == 7609908)
                    && parent.getTalks().containsKey(talk)) return talk;
        }
        return 0;
    }

    static void offerChapters(QuestManager manager) {
        if (QuestManager.isQuestingActive())
            eligibleChapters(manager).forEach(manager::startMainQuestIfUnlinked);
    }
}
