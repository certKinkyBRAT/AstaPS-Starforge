package emu.grasscutter.game.managers.blossom;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.*;
import emu.grasscutter.game.entity.EntityGadget;
import emu.grasscutter.game.entity.gadget.GadgetWorktop;
import emu.grasscutter.game.props.SceneType;
import emu.grasscutter.game.world.SceneGroupInstance;
import emu.grasscutter.game.world.TestWorld;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.scripts.ScriptLoader;
import emu.grasscutter.scripts.SceneScriptManager;
import emu.grasscutter.scripts.data.SceneGroup;
import emu.grasscutter.server.packet.send.PacketBlossomBriefInfoNotify;
import emu.grasscutter.server.packet.send.PacketSceneEntityAppearNotify;
import emu.grasscutter.utils.JsonUtils;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

@ExtendWith(ServerResourceFixture.class)
class BlossomOutcropRefreshTest {
    private static <T> void restore(Map<Integer, T> rows, int id, T previous) {
        if (previous == null) rows.remove(id);
        else rows.put(id, previous);
    }

    @ParameterizedTest
    @CsvSource({
        "703602001,133601253,253008,70360057,BLOSSOM_REFRESH_EXP",
        "703602001,133601253,253007,70360056,BLOSSOM_REFRESH_SCOIN",
        "703602002,133601147,147008,70360057,BLOSSOM_REFRESH_EXP",
        "703602002,133601147,147007,70360056,BLOSSOM_REFRESH_SCOIN"
    })
    void preloadedNodKraiGroupGetsItsSelectedWorktopWithoutRelog(
            int camp, int groupId, int config, int gadgetId, String kind) throws Exception {
        ScriptLoader.init();
        var settings = Grasscutter.getConfig().server.game;
        boolean scripts = settings.enableScriptInBigWorld;
        var cities = GameData.getCityDataMap();
        var camps = GameData.getBlossomCampDataMap();
        var refreshes = GameData.getBlossomRefreshExcelConfigDataMap();
        var gadgets = GameData.getGadgetDataMap();
        var city = cities.put(7, JsonUtils.decode("{cityId:7,sceneId:3}", CityData.class));
        var row = camps.put(camp, JsonUtils.decode("{id:" + camp
                + ",cityId:7,sectionId:3602,refreshTypeVec:[1,3],newGroupVec:[" + groupId + "]}",
                BlossomCampData.class));
        var refresh = refreshes.put(99007, JsonUtils.decode("{id:99007,cityId:7,refreshCount:1,"
                + "refreshType:'" + kind + "',dropVec:[{previewReward:1}]}",
                BlossomRefreshExcelConfigData.class));
        var data = gadgets.put(gadgetId, JsonUtils.decode("{id:" + gadgetId
                + ",type:'Worktop'}", GadgetData.class));
        try {
            settings.enableScriptInBigWorld = false;
            var packets = new ArrayList<BasePacket>();
            var host = new TestWorld.TestPlayer() {
                @Override public void save() {}
                @Override public void sendPacket(BasePacket packet) { packets.add(packet); }
            };
            host.setBlossomCampId(99007, 0, camp);
            var scene = new TestWorld.TestScene(TestWorld.create(host), 3, SceneType.SCENE_WORLD) {
                @Override public void broadcastPacket(BasePacket packet) { packets.add(packet); }
            };
            host.setScene(scene);
            scene.getPlayers().add(host);
            var manager = scene.getBlossomManager();
            var lua = scene.getScriptManager();
            var group = SceneGroup.of(groupId).load(3);
            group.block_id = 3601;
            // The world grid registered this group while another camp was selected.
            // Seed the live instance directly to avoid a real database write on registration.
            var instance = new SceneGroupInstance(group, host);
            instance.setActiveSuiteId(1);
            var active = SceneScriptManager.class.getDeclaredField("sceneGroupsInstances");
            active.setAccessible(true);
            @SuppressWarnings("unchecked")
            var instances = (Map<Integer, SceneGroupInstance>) active.get(lua);
            instances.put(groupId, instance);
            lua.getCachedGroupInstances().put(groupId, instance);
            lua.registerTrigger(group.getSuiteByIndex(1).sceneTriggers);
            manager.ensureScriptedSpawns();
            assertTrue(scene.getEntities().isEmpty());
            host.getPosition().set(group.gadgets.get(config).pos);
            manager.ensureScriptedSpawns();
            var flower = assertInstanceOf(EntityGadget.class, scene.getEntityByConfigId(config, groupId));
            assertEquals(gadgetId, flower.getGadgetId());
            assertEquals(3601, flower.getBlockId());
            assertTrue(assertInstanceOf(GadgetWorktop.class, flower.getContent())
                    .getWorktopOptions().contains(187));
            manager.ensureScriptedSpawns();
            assertEquals(List.of(flower), List.copyOf(scene.getEntities().values()));
            assertEquals(1, packets.stream().filter(PacketSceneEntityAppearNotify.class::isInstance).count());
            assertEquals(1, packets.stream().filter(PacketBlossomBriefInfoNotify.class::isInstance).count());

            scene.removeEntity(flower);
            manager.ensureScriptedSpawns();
            assertNotNull(scene.getEntityByConfigId(config, groupId));
            assertEquals(1, host.getBlossomIncarnation(99007, 0));

            var selected = manager.selectCamps(scene, host.getLevel(), host.getUnlockedSceneAreas(3))
                    .stream().filter(node -> node.campId == camp).findFirst().orElseThrow();
            scene.removeEntity(scene.getEntityByConfigId(config, groupId));
            selected.blossom.state = BlossomManager.Blossom.State.FIGHTING;
            manager.ensureScriptedSpawns();
            assertTrue(scene.getEntities().isEmpty());
            selected.blossom.state = BlossomManager.Blossom.State.REWARD;
            host.setBlossomRewardReady(99007, 0);
            manager.ensureScriptedSpawns();
            assertTrue(scene.getEntities().isEmpty());
            assertTrue(manager.isRewardPending(groupId));
        } finally {
            settings.enableScriptInBigWorld = scripts;
            restore(cities, 7, city);
            restore(camps, camp, row);
            restore(refreshes, 99007, refresh);
            restore(gadgets, gadgetId, data);
        }
    }
}
