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
    private static final int SOCKET = 73094048, WINCH = 73190015, CHAIN = 73190017;
    // WidgetTreasureKeyExcelConfigData maps the detector to these exact config IDs.
    private static final Map<Integer, Integer> DRAWINGS = Map.of(
            6009, 223112, 6011, 223131, 6012, 223134, 6013, 223132);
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
        var vault = SnezhnayaVault.forGroup(group.id);
        if (vault != null && !vault.prepare(group)) return;
        group.snezhnaya = true;
        if (group.id == 133709095) paintings(group);
        if (group.id == 133705006 && !group.gadgets.containsKey(6009)) {
            var adjacent = group.gadgets.get(6008);
            if (adjacent != null && adjacent.gadget_id == 73174074 && adjacent.pos != null)
                addReward(group, 6009, 73174075, adjacent.pos);
        }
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
            if (group.id == 133705006 && DRAWINGS.containsKey(g.config_id)
                    && g.gadget_id >= 73174073 && g.gadget_id <= 73174079) {
                g.chestType = "snez-attachment";
                g.isOneoff = true;
                g.state = ChestLocked;
                g.rewardRegion = "snezhnaya";
                continue;
            }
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

    public static Map<Integer, Integer> drawing(EntityGadget chest) {
        var item = DRAWINGS.get(chest.getConfigId());
        if (item == null || chest.getScene().getId() != 3 || chest.getGroupId() != 133705006
                || !placed(chest) || chest.getState() == ChestLocked)
            throw new IllegalStateException("Invalid Snezhnaya drawing");
        return Map.of(item, 1);
    }

    // A small subset of the map rewards can be paired unambiguously with a placed
    // objective. Anchor them to its actual height rather than the surface projection.
    private static void addMissingReward(SceneGroup group) {
        int grade = switch (group.id) {
            case 133708011, 133708060, 133708139, 133709030, 133709194, 133709356 -> 1;
            case 133708112, 133709166, 133709209, 133709225, 133709249, 133709292, 133709358,
                    133711012, 133711016, 133711018, 133711086, 133712093 -> 2;
            case 133708090, 133708157, 133709171, 133709231 -> 3;
            case 133707130, 133708113 -> 4;
            default -> 0;
        };
        int config = switch (group.id) {
            case 133707130 -> 130004;
            case 133708011 -> 11001;
            case 133708060 -> 60001;
            case 133708090 -> 90018;
            case 133708112 -> 112021;
            case 133708139 -> 139001;
            case 133708157 -> 157045;
            case 133709166 -> 166001;
            case 133709171 -> 171029;
            case 133709194 -> 194002;
            case 133709209 -> 209001;
            case 133709225 -> 225086;
            case 133709231 -> 231001;
            case 133709249 -> 249012;
            case 133709292 -> 292016;
            case 133709358 -> 358010;
            case 133711012 -> 12071;
            case 133711016 -> 16018;
            case 133711018 -> 18022;
            case 133711086 -> 86001;
            case 133712093 -> 93004;
            default -> 985001;
        };
        if (grade == 0 || group.gadgets.containsKey(config) || group.gadgets.values().stream()
                .anyMatch(g -> g.gadget_id >= 70211001 && g.gadget_id <= 70211202
                        || g.gadget_id >= 73174098 && g.gadget_id <= 73174107)) return;
        var end = group.gadgets.values().stream().filter(g -> g.gadget_id == JACK
                || g.gadget_id == DOLL || g.gadget_id == COURT || g.gadget_id == WINCH
                || g.gadget_id == SOCKET || (group.id == 133708060 && g.gadget_id == PLATFORM)
                || (group.id == 133709209 && g.gadget_id == LAUNCH))
                .min(Comparator.comparingInt(g -> g.config_id)).orElse(null);
        if (end == null || end.pos == null) return;
        addReward(group, config, 70211102 + (grade - 1) * 10, end.pos);
    }

    private static void addReward(SceneGroup group, int config, int gadget, Position anchor) {
        var chest = new SceneGadget();
        chest.group = group;
        chest.config_id = config;
        chest.gadget_id = gadget;
        chest.pos = new Position(anchor).addX(1.5f);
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

    // The four map rewards tagged 画作 have their chests but lack the corresponding
    // paintings. Keep the fifth pickup in its native group 133709446.
    private static void paintings(SceneGroup group) {
        int[] anchors = {95001, 95002, 95004, 95005};
        int[] paintings = {73094148, 73094149, 73094151, 73094152};
        var suite = group.suites.getFirst();
        for (int i = 0; i < anchors.length; i++) {
            var anchor = group.gadgets.get(anchors[i]);
            int config = 985010 + i, id = paintings[i];
            if (anchor == null || anchor.pos == null || !reward(anchor)
                    || group.gadgets.containsKey(config)
                    || group.gadgets.values().stream().anyMatch(g -> g.gadget_id == id)) continue;
            var painting = new SceneGadget();
            painting.group = group;
            painting.config_id = config;
            painting.gadget_id = id;
            painting.pos = new Position(anchor.pos).addZ(i < 2 ? 2 : -2);
            painting.rot = new Position(0, i < 2 ? 0 : 180, 0);
            suite.gadgets = new ArrayList<>(suite.gadgets);
            suite.gadgets.add(config);
            group.gadgets.put(config, painting);
        }
        suite.init(group);
    }

    private static boolean painting(int id) { return id >= 73094148 && id <= 73094152; }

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
            case 133709145, 133713005 -> id == SnezhnayaVault.DOOR;
            case 133709095 -> painting(id) && id != 73094150;
            case 133709446 -> id == 73094150;
            case 133707164, 133709326, 133713013 -> id == GATE;
            case 133705109, 133705136, 133708112, 133708139, 133708177, 133709165, 133709171,
                    133709194, 133709225, 133709231, 133709249, 133709292, 133709356, 133709358,
                    133711086 -> id == JACK || id == SHELL;
            case 133709030 -> id == DOLL;
            case 133705042 -> id == 70210137;
            case 133704004, 133709269 -> id == 73159005;
            case 133705006 -> id == 73176035;
            case 133705113, 133709209 -> id == LAUNCH;
            case 133708011, 133708157, 133709166 -> id == SOCKET;
            case 133708090 -> id == SOCKET || id == JACK;
            case 133711012, 133711016, 133711018 -> id == WINCH;
            case 133707127 -> id == 73169058;
            case 133708039, 133708060 -> id == PLATFORM;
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
        return g.state == ChestLocked && (SnezhnayaVault.TYPE.equals(g.chestType) || "snez-attachment".equals(g.chestType) || g.gadget_id >= 70210126 && g.gadget_id <= 70211151
                || g.gadget_id >= 73174098 && g.gadget_id <= 73174107);
    }

    private static String key(int config) { return "szVisit" + config; }

    static boolean complete(SceneGroup group, Map<String, Integer> vars) {
        if (group.id == 133709095 && group.gadgets.values().stream()
                .filter(g -> objective(group.id, g.gadget_id)).map(g -> g.gadget_id).distinct().count() != 4)
            return false;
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
                && (group.id != 133707130 && group.id != 133708113 && group.id != 133709095
                        || vars.containsKey("szBoth"));
    }

    public static boolean removed(SceneGroupInstance instance, SceneGadget g) {
        return instance != null && (instance.isScriptGadgetDestroyed(g.config_id)
                || ((g.gadget_id == 73159005 || g.gadget_id == 73176035 || g.gadget_id == GATE
                        || g.gadget_id == SnezhnayaVault.DOOR || painting(g.gadget_id))
                    && instance.getCachedVariables().containsKey(key(g.config_id))));
    }

    public static void setup(EntityGadget g, SceneGroupInstance instance) {
        if (!placed(g) || instance == null) return;
        var group = instance.getLuaGroup();
        var vars = instance.getCachedVariables();
        int id = g.getGadgetId();
        if (unlocked(group, vars, g.getMetaGadget())) g.setState(Default);
        else if (SnezhnayaVault.TYPE.equals(g.getMetaGadget().chestType)
                || group.id == 133709095 && reward(g.getMetaGadget())) g.setState(ChestLocked);
        if (group.id == 133712069 && g.getConfigId() == 69036)
            g.setState(SnezhnayaQuestSites.earned(g.getScene().getHost()) ? Default : ChestLocked);
        if (id == STOVE || id == AMMO || clickable(group.id, id) || SnezhnayaQuestSites.site(g) != 0)
            g.setInteractEnabled(true);
        if (objective(group.id, id) && vars.containsKey(key(g.getConfigId())) && visual(id))
            g.setState(GearStart);
    }

    private static boolean visual(int id) {
        return painting(id) || id == SnezhnayaVault.DOOR || id == WINCH || id == SOCKET
                || id == JACK || id == SHELL || id == DOLL || id == SPIRIT || id == COURT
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
        int site = SnezhnayaQuestSites.site(g);
        if (site == 0 && id != STOVE && id != AMMO && !clickable(g.getGroupId(), id)) return false;
        var scene = g.getScene();
        synchronized (scene) {
            boolean ok = near(p, g, 5) && g.isInteractEnabled();
            if (ok && req.getOpType() != InterOpType.InterOpType_INTER_OP_START) {
                if (site != 0) ok = ready(g, 750) && SnezhnayaQuestSites.visit(p, site);
                else if (id == STOVE) toggle(p, g);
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

    private static boolean ice(int id) {
        return id == 73094021 || id >= 73174026 && id <= 73174031;
    }

    static boolean plunge(String animation) {
        String name = animation.toLowerCase(Locale.ROOT);
        return name.contains("fallingattack") || name.contains("plunge");
    }

    boolean hit(EntityGadget g, int attacker, ElementType element, String animation) {
        if (!placed(g)) return false;
        var scene = g.getScene();
        int id = g.getGadgetId();
        if (ice(id) || id == 73154065 || id == 73154129 || id == 73154186) {
            var actor = owner(scene.getEntityById(attacker));
            if (ice(id) ? element == ElementType.Fire && near(actor, g, 60)
                    : plunge(animation) && near(actor, g, 8)) shatter(g);
            return true;
        }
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

    private void shatter(EntityGadget g) {
        var scene = g.getScene();
        var group = scene.getScriptManager().getGroupInstanceById(g.getGroupId());
        if (group == null) return;
        group.markGadgetConsumed(g.getConfigId());
        scene.removeEntity(g);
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

    private static boolean weighted(Player p, EntityGadget objective) {
        var scene = objective.getScene();
        var point = objective.getPosition();
        if (objective.getGadgetId() == WINCH) {
            var chain = scene.getEntities().values().stream()
                    .filter(e -> e.getGroupId() == objective.getGroupId()
                            && e instanceof EntityGadget g && g.getGadgetId() == CHAIN)
                    .findFirst().orElse(null);
            if (chain == null) return false;
            point = chain.getPosition();
        }
        for (var record : p.getIceCreatures()) {
            if (record.getSceneId() == scene.getId() && record.getType() == 2
                    && scene.getEntityById(record.getEntityId()) instanceof EntityGadget cube
                    && cube.getGadgetId() == record.getGadgetId()
                    && cube.getPosition().computeDistance(point) <= 5) return true;
        }
        return false;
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
            if ((id == SOCKET || id == WINCH) && !weighted(player, g)) {
                if (ready(g, 10000)) player.dropMessage("Place a Prime Ice cube on the mechanism.");
                return false;
            }
            if (id == COURT && group.gadgets.values().stream().noneMatch(s ->
                    s.gadget_id == SPIRIT && vars.containsKey(key(s.config_id)))) return false;
            if (id == GATE && (group.gadgets.values().stream().noneMatch(SnezhnayaExploration::reward)
                    || !player.getInventory().removeItem(107037, 1))) {
                player.dropMessage("Requires a Snezhnaya Shrine of Depths Key.");
                return false;
            }
            if (id == SnezhnayaVault.DOOR) {
                var vault = SnezhnayaVault.forGroup(groupId);
                if (vault == null || !vault.spend(player, group, g.getConfigId())) return false;
            }
            vars.put(key, 1);
            boolean done = complete(group, vars);
            if (done) vars.put(DONE, 1);
            instance.save();
            if (visual(id)) g.updateState(GearStart);
            if (id == GATE || id == SnezhnayaVault.DOOR || painting(id)) scene.removeEntity(g);
            if (id == SnezhnayaVault.DOOR) player.dropMessage("Vault opened. Collect the artifacts and Dust of Enlightenment inside.");
            if (painting(id)) {
                if (groupId == 133709446) player.dropMessage("Look for the other paintings beside the gallery chests.");
                else if (done) player.dropMessage("The east hall painting is near 8310, 488, 6216.");
                else player.dropMessage("Painting returned. Look beside the other gallery chests.");
            }
            if (id == SPIRIT) player.dropMessage("Guide the Seelie to its court.");
            if (done) {
                if (paired(groupId)) resolvePair(scene, groupId);
                else reveal(scene, instance);
            }
            return true;
        }
    }

    private static boolean paired(int group) {
        return group == 133709095 || group == 133709446
                || group == 133707130 || group == 133707175 || group == 133708113 || group == 133708129;
    }

    // The two courts or the two painting groups can finish in either order, across reloads.
    private static void resolvePair(Scene scene, int id) {
        int first = switch (id) {
            case 133709095, 133709446 -> 133709095;
            case 133707130, 133707175 -> 133707130;
            case 133708113, 133708129 -> 133708113;
            default -> 0;
        };
        if (first == 0) return;
        int other = first == 133709095 ? 133709446 : first == 133707130 ? 133707175 : 133708129;
        var m = scene.getScriptManager();
        var a = m.getCachedGroupInstanceById(first);
        var b = m.getCachedGroupInstanceById(other);
        if (a == null || b == null || !a.getCachedVariables().containsKey(DONE)
                || !b.getCachedVariables().containsKey(DONE)) return;
        a.getCachedVariables().put("szBoth", 1);
        a.save();
        if (first == 133709095) scene.getHost().dropMessage("All five paintings returned. The gallery chests are unlocked.");
        if (a.getLuaGroup() != null) reveal(scene, a);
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

    private static boolean heated(EntityGadget ice) {
        for (var e : ice.getScene().getEntities().values())
            if (e instanceof EntityGadget source && heat(source)
                    && ice.getPosition().computeDistance(source.getPosition()) <= 5) return true;
        return false;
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
                if (placed(g) && group == 133712069 && g.getConfigId() == 69036 && g.getState() == ChestLocked
                        && SnezhnayaQuestSites.earned(p)) g.updateState(Default);
                if (placed(g) && (ice(id) || id == 73159005 && objective(group, id))
                        && p.getPosition().computeDistance(g.getPosition()) <= 15 && heated(g)) {
                    if (ice(id)) shatter(g);
                    else melt(p, g);
                    continue;
                }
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
                    if (id == LAUNCH && group == 133705113) {
                        if (runs.putIfAbsent(group, now + 30000) == null)
                            p.dropMessage("Reach the chest within 30 seconds.");
                    } else if (id == LAUNCH || id == SOCKET || id == SHELL
                            || id == JACK || id == SPIRIT || id == COURT || id == ZIP || id == PLATFORM)
                        credit(p, g);
                }
            }
        }
    }
}
