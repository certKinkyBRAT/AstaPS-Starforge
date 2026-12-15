package emu.grasscutter.game.world;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.monster.MonsterData;
import emu.grasscutter.game.achievement.NightsoulChallenge;
import emu.grasscutter.game.entity.*;
import emu.grasscutter.game.entity.gadget.GadgetWorktop;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.SceneType;
import emu.grasscutter.game.quest.enums.ParentQuestState;
import emu.grasscutter.game.quest.enums.QuestState;
import emu.grasscutter.net.proto.GadgetInteractReqOuterClass.GadgetInteractReq;
import emu.grasscutter.net.proto.InteractTypeOuterClass.InteractType;
import emu.grasscutter.net.proto.VisionTypeOuterClass.VisionType;
import emu.grasscutter.scripts.data.SceneMonster;
import emu.grasscutter.server.packet.send.PacketGadgetInteractRsp;
import java.util.*;

/** One encounter state per world scene. All eligibility checks use the world owner's save. */
public final class LocalLegends {
    public static boolean isLegend(Scene scene, MonsterData data) {
        // MonsterAffix_LocalLegendTag is also present on Tower variants.
        return data != null && data.getAffix() != null && data.getAffix().contains(2101)
                && scene.getSceneType() == SceneType.SCENE_WORLD && scene.getDungeonManager() == null;
    }

    public static int level(Scene scene, MonsterData data, int authored) {
        if (!isLegend(scene, data)) return authored;
        return switch (scene.getWorld().getWorldLevel()) {
            case 7 -> 100;
            case 8 -> 110;
            case 9 -> 130;
            default -> authored;
        };
    }

    public static float hpMultiplier(Scene scene, MonsterData data) {
        if (!isLegend(scene, data)) return 1f;
        return switch (scene.getWorld().getWorldLevel()) {
            case 7 -> 3f;
            case 8 -> 5f;
            case 9 -> 8f;
            default -> 1f;
        };
    }

    // LocalLegendExcelConfigData.FINISH_PRE_QUEST stores subquest IDs. Older Fontaine
    // entries predate that table. A completed parent can outlive its child records.
    static int prerequisite(int monster) {
        return switch (monster) {
            case 22132001 -> 7600104;
            case 26162601 -> 7601415;
            case 23079402 -> 7600341;
            case 26120501 -> 7006728;
            case 24090701 -> 7613311;
            case 20012301 -> 7613327;
            case 26310601 -> 701312;
            case 23060401 -> 7413611; // An Expected Lie
            default -> 0;
        };
    }

    static boolean eligible(Scene scene, int monster) {
        int id = prerequisite(monster);
        if (id == 0) return true;
        var host = scene.getHost();
        if (host == null || host.getQuestManager() == null) return false;
        var quests = host.getQuestManager();
        var parent = quests.getMainQuestById(id / 100);
        if (parent == null) return false;
        if (parent.isFinished() || parent.getState() == ParentQuestState.PARENT_QUEST_STATE_FINISHED)
            return true;
        var child = parent.getChildQuests() == null ? null : parent.getChildQuests().get(id);
        return child != null && child.getState() == QuestState.QUEST_STATE_FINISHED;
    }

    // All trial suites in the pack are initially active at the exact same position.
    // Only the selected totem may materialize its monster and the shared exit.
    record Trial(int portal, int group, NightsoulChallenge challenge, int title, int name, int pose) {
        int monster() { return challenge.monster; }
        int config() { return (group % 1000) * 1000 + 1; }
    }

    static final List<Trial> TRIALS = List.of(
            new Trial(133501057, 133501604, NightsoulChallenge.ICHCAHUIPILLI, 10426, 10357, 0),
            new Trial(133501073, 133501983, NightsoulChallenge.TLATZACUILOTL, 10428, 10359, 0),
            new Trial(133502131, 133501524, NightsoulChallenge.ATLATL, 10425, 10356, 0),
            new Trial(133502132, 133501606, NightsoulChallenge.CIHUACOATL, 10429, 10360, 0),
            new Trial(133503086, 133501603, NightsoulChallenge.HE_NEVER_DIES, 10427, 10358, 1),
            new Trial(133503087, 133501605, NightsoulChallenge.CHIMALLI, 10424, 10355, 101),
            new Trial(133509486, 133501715, NightsoulChallenge.TUPAYO, 10445, 10373, 101),
            new Trial(133509488, 133501716, NightsoulChallenge.POTAPO, 10446, 10374, 0),
            new Trial(133509489, 133501717, NightsoulChallenge.DAWNSTAR, 10448, 10376, 9001),
            new Trial(133509490, 133501718, NightsoulChallenge.IRONBEARD, 10447, 10375, 0),
            new Trial(133515133, 133501981, NightsoulChallenge.TUPU, 10466, 10394, 0),
            new Trial(133516025, 133501982, NightsoulChallenge.REJI, 10458, 10388, 0));

