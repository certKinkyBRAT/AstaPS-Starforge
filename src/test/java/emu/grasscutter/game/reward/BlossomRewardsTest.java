package emu.grasscutter.game.reward;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.data.ItemIdRegistry;
import emu.grasscutter.game.drop.YamlLootTables;
import java.io.IOException;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.Test;

class BlossomRewardsTest {
    private static RewardConfiguration rewards() throws IOException {
        var items =
                new ItemIdRegistry(
                        Map.of(
                                101, "Character EXP",
                                102, "Adventure EXP",
                                105, "Companionship EXP",
                                201, "Primogem",
                                202, "Mora",
                                104001, "Wanderer's Advice",
                                104002, "Adventurer's Experience",
                                104003, "Hero's Wit",
                                104013, "Mystic Enhancement Ore"));
        String yaml = RewardConfiguration.readBundled("loot.yaml");
        assertFalse(yaml.contains("revelation_"), "Blossom rewards must not use loot.yaml");
        var loot = YamlLootTables.parse("{}", items::resolve);
        String selectors = RewardConfiguration.readBundled("blossoms.lcss");
        assertEquals(1, selectors.lines().filter(line -> line.equals("blossom {")).count());
        assertEquals(
                1,
                selectors
                        .lines()
                        .filter(line -> line.equals("blossom[type=\"wealth\"] {"))
                        .count());
        assertEquals(
                1,
                selectors
                        .lines()
                        .filter(line -> line.equals("blossom[type=\"revelation\"] {"))
                        .count());
        assertEquals(
                20,
                selectors.lines().filter(line -> line.stripLeading().startsWith("&[WR=")).count());
        assertEquals(
                0,
                selectors
                        .lines()
                        .filter(line -> line.stripLeading().startsWith("&[type="))
                        .count());
        var warnings = new java.util.ArrayList<String>();
        assertEquals(21, RewardCssParser.parse(selectors, warnings::add).size());
        assertTrue(warnings.isEmpty(), warnings.toString());
        assertFalse(selectors.contains("astaps.loot."));
        return new RewardConfiguration(loot, CssRewards.parse(selectors, items, loot));
    }

    @Test
    void allRegionsAndWorldLevelsUseIndependentPaymentRolls() throws IOException {
        var config = rewards();
        int[] mora = {12000, 25000, 50000, 75000, 100000, 125000, 150000, 175000, 200000, 225000};
        int[] factor = {5,5,7,7,10,10,14,14};
        for (int city=1; city<=8; city++) for (int wl=0; wl<=9; wl++) {
            for (String kind : java.util.List.of("wealth", "revelation")) {
                for (int rolls=1; rolls<=3; rolls++) {
                    var rng = new Random(33);
                    var expected = new java.util.HashMap<Integer,Integer>();
                    for (int i=0;i<rolls;i++) {
                        config.rollBlossom(kind,wl,1,rng,city)
                                .forEach((k,v)->expected.merge(k,v,Integer::sum));
                    }
                    var result = config.rollBlossom(kind,wl,rolls,new Random(33),city);
                    assertEquals(expected, result);
                    assertEquals(600*rolls,result.get(102));
                    assertFalse(result.containsKey(104013));
                    if(kind.equals("wealth")) {
                        assertEquals(mora[wl]*factor[city-1]*rolls/4, result.get(202));
                    } else {
                        assertFalse(result.containsKey(202));
                        if (wl<4) assertFalse(result.containsKey(104003));
                        if (wl>1) assertFalse(result.containsKey(104001));
                    }
                }
            }
        }
    }

