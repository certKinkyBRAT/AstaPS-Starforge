package emu.grasscutter.game.managers.blossom;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.game.managers.blossom.BlossomGraph.*;
import emu.grasscutter.game.managers.blossom.BlossomManager.*;
import emu.grasscutter.game.world.Position;
import emu.grasscutter.net.proto.GadgetInteractReqOuterClass.GadgetInteractReq;
import emu.grasscutter.net.proto.InterOpTypeOuterClass.InterOpType;
import emu.grasscutter.net.proto.ResinCostTypeOuterClass.ResinCostType;
import emu.grasscutter.scripts.ScriptLoader;
import emu.grasscutter.scripts.constants.EventType;
import emu.grasscutter.scripts.data.SceneGadget;
import emu.grasscutter.scripts.data.SceneGroup;
import emu.grasscutter.scripts.data.SceneSuite;
import emu.grasscutter.scripts.data.SceneTrigger;
import emu.grasscutter.scripts.serializer.LuaSerializer;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.luaj.vm2.*;

import java.util.List;
import java.util.Set;

@ExtendWith(ServerResourceFixture.class)
class BlossomNativeEncounterTest {
    private static BlossomActivity encounter() {
        var graph = new CityGraph(1, List.of(), Set.of(1, 3));
        var camp = new CampNode(101001001, graph);
        camp.blossom = new Blossom(Blossom.Type.REVELATION, 0);
        return new BlossomActivity(null, camp);
    }

    private static SceneGadget reward(boolean enabled) {
        var lua = new LuaTable();
        lua.set("config_id", LuaValue.valueOf(1006));
        lua.set("is_blossom_chest", LuaValue.valueOf(enabled));
        return new LuaSerializer().toObject(SceneGadget.class, lua);
    }

    @Test
    void restoredDesertEncounterHasBothAreaGatedWorktopsAndItsTwoSerpentWaves() throws Exception {
        ScriptLoader.init();
        var group = SceneGroup.of(133313330).load(3);
        var worktops = group.getSuiteByIndex(1).sceneGadgets;
        assertEquals(List.of(70360056, 70360057), worktops.stream().map(g -> g.gadget_id).toList());
        assertTrue(worktops.stream().allMatch(g -> g.area_id == 32));
        assertEquals(List.of(28061501, 28061501, 28061501),
                group.getSuiteByIndex(2).sceneMonsters.stream().map(m -> m.monster_id).toList());
        assertEquals(List.of(26100501, 28061501),
                group.getSuiteByIndex(3).sceneMonsters.stream().map(m -> m.monster_id).toList());
    }
    @Test
    void nativeLuaCompletionMakesRewardClaimable() {
        var activity = encounter();
        assertEquals(1, activity.scheduleState());
        activity.beginNative(2);
        assertEquals(2, activity.scheduleState());
        assertFalse(activity.addNativeProgress());
        assertTrue(activity.addNativeProgress());
        assertFalse(activity.addNativeProgress());
        var marker = reward(true);
        assertTrue(marker.is_blossom_chest);
        assertTrue(activity.completeFromLua(marker));
        assertEquals(3, activity.scheduleState());
        assertTrue(activity.rewardReady());
        assertFalse(activity.completeFromLua(marker));
    }

    @Test
    void unmarkedLuaGadgetCannotCompleteEncounter() {
        var activity = encounter();
        activity.beginNative(1);
        assertTrue(activity.addNativeProgress());
        assertFalse(activity.completeFromLua(reward(false)));
        assertEquals(2, activity.scheduleState());
        assertFalse(activity.rewardReady());
    }

    @Test
    void importedCampKeepsItsRosterOutOfTheInitialSuite() throws Exception {
        ScriptLoader.init();
        var bindings = ScriptLoader.getEngine().createBindings();
        ScriptLoader.evalSource(
                "imported camp fixture",
                """
                monsters = { { config_id = 343001, monster_id = 25503201,
                               pos = {x = 4, y = 5, z = 6}, level = 42 } }
                gadgets = { { config_id = 343007, gadget_id = 70360056,
                              pos = {x = 1, y = 2, z = 3}, rot = {x = 0, y = 0, z = 0} } }
                """,
                bindings);
        ImportedBlossomEncounter.complete(3, 133520343, bindings);
        var serializer = ScriptLoader.getSerializer();
        var suites = serializer.toList(SceneSuite.class, bindings.get("suites"));
        assertEquals(List.of(343007, 343008), suites.getFirst().gadgets);
        assertTrue(suites.getFirst().monsters.isEmpty());
        assertEquals(4, suites.get(1).monsters.size());
        assertEquals(5, suites.get(2).monsters.size());
        assertEquals(343001, suites.get(1).monsters.getFirst());
        var monsters = serializer.toList(emu.grasscutter.scripts.data.SceneMonster.class, bindings.get("monsters"));
        assertEquals(42, monsters.getFirst().level);
        assertEquals(4, monsters.getFirst().pos.getX());
        var triggers = serializer.toList(SceneTrigger.class, bindings.get("triggers"));
        assertEquals(
                List.of(
                        EventType.EVENT_SELECT_OPTION,
                        EventType.EVENT_ANY_MONSTER_DIE,
                        EventType.EVENT_BLOSSOM_PROGRESS_FINISH),
                triggers.stream().map(SceneTrigger::getEvent).toList());
        var gadgets = serializer.toList(SceneGadget.class, bindings.get("gadgets"));
        assertEquals(343009, gadgets.get(2).config_id);
        assertTrue(gadgets.get(2).is_blossom_chest);
    }

