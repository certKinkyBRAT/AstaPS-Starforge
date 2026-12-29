package emu.grasscutter.game.world;

import static emu.grasscutter.scripts.constants.ScriptGadgetState.*;

import emu.grasscutter.game.entity.*;
import emu.grasscutter.game.entity.gadget.GadgetWorktop;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.MonsterType;
import emu.grasscutter.data.GameData;
import emu.grasscutter.net.proto.GadgetInteractReqOuterClass.GadgetInteractReq;
import emu.grasscutter.net.proto.InteractTypeOuterClass.InteractType;
import emu.grasscutter.net.proto.InterOpTypeOuterClass.InterOpType;
import emu.grasscutter.scripts.data.*;
import emu.grasscutter.server.packet.send.PacketGadgetInteractRsp;
import java.util.*;

/** Scene 3 placement exports only. Puzzle and combat conditions are independent. */
public final class NodKraiExploration {
    static final int RED = 73065003, BLUE = 73065004, SHRINE = 70360420;
    static final String DONE = "nkSolved";
    final Kuuvahki energy = new Kuuvahki();

    record Missing(int reward, int anchor, int type) {}
    static final Map<Integer, Missing> MISSING = new HashMap<>();
    static {
        for (var row : NodKraiLocations.rows("rewards"))
            MISSING.put(Integer.parseInt(row[0]), new Missing(Integer.parseInt(row[1]),
                    Integer.parseInt(row[2]), Integer.parseInt(row[3])));
    }

    public static boolean region(int id) { return id >= 133600000 && id < 133615000; }

    static boolean placed(EntityGadget g) {
        return g.getMetaGadget() != null && g.getMetaGadget().group != null
                && g.getMetaGadget().group.nodKrai && g.getScene().getId() == 3;
    }

    private static boolean ordinary(SceneGadget g) {
        return g.gadget_id >= 70211001 && g.gadget_id <= 70211202 && g.boss_chest == null;
    }

    static boolean reward(SceneGadget g) {
        return ordinary(g) && g.state == ChestLocked;
    }

    static boolean eligible(SceneGroup group) {
        return region(group.id) && group.suites.size() == 1 && !group.timeTrial
                && group.triggers.isEmpty() && group.suites.getFirst().triggers.isEmpty()
                && group.variables.isEmpty() && group.regions.isEmpty() && group.npcs.isEmpty();
    }

