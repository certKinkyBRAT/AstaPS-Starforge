package emu.grasscutter.game.reputation;

import emu.grasscutter.game.world.Position;
import java.util.*;

/** 7.2 delivery quests and final hunting encounters. Tribe keys 61..66 follow TribalReputation. */
public final class ReputationBoard {
    public record Delivery(int id, int quest, int item, int count) {}

    public record Hunt(int refresh, int config, int monster) {}

    // HuntingRefresh -> HuntingRegion in 7.2. The client draws the circle from the refresh
    // ID. The final monster's scripted spawn (Board.site) can be well off its center.
    record SearchArea(Position center, int radius) {
        boolean contains(Position position) {
            double dx = position.getX() - center.getX();
            double dz = position.getZ() - center.getZ();
            return dx * dx + dz * dz <= radius * radius;
        }
    }

    private static final Map<Integer, SearchArea> CITY_AREAS = Map.of(
            1, new SearchArea(new Position(2775.1f, 281.8f, -1555.9f), 100),
            2, new SearchArea(new Position(656.6f, 200f, 248.3f), 100),
            3, new SearchArea(new Position(-3517, 200, -3098), 90),
            4, new SearchArea(new Position(-547, 226, 3256), 90),
            5, new SearchArea(new Position(3781, 476, 4812), 70));

    public record Rank(int level, int exp, int next) {}

    public record Board(
            int id,
            String name,
            int token,
            Position site,
            SearchArea area,
            List<Delivery> requests,
            List<Hunt> hunts) {
        public boolean city() {
            return id >= 1 && id <= 5;
        }

        public boolean tribe() {
            return id >= 61 && id <= 66;
        }

        public int first() {
            return city() ? 1 : 0;
        }

        public int last() {
            return city() ? (id <= 2 ? 8 : 10) : tribe() ? 4 : 3;
        }

        public int next(int level) {
            if (level >= last()) return 0;
            if (tribe()) return 500 + level * 100;
            // The two northern boards use six jobs per stage instead of a city EXP item.
            if (!city()) return 6;
            return id <= 2 ? 400 + (level - 1) * 20 : 450 + (level - 1) * 50;
        }

        public Rank rank(int total) {
            int level = first();
            while (level < last() && total >= next(level)) total -= next(level++);
            return new Rank(level, level == last() ? 0 : total, next(level));
        }

        public int reward(int level) {
            if (level < 1 || level > last()) throw new IllegalArgumentException();
            if (tribe()) return 2060000 + (id - 60) * 10 + level;
            if (id == 8)
                return switch (level) {
                    case 1 -> 177669;
                    case 2 -> 177686;
                    default -> 0; // Stage 3 has no server reward row in 7.2.
                };
            return 2000000 + id * 10000 + level;
        }

        public int jobReward(int difficulty) {
            if (tribe()) return 2060000 + (id - 60) * 100 + (difficulty == 0 ? 7 : 3 + difficulty);
            if (!city()) return 0;
            return 2000000 + id * 10000 + (difficulty == 0 ? 110 : 100 + difficulty);
        }
    }

    private static final Map<Integer, Board> BOARDS = new LinkedHashMap<>();
    private static final Map<Integer, List<Board>> ROTATIONS = new HashMap<>();

    static Board rotation(int id, int round) {
        var boards = ROTATIONS.get(id);
        return boards == null ? get(id) : boards.get(Math.floorMod(round, boards.size()));
    }

    private static List<Hunt> hunts(int firstRefresh, int... targets) {
        return List.of(
                new Hunt(firstRefresh, targets[0], targets[1]),
                new Hunt(firstRefresh + 1, targets[2], targets[3]),
                new Hunt(firstRefresh + 2, targets[4], targets[5]));
    }

    private static void rotate(int id, int firstRefresh, Position center, int radius, Position site,
            int... targets) {
        var b = get(id);
        var rounds = ROTATIONS.computeIfAbsent(id, key -> new ArrayList<>(List.of(b)));
        rounds.add(new Board(id, b.name(), b.token(), site, new SearchArea(center, radius),
                b.requests(), hunts(firstRefresh, targets)));
    }

    private static void add(
            int id,
            String name,
            int token,
            Position site,
            int[] items,
            int firstRefresh,
            int... targets) {
        var deliveries = new ArrayList<Delivery>();
        for (int i = 0; i < 3; i++) {
            int offset = 4 * i;
            deliveries.add(
                    new Delivery(
                            items[offset],
                            items[offset + 1],
                            items[offset + 2],
                            items[offset + 3]));
        }
        BOARDS.put(id, new Board(id, name, token, site, CITY_AREAS.get(id),
                List.copyOf(deliveries), hunts(firstRefresh, targets)));
    }

    private static void tribe(int n, String name, Position pos, int first, int monster) {
        int[] ids = {
            101243, 101251, 101245, 101246, 101244, 101250, 101249, 101248, 101247, 101252, 101253,
            101254, 101255
        };
        int[] requests = new int[12];
        for (int i = 0; i < 3; i++) {
            int index = (2 * (n - 1) + i) % ids.length;
            requests[4 * i] = 1001 + index;
            requests[4 * i + 2] = ids[index];
            requests[4 * i + 3] = index < 5 ? 10 : 5;
        }
        add(
                60 + n, name, 318 + n, pos, requests, first, first, monster, first + 1, monster,
                first + 2, monster);
    }

