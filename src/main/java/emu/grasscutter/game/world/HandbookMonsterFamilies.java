package emu.grasscutter.game.world;

import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.InvestigationMonsterData;
import emu.grasscutter.game.props.MonsterType;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** The handbook samples some families with only a subset of their playable monster variants. */
public final class HandbookMonsterFamilies {
    private HandbookMonsterFamilies() {}

    private static final Map<Integer, Set<Integer>> variants = new ConcurrentHashMap<>();

    public static Set<Integer> types(InvestigationMonsterData entry) {
        return variants.computeIfAbsent(entry.getId(), ignored -> {
            var types = new HashSet<>(entry.getMonsterIdList());
            var descriptions = new HashSet<Integer>();
            for (int id : types) {
                var monster = GameData.getMonsterDataMap().get(id);
                if (monster != null && monster.getDescribeId() > 0) descriptions.add(monster.getDescribeId());
            }
            for (var monster : GameData.getMonsterDataMap().values()) {
                if ((monster.getType() == MonsterType.MONSTER_ORDINARY
                        || monster.getType() == MonsterType.MONSTER_LITTLE_MONSTER)
                        && descriptions.contains(monster.getDescribeId())) types.add(monster.getId());
            }
            // Additional 7.2 camp variants with distinct description IDs and a known family.
            switch (entry.getId()) {
                case 22 -> types.add(21020801); // Thunderhelm Lawachurl
                case 54 -> types.addAll(List.of(24061301, 24065601)); // Clockwork Meka
                case 55 -> types.add(26162501); // Fontemer Aberrant
                case 71 -> types.addAll(List.of(25501301, 25502401, 25502402, 25504203, 25505301,
                        25505302, 25511101, 25511201, 25515201)); // Sauroform Tribal Warriors
                case 72 -> types.add(26260801); // Wayob Manifestation
                case 82 -> types.addAll(List.of(20080501, 20080601, 20080701)); // Moonbeasts
                case 86 -> types.add(26300401); // Magbeasts
            }
            return Set.copyOf(types);
        });
    }
}
