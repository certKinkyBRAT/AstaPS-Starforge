package emu.grasscutter.game.world;

import emu.grasscutter.game.dungeons.challenge.WorldChallenge;
import emu.grasscutter.game.dungeons.challenge.trigger.InTimeTrigger;
import emu.grasscutter.game.entity.EntityGadget;
import emu.grasscutter.scripts.constants.ScriptGadgetState;
import emu.grasscutter.scripts.data.SceneGroup;
import emu.grasscutter.server.packet.send.PacketChallengeDataNotify;
import java.util.*;

/** Short replacement courses for the missing Windrest challenge suites. */
final class WindrestTrial extends WorldChallenge {
    static final int CENTER = 186005;
    // LevelDesign normal chest configs. 279 has only a creation marker.
    static final Map<Integer, Integer> TRIALS = Map.ofEntries(
            Map.entry(133004187, 187001), Map.entry(133009034, 34001),
            Map.entry(133009060, 60001), Map.entry(133009095, 95001),
            Map.entry(133009097, 97001), Map.entry(133009111, 111001),
            Map.entry(133009198, 198001), Map.entry(133009276, 276003),
            Map.entry(133009279, 279001), Map.entry(133009280, 280018),
            Map.entry(133009281, 281003));
    private final SceneGroupInstance instance;
    private final List<Position> course;
    private final Map<Integer, EntityGadget> targets = new HashMap<>();
    private EntityGadget marker;

    static boolean starter(int group, int id) {
        return TRIALS.containsKey(group) && (id >= 70350082 && id <= 70350084
                || id == 70360001 || id == 73046034);
    }

    static void prepare(SceneGroup group) {
        if (group.id == WindrestPeak.MONUMENTS) {
            var chest = group.gadgets.get(186001);
            if (chest == null || group.gadgets.size() != 1) return;
            for (int i = 0; i < 3; i++)
                WindrestPeak.add(group, 186002 + i, 70210059, offset(chest.pos, 6, i * 2 * Math.PI / 3));
            WindrestPeak.add(group, CENTER, 70210059, new Position(chest.pos).addZ(2));
            group.timeTrial = true;
            return;
        }
        int config = switch (group.id) {
            case 133004185 -> 185014;
            case 133004237 -> 237013;
            default -> TRIALS.getOrDefault(group.id, 0);
        };
        if (config == 0) return;
        var anchor = group.suites.getFirst().sceneGadgets.stream()
                .filter(g -> starter(group.id, g.gadget_id) || g.gadget_id == 70360008
                        || g.gadget_id == 73124014)
                .min(Comparator.comparingInt(g -> g.config_id)).orElse(null);
        if (anchor == null || anchor.pos == null) return;
        group.timeTrial = TRIALS.containsKey(group.id) || group.id == 133004237;
        if (group.gadgets.values().stream().anyMatch(g -> WindrestPeak.ordinary(g.gadget_id))) return;
        Position pos = group.id == 133004237 ? new Position(3024.04f, 248.27f, -185.1f)
                : new Position(anchor.pos).addX(1.8f);
        var chest = WindrestPeak.add(group, config, 70211012, pos);
        if (chest != null) chest.state = ScriptGadgetState.ChestLocked;
    }

    private static Position offset(Position origin, float radius, double angle) {
        return new Position(origin).addX((float) Math.cos(angle) * radius)
                .addZ((float) Math.sin(angle) * radius);
    }

    // Keep the fallback within the starter's terrain patch. A single visible marker
    // identifies the next checkpoint and cannot be collected again after a retry.
    static List<Position> course(int group, Position origin) {
        boolean rings = group == WindrestPeak.MONUMENTS;
        int count = rings ? 25 : 6 + group % 4;
        var points = new ArrayList<Position>();
        for (int i = 0; i < count; i++) {
            double angle = group % 6 + (group % 2 == 0 ? 1 : -1) * i * Math.PI / 4;
            points.add(offset(origin, rings ? 7 : 4 + i % 2, angle).addY(1.0f));
        }
        return points;
    }

