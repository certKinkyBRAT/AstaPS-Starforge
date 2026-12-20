package emu.grasscutter.scripts;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.binout.config.ConfigEntityGadget;
import emu.grasscutter.data.excels.monster.MonsterData;
import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.props.ElementType;
import emu.grasscutter.game.props.FightProperty;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.proto.ChallengeDataNotifyOuterClass.ChallengeDataNotify;
import emu.grasscutter.net.proto.DungeonChallengeBeginNotifyOuterClass.DungeonChallengeBeginNotify;
import emu.grasscutter.server.packet.send.PacketChallengeDataNotify;
import emu.grasscutter.server.packet.send.PacketDungeonChallengeBeginNotify;
import emu.grasscutter.data.excels.GadgetData;
import emu.grasscutter.game.dungeons.challenge.TurningPointDefense;
import emu.grasscutter.game.entity.EntityGadget;
import emu.grasscutter.game.entity.GameEntity;
import emu.grasscutter.game.props.SceneType;
import emu.grasscutter.game.world.*;
import emu.grasscutter.scripts.data.*;
import emu.grasscutter.scripts.service.ScriptMonsterTideService;
import emu.grasscutter.utils.JsonUtils;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.luaj.vm2.LuaTable;

@ExtendWith(ServerResourceFixture.class)
class LiyueScriptTest {
    @Test
    void ballistasReportIndependentHpAndFailOnlyOnDestruction() throws Exception {
        var packets = new ArrayList<BasePacket>();
        var world = TestWorld.create(new TestWorld.TestPlayer());
        var scene = new TestWorld.TestScene(world, 1051, SceneType.SCENE_DUNGEON) {
            @Override public void broadcastPacket(BasePacket packet) { packets.add(packet); }
            @Override public GameEntity getEntityById(int id) { return getEntities().get(id); }
        };
        var group = SceneGroup.of(TurningPointDefense.GROUP);
        var defense = new TurningPointDefense(scene, group, 400);
        scene.setChallenge(defense);
        var gadgets = GameData.getGadgetDataMap();
        var configs = GameData.getGadgetConfigData();
        var oldData = gadgets.put(72000007, JsonUtils.decode(
                "{id:72000007,type:'Gadget',jsonName:'TestBallista'}", GadgetData.class));
        var oldConfig = configs.put("TestBallista", JsonUtils.decode(
                "{combat:{property:{HP:500000,isInvincible:true}}}", ConfigEntityGadget.class));
        try {
            var outside = new EntityGadget(new TestWorld.TestScene(world, 3, SceneType.SCENE_WORLD),
                    72000007, new Position());
            var hp = FightProperty.FIGHT_PROP_CUR_HP;
            assertEquals(Float.POSITIVE_INFINITY, outside.getFightProperty(hp));
            var fatui = new EntityMonster(scene, JsonUtils.decode(
                    "{id:23010301,type:'MONSTER_ORDINARY',hpBase:100,affix:[]}", MonsterData.class),
                    new Position(), new Position(), 1);
            scene.getEntities().put(fatui.getId(), fatui);
            int[] ids = {3037, 3035, 3036};
            var guards = new ArrayList<EntityGadget>();
            for (int i = 0; i < 3; i++) {
                var guard = new EntityGadget(scene, 72000007, new Position());
                guard.setGroupId(group.id);
                guard.setConfigId(ids[i]);
                scene.getEntities().put(guard.getId(), guard);
                guards.add(guard);
                guard.damage(50000, fatui.getId(), ElementType.None);
                assertEquals(500000f, guard.getFightProperty(hp));
                assertEquals(0, defense.attach(110101+i, 110101+i, new int[]{400, group.id, ids[i], 0}));
            }
            defense.start();
            var starts = new HashSet<Integer>();
            var initial = new HashSet<Integer>();
            for (var packet : packets) {
                if (packet instanceof PacketDungeonChallengeBeginNotify) {
                    var begin = DungeonChallengeBeginNotify.parseFrom(packet.getData());
                    if (begin.getChallengeIndex() == 110100) continue;
                    assertEquals(110100, begin.getFatherIndex());
                    starts.add(begin.getChallengeIndex());
                } else if (packet instanceof PacketChallengeDataNotify) {
                    var update = ChallengeDataNotify.parseFrom(packet.getData());
                    assertEquals(1, update.getParamIndex());
                    assertEquals(100, update.getValue());
                    initial.add(update.getChallengeIndex());
                }
            }
            assertEquals(Set.of(110101, 110102, 110103), starts);
            assertEquals(starts, initial);
            for (int i = 0; i < 3; i++) {
                var guard = guards.get(i);
                guard.damage(500000, guards.getFirst().getId(), ElementType.None);
                assertEquals(500000f, guard.getFightProperty(hp));
                packets.clear();
                guard.damage(50000 * (i+1), fatui.getId(), ElementType.None);
                assertEquals(500000f - 50000 * (i+1), guard.getFightProperty(hp));
                var updates = packets.stream().filter(PacketChallengeDataNotify.class::isInstance).toList();
                assertEquals(1, updates.size());
                var update = ChallengeDataNotify.parseFrom(updates.getFirst().getData());
                assertEquals(110101+i, update.getChallengeIndex());
                assertEquals(1, update.getParamIndex());
                assertEquals(90 - 10*i, update.getValue());
            }
            assertTrue(defense.inProgress());
            guards.getFirst().damage(450000, fatui.getId(), ElementType.None);
            assertFalse(defense.inProgress());
            assertFalse(defense.isSuccess());
            guards.getLast().damage(500000, fatui.getId(), ElementType.None);
            assertEquals(350000f, guards.getLast().getFightProperty(hp));
        } finally {
            if (oldData == null) gadgets.remove(72000007); else gadgets.put(72000007, oldData);
            if (oldConfig == null) configs.remove("TestBallista"); else configs.put("TestBallista", oldConfig);
        }
    }

