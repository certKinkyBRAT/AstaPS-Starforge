package emu.grasscutter.game.world;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.data.GameData;
import emu.grasscutter.data.binout.ScenePointEntry;
import emu.grasscutter.data.common.PointData;
import emu.grasscutter.data.excels.GadgetData;
import emu.grasscutter.data.excels.GatherData;
import emu.grasscutter.data.excels.ItemData;
import emu.grasscutter.data.excels.dungeon.DungeonEntryData;
import emu.grasscutter.data.excels.monster.MonsterData;
import emu.grasscutter.data.excels.quest.QuestData;
import emu.grasscutter.game.entity.EntityGadget;
import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.entity.gadget.GadgetGatherObject;
import emu.grasscutter.game.entity.gadget.GadgetWorktop;
import emu.grasscutter.game.home.GameHome;
import emu.grasscutter.game.home.HomeWorld;
import emu.grasscutter.game.home.HomeWorldMPSystem;
import emu.grasscutter.game.inventory.GameItem;
import emu.grasscutter.game.inventory.Inventory;
import emu.grasscutter.game.managers.mapmark.MapMark;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.ActionReason;
import emu.grasscutter.game.props.SceneType;
import emu.grasscutter.game.quest.GameMainQuest;
import emu.grasscutter.game.quest.GameQuest;
import emu.grasscutter.game.quest.QuestEventRecorder;
import emu.grasscutter.game.quest.QuestManager;
import emu.grasscutter.game.quest.enums.QuestContent;
import emu.grasscutter.game.quest.enums.QuestState;
import emu.grasscutter.game.systems.TestPlayers;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.BackMyWorldRspOuterClass.BackMyWorldRsp;
import emu.grasscutter.net.proto.GadgetInteractReqOuterClass.GadgetInteractReq;
import emu.grasscutter.net.proto.GetDungeonEntryExploreConditionReqOuterClass.GetDungeonEntryExploreConditionReq;
import emu.grasscutter.net.proto.GetDungeonEntryExploreConditionRspOuterClass.GetDungeonEntryExploreConditionRsp;
import emu.grasscutter.net.proto.GetScenePointRspOuterClass.GetScenePointRsp;
import emu.grasscutter.net.proto.PacketHeadOuterClass.PacketHead;
import emu.grasscutter.net.proto.MapMarkPointOuterClass.MapMarkPoint;
import emu.grasscutter.net.proto.MarkMapReqOuterClass.MarkMapReq;
import emu.grasscutter.net.proto.MarkMapReqOuterClass.MarkMapReq.Operation;
import emu.grasscutter.net.proto.MarkMapRspOuterClass.MarkMapRsp;
import emu.grasscutter.net.proto.PersonalSceneJumpReqOuterClass.PersonalSceneJumpReq;
import emu.grasscutter.net.proto.PersonalSceneJumpRspOuterClass.PersonalSceneJumpRsp;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.net.proto.SceneTransToPointReqOuterClass.SceneTransToPointReq;
import emu.grasscutter.net.proto.SceneTransToPointRspOuterClass.SceneTransToPointRsp;
import emu.grasscutter.net.proto.SelectWorktopOptionReqOuterClass.SelectWorktopOptionReq;
import emu.grasscutter.net.proto.SelectWorktopOptionRspOuterClass.SelectWorktopOptionRsp;
import emu.grasscutter.server.game.GameServer;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.recv.HandlerBackMyWorldReq;
import emu.grasscutter.server.packet.recv.HandlerGetDungeonEntryExploreConditionReq;
import emu.grasscutter.server.packet.recv.HandlerPersonalSceneJumpReq;
import emu.grasscutter.server.packet.recv.HandlerSceneTransToPointReq;
import emu.grasscutter.server.packet.recv.HandlerSelectWorktopOptionReq;
import emu.grasscutter.server.packet.send.PacketGetScenePointRsp;
import emu.grasscutter.utils.JsonUtils;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

final class WorldInteractionRegressionTest {
    private static final int SCENE = 9871;
    private static final int DESTINATION = 9872;
    private static final int GADGET_ID = 991741;
    private static final int POINT_TYPE = 991742;
    private static final int ITEM = 991743;

    private final List<Runnable> restore = new ArrayList<>();
    private final RecordingPlayer host = new RecordingPlayer();
    private final TestWorld world = TestWorld.create(host);
    private final TestWorld.TestScene scene =
            new TestWorld.TestScene(world, SCENE, SceneType.SCENE_WORLD);

    @AfterEach
    void restoreFixtures() {
        restore.reversed().forEach(Runnable::run);
    }

    @Test
    void inventoryRefusalLeavesAnOrdinaryPlantAndItsQuestCreditAvailable() {
        var plant = plant(false);
        host.refuseHarvest = true;
        plant.onInteract(host, GadgetInteractReq.getDefaultInstance());
        assertEquals(0, host.received);
        assertTrue(host.interactedGadgets.isEmpty());
        assertEquals(0, scene.kills);

        host.refuseHarvest = false;
        plant.onInteract(host, GadgetInteractReq.getDefaultInstance());
        plant.onInteract(host, GadgetInteractReq.getDefaultInstance());
        assertEquals(1, host.received);
        assertEquals(List.of(GADGET_ID), host.interactedGadgets);
        assertEquals(1, scene.kills);
    }

    @Test
    void coOpGuestsCannotConsumeAnAuthoredHostOnlyPlant() {
        var plant = plant(true);
        var guest = new RecordingPlayer();
        guest.setWorld(world);
        guest.setScene(scene);
        plant.onInteract(guest, GadgetInteractReq.getDefaultInstance());
        assertEquals(0, guest.received);
        assertTrue(guest.interactedGadgets.isEmpty());
        assertEquals(0, scene.kills);

        plant.onInteract(host, GadgetInteractReq.getDefaultInstance());
        assertEquals(1, host.received);
        assertEquals(1, scene.kills);
    }

    @Test
    void failedPersonalPortalLeavesItsOriginIntactAndAlwaysAnswersTheRequest() throws Exception {
        var portal =
                JsonUtils.decode(
                        """
                        {id:9,$type:'PersonalSceneJumpPoint',tranSceneId:9872,tranPos:{x:10,y:20,z:30}}
                        """,
                        PointData.class);
        replace(
                GameData.getScenePointEntryMap(),
                (SCENE << 16) + 9,
                new ScenePointEntry(SCENE, portal));
        replace(
                GameData.getSceneDataMap(),
                DESTINATION,
                TestWorld.sceneData(DESTINATION, SceneType.SCENE_WORLD));
        host.setScene(scene);
        host.setSceneId(SCENE);
        scene.setPrevScene(80);
        var session = new RecordingSession(host);
        var handler = new HandlerPersonalSceneJumpReq();

        world.transferResult = false;
        assertNotEquals(0, jump(session, handler, 9).getRetcode());
        assertEquals(80, scene.getPrevScene());
        assertNotEquals(0, jump(session, handler, 999).getRetcode());
        assertEquals(1, world.transfers.size());

        var destination = new TestWorld.TestScene(world, DESTINATION, SceneType.SCENE_WORLD);
        world.transferResult = true;
        world.transferEffect = (player, transfer) -> player.setScene(destination);
        var reply = jump(session, handler, 9);
        assertEquals(0, reply.getRetcode());
        assertEquals(DESTINATION, reply.getDestSceneId());
        assertEquals(10f, reply.getDestPos().getX());
        assertEquals(SCENE, destination.getPrevScene());
    }

