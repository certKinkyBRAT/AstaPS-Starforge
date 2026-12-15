package emu.grasscutter.game.quest;

import static emu.grasscutter.scripts.constants.ScriptGadgetState.*;
import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.GadgetData;
import emu.grasscutter.game.entity.EntityGadget;
import emu.grasscutter.game.props.ElementType;
import emu.grasscutter.game.props.SceneType;
import emu.grasscutter.game.world.*;
import emu.grasscutter.utils.JsonUtils;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
final class SwordCemeteryTest {
    private final TestWorld.TestPlayer host =
            new TestWorld.TestPlayer() {
                @Override
                public void save() {}
            };
    private final Scene scene =
            new TestWorld.TestScene(TestWorld.create(host), 3, SceneType.SCENE_WORLD);

    private EntityGadget spawn(int group, int config, int id, int state) {
        var data = GameData.getGadgetDataMap();
        var previous =
                data.put(id, JsonUtils.decode("{id:" + id + ",type:'Gear'}", GadgetData.class));
        try {
            var g = new EntityGadget(scene, id, new Position());
            g.setGroupId(group);
            g.setConfigId(config);
            g.setState(state);
            scene.getEntities().put(g.getId(), g);
            return g;
        } finally {
            if (previous == null) data.remove(id);
            else data.put(id, previous);
        }
    }

    @Test
    void unlocksOnlyThePairedBarrierAndRestoresAfterUnloading() {
        var fire = spawn(133001090, 1717, 70900007, GearStop);
        var ice = spawn(133001106, 3022, 70900009, Default);
        var electro = spawn(133001108, 1778, 70900008, Default);
        var chest = spawn(133001109, 1781, 70211131, ChestLocked);
        var a = spawn(SwordCemetery.LAKE, 1776, 70800009, Default);
        var b = spawn(SwordCemetery.LAKE, 1775, 70800008, Default);
        assertTrue(SwordCemetery.hit(fire, ElementType.Fire));
        assertEquals(GearStop, fire.getState());
        fire.setState(Default);
        assertTrue(SwordCemetery.hit(fire, ElementType.Ice));
        assertEquals(3, SwordCemetery.remaining(scene));
        assertTrue(SwordCemetery.hit(fire, ElementType.Fire));
        assertNull(scene.getEntityById(a.getId()));
        assertSame(b, scene.getEntityById(b.getId()));
        SwordCemetery.activated(fire);
        assertEquals(2, SwordCemetery.remaining(scene));
        assertTrue(SwordCemetery.hit(ice, ElementType.Ice));
        assertTrue(SwordCemetery.skipBarrier(scene, SwordCemetery.LAKE, 1715));
        assertFalse(SwordCemetery.skipBarrier(scene, SwordCemetery.LAKE, 1775));
        assertEquals(ChestLocked, chest.getState());
        assertTrue(SwordCemetery.clientActivation(electro, GearStart));
        assertNull(scene.getEntityById(b.getId()));
        assertEquals(0, SwordCemetery.remaining(scene));
        assertEquals(Default, chest.getState());
        assertEquals(1, host.getPlayerProgress().getCurrentProgress("jianzhong"));
        assertEquals(
                Default, SwordCemetery.spawnState(scene, 133001109, 1781, 70211131, ChestLocked));
        assertEquals(
                ChestOpened,
                SwordCemetery.spawnState(scene, 133001109, 1781, 70211131, ChestOpened));
        assertEquals(
                GearStart, SwordCemetery.spawnState(scene, 133001090, 1717, 70900007, GearStop));
        assertFalse(SwordCemetery.hit(spawn(133001099, 1717, 70900007, Default), ElementType.Fire));
    }
}
