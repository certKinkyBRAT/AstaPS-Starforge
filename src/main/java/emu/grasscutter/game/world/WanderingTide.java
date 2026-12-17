package emu.grasscutter.game.world;

import emu.grasscutter.game.entity.EntityClientGadget;
import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.entity.GameEntity;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.net.proto.AbilityInvokeEntryOuterClass.AbilityInvokeEntry;
import emu.grasscutter.net.proto.AbilityMixinWidgetMpSupportOuterClass.AbilityMixinWidgetMpSupport;
import emu.grasscutter.net.proto.GadgetInteractReqOuterClass.GadgetInteractReq;
import emu.grasscutter.net.proto.InteractTypeOuterClass.InteractType;
import emu.grasscutter.server.packet.send.PacketGadgetInteractRsp;
import emu.grasscutter.server.packet.send.PacketSceneEntityAppearNotify;

public final class WanderingTide {
    // AvatarHandler's arrival points, in travel order. The fifth lower platform
    // is only a loading effect, never a destination for a server correction.
    private static final Position[] ARRIVALS = {
        new Position(35.55f, 1292.5f, -15121.56f),
        new Position(-702.20f, -.5f, -12514.06f),
        new Position(1795.54f, -.5f, -10028.08f),
        new Position(-722.5f, -.5f, -10009.30f),
        new Position(1793.26f, .5f, -12528.18f)
    };
    private int actorId;
    private int current;
    private int previous;
    private int changedAt;

    private static int arena(Position position) {
        for (int i = 0; i < ARRIVALS.length; i++) {
            if (position.computeDistance(ARRIVALS[i]) < 150) return i;
        }
        return -1;
    }

    void tick(Scene scene, int now) {
        if (!(scene.getEntityByConfigId(1001, 220412001) instanceof EntityMonster boss)
                || !boss.isWeeklyMetatron() || !boss.isAlive()) return;
        if (actorId != boss.getId()) {
            actorId = boss.getId();
            current = previous = 0;
        }
        int destination = arena(boss.getPosition());
        if (destination < 0) return;
        if (current != destination) {
            previous = current;
            current = destination;
            changedAt = now;
        }
        // The client's DivineLaws_SetPos does the camera effect and blink.
        // Only recover players still left on the previous island after it finishes.
        if (previous == current || now - changedAt < 3000) return;
        for (var player : scene.getPlayers()) {
            var avatar = player.getTeamManager().getCurrentAvatarEntity();
            if (player.getScene() == scene && player.getSceneLoadState() == Player.SceneLoadState.LOADED
                    && avatar != null && avatar.isAlive() && scene.getEntityById(avatar.getId()) == avatar
                    && arena(player.getPosition()) == previous) {
                move(player, ARRIVALS[current]);
            }
        }
        previous = current;
    }

    private static boolean isRift(GameEntity entity) {
        return entity instanceof EntityClientGadget gadget && gadget.getScene().getId() == 20412
                && gadget.getGadgetId() >= 42917006 && gadget.getGadgetId() <= 42917009;
    }

    public static boolean interact(Player player, GameEntity entity, GadgetInteractReq request) {
        if (!isRift(entity)) return false;
        var rift = (EntityClientGadget) entity;
        var destination = destination(player, rift);
        if (destination == null || (request.getGadgetId() != 0 && request.getGadgetId() != rift.getGadgetId())) {
            player.sendPacket(new PacketGadgetInteractRsp());
            return true;
        }
        player.sendPacket(new PacketGadgetInteractRsp(rift,
                InteractType.InteractType_INTERACT_UI_INTERACT, request.getOpType()));
        move(player, destination);
        return true;
    }

    public static void widget(Player player, AbilityInvokeEntry entry) throws java.io.IOException {
        var scene = player.getScene();
        var avatar = player.getTeamManager().getCurrentAvatarEntity();
        if (avatar == null) return;
        int other = AbilityMixinWidgetMpSupport.parseFrom(entry.getAbilityData()).getTargetEntityId();
        var source = scene.getEntityById(entry.getEntityId());
        if (source == avatar) source = scene.getEntityById(other);
        else if (other != avatar.getId()) return;
        if (!isRift(source)) return;
        var destination = destination(player, (EntityClientGadget) source);
        if (destination != null) move(player, destination);
    }

    // Void01..04 form a rotated square. Use the next live corner, stopping 2.5 m
    // short as in the client's 42.5 m rush. Never accept a destination from the click.
    static Position destination(Player player, EntityClientGadget from) {
        var scene = player.getScene();
        var avatar = player.getTeamManager().getCurrentAvatarEntity();
        if (!isRift(from) || from.getScene() != scene || scene.getEntityById(from.getId()) != from
                || avatar == null || !avatar.isAlive() || scene.getEntityById(avatar.getId()) != avatar
                || !(scene.getEntityById(from.getOriginalOwnerEntityId()) instanceof EntityMonster boss)
                || !boss.isWeeklyMetatron() || !boss.isAlive()
                || !(player.getPosition().computeDistance(from.getPosition()) <= 6)) return null;
        int next = from.getGadgetId() == 42917009 ? 42917006 : from.getGadgetId() + 1;
        var start = from.getPosition();
        for (var entity : scene.getEntities().values()) {
            if (!(entity instanceof EntityClientGadget to) || to.getGadgetId() != next
                    || to.getOriginalOwnerEntityId() != boss.getId()) continue;
            var end = to.getPosition();
            double length = start.computeDistance(end);
            if (!(Math.abs(length - 45) <= 2 && Math.abs(start.getY() - end.getY()) <= 2
                    && end.computeDistance(boss.getPosition()) < 85)) continue;
            float t = (float) (42.5 / length);
            return new Position(start.getX() + (end.getX() - start.getX()) * t,
                    player.getPosition().getY(), start.getZ() + (end.getZ() - start.getZ()) * t);
        }
        return null;
    }

    private static void move(Player player, Position destination) {
        // Same-scene correction, preserving the current dungeon and all its entities.
        player.getPosition().set(destination);
        player.getScene().broadcastPacket(new PacketSceneEntityAppearNotify(player));
    }
}