    @Test
    void worktopPacketForARemovedOptionDoesNotInvokeTheActionOrQuest() throws Exception {
        var gadget = gadget();
        var worktop = new GadgetWorktop(gadget);
        var invoked = new AtomicInteger();
        worktop.setOnSelectWorktopOptionEvent((context, option) -> {
            invoked.incrementAndGet();
            return false;
        });
        worktop.addWorktopOptions(new int[] {11});
        worktop.removeWorktopOption(11);
        gadget.replaceContent(worktop);
        scene.getEntities().put(gadget.getId(), gadget);
        host.setScene(scene);
        var session = new RecordingSession(host);
        var request =
                SelectWorktopOptionReq.newBuilder()
                        .setGadgetEntityId(gadget.getId())
                        .setOptionId(11)
                        .build();
        var handler = new HandlerSelectWorktopOptionReq();

        handler.handle(session, new byte[0], request.toByteArray());
        assertEquals(
                Retcode.RET_WORKTOP_OPTION_NOT_EXIST_VALUE,
                SelectWorktopOptionRsp.parseFrom(session.last.getData()).getRetcode());
        assertEquals(0, invoked.get());
        assertTrue(host.quests.types().isEmpty());

        worktop.addWorktopOptions(new int[] {11});
        handler.handle(session, new byte[0], request.toByteArray());
        assertEquals(0, SelectWorktopOptionRsp.parseFrom(session.last.getData()).getRetcode());
        assertEquals(1, invoked.get());
        assertEquals(List.of(QuestContent.QUEST_CONTENT_WORKTOP_SELECT), host.quests.types());
    }

    @Test
    void shellspinnerReplacesOnlyTheIceboundCampOnItsArenaFloor() {
        var overworld = new TestWorld.TestScene(world, 3, SceneType.SCENE_WORLD);
        replace(GameData.getMonsterDataMap(), 26311001,
                JsonUtils.decode("{id:26311001}", MonsterData.class));
        assertFalse(IceboundCamps.available(world, 133719047));
        assertFalse(OpenWorldSpawnHelper.maySpawnMonster(overworld, 133719047, 47001, 20090101));
        assertTrue(IceboundCamps.available(world, 133719045));
        assertTrue(IceboundCamps.available(world, 133719951));
        var spawn = WorldBossSpawnHelper.getPatchedBossSpawn(133720005);
        assertEquals(new Position(8586.6045f, 202.69989f, 2859.1306f).toProto(), spawn.position.toProto());
    }

    @Test
    void onlyTheOverworldEncountersRequestNamedBossBars() {
        var overworld = new TestWorld.TestScene(world, 3, SceneType.SCENE_WORLD);
        for (int group : List.of(133719015, 133720005)) {
            var spawn = WorldBossSpawnHelper.getPatchedBossSpawn(group);
            var data = JsonUtils.decode(
                    "{id:%d,hpBase:100,affix:[],propGrowCurves:[]}".formatted(spawn.monsterId),
                    MonsterData.class);
            var boss = new EntityMonster(overworld, data, spawn.position, new Position(), 36);
            boss.setGroupId(group);
            var packet = boss.toProto();
            assertTrue(packet.getMonster().getIsElite());
            assertEquals(group == 133719015 ? "Wavebinder" : "Chimeric Shellspinner", packet.getName());
            boss.setGroupId(0);
            assertFalse(boss.toProto().getMonster().getIsElite());
        }
    }

    @Test
    void wavebinderDoesNotInjectAnExtraPinOrEraseAPlayersPin() throws Exception {
        replace(GameData.getMonsterDataMap(), 25134601,
                JsonUtils.decode("{id:25134601}", MonsterData.class));
        var personal = mark(3, 3801, "Wavebinder", 40);
        var packet = new emu.grasscutter.server.packet.send.PacketMarkMapRsp(
                Map.of("saved", new MapMark(personal)));
        assertEquals(List.of(personal), MarkMapRsp.parseFrom(packet.getData()).getMarkListList());
    }

    @Test
    void mapMarksWithTheSameCoordinatesRetainTheirSceneAndLayerAlongsideLegacyPins()
            throws Exception {
        var session = new RecordingSession(host);
        host.setSession(session);
        var legacy = mark(SCENE, 0, "surface", 40);
        var underground = mark(SCENE, 5, "cave", 40);
        var otherScene = mark(DESTINATION, 0, "island", 40);
        host.getMapMarks().put("x40z30", new MapMark(legacy));
        assertEquals(
                0, changeMark(session, Operation.Operation_ADD, underground, null).getRetcode());
        var added = changeMark(session, Operation.Operation_ADD, otherScene, null);
        assertEquals(
                Set.of(legacy, underground, otherScene), new HashSet<>(added.getMarkListList()));

        var deleted = changeMark(session, Operation.Operation_DEL, legacy, null);
        assertEquals(Set.of(underground, otherScene), new HashSet<>(deleted.getMarkListList()));
    }

    @Test
    void occupiedOrStaleMapMarkMovesPreserveBothPinsAndReportsTheConflict() throws Exception {
        var session = new RecordingSession(host);
        host.setSession(session);
        var first = mark(SCENE, 3, "first", 10);
        var second = mark(SCENE, 3, "second", 20);
        changeMark(session, Operation.Operation_ADD, first, null);
        changeMark(session, Operation.Operation_ADD, second, null);

        var conflicting =
                changeMark(
                        session,
                        Operation.Operation_MOD,
                        mark(SCENE, 3, "would overwrite second", 20),
                        first);
        assertEquals(Retcode.RET_MARK_ALREADY_EXISTS_VALUE, conflicting.getRetcode());
        assertEquals(Set.of(first, second), new HashSet<>(conflicting.getMarkListList()));

        var stale =
                changeMark(
                        session,
                        Operation.Operation_MOD,
                        mark(SCENE, 3, "unwanted new mark", 30),
                        mark(SCENE, 3, "already removed", 35));
        assertEquals(Retcode.RET_MARK_NOT_EXISTS_VALUE, stale.getRetcode());
        assertEquals(Set.of(first, second), new HashSet<>(stale.getMarkListList()));

        var moved = mark(SCENE, 3, "moved", 30);
        var accepted = changeMark(session, Operation.Operation_MOD, moved, first);
        assertEquals(0, accepted.getRetcode());
        assertEquals(Set.of(moved, second), new HashSet<>(accepted.getMarkListList()));
    }