    @Test
    void flowerInteractionRequiresAConfirmedPaymentChoice() {
        var request = GadgetInteractReq.newBuilder().setGadgetEntityId(10);
        assertFalse(BlossomManager.isClaimFinish(request.build()));
        request.setResinCostType(ResinCostType.ResinCostType_FRAGILE);
        assertFalse(
                BlossomManager.isClaimFinish(
                        request.setOpType(InterOpType.InterOpType_INTER_OP_START).build()));
        assertTrue(
                BlossomManager.isClaimFinish(
                        request.setOpType(InterOpType.InterOpType_INTER_OP_FINISH).build()));
        assertTrue(
                BlossomManager.isClaimFinish(
                        request.setResinCostType(ResinCostType.ResinCostType_HCOIN).build()));
        assertEquals(
                new ClaimCost(3, 107009, 1),
                BlossomManager.claimCost(ResinCostType.ResinCostType_MATERIAL, 0, 1));
        assertEquals(
                new ClaimCost(3, 201, 50),
                BlossomManager.claimCost(ResinCostType.ResinCostType_HCOIN, 0, 1));
    }

    @Test
    void missingSnezhnayaScriptLoadsBothFlowerTypesAndTwoAuthoredWaveRosters() throws Exception {
        ScriptLoader.init();
        var group = SceneGroup.of(133708036).load(3);
        assertTrue(BlossomManager.hasEncounter(group));
        assertEquals(List.of(36007, 36008), group.getSuiteByIndex(1).gadgets);
        assertTrue(group.getSuiteByIndex(1).monsters.isEmpty());
        assertEquals(
                List.of(25131001, 25131401, 25131601),
                group.getSuiteByIndex(2).sceneMonsters.stream().map(m -> m.monster_id).toList());
        assertEquals(
                List.of(25131201, 25131201, 25131601),
                group.getSuiteByIndex(3).sceneMonsters.stream().map(m -> m.monster_id).toList());
        assertTrue(group.gadgets.get(36009).is_blossom_chest);
        assertEquals(7683.596, group.gadgets.get(36007).pos.getX(), 0.001);
    }

    @Test
    void bothFontaineRoutesHavePlayableFirstSuccessors() throws Exception {
        ScriptLoader.init();
        for (int groupId : List.of(133403313, 133412177)) {
            var group = SceneGroup.of(groupId).load(3);
            assertTrue(BlossomManager.hasEncounter(group));
            assertEquals(
                    List.of(70360056, 70360057),
                    group.getSuiteByIndex(1).sceneGadgets.stream()
                            .map(gadget -> gadget.gadget_id)
                            .toList());
            assertEquals(2, group.getSuiteByIndex(2).sceneMonsters.size());
            assertEquals(2, group.getSuiteByIndex(3).sceneMonsters.size());
        }
    }

    @ParameterizedTest
    @CsvSource({
        "133403314, 314009, 2423.7246, 441.2353, 4567.9688",
        "133403330, 330009, 2446.9133, 517.2361, 4160.0283",
        "133403332, 332009, 2224.532, 439.98477, 4291.4043",
        "133408594, 594007, 4911.0386, 442.42346, 4577.9517",
        "133501647, 647009, -1568.8213, 128.91356, 8652.413",
        "133501648, 648009, -1539.6573, 145.79912, 8733.856",
        "133501649, 649009, -1373.7057, 145.23715, 8607.158",
        "133501735, 735009, -2097.2385, 346.88345, 8286.269",
        "133501737, 737009, -2993.695, 200.94461, 8352.274",
        "133501738, 738009, -3026.7905, 201.59047, 8500.604",
        "133501739, 739009, -3026.5374, 200.86205, 8592.332",
        "133504271, 271009, -1746.145, 132.40334, 7954.208",
        "133504341, 341009, -1629.494, 143.61833, 7919.9478",
        "133504368, 368009, -1583.0503, 165.44096, 7844.6265",
        "133504637, 637009, -1049.5835, 199.99742, 9902.283",
        "133504646, 646009, -927.7612, 199.8934, 9940.983",
        "133504647, 647009, -842.71155, 199.95786, 9981.117",
        "133508422, 422009, -770.6754, 199.00482, 9465.05",
        "133508424, 424009, -1506.7621, 205.09041, 9955.457",
        "133508425, 425009, -1423.7832, 202.59695, 9902.272",
        "133520341, 341009, 467.60345, 200.41765, 14317.314",
        "133520342, 342009, 497.09613, 241.72168, 14382.724",
        "133520344, 344009, 739.4749, 263.71387, 14795.912",
        "133601196, 196009, 2154.495, 200.35135, 9009.497",
        "133601254, 254009, 2120.4927, 300.57672, 9306.717",
        "133611488, 488009, 6011.5776, 200.94342, 10041.731",
        "133611489, 489004, 5932.9785, 200.17151, 9953.706",
        "133611492, 492009, 5707.723, 201.69708, 10057.04",
        "133611493, 493009, 5690.7554, 201.65761, 10125.652"
    })
    void outcropsAndRewardUseTheMeasuredSurfacePosition(
            int groupId, int rewardId, float x, float y, float z) throws Exception {
        ScriptLoader.init();
        var group = SceneGroup.of(groupId).load(3);
        var surface = new Position(x, y, z);
        for (int configId : List.of(rewardId - 2, rewardId - 1, rewardId)) {
            assertEquals(0, group.gadgets.get(configId).pos.computeDistance(surface), 0.0001);
        }
        assertTrue(group.gadgets.get(rewardId).is_blossom_chest);
    }