    static {
        add(
                1,
                "Mondstadt",
                315,
                new Position(2772, 292, -1608),
                new int[] {
                    1061, 7070101, 100057, 3, 1062, 7070001, 100012, 10, 1063, 7070201, 100017, 10
                },
                1,
                10006,
                21020101,
                20001,
                22010101,
                30001,
                24010101);
        add(
                2,
                "Liyue",
                317,
                new Position(733, 205, 266),
                new int[] {
                    1072, 7170001, 100029, 3, 1077, 7170501, 110011, 2, 1078, 7170601, 110005, 2
                },
                13,
                10006,
                21020101,
                20002,
                22010201,
                30002,
                24010101);
        add(
                3,
                "Inazuma",
                314,
                new Position(-3533, 201, -3110),
                new int[] {
                    1207, 7271301, 100016, 15, 1208, 7271401, 100062, 8, 1209, 7271501, 101202, 5
                },
                25,
                13001,
                22010201,
                23001,
                21020701,
                33001,
                21020801);
        add(
                4,
                "Sumeru",
                316,
                new Position(-546, 223, 3256),
                new int[] {
                    1401, 7365301, 100061, 8, 1402, 7365401, 101218, 10, 1403, 7365701, 101002, 5
                },
                37,
                14001,
                22010101,
                24001,
                24010101,
                34001,
                24030201);
        add(
                5,
                "Fontaine",
                318,
                new Position(3781, 476, 4812),
                new int[] {
                    1601, 7465101, 101236, 5, 1602, 7465201, 110004, 3, 1603, 7465501, 100078, 8
                },
                61,
                15001,
                22010201,
                25001,
                23020101,
                35001,
                23050101);
        // HuntingRefresh triples, HuntingRegion circles and the first safe destination
        // point from scene 3. Fontaine's destination scripts are absent, so use the centers.
        rotate(1, 4, new Position(1385.6f, 242.3f, -1523.7f), 120, new Position(1394, 235, -1548),
                10009, 21020201, 20002, 22010201, 30004, 24010201);
        rotate(1, 7, new Position(2198, 249, -1627.2f), 120, new Position(2175, 248, -1609),
                10014, 22010101, 20015, 21020201, 30003, 24010101);
        rotate(2, 16, new Position(386.9f, 174.5f, 854.8f), 120, new Position(401, 181, 876),
                10012, 21020301, 20004, 26030101, 30008, 21020501);
        rotate(2, 19, new Position(1621.6f, 287, 412), 120, new Position(1687, 282, 327),
                10019, 22010301, 20001, 22010101, 30005, 24010201);
        rotate(3, 28, new Position(-2877, 199, -4275), 90, new Position(-2846, 201, -4288),
                13004, 21020201, 23006, 24010101, 33003, 25100101);
        rotate(3, 31, new Position(-3507, 200, -2794), 110, new Position(-3511, 207, -2805),
                13003, 22010301, 23005, 22010401, 33006, 25100201);
        rotate(4, 40, new Position(-1014, 271, 3887), 90, new Position(-1011, 270, 3888),
                14002, 21020201, 24002, 22050201, 34005, 25310101);
        rotate(4, 43, new Position(-698, 206, 2768), 90, new Position(-697, 207, 2767),
                14003, 25310301, 24007, 23020101, 34010, 24010301);
        rotate(5, 64, new Position(4028, 440, 4533), 70, new Position(4028, 440, 4533),
                15003, 21020201, 25006, 24010101, 35002, 24065801);
        rotate(5, 67, new Position(2724, 446, 4090), 70, new Position(2724, 446, 4090),
                15005, 22010301, 25004, 24060801, 35011, 24010301);

        tribe(1, "Scions of the Canopy", new Position(-2198, 250, 7736), 1001, 21020801);
        tribe(2, "People of the Springs", new Position(-1669, 59, 8264), 2001, 25510401);
        tribe(3, "Children of Echoes", new Position(-2488, 239, 9012), 3001, 23020101);
        tribe(4, "Masters of the Night-Wind", new Position(-1224, 205, 9922), 7001, 25510801);
        tribe(5, "Flower-Feather Clan", new Position(-1817, 180, 9806), 8001, 24090101);
        tribe(6, "Collective of Plenty", new Position(-2179, 216, 9834), 11001, 25511101);
        // These regions have stage-based systems, so provide local deliveries and camp encounters.
        add(
                7,
                "Nod-Krai",
                0,
                new Position(2047, 269, 9408),
                new int[] {1, 0, 100001, 5, 2, 0, 100012, 5, 3, 0, 101002, 5},
                1,
                1,
                23080201,
                2,
                23079101,
                3,
                23076101);
        add(
                8,
                "Snezhnaya",
                0,
                new Position(8982, 201, 3477),
                new int[] {1, 0, 100011, 5, 2, 0, 100012, 5, 3, 0, 101003, 5},
                1,
                1,
                26310701,
                2,
                26310801,
                3,
                20090101);
    }

    private ReputationBoard() {}

    public static Board get(int id) {
        return BOARDS.get(id);
    }

    public static Collection<Board> all() {
        return Collections.unmodifiableCollection(BOARDS.values());
    }
}
