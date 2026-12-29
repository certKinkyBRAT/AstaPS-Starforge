package emu.grasscutter.game.world;

import static emu.grasscutter.scripts.constants.ScriptGadgetState.*;

import emu.grasscutter.game.entity.*;
import emu.grasscutter.game.player.*;
import emu.grasscutter.game.props.ElementType;
import emu.grasscutter.game.tps.TpsWeaponSystem;
import emu.grasscutter.net.proto.GadgetInteractReqOuterClass.GadgetInteractReq;
import emu.grasscutter.net.proto.InteractTypeOuterClass.InteractType;
import emu.grasscutter.net.proto.InterOpTypeOuterClass.InterOpType;
import emu.grasscutter.scripts.data.*;
import emu.grasscutter.server.packet.send.PacketGadgetInteractRsp;
import java.util.*;

/** Scene 3, placement-only exports. Progress belongs to the host's group instance. */
public final class SnezhnayaExploration {
    final SnezhnayaExploreSpawnHelper oculi = new SnezhnayaExploreSpawnHelper();
    private static final int STOVE = 73094121, MINE = 73094084, ENERGY = 73176057, AMMO = 73144062;
    private static final int JACK = 73094008, SHELL = 73094186, DOLL = 73094128;
    private static final int SPIRIT = 73176080, COURT = 73176079, GATE = 73176078;
    private static final int LAUNCH = 73172047, ZIP = 73094026, PLATFORM = 73172019;
    private static final String DONE = "szDone";
    private final Map<EntityGadget, Integer> cooldown = new IdentityHashMap<>();
    private final Map<Integer, Integer> runs = new HashMap<>();
    private int lastTick = -1;

    static boolean region(int group) { return group >= 133700000 && group < 133727000; }

    // These camps also contain scenery, gathering points, or squad controllers. Only
    // the authored locked rewards belong to the fight, never adjacent open caches.
    static boolean combatCamp(int group) {
        return switch (group) {
            case 133705056, 133705062, 133705093, 133705102, 133707124, 133707125, 133707128,
                    133708030, 133708045, 133708046, 133708055, 133708061, 133708062, 133708067,
                    133708068, 133708110, 133708163, 133708173, 133708224, 133709060, 133709100, 133709106,
                    133709137, 133709224, 133709278, 133709311, 133711009, 133711042, 133711044,
                    133711046, 133711048, 133711052, 133711105, 133711113, 133712059, 133712126,
                    133726013 -> true;
            default -> false;
        };
    }

    public static void prepare(int scene, SceneGroup group) {
        if (scene != 3 || !region(group.id) || group.suites.size() != 1 || group.timeTrial
                || !group.triggers.isEmpty() || group.gadgets.isEmpty()
                || !group.suites.getFirst().triggers.isEmpty()) return;
        group.snezhnaya = true;
        for (var g : group.gadgets.values()) {
            if (g.point_type == 0) g.point_type = switch (g.gadget_id) {
                case 73094157 -> 4023;
                case 73168009 -> 4024;
                case 73168017 -> 4025;
                default -> 0;
            };
            if (g.point_type >= 4023 && g.point_type <= 4025) g.isOneoff = true;
            if (g.chest_drop_id > 0 || g.drop_id > 0 || g.boss_chest != null || g.chestType != null
                    || (g.drop_tag != null && !g.drop_tag.isBlank())) continue;
            switch (g.gadget_id) {
                case 70210137 -> g.drop_tag = "搜刮点解谜通用至冬";
                case 70210105 -> {
                    g.drop_tag = "水上搜刮点至冬";
                    g.isOneoff = true;
                }
                case 73176013 -> {
                    g.chestType = "mora";
                    g.chest_drop_id = 8100600;
                    g.isOneoff = true;
                }
                default -> { continue; }
            }
            g.rewardRegion = "snezhnaya";
            g.level = Math.max(g.level, 1);
            g.drop_count = Math.max(g.drop_count, 1);
        }
        if (group.campChests.isEmpty()) addMissingReward(group);
    }

