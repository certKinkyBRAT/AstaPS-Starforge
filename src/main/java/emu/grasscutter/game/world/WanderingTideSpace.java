package emu.grasscutter.game.world;

import emu.grasscutter.data.GameData;
import emu.grasscutter.game.ability.Ability;
import emu.grasscutter.game.activity.leylinechallenge.StygianGalleryPackets;
import emu.grasscutter.game.entity.EntityGadget;
import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.FightProperty;
import emu.grasscutter.net.proto.VisionTypeOuterClass.VisionType;
import emu.grasscutter.server.packet.send.PacketAbilityChangeNotify;
import emu.grasscutter.server.packet.send.PacketEntityFightPropUpdateNotify;
import emu.grasscutter.server.packet.send.PacketServerGlobalValueChangeNotify;
import emu.grasscutter.utils.Utils;
import java.util.ArrayList;
import java.util.List;

/** Weekly gallery 93405. Its Metatron2D track and controls live on the client. */
final class WanderingTideSpace {
    private static final int GALLERY = 93405;
    private static final int DURATION_MS = 20000;
    // Eonothem_ClearAtk supplies the X/Z of the separate shooting field.
    // EnterPos reports Y=207.26, but the client falls through that height.
    // Use the collision surface actually reported under the entry point.
    private static final Position CENTER = new Position(1794.25f, -.6f, -12321.6f);
    private static final Position ENTRY = new Position(1789.91f, -.5f, -12321.75f);
    private static final Position RETURN = new Position(1793.26f, .5f, -12528.18f);
    private static final float CAMERA_HEIGHT = 32f;
    static final String STATE = "_MONSTER_METATRON_S01_LAWS_EONOTHEM_STATE_";
    static final String SHIELDS = "_MONSTER_METATRON_S01_STAGE2_SHIELDCONUT_";
    static final String END = "SGV_MONSTER_METATRON_STAGE02_END";
    private final List<EntityGadget> gadgets = new ArrayList<>();
    private EntityMonster owner;
    private int start, exitAt = -1;
    private boolean complete, success;
    private EntityGadget gate;

    static boolean onField(Position pos) {
        return Math.hypot(pos.getX() - CENTER.getX(), pos.getZ() - CENTER.getZ()) < 45;
    }

    private static boolean present(Scene scene, Player player) {
        if (player.getScene() != scene || player.getSceneLoadState() != Player.SceneLoadState.LOADED)
            return false;
        var avatar = player.getTeamManager().getCurrentAvatarEntity();
        return avatar != null && avatar.isAlive() && scene.getEntities().get(avatar.getId()) == avatar;
    }

    void tick(Scene scene, EntityMonster boss, int island, int now, boolean previousCleared) {
        if (complete) return;
        if (exitAt >= 0) {
            if (now - exitAt >= 3000) {
                complete = true;
                finish(boss);
            }
            return;
        }
        if (island != 4 || boss.getGlobalAbilityValues().getOrDefault(STATE, 0f) != 2f) {
            if (owner != null) reset(scene);
            return;
        }
        if (owner == null) {
            start = now;
            owner = boss;
            int seconds = Utils.getCurrentSeconds();
            scene.broadcastPacket(StygianGalleryPackets.init(GALLERY));
            scene.broadcastPacket(StygianGalleryPackets.start(GALLERY, scene.getHost().getUid(),
                    Math.max(1, scene.getPlayerCount()), seconds, seconds + DURATION_MS/1000));
            controls(scene, true);
            spawn(scene, 73193006); // SpaceLevelCamera
            spawn(scene, 73193031); // SpecialBulletSpawn listens to Metatron2D
            spawn(scene, 73193032); // TimeTrackPlayerMixin
        }
        for (var player : scene.getPlayers()) {
            if (!present(scene, player)) continue;
            var pos = player.getPosition();
            // Preserve normal movement once on the field. Correct only the
            // high native blink or a missing blink from the boss platform.
            if (onField(pos) && (pos.getY() > 12 || pos.getY() < -5)
                    || now - start >= 2500 && pos.computeDistance(RETURN) < 65) {
                WanderingTide.move(player, ENTRY);
            }
        }
        if (now - start < DURATION_MS) return;
        if (gate == null) {
            gate = spawn(scene, 73193019);
            if (gate == null) {
                reset(scene);
                return;
            }
        }
        // SpaceStageExit enables its field after two seconds. Validate the
        // approach in this scene instead of accepting an arbitrary Lua call.
        if (now - start < DURATION_MS + 2000) return;
        for (var player : scene.getPlayers()) {
            if (!present(scene, player)
                    || !(player.getPosition().computeDistance(gate.getPosition()) <= 2.5)) continue;
            exitAt = now;
            success = previousCleared && boss.getGlobalAbilityValues().getOrDefault(SHIELDS, 0f) == 1f;
            stop(scene, 9);
            break;
        }
    }

