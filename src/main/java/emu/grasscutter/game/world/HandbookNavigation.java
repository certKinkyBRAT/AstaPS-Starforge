package emu.grasscutter.game.world;

import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.InvestigationMonsterData;
import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.scripts.data.SceneMonster;
import emu.grasscutter.server.packet.send.PacketInvestigationMonsterUpdateNotify;
import java.io.*;
import java.util.*;
import java.util.zip.GZIPInputStream;

/** Common and elite navigation. The camp index is independent of force-loading monsters. */
public final class HandbookNavigation {
    private HandbookNavigation() {}

    record Spawn(int scene, int group, int config, int type, int level, Position position) {
        static Spawn from(int scene, int group, SceneMonster m) {
            return new Spawn(scene, group, m.config_id, m.monster_id, m.level, m.pos);
        }
    }

    private static final Map<Integer, List<Spawn>> BY_TYPE = load();
    private static Map<Integer, List<Spawn>> load() {
        var types = new HashMap<Integer, List<Spawn>>();
        try (var input = new DataInputStream(new BufferedInputStream(new GZIPInputStream(
                Objects.requireNonNull(HandbookNavigation.class.getResourceAsStream("/handbook-spawns.bin.gz")))))) {
            while (true) {
                int scene;
                try { scene = input.readInt(); } catch (EOFException end) { break; }
                var spawn = new Spawn(scene, input.readInt(), input.readInt(), input.readInt(), input.readInt(),
                        new Position(input.readFloat(), input.readFloat(), input.readFloat()));
                types.computeIfAbsent(spawn.type, ignored -> new ArrayList<>()).add(spawn);
            }
        } catch (IOException error) {
            throw new UncheckedIOException(error);
        }
        return types;
    }

    private static final class Route {
        final int family;
        final Set<Integer> cleared = new HashSet<>();
        int group;
        int config;

        Route(int family, int group) {
            this.family = family;
            this.group = group;
        }
    }

    // Player objects belong to a login session. Guests have independent handbook selections.
    private static final Map<Player, Route> routes = Collections.synchronizedMap(new WeakHashMap<>());

    public static void mark(Player player, int family, int group) {
        var data = GameData.getInvestigationMonsterDataMap().get(family);
        if (data == null || "Boss".equals(data.getMonsterCategory())) {
            routes.remove(player);
            return;
        }
        synchronized (player) {
            var current = routes.get(player);
            if (current == null || current.family != family) {
                routes.put(player, new Route(family, group));
                resolve(player, data);
            }
        }
    }

    static void onDeath(EntityMonster monster) {
        for (var player : monster.getScene().getPlayers()) {
            synchronized (player) {
                var route = routes.get(player);
                if (route == null || route.group != monster.getGroupId()
                        || route.config != monster.getConfigId()) continue;
                var data = GameData.getInvestigationMonsterDataMap().get(route.family);
                if (data == null || !HandbookMonsterFamilies.types(data).contains(monster.getEntityTypeId())) continue;
                var target = InvestigationTrackHelper.buildInvestigationMonster(player, data);
                if (target != null) player.sendPacket(new PacketInvestigationMonsterUpdateNotify(target));
            }
        }
    }

    static InvestigationTrackHelper.TrackTarget resolve(Player player, InvestigationMonsterData data) {
        if (player == null) return choose(null, data, null);
        synchronized (player) {
            return choose(player, data, routes.get(player));
        }
    }