    @Test
    void successfulQuantityRangesAndDropRates() throws IOException {
        var config = rewards();
        var rng = new Random(391);
        for(int city=1; city<=8; city+=2) {
            int factor = new int[]{5,7,10,14}[city/2];
            int low = new int[]{25,50,51,80}[city/2];
            int high = new int[]{25,50,90,140}[city/2];
            int[] hits = new int[4];
            int both=0;
            for(int trial=0;trial<5000;trial++){
                var result = new java.util.HashMap<>(config.rollBlossom("wealth",9,1,rng,city));
                result.putAll(config.rollBlossom("revelation",9,1,rng,city));
                if(result.containsKey(104002)&&result.containsKey(104003)) both++;
                int index=0;
                for(int[] row : new int[][]{{201,20,40},{101003,8,12},{104002,6,7},{104003,7,8}}){
                    var got=result.get(row[0]);
                    if(got!=null) {
                        hits[index]++;
                        if (row[0] == 201) assertTrue(got >= low && got <= high);
                        else assertTrue(got>=row[1]*factor/4 && got<=row[2]*factor/4);
                    }
                    index++;
                }
            }
            int primo = city == 7 ? 85 : 75;
            int revelation = new int[]{50,60,75,85}[city/2];
            assertEquals(primo * 50, hits[0], 150);
            for (int k = 1; k <= 3; k++) assertEquals(revelation * 50, hits[k], 150);
            assertEquals(revelation * revelation / 2, both, 150);
        }
    }

    @Test
    void exactChancesAndBothRangeEndpointsAcrossWorldLevels() throws IOException {
        var config = rewards();
        for (int city = 1; city <= 8; city++) {
            int tier = (city - 1) / 2;
            for (int wl : new int[]{0, 1, 2, 3, 9}) {
                for (int i = 0; i < 100; i++) {
                    int roll = i;
                    var rng = new Random() {
                        @Override public int nextInt(int bound) { assertEquals(100, bound); return roll; }
                        @Override public int nextInt(int origin, int bound) {
                            return roll % 2 == 0 ? origin : bound - 1;
                        }
                    };
                    var wealth = config.rollBlossom("wealth", wl, 1, rng, city);
                    int[] amounts = i % 2 == 0 ? new int[]{25,50,51,80} : new int[]{25,50,90,140};
                    assertEquals(i < (tier == 3 ? 85 : 75) ? amounts[tier] : 0, wealth.getOrDefault(201,0));
                    var books = config.rollBlossom("revelation", wl, 1, rng, city);
                    boolean hit = i < new int[]{50,60,75,85}[tier];
                    assertEquals(hit, books.containsKey(101003));
                    assertEquals(hit, books.containsKey(104002));
                    assertEquals(hit && wl >= 4, books.containsKey(104003));
                    assertEquals(wl <= 1 && i < 30 + tier * 5, books.containsKey(104001));
                }
            }
        }
    }

    @Test
    void worldLevelRangesPreserveFriendshipTierBoundaries() throws IOException {
        var config = rewards();
        for (int wl : new int[] {0, 1, 4, 5, 9}) {
            int expected = wl == 0 ? 10 : wl <= 4 ? 15 : 20;
            assertEquals(expected, config.rollBlossom("wealth", wl, 1, new Random(1)).get(105));
            assertEquals(expected, config.rollBlossom("revelation", wl, 1, new Random(1)).get(105));
        }
    }

    @Test
    void missingTypeOrWorldLevelCannotGrantCommonExperienceOnly() throws IOException {
        var config = rewards();
        for (var attrs :
                java.util.List.of(
                        Map.of("type", "wealth", "WR", 10),
                        Map.of("type", "revelation", "WR", -1),
                        Map.of("type", "other", "WR", 4),
                        Map.of("WR", 4),
                        Map.of("kind", "wealth", "WR", 4))) {
            assertThrows(
                    RuntimeException.class,
                    () -> config.roll("blossom", attrs, new Random(1)),
                    attrs.toString());
        }
        assertThrows(
                IllegalArgumentException.class,
                () -> config.rollBlossom("wealth", 10, 1, new Random(1)));
        assertThrows(
                IllegalStateException.class,
                () -> config.rollBlossom("unknown", 5, 1, new Random(1)));
    }
}
