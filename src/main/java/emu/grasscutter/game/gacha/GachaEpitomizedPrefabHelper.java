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
    public static final int LINKED_CHARACTER_SCHEDULE_ID = 5099;
    private static volatile Int2ObjectMap<Skin> skins = new Int2ObjectOpenHashMap<>();

    public static int resolveChronicleCharacterWish(Player player) {
        if (player == null || player.getGachaInfo() == null) {
            return 0;
        }
        int wish = player.getGachaInfo().getChronicleBanner().getWishItemId();
        return wish > 0 && wish < 10000 ? wish : 0;
    }

    public static synchronized void load() {
        var mappings = new Int2ObjectOpenHashMap<Skin>();
        try {
            List<PrefabEntry> entries =
                    DataLoader.loadTableToList("GachaEpitomizedPrefabMap", PrefabEntry.class);
            if (entries == null || entries.isEmpty()) {
                Grasscutter.getLogger()
                        .debug(
                                "GachaEpitomizedPrefabMap empty; dedicated epitomized UI uses defaults only.");
                return;
            }
            for (PrefabEntry entry : entries) {
                if (entry.itemId <= 0 || entry.prefabPath == null || entry.prefabPath.isEmpty())
                    continue;
                Object preview = entry.previewPrefabPath;
                if (preview == null || ((String) preview).isEmpty()) {
                    preview = "UI_Tab_" + entry.prefabPath;
                }
                int[] display = entry.displayItemIds == null ? new int[] {} : entry.displayItemIds;
                mappings.put(
                        entry.itemId,
                        new Skin(entry.prefabPath, (String) preview, entry.titlePath, display));
            }
            skins = mappings;
            Grasscutter.getLogger().debug("Loaded {} character banner lineups.", skins.size());
        } catch (Exception ex) {
            Grasscutter.getLogger().warn("Failed to load GachaEpitomizedPrefabMap.json", ex);
        }
    }

    public static Skin resolve(int itemId) {
        return skins.get(itemId);
    }

    public static final class PrefabEntry {
        private int itemId;
        private String prefabPath;
        private String previewPrefabPath;
        private String titlePath;
        private int[] displayItemIds;
    }

    public static final class Skin {
        private final String prefabPath;
        private final String previewPrefabPath;
        private final String titlePath;
        private final int[] displayItemIds;

        public Skin(
                String prefabPath,
                String previewPrefabPath,
                String titlePath,
                int[] displayItemIds) {
            this.prefabPath = prefabPath;
            this.previewPrefabPath = previewPrefabPath;
            this.titlePath = titlePath;
            this.displayItemIds = displayItemIds == null ? new int[] {} : displayItemIds;
        }

        public String getPrefabPath() {
            return this.prefabPath;
        }

        public String getPreviewPrefabPath() {
            return this.previewPrefabPath;
        }

        public String getTitlePath() {
            return this.titlePath;
        }

        public int[] getDisplayItemIds() {
            return this.displayItemIds;
        }
    }
}
