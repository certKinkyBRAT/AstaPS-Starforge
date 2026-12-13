/*
 * Decompiled with CFR 0.152.
 */
package emu.grasscutter.game.gacha;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.data.DataLoader;
import emu.grasscutter.game.player.Player;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.util.List;

public class GachaEpitomizedPrefabHelper {
    private static volatile Int2ObjectMap<int[]> lineups = new Int2ObjectOpenHashMap<>();

    public static int resolveChronicleWish(Player player) {
        if (player == null || player.getGachaInfo() == null) {
            return 0;
        }
        return player.getGachaInfo().getChronicleBanner().getWishItemId();
    }

    public static synchronized void load() {
        try {
            // Character and weapon selections use the same Chronicled Wish panel.
            List<PrefabEntry> entries =
                    DataLoader.loadTableToList("GachaEpitomizedPrefabMap", PrefabEntry.class);
            if (entries == null || entries.isEmpty()) {
                Grasscutter.getLogger().warn("No Chronicled Wish lineups found");
                return;
            }
            var mappings = new Int2ObjectOpenHashMap<int[]>();
            for (PrefabEntry entry : entries) {
                mappings.put(entry.itemId, entry.displayItemIds);
            }
            lineups = mappings;
            Grasscutter.getLogger().debug("Loaded {} Chronicled Wish lineups.", mappings.size());
        } catch (Exception ex) {
            Grasscutter.getLogger().warn("Failed to load GachaEpitomizedPrefabMap.json", ex);
        }
    }

    static int[] resolve(int itemId) {
        return lineups.get(itemId);
    }

    public static final class PrefabEntry {
        private int itemId;
        private int[] displayItemIds;
    }
}
