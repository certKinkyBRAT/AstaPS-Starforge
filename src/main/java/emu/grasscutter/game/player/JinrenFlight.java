package emu.grasscutter.game.player;

import emu.grasscutter.GameConstants;
import emu.grasscutter.Grasscutter;
import emu.grasscutter.data.GameData;
import emu.grasscutter.game.ability.Ability;
import emu.grasscutter.game.entity.EntityAvatar;
import emu.grasscutter.game.entity.EntityGadget;
import emu.grasscutter.game.entity.gadget.Electrogranum;
import emu.grasscutter.game.world.Position;
import emu.grasscutter.net.proto.AbilityControlBlockOuterClass.AbilityControlBlock;
import emu.grasscutter.net.proto.AbilityEmbryoOuterClass.AbilityEmbryo;
import emu.grasscutter.net.proto.AbilityInvokeArgumentOuterClass.AbilityInvokeArgument;
import emu.grasscutter.net.proto.AbilityInvokeEntryHeadOuterClass.AbilityInvokeEntryHead;
import emu.grasscutter.net.proto.AbilityInvokeEntryOuterClass.AbilityInvokeEntry;
import emu.grasscutter.net.proto.AbilityScalarValueEntryOuterClass.AbilityScalarValueEntry;
import emu.grasscutter.net.proto.AbilityStringOuterClass.AbilityString;
import emu.grasscutter.net.proto.ForwardTypeOuterClass.ForwardType;
import emu.grasscutter.server.packet.send.PacketAbilityChangeNotify;
import emu.grasscutter.server.packet.send.PacketAbilityInvocationsNotify;
import emu.grasscutter.server.packet.send.PacketAvatarSkillInfoNotify;
import emu.grasscutter.utils.Utils;
import it.unimi.dsi.fastutil.ints.Int2IntArrayMap;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Fly_Electric_Core_Play for Inazuma's live boughs and spheres, with client-controlled flight. */
public final class JinrenFlight {
    static final int BUFF_GROUP = 53;
    private static final String FAIRY = "HAS_ELECTRIC_FAIRY_BUFF";
    private static final String PULL = "AVATAR_Electric_Core"; // ActivitySkill 20008
    private static final List<String> ABILITIES =
            List.of("Avatar_Fly_Electric_Core_Play", "SceneObj_Electric_Core");

    // Includes Jinren waypoint 301 and the bough, but excludes the Array landing.
    private static final Position ISLAND = new Position(-1832, 230, -4202);
    private static final int PRELOAD_RANGE = 70;
    private static final String HOOK = "GrapplingHookSkill_Ability";
    private static final int HOOK_HASH = Utils.abilityHash(HOOK);
    private final Set<EntityAvatar> attached = ConcurrentHashMap.newKeySet();
    private final Set<EntityAvatar> loaded = ConcurrentHashMap.newKeySet();
    private final JinrenConnection connection = new JinrenConnection();
    private volatile int targetId;
    private volatile int initializedId;
    private boolean targetReady;
    private static final int PULL_RANGE = 15;
    private boolean active;

    /** Install the listener before the bough spawns its targets, including on login and teleport. */
    public void prepareScene(Player player) {
        synchronized (player.getBuffManager()) {
            refreshParty(player, false);
        }
    }

    private void refreshParty(Player player, boolean notify) {
        boolean nearby = nearRoute(player);
        if (!nearby && attached.isEmpty()) return;
        var team = player.getTeamManager();
        List<EntityAvatar> party = nearby && team != null ? team.getActiveTeam() : List.of();
        for (var avatar : attached) {
            if (party.contains(avatar)) continue;
            connection.clear(player);
            attached.remove(avatar);
            loaded.remove(avatar);
            restoreHook(avatar);
            if (notify && avatar.getScene() == player.getScene()) {
                if (active) sendState(player, avatar, false, false);
                player.sendPacket(new PacketAbilityChangeNotify(avatar));
            }
        }
        for (var avatar : party) {
            if (avatar == null || !attached.add(avatar)) continue;
            if (!avatar.getInstancedAbilities().isEmpty()) addInstances(avatar);
            if (notify) {
                player.sendPacket(new PacketAbilityChangeNotify(avatar));
                if (active) sendState(player, avatar, true, targetId != 0);
            }
        }
    }

