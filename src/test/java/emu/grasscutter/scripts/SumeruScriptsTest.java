package emu.grasscutter.scripts;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.GadgetData;
import emu.grasscutter.game.entity.EntityGadget;
import emu.grasscutter.game.props.*;
import emu.grasscutter.game.world.*;
import emu.grasscutter.scripts.constants.EventType;
import emu.grasscutter.scripts.data.*;
import emu.grasscutter.utils.JsonUtils;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
class SumeruScriptsTest {
    private final TestWorld.TestPlayer host = new TestWorld.TestPlayer() {
        @Override public void save() {}
    };
    private final TestWorld.TestScene scene =
            new TestWorld.TestScene(TestWorld.create(host), 3, SceneType.SCENE_WORLD);

    private EntityGadget gadget(int groupId, int id) {
        var group = SceneGroup.of(groupId);
        var meta = new SceneGadget();
        meta.group = group;
        meta.gadget_id = id;
        meta.config_id = 101;
        var data = GameData.getGadgetDataMap();
        var old = data.put(id, JsonUtils.decode("{id:" + id + ",type:'Gadget'}", GadgetData.class));
        try {
            var entity = new EntityGadget(scene, id, new Position(1, 2, 3));
            entity.setGroupId(groupId);
            entity.setConfigId(meta.config_id);
            entity.setMetaGadget(meta);
            scene.getEntities().put(entity.getId(), entity);
            return entity;
        } finally {
            if (old == null) data.remove(id);
            else data.put(id, old);
        }
    }

    @Test
    void dendroFlowerDoesNotActivateForOtherElementsOrOutsideSumeru() {
        var flower = gadget(133301261, 70330229);
        assertTrue(SumeruScripts.hit(flower, ElementType.Fire));
        assertEquals(0, flower.getState());
        assertTrue(SumeruScripts.hit(flower, ElementType.Grass));
        assertEquals(201, flower.getState());
        assertFalse(SumeruScripts.hit(gadget(133201261, 70330229), ElementType.Grass));
    }

    @Test
    void onlyTheAuthoredAltarCanUpgradeAndReplayDoesNotStack() {
        var console = gadget(133307139, 70330283);
        console.getMetaGadget().sumeruValues = Map.of("SGV_CHAINTYPE", 100004f, "SGV_CHAINLEVEL", 2f);
        assertTrue(DeshretClearance.allowed(console, 495));
        assertFalse(DeshretClearance.allowed(console, 418));
        assertFalse(SumeruScripts.allowClientState(console, 203));
        var first = new ScriptArgs(133310289, EventType.EVENT_VARIABLE_CHANGE, 1, 0)
                .setEventSource("Variable_Setchain");
        assertEquals(-1, DeshretClearance.upgrade(scene, first.group_id, 100006, first));
        assertEquals(-1, DeshretClearance.upgrade(scene, 133309006, 100004, first));
        for (int i = 0; i < 2; i++)
            assertEquals(0, DeshretClearance.upgrade(scene, first.group_id, 100004, first));
        assertEquals(Map.of(100004, 1), DeshretClearance.levels(host));
        assertFalse(DeshretClearance.allowed(console, 418));
        var second = new ScriptArgs(133309006, EventType.EVENT_VARIABLE_CHANGE, 1, 0)
                .setEventSource("Variable_Setchain");
        assertEquals(0, DeshretClearance.upgrade(scene, second.group_id, 100004, second));
        assertTrue(DeshretClearance.allowed(console, 418));
        console.setState(202);
        assertFalse(DeshretClearance.allowed(console, 418));
    }

    @Test
    void aBranchCannotBeResetByTheClientOrSubstituteForTheCore() {
        var point = gadget(133310150, 70310195);
        var core = gadget(133310150, 70310193);
        for (var gear : List.of(point, core)) {
            gear.getMetaGadget().group.triggers = Map.of("tri_DeathField_PointDie", new SceneTrigger());
            assertTrue(SumeruScripts.hit(gear, ElementType.Grass));
            assertEquals(0, gear.getState());
        }
        assertFalse(SumeruScripts.allowClientState(core, 201));
        assertFalse(SumeruScripts.allowClientState(core, 202));
        assertTrue(SumeruScripts.allowClientState(point, 202));
        point.setState(202);
        assertFalse(SumeruScripts.allowClientState(point, 0));
        assertFalse(SumeruScripts.allowClientState(point, 202));
    }

    @Test
    void hourglassesRequireThreeDistinctUnlockedDevicesFromOneGroup() {
        var script = new ScriptLib() {
            @Override public int GetGroupVariableValue(String name) { return 0; }
            @Override public int SetGroupVariableValue(String name, int value) { return 0; }
            @Override public int SetEntityServerGlobalValueByConfigId(int config, String name, int value) { return 0; }
        };
        var timer = new DesertHourglasses();
        var first = gadget(133307160, 70330227);
        var second = gadget(133307160, 70330227);
        second.setConfigId(102);
        var third = gadget(133307160, 70330310);
        third.setConfigId(103);
        int[] ids = {101, 102, 103};
        third.setState(204);
        assertEquals(-1, timer.turn(script, first, ids, 1));
        third.setState(0);
        assertEquals(-1, timer.turn(script, first, new int[] {101, 101, 102}, 1));
        assertEquals(-1, timer.turn(script, first, ids, 9));
        assertEquals(0, timer.turn(script, first, ids, 1));
        assertEquals(202, first.getState());
        assertEquals(201, second.getState());
        assertEquals(0, timer.turn(script, first, ids, 1));
        assertEquals(201, third.getState());
    }

    @Test
    void oasisGathersResolveTheThreeQuestMemoriesWithoutChangingOtherPoints() {
        var map = GameData.getGatherDataMap();
        var old = map.put(9327, JsonUtils.decode("{pointType:9327,gadgetId:70290629,itemId:101001,isForbidGuest:true}",
                emu.grasscutter.data.excels.GatherData.class));
        try {
            Map.of(133313024, 120100, 133313127, 120101, 133313128, 120102, 133313129, 101001)
                    .forEach((group, item) -> {
                        var rune = gadget(group, 70290629);
                        rune.setPointType(9327);
                        var gather = new emu.grasscutter.game.entity.gadget.GadgetGatherObject(rune);
                        assertEquals(item.intValue(), gather.getItemId());
                        assertTrue(gather.isForbidGuest());
                    });
        } finally {
            if (old == null) map.remove(9327);
            else map.put(9327, old);
        }
    }

    @Test
    void oasisRuneUsesTheGroupRouteAndPublishesItsConfiguredLimits() {
        var rune = gadget(133313024, 70290606);
        assertFalse(SumeruScripts.allowClientState(rune, 202));
        var console = gadget(133313024, 70290605);
        console.getMetaGadget().sumeruValues = Map.of("SGV_Correct_Range_Min", 90f);
        SumeruScripts.applyGadgetValues(console);
        assertEquals(90f, console.getExtraGlobalValues().values().iterator().next().getFloatValue());
        assertTrue(SumeruScripts.allowClientState(gadget(133313025, 70290606), 202));
        assertFalse(SumeruScripts.needsLocals("scene7_group177008111.lua",
                "require \"V3_4/OasisTimebackControl\""));
    }
}
