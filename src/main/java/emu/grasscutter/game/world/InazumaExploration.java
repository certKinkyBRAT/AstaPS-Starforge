package emu.grasscutter.game.world;

import static emu.grasscutter.game.world.InazumaPuzzles.*;
import static emu.grasscutter.scripts.InazumaScripts.defs;
import static emu.grasscutter.scripts.constants.ScriptGadgetState.*;

import emu.grasscutter.game.entity.*;
import emu.grasscutter.game.entity.gadget.*;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.*;
import emu.grasscutter.game.world.data.TeleportProperties;
import emu.grasscutter.net.proto.EnterTypeOuterClass.EnterType;
import emu.grasscutter.scripts.constants.EventType;
import emu.grasscutter.scripts.data.*;
import emu.grasscutter.server.event.player.PlayerTeleportEvent;
import java.util.*;

/** Per-scene runtime for the Inazuma overworld. No direct item grants. */
public final class InazumaExploration {
    private static final int PICK_UP = 192, TURN = 1;
    private final Map<EntityGadget, Integer> lastHit = new WeakHashMap<>();
    private final Map<Player, Position> arrivals = new WeakHashMap<>();
    private final Map<Player, Integer> lastGate = new WeakHashMap<>();
    private final Map<Player, Integer> shocked = new WeakHashMap<>();
    private final Map<GameEntity, Integer> steps = new WeakHashMap<>();
    private final InazumaHazards hazards = new InazumaHazards();
    private final InazumaTemari temari = new InazumaTemari();
    private volatile EntityGadget held;
    private int nextCheck;

    public void restore(Scene scene, SceneGroupInstance instance) {
        var vars = instance.getCachedVariables();
        var group = instance.getLuaGroup();
        if ("Seelie".equals(group.inazuma) && vars.getOrDefault("isFinished", 0) == 0) {
            // The moving leg is not persisted. Recreate the route at its authored starting point.
            for (var variable : group.variables)
                if (!variable.no_refresh) vars.put(variable.name, variable.value);
        }
        if ("TemariChallenge".equals(group.inazuma) && vars.getOrDefault("izTemari", 0) == 1)
            InazumaTemari.reward(scene, instance);
        int reward = vars.getOrDefault("izReward", 0);
        if (reward > 0 && solved(instance) && group.getSuiteByIndex(reward) != null)
            scene.getScriptManager().addGroupSuite(instance, group.getSuiteByIndex(reward));
    }

    public void prepare(EntityGadget entity) {
        var group = entity.getMetaGadget().group;
        var instance = entity.getScene().getScriptManager().getGroupInstanceById(group.id);
        if (instance == null) return;
        var vars = instance.getCachedVariables();
        int config = entity.getConfigId();
        if ("LightSquare".equals(group.inazuma)) {
            var data = defs(group);
            for (int i = 1; i <= 5; i++) {
                if (data.get("gadget_" + i).optint(0) != config) continue;
                int turns = vars.getOrDefault("izTurn" + config, data.get("rotation_" + i).optint(0) / 90);
                entity.getRotation().setY(entity.getMetaGadget().rot.getY() + 90 * turns);
                if (solved(instance)) entity.setState(Action01);
            }
        }
        if (entity.getGadgetId() == 70950095 && "TeleportHighway".equals(group.inazuma))
            entity.getRotation().setY(entity.getMetaGadget().rot.getY() + vars.getOrDefault("izGate" + config, 0));
        if (entity.getContent() instanceof GadgetWorktop worktop) {
            if (entity.getGadgetId() == 70950069 && "ChargingPort".equals(group.inazuma) && !solved(instance))
                worktop.getWorktopOptions().add(PICK_UP);
            if (entity.getGadgetId() == 70950145 && "TeleportHighway".equals(group.inazuma))
                worktop.getWorktopOptions().add(TURN);
        }
    }

    public boolean use(Player player, EntityGadget entity, int option) {
        var scene = player.getScene();
        if (scene == null || scene.getId() != 3 || scene.getHost() != player
                || scene.getEntityById(entity.getId()) != entity || !entity.isInteractEnabled()
                || entity.getPosition().computeDistance(player.getPosition()) > 5) return false;
        var instance = scene.getScriptManager().getGroupInstanceById(entity.getGroupId());
        if (instance == null || instance.getLuaGroup() == null) return false;
        var group = instance.getLuaGroup();
        if (entity.getGadgetId() == 70950069 && option == PICK_UP && "ChargingPort".equals(group.inazuma)
                && entity.getState() != GearAction1 && !solved(instance)) {
            if (held != null && held != entity) return false;
            held = held == entity ? null : entity;
            if (held == null) instance.getCachedVariables().put("izPlaced", 1);
            entity.getPosition().set(player.getPosition());
            move(entity);
            return true;
        }
        if (entity.getGadgetId() != 70950145 || option != TURN || !"TeleportHighway".equals(group.inazuma))
            return false;
        var data = defs(group);
        for (int i = 1; i <= 4; i++) {
            if (data.get("gadget_TeleportOperator_" + i).optint(0) != entity.getConfigId()) continue;
            var gate = gadget(scene, group.id, data.get("gadget_Teleport_" + i).optint(0));
            if (gate == null || gate.getState() == GearStop) return false;
            var key = "izGate" + gate.getConfigId();
            var angle = instance.getCachedVariables().merge(key, data.get("rotStep").optint(90),
                    (a, b) -> (a + b) % 360);
            gate.getRotation().setY(gate.getMetaGadget().rot.getY() + angle);
            move(gate);
            instance.save();
            return true;
        }
        return false;
    }