    private EntityGadget spawn(Scene scene, int id) {
        if (!GameData.getGadgetDataMap().containsKey(id)) return null;
        var position = new Position(CENTER);
        var rotation = new Position();
        if (id == 73193006) {
            position.setY(CENTER.getY() + CAMERA_HEIGHT);
            rotation.set(90, 0, 0);
        }
        var gadget = new EntityGadget(scene, id, position, rotation,
                null, 0, 0, false);
        gadget.setOwner(owner);
        gadget.initAbilities();
        scene.addEntity(gadget);
        gadgets.add(gadget);
        return gadget;
    }

    private void controls(Scene scene, boolean enable) {
        owner.setTideSpace(enable);
        for (var player : scene.getPlayers()) {
            if (player.getScene() != scene) continue;
            var manager = player.getTeamManager();
            if (manager.getEntity() != null) player.sendPacket(new PacketAbilityChangeNotify(
                    manager.getEntity().getId(), manager.getAbilityControlBlock()));
            for (var avatar : manager.getActiveTeam()) {
                if (avatar == null || avatar.getAvatar().getAvatarData() == null) continue;
                var instances = avatar.getInstancedAbilities();
                if (!instances.isEmpty()) {
                    instances.removeIf(a -> a != null && a.getData() != null
                            && WanderingTide.SPACE_AVATAR.equals(a.getData().abilityName));
                    var data = GameData.getAbilityData(WanderingTide.SPACE_AVATAR);
                    if (enable && data != null) instances.add(new Ability(data, avatar, player));
                }
                player.sendPacket(new PacketAbilityChangeNotify(avatar));
            }
        }
    }

    private void stop(Scene scene, int reason) {
        if (owner == null) return;
        controls(scene, false);
        scene.broadcastPacket(StygianGalleryPackets.stop(GALLERY, reason));
        for (var gadget : gadgets) {
            if (scene.getEntityById(gadget.getId()) == gadget)
                scene.removeEntity(gadget, VisionType.VisionType_VISION_REMOVE);
        }
        gadgets.clear();
        for (var player : scene.getPlayers()) {
            if (present(scene, player) && onField(player.getPosition()))
                WanderingTide.move(player, RETURN);
        }
        owner = null;
        gate = null;
    }

    private void finish(EntityMonster boss) {
        var scene = boss.getScene();
        // Ending the gallery releases combat even on a failed objective. Only a
        // successful sequence earns LastShield's nonlethal 40% max-HP loss.
        if (success) {
            float max = boss.getFightProperty(FightProperty.FIGHT_PROP_MAX_HP);
            float hp = boss.getFightProperty(FightProperty.FIGHT_PROP_CUR_HP);
            if (max > 0 && Float.isFinite(max) && hp > 1) {
                boss.setFightProperty(FightProperty.FIGHT_PROP_CUR_HP, Math.max(1f, hp - .4f * max));
                scene.broadcastPacket(new PacketEntityFightPropUpdateNotify(boss, FightProperty.FIGHT_PROP_CUR_HP));
            }
        }
        boss.getGlobalAbilityValues().put(END, 1f);
        scene.broadcastPacket(new PacketServerGlobalValueChangeNotify(boss, END, 1f));
    }

    void reset(Scene scene) {
        stop(scene, 4);
        complete = success = false;
        exitAt = -1;
    }
}