    @Test
    void inazumaBoughsRespectLocksAndTargetLiveSpheresAcrossGroups() throws Exception {
        replace(GameData.getSceneDataMap(), 3, TestWorld.sceneData(3, SceneType.SCENE_WORLD));
        var tags = new ArrayList<BasePacket>();
        var island = new TestWorld.TestScene(world, 3, SceneType.SCENE_WORLD) {
            @Override public void broadcastPacket(BasePacket packet) {
                if (packet.getOpcode() == PacketOpcodes.EntityTagChangeNotify) tags.add(packet);
                super.broadcastPacket(packet);
            }
        };
        for (int id : List.of(70330064, 70330137, 70900380, 70290154, 70360001)) {
            replace(GameData.getGadgetDataMap(), id, JsonUtils.decode(
                    "{id:" + id + ",type:'Gadget',isInteractive:true}", GadgetData.class));
        }
        replace(GameData.getBuffDataMap(), 500301, JsonUtils.decode(
                "{serverBuffId:500301,groupId:53,time:15.5,serverBuffType:'SERVER_BUFF_TEAM',"
                        + "abilityName:'Electric_Fairy_Skill_Team_Part_1'}",
                emu.grasscutter.data.excels.BuffData.class));
        var player = new TestPlayers.TestPlayer(TestPlayers.server(), 810002);
        player.setWorld(world);
        player.setSceneId(3);
        player.setScene(island);
        world.transferResult = true;
        var data = JsonUtils.decode(
                "{id:10000140,name:'Vodyanitsa',hpBase:4050,fetters:[],"
                        + "skillDepot:{id:11401,skills:[],talents:[0]}}",
                emu.grasscutter.data.excels.avatar.AvatarData.class);
        data.getSkillDepot().onLoad();
        var character = new emu.grasscutter.game.avatar.Avatar(data);
        character.setOwner(player);
        var rider = new emu.grasscutter.game.entity.EntityAvatar(island, character);
        player.getTeamManager().getActiveTeam().add(rider);
        var before = rider.getAbilityControlBlock();
        player.getPosition().set(-5907, 171, -2606);
        var manager = player.getBuffManager();
        for (int area : List.of(11, 12, 13, 14, 17, 18)) {
            int type = area == 18 ? 70330137 : 70330064;
            var tree = electroGadget(island, type, area, 35, player.getPosition().clone());
            tree.setState(202);
            assertFalse(tree.toProto().getGadget().getIsEnableInteract());
            player.interactWith(tree.getId(), GadgetInteractReq.getDefaultInstance());
            assertFalse(manager.hasBuff(53));
            tree.setState(0);
            assertEquals(35, tree.toProto().getGadget().getInteractId());
            assertTrue(tree.toProto().getGadget().getIsEnableInteract());
            player.interactWith(tree.getId(), GadgetInteractReq.getDefaultInstance());
            assertTrue(manager.hasBuff(53));
            assertEquals(201, tree.getState());
            assertFalse(tree.toProto().getGadget().getIsEnableInteract());
            assertEquals(0f, rider.getGlobalAbilityValues().get("AVATAR_Electric_Core"));
            var core = electroGadget(island, area == 11 ? 70290154 : 70900380, area, 0,
                    player.getPosition().clone().addY(10));
            assertNotEquals(tree.getGroupId(), core.getGroupId());
            manager.onTick();
            assertEquals(1f, rider.getGlobalAbilityValues().get("AVATAR_Electric_Core"));
            assertEquals(List.of("_IS_ELECTRIC_CORE"), core.toProto().getTagListList());
            tags.clear();
            core.getGlobalAbilityValues().put("_IS_ELECTRIC_CORE", 0f);
            core.onAbilityValueUpdate();
            core.onAbilityValueUpdate();
            manager.onTick();
            assertTrue(core.toProto().getTagListList().isEmpty());
            assertEquals(0f, rider.getGlobalAbilityValues().get("AVATAR_Electric_Core"));
            core.setState(201);
            core.getGlobalAbilityValues().put("_IS_ELECTRIC_CORE", 1f);
            core.onAbilityValueUpdate();
            assertEquals(1, tags.size());
            sphereTag(tags.getFirst(), core.getId(), false);
            core.updateState(0);
            assertEquals(2, tags.size());
            sphereTag(tags.getLast(), core.getId(), true);
            manager.onTick();
            assertEquals(1f, rider.getGlobalAbilityValues().get("AVATAR_Electric_Core"));
            assertTrue(world.transfers.isEmpty());
            island.removeEntity(core);
            manager.onTick();
            assertEquals(0f, rider.getGlobalAbilityValues().get("AVATAR_Electric_Core"));
            tree.setInteractEnabled(false);
            int ticks = Math.ceilDiv(10000, emu.grasscutter.config.Configuration.GAME_INFO.tickRateMs);
            for (int i = 0; i < ticks; i++) island.getScheduler().runTasks();
            assertEquals(0, tree.getState());
            assertFalse(tree.toProto().getGadget().getIsEnableInteract());
            island.removeEntity(tree);
            manager.removeBuff(53);
            assertEquals(before, rider.getAbilityControlBlock());
            assertTrue(island.getElectrogranumGadgets().isEmpty());
        }
        for (var foreign : List.of(
                electroGadget(island, 70360001, 12, 35, new Position()),
                electroGadget(island, 70330064, 11, 0, new Position()),
                electroGadget(island, 70330064, 10, 35, new Position()),
                electroGadget(scene, 70330064, 11, 35, new Position()))) {
            assertEquals(0, foreign.toProto().getGadget().getInteractId());
        }
    }

    private static void sphereTag(BasePacket packet, int sphere, boolean add) throws Exception {
        var fields = com.google.protobuf.UnknownFieldSet.parseFrom(packet.getData());
        assertEquals("_IS_ELECTRIC_CORE", fields.getField(3).getLengthDelimitedList().getFirst().toStringUtf8());
        assertEquals(List.of(add ? 1L : 0L), fields.getField(4).getVarintList());
        assertEquals(List.of((long) sphere), fields.getField(12).getVarintList());
    }

    private EntityGadget electroGadget(Scene scene, int id, int area, int interact, Position position) {
        var gadget = new EntityGadget(scene, id, position);
        var meta = new emu.grasscutter.scripts.data.SceneGadget();
        meta.interact_id = interact;
        meta.area_id = area;
        gadget.setMetaGadget(meta);
        gadget.setConfigId(1001);
        gadget.setGroupId(interact == 35 ? 133223409 : 133223410);
        gadget.buildContent();
        scene.addEntity(gadget);
        return gadget;
    }