    // Run after the ordinary camp resolver so recovered missing guard slots keep their IDs.
    public static void prepare(int scene, SceneGroup group) {
        if (scene != 3 || !eligible(group) || group.gadgets.isEmpty() || group.nodKrai) return;
        group.nodKrai = true;
        if (group.id == 133611447) {
            var point = group.gadgets.get(447001);
            if (point != null && point.gadget_id == 73074086) point.gadget_id = 73074085;
        }
        if (group.id == 133611448 && !group.gadgets.containsKey(448001)
                && group.gadgets.values().stream().noneMatch(g -> g.gadget_id == 73074086))
            NatlanExploration.add(group, 448001, 73074086, new Position(5939.119f, 288.947f, 9719.314f));

        NodKraiLocations.supplement(group);
        var vault = NodKraiVault.at(group.id);
        if (vault != null) vault.prepare(group);
        var missing = MISSING.get(group.id);
        if (group.id == 133607225) missing = new Missing(225002, 225001, SHRINE);
        if (missing != null && !group.gadgets.containsKey(missing.reward)
                && group.gadgets.values().stream().noneMatch(NodKraiExploration::ordinary)) {
            var anchor = group.gadgets.get(missing.anchor);
            if (anchor != null && anchor.pos != null && anchor.gadget_id == missing.type
                    && group.suites.getFirst().gadgets.contains(missing.anchor)) {
                var chest = NatlanExploration.add(group, missing.reward,
                        missing.type == SHRINE ? 70211132 : 70211102, anchor.pos.clone().addX(2));
                chest.state = ChestLocked;
            }
        }

        var locks = new HashSet<Integer>();
        for (var g : group.suites.getFirst().sceneGadgets) {
            if (g.gadget_id == NodKraiLocations.OCULUS && g.point_type == 0) g.point_type = 4021;
            if (g.point_type == 4021) g.isOneoff = true;
            if ((group.id == 133610007 && g.config_id == 7005 && g.gadget_id == 70211012)
                    || (group.id == 133610025 && g.config_id == 25003 && g.gadget_id == 70211022))
                g.state = ChestLocked;
            if (reward(g)) locks.add(g.config_id);
            if (g.chest_drop_id > 0 || g.drop_id > 0 || g.boss_chest != null || g.chestType != null
                    || g.drop_tag != null && !g.drop_tag.isBlank()) continue;
            switch (g.gadget_id) {
                // No Nod-Krai rows in ChestDrop. Use the shared northern search and Mora tables.
                case 70210101 -> g.drop_tag = "搜刮点解谜通用至冬";
                case 70210105 -> g.drop_tag = "水上搜刮点至冬";
                case 70217046, 70217014 -> {
                    g.chestType = "mora";
                    g.chest_drop_id = 8100600;
                }
                default -> { if (!ordinary(g)) continue; }
            }
            g.rewardRegion = "nodkrai";
            g.isOneoff = true;
            g.level = Math.max(1, g.level);
            g.drop_count = Math.max(1, g.drop_count);
        }
        boolean assembly = group.gadgets.values().stream()
                .anyMatch(g -> g.gadget_id == 73045014 || g.gadget_id == 73045119);
        if (locks.isEmpty() && !assembly) {
            for (var g : group.suites.getFirst().sceneGadgets)
                if (g.gadget_id == 70331578 || Kuuvahki.module(g.gadget_id)
                        || g.gadget_id == 73068033 && group.id == 133601090
                        || g.gadget_id == 70320155 && Set.of(133602011, 133602015, 133602016).contains(group.id))
                    group.nodTargets.add(g.config_id);
            if (!group.nodTargets.isEmpty()) Kuuvahki.supply(group);
            controls(group);
            return;
        }
        if (!locks.isEmpty() && group.campChestGuards.isEmpty()) {
            var guards = new HashSet<Integer>();
            for (var m : group.suites.getFirst().sceneMonsters) {
                var data = GameData.getMonsterDataMap().get(m.monster_id);
                if (data != null && (data.getType() == MonsterType.MONSTER_ORDINARY
                        || data.getType() == MonsterType.MONSTER_LITTLE_MONSTER)) guards.add(m.config_id);
            }
            if (!guards.isEmpty()) {
                group.campChestGuards = Set.copyOf(guards);
                group.campChests = Set.copyOf(locks);
            }
        }
        for (var g : group.suites.getFirst().sceneGadgets)
            if (objective(group.id, g.gadget_id)) group.nodTargets.add(g.config_id);
        if (group.nodTargets.stream().anyMatch(c -> Kuuvahki.needsLight(group.gadgets.get(c).gadget_id)))
            group.nodTargets.removeIf(c -> group.gadgets.get(c).gadget_id == 73070031);
        if (!group.nodTargets.isEmpty()) Kuuvahki.supply(group);
        controls(group);
    }

    private static void controls(SceneGroup group) {
        // A state update alone cannot give a prefab without isInteractive a client F prompt.
        int next = 990000;
        for (var g : List.copyOf(group.suites.getFirst().sceneGadgets)) {
            if (!group.nodTargets.contains(g.config_id) && !Kuuvahki.source(g.gadget_id)) continue;
            var data = GameData.getGadgetDataMap().get(g.gadget_id);
            if (g.pos == null || data == null || data.isInteractive()) continue;
            while (group.gadgets.containsKey(++next) || group.monsters.containsKey(next)) {}
            NatlanExploration.add(group, next, 70360001, g.pos.clone());
            group.nodControls.put(next, g.config_id);
        }
    }

    public boolean operate(Player p, EntityGadget handle) {
        var scene = handle.getScene();
        synchronized (this) {
            if (!placed(handle) || !near(p, handle, 6)) return false;
            var config = handle.getMetaGadget().group.nodControls.get(handle.getConfigId());
            if (config == null) return false;
            var e = scene.getEntityByConfigId(config, handle.getGroupId());
            return e instanceof EntityGadget target && placed(target) && near(p, target, 6)
                    && usable(target) && use(p, target);
        }
    }

