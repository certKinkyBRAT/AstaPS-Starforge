package emu.grasscutter.game.quest;

import static emu.grasscutter.game.quest.enums.QuestContent.*;
import static emu.grasscutter.game.quest.enums.QuestState.*;

import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.quest.QuestData;
import emu.grasscutter.game.quest.enums.ParentQuestState;
import emu.grasscutter.game.quest.enums.QuestCond;
import emu.grasscutter.game.world.Position;
import java.util.*;

/** Reviewed missing links in the 7.3 Sumeru export. Never infer a route from numeric ID order. */
public final class SumeruStory {
    private SumeruStory() {}

    // MainQuestFmtQuestRelate entries without a suggested predecessor handoff.
    // Only open the first objective. The hidden world quest entries still require
    // their own NPC, timer, waypoint, chest or plot event.
    record Entry(int parent, int rank, int... required) {
        boolean eligible(QuestManager manager) {
            if (manager.getPlayer().getLevel() < rank) return false;
            for (int id : required) if (!manager.finishedStory(id)) return false;
            return true;
        }
    }

    private static final List<Entry> ENTRIES = List.of(
            new Entry(3000, 35, 8007, 2021),
            new Entry(3016, 35, 3013),
            new Entry(3024, 35, 3021),
            new Entry(3029, 40, 3026, 12039),
            new Entry(8009, 35, 3026),
            new Entry(73013, 0, 73025), new Entry(73019, 0, 73020),
            new Entry(73021, 0, 73020), new Entry(73022, 0, 73020),
            new Entry(73049, 0, 309), new Entry(73098, 0, 73025),
            new Entry(73090, 0, 73098), new Entry(73091, 0, 73098),
            new Entry(73092, 0, 73098), new Entry(73093, 0, 73098),
            new Entry(73094, 0, 73098), new Entry(73095, 0, 73098),
            new Entry(73096, 0, 73098), new Entry(73097, 0, 73098),
            new Entry(73234, 0, 73098),
            new Entry(73099, 0, 73090, 73091, 73092, 73093, 73094, 73095, 73096, 73097, 73234),
            new Entry(73052, 0, 309), new Entry(73053, 0, 73052),
            new Entry(73084, 0, 309), new Entry(73083, 0, 73055),
            new Entry(73110, 0, 73083), new Entry(73105, 0, 72813, 3013),
            new Entry(73109, 0, 3013), new Entry(73185, 0, 3013),
            new Entry(73238, 0, 309), new Entry(73267, 0, 3021),
            new Entry(73287, 0, 73055), new Entry(73348, 0, 71053, 72151),
            new Entry(73502, 0, 3013), new Entry(73503, 0, 73502),
            new Entry(73801, 0, 3013), new Entry(73001, 0, 73024),
            new Entry(73014, 0, 73025), new Entry(73035, 0, 73032),
            new Entry(73018, 0, 73015, 73016, 73017), new Entry(73031, 0, 73033),
            new Entry(73039, 0, 73031), new Entry(73040, 0, 73031),
            new Entry(73041, 0, 73031), new Entry(73042, 0, 73031),
            new Entry(73056, 0, 73032), new Entry(73057, 0, 73032),
            new Entry(73058, 0, 73032), new Entry(73059, 0, 73056, 73057, 73058),
            new Entry(73062, 0, 73032, 73027), new Entry(73080, 0, 73038),
            new Entry(73212, 0, 73244, 73305), new Entry(73244, 0, 73220),
            new Entry(73251, 0, 73231, 73235), new Entry(73294, 0, 73238),
            new Entry(73295, 0, 73294, 73333), new Entry(73296, 0, 73295),
            new Entry(73307, 0, 73238));

    static boolean allowsSuggestedStart(QuestManager manager, int parent) {
        // Each parallel branch suggests the finale, even if its siblings are unfinished.
        if (parent != 73018 && parent != 73251 && parent != 73099) return true;
        return ENTRIES.stream().anyMatch(e -> e.parent == parent && e.eligible(manager));
    }

    static void offer(QuestManager manager) {
        offerDailyUnlock(manager);
        offerBloomingSands(manager);
        for (var entry : ENTRIES) {
            if (entry.eligible(manager)) manager.startMainQuestIfUnlinked(entry.parent);
        }
    }

    static void offerDailyUnlock(QuestManager manager) {
        var act = manager.getMainQuestById(3013);
        if (act != null && manager.finishedStory(3013) && act.getDaysSinceTimeVar(0) >= 1)
            manager.startMainQuestIfUnlinked(73802);
    }