    @Test
    void jinrenWormholeRequiresElectrogranumAndProximityAndHonorsQuestLocks() throws Exception {
        var point = JsonUtils.decode(
                """
                {id:356,$type:'SceneTransPoint',type:'PORTAL',unlocked:true,
                 pos:{x:-1889,y:265,z:-4282},tranPos:{x:-2129,y:151,z:-4450}}
                """, PointData.class);
        replace(GameData.getScenePointEntryMap(), (3 << 16) + 356, new ScenePointEntry(3, point));
        replace(GameData.getSceneDataMap(), 3, TestWorld.sceneData(3, SceneType.SCENE_WORLD));
        replace(GameData.getBuffDataMap(), 500301, JsonUtils.decode(
                "{serverBuffId:500301,groupId:53,time:15.5,serverBuffType:'SERVER_BUFF_TEAM',"
                        + "abilityName:'Electric_Fairy_Skill_Team_Part_1'}",
                emu.grasscutter.data.excels.BuffData.class));
        var visitor = new TestPlayers.TestPlayer(TestPlayers.server(), 810001);
        visitor.setWorld(world);
        visitor.setSceneId(3);
        visitor.setScene(new TestWorld.TestScene(world, 3, SceneType.SCENE_WORLD));
        var session = new RecordingSession(visitor);
        world.transferResult = true;
        var request = SceneTransToPointReq.newBuilder().setSceneId(3).setPointId(356).build().toByteArray();
        var handler = new HandlerSceneTransToPointReq();
        visitor.getPosition().set(point.getPos());
        visitor.getUnlockedScenePoints(3).add(356);
        handler.handle(session, new byte[0], request);
        assertTrue(world.transfers.isEmpty());
        visitor.getUnlockedScenePoints(3).remove(356);
        replace(GameData.getGadgetDataMap(), 70330064,
                JsonUtils.decode("{id:70330064,type:'Gadget',isInteractive:true}", GadgetData.class));
        var bough = new EntityGadget(visitor.getScene(), 70330064, new Position(-1889, 210, -4282));
        var meta = new emu.grasscutter.scripts.data.SceneGadget();
        meta.interact_id = 35;
        meta.area_id = 10;
        bough.setMetaGadget(meta);
        bough.setConfigId(542001);
        bough.setGroupId(133220541);
        bough.buildContent();
        assertEquals(0, bough.toProto().getGadget().getInteractId());
        var avatarData = JsonUtils.decode(
                "{id:10000140,name:'Vodyanitsa',hpBase:4050,fetters:[],"
                        + "skillDepot:{id:11401,skills:[],talents:[0]}}",
                emu.grasscutter.data.excels.avatar.AvatarData.class);
        avatarData.getSkillDepot().onLoad();
        var character = new emu.grasscutter.game.avatar.Avatar(avatarData);
        character.setOwner(visitor);
        var rider = new emu.grasscutter.game.entity.EntityAvatar(visitor.getScene(), character);
        visitor.getTeamManager().getActiveTeam().add(rider);
        var before = rider.getAbilityControlBlock();
        bough.setGroupId(133220542);
        meta.area_id = 11;
        bough.buildContent();
        visitor.getScene().addEntity(bough);
        assertEquals(35, bough.toProto().getGadget().getInteractId());
        visitor.interactWith(bough.getId(), GadgetInteractReq.getDefaultInstance());
        assertFalse(visitor.getBuffManager().hasBuff(53));
        // The waypoint scene team must carry the listener before either the buff or Lua suite.
        visitor.getPosition().set(-1774, 226, -4122);
        visitor.sent.clear();
        visitor.getBuffManager().getJinrenFlight().prepareScene(visitor);
        assertTrue(visitor.sent.isEmpty());
        var flight = rider.getAbilityControlBlock();
        int base = before.getAbilityEmbryoListCount();
        int hook = emu.grasscutter.utils.Utils.abilityHash("GrapplingHookSkill_Ability");
        int listener = emu.grasscutter.utils.Utils.abilityHash("Avatar_Fly_Electric_Core_Play");
        int skill = emu.grasscutter.utils.Utils.abilityHash("SceneObj_Electric_Core");
        assertEquals(base + 1, flight.getAbilityEmbryoListCount());
        for (int i = 0; i < base; i++) {
            var original = before.getAbilityEmbryoList(i);
            var current = flight.getAbilityEmbryoList(i);
            assertEquals(original.getAbilityId(), current.getAbilityId());
            assertEquals(original.getAbilityNameHash() == hook ? listener : original.getAbilityNameHash(),
                    current.getAbilityNameHash());
        }
        assertEquals(skill, flight.getAbilityEmbryoList(base).getAbilityNameHash());
        assertEquals(base + 1, flight.getAbilityEmbryoList(base).getAbilityId());
        assertFalse(visitor.getBuffManager().hasBuff(53));
        visitor.getPosition().set(-1889, 210, -4282);
        visitor.interactWith(bough.getId(), GadgetInteractReq.getDefaultInstance());
        assertTrue(visitor.getBuffManager().hasBuff(53));
        assertEquals(flight, rider.getAbilityControlBlock());
        assertEquals(0f, rider.getGlobalAbilityValues().get("AVATAR_Electric_Core"));
        var charges = visitor.sent.stream().filter(p ->
                p instanceof emu.grasscutter.server.packet.send.PacketAvatarSkillInfoNotify)
                .findFirst().orElseThrow();
        var skills = emu.grasscutter.net.proto.AvatarSkillInfoNotifyOuterClass.AvatarSkillInfoNotify
                .parseFrom(charges.getData());
        assertEquals(Set.of(20033, 20034), skills.getSkillMapMap().keySet());
        replace(GameData.getGadgetDataMap(), 70900380,
                JsonUtils.decode("{id:70900380,type:'Gadget'}", GadgetData.class));
        var core = new EntityGadget(visitor.getScene(), 70900380, new Position(-1889, 215, -4282));
        core.setConfigId(542002);
        core.setGroupId(133220541);
        visitor.getScene().addEntity(core);
        visitor.getBuffManager().onTick();
        assertEquals(0f, rider.getGlobalAbilityValues().get("AVATAR_Electric_Core"));
        var electric = JsonUtils.decode(
                """
                {abilityName:'SceneObj_Electric_Core',modifiers:{
                  Unrelated:{},Electric_Core_SwitchAirSkill:{},UNIQUE_Electric_Core_Ability:{},LinePre:{}}}
                """, emu.grasscutter.data.binout.AbilityData.class);
        replace(GameData.getAbilityDataMap(), electric.abilityName, electric);
        // The client has already attached the air skill. Only supply the two missing effects.
        rider.getInstancedModifiers().put(72, new emu.grasscutter.game.ability.AbilityModifierController(
                null, electric, electric.modifiers.get("Electric_Core_SwitchAirSkill")));
        visitor.getScene().removeEntity(core);
        core.setGroupId(133220542);
        var sphereMeta = new emu.grasscutter.scripts.data.SceneGadget();
        sphereMeta.area_id = 11;
        core.setMetaGadget(sphereMeta);
        visitor.getScene().addEntity(core);
        visitor.sent.clear();
        visitor.getBuffManager().onTick();
        assertEquals(flight, rider.getAbilityControlBlock());
        assertEquals(1f, rider.getGlobalAbilityValues().get("HAS_ELECTRIC_FAIRY_BUFF"));
        var supplied = jinrenEffects(visitor.sent.getFirst(), rider.getId(), base + 1, skill, false);
        assertEquals(Set.of(2, 3), supplied.keySet());
        assertEquals(2, new HashSet<>(supplied.values()).size());
        var eligibility = emu.grasscutter.net.proto.AbilityInvocationsNotifyOuterClass
                .AbilityInvocationsNotify.parseFrom(visitor.sent.get(1).getData());
        assertEquals(2, eligibility.getInvokesCount());
        for (var change : eligibility.getInvokesList()) {
            assertEquals(core.getId(), change.getEntityId());
        }
        assertFalse(core.getGlobalAbilityValues().containsKey("HAS_ELECTRIC_FAIRY_BUFF"));
        var packet = emu.grasscutter.net.proto.AbilityInvocationsNotifyOuterClass
                .AbilityInvocationsNotify.parseFrom(visitor.sent.getLast().getData());
        var globals = new java.util.HashMap<String, Float>();
        for (var invoke : packet.getInvokesList()) {
            assertEquals(rider.getId(), invoke.getEntityId());
            assertTrue(invoke.hasHead());
            assertEquals(emu.grasscutter.net.proto.AbilityInvokeArgumentOuterClass.AbilityInvokeArgument
                    .AbilityInvokeArgument_ABILITY_META_GLOBAL_FLOAT_VALUE, invoke.getArgumentType());
            var entry = emu.grasscutter.net.proto.AbilityScalarValueEntryOuterClass
                    .AbilityScalarValueEntry.parseFrom(invoke.getAbilityData());
            globals.put(entry.getKey().getStr(), entry.getFloatValue());
        }
        assertEquals(1f, globals.get("HAS_ELECTRIC_FAIRY_BUFF"));
        assertEquals(1f, globals.get("AVATAR_Electric_Core"));
        visitor.sent.clear();
        visitor.getBuffManager().onTick();
        assertTrue(visitor.sent.isEmpty());
        // A server-side LightCore global and an unrelated entity's init are not confirmation.
        core.getGlobalAbilityValues().put("_IS_ELECTRIC_CORE", 1f);
        visitor.getBuffManager().getJinrenFlight().onClientAbilityInit(bough.getId());
        visitor.getBuffManager().onTick();
        assertTrue(visitor.sent.isEmpty());
        visitor.getBuffManager().getJinrenFlight().onClientAbilityInit(core.getId());
        rider.getGlobalAbilityValues().put("AVATAR_Electric_Core", 0f);
        visitor.getBuffManager().onTick();
        assertEquals(1, visitor.sent.size());
        assertEquals(1f, rider.getGlobalAbilityValues().get("AVATAR_Electric_Core"));
        visitor.sent.clear();
        visitor.getBuffManager().getJinrenFlight().onClientAbilityInit(core.getId());
        visitor.getBuffManager().onTick();
        assertTrue(visitor.sent.isEmpty());
        core.setState(201);
        visitor.getBuffManager().onTick();
        assertEquals(supplied, jinrenEffects(visitor.sent.getFirst(), rider.getId(), base + 1, skill, true));
        assertTrue(rider.getInstancedModifiers().containsKey(72));
        assertEquals(0f, rider.getGlobalAbilityValues().get("AVATAR_Electric_Core"));
        core.setState(0);
        visitor.getPosition().set(-1889, 230, -4282);
        visitor.getBuffManager().onTick();
        assertEquals(1f, rider.getGlobalAbilityValues().get("AVATAR_Electric_Core"));
        visitor.getPosition().set(-1889, 230.1f, -4282);
        visitor.getBuffManager().onTick();
        assertEquals(0f, rider.getGlobalAbilityValues().get("AVATAR_Electric_Core"));
        visitor.getPosition().set(bough.getPosition());
        visitor.getBuffManager().onTick();
        assertEquals(flight, rider.getAbilityControlBlock());
        assertEquals(201, bough.getState());
        assertFalse(bough.toProto().getGadget().getIsEnableInteract());
        assertTrue(world.transfers.isEmpty());
        int ticks = Math.ceilDiv(10000, emu.grasscutter.config.Configuration.GAME_INFO.tickRateMs);
        for (int i = 0; i < ticks; i++) visitor.getScene().getScheduler().runTasks();
        assertEquals(0, bough.getState());
        assertTrue(bough.toProto().getGadget().getIsEnableInteract());
        handler.handle(session, new byte[0], request);
        assertTrue(world.transfers.isEmpty());
        visitor.getPosition().set(point.getPos());
        visitor.getForceLockedScenePoints(3).add(356);
        handler.handle(session, new byte[0], request);
        assertTrue(world.transfers.isEmpty());
        visitor.getForceLockedScenePoints(3).remove(356);
        handler.handle(session, new byte[0], request);
        assertEquals(0, SceneTransToPointRsp.parseFrom(session.last.getData()).getRetcode());
        assertTrue(world.transfers.getFirst().getTeleportTo().equal3d(point.getTranPos()));
        assertFalse(visitor.getUnlockedScenePoints(3).contains(356));
        visitor.getPosition().set(point.getTranPos());
        visitor.getBuffManager().onTick();
        assertEquals(before, rider.getAbilityControlBlock());
        visitor.getPosition().set(point.getPos());
        visitor.getBuffManager().onTick();
        assertEquals(flight, rider.getAbilityControlBlock());
        visitor.getBuffManager().removeBuff(53);
        assertEquals(flight, rider.getAbilityControlBlock());
        visitor.getPosition().set(point.getTranPos());
        visitor.getBuffManager().onTick();
        assertEquals(before, rider.getAbilityControlBlock());
        assertEquals(0f, rider.getGlobalAbilityValues().get("HAS_ELECTRIC_FAIRY_BUFF"));
        assertEquals(0f, rider.getGlobalAbilityValues().get("AVATAR_Electric_Core"));
    }

