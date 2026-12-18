package emu.grasscutter.game.world;

import emu.grasscutter.GameConstants;
import emu.grasscutter.config.Configuration;
import emu.grasscutter.game.entity.EntityAvatar;
import emu.grasscutter.game.entity.EntityClientGadget;
import emu.grasscutter.game.entity.EntityGadget;
import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.entity.GameEntity;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.FightProperty;
import emu.grasscutter.net.proto.AbilityControlBlockOuterClass.AbilityControlBlock;
import emu.grasscutter.net.proto.AbilityEmbryoOuterClass.AbilityEmbryo;
import emu.grasscutter.net.proto.AbilityInvokeEntryOuterClass.AbilityInvokeEntry;
import emu.grasscutter.net.proto.AbilityMixinWidgetMpSupportOuterClass.AbilityMixinWidgetMpSupport;
import emu.grasscutter.net.proto.GadgetInteractReqOuterClass.GadgetInteractReq;
import emu.grasscutter.net.proto.InteractTypeOuterClass.InteractType;
import emu.grasscutter.server.packet.send.PacketGadgetInteractRsp;
import emu.grasscutter.server.packet.send.PacketAvatarFightPropUpdateNotify;
import emu.grasscutter.server.packet.send.PacketEntityFightPropUpdateNotify;
import emu.grasscutter.server.packet.send.PacketSceneEntityAppearNotify;
import emu.grasscutter.server.packet.send.PacketSceneEntityDisappearNotify;
import emu.grasscutter.server.packet.send.PacketCutsceneBeginNotify;
import emu.grasscutter.server.packet.send.PacketCutSceneEndNotify;
import emu.grasscutter.net.proto.VisionTypeOuterClass.VisionType;
import emu.grasscutter.utils.Utils;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class WanderingTide {
    // Each rift's TriggerAbility targets the local avatar. AvatarHandler instead
    // watches the team's AVATARTRANS_STATE and drives the island camera and blink.
    public static final List<String> RUSHES = List.of(
            "Monster_Metatron_S01_Void01_AvatarTransmit",
            "Monster_Metatron_S01_Void02_AvatarTransmit",
            "Monster_Metatron_S01_Void03_AvatarTransmit",
            "Monster_Metatron_S01_Void04_AvatarTransmit");
    private static final List<String> TEAM = List.of("Monster_Metatron_S01_AvatarHandler");
    public static final String SPACE_AVATAR = "DynamicAbility_HPBoss_SpaceStage_Avatar";
    // Owner callbacks must not replay a summoned entity's HP/limbo initialization
    // on the weekly boss. WanderingTideObjectives resolves their outcomes.
    public static final Set<String> OBJECTIVE_ABILITIES = Set.of(
            "Metatron_S01_Flower_CommonSettings",
            "Metatron_S01_ReviveBuff_CommonSettings",
            "Metatron_S01_TimeMolt_CommonSettings",
            "Monster_Metatron_S01_Underling01_StageControl",
            "Monster_Metatron_S01_Underling02_StageControl");
    private static final String SPACE_TEAM = "DynamicAbility_HPBoss_SpaceStage_Team";

    public static boolean inSpace(Scene scene) {
        return scene != null && scene.getId() == 20412
                && scene.getEntityByConfigId(1001, 220412001) instanceof EntityMonster boss
                && boss.isWeeklyMetatron() && boss.isTideSpace();
    }

    public static boolean discardLocalTimeMolt(EntityClientGadget gadget) {
        // Hourglass_CreateTimeBolt also sends EvtCreateGadgetNotify from the
        // owning client. The authoritative 2/3/4 waves already exist for everyone.
        if (gadget.getGadgetId() != 42917020 || gadget.getScene().getId() != 20412
                || !(gadget.getScene().getEntities().get(gadget.getOwnerEntityId()) instanceof EntityGadget clock)
                || clock.getGadgetId() != 42917019 || !(clock.getOwner() instanceof EntityMonster boss)
                || !boss.isWeeklyMetatron()) return false;
        gadget.getOwner().sendPacket(new PacketSceneEntityDisappearNotify(
                gadget, VisionType.VisionType_VISION_REMOVE));
        return true;
    }

    public static void appendAbilities(Scene scene, AbilityControlBlock.Builder block, boolean team) {
        if (scene == null || scene.getId() != 20412) return;
        var names = new java.util.ArrayList<>(team ? TEAM : RUSHES);
        if (inSpace(scene)) names.add(team ? SPACE_TEAM : SPACE_AVATAR);
        for (String name : names) {
            int hash = Utils.abilityHash(name);
            if (block.getAbilityEmbryoListList().stream().anyMatch(e -> e.getAbilityNameHash() == hash))
                continue;
            block.addAbilityEmbryoList(AbilityEmbryo.newBuilder()
                    .setAbilityId(block.getAbilityEmbryoListCount() + 1)
                    .setAbilityNameHash(hash)
                    .setAbilityOverrideNameHash(GameConstants.DEFAULT_ABILITY_NAME));
        }
    }

    private final WanderingTideObjectives objectives = new WanderingTideObjectives();
    private final WanderingTideSeal seal = new WanderingTideSeal();
    private final WanderingTideSpace space = new WanderingTideSpace();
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
    private final Set<Integer> returned = new HashSet<>();
    private static final int BLACK_SCREEN = 9999; // Cs_Common_BlackScreen_Convert
    private int current;
    private int previous;
    private int changedAt;
    static final String EFFECT = "_MONSTER_METATRON_S01_EFFECT_STATE_";
    private final Set<Integer> failed = new HashSet<>();
    private int pendingStrike;

    public static void onSealImpact(Player player, EntityAvatar avatar, EntityMonster boss) {
        var scene = boss.getScene();
        if (scene.getWanderingTide() == null || scene.getHost() != player
                || !player.getTeamManager().getActiveTeam().contains(avatar)
                || !boss.isWeeklyMetatron() || !boss.isAlive()) return;
        scene.getWanderingTide().seal.reportImpact(boss);
    }

    // DivineLaws_Atk sets EFFECT to 1 when the camera starts and clears it
    // at impact. DivineLaws_Break also clears the realm but never arms a hit.
    private void divineLaws(Scene scene, EntityMonster boss, int island) {
        float effect = boss.getGlobalAbilityValues().getOrDefault(EFFECT, 0f);
        if (pendingStrike != 0) {
            if (island != pendingStrike || effect != 0f && effect != 1f) {
                pendingStrike = 0;
                return;
            }
            if (effect == 1f) return;
            pendingStrike = 0;
            executeActive(scene, boss, island);
        } else if (effect == 1f && (objectives.unfinished(island)
                || island == 4 && boss.isTideSpace()) && failed.add(island)) {
            pendingStrike = island;
        }
    }

    static void executeActive(Scene scene, EntityMonster boss, int island) {
        for (var player : List.copyOf(scene.getPlayers())) {
            if (player.getScene() != scene || player.getSceneLoadState() != Player.SceneLoadState.LOADED
                    || arena(player.getPosition()) != island || player.isInGodMode()) continue;
            var avatar = player.getTeamManager().getCurrentAvatarEntity();
            if (avatar == null || !avatar.isAlive() || scene.getEntities().get(avatar.getId()) != avatar)
                continue;
            // The cinematic can still be locking ordinary damage at impact.
            var hp = FightProperty.FIGHT_PROP_CUR_HP;
            avatar.setFightProperty(hp, 0f);
            avatar.checkIfDead();
            scene.broadcastPacket(new PacketEntityFightPropUpdateNotify(avatar, hp));
            player.sendPacket(new PacketAvatarFightPropUpdateNotify(avatar.getAvatar(), hp));
            scene.killEntity(avatar, boss.getId());
        }
    }

    private static int arena(Position position) {
        if (WanderingTideSpace.onField(position)) return 4;
        for (int i = 0; i < ARRIVALS.length; i++) {
            if (position.computeDistance(ARRIVALS[i]) < 150) return i;
        }
        return -1;
    }

    // DivineLaws_SetPos sends this to the team just before the boss blinks.
    // The client does not always have AvatarHandler to follow it to the island.
    public static void onRealmTransfer(Player player, float state) {
        if (!(state >= 1 && state <= 5 && state == (int) state)) return;
        var scene = player.getScene();
        var avatar = player.getTeamManager().getCurrentAvatarEntity();
        if (player.getSceneLoadState() != Player.SceneLoadState.LOADED
                || avatar == null || !avatar.isAlive() || scene.getEntityById(avatar.getId()) != avatar
                || !(scene.getEntityByConfigId(1001, 220412001) instanceof EntityMonster boss)
                || !boss.isWeeklyMetatron() || !boss.isAlive()) return;
        int target = state == 5 ? 0 : (int) state;
        int source = arena(player.getPosition());
        if (source == target) return;
        if (target != 0) {
            if (source < 0 || boss.getGlobalAbilityValues()
                    .getOrDefault("_MONSTER_METATRON_S01_LAWS_STATE_", 0f) != state) return;
        } else if (source < 0 && !inRipSpace(player.getPosition())) return;
        scene.getScheduler().scheduleDelayedTask(() -> {
            if (player.getScene() == scene && player.getTeamManager().getCurrentAvatarEntity() == avatar
                    && avatar.isAlive() && scene.getEntityById(avatar.getId()) == avatar
                    && scene.getEntityById(boss.getId()) == boss && boss.isAlive()
                    && arena(player.getPosition()) == source
                    && (target == 0 || boss.getGlobalAbilityValues()
                            .getOrDefault("_MONSTER_METATRON_S01_LAWS_STATE_", 0f) == state)) {
                move(player, ARRIVALS[target]);
            }
        }, recoveryTicks());
    }

    private static boolean inRipSpace(Position pos) {
        return pos.computeDistance(new Position(4000f, -.55f, -12519.3f)) < 150;
    }

    // While the destination streams, the client reports the boss below ground
    // (-15.86, -31.09, -35.25 in Life). Never commit a fall through a realm's
    // platform to the scene. Player falls and real combat deaths are unchanged.
    public static Position realmLanding(EntityMonster boss, Position reported) {
        if (reported.getY() < -5 && boss.isWeeklyMetatron() && boss.isAlive()) {
            for (int i = 1; i < ARRIVALS.length; i++) {
                var island = ARRIVALS[i];
                if (Math.hypot(reported.getX() - island.getX(), reported.getZ() - island.getZ()) < 100) {
                    return new Position(reported.getX(), -.5f, reported.getZ());
                }
            }
        }
        return reported;
    }

    private void reset(Scene scene, int id) {
        objectives.reset(scene);
        space.reset(scene);
        seal.clear(scene);
        actorId = id;
        if (id != 0) returned.clear();
        pendingStrike = current = previous = 0;
        failed.clear();
    }

    void tick(Scene scene, int now) {
        if (!(scene.getEntityByConfigId(1001, 220412001) instanceof EntityMonster boss)
                || !boss.isWeeklyMetatron() || !boss.isAlive()) {
            if (actorId != 0) reset(scene, 0);
            returnToReward(scene);
            return;
        }
        if (actorId != boss.getId()) reset(scene, boss.getId());
        int destination = arena(boss.getPosition());
        boss.metatronEntrance().tick(boss, now);
        seal.tick(scene, boss, destination, now);
        // At failure the client can send EFFECT=1 and clear the realm in
        // the same batch. Capture the outcome before retiring its objective.
        objectives.checkLife(scene, boss, now);
        divineLaws(scene, boss, destination);
        objectives.tick(scene, boss, destination, now);
        if (failed.contains(4)) space.reset(scene);
        else space.tick(scene, boss, destination, now, failed.isEmpty() && objectives.cleared());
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
                    && (arena(player.getPosition()) == previous
                            || (current == 0 && inRipSpace(player.getPosition())))) {
                move(player, ARRIVALS[current]);
            }
        }
        previous = current;
    }

    private void returnToReward(Scene scene) {
        // The Lua death trigger can run a tick after the boss disappears.
        // Only its actual blossom proves a clear. Never touch a retry or a wipe.
        if (!(scene.getEntityByConfigId(1002, 220412001) instanceof EntityGadget blossom)
                || blossom.getGadgetId() != 70210106 || arena(blossom.getPosition()) != 0) return;
        for (var player : scene.getPlayers()) {
            if (player.getScene() != scene || player.getSceneLoadState() != Player.SceneLoadState.LOADED
                    || returned.contains(player.getUid())) continue;
            var avatar = player.getTeamManager().getCurrentAvatarEntity();
            if (avatar == null || !avatar.isAlive() || scene.getEntities().get(avatar.getId()) != avatar)
                continue;
            int island = arena(player.getPosition());
            if (island == 0) {
                returned.add(player.getUid());
                continue;
            }
            if (island < 0 && !inRipSpace(player.getPosition())) continue;
            returned.add(player.getUid());
            // Leave Challenge Completed visible, then transfer during black.
            // Do not move a player who left the dungeon or started another run.
            int tick = Math.max(1, Configuration.GAME_INFO.tickRateMs);
            scene.getScheduler().scheduleDelayedTask(() -> {
                if (!canReturn(player, scene, blossom)) return;
                player.sendPacket(new PacketCutsceneBeginNotify(BLACK_SCREEN, true));
                scene.getScheduler().scheduleDelayedTask(() -> {
                    if (player.getScene() == scene) player.sendPacket(new PacketCutSceneEndNotify(BLACK_SCREEN));
                }, 1 + Math.ceilDiv(2200, tick));
                scene.getScheduler().scheduleDelayedTask(() -> {
                    if (!canReturn(player, scene, blossom)) return;
                    player.getRotation().set(0, 270, 0);
                    move(player, ARRIVALS[0]);
                }, 1 + Math.ceilDiv(1000, tick));
            }, Math.ceilDiv(1800, tick));
        }
    }

    private boolean canReturn(Player player, Scene scene, EntityGadget blossom) {
        if (player.getScene() != scene || player.getSceneLoadState() != Player.SceneLoadState.LOADED
                || actorId != 0 || scene.getEntities().get(blossom.getId()) != blossom
                || scene.getEntityByConfigId(1001, 220412001) != null) return false;
        var avatar = player.getTeamManager().getCurrentAvatarEntity();
        return avatar != null && avatar.isAlive() && scene.getEntities().get(avatar.getId()) == avatar
                && (arena(player.getPosition()) > 0 || inRipSpace(player.getPosition()));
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
        rush(player, rift, destination);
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
        if (destination != null) rush(player, (EntityClientGadget) source, destination);
    }

    // 7.3 reports the same rush on the team and then the active avatar. Each
    // axis is cleared before being set. Only act on the avatar's final Z report.
    private static final String RIFT_POSITION = "_MONSTER_METATRON_S01_AVATARTRANS_POS0";

    public static void onRiftPosition(Player player, GameEntity entity, String key, float z) {
        if (!key.startsWith(RIFT_POSITION) || key.length() != RIFT_POSITION.length() + 4
                || !key.endsWith("__2") || z == 0 || !Float.isFinite(z)
                || entity != player.getTeamManager().getCurrentAvatarEntity()) return;
        int corner = key.charAt(RIFT_POSITION.length()) - '1';
        if (corner < 0 || corner > 3) return;
        String prefix = key.substring(0, key.length() - 1);
        var values = entity.getGlobalAbilityValues();
        var reported = new Position(values.getOrDefault(prefix + "0", Float.NaN),
                values.getOrDefault(prefix + "1", Float.NaN), z);
        for (var candidate : player.getScene().getEntities().values()) {
            if (!(candidate instanceof EntityClientGadget from)
                    || from.getGadgetId() != 42917006 + corner) continue;
            var exit = destination(player, from);
            if (exit != null && exit.computeDistance(reported) <= 1.5) {
                rush(player, from, exit);
                return;
            }
        }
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

    private static int recoveryTicks() {
        // A task may see its first tick immediately. Allow the entire 600 ms
        // FixedAvatarRushMove and its 700 ms trail to finish before recovery.
        return 1 + Math.ceilDiv(800, Math.max(1, Configuration.GAME_INFO.tickRateMs));
    }

    // The local 600 ms rush crosses the Void floor before the 700 ms
    // modifier expires. Never toggle the player's persistent god mode.
    public record RiftCrossing(int riftId, int bossId, long started) {
        public boolean protects(EntityAvatar avatar, long now) {
            long elapsed = now - started;
            if (elapsed < 0 || elapsed >= 700_000_000L) return false;
            var scene = avatar.getScene();
            var player = avatar.getPlayer();
            return scene != null && scene.getId() == 20412 && player.getScene() == scene
                    && player.getTeamManager().getCurrentAvatarEntity() == avatar && avatar.isAlive()
                    && scene.getEntities().get(bossId) instanceof EntityMonster boss
                    && boss.isWeeklyMetatron() && boss.isAlive() && arena(player.getPosition()) == 0;
        }
    }

    private static void rush(Player player, EntityClientGadget from, Position exit) {
        var scene = player.getScene();
        var avatar = player.getTeamManager().getCurrentAvatarEntity();
        long now = System.nanoTime();
        var previous = avatar.getTideCrossing();
        // Click, widget and avatar reports describe the same movement.
        if (previous != null && previous.riftId() == from.getId() && previous.protects(avatar, now)) return;
        var crossing = new RiftCrossing(from.getId(), from.getOriginalOwnerEntityId(), now);
        avatar.setTideCrossing(crossing);
        scene.getScheduler().scheduleDelayedTask(() -> {
            if (avatar.getTideCrossing() != crossing) return;
            avatar.setTideCrossing(null);
            // Native movement is local. Re-announcing the avatar during the dash
            // cancels its camera and trail. Rescue only a player still at the source.
            if (player.getScene() != scene || player.getTeamManager().getCurrentAvatarEntity() != avatar
                    || player.getSceneLoadState() != Player.SceneLoadState.LOADED) return;
            var live = destination(player, from);
            if (live != null && live.computeDistance(exit) < 1.5) move(player, live);
        }, recoveryTicks());
    }

    static void move(Player player, Position destination) {
        // Same-scene correction, preserving the current dungeon and all its entities.
        player.getPosition().set(destination);
        player.getScene().broadcastPacket(new PacketSceneEntityAppearNotify(player));
    }
}
