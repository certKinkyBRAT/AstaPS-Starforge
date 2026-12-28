package emu.grasscutter.game.player;

import emu.grasscutter.game.world.Position;
import emu.grasscutter.game.world.WorldAreaIndex;

/** CityConfigData city 6. The northern islands extend far beyond the original z=11000 cutoff. */
public final class PhlogistonRegion {
    private PhlogistonRegion() {}

    public static boolean contains(int sceneId, Position position) {
        if (sceneId == 101) return true;
        if (sceneId != 3 || position == null) return false;
        var index = WorldAreaIndex.forScene(3);
        if (!index.isEmpty()) {
            return switch (index.level1AreaAt(position.getX(), position.getZ())) {
                case 43, 44, 45, 46, 48, 49, 51, 52, 53, 54, 800 -> true;
                default -> false;
            };
        }
        // Preserve compatibility with minimal packs lacking the scene outlines.
        return position.getX() >= -4000f
                && position.getX() <= 2000f
                && position.getZ() >= 6000f
                && position.getZ() <= 11000f;
    }
}