    @Test
    void defenseRequiresThreeGuardsAndAwardsOnlyOnceAcrossBothLuaCallbacks() {
        var scene = new TestWorld.TestScene(TestWorld.create(new TestWorld.TestPlayer()),
                1051, SceneType.SCENE_DUNGEON);
        var group = SceneGroup.of(TurningPointDefense.GROUP);
        group.monsters = Map.of();
        var lib = new ScriptLib();
        lib.setSceneScriptManager(scene.getScriptManager());
        lib.setCurrentGroup(group);
        var options = new LuaTable();
        for (boolean fail : List.of(true, false)) {
            assertEquals(0, lib.CreateFatherChallenge(110100, 110100, 400, options));
            var defense = assertInstanceOf(TurningPointDefense.class, scene.getChallenge());
            assertEquals(1, lib.StartFatherChallenge(110100));
            for (int i = 0; i < 3; i++) {
                int index = 110101 + i;
                assertEquals(0, lib.AttachChildChallenge(110100, index, index,
                        new int[] {400, group.id, 3035 + i, 0}, options, options));
            }
            assertEquals(0, lib.StartFatherChallenge(110100));
            assertFalse(defense.claimProgress());
            if (fail) {
                var data = GameData.getGadgetDataMap().put(72000007,
                        JsonUtils.decode("{id:72000007,type:'Gear'}", GadgetData.class));
                try {
                    var guard = new EntityGadget(scene, 72000007, new Position());
                    guard.setGroupId(group.id);
                    guard.setConfigId(3074);
                    defense.onGadgetDeath(guard);
                    assertTrue(defense.inProgress());
                    guard.setConfigId(3037);
                    defense.onGadgetDeath(guard);
                    assertFalse(defense.inProgress());
                    assertFalse(defense.claimProgress());
                } finally {
                    if (data == null) GameData.getGadgetDataMap().remove(72000007);
                    else GameData.getGadgetDataMap().put(72000007, data);
                }
            } else {
                assertEquals(0, lib.StopChallenge(110100, 1));
                assertTrue(defense.claimProgress());
                assertFalse(defense.claimProgress());
            }
        }
    }

    @Test
    void platformLevelTagsUseThe73PackedList() throws Exception {
        var tags = new int[] {204003, 204110, 204200, 204301};
        var packet = new emu.grasscutter.server.packet.send.PacketLevelTagDataNotify(tags);
        assertEquals(6575, packet.getOpcode());
        var input = com.google.protobuf.CodedInputStream.newInstance(packet.getData());
        assertEquals((13 << 3) | 2, input.readTag());
        int size = input.readUInt32();
        int start = input.getTotalBytesRead();
        for (int tag : tags) assertEquals(tag, input.readUInt32());
        assertEquals(size, input.getTotalBytesRead() - start);
        assertTrue(input.isAtEnd());
    }