    // A small subset of the map rewards can be paired unambiguously with a placed
    // objective. Anchor them to its actual height rather than the surface projection.
    private static void addMissingReward(SceneGroup group) {
        int grade = switch (group.id) {
            case 133708139, 133709030, 133709194, 133709356 -> 1;
            case 133708112, 133709225, 133709249, 133709358, 133711086 -> 2;
            case 133709171, 133709231, 133709292 -> 3;
            case 133707130, 133708113 -> 4;
            default -> 0;
        };
        if (grade == 0 || group.gadgets.containsKey(985001) || group.gadgets.values().stream()
                .anyMatch(g -> g.gadget_id >= 70211001 && g.gadget_id <= 70211202
                        || g.gadget_id >= 73174098 && g.gadget_id <= 73174107)) return;
        var end = group.gadgets.values().stream().filter(g -> g.gadget_id == JACK
                || g.gadget_id == DOLL || g.gadget_id == COURT)
                .min(Comparator.comparingInt(g -> g.config_id)).orElse(null);
        if (end == null || end.pos == null) return;
        var chest = new SceneGadget();
        chest.group = group;
        chest.config_id = 985001;
        chest.gadget_id = 70211102 + (grade - 1) * 10;
        chest.pos = new Position(end.pos).addX(1.5f);
        chest.rot = new Position();
        chest.level = 1;
        chest.state = ChestLocked;
        chest.rewardRegion = "snezhnaya";
        chest.isOneoff = true;
        group.gadgets.put(chest.config_id, chest);
        var suite = group.suites.getFirst();
        suite.gadgets = new ArrayList<>(suite.gadgets);
        suite.gadgets.add(chest.config_id);
        suite.init(group);
    }

    private static boolean placed(EntityGadget g) {
        return g.getMetaGadget() != null && g.getMetaGadget().group != null
                && g.getMetaGadget().group.snezhnaya;
    }

    private static boolean spiritGroup(int group) {
        return switch (group) {
            case 133706033, 133707130, 133707175, 133708113, 133708129,
                    133709167, 133711061, 133712093 -> true;
            default -> false;
        };
    }

    static boolean objective(int group, int id) {
        if (spiritGroup(group)) return id == SPIRIT || id == COURT;
        return switch (group) {
            case 133707164, 133709326, 133713013 -> id == GATE;
            case 133705109, 133705136, 133708112, 133708139, 133708177, 133709165, 133709171,
                    133709194, 133709225, 133709231, 133709249, 133709292, 133709356, 133709358,
                    133711086 -> id == JACK || id == SHELL;
            case 133709030 -> id == DOLL;
            case 133705042 -> id == 70210137;
            case 133704004, 133709269 -> id == 73159005;
            case 133705006 -> id == 73176035;
            case 133705113 -> id == LAUNCH;
            case 133707127 -> id == 73169058;
            case 133708039 -> id == PLATFORM;
            case 133708078, 133709180 -> id == ZIP;
            case 133708122 -> id == 73094189;
            case 133708125, 133709161 -> id == JACK || id == ZIP;
            case 133708172, 133709317, 133713001 -> id == MINE;
            case 133709215 -> id == STOVE;
            case 133711125 -> id == ENERGY;
            case 133712007 -> id == 73174005;
            default -> false;
        };
    }

    private static boolean reward(SceneGadget g) {
        return g.state == ChestLocked && (g.gadget_id >= 70210126 && g.gadget_id <= 70211151
                || g.gadget_id >= 73174098 && g.gadget_id <= 73174107);
    }

    private static String key(int config) { return "szVisit" + config; }

    static boolean complete(SceneGroup group, Map<String, Integer> vars) {
        boolean found = false;
        for (var g : group.gadgets.values()) {
            if (!objective(group.id, g.gadget_id)) continue;
            if (!vars.containsKey(key(g.config_id))) return false;
            found = true;
        }
        return found;
    }

    static boolean unlocked(SceneGroup group, Map<String, Integer> vars, SceneGadget g) {
        return reward(g) && group.campChests.isEmpty() && vars.containsKey(DONE)
                && (group.id != 133707130 && group.id != 133708113 || vars.containsKey("szBoth"));
    }

    public static void setup(EntityGadget g, SceneGroupInstance instance) {
        if (!placed(g) || instance == null) return;
        var group = instance.getLuaGroup();
        var vars = instance.getCachedVariables();
        int id = g.getGadgetId();
        if (unlocked(group, vars, g.getMetaGadget())) g.setState(Default);
        if (id == STOVE || id == AMMO || clickable(group.id, id)) g.setInteractEnabled(true);
        if (objective(group.id, id) && vars.containsKey(key(g.getConfigId())) && visual(id))
            g.setState(GearStart);
    }

    private static boolean visual(int id) {
        return id == JACK || id == SHELL || id == DOLL || id == SPIRIT || id == COURT
                || id == GATE || id == 73174005 || id == 73094189 || id == 73169058;
    }