    private static Map<Integer, Integer> jinrenEffects(
            BasePacket packet, int avatar, int slot, int hash, boolean removing) throws Exception {
        var message = emu.grasscutter.net.proto.AbilityInvocationsNotifyOuterClass
                .AbilityInvocationsNotify.parseFrom(packet.getData());
        var ids = new java.util.HashMap<Integer, Integer>();
        for (var invoke : message.getInvokesList()) {
            assertEquals(avatar, invoke.getEntityId());
            assertEquals(slot, invoke.getHead().getInstancedAbilityId());
            var change = emu.grasscutter.net.proto.AbilityMetaModifierChangeOuterClass
                    .AbilityMetaModifierChange.parseFrom(invoke.getAbilityData());
            assertEquals("SceneObj_Electric_Core", change.getParentAbilityName().getStr());
            assertEquals(hash, emu.grasscutter.utils.Utils.abilityHash(change.getParentAbilityName().getStr()));
            assertEquals("Default", change.getParentAbilityOverride().getStr());
            assertEquals(avatar, change.getApplyEntityId());
            assertEquals(removing ? 1 : 0, change.getActionValue());
            assertNull(ids.put(change.getModifierLocalId(), invoke.getHead().getInstancedModifierId()));
        }
        return ids;
    }

    @Test
    void capeOathPortalUsesItsLandingWithoutUnlockingAWaypoint() throws Exception {
        var point = JsonUtils.decode(
                """
                {id:25,$type:'SceneTransPoint',type:'PORTAL',unlocked:true,
                 pos:{x:1558,y:376,z:-2085},tranPos:{x:1649,y:207,z:-2589}}
                """, PointData.class);
        replace(GameData.getScenePointEntryMap(), (3 << 16) + 25, new ScenePointEntry(3, point));
        replace(GameData.getSceneDataMap(), 3, TestWorld.sceneData(3, SceneType.SCENE_WORLD));
        host.setSceneId(3);
        world.transferResult = true;
        var session = new RecordingSession(host);
        var request = SceneTransToPointReq.newBuilder().setSceneId(3).setPointId(25).build();
        var handler = new HandlerSceneTransToPointReq();
        var cape = new TestWorld.TestScene(world, 3, SceneType.SCENE_WORLD);
        host.setScene(cape);
        var controller = new SceneGroupInstance(
                emu.grasscutter.scripts.data.SceneGroup.of(Scene.CAPE_OATH_CONTROLLER), host);
        cape.getScriptManager().getCachedGroupInstances().put(Scene.CAPE_OATH_CONTROLLER, controller);
        host.getPosition().set(point.getPos());
        host.getUnlockedScenePoints(3).add(25);
        for (int delivered = 0; delivered < 3; delivered++) {
            controller.getCachedVariables().put("key", delivered);
            assertFalse(cape.isCapeOathSolved());
            handler.handle(session, new byte[0], request.toByteArray());
            assertTrue(world.transfers.isEmpty());
        }
        host.getUnlockedScenePoints(3).remove(25);
        controller.getCachedVariables().put("key", 3);
        assertTrue(cape.isCapeOathSolved());
        host.getPosition().set(1558, 270, -2085);
        handler.handle(session, new byte[0], request.toByteArray());
        assertNotEquals(0, SceneTransToPointRsp.parseFrom(session.last.getData()).getRetcode());
        host.getPosition().set(point.getPos());
        host.getForceLockedScenePoints(3).add(25);
        handler.handle(session, new byte[0], request.toByteArray());
        assertTrue(world.transfers.isEmpty());
        host.getForceLockedScenePoints(3).remove(25);
        handler.handle(session, new byte[0], request.toByteArray());
        assertEquals(0, SceneTransToPointRsp.parseFrom(session.last.getData()).getRetcode());
        assertTrue(world.transfers.getFirst().getTeleportTo().equal3d(point.getTranPos()));
        assertFalse(host.getUnlockedScenePoints(3).contains(25));
    }

