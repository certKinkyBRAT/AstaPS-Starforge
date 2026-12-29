package emu.grasscutter.game.world;

import static emu.grasscutter.scripts.constants.ScriptGadgetState.*;

import emu.grasscutter.game.entity.*;
import emu.grasscutter.game.entity.gadget.GadgetWorktop;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.net.proto.GadgetInteractReqOuterClass.GadgetInteractReq;
import emu.grasscutter.net.proto.InteractTypeOuterClass.InteractType;
import emu.grasscutter.net.proto.InterOpTypeOuterClass.InterOpType;
import emu.grasscutter.scripts.data.*;
import emu.grasscutter.server.packet.send.PacketGadgetInteractRsp;
import java.util.*;

/** Only placement-only, single-suite Natlan exports. Native scripted groups keep ownership. */
public final class NatlanExploration {
    private static final int CACHE = 980001, START = 7;
    private static final String BEST = "ntBest";
    private final NatlanCourses courses = new NatlanCourses();
    private final NatlanPhlogiston energy = new NatlanPhlogiston();

    static boolean region(int id) { return id >= 133501000 && id < 133525000; }
    static boolean spirit(int id) { return id == 70801090 || id == 73005282; }
    static boolean mural(int id) { return id == 70801091 || id == 70801092 || id == 70801093 || id == 73019111; }
    static boolean ball(int id) { return id == 70801005 || id == 70801009 || id == 70801010; }
    static boolean mirror(int id) { return id == 70801032 || id == 70801055; }
    static boolean receiver(int id) { return id == 70801007 || id == 70801011; }

    private static SceneGadget find(SceneGroup group, java.util.function.IntPredicate test) {
        return group.gadgets.values().stream().filter(g -> test.test(g.gadget_id))
                .min(Comparator.comparingInt(g -> g.config_id)).orElse(null);
    }

    static SceneGadget add(SceneGroup group, int config, int id, Position pos) {
        var gadget = new SceneGadget();
        gadget.group = group;
        gadget.gadget_id = id;
        gadget.config_id = config;
        gadget.pos = pos;
        gadget.rot = new Position();
        gadget.level = 1;
        group.gadgets.put(config, gadget);
        var suite = group.suites.getFirst();
        suite.gadgets = new ArrayList<>(suite.gadgets);
        suite.gadgets.add(config);
        suite.init(group);
        return gadget;
    }

    public static void prepare(int sceneId, SceneGroup group) {
        if (sceneId != 3 || !region(group.id) || group.suites.size() != 1
                || !group.triggers.isEmpty() || group.timeTrial || group.natlan || group.gadgets.isEmpty()
                || group.gadgets.keySet().stream().anyMatch(c -> c >= CACHE && c <= NatlanLocks.MARKER)) return;
        for (var g : group.gadgets.values()) {
            if (g.chest_drop_id > 0 || g.drop_id > 0 || g.boss_chest != null || g.chestType != null
                    || (g.drop_tag != null && !g.drop_tag.isBlank())) continue;
            switch (g.gadget_id) {
                case 73003003 -> {
                    g.chestType = "mora";
                    g.chest_drop_id = 8100500;
                    g.isOneoff = true;
                }
                case 70210101 -> g.drop_tag = "搜刮点解谜通用纳塔";
                case 70210105 -> {
                    g.drop_tag = "水上搜刮点纳塔";
                    g.isOneoff = true;
                }
                default -> { continue; }
            }
            g.rewardRegion = "natlan";
            g.level = Math.max(1, g.level);
            g.drop_count = Math.max(1, g.drop_count);
        }
        var vault = NatlanTreasury.forGroup(group.id);
        if (vault != null) {
            var door = find(group, id -> id == NatlanTreasury.BARRIER);
            if (door == null) return;
            if (vault == NatlanTreasury.CANOPY && find(group, NatlanTreasury::pickup) == null)
                add(group, CACHE, 70211021, new Position(door.pos).addX(-1).addZ(-1));
            for (var g : group.gadgets.values()) {
                if (NatlanTreasury.pickup(g.gadget_id) || g.config_id == CACHE) {
                    g.chestType = "tribal";
                    g.isOneoff = true;
                }
            }
            group.natlan = true;
            return;
        }
        if (NatlanLocks.prepare(group)) return;
        NatlanObjectives.prepare(group);
        if (group.natlan || !group.campChests.isEmpty()) return;
        var marker = find(group, NatlanCourses::starter);
        var warrior = NatlanCourses.WARRIORS.get(group.id);
        var wall = find(group, NatlanExploration::mural);
        var target = find(group, NatlanExploration::receiver);
        if (warrior != null) {
            var anchor = find(group, id -> id == 73002092 || id == 70290196);
            if (anchor == null) return;
            marker = add(group, CACHE + 3, 70350083, new Position(anchor.pos).addX(1.5f));
        }
        SceneGadget end;
        if (marker != null) {
            marker.state = Default;
            end = marker;
        } else if (wall != null && find(group, NatlanExploration::spirit) != null) {
            end = wall;
        } else if (target != null && find(group, NatlanExploration::ball) != null) {
            end = target;
        } else return;
        group.natlan = true;
        if (find(group, id -> id >= 70211001 && id <= 70211202) != null) return;
        int tiers = warrior == null ? 1 : Math.min(3, warrior.scores().length);
        for (int i = 0; i < tiers; ++i) {
            int id = warrior == null ? 70211011 : 70211001 + 10 * i;
            var landing = NatlanLocks.LANDINGS.get(group.id);
            int config = landing == null ? CACHE + i : landing.reward();
            var chest = add(group, config, id, new Position(end.pos).addX((i - 1) * 2).addZ(1.5f));
            chest.isOneoff = true;
            chest.rewardRegion = "natlan";
            chest.chestType = "normal";
        }
    }

