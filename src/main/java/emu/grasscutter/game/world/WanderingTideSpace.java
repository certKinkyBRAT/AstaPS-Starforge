package emu.grasscutter.game.world;

import emu.grasscutter.data.GameData;
import emu.grasscutter.data.binout.AbilityModifier;
import emu.grasscutter.game.ability.Ability;
import emu.grasscutter.game.activity.leylinechallenge.StygianGalleryPackets;
import emu.grasscutter.game.entity.EntityGadget;
import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.FightProperty;
import emu.grasscutter.net.proto.VisionTypeOuterClass.VisionType;
import emu.grasscutter.server.packet.send.PacketAbilityChangeNotify;
import emu.grasscutter.server.packet.send.PacketEndCameraSceneLookNotify;
import emu.grasscutter.server.packet.send.PacketEntityFightPropUpdateNotify;
import emu.grasscutter.server.packet.send.PacketServerGlobalValueChangeNotify;
import emu.grasscutter.utils.Utils;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Weekly gallery 93405. Its Metatron2D track and controls live on the client. */
final class WanderingTideSpace {
    private static final int GALLERY = 93405;
    private static final int DURATION_MS = 20000;
    // ClearAtk is one metre above the playing surface. The native blink
    // arrives just above it. The rocks at Y=-0.6 are outside the gallery.
    private static final Position CENTER = new Position(1794.25f, 207.078f, -12321.6f);
    private static final Position ENTRY = new Position(1789.913f, 207.26f, -12321.75f);
    private static final Position RETURN = new Position(1793.26f, .5f, -12528.18f);
    private static final float CAMERA_HEIGHT = 18f;
    private static final float CAMERA_PITCH = 85f;
    private static final int BACKDROP = 73193009;
    private static final int FLOOR = 73193010;
    private static final int WALL = 73193007;
    private static final int CAMERA = 73193006;
    private static final int LASER = 42917026, STRIPE = 42917029, ARRAY = 42917030;
    // The four-arm cube is a destructible target, separate from the timed area strips.
    static final class LaserCube extends EntityGadget {
        final int born;

        LaserCube(Scene scene, Position position, Position rotation) {
            super(scene, LASER, position, rotation, null, 4001, 0, false);
            born = scene.getSceneTime();
            setFightProperty(FightProperty.FIGHT_PROP_MAX_HP, 500);
            setFightProperty(FightProperty.FIGHT_PROP_CUR_HP, 500);
        }

