package emu.grasscutter.game.managers.blossom;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.BlossomCampData;
import emu.grasscutter.data.excels.BlossomRefreshExcelConfigData;
import emu.grasscutter.data.excels.CityData;
import emu.grasscutter.game.managers.blossom.BlossomGraph.CityGraph;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class BlossomGraphTest {
    private static final Gson JSON = new Gson();

    private static BlossomCampData camp(int id, int city, int section, int... next) {
        return JSON.fromJson(
                "{\"id\":"
                        + id
                        + ",\"cityId\":"
                        + city
                        + ",\"sectionId\":"
                        + section
                        + ",\"refreshTypeVec\":[1,3],\"nextCampIdVec\":"
                        + JSON.toJson(java.util.Arrays.stream(next).boxed().toList())
                        + "}",
                BlossomCampData.class);
    }

    @Test
    void sumeruLeavesTheForestAndSkipsAnOccupiedDesertEntrance() {
        var graph = new CityGraph(4, List.of(
                camp(404001001, 4, 4001, 404006005),
                camp(404006005, 4, 4006, 404001001, 404007001),
                camp(404007001, 4, 4007, 404007002),
                camp(404007002, 4, 4007, 404001001)), Set.of(1, 3));
        assertEquals(List.of(404007001, 404007002, 404001001),
                graph.findNextCamps(graph.nodes.get(404006005)).stream().map(node -> node.campId).toList());
    }
    @Test
    void natlanLeavesTheToyacAndBasinLoopEvenWhenEasybreezeHeadIsOccupied() {
        var graph = new CityGraph(6, List.of(
                camp(22001, 6, 4022, 22002), camp(22002, 6, 4022, 33001),
                camp(33001, 6, 4033, 33004), camp(33004, 6, 4033, 22001, 38001),
                camp(38001, 6, 4038, 38002), camp(38002, 6, 4038)), Set.of(1, 3));
        var next = graph.findNextCamps(graph.nodes.get(33004));
        assertEquals(List.of(38001, 38002, 22001, 22002, 33001),
                next.stream().map(node -> node.campId).toList());
    }
    @Test
    void snezhnayaVisitsAllFourRoutesWithAnySingleCampOccupied() {
        var starts = List.of(808001001, 808002001, 808003001, 808006001);
        var rows = new java.util.ArrayList<BlossomCampData>();
        for (int head : starts) {
            rows.add(camp(head, 8, head, head + 1));
            rows.add(camp(head + 1, 8, head, head + 2));
            rows.add(camp(head + 2, 8, head, starts.stream().filter(id -> id != head).mapToInt(i -> i).toArray()));
        }
        var graph = new CityGraph(8, rows, Set.of(1, 3));
        for (var parked : graph.nodes.values()) {
            for (var start : graph.nodes.values()) {
                if (start == parked) continue;
                var current = start;
                var visited = new java.util.HashSet<Integer>();
                while (visited.add(current.campId)) {
                    current = graph.findNextCamps(current).stream().filter(n -> n != parked).findFirst().orElseThrow();
                }
                assertEquals(11, visited.size());
                assertSame(start, current);
            }
        }
    }
    @Test
    void nodKraiVisitsEveryAvailableCampWithEitherFlowerParked() {
        var rows = new java.util.ArrayList<BlossomCampData>();
        int[] lengths = {4, 4, 4, 3, 4};
        int[][] exits = {{20, 30}, {10, 30}, {10, 20, 40}, {50}, {10, 20, 30, 40}};
        for (int section = 0; section < lengths.length; section++) {
            int start = (section + 1) * 10;
            for (int i = 0; i < lengths[section]; i++) {
                int id = start + i;
                rows.add(camp(id, 7, section, i + 1 == lengths[section] ? exits[section] : new int[]{id + 1}));
            }
        }
        var graph = new CityGraph(7, rows, Set.of(1, 3));
        for (var parked : graph.nodes.values()) {
            var current = graph.nodes.values().stream().filter(n -> n != parked).findFirst().orElseThrow();
            var seen = new java.util.HashSet<Integer>();
            while (seen.add(current.campId)) {
                current = graph.findNextCamps(current).stream().filter(n -> n != parked).findFirst().orElseThrow();
            }
            assertEquals(18, seen.size(), "Parked camp " + parked.campId);
        }
    }
    @Test
    void successorTraversalHandlesBranchesAndCyclesOnce() {
        var graph =
                new CityGraph(
                        1,
                        List.of(
                                camp(100, 1, 10, 101, 102),
                                camp(101, 1, 10, 103),
                                camp(102, 1, 10, 103),
                                camp(103, 1, 10, 100),
                                camp(200, 2, 20, 201)),
                        Set.of(1, 3));
        assertEquals(List.of(100), graph.initialCamps.stream().map(n -> n.campId).toList());
        assertEquals(
                List.of(101, 102, 103),
                graph.findNextCamps(graph.nodes.get(100)).stream().map(n -> n.campId).toList());
        assertFalse(graph.nodes.containsKey(200));
    }

    @Test
    void initialCampsContainOneHeadPerSection() {
        var graph =
                new CityGraph(
                        1,
                        List.of(camp(200, 1, 20), camp(101, 1, 10), camp(100, 1, 10)),
                        Set.of(1, 3));
        assertEquals(
                Set.of(100, 200),
                graph.initialCamps.stream()
                        .map(n -> n.campId)
                        .collect(java.util.stream.Collectors.toSet()));
    }

    @Test
    void regionBlossomsFollowBothAuthoredRankAndAreaRequirements() {
        var refresh =
                JSON.fromJson(
                        """
                        {"cityId":83,"refreshCondVec":[
                          {"type":"BLOSSOM_REFRESH_COND_PLAYER_LEVEL_EQUAL_GREATER","param":[18]},
                          {"type":"BLOSSOM_REFRESH_COND_UNLOCK_ANY_AREA_IN_CITY","param":[83]}, {}, {}]}
                        """,
                        BlossomRefreshExcelConfigData.class);
        var city = new CityData();
        city.setAreaIdVec(List.of(801, 802));
        var previous = GameData.getCityDataMap().put(83, city);
        try {
            assertFalse(BlossomManager.refreshEligible(refresh, 17, Set.of(801)));
            assertFalse(BlossomManager.refreshEligible(refresh, 18, Set.of(803)));
            assertTrue(BlossomManager.refreshEligible(refresh, 18, Set.of(802)));
        } finally {
            if (previous == null) GameData.getCityDataMap().remove(83);
            else GameData.getCityDataMap().put(83, previous);
        }
    }
}