    private WindrestTrial(Scene scene, SceneGroupInstance instance, List<Position> points, int seconds) {
        super(scene, instance.getLuaGroup(), points.isEmpty() ? 201 : 77, 666,
                List.of(seconds, 2, 999, points.isEmpty() ? 5 : points.size()),
                seconds, points.isEmpty() ? 5 : points.size(), List.of(new InTimeTrigger(1)));
        this.instance = instance;
        course = points;
    }

    // The five elevated port targets have no operator. The first hit starts the clock.
    static void shoot(Scene scene, SceneGroupInstance instance, EntityGadget target) {
        synchronized (scene) {
            if (WindrestPeak.done(instance) || instance.getGroupId() != 133004237
                    || target.getGroupId() != instance.getGroupId() || target.getGadgetId() != 73124014
                    || scene.getEntityById(target.getId()) != target) return;
            if (!TimeTrial.busy(scene)) {
                var run = new WindrestTrial(scene, instance, List.of(), 45);
                scene.setChallenge(run);
                run.start();
            }
            if (!(scene.getChallenge() instanceof WindrestTrial run) || run.instance != instance
                    || !run.inProgress()) return;
            run.onCheckTimeOut();
            if (!run.inProgress() || run.targets.putIfAbsent(target.getConfigId(), target) != null) return;
            target.updateState(ScriptGadgetState.GearStart);
            int score = run.increaseScore();
            scene.broadcastPacket(new PacketChallengeDataNotify(run, 2, score));
            if (score == run.getGoal()) run.done();
        }
    }

    static boolean start(Scene scene, SceneGroupInstance instance, Position pos) {
        synchronized (scene) {
            int group = instance.getGroupId();
            boolean rings = group == WindrestPeak.MONUMENTS;
            if ((!rings && !TRIALS.containsKey(group)) || !instance.getLuaGroup().timeTrial
                    || TimeTrial.busy(scene) || WindrestPeak.done(instance)) return false;
            var run = new WindrestTrial(scene, instance, course(group, pos), rings ? 100 : 45);
            scene.setChallenge(run);
            run.start();
            if (!run.inProgress()) return false;
            run.next();
            return true;
        }
    }

    private void next() {
        int index = getScore().get();
        marker = new EntityGadget(getScene(), getGroup().id == WindrestPeak.MONUMENTS ? 70360024 : 70290150,
                course.get(index).clone());
        marker.setGroupId(getGroup().id);
        marker.setConfigId(990000 + index);
        marker.setBlockId(getGroup().block_id);
        getScene().addEntity(marker);
    }

    private void clear() {
        targets.values().forEach(g -> g.updateState(ScriptGadgetState.Default));
        targets.clear();
        if (marker != null) getScene().removeEntity(marker);
        marker = null;
    }

    void move(Position from, Position to) {
        synchronized (getScene()) {
            if (!inProgress() || marker == null || getScene().getChallenge() != this
                    || !TimeTrial.touches(from, to, marker.getPosition())) return;
            if (getScene().getSceneTimeSeconds() - getStartedAt() > getTimeLimit()) {
                fail();
                return;
            }
            clear();
            int score = increaseScore();
            getScene().broadcastPacket(new PacketChallengeDataNotify(this, 2, score));
            if (score == getGoal()) done();
            else next();
        }
    }

    @Override public void done() {
        synchronized (getScene()) {
            if (!inProgress() || getScore().get() != getGoal()) return;
            super.done();
            if (isSuccess()) WindrestPeak.finish(getScene(), instance);
        }
    }

    @Override public void fail() {
        synchronized (getScene()) {
            clear();
            super.fail();
        }
    }

    @Override public void abortQuiet() {
        synchronized (getScene()) {
            clear();
            super.abortQuiet();
        }
    }
}