    static boolean objective(int group, int id) {
        if (Kuuvahki.module(id)) return true;
        return switch (id) {
            case 73045014, 73045119, SHRINE, 70331578, 73045085, 73124014, 73045051, 73045146, 73045052,
                    73045007, 73045070, 73045071, 73045089, 73058017, 73073047,
                    73045101, 73045102, 73045116, 73045117, 73045148, 73045140,
                    73045160, 73045172, 73045173, 73045017, 73045001, 73045113,
                    73045211, 70294048, 70294064, 70950221, 70950222, 73045126,
                    73070024, 73070063, 73070014, 73070010, 73070011, 73070016,
                    73070088, 73070007, 73070001, 70220226, 73074051,
                    73045045, 73045058, 73045076, 73045092, 70294063, 70330987 -> true;
            case 70320154, 70320155 -> group == 133601076 || group == 133601077;
            case 73068006 -> group == 133601027;
            case 73045097, 73045098 -> group == 133601311 || group == 133601105;
            case 70294066 -> group != 133607180 && group != 133611416;
            case 73070030, 73070031 -> MISSING.containsKey(group)
                    && MISSING.get(group).type == id;
            default -> false;
        };
    }

    static String key(int config) { return "nkStep" + config; }

    static boolean solved(SceneGroup group, Map<String, Integer> vars) {
        return !group.nodTargets.isEmpty() && group.nodTargets.stream()
                .allMatch(c -> vars.getOrDefault(key(c), 0) == 1);
    }

    static boolean unlocked(SceneGroupInstance instance) {
        var group = instance.getLuaGroup();
        if (!group.campChestGuards.isEmpty() && !instance.isCampChestsUnlocked()) return false;
        return group.nodTargets.isEmpty() ? !group.campChestGuards.isEmpty()
                : instance.getCachedVariables().containsKey(DONE);
    }

    static boolean barrier(int id) {
        return id == 70331577 || id == 73073017 || id == 73045098 || id == 73045097
                || id == 70900724 || id == SHRINE;
    }

    public static boolean visible(SceneGroupInstance state, SceneGadget g, Player host) {
        if (state == null) return true;
        if (state.isScriptGadgetDestroyed(g.config_id)) return false;
        var target = g.group.nodControls.get(g.config_id);
        if (target != null && state.getCachedVariables().containsKey(key(target))
                && !Kuuvahki.source(g.group.gadgets.get(target).gadget_id)) return false;
        if (g.point_type == 4021) {
            var loc = NodKraiLocations.site(g.group.id, g.config_id);
            if (loc != null && loc.previouslyTaken()) return false;
        }
        var vault = NodKraiVault.at(g.group.id);
        if (vault != null && g.gadget_id == vault.gate && vault.open(host)) return false;
        return !barrier(g.gadget_id) || !unlocked(state);
    }

    public static void setup(EntityGadget g, SceneGroupInstance state) {
        if (state == null) return;
        var meta = g.getMetaGadget();
        var vault = NodKraiVault.at(g.getGroupId());
        if ("nod-vault".equals(meta.chestType)) {
            g.setState(vault != null && vault.open(g.getScene().getHost()) ? Default : ChestLocked);
        } else if (reward(meta)) g.setState(unlocked(state) ? Default : ChestLocked);
        if (meta.group.nodControls.containsKey(g.getConfigId())
                && g.getContent() instanceof GadgetWorktop top) top.getWorktopOptions().add(7);
        if (usable(g)) g.setInteractEnabled(true);
        if (meta.group.nodTargets.contains(g.getConfigId())
                && state.getCachedVariables().containsKey(key(g.getConfigId()))) g.setState(GearStart);
    }

    static boolean usable(EntityGadget g) {
        var vault = NodKraiVault.at(g.getGroupId());
        return vault != null && g.getGadgetId() == vault.gate
                || g.getMetaGadget().group.nodTargets.contains(g.getConfigId())
                || Kuuvahki.source(g.getGadgetId());
    }

