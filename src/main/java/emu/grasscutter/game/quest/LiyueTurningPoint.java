package emu.grasscutter.game.quest;

import static emu.grasscutter.game.quest.enums.QuestState.*;

import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.dungeon.DungeonData;
import emu.grasscutter.game.dungeons.DomainDungeonHelper;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.SceneType;
import emu.grasscutter.game.quest.enums.QuestContent;
import emu.grasscutter.game.world.Position;
import java.util.Arrays;

/** MQ1024 starts either directly after Childe or via the guide after a failed entry. */
public final class LiyueTurningPoint {
    private LiyueTurningPoint() {}

    // NPC 2456 uses the same dialogue position on both visits. Point 185 is the remote exit.
    private static final Position GUIDE = new Position(-660.073f, 257.625f, 416.58f);

    private static boolean ready(Player player, int route) {
        if (!QuestManager.isQuestingActive()
                || player == null
                || player.getQuestGlobalVariables().getOrDefault(10009, 0) != route) return false;
        var goldenHouse = player.getQuestManager().getMainQuestById(1023);
        var talk = goldenHouse == null ? null : goldenHouse.getChildQuestById(102305);
        var battle = player.getQuestManager().getMainQuestById(1024);
        return talk != null && talk.getState() == QUEST_STATE_FINISHED
                && battle != null && !battle.isFinished();
    }

    private static boolean ownScene(Player player) {
        return player.getScene() != null && player.getScene().getWorld().getHost() == player;
    }

    /** A reconnect between the guide dialogue and the scene load must not replay the guide. */
    public static boolean pendingGuideTransfer(GameMainQuest main) {
        if (main == null || main.getParentQuestId() != 1024 || main.isFinished()) return false;
        var player = main.getOwner();
        if (!ready(player, 1) || player.getSceneId() != 3 || player.getPosition() == null
                || !(player.getPosition().computeDistance(GUIDE) <= 12)) return false;
        var guide = main.getChildQuestById(102408);
        var entry = main.getChildQuestById(102401);
        return guide != null && guide.getState() == QUEST_STATE_FINISHED
                && entry != null && entry.getState() == QUEST_STATE_UNFINISHED;
    }

    public static boolean atGuideEntrance(Player player, int point, DungeonData destination) {
        return point == 185 && destination.getId() == 102 && destination.getSceneId() == 1051
                && ownScene(player) && player.getScene().getId() == 3
                && player.getScene().getSceneType() == SceneType.SCENE_WORLD
                && pendingGuideTransfer(player.getQuestManager().getMainQuestById(1024));
    }

    static void resumeGuideTransfer(Player player) {
        var main = player.getQuestManager().getMainQuestById(1024);
        if (!pendingGuideTransfer(main) || !ownScene(player)) return;
        var scene = player.getScene();
        scene.runWhenFinished(() -> scene.getScheduler().scheduleDelayedTask(() -> {
            if (player.getScene() == scene && player.isOnline()
                    && player.getSceneLoadState() == Player.SceneLoadState.LOADED
                    && pendingGuideTransfer(main)
                    && DomainDungeonHelper.canEnterDungeonFromOpenWorld(player, 185, 102))
                player.getServer().getDungeonSystem().enterDungeon(player, 185, 102, true);
        }, 1));
    }

    public static boolean canTransfer(Player player, int point, DungeonData destination) {
        if (point != 185 || destination.getId() != 102 || destination.getSceneId() != 1051
                || !ready(player, 1) || !ownScene(player)) return false;
        var scene = player.getScene();
        var run = scene.getDungeonManager();
        if (scene.getSceneType() != SceneType.SCENE_DUNGEON || scene.getId() != 20101
                || run == null || run.getDungeonData().getId() != 101) return false;
        var step = player.getQuestManager().getMainQuestById(1024).getChildQuestById(102401);
        if (step == null || step.getState() != QUEST_STATE_UNFINISHED) return false;
        var door = GameData.getScenePointEntryById(3, point);
        var data = door == null ? null : door.getPointData();
        return data != null && "DungeonEntry".equals(data.getType())
                && data.getDungeonIds() != null
                && Arrays.stream(data.getDungeonIds()).anyMatch(id -> id == destination.getId());
    }

    // The queued rollback can start 102407 after the player's world-entry event was processed.
    // Recheck only that parent. Broadcasting another arrival would also fail unrelated quests.
    static void recheckReturn(GameQuest step) {
        var player = step.getOwner();
        if (step.getSubQuestId() != 102407 || step.getState() != QUEST_STATE_UNFINISHED
                || !ready(player, 2) || !ownScene(player) || player.getSceneId() != 3
                || player.getScene().getId() != 3
                || player.getScene().getSceneType() != SceneType.SCENE_WORLD
                || player.getSceneLoadState() != Player.SceneLoadState.LOADED) return;
        var main = player.getQuestManager().getMainQuestById(1024);
        if (main.getChildQuestById(102407) == step)
            main.tryFinishSubQuests(QuestContent.QUEST_CONTENT_ENTER_MY_WORLD, "", 3);
    }
}