    // Talk 7323301 requires the commission unlock, the village handoff and daytime.
    static void offerBloomingSands(QuestManager manager) {
        var world = manager.getPlayer().getWorld();
        if (world == null || !manager.finishedStory(73802)
                || manager.getQuestGlobalVarValue(302110) != 1) return;
        int hour = world.getGameTimeHours();
        if (hour >= 6 && hour <= 18) manager.startMainQuestIfUnlinked(73233);
    }

    // Hidden state watchers run alongside their subjects. Requiring the watcher
    // to finish before its subject starts would deadlock 302901 and 303102.
    private record Link(int step, int exported, int previous, int state) {
        Link(int step, int previous) {
            this(step, 0, previous, QUEST_STATE_FINISHED.getValue());
        }
    }

    private static final Map<Integer, Link> LINKS = new LinkedHashMap<>();
    static {
        for (var link : List.of(
                new Link(300814, 300808), new Link(300908, 300910),
                new Link(301002, 301001), new Link(301006, 301003),
                new Link(301102, 301101), new Link(301105, 301104),
                new Link(301406, 301403), new Link(301410, 301409),
                new Link(301207, 301205), new Link(301209, 301207),
                new Link(301212, 301209), new Link(301917, 301915),
                new Link(301919, 301916), new Link(301921, 301919),
                new Link(302103, 302101),
                // These hidden clues fail when the player connects to Nahida.
                // They can only run while the worktop is present, before 302209 completes.
                new Link(302231, 302209, 302209, QUEST_STATE_UNFINISHED.getValue()),
                new Link(302232, 302231, 302209, QUEST_STATE_UNFINISHED.getValue()),
                new Link(302249, 302232, 302209, QUEST_STATE_UNFINISHED.getValue()),
                new Link(302210, 302249, 302209, QUEST_STATE_FINISHED.getValue()), new Link(302919, 302910),
                new Link(302901, 302921, 302921, QUEST_STATE_UNFINISHED.getValue()),
                new Link(303102, 303125, 303116, QUEST_STATE_FINISHED.getValue()),
                new Link(7302404, 7302403, 7302402, QUEST_STATE_FINISHED.getValue()),
                new Link(7305509, 7305507), new Link(7305523, 7305521),
                new Link(7305545, 7305543), new Link(7306126, 7306125),
                new Link(7306311, 7306310), new Link(7310338, 7310348),
                new Link(7323807, 7323806),
                new Link(1300804, 1300802),
                new Link(1301102, 1301123, 1301101, QUEST_STATE_FINISHED.getValue()),
                new Link(1302011, 1302005), new Link(1302204, 1302224),
                new Link(1302205, 1302206), new Link(1302206, 1302207),
                new Link(1302207, 1302220), new Link(1302208, 1302205),
                new Link(1302211, 1302210), new Link(1302213, 1302212),
                new Link(1302215, 1302214), new Link(1302216, 1302221),
                new Link(1302217, 1302222), new Link(1302218, 1302217),
                new Link(1302219, 1302208), new Link(1302222, 1302216),
                new Link(1302223, 1302204), new Link(1302618, 1302609),
                new Link(1303007, 1303005), new Link(7300201, 7300233),
                new Link(7300224, 7300214, 7300213, QUEST_STATE_FINISHED.getValue()),
                new Link(7301415, 7301413), new Link(7301615, 7301611),
                new Link(7301715, 7301704), new Link(7301806, 7301802),
                new Link(7301816, 7301814), new Link(7301819, 7301817),
                new Link(7302505, 7302516), new Link(7302507, 7302518),
                new Link(7302510, 7302531), new Link(7302511, 7302529),
                new Link(7302512, 7302524, 7302523, QUEST_STATE_FINISHED.getValue()),
                new Link(7302513, 7302530), new Link(7302514, 7302511),
                new Link(7302515, 7302519), new Link(7302519, 7302514),
                new Link(7302525, 7302517), new Link(7302531, 7302509),
                new Link(7303105, 7303104),
                new Link(7303106, 0, 7303102, QUEST_STATE_UNFINISHED.getValue()),
                new Link(7303205, 7303225), new Link(7303206, 7303210),
                new Link(7303207, 7303224), new Link(7303208, 7303207),
                new Link(7303209, 7303205), new Link(7303210, 7303209),
                new Link(7303211, 7303221), new Link(7303220, 7303202),
                new Link(7303505, 7303513), new Link(7303609, 7303607),
                new Link(7303612, 7303610), new Link(7303619, 7303632),
                new Link(7303620, 7303619), new Link(7303638, 7303620),
                new Link(7303704, 7303703), new Link(7303708, 7303706),
                new Link(7303902, 7303901), new Link(7303903, 7303911),
                new Link(7303904, 7303905), new Link(7303905, 7303902),
                new Link(7303906, 7303912), new Link(7303907, 7303906),
                new Link(7303908, 7303907), new Link(7303912, 7303910),
                new Link(7304002, 7304001), new Link(7304003, 7304006),
                new Link(7304004, 7304007), new Link(7304005, 7304008),
                new Link(7304202, 7304205), new Link(7304203, 7304202),
                new Link(7304204, 7304203), new Link(7304205, 7304201),
                new Link(7304902, 7304901, 7304936, QUEST_STATE_FINISHED.getValue()),
                new Link(7305609, 7305607, 7305606, QUEST_STATE_FINISHED.getValue()),
                new Link(7305610, 7305608, 7305609, QUEST_STATE_FINISHED.getValue()),
                new Link(7305804, 7305808, 7305803, QUEST_STATE_FINISHED.getValue()),
                new Link(7305904, 7305902), new Link(7306208, 7306203),
                new Link(7306608, 7306606), new Link(7306610, 7306608),
                new Link(7306612, 7306610), new Link(7306620, 7306633),
                new Link(7306621, 7306638), new Link(7306633, 7306619),
                new Link(7306703, 7306715, 7306702, QUEST_STATE_FINISHED.getValue()),
                new Link(7307607, 7307609), new Link(7307608, 7307606),
                new Link(7307704, 7307701), new Link(7307718, 7307717),
                new Link(7307723, 7307721),
                new Link(7308003, 7308002, 7308001, QUEST_STATE_FINISHED.getValue()),
                new Link(7309802, 7309801, 7309801, QUEST_STATE_UNFINISHED.getValue()),
                // After all eight chests and the seed, follow the seed-present route.
                new Link(7309902, 7309904, 7309901, QUEST_STATE_FINISHED.getValue()),
                new Link(7309905, 7309903),
                new Link(7323402, 7323404, 7323401, QUEST_STATE_FINISHED.getValue()),
                new Link(7310413, 7310410, 7310409, QUEST_STATE_FINISHED.getValue()),
                new Link(7318604, 7318603), new Link(7318734, 7318733),
                new Link(7320706, 7320709, 7320709, QUEST_STATE_UNFINISHED.getValue()),
                new Link(7320907, 7320908, 7320908, QUEST_STATE_UNFINISHED.getValue()),
                // Discarded rows have no event, actions or items. Keep the real objective mandatory.
                new Link(7321208, 7321207, 7321212, QUEST_STATE_FINISHED.getValue()),
                // Azariq’s optional card game is a side branch. The final conversation still has to occur.
                new Link(7321946, 7321969, 7321940, QUEST_STATE_FINISHED.getValue()),
                // Discarded rows have no event, actions or items. Keep the real objective mandatory.
                new Link(7322511, 7322525, 7322524, QUEST_STATE_FINISHED.getValue()),
                new Link(7323116, 7323101), new Link(7323510, 7323550),
                new Link(7323516, 7323511), new Link(7323539, 7323518),
                new Link(7324406, 7324414), new Link(7324417, 7324406),
                new Link(7325618, 7325630),
                new Link(7326419, 7326417, 7326412, QUEST_STATE_FINISHED.getValue()),
                // The three traces belong to the search, before the lair. 7328139 is an empty row.
                new Link(7328130, 7328103, 7328129, QUEST_STATE_UNFINISHED.getValue()),
                new Link(7328118, 7328139, 7328117, QUEST_STATE_FINISHED.getValue()),
                new Link(7329406, 7329408, 7329405, QUEST_STATE_FINISHED.getValue()),
                new Link(7330702, 7330706, 7330705, QUEST_STATE_FINISHED.getValue()),
                new Link(7330907, 7330906), new Link(7331007, 7331006),
                new Link(7331407, 7331406), new Link(7331707, 7331706),
                new Link(7333006, 7333004), new Link(7333009, 7333002),
                new Link(7333011, 7333010, 7333009, QUEST_STATE_FINISHED.getValue()),
                new Link(7333207, 7333206),
                // The second and third riddle chests unlock the next one. Waiting
                // for all four items before processing either callback is circular.
                new Link(7350204, 7350210, 7350208, QUEST_STATE_FINISHED.getValue()),
                new Link(7350209, 7350208, 7350204, QUEST_STATE_FINISHED.getValue()),
                new Link(7350205, 7350204, 7350209, QUEST_STATE_FINISHED.getValue()),
                new Link(7350210, 7350209, 7350205, QUEST_STATE_FINISHED.getValue()),
                new Link(7350202, 7350205, 7350210, QUEST_STATE_FINISHED.getValue()),
                new Link(7350301, 7350307, 7350303, QUEST_STATE_FINISHED.getValue()),
                new Link(7369903, 7369902),
                new Link(7370103, 7370102), new Link(7370203, 7370202))) LINKS.put(link.step, link);
    }