    static void reveal(Scene scene, SceneGroupInstance instance) {
        boolean clear = unlocked(instance);
        var vault = NodKraiVault.at(instance.getGroupId());
        for (var e : List.copyOf(scene.getEntities().values())) {
            if (!(e instanceof EntityGadget g) || g.getGroupId() != instance.getGroupId() || !placed(g)) continue;
            var meta = g.getMetaGadget().group;
            var target = meta.nodControls.get(g.getConfigId());
            if (clear && (barrier(g.getGadgetId()) || target != null
                    && !Kuuvahki.source(meta.gadgets.get(target).gadget_id))) scene.removeEntity(g);
            else if (g.getState() == ChestLocked && (clear && reward(g.getMetaGadget())
                    || vault != null && "nod-vault".equals(g.getMetaGadget().chestType)
                            && vault.open(scene.getHost()))) g.updateState(Default);
        }
    }

    public static boolean canClaim(Player p, EntityGadget chest) {
        if (!placed(chest) || !reward(chest.getMetaGadget())) return true;
        var instance = chest.getScene().getScriptManager().getGroupInstanceById(chest.getGroupId());
        return instance != null && unlocked(instance) && near(p, chest, 10)
                && !instance.isScriptGadgetDestroyed(chest.getConfigId());
    }

    static boolean near(Player p, EntityGadget g, int radius) {
        var scene = g.getScene();
        return p != null && p == scene.getHost() && p.getScene() == scene
                && scene.getEntityById(g.getId()) == g && p.getPosition().computeDistance(g.getPosition()) <= radius;
    }

    public boolean interact(Player p, EntityGadget g, GadgetInteractReq req) {
        if (!placed(g) || !usable(g)) return false;
        synchronized (this) {
            boolean ok = near(p, g, 6) && g.isInteractEnabled();
            if (ok && req.getOpType() != InterOpType.InterOpType_INTER_OP_START) ok = use(p, g);
            p.sendPacket(new PacketGadgetInteractRsp(g, InteractType.InteractType_INTERACT_CONSUM,
                    req.getOpType(), ok ? 0 : -1));
        }
        return true;
    }

    boolean hit(EntityGadget g, int attacker) {
        if (!placed(g) || !usable(g) || g.getGadgetId() == SHRINE) return false;
        var scene = g.getScene();
        synchronized (this) {
            var actor = scene.getEntityById(attacker);
            var p = actor instanceof EntityAvatar a ? a.getPlayer()
                    : actor instanceof EntityClientGadget c ? c.getOwner() : null;
            var vault = NodKraiVault.at(g.getGroupId());
            if (vault != null && g.getGadgetId() == vault.gate) return true;
            if (near(p, g, Kuuvahki.ranged(g.getGadgetId()) ? 55 : 6)) use(p, g);
        }
        return true;
    }

    boolean use(Player p, EntityGadget g) {
        var scene = g.getScene();
        var instance = scene.getScriptManager().getGroupInstanceById(g.getGroupId());
        if (instance == null) return false;
        int id = g.getGadgetId();
        var group = instance.getLuaGroup();
        var vault = NodKraiVault.at(group.id);
        if (vault != null && id == vault.gate && g.getConfigId() == vault.config) {
            if (!vault.unlock(p, group)) return false;
            scene.removeEntity(g);
            reveal(scene, instance);
            return true;
        }
        if (Kuuvahki.source(id)) energy.activate(p, g);
        if (!group.nodTargets.contains(g.getConfigId())) return true;
        synchronized (instance) {
            var vars = instance.getCachedVariables();
            String key = key(g.getConfigId());
            if (vars.containsKey(key)) {
                if (id == 73045014 || id == 73045119) energy.boardRobot(p, g);
                return true;
            }
            if (id == SHRINE && (group.gadgets.values().stream().noneMatch(NodKraiExploration::reward)
                    || !p.getInventory().removeItem(107031, 1))) {
                p.dropMessage("Requires a Nod-Krai Shrine of Depths Key.");
                return false;
            }
            if (!energy.resolve(p, g, instance)) return false;
            vars.put(key, 1);
            if (solved(group, vars)) vars.put(DONE, 1);
            instance.save();
            g.updateState(GearStart);
            if (id == 73045014 || id == 73045119) energy.boardRobot(p, g);
            if (unlocked(instance)) reveal(scene, instance);
            else if (vars.containsKey(DONE)) p.dropMessage("Defeat the remaining guards.");
            else p.dropMessage("Objectives remaining: " + group.nodTargets.stream()
                    .filter(c -> !vars.containsKey(key(c))).count());
            return true;
        }
    }
}