    public static boolean visible(SceneGroupInstance instance, SceneGadget meta, Player owner) {
        var vault = NatlanTreasury.forGroup(instance.getGroupId());
        if (vault != null) {
            if ("tribal".equals(meta.chestType)) return vault.open(owner);
            if (meta.gadget_id == NatlanTreasury.BARRIER || meta.gadget_id == 70711024)
                return !vault.open(owner);
        }
        var landing = NatlanLocks.LANDINGS.get(instance.getGroupId());
        if (landing != null && landing.reward() == meta.config_id)
            return NatlanLocks.complete(instance) && !instance.isScriptGadgetDestroyed(meta.config_id);
        if (NatlanLocks.PLANS.containsKey(instance.getGroupId()) && NatlanLocks.complete(instance)
                && NatlanLocks.barrier(meta.gadget_id)) return false;
        int tier = meta.config_id - CACHE + 1;
        return tier < 1 || tier > 3 || tier <= instance.getCachedVariables().getOrDefault(BEST, 0);
    }

    public static void setup(EntityGadget entity, SceneGroupInstance instance) {
        int id = entity.getGadgetId();
        if (NatlanCourses.starter(id) && entity.getContent() instanceof GadgetWorktop top)
            top.getWorktopOptions().add(START);
        if ("tribal".equals(entity.getMetaGadget().chestType)) entity.setState(Default);
        var vars = instance.getCachedVariables();
        int best = vars.getOrDefault(BEST, 0);
        if (best > 0 && (mural(id) || spirit(id) || receiver(id) || id == 73002045))
            entity.setState(GearStart);
        if (NatlanLocks.isChest(id) && NatlanLocks.earned(instance.getGroupId(), entity.getConfigId(), best))
            entity.setState(Default);
        if ((vars.containsKey("ntHit" + entity.getConfigId()) && id != 70331082)
                || (NatlanObjectives.stone(id) && vars.getOrDefault(BEST, 0) > 0))
            entity.setState(GearStart);
        if (spirit(id) && vars.containsKey("ntSpirit" + entity.getConfigId())) {
            var wall = find(instance.getLuaGroup(), NatlanExploration::mural);
            if (wall != null) entity.getPosition().set(wall.pos);
            entity.setState(GearStart);
        }
        if (ball(id) && vars.containsKey("ntLaunched")) {
            var target = find(instance.getLuaGroup(), NatlanExploration::receiver);
            if (target != null) entity.getPosition().set(target.pos);
            entity.setState(GearStart);
        }
        if (mirror(id)) entity.getRotation().setY(entity.getMetaGadget().rot.getY()
                + 90 * vars.getOrDefault("ntTurn", 0));
    }

    private static void reveal(Scene scene, SceneGroupInstance instance) {
        var group = instance.getLuaGroup();
        var landing = NatlanLocks.LANDINGS.get(group.id);
        for (var g : group.gadgets.values()) {
            if (!"tribal".equals(g.chestType) && (g.config_id < CACHE || g.config_id > CACHE + 2)
                    && (landing == null || g.config_id != landing.reward()))
                continue;
            if (instance.isScriptGadgetDestroyed(g.config_id) || !visible(instance, g, scene.getHost())
                    || scene.getEntityByConfigId(g.config_id, group.id) != null) continue;
            var chest = scene.getScriptManager().createGadget(group.id, group.block_id, g, Default);
            if (chest != null) scene.addEntity(chest);
        }
    }

