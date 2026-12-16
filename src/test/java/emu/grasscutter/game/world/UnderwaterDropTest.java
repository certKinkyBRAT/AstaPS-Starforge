package emu.grasscutter.game.world;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.ItemData;
import emu.grasscutter.data.excels.monster.MonsterData;
import emu.grasscutter.data.excels.scene.SceneData;
import emu.grasscutter.game.drop.DropData;
import emu.grasscutter.game.drop.DropSystemLegacy;
import emu.grasscutter.game.entity.EntityItem;
import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.inventory.GameItem;
import emu.grasscutter.game.inventory.Inventory;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.ActionReason;
import emu.grasscutter.game.systems.TestPlayers;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.proto.CombatInvocationsNotifyOuterClass.CombatInvocationsNotify;
import emu.grasscutter.net.proto.CombatInvokeEntryOuterClass.CombatInvokeEntry;
import emu.grasscutter.net.proto.CombatTypeArgumentOuterClass.CombatTypeArgument;
import emu.grasscutter.net.proto.EntityForceSyncReqOuterClass.EntityForceSyncReq;
import emu.grasscutter.net.proto.EntityForceSyncRspOuterClass.EntityForceSyncRsp;
import emu.grasscutter.net.proto.EntityMoveInfoOuterClass.EntityMoveInfo;
import emu.grasscutter.net.proto.GadgetBornTypeOuterClass.GadgetBornType;
import emu.grasscutter.net.proto.GadgetInteractReqOuterClass.GadgetInteractReq;
import emu.grasscutter.net.proto.GadgetInteractRspOuterClass.GadgetInteractRsp;
import emu.grasscutter.net.proto.InteractTypeOuterClass.InteractType;
import emu.grasscutter.net.proto.MotionInfoOuterClass.MotionInfo;
import emu.grasscutter.net.proto.MotionStateOuterClass.MotionState;
import emu.grasscutter.net.proto.SceneEntityAppearNotifyOuterClass.SceneEntityAppearNotify;
import emu.grasscutter.net.proto.SceneEntityMoveNotifyOuterClass.SceneEntityMoveNotify;
import emu.grasscutter.net.proto.VisionTypeOuterClass.VisionType;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.recv.HandlerCombatInvocationsNotify;
import emu.grasscutter.server.packet.recv.HandlerEntityForceSyncReq;
import emu.grasscutter.utils.JsonUtils;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
class UnderwaterDropTest {
    private final TestPlayers.TestPlayer player = new TestPlayers.TestPlayer(TestPlayers.server(), 74936);
    private final Scene scene = new Scene(new World(player), JsonUtils.decode("{id:3}", SceneData.class)) {
        @Override public void broadcastPacket(BasePacket packet) { player.sent.add(packet); }
    };
    private final ItemData material = JsonUtils.decode(
            "{id:112080,itemType:'ITEM_MATERIAL',gadgetId:70600051,stackLimit:9999}", ItemData.class);
    private ItemData old;

    @BeforeEach
    void setup() {
        player.setWorld(scene.getWorld());
        player.setScene(scene);
        var session = new GameSession(TestPlayers.server()) {
            @Override public void send(BasePacket packet) { player.sent.add(packet); }
        };
        session.setPlayer(player);
        old = GameData.getItemDataMap().put(material.getId(), material);
    }

    @AfterEach
    void restore() {
        if (old == null) GameData.getItemDataMap().remove(material.getId());
        else GameData.getItemDataMap().put(material.getId(), old);
    }

    private EntityMonster monster(int id) {
        var data = JsonUtils.decode("{id:" + id
                + ",type:'MONSTER_ORDINARY',hpBase:1000,affix:[],hpDrops:[],defenseBase:200}", MonsterData.class);
        return new EntityMonster(scene, data, new Position(3331, 421, 4094), new Position(), 90);
    }

