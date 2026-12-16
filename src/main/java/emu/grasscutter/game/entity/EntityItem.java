package emu.grasscutter.game.entity;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.data.excels.ItemData;
import emu.grasscutter.game.inventory.GameItem;
import emu.grasscutter.game.inventory.ItemType;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.*;
import emu.grasscutter.game.world.*;
import emu.grasscutter.net.proto.AbilitySyncStateInfoOuterClass.AbilitySyncStateInfo;
import emu.grasscutter.net.proto.AnimatorParameterValueInfoPairOuterClass.AnimatorParameterValueInfoPair;
import emu.grasscutter.net.proto.EntityAuthorityInfoOuterClass.EntityAuthorityInfo;
import emu.grasscutter.net.proto.EntityClientDataOuterClass.EntityClientData;
import emu.grasscutter.net.proto.EntityMoveInfoOuterClass.EntityMoveInfo;
import emu.grasscutter.net.proto.EntityRendererChangedInfoOuterClass.EntityRendererChangedInfo;
import emu.grasscutter.net.proto.GadgetBornTypeOuterClass.GadgetBornType;
import emu.grasscutter.net.proto.GadgetInteractReqOuterClass.GadgetInteractReq;
import emu.grasscutter.net.proto.GatherGadgetInfoOuterClass.GatherGadgetInfo;
import emu.grasscutter.net.proto.InteractTypeOuterClass.InteractType;
import emu.grasscutter.net.proto.MotionInfoOuterClass.MotionInfo;
import emu.grasscutter.net.proto.PropPairOuterClass.PropPair;
import emu.grasscutter.net.proto.ProtEntityTypeOuterClass.ProtEntityType;
import emu.grasscutter.net.proto.SceneEntityInfoOuterClass.SceneEntityInfo;
import emu.grasscutter.net.proto.SceneGadgetInfoOuterClass.SceneGadgetInfo;
import emu.grasscutter.net.proto.TrifleGadgetInfo._TrifleGadgetInfo;
import emu.grasscutter.net.proto.VectorOuterClass.Vector;
import emu.grasscutter.server.packet.send.PacketGadgetInteractRsp;
import emu.grasscutter.server.packet.send.PacketSceneEntityMoveNotify;
import emu.grasscutter.utils.helpers.ProtoHelper;
import it.unimi.dsi.fastutil.ints.Int2FloatMap;
import it.unimi.dsi.fastutil.ints.Int2FloatOpenHashMap;
import lombok.Getter;

public class EntityItem extends EntityBaseGadget {
    // 7.2 SceneObj_Gather_Default_Gather with Default_NoDrop_Item and the SearchPoint prefab.
    // Normal Lv*_Item gadgets can fall locally without sending an entity move to the server.
    private static final int SUSPENDED_PICKUP = 70300043;
    @Getter private final GameItem item;
    @Getter private final long guid;
    @Getter private final boolean share;
    @Getter private final boolean floating;
    private long lastCorrectionNanos;

    /** Only physical loot follows the defeated enemy's depth. Currency and energy still attract. */
    public static EntityItem fromDrop(
            GameEntity source, Player player, ItemData data, Position pos, int count, boolean share) {
        boolean floating = source instanceof EntityMonster monster
                && monster.dropsUnderwater()
                && (data.getItemType() == ItemType.ITEM_MATERIAL || data.isEquip());
        if (floating) {
            // Preserve horizontal scatter, but discard land launch height (up to 3 m).
            pos = pos.clone().setY(source.getPosition().getY());
        }
        var drop = new EntityItem(source.getScene(), player, data, pos, null, count, share, floating);
        if (floating) {
            Grasscutter.getLogger().info(
                    "Underwater loot created entity={} monster={} item={} count={} y={}",
                    drop.getId(), source.getEntityTypeId(), data.getId(), count, pos.getY());
        }
        return drop;
    }

    public EntityItem(Scene scene, Player player, ItemData itemData, Position pos, int count) {
        this(scene, player, itemData, pos, count, true);
    }

    public EntityItem(
            Scene scene,
            Player player,
            ItemData itemData,
            Position pos,
            Position rotation,
            int count) {
        this(scene, player, itemData, pos, rotation, count, true);
    }

    public EntityItem(
            Scene scene, Player player, ItemData itemData, Position pos, int count, boolean share) {
        this(scene, player, itemData, pos, null, count, share);
    }

    // In official game, some drop items are shared to all players, and some other items are
    // independent to all players
    // For example, if you killed a monster in MP mode, all players could get drops but rarity and
    // number of them are different
    // but if you broke regional mine, when someone picked up the drop then it disappeared
    public EntityItem(
            Scene scene,
            Player player,
            ItemData itemData,
            Position pos,
            Position rotation,
            int count,
            boolean share) {
        this(scene, player, itemData, pos, rotation, count, share, false);
    }

    private EntityItem(
            Scene scene, Player player, ItemData itemData, Position pos, Position rotation,
            int count, boolean share, boolean floating) {
        super(scene, pos, rotation);
        this.floating = floating;
        this.id = getScene().getWorld().getNextEntityId(EntityIdType.GADGET);
        this.guid =
                player == null
                        ? scene.getWorld().getHost().getNextGameGuid()
                        : player.getNextGameGuid();
        this.item = new GameItem(itemData, count);
        this.share = share;
    }