    static void finish(Scene scene, SceneGroupInstance instance, int rank) {
        int best = instance.getCachedVariables().merge(BEST, rank, Math::max);
        instance.save();
        for (var entity : scene.getEntities().values()) {
            if (entity.getGroupId() != instance.getGroupId() || !(entity instanceof EntityGadget g)) continue;
            int id = g.getGadgetId();
            if (NatlanLocks.isChest(id) && g.getState() == ChestLocked
                    && NatlanLocks.earned(g.getGroupId(), g.getConfigId(), best))
                g.updateState(Default);
            if (mural(id) || receiver(id) || id == 73002045) g.updateState(GearStart);
        }
        NatlanLocks.clearBarriers(scene, instance);
        reveal(scene, instance);
        NatlanLocks.activated(scene, instance.getGroupId());
    }

    private static boolean near(Player player, EntityGadget g) {
        var scene = g.getScene();
        return player.getScene() == scene && scene.getHost() == player && g.isInteractEnabled()
                && scene.getEntityById(g.getId()) == g && player.getPosition().computeDistance(g.getPosition()) <= 5;
    }

    public boolean start(Player player, EntityGadget g, int option) {
        if (option != START || !NatlanCourses.starter(g.getGadgetId()) || g.getMetaGadget() == null
                || g.getMetaGadget().group == null || !g.getMetaGadget().group.natlan) return false;
        synchronized (g.getScene()) {
            return near(player, g) && courses.begin(player, g);
        }
    }

    public boolean interact(Player player, EntityGadget g, GadgetInteractReq req) {
        if (g.getMetaGadget() == null || g.getMetaGadget().group == null || !g.getMetaGadget().group.natlan)
            return false;
        int id = g.getGadgetId();
        var vault = NatlanTreasury.forGroup(g.getGroupId());
        boolean door = vault != null && (id == NatlanTreasury.BARRIER || id == 70711024);
        boolean shrine = NatlanLocks.shrine(g);
        if (!shrine && !door && !spirit(id) && !mural(id) && !ball(id) && !mirror(id) && !receiver(id))
            return false;
        var scene = g.getScene();
        synchronized (scene) {
            var instance = scene.getScriptManager().getGroupInstanceById(g.getGroupId());
            boolean ok = instance != null && near(player, g);
            if (ok && req.getOpType() != InterOpType.InterOpType_INTER_OP_START) {
                if (shrine) ok = req.getOpType() == InterOpType.InterOpType_INTER_OP_FINISH
                        && NatlanLocks.unlock(player, g, instance);
                else if (door) {
                    ok = vault.unlock(player);
                    if (ok) {
                        for (var obj : new ArrayList<>(scene.getEntities().values()))
                            if (obj.getGroupId() == g.getGroupId() && obj instanceof EntityGadget gate
                                    && (gate.getGadgetId() == NatlanTreasury.BARRIER || gate.getGadgetId() == 70711024))
                                scene.removeEntity(gate);
                        reveal(scene, instance);
                    } else player.dropMessage("This treasury needs the matching Obsidian Ring.");
                } else ok = puzzle(scene, instance, g, player, false);
            }
            player.sendPacket(new PacketGadgetInteractRsp(g, InteractType.InteractType_INTERACT_CONSUM,
                    req.getOpType(), ok ? 0 : -1));
            return true;
        }
    }

    // Some platform and target prefabs have no client interaction prompt.
    static void touch(Player player, EntityGadget g) {
        int id = g.getGadgetId();
        if (!spirit(id) && !mural(id) && !receiver(id)) return;
        var scene = g.getScene();
        if (player != scene.getHost() || g.getMetaGadget() == null
                || g.getMetaGadget().group == null || !g.getMetaGadget().group.natlan) return;
        var instance = scene.getScriptManager().getGroupInstanceById(g.getGroupId());
        if (instance != null) puzzle(scene, instance, g, player, true);
    }