    @ParameterizedTest
    @CsvSource({
        "133403329, 329007, 4, 2, 3",
        "133403330, 330007, 4, 2, 3",
        "133408594, 594005, 2, 1, 3",
        "133501647, 647007, 5, 2, 4",
        "133501648, 648007, 2, 3, 3",
        "133501649, 649007, 4, 2, 3",
        "133501735, 735007, 3, 4, 3",
        "133501737, 737007, 5, 5, 4",
        "133501738, 738007, 1, 1, 3",
        "133501739, 739007, 6, 5, 5",
        "133504271, 271007, 4, 5, 4",
        "133504341, 341007, 4, 2, 3",
        "133504368, 368007, 5, 2, 4",
        "133504637, 637007, 5, 5, 4",
        "133504646, 646007, 5, 5, 4",
        "133504647, 647007, 3, 3, 3",
        "133508422, 422007, 3, 5, 4",
        "133508424, 424007, 3, 4, 3",
        "133508425, 425007, 1, 0, 3",
        "133520342, 342007, 5, 5, 4",
        "133520344, 344007, 4, 4, 3"
    })
    void wavesSpawnAboveTheOutcropWithoutOverlapping(
            int groupId, int outcropId, int firstWave, int secondWave, int radius) throws Exception {
        ScriptLoader.init();
        var group = SceneGroup.of(groupId).load(3);
        var surface = group.gadgets.get(outcropId).pos;
        assertEquals(secondWave == 0 ? 2 : 3, group.suites.size());
        for (int suite = 2; suite <= group.suites.size(); suite++) {
            var wave = group.getSuiteByIndex(suite).sceneMonsters;
            assertEquals(suite == 2 ? firstWave : secondWave, wave.size());
            for (int i = 0; i < wave.size(); i++) {
                var spawn = wave.get(i).pos;
                assertEquals(1.2, spawn.getY() - surface.getY(), 0.001);
                assertEquals(
                        radius,
                        Math.hypot(spawn.getX() - surface.getX(), spawn.getZ() - surface.getZ()),
                        0.001);
                for (int j = 0; j < i; j++) {
                    assertTrue(spawn.computeDistance(wave.get(j).pos) >= 4);
                }
            }
        }
    }

    @Test
    void erinnyesSuccessorsUseTheSurfaceRouteForOutcropsRewardsAndWaves() throws Exception {
        ScriptLoader.init();
        var camps =
                List.of(
                        new Position(3612.2007f, 483.12573f, 3011.7634f),
                        new Position(3607.154f, 499.915f, 3077.438f),
                        new Position(3667.607f, 502.90576f, 3088.6006f));
        for (int i = 0; i < camps.size(); i++) {
            var group = SceneGroup.of(133412177 + i).load(3);
            var anchor = camps.get(i);
            int configBase = (177 + i) * 1000;
            assertEquals(0, group.gadgets.get(configBase + 7).pos.computeDistance(anchor), 0.0001);
            assertEquals(0, group.gadgets.get(configBase + 8).pos.computeDistance(anchor), 0.0001);
            var reward = group.gadgets.get(configBase + 9);
            assertTrue(reward.is_blossom_chest);
            assertEquals(0, reward.pos.computeDistance(anchor), 0.0001);
            var firstWave = group.getSuiteByIndex(2).sceneMonsters;
            assertEquals(i == 1 ? 5 : 2, firstWave.size());
            assertEquals(2, group.getSuiteByIndex(3).sceneMonsters.size());
            assertTrue(
                    group.monsters.values().stream()
                            .allMatch(monster ->
                                    monster.pos.computeDistance(anchor) <= 6
                                            && Math.abs(monster.pos.getY() - anchor.getY())
                                                    <= 2.25));
        }
    }
}
