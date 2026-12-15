package emu.grasscutter.game.achievement;

import emu.grasscutter.game.player.Player;
import java.util.ArrayList;
import java.util.HashMap;

/** Exercise normal achievement transitions without writing a player document. */
public final class TestAchievements extends Achievements {
    public int saves;

    public TestAchievements(Player player) {
        super(null, player.getUid(), player, new HashMap<>(), 0, new ArrayList<>());
    }

    @Override
    public void save() {
        saves++;
    }
}
