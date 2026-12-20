package emu.grasscutter.game.quest;

import static emu.grasscutter.game.quest.enums.QuestState.*;

import emu.grasscutter.config.Configuration;
import emu.grasscutter.game.dungeons.DomainDungeonHelper;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.world.Position;

/** Recover the missing request only at the player's landing spot after the deck cutscene. */
final class BeishtTransfer {
    private BeishtTransfer() {}

    private static final Position LANDING = new Position(-778.075f, 301.118f, 405.67f);

    static boolean ready(GameQuest entry) {
        if (entry.getSubQuestId() != 1101509 || entry.getMainQuestId() != 11015
                || entry.getState() != QUEST_STATE_UNFINISHED) return false;
        var player = entry.getOwner();
        var scene = player.getScene();
        return scene != null && scene.getId() == 3 && player.getSceneId() == 3
                && scene.getWorld().getHost() == player
                && player.getQuestManager().getQuestById(1101509) == entry
                && player.getPosition() != null && player.getPosition().computeDistance(LANDING) <= 5
                && DomainDungeonHelper.canEnterDungeonFromOpenWorld(player, 461, 1126);
    }

    static void onEntryStep(GameQuest entry) {
        var player = entry.getOwner();
        var scene = player.getScene();
        if (scene == null || scene.getId() != 3) return;
        // Let a regular client request win. Scene ticks pause during cinematics.
        int delay = (int) Math.ceil(5000d / Math.max(1, Configuration.GAME_INFO.tickRateMs));
        int started = entry.getStartTime();
        scene.getScheduler().scheduleDelayedTask(() -> {
            if (player.getScene() == scene && player.isOnline() && entry.getStartTime() == started
                    && player.getSceneLoadState() == Player.SceneLoadState.LOADED
                    && scene.getPlayerCount() == 1 && ready(entry)) {
                player.getServer().getDungeonSystem().enterDungeon(player, 461, 1126, true);
            }
        }, delay);
    }
}