    public static boolean isTrialProp(int group, int gadget) {
        return gadget == 73002091 && TRIALS.stream().anyMatch(t -> t.group == group);
    }

    public static boolean maySpawn(Scene scene, int group, int monster) {
        if (scene == null || scene.getSceneType() != SceneType.SCENE_WORLD) return true;
        if (scene.getId() == 3 && group / 1000 == 133501
                && TRIALS.stream().anyMatch(t -> t.group == group && t.monster() == monster)) return false;
        return eligible(scene, monster);
    }

    record Site(int scene, int group, int config, int monster, int title, int name,
                float x, float y, float z) {
        Position position() { return new Position(x, y, z); }
    }

    // Missing groups use quest combat markers, or nearby underwater/waypoint anchors
    // where the export lacks an exact spawn. Recheck gated natives after a quest
    // completes without requiring the player to unload the block.
    static final List<Site> SITES = List.of(
            new Site(3, 133608001, 1001, 22132001, 10526, 10442, 1970.909f, 200.294f, 9076.712f),
            new Site(3, 133608002, 2001, 23079402, 10527, 10443, 3262.25f, 406.701f, 9899.077f),
            new Site(3, 133606981, 981001, 26162601, 10528, 10444, 1901.808f, 130.924f, 10522.4f),
            new Site(3, 133705981, 981001, 26310601, 10579, 10514, 8724.646f, 131.68f, 6499.26f),
            new Site(3, 133412200, 200004, 23060401, 10228, 10274, 2592.854f, 250.11f, 3486.87f),
            new Site(3, 133403981, 981001, 26162101, 10201, 10240, 2801f, 369f, 4488f),
            new Site(3, 133403982, 982001, 26162201, 10202, 10237, 3241f, 413f, 3968f),
            new Site(3, 133403982, 982002, 26162201, 10203, 10238, 3248f, 413f, 3971f),
            new Site(3, 133403983, 983001, 26162201, 10204, 10232, 3794f, 407f, 4195f),
            new Site(3, 133403983, 983002, 26162201, 10205, 10233, 3801f, 407f, 4199f),
            new Site(3, 133409981, 981001, 26162401, 10220, 10253, 4509f, 340f, 4754f),
            new Site(102, 610204981, 981001, 20012301, 10588, 10493, -1052f, 206f, -1729f),
            new Site(102, 610204982, 982001, 24090701, 10587, 10492, -912f, 206f, -543f),
            new Site(103, 610301981, 981001, 26120501, 10564, 10475, 830.373f, 207.435f, 424.127f));

    private static final Position ARRIVAL = new Position(-2583.075f, -668.74f, 8523.048f); // point 1400
    private static final Position ARENA = new Position(-2612.657f, -668.58f, 8546.297f);
    private static final int EXIT = 133501980;
    private static final int SWITCH = 70360002;
    private Trial selected;
    private Position returnTo;
    private EntityMonster opponent;
    private boolean defeated;
    // Freeze the eligible tier at entry. The client may report a combat feat immediately
    // before or after the server processes the killing blow, but never for a second tier.
    private static final class Attempt {
        final int tier;
        boolean reported;

        Attempt(int tier) { this.tier = tier; }
    }

    private final Map<Player, Attempt> attempts = new IdentityHashMap<>();
    private EntityGadget exit;
    private final Map<Site, EntityMonster> recovered = new HashMap<>();
    private final Map<Site, EntityGadget> switches = new HashMap<>();
    // Four totem groups only contain the visible pillar. The other eight
    // include the separate NyxSpace "Touch" interaction in their Lua suite.
    private static final Set<Integer> MISSING_TOUCH = Set.of(133502132, 133503086, 133509486, 133509489);
    private final Map<Integer, EntityGadget> touch = new HashMap<>();
    private final List<EntityMonster> wave = new ArrayList<>();
    private int cleared;

    private static boolean inArena(Scene scene, Player player) {
        return player.getScene() == scene && player.getPosition().computeDistance(ARENA) <= 160;
    }

    // Called under the scene lock, including same-scene teleports and disconnects.
    void leave(Player player) {
        attempts.remove(player);
    }

    public void onChallengeReport(Scene scene, Player player, int id) {
        NightsoulChallenge challenge;
        synchronized (scene) {
            var attempt = attempts.get(player);
            if (attempt == null || attempt.tier != id || opponent == null
                    || id == selected.challenge.defeat || !inArena(scene, player)) return;
            attempt.reported = true;
            if (!defeated) return;
            attempts.remove(player);
            challenge = selected.challenge;
        }
        award(challenge, player, id);
    }