    private static boolean nearRoute(Player player) {
        var scene = player.getScene();
        if (scene == null || player.getSceneId() != 3 || scene.getId() != 3) return false;
        var position = player.getPosition();
        // Jinren's waypoint loads before the route group appears.
        if (position.computeDistance(ISLAND) <= 130) return true;
        for (var gadget : scene.getElectrogranumGadgets()) {
            if (gadget.isAlive() && position.computeDistance(gadget.getPosition()) <= PRELOAD_RANGE)
                return true;
        }
        return false;
    }

    // Only a client acknowledgement counts. LightCore sets its own global on the server
    // during creation, before the client has even seen the gadget.
    public void onClientAbilityInit(int entityId) {
        if (entityId != 0 && entityId == targetId) initializedId = entityId;
    }

    // Called under the player's buff lock. The bough adds the buff before Lua spawns suite 2.
    void sync(Player player, boolean carrying) {
        refreshParty(player, player.getSceneLoadState() != Player.SceneLoadState.LOADING);
        if (attached.isEmpty()) {
            targetId = 0;
            initializedId = 0;
            targetReady = false;
            active = false;
            return;
        }
        if (!carrying && !active) return;
        EntityGadget target = null;
        double range = PULL_RANGE;
        if (carrying) {
            for (var core : player.getScene().getElectrogranumGadgets()) {
                if (!Electrogranum.isChargedSphere(core)) continue;
                double distance = player.getPosition().computeDistance(core.getPosition());
                if (distance <= range) {
                    range = distance;
                    target = core;
                }
            }
        }
        int nextId = target == null ? 0 : target.getId();
        // Even with the same sphere in range a character swap changes the rider.
        var rider = target == null ? null : player.getTeamManager().getCurrentAvatarEntity();
        boolean changedRider = connection.update(player, rider);
        // Spawning the suite and initializing LightCore are separate client events.
        // Replay the rider's globals once after initialization or a character switch.
        boolean confirmed = target != null && nextId == initializedId;
        if (nextId == targetId && active == carrying) {
            if (rider != null && (changedRider || (confirmed && !targetReady))) {
                Grasscutter.getLogger().info("Inazuma sphere {} ready={}, switched={}",
                        target.getConfigId(), confirmed, changedRider);
                sendState(player, rider, true, true);
            }
            targetReady = confirmed;
            return;
        }
        initializedId = 0;
        targetReady = false;
        // LinePre evaluates ByAny with Target selected. Mirror eligibility on the selected
        // sphere only for this client, never in the shared gadget's global values.
        if (targetId != 0 && player.getScene().getEntityById(targetId) instanceof EntityGadget old
                && Electrogranum.isSphere(old)) {
            player.sendPacket(new PacketAbilityInvocationsNotify(List.of(global(targetId, FAIRY, 0f))));
        }
        if (target != null) {
            player.sendPacket(new PacketAbilityInvocationsNotify(List.of(
                    global(nextId, Electrogranum.SPHERE_TAG, 1f), global(nextId, FAIRY, 1f))));
            Grasscutter.getLogger().info("Inazuma Thunder Sphere {}/{} within pull range, height={}",
                    target.getGroupId(), target.getConfigId(), player.getPosition().getY());
        }
        if (carrying && !active) {
            // ConfigAbility_Activity's CheckGrapplingHookMixin adds these two one-charge skills.
            var charges = new Int2IntArrayMap();
            charges.put(20033, 1);
            charges.put(20034, 1);
            for (var avatar : attached) {
                player.sendPacket(new PacketAvatarSkillInfoNotify(avatar.getAvatar().getGuid(), charges));
            }
        }
        active = carrying;
        targetId = nextId;
        for (var avatar : attached) sendState(player, avatar, active, target != null);
    }

    /** A reported dynamic ability must not be appended again at the end of the server list. */
    public boolean confirmAbility(EntityAvatar avatar, int index, String name) {
        if (name == null || !ABILITIES.contains(name) || !attached.contains(avatar)) return false;
        synchronized (avatar.getPlayer().getBuffManager()) {
            if (!attached.contains(avatar)) return false;
            var instances = avatar.getInstancedAbilities();
            var current = index < 0 || index >= instances.size() ? null : instances.get(index);
            boolean matches = current != null && current.getData() != null
                    && name.equals(current.getData().abilityName);
            if ("SceneObj_Electric_Core".equals(name) && loaded.add(avatar)) {
                Grasscutter.getLogger().info("Inazuma client reported Thunder Sphere skill, slot={}, matched={}",
                        index + 1, matches);
                if (active) sendState(avatar.getPlayer(), avatar, true, targetId != 0);
            }
            return matches;
        }
    }

