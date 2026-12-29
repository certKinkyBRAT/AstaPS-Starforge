package emu.grasscutter.game.world;

import static org.junit.jupiter.api.Assertions.*;
import static emu.grasscutter.game.world.NodKraiExploration.*;
import static emu.grasscutter.scripts.constants.ScriptGadgetState.ChestLocked;

import emu.grasscutter.net.proto.AbilityControlBlockOuterClass.AbilityControlBlock;
import emu.grasscutter.scripts.data.*;
import java.util.*;
import org.junit.jupiter.api.Test;

class NodKraiExplorationTest {
    private SceneGroup group(int id) {
        var g = SceneGroup.of(id);
        g.suites = List.of(new SceneSuite());
        g.monsters = new HashMap<>();
        g.npcs = new HashMap<>();
        g.triggers = new HashMap<>();
        g.regions = new HashMap<>();
        g.gadgets = new HashMap<>();
        g.variables = List.of();
        return g;
    }

    @Test void preserveScriptsTrialsAndCustomLoot() {
        var g = group(133601158);
        NatlanExploration.add(g, 158010, 70220226, new Position());
        var search = NatlanExploration.add(g, 158012, 70210101, new Position());
        search.drop_tag = "custom";
        g.suites.getFirst().triggers = List.of("EVENT");
        prepare(3, g);
        assertFalse(g.nodKrai);
        g.suites.getFirst().triggers = List.of();
        g.timeTrial = true;
        prepare(3, g);
        assertFalse(g.nodKrai);
        g.timeTrial = false;
        prepare(4, g);
        assertFalse(g.nodKrai);
        prepare(3, g);
        int size = g.gadgets.size();
        prepare(3, g);
        assertEquals(size, g.gadgets.size());
        assertEquals("custom", search.drop_tag);
        assertEquals(Set.of(158010), g.nodTargets);
        assertTrue(reward(g.gadgets.get(158009)));
        assertTrue(g.gadgets.get(158009).isOneoff);
    }

    @Test void guardAndPuzzleBothRequiredInEitherOrder() {
        var g = group(133601111);
        NatlanExploration.add(g, 1, 70211111, new Position()).state = ChestLocked;
        NatlanExploration.add(g, 2, 70331578, new Position());
        NatlanExploration.add(g, 3, 70331578, new Position());
        g.campChestGuards = Set.of(4, 5);
        prepare(3, g);
        for (boolean first : List.of(true, false)) {
            var state = new SceneGroupInstance();
            state.setLuaGroup(g);
            var vars = state.getCachedVariables();
            assertFalse(state.defeatChestGuard(6));
            assertTrue(state.defeatChestGuard(4));
            assertFalse(state.defeatChestGuard(4));
            if (first) state.defeatChestGuard(5);
            vars.put(key(2), 1);
            assertFalse(solved(g, vars));
            assertFalse(unlocked(state));
            vars.put(key(3), 1);
            assertTrue(solved(g, vars));
            vars.put(DONE, 1);
            assertEquals(first, unlocked(state));
            if (!first) state.defeatChestGuard(5);
            assertTrue(unlocked(state));
        }
    }

    @Test void standaloneRelayAndLightTargets() {
        var g = group(133601053);
        NatlanExploration.add(g, 1, 70331577, new Position());
        NatlanExploration.add(g, 2, 70331578, new Position());
        prepare(3, g);
        assertEquals(Set.of(2), g.nodTargets);
        assertTrue(barrier(g.gadgets.get(1).gadget_id));
        assertTrue(g.gadgets.values().stream().anyMatch(t -> t.gadget_id == RED));
        assertTrue(g.gadgets.values().stream().anyMatch(t -> t.gadget_id == BLUE));
        assertTrue(Kuuvahki.needsLight(73070024));
        assertFalse(Kuuvahki.needsLight(73045085));
    }

    @Test void attractionClampsAndRepulsionPreservesHeight() {
        var object = new Position(1, 4, 0);
        var p = new Position();
        assertEquals(0f, Kuuvahki.shift(object, p, 1, -1).getX());
        assertEquals(3f, Kuuvahki.shift(object, p, -1, -1).getX());
        assertEquals(4f, Kuuvahki.shift(object, p, 1, 1).getY());
        assertEquals(1f, Kuuvahki.shift(object, p, 0, -1).getX());
        assertEquals(1f, object.getX());
    }

    @Test void sixLocalVaultKeysAndDistinctRewardSlots() {
        Set<Integer> seals = new HashSet<>();
        for (var v : NodKraiVault.values()) {
            assertTrue(seals.add(v.seal));
            var g = group(v.group);
            NatlanExploration.add(g, v.config, v.gate, new Position());
            assertFalse(v.ready(g));
            v.prepare(g);
            assertTrue(v.ready(g));
            Set<Integer> items = new HashSet<>();
            assertEquals(105006, v.item(v.dustSlot(), NodKraiVault.DUST));
            for (int n = 0; n < 10; n++) {
                var slot = g.gadgets.get(v.firstSlot() + n);
                assertEquals(ChestLocked, slot.state);
                assertTrue(slot.isOneoff);
                assertTrue(items.add(v.item(slot.config_id, slot.gadget_id)));
            }
            assertThrows(IllegalArgumentException.class, () -> v.item(v.config, v.gate));
            g.gadgets.get(v.dustSlot()).drop_tag = "custom";
            assertFalse(v.ready(g));
        }
        assertEquals(6, seals.size());
    }

    @Test void compassAndPlacementIndex() {
        var sites = NodKraiLocations.SITES;
        assertEquals(546, sites.size());
        assertEquals(192, sites.stream().filter(s -> s.gadget() == NodKraiLocations.OCULUS).count());
        for (var s : sites) {
            assertSame(s, NodKraiLocations.site(s.group(), s.config()));
            assertTrue(s.area() >= 70 && s.area() <= 75);
        }
        assertEquals(70, MISSING.size());
        MISSING.forEach((id, entry) -> assertNotNull(NodKraiLocations.site(id, entry.reward())));
        assertEquals(0, NodKraiLocations.limit(0));
        assertEquals(100, NodKraiLocations.limit(1));
        assertEquals(250, NodKraiLocations.limit(3));
        assertEquals(Integer.MAX_VALUE, NodKraiLocations.limit(5));
    }

    @Test void regionalAbilitiesAreScopedAndNeverDuplicated() {
        assertEquals(0, NodKraiAbilities.profile(69));
        assertEquals(70, NodKraiAbilities.profile(72));
        assertEquals(73, NodKraiAbilities.profile(75));
        for (int profile : List.of(70, 73, 76)) {
            for (boolean team : List.of(false, true)) {
                var block = AbilityControlBlock.newBuilder();
                NodKraiAbilities.append(0, block, team);
                assertEquals(0, block.getAbilityEmbryoListCount());
                NodKraiAbilities.append(profile, block, team);
                int n = block.getAbilityEmbryoListCount();
                assertTrue(n > 0);
                NodKraiAbilities.append(profile, block, team);
                assertEquals(n, block.getAbilityEmbryoListCount());
                for (int i = 0; i < n; i++) assertEquals(i + 1, block.getAbilityEmbryoList(i).getAbilityId());
            }
        }
    }
}