    @Test
    void iceboundCampUnlocksUseOnlyTheHostsCompletedParent() {
        var overworld = new TestWorld.TestScene(world, 3, SceneType.SCENE_WORLD);
        var guest = new RecordingPlayer();
        guest.setWorld(world);
        var finished = new GameMainQuest() {
            @Override public boolean isFinished() { return true; }
        };
        var gates = Map.of(133722953, 77113, 133723954, 77135, 133724958, 77136);
        for (var gate : gates.entrySet()) {
            int group = gate.getKey(), quest = gate.getValue();
            guest.getQuestManager().getMainQuests().put(quest, finished);
            assertFalse(OpenWorldSpawnHelper.maySpawnMonster(overworld, group, 1, 20090101));
            host.getQuestManager().getMainQuests().put(quest, new GameMainQuest());
            assertFalse(IceboundCamps.available(world, group));
            host.getQuestManager().getMainQuests().put(quest, finished);
            assertTrue(OpenWorldSpawnHelper.maySpawnMonster(overworld, group, 1, 20090101));
            for (int other : gates.keySet())
                assertEquals(group == other, IceboundCamps.available(world, other));
            host.getQuestManager().getMainQuests().remove(quest);
        }
        for (int group : List.of(133719951, 133722952, 133724955, 133724956, 133724957,
                133746003, 133722089, 133722152)) {
            assertTrue(OpenWorldSpawnHelper.maySpawnMonster(overworld, group, 1, 20090101));
        }
    }

    @Test
    void iceboundMarkersUseTheCorrectUndergroundLayer() {
        assertEquals(0, IceboundCamps.mapLayer(133719951));
        assertEquals(0, IceboundCamps.mapLayer(133723954));
        assertEquals(2901, IceboundCamps.mapLayer(133723301));
        for (int group : List.of(133722952, 133722953)) assertEquals(3101, IceboundCamps.mapLayer(group));
        assertEquals(3303, IceboundCamps.mapLayer(133724955));
        for (int group : List.of(133724956, 133724957, 133724958))
            assertEquals(3302, IceboundCamps.mapLayer(group));
    }

    @Test
    void windriseOnlyReplaysItsEyeWhileTheQuestNeedsIt() {
        var mondstadt = new TestWorld.TestScene(world, 3, SceneType.SCENE_WORLD);
        var data = JsonUtils.decode(
                "{subId:37303,mainId:373,finishCond:[],failCond:[]}", QuestData.class);
        replace(GameData.getQuestDataMap(), 37303, data);
        var parent = new GameMainQuest() {
            final Map<Integer, GameQuest> children = new java.util.HashMap<>();
            @Override public Map<Integer, GameQuest> getChildQuests() { return children; }
        };
        var quest = new GameQuest(parent, data);
        parent.getChildQuests().put(37303, quest);
        host.getQuestManager().getMainQuests().put(373, parent);
        assertFalse(OpenWorldSpawnHelper.maySpawnMonster(mondstadt, 133001305, 1307, 20020101));
        quest.setState(QuestState.QUEST_STATE_UNFINISHED);
        assertTrue(OpenWorldSpawnHelper.maySpawnMonster(mondstadt, 133001305, 1307, 20020101));
        assertFalse(OpenWorldSpawnHelper.usesTimedMonsterCooldown(mondstadt, 133001305, 20020101));
        quest.setState(QuestState.QUEST_STATE_FINISHED);
        assertFalse(OpenWorldSpawnHelper.maySpawnMonster(mondstadt, 133001305, 1307, 20020101));
        assertTrue(OpenWorldSpawnHelper.maySpawnMonster(mondstadt, 133001186, 1307, 20020101));
        assertTrue(OpenWorldSpawnHelper.maySpawnMonster(mondstadt, 133001294, 1261, 20020101));
    }

