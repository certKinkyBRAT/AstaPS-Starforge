package emu.grasscutter.game.quest;

import emu.grasscutter.data.GameData;
import emu.grasscutter.game.entity.*;
import emu.grasscutter.game.entity.gadget.GadgetWorktop;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.quest.enums.*;
import emu.grasscutter.game.world.*;
import emu.grasscutter.server.packet.send.PacketWorktopOptionNotify;

/** The six 776xx02 guides all point to this console. Their dungeon block files are absent. */
final class LoomingShadows {
    private static final Position ENTRY = new Position(9625.052f, 387.352f, 6443.087f);
    private static final int CONSOLE = 73094067, START = 7;

    record Stage(int parent, int dungeon, int scene) {
        int entry() { return parent * 100 + 2; }
        int arrival() { return parent * 100 + (parent == 77658 ? 5 : 7); }
        int fight() { return parent * 100 + (parent == 77658 ? 4 : 6); }

        boolean active(Player p, int id) {
            var q = p.getQuestManager().getQuestById(id);
            return q != null && q.getState() == QuestState.QUEST_STATE_UNFINISHED
                    && !q.getMainQuest().isFinished();
        }

        boolean canEnter(Player p) {
            return active(p, entry()) || active(p, arrival()) || active(p, fight());
        }
    }

    static final java.util.List<Stage> STAGES = java.util.List.of(
            new Stage(77658, 10953, 51334), new Stage(77659, 10960, 51341),
            new Stage(77660, 10961, 51342), new Stage(77661, 10962, 51343),
            new Stage(77662, 10963, 51344), new Stage(77663, 10964, 51345));

    static boolean battle(int step, int sceneId) {
        return STAGES.stream().anyMatch(s -> s.fight() == step && s.scene == sceneId);
    }

    private EntityGadget console;
    private Stage selected;
    private int lastSignal;

    void reset() {
        if (console != null && console.getScene().getEntityById(console.getId()) == console)
            console.getScene().removeEntity(console);
        console = null;
        selected = null;
        lastSignal = 0;
    }

    void tick(Player p, Scene scene) {
        if (scene.getId() != 3) {
            if (console != null) reset();
            for (var stage : STAGES) {
                if (stage.scene != scene.getId() || scene.getDungeonManager() == null
                        || scene.getDungeonManager().getDungeonData().getId() != stage.dungeon) continue;
                var fight = p.getQuestManager().getQuestById(stage.fight());
                if (fight != null && fight.getState() == QuestState.QUEST_STATE_FINISHED
                        && stage.active(p, stage.parent() * 100 + 3) && !scene.getDungeonManager().isEnded()) {
                    scene.getDungeonManager().finishDungeon();
                    return;
                }
                // Replay presence when the entry signal activates the next step after scene ready.
                int step = stage.active(p, stage.entry()) ? stage.entry()
                        : stage.active(p, stage.arrival()) ? stage.arrival() : 0;
                if (lastSignal == step) return;
                lastSignal = step;
                if (step == stage.entry()) p.getQuestManager().queueEvent(
                        QuestContent.QUEST_CONTENT_LUA_NOTIFY, Integer.toString(step), 0);
                if (step != 0) p.getQuestManager().queueEvent(
                        QuestContent.QUEST_CONTENT_PRESENT_AT_SPECIFIC_SCENE, scene.getId());
            }
            return;
        }
        lastSignal = 0;
        if (p.getPosition().computeDistance(ENTRY) > 100) {
            if (console != null) reset();
            return;
        }
        var stage = STAGES.stream().filter(s -> s.canEnter(p)).findFirst().orElse(null);
        if (stage == selected && console != null && scene.getEntityById(console.getId()) == console) return;
        reset();
        if (stage == null || !GameData.getGadgetDataMap().containsKey(CONSOLE)) return;
        selected = stage;
        var marker = new EntityGadget(scene, CONSOLE, ENTRY.clone(), new Position(0, 37.78f, 0));
        console = marker;
        marker.setConfigId(stage.entry());
        marker.setInteractEnabled(true);
        var worktop = new GadgetWorktop(marker);
        worktop.addWorktopOptions(new int[] {START});
        worktop.setOnSelectWorktopOptionEvent((top, option) -> {
            if (option != START || marker != console || p.getScene() != scene || scene.getHost() != p
                    || scene.getWorld().isMultiplayer() || !stage.canEnter(p)
                    || p.getPosition().computeDistance(ENTRY) > 6
                    || scene.getEntityById(marker.getId()) != marker) return false;
            return p.getServer().getDungeonSystem().enterDungeon(p, 0, stage.dungeon, true);
        });
        marker.replaceContent(worktop);
        scene.addEntity(marker);
        p.sendPacket(new PacketWorktopOptionNotify(marker));
    }
}