    void onMonsterDeath(Scene scene, EntityMonster monster) {
        NightsoulChallenge challenge;
        Map<Player, Attempt> earned;
        synchronized (scene) {
            if (monster != opponent || selected == null || defeated || monster.isAlive()
                    || monster.getGroupId() != selected.group || monster.getConfigId() != selected.config()
                    || monster.getEntityTypeId() != selected.monster()
                    || scene.getEntities().get(monster.getId()) != monster) return;
            defeated = true;
            challenge = selected.challenge;
            attempts.keySet().removeIf(player -> !inArena(scene, player));
            earned = new IdentityHashMap<>();
            attempts.forEach((player, attempt) -> {
                if (attempt.tier == challenge.defeat || attempt.reported) earned.put(player, attempt);
            });
            earned.keySet().forEach(attempts::remove);
            Grasscutter.getLogger().info("Nightsoul clear monster={} earned={} waitingForFeat={}",
                    challenge.monster, earned.size(), attempts.size());
        }
        // Persistence and completion listeners must not hold the scene lock or block other awards.
        earned.forEach((player, attempt) -> award(challenge, player, attempt.tier));
    }

    private static void award(NightsoulChallenge challenge, Player player, int tier) {
        try {
            challenge.complete(player, tier);
        } catch (RuntimeException error) {
            Grasscutter.getLogger().error("Nightsoul achievement failed uid={} tier={}",
                    player.getUid(), tier, error);
        }
    }

    private static boolean nearby(Scene scene, Position pos, int radius) {
        return scene.getPlayers().stream().anyMatch(p -> p.getPosition().computeDistance(pos) <= radius);
    }

    private static boolean blocked(Scene scene, int group, int config) {
        return scene.getEntityByConfigId(config, group) != null
                || OpenWorldSpawnHelper.isEntityRespawnBlocked(scene, group, config);
    }

    private static void despawn(Scene scene, GameEntity entity) {
        if (entity != null && scene.getEntities().containsKey(entity.getId()))
            scene.removeEntity(entity, VisionType.VisionType_VISION_REMOVE);
    }

    private static EntityMonster spawn(Scene scene, Site site, int pose) {
        var data = GameData.getMonsterDataMap().get(site.monster);
        if (data == null) return null;
        var meta = new SceneMonster();
        meta.monster_id = site.monster;
        meta.config_id = site.config;
        meta.drop_id = data.getKillDropId();
        meta.title_id = site.title;
        meta.special_name_id = site.name;
        meta.pos = site.position();
        meta.rot = new Position(0, 145, 0);
        var entity = new EntityMonster(scene, data, meta.pos, meta.rot,
                scene.getLevelForMonster(site.config, 36));
        entity.setGroupId(site.group);
        entity.setConfigId(site.config);
        entity.setMetaMonster(meta);
        entity.setPoseId(pose);
        scene.addEntity(entity);
        return entity;
    }

    private static EntityGadget operator(Scene scene, int group, Position pos) {
        var gadget = new EntityGadget(scene, SWITCH, pos);
        gadget.setGroupId(group);
        gadget.setConfigId(990001);
        var content = new GadgetWorktop(gadget);
        content.addWorktopOptions(new int[] {group == EXIT ? 10021002 : 10017003});
        gadget.replaceContent(content);
        scene.addEntity(gadget);
        return gadget;
    }