    @Test
    void waypointTransferUsesItsPositionWhenTheSlipCheckpointHasAZeroDestination()
            throws Exception {
        var point =
                JsonUtils.decode(
                        """
                        {id:19,$type:'DungeonSlipRevivePoint',tranPos:{x:0,y:0,z:0},pos:{x:10,y:20,z:30}}
                        """,
                        PointData.class);
        replace(
                GameData.getScenePointEntryMap(),
                (SCENE << 16) + 19,
                new ScenePointEntry(SCENE, point));
        replace(
                GameData.getSceneDataMap(),
                SCENE,
                TestWorld.sceneData(SCENE, SceneType.SCENE_DUNGEON));
        host.setSceneId(SCENE);
        host.getUnlockedScenePoints(SCENE).add(19);
        world.transferResult = true;
        var session = new RecordingSession(host);
        var request = SceneTransToPointReq.newBuilder().setSceneId(SCENE).setPointId(19).build();
        new HandlerSceneTransToPointReq().handle(session, new byte[0], request.toByteArray());
        assertEquals(0, SceneTransToPointRsp.parseFrom(session.last.getData()).getRetcode());
        assertEquals(10f, world.transfers.getFirst().getTeleportTo().getX());
    }

    private GetScenePointRsp mapPoints() throws Exception {
        return GetScenePointRsp.parseFrom(new PacketGetScenePointRsp(host, SCENE).getData());
    }

    @Test
    void winterBreachIsExplorableBeforeActivationOnAnExistingHighRankSave() throws Exception {
        int point = 2364;
        var entry = JsonUtils.decode("""
                {id:41,sceneId:%d,dungeonEntryId:2364,isShowInAdvHandbook:true,
                 condComb:'LOGIC_OR',NCPHMNJMPKB:[
                   {type:'DUNGEON_ENTRY_CONDITION_LEVEL',param1:10},
                   {type:'DUNGEON_ENTRY_CONDITION_QUEST',param1:35802}]}
                """.formatted(SCENE), DungeonEntryData.class);
        replace(GameData.getDungeonEntryDataMap(), 41, entry);
        replace(GameData.getScenePointsPerScene(), SCENE, List.of(point));
        replace(GameData.getScenePointEntryMap(), (SCENE << 16) + point,
                new ScenePointEntry(SCENE, JsonUtils.decode(
                        "{id:2364,$type:'DungeonEntry',dungeonIds:[4719,4720,4721,4722]}",
                        PointData.class)));
        host.level = 9;
        assertTrue(mapPoints().getToBeExploreDungeonEntryListList().isEmpty());
        for (int rank : List.of(10, 58)) {
            host.level = rank;
            var map = mapPoints();
            assertEquals(List.of(point), map.getToBeExploreDungeonEntryListList());
            assertFalse(map.getUnlockedPointListList().contains(point));
            assertFalse(host.getUnlockedScenePoints(SCENE).contains(point));
            assertTrue(host.getPendingTransPointRewards(SCENE).isEmpty());
        }
        host.getForceLockedScenePoints(SCENE).add(point);
        assertTrue(mapPoints().getToBeExploreDungeonEntryListList().isEmpty());
        host.getForceLockedScenePoints(SCENE).remove(point);
        host.getScenePointVisibility(SCENE).put(point, false);
        assertTrue(mapPoints().getToBeExploreDungeonEntryListList().isEmpty());
        host.getScenePointVisibility(SCENE).remove(point);
        host.getUnlockedScenePoints(SCENE).add(point);
        assertTrue(mapPoints().getToBeExploreDungeonEntryListList().isEmpty());
        assertTrue(mapPoints().getUnlockedPointListList().contains(point));
        host.getUnlockedScenePoints(SCENE).remove(point);
        replace(GameData.getScenePointEntryMap(), (SCENE << 16) + point,
                new ScenePointEntry(SCENE, JsonUtils.decode(
                        "{id:2364,$type:'DungeonEntry',groupLimit:true}", PointData.class)));
        assertTrue(mapPoints().getToBeExploreDungeonEntryListList().isEmpty());
    }

    @Test
    void dungeonDiscoveryHonorsTheOriginalRankOrQuestConditions() throws Exception {
        int entryId = 991745;
        int pointId = 9;
        int questId = 991746;
        int parentId = 991747;
        var entry =
                JsonUtils.decode(
                        """
                        {id:%d,sceneId:%d,dungeonEntryId:%d,condComb:'LOGIC_OR',NCPHMNJMPKB:[
                          {type:'DUNGEON_ENTRY_CONDITION_LEVEL',param1:10},
                          {type:'DUNGEON_ENTRY_CONDITION_QUEST',param1:%d}]}
                        """
                                .formatted(entryId, SCENE, pointId, questId),
                        DungeonEntryData.class);
        replace(GameData.getDungeonEntryDataMap(), entryId, entry);
        replace(
                GameData.getQuestDataMap(),
                questId,
                JsonUtils.decode(
                        "{subId:%d,mainId:%d}".formatted(questId, parentId), QuestData.class));
        var completedQuest = new GameQuest();
        completedQuest.setState(QuestState.QUEST_STATE_UNFINISHED);
        host.getQuestManager()
                .getMainQuests()
                .put(
                        parentId,
                        new GameMainQuest() {
                            @Override
                            public Map<Integer, GameQuest> getChildQuests() {
                                return Map.of(questId, completedQuest);
                            }
                        });

        host.level = 9;
        var session = new RecordingSession(host);
        var handler = new HandlerGetDungeonEntryExploreConditionReq();
        var req =
                GetDungeonEntryExploreConditionReq.newBuilder()
                        .setSceneId(SCENE)
                        .setDungeonEntryConfigId(entryId)
                        .setPointId(pointId);
        handler.handle(session, new byte[0], req.build().toByteArray());
        assertEquals(
                10,
                GetDungeonEntryExploreConditionRsp.parseFrom(session.last.getData())
                        .getDungeonEntryCond()
                        .getParam1());

        completedQuest.setState(QuestState.QUEST_STATE_FINISHED);
        handler.handle(session, new byte[0], req.build().toByteArray());
        assertEquals(PacketOpcodes.DungeonEntryToBeExploreNotify, session.last.getOpcode());

        host.level = 10;
        completedQuest.setState(QuestState.QUEST_STATE_UNFINISHED);
        var header = PacketHead.newBuilder().setClientSequenceId(123).build().toByteArray();
        handler.handle(session, header, req.build().toByteArray());
        assertEquals(PacketOpcodes.GetDungeonEntryExploreConditionRsp, session.previous.getOpcode());
        assertEquals(123, PacketHead.parseFrom(session.previous.getHeader()).getClientSequenceId());
        var allowed = GetDungeonEntryExploreConditionRsp.parseFrom(session.previous.getData());
        assertEquals(0, allowed.getRetcode());
        assertFalse(allowed.hasDungeonEntryCond());
        assertEquals(PacketOpcodes.DungeonEntryToBeExploreNotify, session.last.getOpcode());

        handler.handle(
                session, new byte[0], req.setPointId(777).build().toByteArray());
        assertNotEquals(
                0,
                GetDungeonEntryExploreConditionRsp.parseFrom(session.last.getData()).getRetcode());
    }

