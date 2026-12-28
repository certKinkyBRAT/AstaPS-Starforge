package emu.grasscutter.game.world;

import static emu.grasscutter.scripts.InazumaScripts.defs;

import emu.grasscutter.game.dungeons.challenge.WorldChallenge;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.quest.enums.*;
import emu.grasscutter.scripts.data.*;
import java.util.List;

/** Kid Kujirai's three solo hunts. Dialogue selects the round, including retries. */
final class InazumaTemari {
    private WorldChallenge hunt;
    private int stage, deadline;
    private boolean retry;

    static String key(int group, int round) {
        return group + "0" + round + "01";
    }

    private static int stage(Player player, int parent) {
        for (int i = 1; i <= 3; i++) {
            var quest = player.getQuestManager().getQuestById(parent * 100 + i * 3);
            if (quest != null && quest.getState() == QuestState.QUEST_STATE_UNFINISHED) return i;
        }
        return 0;
    }

    void tick(Scene scene, Player host, int now) {
        if (hunt != null) {
            var group = hunt.getGroup();
            var ball = InazumaPuzzles.gadget(scene, group.id, defs(group).get("temari_" + stage).toint());
            if (hunt != scene.getChallenge() || !hunt.inProgress() || ball == null || now >= deadline
                    || stage(host, defs(group).get("FatherQuest").toint()) != stage) {
                if (hunt.inProgress()) hunt.abortQuiet();
                scene.getScriptManager().removeGroupSuite(group, group.getSuiteByIndex(stage + 2));
                hunt = null;
                retry = true;
                return;
            }
            if (host.getPosition().computeDistance(ball.getPosition()) > 1.8) return;
            hunt.finishSuccessQuiet();
            hunt = null;
            scene.getScriptManager().removeGroupSuite(group, group.getSuiteByIndex(stage + 2));
            String progress = key(group.id, stage);
            if (host.getPlayerProgress().getCurrentProgress(progress) <= 0)
                host.getPlayerProgress().addToCurrentProgress(progress, 1);
            host.getQuestManager().queueEvent(QuestCond.QUEST_COND_LUA_NOTIFY, progress, 0);
            host.getQuestManager().queueEvent(QuestContent.QUEST_CONTENT_LUA_NOTIFY, progress, 0);
            if (stage == 3) {
                var instance = scene.getScriptManager().getGroupInstanceById(group.id);
                if (instance != null) {
                    instance.getCachedVariables().put("izTemari", 1);
                    reward(scene, instance);
                    instance.save();
                }
            }
            host.save();
            return;
        }
        if (TimeTrial.busy(scene) || scene.getPlayers().size() != 1) return;
        for (var group : scene.getLoadedGroups()) {
            if (!"TemariChallenge".equals(group.inazuma)) continue;
            var data = defs(group);
            int parent = data.get("FatherQuest").toint();
            var instance = scene.getScriptManager().getGroupInstanceById(group.id);
            if (instance == null) continue;
            if (instance.getActiveSuiteId() == 1 && (OrobashiWeather.finished(host, 7217605)
                    || host.getQuestManager().getMainQuestById(parent) != null))
                scene.getScriptManager().refreshGroupSuite(group.id, 2);
            int round = stage(host, parent);
            if (round == 0 || host.getPlayerProgress().getCurrentProgress(key(group.id, round)) > 0)
                continue;
            if (group.npcs.values().stream().noneMatch(n ->
                    host.getPosition().computeDistance(n.pos) <= (retry ? 4 : 12))) continue;
            var suite = group.getSuiteByIndex(round + 2);
            if (suite == null) continue;
            scene.getScriptManager().addGroupSuite(instance, suite);
            if (InazumaPuzzles.gadget(scene, group.id, data.get("temari_" + round).toint()) == null) {
                scene.getScriptManager().removeGroupSuite(group, suite);
                continue;
            }
            stage = round;
            retry = false;
            deadline = now + 30000;
            hunt = new WorldChallenge(scene, group, 235, 235, List.of(30, 2, 235, 1), 30, 1, List.of());
            scene.setChallenge(hunt);
            hunt.start();
            return;
        }
    }

    static void reward(Scene scene, SceneGroupInstance instance) {
        var group = instance.getLuaGroup();
        var chest = group.gadgets.get(defs(group).get("chest_3").toint());
        if (chest == null || chest.gadget_id != 70211121) return;
        // First and second round chests in older groups are in garbages, never grant them.
        var reward = new SceneSuite();
        reward.sceneGadgets = List.of(chest);
        scene.getScriptManager().addGroupSuite(instance, reward);
    }
}