    private static boolean puzzle(Scene scene, SceneGroupInstance instance, EntityGadget g,
                                  Player player, boolean automatic) {
        var vars = instance.getCachedVariables();
        if (vars.getOrDefault(BEST, 0) > 0) return true;
        int id = g.getGadgetId();
        var group = instance.getLuaGroup();
        if (spirit(id)) {
            if (vars.containsKey("ntSpirit" + g.getConfigId())) return true;
            vars.put("ntSpirit" + g.getConfigId(), 1);
            var wall = find(group, NatlanExploration::mural);
            if (wall != null) {
                g.getPosition().set(wall.pos);
                InazumaPuzzles.move(g);
            }
            g.updateState(GearStart);
            player.dropMessage("Guide all Monetoo to the mural, then touch it.");
        } else if (mural(id)) {
            if (!ready(group, vars)) return false;
            if (group.id == 133521042 && scene.getEntities().values().stream()
                    .anyMatch(e -> e instanceof EntityMonster m && m.getGroupId() == group.id
                            && NatlanObjectives.guard(m.getEntityTypeId()) && m.isAlive())) {
                if (!automatic) player.dropMessage("Defeat the warriors around the mural first.");
                return false;
            }
            finish(scene, instance, 1);
        } else if (mirror(id)) {
            int turns = vars.compute("ntTurn", (key, n) -> n == null ? 1 : (n + 1) % 4);
            g.getRotation().setY(g.getMetaGadget().rot.getY() + turns * 90);
            InazumaPuzzles.move(g);
            if (vars.remove("ntLaunched") != null) {
                var source = find(group, NatlanExploration::ball);
                if (source != null && scene.getEntityByConfigId(source.config_id, group.id)
                        instanceof EntityGadget projectile) {
                    projectile.getPosition().set(source.pos);
                    projectile.updateState(Default);
                    InazumaPuzzles.move(projectile);
                }
            }
        } else if (ball(id)) {
            if (find(group, NatlanExploration::mirror) != null && vars.getOrDefault("ntTurn", 0) != 1) {
                player.dropMessage("Rotate the relay to its first quarter turn before launching.");
                return false;
            }
            vars.put("ntLaunched", 1);
            g.updateState(GearStart);
            var target = find(group, NatlanExploration::receiver);
            if (target != null) {
                g.getPosition().set(target.pos);
                InazumaPuzzles.move(g);
            }
            player.dropMessage("Relay launched. Touch the receiver to finish.");
        } else if (receiver(id)) {
            if (vars.getOrDefault("ntLaunched", 0) != 1) return false;
            finish(scene, instance, 1);
        }
        instance.save();
        return true;
    }

    static boolean ready(SceneGroup group, Map<String, Integer> vars) {
        return find(group, NatlanExploration::spirit) != null && group.gadgets.values().stream()
                .filter(g -> spirit(g.gadget_id)).allMatch(g -> vars.containsKey("ntSpirit" + g.config_id));
    }

    public static void scan(Player player, GameEntity target) {
        if (player != null && target instanceof EntityGadget g && NatlanObjectives.stoneScan(g.getGadgetId()))
            NatlanObjectives.credit(player, g, null);
    }

    public static boolean hit(EntityGadget target, int attacker, emu.grasscutter.game.props.ElementType element) {
        int id = target.getGadgetId();
        boolean relay = (mirror(id) || ball(id)) && target.getMetaGadget() != null
                && target.getMetaGadget().group != null && target.getMetaGadget().group.natlan;
        boolean trail = target.getScene().getNatlan().courses.isTarget(target);
        if (!relay && !trail && (!NatlanObjectives.objective(target.getGroupId(), id) || id == 70331082
                || NatlanObjectives.stoneScan(id))) return false;
        var source = target.getScene().getEntityById(attacker);
        var player = source instanceof EntityAvatar a ? a.getPlayer()
                : source instanceof EntityVehicle v ? v.getOwner()
                : source instanceof EntityClientGadget g ? g.getOwner() : null;
        if (trail) {
            var scene = target.getScene();
            synchronized (scene) {
                if (player != null && player == scene.getHost() && player.getScene() == scene
                        && player.getPosition().computeDistance(target.getPosition()) <= 50)
                    scene.getNatlan().courses.credit(player, target);
            }
            return true;
        }
        if (relay) {
            var scene = target.getScene();
            synchronized (scene) {
                var instance = scene.getScriptManager().getGroupInstanceById(target.getGroupId());
                if (instance != null && player == scene.getHost() && player != null
                        && player.getPosition().computeDistance(target.getPosition()) <= 40)
                    puzzle(scene, instance, target, player, false);
            }
            return true;
        }
        if (player != null) NatlanObjectives.credit(player, target, element);
        return false;
    }

    boolean collect(Player player, EntityGadget g, float value) {
        synchronized (g.getScene()) {
            return energy.collect(player, g, value);
        }
    }

    public void tick(Scene scene) {
        synchronized (scene) {
            courses.tick(scene);
            energy.tick(scene);
        }
    }
}