    /** Small local bobbing does not need a correction. */
    public boolean hasDrifted(MotionInfo motion) {
        return floating && motion.hasPos()
                && getPosition().computeDistance(new Position(motion.getPos())) > 0.35;
    }

    /** Keep a client-side fall local and limit corrections even if the client omits scene time. */
    public void correctDrift(Player player, EntityMoveInfo move) {
        if (!hasDrifted(move.getMotionInfo())) return;
        long now = System.nanoTime();
        if (lastCorrectionNanos != 0 && now - lastCorrectionNanos < 500_000_000L) return;
        lastCorrectionNanos = now;
        player.sendPacket(new PacketSceneEntityMoveNotify(
                move.toBuilder().setMotionInfo(getMotionInfo()).build()));
    }

    public ItemData getItemData() {
        return this.getItem().getItemData();
    }

    public int getCount() {
        return this.getItem().getCount();
    }

    @Override
    public int getGadgetId() {
        return floating ? SUSPENDED_PICKUP : getItemData().getGadgetId();
    }

    /**
     * Nothing fights this entity, but an ability attached to one reads the whole FightProperty set
     * off its owner, and a null threw right through the action instead of reading zeroes.
     */
    @Override
    public Int2FloatMap getFightProperties() {
        return this.fightProperties;
    }

    private final Int2FloatMap fightProperties = new Int2FloatOpenHashMap();

    @Override
    public void onInteract(Player player, GadgetInteractReq interactReq) {
        // check drop owner to avoid someone picked up item in others' world
        if (!this.isShare()) {
            int dropOwner = (int) (this.getGuid() >> 32);
            if (dropOwner != player.getUid()) {
                return;
            }
        }

        GameItem item = new GameItem(this.getItemData(), this.getCount());

        // Add to inventory before despawning: removing first meant a rejected add (a full bag,
        // most often) destroyed the drop and told nobody, so the item was simply gone.
        if (!player.getInventory().addItem(item, ActionReason.SubfieldDrop)) {
            return;
        }

        // The marker is only a presentation choice. Keep quest credit on the original gadget.
        player.onGadgetInteracted(getItemData().getGadgetId());
        if (floating) {
            Grasscutter.getLogger().info("Underwater loot collected entity={} y={} playerY={}",
                    getId(), getPosition().getY(), player.getPosition().getY());
        }
        this.getScene().removeEntity(this);

        var response = new PacketGadgetInteractRsp(this, floating
                ? InteractType.InteractType_INTERACT_GATHER
                : InteractType.InteractType_INTERACT_PICK_ITEM);
        if (isShare()) getScene().broadcastPacket(response);
        else player.sendPacket(response);
    }

    @Override
    public SceneEntityInfo toProto() {
        EntityAuthorityInfo authority =
                EntityAuthorityInfo.newBuilder()
                        .setAbilityInfo(AbilitySyncStateInfo.newBuilder())
                        .setRendererChangedInfo(EntityRendererChangedInfo.newBuilder())
                        .setAiInfo(gadgetAiInfo())
                        // Every other entity reports where it actually spawned; this one used to
                        // send an empty Vector, putting the drop's born position at the world
                        // origin while its model rendered at the real one.
                        .setBornPos(getPosition().toProto())
                        .build();

        SceneEntityInfo.Builder entityInfo =
                SceneEntityInfo.newBuilder()
                        .setEntityId(getId())
                        .setEntityType(ProtEntityType.ProtEntityType_PROT_ENTITY_GADGET)
                        .setMotionInfo(
                                MotionInfo.newBuilder()
                                        .setPos(getPosition().toProto())
                                        .setRot(getRotation().toProto())
                                        .setSpeed(Vector.newBuilder()))
                        .addAnimatorParaList(AnimatorParameterValueInfoPair.newBuilder())
                        .setEntityClientData(EntityClientData.newBuilder())
                        .setEntityAuthorityInfo(authority)
                        .setLifeState(1);

        this.injectIntMotionInfo(entityInfo);

        PropPair pair =
                PropPair.newBuilder()
                        .setType(PlayerProperty.PROP_LEVEL.getId())
                        .setPropValue(ProtoHelper.newPropValue(PlayerProperty.PROP_LEVEL, 1))
                        .build();
        entityInfo.addPropList(pair);

        SceneGadgetInfo.Builder gadgetInfo =
                SceneGadgetInfo.newBuilder()
                        .setGadgetId(getGadgetId())
                        .setAuthorityPeerId(this.getWorld().getHostPeerId())
                        .setIsEnableInteract(true);

        if (floating) {
            // Gather markers carry the item ID. The full stack and ownership stay on EntityItem.
            gadgetInfo.setGatherGadget(GatherGadgetInfo.newBuilder().setItemId(item.getItemId()));
        } else {
            gadgetInfo.setTrifleGadget(_TrifleGadgetInfo.newBuilder().setItem(item.toProto()))
                    .setBornType(GadgetBornType.GadgetBornType_GADGET_BORN_IN_AIR);
        }
        entityInfo.setGadget(gadgetInfo);

        return entityInfo.build();
    }

    @Override
    public void initAbilities() {
        // Neither ordinary loot nor its underwater marker needs server abilities.
    }
}
