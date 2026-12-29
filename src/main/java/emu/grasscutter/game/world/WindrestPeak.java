package emu.grasscutter.game.world;

import static emu.grasscutter.scripts.constants.ScriptGadgetState.*;

import emu.grasscutter.game.entity.*;
import emu.grasscutter.game.entity.gadget.GadgetWorktop;
import emu.grasscutter.game.player.*;
import emu.grasscutter.game.props.ElementType;
import emu.grasscutter.net.proto.InteractTypeOuterClass.InteractType;
import emu.grasscutter.scripts.data.*;
import emu.grasscutter.server.packet.send.PacketGadgetInteractRsp;
import emu.grasscutter.server.packet.send.PacketWorktopOptionNotify;
import java.util.*;

/** Placement-only Mondstadt groups. Never replace an authored suite or drop. */
public final class WindrestPeak {
    private WindrestPeak() {}

    private static final List<String> QUICK_MOVE = List.of("DynamicAbility_V6_5_QuickMove",
            "DynamicAbility_V6_5_QuickMove_OnMothSpirit_T", "DynamicAbility_V6_5_QuickMove_Hook_T",
            "6_5_Moth_AvatarStateCheck");
    static final int CAVE = 133009146, RANGE = 133009282, TARGET_CHEST = 133009185;
    static final int MONUMENTS = 133009186, TARGETS_DONE = 910678;
    static final String DONE = "windrestDone";
    private static final Set<Integer> CAMPS = Set.of(133009006, 133009018, 133009052, 133009054,
            133009056, 133009072, 133009092, 133009128, 133009129, 133009134, 133009143,
            CAVE, 133009190, 133009191, 133009192, 133009195, 133009196);

    public static void syncAbilities(Player player, boolean notify) {
        var scene = player.getScene();
        if (player.getTeamManager() == null || scene == null || scene.getSceneData() == null) return;
        var pos = player.getPosition();
        boolean in = scene.getId() == 3 && pos != null
                && pos.getX() > 2700 && pos.getX() < 4600 && pos.getZ() < 410 && pos.getZ() > -1100
                && WorldAreaIndex.forScene(3).level1AreaAt(pos.getX(), pos.getZ()) == 77;
        if (in != TeamAbilityToggle.isOn(player, QUICK_MOVE.getFirst()))
            TeamAbilityToggle.set(player, QUICK_MOVE, in, notify);
    }

    static SceneGadget add(SceneGroup group, int config, int type, Position pos) {
        var g = new SceneGadget();
        g.group = group;
        g.config_id = config;
        g.gadget_id = type;
        g.pos = pos;
        g.rot = new Position();
        if (group.gadgets.putIfAbsent(config, g) != null) return null;
        var suite = group.suites.getFirst();
        suite.gadgets = new ArrayList<>(suite.gadgets);
        suite.gadgets.add(config);
        suite.init(group);
        return g;
    }

    static boolean ordinary(int id) {
        return switch (id) {
            case 70211001, 70211002, 70211012, 70211022, 70211032, 70211101, 70211122, 70211151 -> true;
            default -> false;
        };
    }

    public static void prepare(int scene, SceneGroup group) {
        if (group.id == WindrestTreasury.GROUP) {
            group.windrest = scene == 3 && WindrestTreasury.complete(group);
            return;
        }
        if (scene != 3 || group.windrest || group.timeTrial || group.suites.size() != 1
                || group.gadgets.isEmpty() || !group.triggers.isEmpty() || !group.regions.isEmpty()
                || !group.suites.getFirst().triggers.isEmpty() || !group.suites.getFirst().regions.isEmpty()
                || (group.id / 1000 != 133009 && group.id != 133004176 && group.id != 133004185
                    && group.id != 133004187 && group.id != 133004220 && group.id != 133004237
                    && group.id != 133004226)) return;
        group.windrest = true;
        WindrestTrial.prepare(group);
        WindrestSeelie.prepare(group);
        var locks = new HashSet<Integer>();
        for (var g : group.suites.getFirst().sceneGadgets) {
            if (g.chest_drop_id > 0 || g.drop_id > 0 || g.boss_chest != null || g.chestType != null
                    || g.drop_tag != null && !g.drop_tag.isBlank()) continue;
            if (ordinary(g.gadget_id)) {
                if (g.state == ChestLocked) locks.add(g.config_id);
                g.isOneoff = true;
            } else switch (g.gadget_id) {
                case 70217014 -> {
                    g.chestType = "mora";
                    g.chest_drop_id = 8100600;
                    g.isOneoff = true;
                }
                case 70217013 -> {
                    if (group.id != 133009360 && group.id != 133009361) continue;
                    g.chestType = "windrest";
                    g.isOneoff = true;
                }
                case 70210101, 73077271 -> g.drop_tag = "搜刮点解谜通用蒙德";
                case 70210105 -> {
                    g.drop_tag = "水上搜刮点蒙德";
                    g.isOneoff = true;
                }
                default -> { continue; }
            }
            if (g.rewardRegion == null) g.rewardRegion = "mondstadt";
            g.level = Math.max(1, g.level);
            g.drop_count = Math.max(1, g.drop_count);
        }
        // Keep the precise exported guard list, including single elites and both cave machines.
        if ((CAMPS.contains(group.id) && !locks.isEmpty()) || group.id == 133009353) {
            group.campChests = Set.copyOf(locks);
            group.campChestGuards = Set.copyOf(group.suites.getFirst().monsters);
        }
    }