    public boolean hit(EntityGadget target, int attacker, ElementType element) {
        if (target.getMetaGadget() == null || target.getMetaGadget().group == null) return false;
        var group = target.getMetaGadget().group;
        if (group.inazuma == null) return false;
        var scene = target.getScene();
        var source = scene.getEntityById(attacker);
        var player = source instanceof EntityAvatar avatar ? avatar.getPlayer()
                : source instanceof EntityClientGadget gadget ? gadget.getOwner() : null;
        if ("Tanuki".equals(group.inazuma)) {
            var required = switch (target.getGadgetId()) {
                case 70900008, 70330090 -> ElementType.Electric;
                case 70290158, 70310001, 70310011, 70900393, 70900394 -> ElementType.Fire;
                default -> null;
            };
            if (required == null) return false;
            if (player == scene.getHost() && element == required) target.updateState(GearStart);
            return true;
        }
        if (!isCube(target)) return false;
        if (player != null && player == scene.getHost()) strike(target);
        return true;
    }

    private static boolean isCube(EntityGadget target) {
        var meta = target.getMetaGadget();
        if (meta == null || meta.group == null) return false;
        return switch (target.getGadgetId()) {
            case 70330073, 70330074, 70330075, 70330122, 70330123, 70330124 ->
                    "LightResonanceStone".equals(meta.group.inazuma);
            case 70330081, 70330119 -> "LightSquare".equals(meta.group.inazuma);
            default -> false;
        };
    }

    public boolean strike(EntityGadget target) {
        if (!isCube(target)) return false;
        var scene = target.getScene();
        var instance = scene.getScriptManager().getGroupInstanceById(target.getGroupId());
        if (scene.getId() != 3 || instance == null || instance.getLuaGroup() != target.getMetaGadget().group
                || scene.getEntityById(target.getId()) != target || scene.getHost() == null
                || scene.getHost().getPosition().computeDistance(target.getPosition()) > 80) return false;
        int now = scene.getSceneTime();
        // The same hit can arrive as both combat damage and a ServerLuaCall.
        synchronized (lastHit) {
            if (now - lastHit.getOrDefault(target, -500) < 300) return true;
            lastHit.put(target, now);
        }
        cube(scene, instance, target);
        return true;
    }

    public void electroHit(EntityAvatar avatar) {
        synchronized (shocked) {
            shocked.put(avatar.getPlayer(), avatar.getScene().getSceneTime() + 5000);
        }
    }

    private boolean charged(Player player, int now) {
        synchronized (shocked) {
            return shocked.getOrDefault(player, -1) > now || Electrogranum.isCarrying(player);
        }
    }

    public boolean handlesHazard(EntityAvatar avatar, String name) {
        return hazards.handles(avatar, name);
    }