        @Override
        public void damage(float amount, int killerId, emu.grasscutter.game.props.ElementType element) {
            if (getScene().getEntityById(killerId) instanceof WanderingTideProjectile shot)
                shot.hitTarget(this);
        }
    }
    private record Hazard(EntityGadget gadget, int created) {}
    private record Motion(Position position, int at, int hit) {}
    private final List<Hazard> hazards = new ArrayList<>();
    private final Map<Integer, Motion> motion = new HashMap<>();
    private static final String BULLET = "GV_MetatronBullet";
    // SpecialBulletSpawn's event values select laser, array and area attacks.
    private static final int[] NOTES = {1, 3, 2, 4, 3, 1, 5, 2};
    static final String STATE = "_MONSTER_METATRON_S01_LAWS_EONOTHEM_STATE_";
    static final String SHIELDS = "_MONSTER_METATRON_S01_STAGE2_SHIELDCONUT_";
    static final String END = "SGV_MONSTER_METATRON_STAGE02_END";
    private final List<EntityGadget> gadgets = new ArrayList<>();
    private EntityMonster owner;
    private int start, exitAt = -1;
    private boolean complete, lastShieldPending, objectivesCleared;
    private EntityGadget gate;
    private EntityGadget emitter;
    private int lastNote;
    private boolean nativeTrack;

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
        if (complete) {
            // The client can finish applying a realm modifier after the exit.
            releaseRealmProtection(boss);
            if (lastShieldPending && resolveLastShield(boss)) syncHealth(boss);
            return;
        }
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
            // Install collision before the team ability blinks the player.
            if (!GameData.getGadgetDataMap().containsKey(FLOOR)) return;
            start = now;
            owner = boss;
            spawn(scene, FLOOR);
            spawn(scene, BACKDROP);
            int seconds = Utils.getCurrentSeconds();
            scene.broadcastPacket(StygianGalleryPackets.init(GALLERY));
            scene.broadcastPacket(StygianGalleryPackets.start(GALLERY, scene.getHost().getUid(),
                    Math.max(1, scene.getPlayerCount()), seconds, seconds + DURATION_MS/1000));
            spawn(scene, CAMERA);
            controls(scene, true);
            emitter = spawn(scene, 73193031);
            spawn(scene, 73193032); // TimeTrackPlayerMixin
        }
        for (var player : scene.getPlayers()) {
            if (!present(scene, player)) continue;
            var pos = player.getPosition();
            // Leave the native blink and lateral movement untouched.
            if (onField(pos) && Math.abs(pos.getY() - CENTER.getY()) > 3
                    || now - start >= 2500 && pos.computeDistance(RETURN) < 65) {
                WanderingTide.move(player, ENTRY);
            }
        }
        WanderingTideProjectile.resolve(scene, now);
        if (now - start < DURATION_MS) {
            attacks(scene, now - start);
            collisions(scene, now);
            return;
        }
        if (gate == null) {
            // Stop fire while the player approaches the exit.
            for (var gadget : List.copyOf(gadgets)) {
                int id = gadget.getGadgetId();
                if (id == WALL || id == LASER || id == STRIPE || id == ARRAY || id == 73193031 || id == 73193032)
                    remove(scene, gadget);
            }
            clearHazards(scene);
            emitter = null;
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
            lastShieldPending = boss.getGlobalAbilityValues().getOrDefault(SHIELDS, 0f) == 1f;
            objectivesCleared = previousCleared;
            stop(scene, 9);
            break;
        }
    }

    private void attacks(Scene scene, int elapsed) {
        // Leave clients already playing Metatron2D in control of their own track.
        if (nativeTrack) return;
        if (emitter != null && emitter.getGlobalAbilityValues().getOrDefault(BULLET, 0f) != 0f) {
            nativeTrack = true;
            return;
        }
        if (elapsed < 2500) return;
        if (lastNote == 0) {
            spawn(scene, WALL, -10, 0, 90);
            spawn(scene, WALL, 10, 0, -90);
            spawn(scene, WALL, 0, -6, 0);
            spawn(scene, WALL, 0, 6, 180);
        }
        int note = Math.min(NOTES.length, 1 + (elapsed - 2500) / 2000);
        if (note <= lastNote) return;
        lastNote = note;
        // In 7.3 remote global values alone don't execute the local time-track
        // actions. Create the real alert strips and radial emitters here.
        switch (NOTES[note - 1]) {
            case 1, 2 -> {
                float yaw = NOTES[note - 1] == 1 ? 30 : -30;
                hazard(scene, elapsed, LASER, note <= 4 ? 5 : -5, note % 2 == 0 ? -2 : 2, yaw);
            }
            case 3 -> hazard(scene, elapsed, ARRAY, note == 2 ? 4 : -4, note == 2 ? 3 : -3, 0);
            case 4 -> {
                var pos = scene.getHost().getPosition();
                if (onField(pos)) {
                    stripe(scene, elapsed, 0, pos.getZ() - CENTER.getZ(), 90);
                    stripe(scene, elapsed, pos.getX() - CENTER.getX(), 0, 0);
                }
            }
            case 5 -> {
                for (int i = -1; i <= 1; i++) stripe(scene, elapsed, i * 5, 0, 0);
            }
        }
    }

    private void stripe(Scene scene, int elapsed, float x, float z, float yaw) {
        // The 50 m attack box extends back from its spawn point along local -Z.
        double angle = Math.toRadians(yaw);
        hazard(scene, elapsed, STRIPE, x + (float) Math.sin(angle) * 25,
                z + (float) Math.cos(angle) * 25, yaw);
    }

    private void hazard(Scene scene, int elapsed, int id, float x, float z, float yaw) {
        var gadget = spawn(scene, id, x, z, yaw);
        if (gadget != null) hazards.add(new Hazard(gadget, start + elapsed));
    }

    private void collisions(Scene scene, int now) {
        for (var player : scene.getPlayers()) {
            var pos = player.getPosition();
            if (!present(scene, player) || !onField(pos) || Math.abs(pos.getY() - CENTER.getY()) > 1) continue;
            var avatar = player.getTeamManager().getCurrentAvatarEntity();
            var last = motion.getOrDefault(avatar.getId(), new Motion(pos, now - 1, now - 500));
            int hit = last.hit();
            boolean contact = false;
            for (var entity : scene.getEntities().values()) {
                if (!(entity instanceof WanderingTideProjectile cube) || cube.getOwner() != player
                        || !cube.touches(last.position(), pos, last.at(), now)) continue;
                scene.onPlayerDestroyGadget(cube.getId());
                contact = true;
            }
            for (var h : hazards) {
                var beam = h.gadget();
                if (scene.getEntities().get(beam.getId()) != beam) continue;
                double angle = Math.toRadians(beam.getRotation().getY());
                double dx = pos.getX() - beam.getPosition().getX(), dz = pos.getZ() - beam.getPosition().getZ();
                double along = dx * Math.sin(angle) + dz * Math.cos(angle);
                double across = dx * Math.cos(angle) - dz * Math.sin(angle);
                if (beam instanceof LaserCube) {
                    if (now >= h.created() + 250 && now < h.created() + 4000
                            && Math.max(Math.abs(across), Math.abs(along)) <= 4
                            && Math.min(Math.abs(across), Math.abs(along)) <= .45) contact = true;
                } else if (beam.getGadgetId() == STRIPE && h.created() + 2000 <= now
                        && h.created() + 2000 > last.at() && along >= -50 && along <= 0
                        && Math.abs(across) <= 1) contact = true;
            }
            if (contact && now - hit >= 400 && !player.isInGodMode()) {
                // Cube01_Damage is a nonlethal 2% cost. Preserve the gallery's last HP.
                float amount = Math.min(avatar.getFightProperty(FightProperty.FIGHT_PROP_CUR_HP) - 1,
                        .02f * avatar.getFightProperty(FightProperty.FIGHT_PROP_MAX_HP));
                if (amount > 0) avatar.loseHpByAbility(amount, false);
                hit = now;
            }
            motion.put(avatar.getId(), new Motion(new Position(pos), now, hit));
        }
        hazards.removeIf(h -> {
            int lifetime = switch (h.gadget().getGadgetId()) {
                case STRIPE -> 2600;
                case LASER -> 4000;
                default -> 3300;
            };
            if (now - h.created() < lifetime) return false;
            remove(scene, h.gadget());
            return true;
        });
    }

    private void clearHazards(Scene scene) {
        hazards.clear();
        motion.clear();
        for (var entity : scene.getEntities().values()) {
            if (entity instanceof WanderingTideProjectile projectile && projectile.getGadgetId() != 73193011)
                scene.onPlayerDestroyGadget(projectile.getId());
        }
    }

    private EntityGadget spawn(Scene scene, int id) {
        return spawn(scene, id, 0, 0, 0);
    }

    private EntityGadget spawn(Scene scene, int id, float dx, float dz, float yaw) {
        if (!GameData.getGadgetDataMap().containsKey(id)) return null;
        var position = new Position(CENTER).addX(dx).addZ(dz);
        var rotation = new Position(0, yaw, 0);
        if (id == FLOOR) {
            // Measured in this scene: bases at 2 and 10 landed at 2.5 and 10.5.
            position.addY(-.5f);
        } else if (id == BACKDROP) {
            // The large red cube is a separate visual, not the walkable plane.
            // Keep its top face behind the player, bullets and exit.
            position.addY(-36f);
        } else if (id == CAMERA) {
            position.setY(CENTER.getY() + CAMERA_HEIGHT);
            // At 90 degrees the forward vector projects to zero on the floor.
            // Aim the first camera at the gate while retaining a horizontal basis.
            position.addZ((float) (-CAMERA_HEIGHT / Math.tan(Math.toRadians(CAMERA_PITCH))));
            rotation.set(CAMERA_PITCH, 0, 0);
        }
        var gadget = id == LASER ? new LaserCube(scene, position, rotation)
                : new EntityGadget(scene, id, position, rotation,
                null, id == WALL || id == STRIPE || id == ARRAY ? 4001 : 0, 0, false);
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

    private void remove(Scene scene, EntityGadget gadget) {
        if (scene.getEntityById(gadget.getId()) == gadget)
            scene.removeEntity(gadget, VisionType.VisionType_VISION_REMOVE);
        gadgets.remove(gadget);
    }

    private void stop(Scene scene, int reason) {
        if (owner == null) return;
        // Init_Camera follows this gadget on all teams. Drop its pivot before
        // removing the 2D controls, which starts the avatar's return camera.
        for (var gadget : List.copyOf(gadgets)) {
            if (gadget.getGadgetId() == CAMERA) remove(scene, gadget);
        }
        scene.broadcastPacket(new PacketEndCameraSceneLookNotify());
        controls(scene, false);
        clearHazards(scene);
        scene.broadcastPacket(StygianGalleryPackets.stop(GALLERY, reason));
        for (var gadget : List.copyOf(gadgets)) remove(scene, gadget);
        emitter = null;
        lastNote = 0;
        nativeTrack = false;
        for (var player : scene.getPlayers()) {
            if (!present(scene, player) || !onField(player.getPosition())) continue;
            var boss = owner.getPosition();
            float yaw = (float) Math.toDegrees(Math.atan2(
                    boss.getX() - RETURN.getX(), boss.getZ() - RETURN.getZ()));
            player.getRotation().set(0, yaw, 0);
            WanderingTide.move(player, RETURN);
        }
        owner = null;
        gate = null;
    }

    private void finish(EntityMonster boss) {
        var scene = boss.getScene();
        boss.getGlobalAbilityValues().put(END, 1f);
        scene.broadcastPacket(new PacketServerGlobalValueChangeNotify(boss, END, 1f));
        releaseRealmProtection(boss);
        resolveLastShield(boss);
        syncHealth(boss);
    }

    private boolean resolveLastShield(EntityMonster boss) {
        if (!lastShieldPending) return false;
        // SetWeak breaks the final shield even after a missed Time wave. Its
        // explicit 1 -> 0 report can arrive just after Stage02_End. A full
        // server-confirmed clear also works on clients that omit the report.
        float shields = boss.getGlobalAbilityValues().getOrDefault(SHIELDS, -1f);
        if (shields == 1f && !objectivesCleared) return false;
        lastShieldPending = false;
        if (shields != 0f && shields != 1f) return false;
        float max = boss.getFightProperty(FightProperty.FIGHT_PROP_MAX_HP);
        float hp = boss.getFightProperty(FightProperty.FIGHT_PROP_CUR_HP);
        if (!Float.isFinite(max) || max <= 0 || !Float.isFinite(hp) || hp <= 1) return false;
        boss.setFightProperty(FightProperty.FIGHT_PROP_CUR_HP, Math.max(1f, hp - .4f * max));
        return true;
    }

    private static void syncHealth(EntityMonster boss) {
        boss.getScene().broadcastPacket(new PacketEntityFightPropUpdateNotify(boss, List.of(
                FightProperty.FIGHT_PROP_MAX_HP, FightProperty.FIGHT_PROP_CUR_HP)));
    }

    private static void releaseRealmProtection(EntityMonster boss) {
        // The 40% reward can put the weekly boss below the 10% realm floor.
        // Only retire the encounter's expired protections after the gate closes.
        if (!boss.isWeeklyMetatron() || boss.isTideSpace()
                || !(boss.isLimbo() || boss.isLockHP() || boss.isModifierInvincible())) return;
        var modifiers = boss.getInstancedModifiers().values();
        modifiers.removeIf(controller -> {
            var ability = controller.getAbilityData();
            var modifier = controller.getModifierData();
            if (ability == null || modifier == null) return false;
            if ("Monster_Metatron_S01_StageControl".equals(ability.abilityName))
                return modifier.state == AbilityModifier.State.Limbo
                        || modifier.state == AbilityModifier.State.Invincible;
            return "Monster_Metatron_S01_DivineLaws".equals(ability.abilityName)
                    && modifier.state == AbilityModifier.State.LockHP;
        });
        if (boss.isLimbo() && modifiers.stream().noneMatch(c -> c.getModifierData() != null
                && c.getModifierData().state == AbilityModifier.State.Limbo)) boss.clearLimbo();
        boss.refreshModifierLockHP();
        boss.refreshModifierInvincible();
    }

    void reset(Scene scene) {
        stop(scene, 4);
        complete = lastShieldPending = objectivesCleared = false;
        exitAt = -1;
    }
}