    /** Static Views. Each hidden opening lacks a completion condition in both exports. */
    public static List<QuestData.QuestContentCondition> collectionConditions(QuestData data) {
        int step = data.getSubId();
        var existing = data.getFinishCond();
        if (data.getMainId() != step / 100) return existing;
        if (step == 7309002 && existing.size() == 2 && existing.stream().allMatch(c ->
                c.getType() == QUEST_CONTENT_GADGET_STATE_CHANGE
                        && c.getParam() != null && c.getParam().length == 2 && c.getParam()[0] == 133301165)) {
            // 7309802 already required this one-time chest. It is unregistered before 73090 starts.
            var shared = new QuestData.QuestContentCondition();
            shared.setType(QUEST_CONTENT_QUEST_STATE_EQUAL);
            shared.setParam(new int[] {7309802, QUEST_STATE_FINISHED.getValue()});
            return List.of(shared);
        }
        if (!existing.isEmpty()) return existing;
        var gate = new QuestData.QuestContentCondition();
        switch (step) {
            case 7309001, 7309101, 7309103, 7309201, 7309301, 7309401, 7309501, 7309601, 7309701 -> {
                gate.setType(QUEST_CONTENT_PARENT_QUEST_STATE_EQUAL);
                gate.setParam(new int[] {73098, ParentQuestState.PARENT_QUEST_STATE_FINISHED.getValue()});
            }
            case 7309901 -> {
                gate.setType(QUEST_CONTENT_ITEM_NUM_GREATER);
                gate.setParam(new int[] {101643, 0});
            }
            default -> { return existing; }
        }
        return List.of(gate);
    }