    @Test
    void investigationLootIsAlreadyPlacedAtDepthAndCollectible() throws Exception {
        var seal = monster(26153101);
        scene.addItemEntity(material.getId(), 3, seal);
        var packet = SceneEntityAppearNotify.parseFrom(player.sent.getLast().getData());
        assertEquals(VisionType.VisionType_VISION_MEET, packet.getAppearType());
        assertEquals(1, packet.getEntityListCount());
        var entity = packet.getEntityList(0);
        assertEquals(421f, entity.getMotionInfo().getPos().getY());
        assertEquals(entity.getMotionInfo().getPos(), entity.getEntityAuthorityInfo().getBornPos());
        var gadget = entity.getGadget();
        assertEquals(GadgetBornType.GadgetBornType_GADGET_BORN_GROUND, gadget.getBornType());
        assertEquals(MotionState.MotionState_MOTION_STANDBY, entity.getMotionInfo().getState());
        assertEquals(entity.getMotionInfo().getState(), entity.getInterpolateMoveInfo().getState());
        assertEquals(421000, entity.getInterpolateMoveInfo().getPos().getY());
        assertTrue(gadget.getIsEnableInteract());
        assertEquals(70600051, gadget.getGadgetId());
        assertFalse(gadget.hasGatherGadget());
        assertEquals(112080, gadget.getTrifleGadget().getItem().getItemId());
        assertEquals(3, gadget.getTrifleGadget().getItem().getMaterial().getCount());
        var drop = (EntityItem) scene.getEntityById(entity.getEntityId());
        assertEquals(3, drop.getCount());
        assertEquals(70600051, drop.getItemData().getGadgetId());
        assertEquals(gadget, drop.toProto().getGadget());
    }

    @Test
    void allThreeFontemerMaterialsRetainTheirOwnRarityModelAndIdentity() {
        var ray = monster(26151101);
        for (int i = 0; i < 3; i++) {
            int itemId = 112080 + i;
            int model = 70600051 + i;
            var data = JsonUtils.decode("{id:" + itemId + ",itemType:'ITEM_MATERIAL',gadgetId:"
                    + model + ",stackLimit:9999}", ItemData.class);
            var drop = EntityItem.fromDrop(ray, player, data, new Position(3331, 424, 4094), 1, true);
            var gadget = drop.toProto().getGadget();
            assertEquals(model, gadget.getGadgetId());
            assertEquals(itemId, gadget.getTrifleGadget().getItem().getItemId());
            assertEquals(GadgetBornType.GadgetBornType_GADGET_BORN_GROUND, gadget.getBornType());
        }
    }

    @Test
    void pickingUpLootPaysTheOriginalStackOnceAndKeepsItWhenFull() throws Exception {
        var collector = new Player() {
            boolean full = true;
            int received;
            int credit;
            final Inventory bag = new Inventory(this) {
                @Override public boolean addItem(GameItem item, ActionReason reason) {
                    assertEquals(ActionReason.SubfieldDrop, reason);
                    assertEquals(112080, item.getItemId());
                    if (full) return false;
                    received += item.getCount();
                    return true;
                }
            };
            @Override public Inventory getInventory() { return bag; }
            @Override public void onGadgetInteracted(int id) { credit = id; }
        };
        collector.setScene(scene);
        scene.addItemEntity(material.getId(), 3, monster(26153101));
        var drop = (EntityItem) scene.getEntities().values().iterator().next();
        var request = GadgetInteractReq.newBuilder().setGadgetEntityId(drop.getId())
                .setGadgetId(70600051).build();
        collector.interactWith(drop.getId(), request);
        assertSame(drop, scene.getEntityById(drop.getId()));
        assertEquals(0, collector.received);
        collector.full = false;
        collector.interactWith(drop.getId(), request);
        collector.interactWith(drop.getId(), request);
        assertEquals(3, collector.received);
        assertEquals(70600051, collector.credit);
        assertNull(scene.getEntityById(drop.getId()));
        var reply = GadgetInteractRsp.parseFrom(player.sent.getLast().getData());
        assertEquals(70600051, reply.getGadgetId());
        assertEquals(drop.getId(), reply.getGadgetEntityId());
        assertEquals(InteractType.InteractType_INTERACT_PICK_ITEM, reply.getInteractType());
    }

    @Test
    void privateDropKeepsItsOwnerAndMekDepth() throws Exception {
        var mek = monster(24060501);
        scene.addDropEntity(new GameItem(material, 2), mek, player, false);
        var drop = (EntityItem) scene.getEntities().values().iterator().next();
        assertTrue(drop.isFloating());
        assertFalse(drop.isShare());
        assertEquals(player.getUid(), drop.getGuid() >>> 32);
        assertEquals(2, drop.getCount());
        assertEquals(421f, drop.getPosition().getY());
        assertEquals(VisionType.VisionType_VISION_MEET,
                SceneEntityAppearNotify.parseFrom(player.sent.getLast().getData()).getAppearType());
    }