    private static InvestigationTrackHelper.TrackTarget choose(Player player, InvestigationMonsterData data, Route route) {
        var choice = new Choice(player, route != null && route.family == data.getId() ? route : null);
        for (int type : HandbookMonsterFamilies.types(data)) {
            for (var spawn : BY_TYPE.getOrDefault(type, List.of())) choice.consider(spawn, false);
        }
        // Handbook-authored dynamic encounters and alternate overworld scenes have separate rosters.
        if (data.getGroupIdList() != null) for (int group : data.getGroupIdList()) {
            int scene = InvestigationTrackHelper.sceneIdForGroup(group);
            var lua = InvestigationTrackHelper.loadGroup(scene, group);
            if (lua == null || lua.monsters == null || lua.suites == null || lua.init_config == null) continue;
            var suite = lua.getSuiteByIndex(lua.init_config.suite);
            if (suite == null) continue;
            for (var m : suite.sceneMonsters) {
                if (m.pos != null && HandbookMonsterFamilies.types(data).contains(m.monster_id))
                    choice.consider(Spawn.from(scene, group, m), false);
            }
        }
        // Include related monsters from the current active suite, even in a mixed or transient camp.
        if (player != null && player.getScene() != null) {
            for (var entity : player.getScene().getEntities().values()) {
                if (entity instanceof EntityMonster m && m.isAlive() && m.getGroupId() > 0
                        && HandbookMonsterFamilies.types(data).contains(m.getEntityTypeId())
                        && player.getScene().getSceneType() == emu.grasscutter.game.props.SceneType.SCENE_WORLD) {
                    choice.consider(new Spawn(player.getScene().getId(), m.getGroupId(), m.getConfigId(),
                            m.getEntityTypeId(), m.getLevel(), m.getPosition()), true);
                }
            }
        }
        return choice.finish();
    }

    private static final class Choice {
        final Player player;
        final Route route;
        Spawn best;
        Spawn waiting;
        long earliest = Long.MAX_VALUE;
        int bestRank = Integer.MAX_VALUE;
        double bestDistance = Double.MAX_VALUE;

        Choice(Player player, Route route) {
            this.player = player;
            this.route = route;
        }

        void consider(Spawn spawn, boolean live) {
            if (spawn.type == IceboundCamps.MONSTER) {
                // A nearby story or Ley Line enemy must never become a handbook destination.
                if (!Objects.equals(InvestigationSpawnHelper.getInvestigationIdForGroup(spawn.group),
                        IceboundCamps.INVESTIGATION)) return;
                if (!IceboundCamps.available(player == null ? null : player.getWorld(), spawn.group)) return;
            }
            Scene scene = player == null || player.getWorld() == null ? null : player.getWorld().getScenes().get(spawn.scene);
            if (player != null && player.getScene() != null && player.getScene().getId() == spawn.scene) scene = player.getScene();
            if (!live && scene != null) {
                if (scene.getBlossomManager() != null && scene.getBlossomManager().isNativeCampGroup(spawn.group)) return;
                var manager = scene.getScriptManager();
                var instance = manager.getGroupInstanceById(spawn.group);
                if (instance == null) instance = manager.getCachedGroupInstances().get(spawn.group);
                if (instance != null) {
                    var group = instance.getLuaGroup();
                    if (group != null && group.suites != null) {
                        var suite = group.getSuiteByIndex(instance.getActiveSuiteId());
                        if (suite != null && !suite.monsters.contains(spawn.config)) return;
                    }
                }
                long ready = OpenWorldSpawnHelper.getMonsterReadyUnix(scene, spawn.group, spawn.config);
                if (ready > 0) {
                    if (ready < earliest) { earliest = ready; waiting = spawn; }
                    return;
                }
            }
            int rank = 2;
            if (route != null && spawn.group == route.group) rank = spawn.config == route.config ? 0 : 1;
            else if (route != null && route.cleared.contains(spawn.group)) rank = 4;
            if (player != null && spawn.scene != player.getSceneId()) rank++;
            double distance = player == null ? 0 : player.getPosition().computeDistance(spawn.position);
            if (rank < bestRank || (rank == bestRank && distance < bestDistance)) {
                best = spawn;
                bestRank = rank;
                bestDistance = distance;
            }
        }

        InvestigationTrackHelper.TrackTarget finish() {
            if (route != null) {
                if (best == null) routes.remove(player);
                else {
                    if (route.group != 0 && route.group != best.group) route.cleared.add(route.group);
                    route.group = best.group;
                    route.config = best.config;
                }
            }
            var s = best == null ? waiting : best;
            if (s == null) return null;
            var target = new InvestigationTrackHelper.TrackTarget();
            target.sceneId = s.scene;
            target.groupId = s.group;
            target.monster = new SceneMonster();
            target.monster.config_id = s.config;
            target.monster.monster_id = s.type;
            target.monster.level = s.level;
            target.monster.pos = s.position;
            target.allOnCooldown = best == null;
            if (best == null) target.nextRefreshUnix = (int) earliest;
            return target;
        }
    }
}