    /** Called before QuestData indexes the acceptance key. Preserve any newer native gates. */
    public static void repairGate(QuestData data) {
        if (data.getMainId() != data.getSubId() / 100) return;
        // The memory boss and the Caribert ambush each emit just one clear key.
        // The following rows refer to a second notification absent from the group.
        String expected = switch (data.getSubId()) {
            case 303126 -> "30312601";
            case 800917, 800922 -> "13330272802";
            default -> null;
        };
        if (expected != null) {
            for (var condition : data.getFinishCond()) {
                if (condition.getType() == QUEST_CONTENT_LUA_NOTIFY && expected.equals(condition.getParamStr()))
                    condition.setParamStr(data.getSubId() == 303126 ? "30310801" : "13330272801");
            }
        }
        var link = LINKS.get(data.getSubId());
        if (link == null || data.getMainId() != link.step / 100 || data.getAcceptCond().size() != 1)
            return;
        var gate = data.getAcceptCond().getFirst();
        if (gate.getType() == QuestCond.QUEST_COND_STATE_EQUAL
                && Arrays.equals(gate.getParam(), new int[] {link.exported, QUEST_STATE_FINISHED.getValue()}))
            gate.setParam(new int[] {link.previous, link.state});
    }

    // These local quest starts have no parent prerequisite.
    // Activate the monsters locally and leave the plot and fight to the player.
    private record LocalEntry(int parent, Position position) {}
    private static final List<LocalEntry> LOCAL = List.of(
            new LocalEntry(73024, new Position(-840f, 196.4f, 2660f)),
            new LocalEntry(73023, new Position(-1666f, 334f, 3724f)),
            new LocalEntry(73067, new Position(112f, 251f, 2483f)),
            new LocalEntry(73076, new Position(-310f, 132f, 2447f)));