    void tick(Scene scene) {
        if (scene.getDungeonManager() != null || scene.getPlayers().isEmpty()
                || (scene.getId() != 3 && scene.getId() != 102 && scene.getId() != 103)) return;
        synchronized (scene) {
            if (scene.getId() == 3) {
                for (int group : MISSING_TOUCH) {
                    var pillar = scene.getEntityByConfigId(group % 1000 * 1000 + 1, group);
                    var existing = touch.get(group);
                    if (!(pillar instanceof EntityGadget p) || p.getGadgetId() != 70294002
                            || !nearby(scene, p.getPosition(), 45)) {
                        if (existing != null) despawn(scene, touch.remove(group));
                    } else if (existing == null || !scene.isInScene(existing)) {
                        var pos = p.getPosition();
                        var prompt = new EntityGadget(scene, 73002109,
                                new Position(pos.getX(), pos.getY() + 1, pos.getZ()));
                        prompt.setGroupId(group);
                        prompt.setConfigId(990002);
                        scene.addEntity(prompt);
                        touch.put(group, prompt);
                    }
                }
            }
            if (selected != null) {
                attempts.keySet().removeIf(player -> !inArena(scene, player));
                if (!nearby(scene, ARENA, 160)) {
                    despawn(scene, opponent);
                    despawn(scene, exit);
                    opponent = null;
                    defeated = false;
                    exit = null;
                    selected = null;
                    returnTo = null;
                } else {
                    if (exit == null || !scene.getEntities().containsKey(exit.getId()))
                        exit = operator(scene, EXIT, new Position(-2586f, -668.74f, 8525f));
                    if (opponent == null) {
                        var t = selected;
                        opponent = spawn(scene, new Site(3, t.group, t.config(), t.monster(), t.title,
                                t.name, ARENA.getX(), ARENA.getY(), ARENA.getZ()), t.pose);
                    }
                }
            }

            for (var site : SITES) {
                if (site.scene != scene.getId()) continue;
                boolean active = nearby(scene, site.position(), 115) && eligible(scene, site.monster);
                var previous = recovered.get(site);
                if (!active) {
                    if (previous != null) despawn(scene, recovered.remove(site));
                    if (switches.containsKey(site)) despawn(scene, switches.remove(site));
                    if (site.monster == 24090701 && (!wave.isEmpty() || cleared > 0)) {
                        for (var mob : wave) despawn(scene, mob);
                        wave.clear();
                        cleared = 0;
                    }
                    continue;
                }
                if (previous != null && scene.getEntities().containsKey(previous.getId())) continue;
                recovered.remove(site);
                if (blocked(scene, site.group, site.config)) continue;
                if (site.monster == 24090701 || site.monster == 26120501) {
                    var button = switches.get(site);
                    if (button == null || !scene.getEntities().containsKey(button.getId()))
                        switches.put(site, operator(scene, site.group,
                                new Position(site.x - 3, site.y, site.z)));
                } else {
                    recovered.put(site, spawn(scene, site, 0));
                }
            }
        }
    }

    private void startSite(Scene scene, Site site) {
        if (!eligible(scene, site.monster) || blocked(scene, site.group, site.config)) return;
        if (site.monster == 24090701) {
            if (wave.stream().anyMatch(EntityMonster::isAlive)) return;
            if (!wave.isEmpty()) {
                cleared++;
                wave.clear();
            }
            // Mushteshir requires two cleared waves and a third use of the switch.
            if (cleared < 2) {
                for (int i = 0; i <= cleared; i++) {
                    var mob = spawn(scene, new Site(site.scene, site.group, 982010 + cleared * 2 + i,
                            24090601, 0, 0, site.x, site.y, site.z + 3 * i), 0);
                    if (mob != null) wave.add(mob);
                }
                return;
            }
            cleared = 0;
        }
        recovered.put(site, spawn(scene, site, 0));
        despawn(scene, switches.remove(site));
    }

    static Trial trial(int group, int gadget) {
        if (gadget != 70294002 && gadget != 70294008 && gadget != 73002109) return null;
        for (var t : TRIALS) if (t.portal == group) return t;
        return null;
    }

    public boolean interact(Player player, EntityGadget gadget, GadgetInteractReq request) {
        var scene = gadget.getScene();
        var trial = scene.getId() == 3 ? trial(gadget.getGroupId(), gadget.getGadgetId()) : null;
        if (trial == null && gadget.getGadgetId() != SWITCH) return false;
        synchronized (scene) {
            var site = switches.entrySet().stream().filter(e -> e.getValue() == gadget)
                    .map(Map.Entry::getKey).findFirst().orElse(null);
            if (trial == null && gadget != exit && site == null) return false;
            if (player.getScene() != scene || !gadget.isInteractEnabled()
                    || player.getPosition().computeDistance(gadget.getPosition()) > 8) return true;
            if (request != null) {
                player.sendPacket(new PacketGadgetInteractRsp(gadget,
                        InteractType.InteractType_INTERACT_NONE, request.getOpType()));
                if (request.getOpTypeValue() != 0 || gadget.getGadgetId() == SWITCH) return true;
            }
            if (site != null) {
                startSite(scene, site);
                return true;
            }
            if (gadget == exit) {
                if (returnTo != null && scene.getWorld().transferPlayerToScene(player, 3, new Position(returnTo)))
                    leave(player);
                return true;
            }
            if (defeated || (selected != null && selected != trial)) return true;
            if (selected == null && blocked(scene, trial.group, trial.config())) return true;
            var from = new Position(player.getPosition());
            if (scene.getWorld().transferPlayerToScene(player, 3, new Position(ARRIVAL))) {
                selected = trial;
                returnTo = from;
                var achievements = player.getAchievements();
                if (achievements != null) {
                    int tier = trial.challenge.next(achievements);
                    if (tier != 0) attempts.put(player, new Attempt(tier));
                }
            }
            return true;
        }
    }
}
