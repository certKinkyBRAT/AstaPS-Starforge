package emu.grasscutter.game.drop;

import emu.grasscutter.game.entity.EntityAvatar;
import emu.grasscutter.game.entity.EntityClientGadget;
import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.entity.GameEntity;
import emu.grasscutter.game.inventory.GameItem;
import emu.grasscutter.game.inventory.ItemType;
import emu.grasscutter.game.inventory.MaterialType;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.ActionReason;

/** Delivery for rolls that would otherwise create a physical monster pickup. */
public final class MonsterLoot {
    private MonsterLoot() {}

    /** One shared pickup pays once, even when several players are in the scene. */
    public static Player recipient(EntityMonster source, GameEntity attacker) {
        var scene = source.getScene();
        var players = scene.getPlayers();
        Player killer = switch (attacker) {
            case EntityAvatar avatar -> avatar.getPlayer();
            case EntityClientGadget gadget -> gadget.getOwner();
            case null, default -> null;
        };
        if (killer != null && players.contains(killer)) return killer;
        var host = scene.getWorld().getHost();
        if (players.contains(host)) return host;
        return players.stream().findFirst().orElse(null);
    }

    /** False keeps the original world pickup, including energy balls and refused stacks. */
    public static boolean collect(Player player, GameItem item, ActionReason reason) {
        var data = item.getItemData();
        if (player == null || data == null || item.getCount() <= 0) return false;
        if (data.getMaterialType() == MaterialType.MATERIAL_ADSORBATE
                && data.getItemType() != ItemType.ITEM_VIRTUAL) return false;
        if (!player.getInventory().addItem(item, reason)) return false;
        if (data.getGadgetId() > 0) player.onGadgetInteracted(data.getGadgetId());
        return true;
    }
}
