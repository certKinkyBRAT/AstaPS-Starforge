package emu.grasscutter.game.world;

import emu.grasscutter.config.Configuration;
import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.player.Player;

/** Let the client play its own entrance before sending the first attack target. */
public final class WanderingTideEntrance {
    public static final String NAME = "Matrix of Eternally Transcendent Algorithms";
    public static final String SUBTITLE = "Totalitarian Regulatory Overseer Network";
    private static final Position LANDING = new Position(22, 1292, -15120.94f);
    private static final int DURATION = 7000;
    private int started = -1;
    private boolean finished;

    public boolean pending(EntityMonster boss) {
        return !finished && !Configuration.GAME_OPTIONS.disableCutscenes
                && (started >= 0 || boss.getPosition().computeDistance(LANDING) < 4);
    }

    public void tick(EntityMonster boss, int now) {
        if (finished) return;
        var scene = boss.getScene();
        if (!pending(boss) || boss.getPosition().computeDistance(LANDING) > 30) {
            finished = true;
            return;
        }
        if (started < 0) {
            var host = scene.getHost();
            if (host == null || host.getScene() != scene
                    || host.getSceneLoadState() != Player.SceneLoadState.LOADED
                    || host.getPosition().computeDistance(LANDING) > 40) return;
            started = now;
        }
        // The native scene owns both the camera and the descent. An additional
        // SceneLook points at the avatar and crops the boss out of the shot.
        if (now - started >= DURATION) finished = true;
    }
}