    static void checkLocation(QuestManager manager) {
        var player = manager.getPlayer();
        if (player.getSceneId() != 3 || player.getWorld() == null || player.getWorld().getHost() != player)
            return;
        for (var entry : LOCAL) {
            if (player.getPosition().computeDistance(entry.position) > 60
                    || !manager.canStartMainQuestIfUnlinked(entry.parent)) continue;
            QuestManager.eventExecutor.submit(() -> {
                if (player.getSceneId() == 3 && player.getWorld() != null && player.getWorld().getHost() == player
                        && player.getPosition().computeDistance(entry.position) <= 60 && QuestManager.isQuestingActive())
                    manager.startMainQuestIfUnlinked(entry.parent);
            });
        }
    }

    static void resume(QuestManager manager) {
        offer(manager);
        for (var link : LINKS.values()) {
            var parent = manager.getMainQuestById(link.step / 100);
            if (parent == null || parent.isFinished() || manager.finishedStory(link.step / 100)) continue;
            var previous = parent.getChildQuestById(link.previous);
            var data = GameData.getQuestDataMap().get(link.step);
            if (previous == null || previous.getState().getValue() != link.state || data == null
                    || manager.wasSubQuestStarted(data) || data.getAcceptCond().size() != 1) continue;
            var gate = data.getAcceptCond().getFirst();
            if (gate.getType() == QuestCond.QUEST_COND_STATE_EQUAL
                    && Arrays.equals(gate.getParam(), new int[] {link.previous, link.state}))
                manager.addQuest(data);
        }
    }

    // Some hidden and visible rows consume the same report. The second row
    // is only accepted after the event that completed the first has returned.
    static void recheck(GameQuest quest) {
        int step = quest.getSubQuestId();
        if (quest.getState() != QUEST_STATE_UNFINISHED) return;
        if (step == 7301302) {
            // This parent waits on all four cooking quests, including the first one.
            var manager = quest.getOwner().getQuestManager();
            QuestManager.eventExecutor.submit(() -> manager.startMainQuestIfUnlinked(73020));
            return;
        }
        if (step >= 7304929 && step <= 7304936) {
            // The eight extraction devices may be cleared in any order.
            var owner = quest.getOwner();
            String key = step + "_fin";
            if (owner.getPlayerProgress().getCurrentProgress(key) > 0)
                owner.getQuestManager().queueEvent(QUEST_CONTENT_LUA_NOTIFY, key, 0);
            return;
        }
        int previous = switch (step) {
            case 302237 -> 302208;
            case 302239 -> 302235;
            case 302238 -> 302215;
            case 801017 -> 801009;
            case 801111 -> 801112;
            case 801212 -> 801213;
            case 303126 -> 303108;
            case 800917 -> 800921;
            case 800922 -> 800917;
            case 7302410 -> 7302401;
            case 7310503 -> 7310504;
            // The hunt variants share one clear event per species.
            case 7328107 -> 7328109;
            case 7328116 -> 7328115;
            case 7328114 -> 7328116;
            case 7350204 -> 7350208;
            case 7350205 -> 7350209;
            case 7380107 -> 7380106;
            case 303202 -> 303201;
            default -> 0;
        };
        if (previous == 0) return;
        var parent = quest.getMainQuest();
        var before = parent.getChildQuestById(previous);
        if (parent.isFinished() || before == null || before.getState() != QUEST_STATE_FINISHED) return;
        var conditions = quest.getQuestData().getFinishCond();
        if (conditions.isEmpty() || (conditions.size() != 1 && step != 800917)) return;
        var c = conditions.getFirst();
        var owner = quest.getOwner();
        var manager = owner.getQuestManager();
        if (c.getType() == QUEST_CONTENT_COMPLETE_TALK && c.getParam().length > 0
                && parent.getTalks().containsKey(c.getParam()[0])) {
            manager.queueEvent(QUEST_CONTENT_COMPLETE_TALK, c.getParam()[0]);
        } else if (c.getType() == QUEST_CONTENT_LUA_NOTIFY
                && owner.getPlayerProgress().getCurrentProgress(c.getParamStr()) > 0) {
            manager.queueEvent(QUEST_CONTENT_LUA_NOTIFY, c.getParamStr(), 0);
        } else if (step == 303202 && c.getType() == QUEST_CONTENT_AVATAR_RENAME_COMPLETE
                && owner.getWandererName() != null) {
            manager.queueEvent(QUEST_CONTENT_AVATAR_RENAME_COMPLETE, 1);
        }
    }
}