    @Test
    void landVariantsAndCurrencyKeepTheirUsualMotion() throws Exception {
        scene.addDropEntity(new GameItem(material, 1), monster(26153103), player, true);
        var packet = SceneEntityAppearNotify.parseFrom(player.sent.getLast().getData());
        assertEquals(VisionType.VisionType_VISION_BORN, packet.getAppearType());
        assertEquals(421.5f, packet.getEntityList(0).getMotionInfo().getPos().getY());
        assertEquals(GadgetBornType.GadgetBornType_GADGET_BORN_IN_AIR,
                packet.getEntityList(0).getGadget().getBornType());
        var land = packet.getEntityList(0).getGadget();
        assertEquals(70600051, land.getGadgetId());
        assertFalse(land.hasGatherGadget());
        assertEquals(112080, land.getTrifleGadget().getItem().getItemId());
        var mora = JsonUtils.decode("{id:202,itemType:'ITEM_VIRTUAL',gadgetId:70590011}", ItemData.class);
        assertFalse(EntityItem.fromDrop(monster(26153101), player, mora, new Position(), 20, true).isFloating());
        assertFalse(new EntityItem(scene, player, material, new Position(), 1).isFloating());
    }

    @Test
    @SuppressWarnings("deprecation")
    void legacyPickupIgnoresTheThreeMetreLaunchAndAllowsSmallBobbing() {
        var enemy = monster(26151101);
        var table = new DropSystemLegacy(TestPlayers.server());
        var row = JsonUtils.decode("{itemId:112080,minWeight:1,maxWeight:10001,"
                + "minCount:2,maxCount:2,share:true}", DropData.class);
        table.getDropData().put(enemy.getEntityTypeId(), java.util.List.of(row));
        table.callDrop(enemy);
        var item = (EntityItem) scene.getEntities().values().iterator().next();
        assertEquals(2, item.getCount());
        assertTrue(item.isFloating());
        assertEquals(421f, item.getPosition().getY());
        var bob = MotionInfo.newBuilder().setPos(item.getPosition().clone().addY(0.1f).toProto()).build();
        assertFalse(item.hasDrifted(bob));
    }

    @Test
    void sinkingMovementAndForceSyncCannotRelocateThePickup() throws Exception {
        var drop = EntityItem.fromDrop(monster(26152101), player, material,
                new Position(3331, 424, 4094), 1, true);
        scene.getEntities().put(drop.getId(), drop);
        var below = MotionInfo.newBuilder().setPos(new Position(3331, 360, 4094).toProto()).build();
        var move = EntityMoveInfo.newBuilder().setEntityId(drop.getId())
                .setSceneTime(1234).setReliableSeq(15).setMotionInfo(below).build();
        var entry = CombatInvokeEntry.newBuilder().setCombatData(move.toByteString())
                .setArgumentType(CombatTypeArgument.CombatTypeArgument_ENTITY_MOVE);
        var notify = CombatInvocationsNotify.newBuilder().addInvokeList(entry).addInvokeList(entry).build();
        new HandlerCombatInvocationsNotify().handle(player.getSession(), new byte[0], notify.toByteArray());
        assertEquals(1, player.sent.size());
        var correction = SceneEntityMoveNotify.parseFrom(player.sent.getFirst().getData());
        assertEquals(421f, correction.getMotionInfo().getPos().getY());
        assertEquals(MotionState.MotionState_MOTION_STANDBY, correction.getMotionInfo().getState());
        assertEquals(15, correction.getReliableSeq());
        var sync = EntityForceSyncReq.newBuilder().setEntityId(drop.getId())
                .setSceneTime(1456).setMotionInfo(below).build();
        new HandlerEntityForceSyncReq().handle(player.getSession(), new byte[0], sync.toByteArray());
        var reply = EntityForceSyncRsp.parseFrom(player.sent.getLast().getData());
        assertNotEquals(0, reply.getRetcode());
        assertEquals(421f, reply.getFailMotion().getPos().getY());
        assertEquals(MotionState.MotionState_MOTION_STANDBY, reply.getFailMotion().getState());
        assertEquals(421f, drop.getPosition().getY());
    }
}