    public void tick(Scene scene) {
        int now = scene.getSceneTime();
        if (now < nextCheck || scene.getPlayers().isEmpty()) return;
        nextCheck = now + 200;
        var host = scene.getHost();
        if (host == null || host.getScene() != scene) return;
        var pos = host.getPosition();
        if (arrivals.containsKey(host) && arrivals.get(host).computeDistance(pos) > 4) arrivals.remove(host);
        var carry = held;
        if (carry != null) {
            if (scene.getEntityById(carry.getId()) != carry || carry.getBornPos().computeDistance(pos) > 90) {
                carry.getPosition().set(carry.getBornPos());
                if (scene.getEntityById(carry.getId()) == carry) move(carry);
                held = null;
            } else if (carry.getPosition().computeDistance(pos) > 0.6) {
                carry.getPosition().set(pos);
                move(carry);
            }
        }
        var water = new ArrayList<EntityGadget>();
        var charges = new ArrayList<Position>();
        var nearby = new HashSet<Integer>();
        for (var entity : scene.getEntities().values()) {
            if (entity instanceof EntityMonster m && m.getEntityTypeId() == 28020801) {
                if (pos.computeDistance(m.getPosition()) < 5) follow(scene, m);
                continue;
            }
            if (!(entity instanceof EntityGadget g) || g.getMetaGadget() == null) continue;
            if (InazumaHazards.radius(g.getGadgetId()) > 0 && g.getState() == Default) water.add(g);
            var group = g.getMetaGadget().group;
            if (group == null || group.inazuma == null) continue;
            double distance = pos.computeDistance(g.getPosition());
            switch (g.getGadgetId()) {
                case 70350292 -> {
                    if (g.getState() != GearStart) {
                        charges.add(g.getPosition());
                        if (distance < 5 && "Seelie".equals(group.inazuma)) approach(scene, group, g, now);
                    }
                }
                case 70950085, 70950069, 70950070, 70290116, 70290117 -> {
                    if (distance < 60) nearby.add(group.id);
                }
                case 70950095 -> {
                    if (distance < 2 && "TeleportHighway".equals(group.inazuma))
                        travel(scene, group, g, host, now);
                }
            }
        }
        if (!nearby.isEmpty()) {
            if (charged(host, now)) charges.add(pos);
            for (int id : nearby) {
                var instance = scene.getScriptManager().getGroupInstanceById(id);
                if (instance == null || solved(instance)) continue;
                var kind = instance.getLuaGroup().inazuma;
                if ("MagneticGear".equals(kind)) probes(scene, instance, charges);
                if ("ChargingPort".equals(kind)) relay(scene, instance, charges, held);
            }
        }
        for (var player : scene.getPlayers()) hazards.update(scene, player, now, water);
        temari.tick(scene, host, now);
    }

    private void approach(Scene scene, SceneGroup group, EntityGadget g, int now) {
        if (defs(group).get("gadget_thunderThelfID").optint(0) != g.getConfigId()
                || now < steps.getOrDefault(g, 0)) return;
        var manager = scene.getScriptManager();
        var vars = manager.getVariables(group.id);
        if (vars.getOrDefault("isMoving", 0) != 0 || vars.getOrDefault("isFinished", 0) != 0) return;
        steps.put(g, now + 800);
        manager.callEvent(new ScriptArgs(group.id, EventType.EVENT_AVATAR_NEAR_PLATFORM, g.getConfigId())
                .setSourceEntityId(g.getId()));
    }

    private void follow(Scene scene, EntityMonster m) {
        var manager = scene.getScriptManager();
        var instance = manager.getGroupInstanceById(m.getGroupId());
        if (instance == null || !"Tanuki".equals(instance.getLuaGroup().inazuma)) return;
        var group = instance.getLuaGroup();
        var points = group.gadgets.values().stream()
                .filter(g -> g.gadget_id == 70360273 || g.gadget_id == 70360274)
                .sorted(Comparator.comparingInt(g -> g.mark_flag)).toList();
        if (points.isEmpty()) return;
        int index = steps.getOrDefault(m, 0);
        if (index < points.size()) {
            m.getPosition().set(points.get(index).pos);
            move(m);
            steps.put(m, index + 1);
        } else {
            scene.removeEntity(m);
            manager.callEvent(new ScriptArgs(group.id, EventType.EVENT_ANY_MONSTER_DIE, m.getConfigId(), 1)
                    .setSourceEntityId(m.getId()));
        }
    }

    private void travel(Scene scene, SceneGroup group, EntityGadget gate, Player player, int now) {
        if (arrivals.containsKey(player) || now < lastGate.getOrDefault(player, 0) || gate.getState() == GearStop
                || !(group.getBindings().get("connectInfo") instanceof org.luaj.vm2.LuaTable links)) return;
        for (int i = 1; i <= links.length(); i++) {
            var pair = links.get(i);
            int a = pair.get(1).toint(), b = pair.get(2).toint();
            if (gate.getConfigId() != a && gate.getConfigId() != b) continue;
            var exit = gadget(scene, group.id, a == gate.getConfigId() ? b : a);
            if (exit == null || exit.getState() == GearStop) continue;
            if (!aligned(bearing(gate.getPosition(), exit.getPosition()), gate.getRotation().getY(), 35)
                    || !aligned(bearing(exit.getPosition(), gate.getPosition()), exit.getRotation().getY(), 35))
                continue;
            lastGate.put(player, now + 3000);
            var arrival = exit.getPosition().clone();
            arrival.setY(arrival.getY() + 0.5f);
            boolean transferred = scene.getWorld().transferPlayerToScene(player, TeleportProperties.builder().sceneId(3)
                    .teleportTo(arrival).teleportRot(gate.getRotation().clone())
                    .teleportType(PlayerTeleportEvent.TeleportType.INTERNAL)
                    .enterType(EnterType.EnterType_ENTER_GOTO).enterReason(EnterReason.Lua).build());
            if (transferred) arrivals.put(player, arrival);
            return;
        }
    }
}