    // LinePre and the skill read ordinary ability globals, separate from server globals (SGV).
    private static void sendState(Player player, EntityAvatar avatar, boolean carrying, boolean ready) {
        player.sendPacket(new PacketAbilityInvocationsNotify(List.of(
                global(avatar, FAIRY, carrying ? 1f : 0f),
                global(avatar, PULL, ready ? 1f : 0f))));
    }

    private static AbilityInvokeEntry global(EntityAvatar avatar, String key, float value) {
        avatar.getGlobalAbilityValues().put(key, value);
        return global(avatar.getId(), key, value);
    }

    private static AbilityInvokeEntry global(int entityId, String key, float value) {
        var entry = AbilityScalarValueEntry.newBuilder()
                .setKey(AbilityString.newBuilder().setStr(key))
                .setFloatValue(value).build();
        return AbilityInvokeEntry.newBuilder()
                .setEntityId(entityId)
                .setHead(AbilityInvokeEntryHead.getDefaultInstance())
                .setArgumentType(AbilityInvokeArgument.AbilityInvokeArgument_ABILITY_META_GLOBAL_FLOAT_VALUE)
                .setForwardType(ForwardType.ForwardType_FORWARD_TO_ALL)
                .setAbilityData(entry.toByteString()).build();
    }

    /** The world hook and Electric Core both replace the jump/fly slot at Playmode priority.
     * Reuse hook slots locally, keeping all unrelated ability IDs and shared AvatarData intact. */
    public void appendEmbryos(EntityAvatar avatar, AbilityControlBlock.Builder block) {
        if (!attached.contains(avatar)) return;
        int next = 0;
        for (int i = 0; i < block.getAbilityEmbryoListCount() && next < ABILITIES.size(); i++) {
            var entry = block.getAbilityEmbryoList(i);
            if (entry.getAbilityNameHash() != HOOK_HASH) continue;
            block.setAbilityEmbryoList(i, entry.toBuilder()
                    .setAbilityNameHash(Utils.abilityHash(ABILITIES.get(next++))));
        }
        while (next < ABILITIES.size()) {
            block.addAbilityEmbryoList(AbilityEmbryo.newBuilder()
                    .setAbilityId(block.getAbilityEmbryoListCount() + 1)
                    .setAbilityNameHash(Utils.abilityHash(ABILITIES.get(next++)))
                    .setAbilityOverrideNameHash(GameConstants.DEFAULT_ABILITY_NAME));
        }
    }

    /** Handles both already initialized and lazily initialized avatars. */
    public void addInstances(EntityAvatar avatar) {
        if (!attached.contains(avatar)) return;
        var instances = avatar.getInstancedAbilities();
        for (var entry : avatar.getAbilityControlBlock().getAbilityEmbryoListList()) {
            for (String name : ABILITIES) {
                if (entry.getAbilityNameHash() != Utils.abilityHash(name)) continue;
                int index = entry.getAbilityId() - 1;
                var data = GameData.getAbilityData(name);
                if (data == null) continue;
                while (instances.size() <= index) instances.add(null);
                var current = instances.get(index);
                if (current == null || current.getData() != data)
                    instances.set(index, new Ability(data, avatar, avatar.getPlayer()));
            }
        }
    }

    private static void restoreHook(EntityAvatar avatar) {
        var instances = avatar.getInstancedAbilities();
        if (instances.isEmpty()) return;
        var base = avatar.getAbilityControlBlock();
        var hook = GameData.getAbilityData(HOOK);
        for (int i = instances.size() - 1; i >= 0; i--) {
            var current = instances.get(i);
            if (current == null || current.getData() == null
                    || !ABILITIES.contains(current.getData().abilityName)) continue;
            if (i < base.getAbilityEmbryoListCount()
                    && base.getAbilityEmbryoList(i).getAbilityNameHash() == HOOK_HASH) {
                instances.set(i, hook == null ? null : new Ability(hook, avatar, avatar.getPlayer()));
            } else {
                instances.remove(i);
            }
        }
    }
}
