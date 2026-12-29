package emu.grasscutter.game.world;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import emu.grasscutter.data.GameData;
import emu.grasscutter.game.entity.*;
import emu.grasscutter.game.player.Player;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Compact replacement courses for the placement-only export. No simulated gallery completion. */
final class NatlanCourses {
    record Course(int duration, int[] scores) {
        int rank(int seconds) {
            if (seconds < 0 || seconds >= duration) return 0;
            if (scores.length == 0) return 1;
            int points = scores[0] + (int) ((scores[scores.length - 1] - scores[0])
                    * Math.min(1d, 1.5 * (duration - seconds) / duration));
            int rank = 0;
            for (int threshold : scores) if (points >= threshold) rank++;
            return Math.min(3, rank);
        }
    }

    // Gallery.duration and NatlanStylizeChallenge.scoreLevelList, keyed by scene group.
    static final Map<Integer, Course> WARRIORS;
    static {
        try (var reader = new InputStreamReader(Objects.requireNonNull(
                NatlanCourses.class.getResourceAsStream("/natlan-courses.json")), StandardCharsets.UTF_8)) {
            WARRIORS = new Gson().fromJson(reader, new TypeToken<Map<Integer, Course>>() {}.getType());
        } catch (java.io.IOException ex) {
            throw new ExceptionInInitializerError(ex);
        }
    }

    static boolean starter(int id) {
        return id == 70350082 || id == 70350083 || id == 70350084 || id == 70350093;
    }

    private volatile EntityGadget start;
    private final Set<Integer> remaining = new HashSet<>();
    private int began;
    private Course course;
    private boolean reached;
    private final Set<EntityMonster> guards = new HashSet<>();

    boolean isTarget(EntityGadget gadget) {
        var marker = start;
        if (marker == null || marker.getGroupId() != gadget.getGroupId()) return false;
        var plan = NatlanLocks.PLANS.get(marker.getGroupId());
        return plan != null && plan.targets() != null && plan.targets().contains(gadget.getConfigId());
    }

    void credit(Player host, EntityGadget target) {
        if (!isTarget(target) || target.getScene().getEntityById(target.getId()) != target
                || !remaining.remove(target.getConfigId())) return;
        reached = remaining.isEmpty();
        host.dropMessage(reached ? "All targets found. Return to the marker."
                : "Targets left: " + remaining.size());
    }

    boolean begin(Player player, EntityGadget marker) {
        var scene = marker.getScene();
        if (start != null || TimeTrial.busy(scene)) return false;
        var group = marker.getGroupId();
        var plan = NatlanLocks.PLANS.get(group);
        remaining.clear();
        if (plan != null && plan.targets() != null) remaining.addAll(plan.targets());
        course = WARRIORS.getOrDefault(group, new Course(remaining.isEmpty() ? 60 : 120, new int[0]));
        boolean fight = marker.getGadgetId() == 70350082 || group == 133509316
                || group == 133509317 || group == 133509318;
        var data = GameData.getMonsterDataMap().get(25500101);
        if (fight && data == null) return false;
        start = marker;
        began = scene.getSceneTimeSeconds();
        reached = fight;
        if (fight) {
            for (int i = -1; i <= 1; i++) {
                var pos = new Position(marker.getPosition()).addX(i * 2f).addZ(3);
                var guard = new EntityMonster(scene, data, pos, new Position(),
                        Math.clamp(player.getWorldLevel() * 8 + 12, 12, 90)) {
                    @Override public boolean isQuestEncounter() { return true; }
                    @Override public void onDeath(int killerId) {
                        super.onDeath(killerId);
                        synchronized (scene) {
                            guards.remove(this);
                        }
                    }
                };
                guards.add(guard);
                scene.addEntity(guard);
            }
        }
        String goal = !remaining.isEmpty() ? plan.hint() + " (" + remaining.size() + ") and return"
                : fight ? "Defeat the three warriors and return" : "Travel 30 m away and return";
        player.dropMessage(goal
                + " to the challenge marker within " + course.duration + " seconds.");
        return true;
    }

    void tick(Scene scene) {
        if (start == null) return;
        var host = scene.getHost();
        int elapsed = scene.getSceneTimeSeconds() - began;
        var active = host.getTeamManager().getCurrentAvatarEntity();
        double distance = host.getPosition().computeDistance(start.getPosition());
        int rank = course.rank(elapsed);
        if (rank == 0 || host.getScene() != scene || active == null || !active.isAlive()
                || distance > 110 || scene.getEntityById(start.getId()) != start
                || guards.stream().anyMatch(g -> scene.getEntityById(g.getId()) != g)) {
            for (var guard : guards) scene.removeEntity(guard);
            guards.clear();
            start = null;
            if (host.getScene() == scene) host.dropMessage("Challenge ended. Return to the marker to retry.");
            return;
        }
        if (!remaining.isEmpty()) {
            for (int config : List.copyOf(remaining)) {
                var entity = scene.getEntityByConfigId(config, start.getGroupId());
                if (entity instanceof EntityGadget g && host.getPosition().computeDistance(g.getPosition()) <= 4)
                    credit(host, g);
            }
        } else if (!reached && distance >= 30) {
            reached = true;
            host.dropMessage("Checkpoint reached! Return to the challenge marker.");
        }
        if (!reached || distance > 5 || !guards.isEmpty()) return;
        var instance = scene.getScriptManager().getGroupInstanceById(start.getGroupId());
        start = null;
        if (instance == null) return;
        if (instance.getGroupId() == NatlanLocks.ARENA)
            rank = Math.min(3, instance.getCachedVariables().getOrDefault("ntBest", 0) + 1);
        NatlanExploration.finish(scene, instance, rank);
        if (instance.getGroupId() == NatlanLocks.ARENA && rank < 3)
            host.dropMessage("Round " + rank + " cleared! Use the marker again for the next chest.");
        else host.dropMessage("Challenge complete in " + elapsed + "s. Reward tier " + rank + ".");
    }
}