    static boolean done(SceneGroupInstance instance) {
        return instance.getCachedVariables().containsKey(DONE);
    }

    static boolean unlocked(Player host, SceneGroupInstance instance) {
        return switch (instance.getGroupId()) {
            case TARGET_CHEST -> host.getQuestGlobalVariables().containsKey(TARGETS_DONE);
            case WindrestTreasury.GROUP -> WindrestTreasury.open(host);
            default -> done(instance);
        };
    }

    static void release(Scene scene, SceneGroupInstance instance) {
        if (instance == null) return;
        for (var meta : instance.getLuaGroup().gadgets.values()) {
            if (!ordinary(meta.gadget_id)) continue;
            if (scene.getEntityByConfigId(meta.config_id, instance.getGroupId()) instanceof EntityGadget chest
                    && chest.getState() == ChestLocked) chest.updateState(Default);
        }
    }

    static void finish(Scene scene, SceneGroupInstance instance) {
        if (instance.getCachedVariables().putIfAbsent(DONE, 1) == null) instance.save();
        release(scene, instance);
        for (var g : instance.getLuaGroup().gadgets.values()) {
            if (scene.getEntityByConfigId(g.config_id, instance.getGroupId()) instanceof EntityGadget entity
                    && control(entity)) retireControl(entity);
        }
    }

    static void retireControl(EntityGadget g) {
        if (g.getContent() instanceof GadgetWorktop top && top.getWorktopOptions().remove(7))
            g.getScene().broadcastPacket(new PacketWorktopOptionNotify(g));
        g.updateState(GearStart);
    }

    public static boolean drained(Player host) {
        return WindrestSeelie.drained(host);
    }

    public static boolean setup(EntityGadget entity, SceneGroupInstance instance) {
        if (instance == null) return false;
        var host = entity.getScene().getHost();
        var meta = entity.getMetaGadget();
        int group = entity.getGroupId();
        if (group == WindrestTreasury.GROUP) {
            if (!meta.group.getSuiteByIndex(WindrestTreasury.suite(host)).gadgets.contains(meta.config_id))
                return false;
            if (entity.getState() == ChestLocked) entity.setState(Default);
        }
        if (group == CAVE) {
            boolean water = meta.gadget_id == 73077296;
            if (water ? drained(host) : !drained(host)) return false;
        }
        if (ordinary(meta.gadget_id) && meta.state == ChestLocked && meta.group.campChests.isEmpty()
                && entity.getState() != ChestOpened) entity.setState(unlocked(host, instance) ? Default : ChestLocked);
        if (!WindrestSeelie.setup(entity, host)) return false;
        if (control(entity) && entity.getContent() instanceof GadgetWorktop top) {
            if (unlocked(host, instance) || entity.getState() == GearStart) entity.setState(GearStart);
            // Each tablet has an overlapping invisible operator. Offer just one Start.
            else if (meta.gadget_id >= 70350082 && meta.gadget_id <= 70350084
                    && meta.group.gadgets.values().stream().anyMatch(g ->
                            g.gadget_id == 70360001 || g.gadget_id == 73046034)) return true;
            else top.getWorktopOptions().add(7);
        }
        if (instance.getCachedVariables().containsKey("wpHit" + entity.getConfigId())
                || group == 133004237 && done(instance)) entity.setState(GearStart);
        return true;
    }

    public static boolean control(EntityGadget g) {
        var meta = g.getMetaGadget();
        if (meta == null || meta.group == null || !meta.group.windrest) return false;
        int id = g.getGroupId();
        return id == WindrestTreasury.GROUP && g.getConfigId() == WindrestTreasury.GATE
                || WindrestSeelie.control(id, g.getConfigId())
                || WindrestTrial.starter(id, g.getGadgetId());
    }

