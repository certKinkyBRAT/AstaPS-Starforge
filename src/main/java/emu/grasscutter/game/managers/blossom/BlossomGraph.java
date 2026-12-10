package emu.grasscutter.game.managers.blossom;

import emu.grasscutter.data.excels.BlossomCampData;
import java.util.*;

/** The native per-city camp graph, including section starts and directed successors. */
final class BlossomGraph {
    static final class CampNode {
        final int campId;
        final CityGraph graph;
        final List<CampNode> next = new ArrayList<>();
        BlossomManager.Blossom blossom;

        CampNode(int campId, CityGraph graph) {
            this.campId = campId;
            this.graph = graph;
        }
    }

    static final class CityGraph {
        // A circuit through the twelve 7.2 Natlan sections using only authored exits.
        private static final List<Integer> NATLAN_SECTIONS = List.of(
                4020, 4021, 4034, 4031, 4032, 4022, 4033, 4038, 4039, 4028, 4037, 4027);

        final int cityId;
        private final boolean rotateSections;
        final Map<Integer, CampNode> nodes = new HashMap<>();
        final List<CampNode> initialCamps;

        CityGraph(
                int cityId, Collection<BlossomCampData> authored, Collection<Integer> nativeTypes) {
            this.cityId = cityId;
            rotateSections = cityId == 4 || cityId == 6 || cityId == 7 || cityId == 8;
            var sections = new HashMap<Integer, CampNode>();

            for (var data : authored) {
                if (data.getCityId() != cityId) continue;
                var node = new CampNode(data.getId(), this);
                nodes.put(data.getId(), node);

                if (data.getRefreshTypeVec() == null
                        || !data.getRefreshTypeVec().containsAll(nativeTypes)) continue;
                sections.merge(data.getSectionId(), node, (a, b) -> a.campId < b.campId ? a : b);
            }

            for (var data : authored) {
                if (data.getCityId() != cityId) continue;
                var node = nodes.get(data.getId());
                var nextIds = data.getNextCampIdVec();
                if (nextIds == null) continue;
                for (int nextId : nextIds) {
                    var successor = nodes.get(nextId);
                    if (successor != null) node.next.add(successor);
                }
            }
            // Sumeru, Nod-Krai and Snezhnaya section ends can lead back to earlier camps. Prefer the next
            // authored route in camp order, wrapping after the last section.
            if (rotateSections) {
                for (var node : nodes.values()) {
                    node.next.sort(Comparator
                            .comparing((CampNode next) -> next.campId <= node.campId)
                            .thenComparingInt(next -> next.campId));
                }
            }
            if (cityId == 6) {
                for (var data : authored) {
                    if (data.getCityId() != cityId) continue;
                    int index = NATLAN_SECTIONS.indexOf(data.getSectionId());
                    if (index < 0) continue;
                    int nextSection = NATLAN_SECTIONS.get((index + 1) % NATLAN_SECTIONS.size());
                    var preferred = sections.get(nextSection);
                    var exits = nodes.get(data.getId()).next;
                    if (exits.remove(preferred)) exits.addFirst(preferred);
                }
            }
            initialCamps = List.copyOf(sections.values());
        }

        /** Collect reachable successors in rotation order, excluding the cleared camp. */
        List<CampNode> findNextCamps(CampNode cleared) {
            var queue = new ArrayDeque<>(cleared.next);
            var visited = new HashSet<CampNode>();
            visited.add(cleared);
            var candidates = new ArrayList<CampNode>();
            while (!queue.isEmpty()) {
                var node = queue.removeFirst();
                if (!visited.add(node)) continue;
                candidates.add(node);
                if (rotateSections) {
                    // Continue down this route if its first worktop is occupied.
                    for (var next : node.next.reversed()) queue.addFirst(next);
                } else {
                    queue.addAll(node.next);
                }
            }
            return candidates;
        }
    }
}