    private static boolean clickable(int group, int id) {
        return objective(group, id) && visual(id) && id != 73169058 && id != 73174005;
    }

    private static boolean near(Player p, EntityGadget g, double radius) {
        var scene = g.getScene();
        return p != null && p == scene.getHost() && p.getScene() == scene
                && scene.getEntityById(g.getId()) == g && p.getPosition().computeDistance(g.getPosition()) <= radius;
    }

    public boolean interact(Player p, EntityGadget g, GadgetInteractReq req) {
        if (!placed(g)) return false;
        int id = g.getGadgetId();
        if (id != STOVE && id != AMMO && !clickable(g.getGroupId(), id)) return false;
        var scene = g.getScene();
        synchronized (scene) {
            boolean ok = near(p, g, 5) && g.isInteractEnabled();
            if (ok && req.getOpType() != InterOpType.InterOpType_INTER_OP_START) {
                if (id == STOVE) toggle(p, g);
                else if (id == AMMO) {
                    ok = ready(g, 30000);
                    if (ok) TpsWeaponSystem.refillAmmunition(p);
                } else ok = credit(p, g);
            }
            p.sendPacket(new PacketGadgetInteractRsp(g, InteractType.InteractType_INTERACT_CONSUM,
                    req.getOpType(), ok ? 0 : -1));
        }
        return true;
    }

    private boolean ready(EntityGadget g, int duration) {
        int now = g.getScene().getSceneTime();
        if (cooldown.getOrDefault(g, -1) > now) return false;
        cooldown.put(g, now + duration);
        return true;
    }

    private void toggle(Player p, EntityGadget g) {
        if (!ready(g, 500)) return;
        boolean light = g.getState() != GearStart;
        g.updateState(light ? GearStart : Default);
        if (light) {
            if (near(p, g, 6)) SnezhnayaFrigid.warm(p, SnezhnayaFrigid.MAX_ENERGY);
            credit(p, g);
        }
    }

    private static Player owner(GameEntity e) {
        return e instanceof EntityAvatar a ? a.getPlayer()
                : e instanceof EntityClientGadget c ? c.getOwner()
                : e instanceof EntityVehicle v ? v.getOwner() : null;
    }

    boolean hit(EntityGadget g, int attacker, ElementType element) {
        if (!placed(g)) return false;
        var scene = g.getScene();
        int id = g.getGadgetId();
        if (id != STOVE && !objective(g.getGroupId(), id)) return false;
        if (id != STOVE && id != 73174005 && id != 73169058 && id != 73176035 && id != 73159005)
            return false;
        synchronized (scene) {
            var p = owner(scene.getEntityById(attacker));
            if (!near(p, g, 60)) return true;
            if (id == STOVE) toggle(p, g);
            else if (id == 73159005) {
                if (element == ElementType.Fire) melt(p, g);
            } else if (credit(p, g) && id == 73176035) scene.removeEntity(g);
            return true;
        }
    }

    private void melt(Player p, EntityGadget ice) {
        if (credit(p, ice)) ice.getScene().removeEntity(ice);
    }

    public void mine(EntityGadget g, Player player) {
        if (g.getGadgetId() != MINE || !placed(g)) return;
        var scene = g.getScene();
        synchronized (scene) {
            if (player == null) player = scene.getHost();
            if (!near(player, g, 40) || !ready(g, 15000)) return;
            SnezhnayaFrigid.warm(player, 50);
            credit(player, g);
        }
    }

    void broken(EntityGadget g, GameEntity attacker) {
        if (g.getGadgetId() == MINE) mine(g, owner(attacker));
    }

    // Native searches retain their own loot handler. Count only successful opens.
    public void searched(EntityGadget g, Player p) {
        if (g.getGroupId() == 133705042 && g.getGadgetId() == 70210137 && near(p, g, 6))
            credit(p, g);
    }