    public static boolean interact(Player player, EntityGadget g) {
        if (!control(g)) return false;
        boolean ok = use(player, g);
        player.sendPacket(new PacketGadgetInteractRsp(g, InteractType.InteractType_INTERACT_CONSUM,
                null, ok ? 0 : -1));
        return true;
    }

    public static boolean use(Player player, EntityGadget g) {
        var scene = g.getScene();
        if (!control(g) || player != scene.getHost() || player.getScene() != scene
                || player.getPosition().computeDistance(g.getPosition()) > 5
                || scene.getEntityById(g.getId()) != g) return false;
        var instance = scene.getScriptManager().getGroupInstanceById(g.getGroupId());
        if (instance == null || g.getState() == GearStart) return false;
        if (g.getGroupId() == WindrestTreasury.GROUP) {
            synchronized (instance) {
                if (WindrestTreasury.open(player) || !WindrestTreasury.unlock(player, instance.getLuaGroup()))
                    return false;
                scene.getScriptManager().refreshGroup(instance, WindrestTreasury.suite(player), false);
                instance.save();
                return true;
            }
        }
        if (done(instance)) return false;
        if (WindrestSeelie.control(g.getGroupId(), g.getConfigId()))
            return WindrestSeelie.start(scene, instance);
        return WindrestTrial.start(scene, instance, g.getPosition());
    }

    static boolean hit(EntityGadget g, int attacker, ElementType type) {
        var meta = g.getMetaGadget();
        if (meta == null || meta.group == null || !meta.group.windrest) return false;
        int group = g.getGroupId(), id = g.getGadgetId();
        int goal = switch (group) {
            case RANGE -> id == 73149001 ? 6 : 0;
            case 133004185 -> id == 70360011 ? 3 : 0;
            case 133004237 -> id == 73124014 ? 5 : 0;
            case MONUMENTS -> id == 70210059 ? 4 : 0;
            default -> 0;
        };
        if (goal == 0) return false;
        var scene = g.getScene();
        var actor = scene.getEntityById(attacker);
        var player = actor instanceof EntityAvatar a ? a.getPlayer()
                : actor instanceof EntityClientGadget c ? c.getOwner() : null;
        if (player == null || player.getScene() != scene
                || player.getPosition().computeDistance(g.getPosition()) > 100) return true;
        var instance = scene.getScriptManager().getGroupInstanceById(group);
        if (instance == null || done(instance)) return true;
        var vars = instance.getCachedVariables();
        synchronized (scene) {
            if (group == 133004237) {
                WindrestTrial.shoot(scene, instance, g);
                return true;
            }
            if (group == MONUMENTS) {
                if (type != ElementType.Wind) return true;
                if (g.getConfigId() == WindrestTrial.CENTER) {
                    if (hits(instance) >= 3) WindrestTrial.start(scene, instance, g.getPosition());
                    else player.dropMessage("Activate the three outer Anemo monuments first.");
                    return true;
                }
            }
            if (vars.putIfAbsent("wpHit" + g.getConfigId(), 1) != null) return true;
            g.updateState(GearStart);
            if (hits(instance) < goal) instance.save();
            else {
                if (group == RANGE) {
                    scene.getHost().getQuestGlobalVariables().put(TARGETS_DONE, 1);
                    scene.getHost().save();
                    release(scene, scene.getScriptManager().getGroupInstanceById(TARGET_CHEST));
                }
                finish(scene, instance);
            }
        }
        return true;
    }

    private static long hits(SceneGroupInstance instance) {
        return instance.getCachedVariables().keySet().stream().filter(k -> k.startsWith("wpHit")).count();
    }

    static void tick(Scene scene) {
        WindrestSeelie.tick(scene);
    }

    // Older scene3_grid caches predate the treasury and cover only the endpoints
    // of the Seelie paths. Keep the moving platform loaded between those endpoints.
    static void nearby(Position pos, Set<Integer> groups) {
        if (pos.getX() < 2700 || pos.getX() > 3300 || pos.getZ() > 0) return;
        if (pos.computeDistance(WindrestTreasury.PORT) < 150) groups.add(WindrestTreasury.GROUP);
        if (pos.getX() < 3100 && pos.getZ() > -1010 && pos.getZ() < -600)
            groups.addAll(List.of(133009341, 133009342, 133009352));
    }
}
