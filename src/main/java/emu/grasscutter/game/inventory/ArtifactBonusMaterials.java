package emu.grasscutter.game.inventory;

import java.util.List;
import java.util.random.RandomGenerator;

/** Shared independent Dust and Elixir draws for artifact domains and Strongboxes. */
public final class ArtifactBonusMaterials {
    private static final int SANCTIFYING_ELIXIR = 105005;
    private static final int DUST_OF_ENLIGHTENMENT = 105006;

    private ArtifactBonusMaterials() {}

    public static void reroll(List<GameItem> rewards, int rolls, RandomGenerator random) {
        rewards.removeIf(item ->
                item.getItemId() == DUST_OF_ENLIGHTENMENT || item.getItemId() == SANCTIFYING_ELIXIR);
        int dust = 0;
        int elixir = 0;
        for (int i = 0; i < rolls; i++) {
            if (random.nextInt(100) < 10) dust++;
            if (random.nextInt(100) < 5) elixir++;
        }
        if (dust > 0) rewards.add(new GameItem(DUST_OF_ENLIGHTENMENT, dust));
        if (elixir > 0) rewards.add(new GameItem(SANCTIFYING_ELIXIR, elixir));
    }
}