    @Test
    void turningPointCyclesAllSpawnSlotsAcrossRestoresWithoutChangingOtherTides() {
        var scene = new TestWorld.TestScene(TestWorld.create(new TestWorld.TestPlayer()),
                1051, SceneType.SCENE_DUNGEON);
        var manager = scene.getScriptManager();
        for (int id : List.of(TurningPointDefense.GROUP, 201051002)) {
            var group = SceneGroup.of(id);
            group.monsters = new HashMap<>();
            Integer[] slots = {3007, 3008, 3009, 3010, 3011, 3012, 3013, 3014, 3015};
            for (var slot : slots) group.monsters.put(slot, new SceneMonster());
            var tide = ScriptMonsterTideService.prepare(manager, "301", group, 999, 3, slots);
            for (int i = 0; i < 4 * slots.length; i++) {
                if (i == slots.length || i == slots.length + 4) {
                    var state = tide.snapshot();
                    tide.unload();
                    tide = ScriptMonsterTideService.restore(manager, group, state);
                }
                int expected = id == TurningPointDefense.GROUP
                        ? i % slots.length : Math.min(i, slots.length - 1);
                assertSame(group.monsters.get(slots[expected]), tide.getNextMonster());
            }
            tide.unload();
        }
    }

    @Test
    void turningPointStopsOnlyTheRequestedTide() {
        var scene = new TestWorld.TestScene(TestWorld.create(new TestWorld.TestPlayer()),
                1051, SceneType.SCENE_ROOM);
        var manager = scene.getScriptManager();
        var lib = new ScriptLib();
        lib.setSceneScriptManager(manager);
        var group = SceneGroup.of(201051003);
        for (String source : List.of("301", "302", "303")) {
            var state = new ScriptMonsterTideService.State();
            state.source = source;
            state.configIds = state.orders = List.of(3007);
            state.sceneLimit = 3;
            state.tideCount = 999;
            manager.restoreMonsterTide(group, state);
        }
        assertEquals(0, lib.EndMonsterTide(group.id, 301, 0));
        assertEquals(0, lib.EndMonsterTide(group.id, 303, 0));
        var live = manager.getMonsterTides(group.id);
        assertEquals(1, live.size());
        assertEquals("302", live.getFirst().getSource());
        assertEquals(0, live.getFirst().snapshot().killCount);
        manager.unloadMonsterTides(group.id);
        assertTrue(manager.getMonsterTides(group.id).isEmpty());
    }

    @Test
    void compassUsesTheSelectedAngleAndResolvesOnlyLiveGadgets() {
        var scene = new TestWorld.TestScene(TestWorld.create(new TestWorld.TestPlayer()),
                20129, SceneType.SCENE_DUNGEON) {
            @Override public void addEntity(GameEntity entity) {
                getEntities().put(entity.getId(), entity);
            }
        };
        var lib = new ScriptLib();
        lib.setSceneScriptManager(scene.getScriptManager());
        var group = SceneGroup.of(220129016);
        var pointer = new SceneGadget();
        pointer.config_id = 16001;
        pointer.gadget_id = 70800164;
        pointer.pos = new Position();
        pointer.rot = new Position();
        pointer.group = group;
        group.gadgets = Map.of(16001, pointer);
        lib.setCurrentGroup(group);
        var original = GameData.getGadgetDataMap().put(70800164,
                JsonUtils.decode("{id:70800164,type:'Gear'}", GadgetData.class));
        try {
            var pos = new LuaTable();
            var rot = new LuaTable();
            pos.set("x", 538);
            rot.set("z", 97);
            assertEquals(0, lib.CreateGadgetByConfigIdByPos(16001, pos, rot));
            assertEquals(0, lib.CreateGadgetByConfigIdByPos(16001, pos, rot));
            assertEquals(1, scene.getEntities().size());
            var entity = scene.getEntityByConfigId(16001, group.id);
            assertEquals(538, entity.getPosition().getX());
            assertEquals(97, entity.getRotation().getZ());
            assertEquals(0, pointer.rot.getZ());
            lib.setCurrentEntity(entity);
            var args = new LuaTable();
            assertEquals(16001, lib.GetGadgetConfigId(args));
            args.set("gadget_eid", entity.getId());
            assertEquals(16001, lib.GetGadgetConfigId(args));
            scene.getEntities().clear();
            assertEquals(0, lib.GetGadgetConfigId(args));
        } finally {
            if (original == null) GameData.getGadgetDataMap().remove(70800164);
            else GameData.getGadgetDataMap().put(70800164, original);
        }
    }
}
