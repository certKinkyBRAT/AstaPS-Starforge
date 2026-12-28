package emu.grasscutter.game.dungeons.challenge;

import emu.grasscutter.game.dungeons.challenge.trigger.InTimeTrigger;
import emu.grasscutter.game.world.Scene;
import emu.grasscutter.scripts.data.SceneGroup;
import java.util.List;

/** Anti-Raiden Shogun Training's two consecutive dodge checks share one Lua time axis. */
public final class ShogunTraining extends WorldChallenge {
    public static final int GROUP = 133220353;
    public static final int PARENT = 20010010;
    private static final int DODGE = 20010020;
    private static final int FINAL = 20010030;
    private int hitLimit;
    private int finalLimit;
    private boolean finalAttack;
    private int hits;

    private ShogunTraining(Scene scene, SceneGroup group, int seconds) {
        super(scene, group, 2001001, PARENT, List.of(seconds), seconds, 1, List.of(new InTimeTrigger()));
    }

    public static int create(Scene scene, SceneGroup group, int index, int id, int seconds) {
        if (scene.getId() != 3 || group.id != GROUP || index != PARENT || id != 2001001
                || (seconds != 70 && seconds != 95)) return 1;
        synchronized (scene) {
            if (scene.getChallenge() != null && scene.getChallenge().inProgress()) return 1;
            scene.setChallenge(new ShogunTraining(scene, group, seconds));
        }
        return 0;
    }

    public synchronized int attach(int parent, int index, int id, int[] params) {
        if (parent != PARENT || inProgress() || params == null || params.length < 3 || params[0] != 3)
            return 1;
        if (index == DODGE && id == 2001002 && params[1] == 666
                && params[2] == (getTimeLimit() == 70 ? 10 : 3)) hitLimit = params[2];
        else if (index == FINAL && id == 2001003 && params[1] == 777 && params[2] == 1)
            finalLimit = params[2];
        else return 1;
        return 0;
    }

    public synchronized int begin(int index) {
        if (index != PARENT || hitLimit == 0 || finalLimit == 0 || inProgress()) return 1;
        super.start();
        return inProgress() ? 0 : 1;
    }

    // Count the script's actual hit callbacks, not HP loss from unrelated sources.
    // Both variable-change tags may be registered during the final attack.
    public synchronized void hit() {
        if (inProgress() && ++hits >= (finalAttack ? finalLimit : hitLimit)) fail();
    }

    public synchronized int stopChild(int index, int result) {
        if (!inProgress() || index != (finalAttack ? FINAL : DODGE)) return 1;
        if (result == 0) fail();
        else if (result != 1) return 1;
        else if (finalAttack) done();
        else {
            finalAttack = true;
            hits = 0;
        }
        return 0;
    }
}