    @Test
    void onlyMonstersAdvanceTheDungeonKillCount() {
        var dungeon = new Scene(world, TestWorld.sceneData(DESTINATION, SceneType.SCENE_DUNGEON));
        replace(
                GameData.getGadgetDataMap(),
                GADGET_ID,
                JsonUtils.decode("{id:%d,type:'Gadget'}".formatted(GADGET_ID), GadgetData.class));
        var crate =
                new EntityGadget(dungeon, GADGET_ID, new Position()) {
                    @Override
                    public void onDeath(int killerId) {}
                };
        var data =
                JsonUtils.decode(
                        "{id:991748,hpBase:100,affix:[],propGrowCurves:[]}", MonsterData.class);
        var monster =
                new EntityMonster(dungeon, data, new Position(), new Position(), 1) {
                    @Override
                    public void onDeath(int killerId) {}
                };
        dungeon.getEntities().put(crate.getId(), crate);
        dungeon.getEntities().put(monster.getId(), monster);
        dungeon.killEntity(crate);
        assertEquals(0, dungeon.getKilledMonsterCount());
        dungeon.killEntity(monster);
        assertEquals(1, dungeon.getKilledMonsterCount());
    }

    @Test
    void repeatingAQueuedDungeonExitRunsOnlyTheNewestTransfer() throws Exception {
        replace(
                GameData.getSceneDataMap(),
                SCENE,
                TestWorld.sceneData(SCENE, SceneType.SCENE_WORLD));
        host.setSceneId(SCENE);
        world.transferResult = true;
        var superseded =
                world.queueTransferPlayerToScene(host, SCENE, new Position(10, 0, 0), 1500);
        var latest = world.queueTransferPlayerToScene(host, SCENE, new Position(20, 0, 0), 0);
        latest.get(5, TimeUnit.SECONDS);
        assertTrue(superseded.isCancelled());
        assertNull(host.getQueuedTeleport());
        assertEquals(
                List.of(20f), world.transfers.stream().map(p -> p.getTeleportTo().getX()).toList());
    }

    @Test
    void backMyWorldFromTheTeapotUsesTheHomeExitDespiteMultiplayerMode() throws Exception {
        var server = TestPlayers.server();
        var homeOwner =
                new Player() {
                    private final GameHome home = GameHome.create(991755);

                    @Override
                    public GameHome getHome() {
                        return home;
                    }
                };
        var home = new HomeWorld(server, homeOwner);
        host.setWorld(home);
        host.setPrevScene(2202);
        var returnScene = new AtomicInteger();
        var field = GameServer.class.getDeclaredField("homeWorldMPSystem");
        field.setAccessible(true);
        field.set(
                server,
                new HomeWorldMPSystem(server) {
                    @Override
                    public boolean leaveCoop(Player player, int sceneId) {
                        assertSame(host, player);
                        returnScene.set(sceneId);
                        return true;
                    }
                });
        var session =
                new RecordingSession(host) {
                    @Override
                    public GameServer getServer() {
                        return server;
                    }
                };
        new HandlerBackMyWorldReq().handle(session, new byte[0], new byte[0]);
        assertEquals(0, BackMyWorldRsp.parseFrom(session.last.getData()).getRetcode());
        assertEquals(3, returnScene.get());
    }

    private static MapMarkPoint mark(int sceneId, int layer, String name, int x) {
        return MapMarkPoint.newBuilder()
                .setSceneId(sceneId)
                .setMapLayerId(layer)
                .setName(name)
                .setPos(new Position(x, 0, 30).toProto())
                .build();
    }

    private MarkMapRsp changeMark(
            RecordingSession session, Operation operation, MapMarkPoint mark, MapMarkPoint old)
            throws Exception {
        var req = MarkMapReq.newBuilder().setOp(operation).setMark(mark);
        if (old != null) req.setOld(old);
        host.getMapMarksManager().handleMapMarkReq(req.build());
        return MarkMapRsp.parseFrom(session.last.getData());
    }

    private EntityGadget plant(boolean hostOnly) {
        replace(
                GameData.getGatherDataMap(),
                POINT_TYPE,
                JsonUtils.decode(
                        """
                        {pointType:%d,gadgetId:%d,itemId:%d,isForbidGuest:%s}
                        """
                                .formatted(POINT_TYPE, GADGET_ID, ITEM, hostOnly),
                        GatherData.class));
        replace(
                GameData.getItemDataMap(),
                ITEM,
                JsonUtils.decode(
                        "{id:%d,itemType:'ITEM_MATERIAL'}".formatted(ITEM), ItemData.class));
        var gadget = gadget();
        gadget.setPointType(POINT_TYPE);
        gadget.replaceContent(new GadgetGatherObject(gadget));
        return gadget;
    }

    private EntityGadget gadget() {
        replace(
                GameData.getGadgetDataMap(),
                GADGET_ID,
                JsonUtils.decode(
                        "{id:%d,type:'GatherObject'}".formatted(GADGET_ID), GadgetData.class));
        return new EntityGadget(scene, GADGET_ID, new Position());
    }

    private <K, T> void replace(Map<K, T> map, K id, T value) {
        var old = map.put(id, value);
        restore.add(() -> {
            if (old == null) map.remove(id);
            else map.put(id, old);
        });
    }

    private static PersonalSceneJumpRsp jump(
            RecordingSession session, HandlerPersonalSceneJumpReq handler, int pointId)
            throws Exception {
        var req = PersonalSceneJumpReq.newBuilder().setPointId(pointId).build();
        handler.handle(session, new byte[0], req.toByteArray());
        return PersonalSceneJumpRsp.parseFrom(session.last.getData());
    }

    private static final class RecordingPlayer extends TestWorld.TestPlayer {
        final QuestEventRecorder quests = new QuestEventRecorder(this);
        boolean refuseHarvest;
        int received;
        private final Inventory inventory =
                new Inventory(this) {
                    @Override
                    public boolean addItem(GameItem item, ActionReason reason) {
                        if (refuseHarvest) return false;
                        received += item.getCount();
                        return true;
                    }
                };

        @Override
        public Inventory getInventory() {
            return inventory;
        }

        @Override
        public QuestManager getQuestManager() {
            return quests.manager();
        }

        @Override
        public void save() {}
    }

    private static class RecordingSession extends GameSession {
        final Player player;
        BasePacket previous;
        BasePacket last;

        RecordingSession(Player player) {
            super(null);
            this.player = player;
        }

        @Override
        public Player getPlayer() {
            return player;
        }

        @Override
        public void send(BasePacket packet) {
            previous = last;
            last = packet;
        }
    }
}