    private boolean credit(Player player, EntityGadget g) {
        int groupId = g.getGroupId(), id = g.getGadgetId();
        if (!objective(groupId, id) || !placed(g)) return false;
        var scene = g.getScene();
        var instance = scene.getScriptManager().getGroupInstanceById(groupId);
        if (instance == null) return false;
        synchronized (instance) {
            var vars = instance.getCachedVariables();
            String key = key(g.getConfigId());
            if (vars.containsKey(key) || vars.containsKey(DONE)) return false;
            var group = instance.getLuaGroup();
            if (id == COURT && group.gadgets.values().stream().noneMatch(s ->
                    s.gadget_id == SPIRIT && vars.containsKey(key(s.config_id)))) return false;
            if (id == GATE && (group.gadgets.values().stream().noneMatch(SnezhnayaExploration::reward)
                    || !player.getInventory().removeItem(107037, 1))) {
                player.dropMessage("Requires a Snezhnaya Shrine of Depths Key.");
                return false;
            }
            vars.put(key, 1);
            boolean done = complete(group, vars);
            if (done) vars.put(DONE, 1);
            instance.save();
            if (visual(id)) g.updateState(GearStart);
            if (id == SPIRIT) player.dropMessage("Guide the Seelie to its court.");
            if (done) {
                if (spiritGroup(groupId)) resolveCourts(scene, groupId);
                else reveal(scene, instance);
            }
            return true;
        }
    }

    // Two courts share each map chest. Either return order must work after a reload.
    private static void resolveCourts(Scene scene, int id) {
        int first = switch (id) {
            case 133707130, 133707175 -> 133707130;
            case 133708113, 133708129 -> 133708113;
            default -> 0;
        };
        if (first == 0) return;
        int other = first == 133707130 ? 133707175 : 133708129;
        var m = scene.getScriptManager();
        var a = m.getCachedGroupInstanceById(first);
        var b = m.getCachedGroupInstanceById(other);
        if (a == null || b == null || !a.getCachedVariables().containsKey(DONE)
                || !b.getCachedVariables().containsKey(DONE)) return;
        a.getCachedVariables().put("szBoth", 1);
        a.save();
        reveal(scene, a);
    }

    private static void reveal(Scene scene, SceneGroupInstance instance) {
        for (var e : scene.getEntities().values()) {
            if (!(e instanceof EntityGadget chest) || e.getGroupId() != instance.getGroupId()
                    || chest.getState() != ChestLocked || !placed(chest)) continue;
            if (unlocked(instance.getLuaGroup(), instance.getCachedVariables(), chest.getMetaGadget()))
                chest.updateState(Default);
        }
    }

    private static boolean heat(EntityGadget g) {
        return switch (g.getGadgetId()) {
            case 73094020, 73094035, 73176099 -> true;
            case STOVE -> g.getState() == GearStart;
            default -> false;
        };
    }

    public boolean sheltered(Player p) {
        for (var e : p.getScene().getEntities().values())
            if (e instanceof EntityGadget g && heat(g) && p.getPosition().computeDistance(g.getPosition()) <= 5)
                return true;
        return false;
    }

    void tick(Scene scene) {
        synchronized (scene) {
            int now = scene.getSceneTime();
            if (lastTick >= 0 && now - lastTick < 200) return;
            lastTick = now;
            cooldown.entrySet().removeIf(e -> now >= e.getValue()
                    || scene.getEntityById(e.getKey().getId()) != e.getKey());
            runs.values().removeIf(until -> until < now);
            var p = scene.getHost();
            if (p == null || p.getScene() != scene || p.getTeamManager() == null) return;
            var avatar = p.getTeamManager().getCurrentAvatarEntity();
            if (avatar == null || !avatar.isAlive()) return;
            for (var e : scene.getEntities().values()) {
                if (!(e instanceof EntityGadget g)) continue;
                int id = g.getGadgetId(), group = g.getGroupId();
                if (!heat(g) && (!placed(g) || (id != ENERGY && group != 133705113 && !objective(group, id)))) continue;
                double distance = p.getPosition().computeDistance(g.getPosition());
                if (heat(g) && distance <= 5) SnezhnayaFrigid.warm(p, id == STOVE ? 500 : 0);
                if (!placed(g)) continue;
                if (group == 133705113 && reward(g.getMetaGadget()) && distance <= 5
                        && runs.remove(group) != null) {
                    for (var anchor : scene.getEntities().values())
                        if (anchor.getGroupId() == group && anchor instanceof EntityGadget start
                                && start.getGadgetId() == LAUNCH) credit(p, start);
                }
                if (distance > 3) continue;
                if (id == ENERGY && ready(g, 15000)) {
                    SnezhnayaFrigid.warm(p, 50);
                    credit(p, g);
                } else if (objective(group, id)) {
                    if (id == LAUNCH) {
                        if (runs.putIfAbsent(group, now + 30000) == null)
                            p.dropMessage("Reach the chest within 30 seconds.");
                    } else if (id == JACK || id == SPIRIT || id == COURT || id == ZIP || id == PLATFORM)
                        credit(p, g);
                    else if (id == 73159005 && sheltered(p)) melt(p, g);
                }
            }
        }
    }
}
