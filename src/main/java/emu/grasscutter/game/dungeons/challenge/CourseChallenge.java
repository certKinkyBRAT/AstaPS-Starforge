package emu.grasscutter.game.dungeons.challenge;

import emu.grasscutter.game.dungeons.challenge.enums.ChallengeEventMarkType;
import emu.grasscutter.game.dungeons.challenge.trigger.InTimeTrigger;
import emu.grasscutter.game.entity.EntityGadget;
import emu.grasscutter.game.world.Scene;
import emu.grasscutter.scripts.constants.EventType;
import emu.grasscutter.scripts.data.*;
import emu.grasscutter.server.packet.send.*;
import java.util.*;

/** Gliding and parkour share a timed parent, a finish region and optional coins. */
public final class CourseChallenge extends WorldChallenge {
    private final Map<Integer, WorldChallenge> children = new LinkedHashMap<>();
    private final Set<Integer> collected = new HashSet<>();
    private final boolean flight;
    private final int coinIndex;

    public static boolean supports(int group, int id) {
        return switch (group) {
            case 133001435, 133004365, 133101214, 133103577, 133104029, 133104761, 133107134 -> id == 2008;
            case 111102066, 133001080 -> id == 2010050;
            default -> false;
        };
    }

    public CourseChallenge(Scene scene, SceneGroup group, int id, int index, int seconds) {
        super(scene, group, id, index, List.of(seconds), seconds, 1, List.of(new InTimeTrigger(1)));
        flight = id == 2008;

        coinIndex = flight ? 2010 : 102;
    }

    public synchronized int attach(int index, int id, int[] args) {
        if (inProgress() || children.containsKey(index) || args == null
                || args.length < (flight ? 4 : 3)) return 1;
        boolean finish = index == (flight ? 2009 : 101) && id == (flight ? 2009 : 2010051);
        boolean coins = index == coinIndex && id == (flight ? 2010 : 2010052);
        if ((!finish && !coins) || args[flight ? 2 : 1] != (finish ? 666 : 888)) return 1;
        int goal = finish ? 1 : args[flight ? 3 : 2];
        if (goal <= 0) return 1;
        children.put(index, new WorldChallenge(getScene(), getGroup(), id, index,
                List.of(goal), 0, goal, List.of()));
        return 0;
    }

    public synchronized int mark(int index, int kind) {
        if (!flight) return 1;
        if (kind == ChallengeEventMarkType.FLIGHT_TIME.ordinal() && index == getChallengeIndex()) return 0;
        return kind == ChallengeEventMarkType.FLIGHT_GATHER_POINT.ordinal()
                && index == coinIndex && children.containsKey(index) ? 0 : 1;
    }

    @Override public synchronized void start() {
        if (inProgress() || children.size() != 2) return;
        super.start();
        if (!inProgress()) return;
        for (var child : children.values()) {
            child.setStartedAt(getStartedAt());
            child.setProgress(true);
            getScene().broadcastPacket(new PacketDungeonChallengeBeginNotify(child, getChallengeIndex()));
            getScene().broadcastPacket(new PacketChallengeDataNotify(child, 1, 0));
        }
    }

    public synchronized boolean collect(EntityGadget gadget) {
        if (!inProgress() || gadget.getGroupId() != getGroup().id
                || getScene().getEntityById(gadget.getId()) != gadget) return false;
        int type = gadget.getGadgetId();
        boolean coin = type == (flight ? 70360096 : 70220121);
        if (!coin && type != (flight ? 70360094 : 70220122)) return false;
        // Overlapping region triggers can reload a suite. Remove a respawn without scoring twice.
        if (!collected.add(gadget.getConfigId())) return true;
        if (coin) {
            var counter = children.get(coinIndex);
            int value = counter.increaseScore();
            getScene().broadcastPacket(new PacketChallengeDataNotify(counter, 1, value));
            if (!flight) getScene().getScriptManager().getVariables(getGroup().id).put("coin_counter", value);
        }
        return true;
    }

    public int coins() { return children.get(coinIndex).getScore().get(); }

    @Override public synchronized void onGroupTriggerDeath(SceneTrigger trigger, ScriptArgs event) {
        if (!inProgress() || event == null || event.type != EventType.EVENT_ENTER_REGION
                || event.group_id != getGroup().id || trigger.getCurrentGroup() != getGroup()
                || !"666".equals(trigger.getTag())) return;
        var finish = children.get(flight ? 2009 : 101);
        finish.increaseScore();
        getScene().broadcastPacket(new PacketChallengeDataNotify(finish, 1, 1));
        increaseScore();
        done();
    }

    @Override public synchronized void done() {
        if (!inProgress()) return;
        if (getScene().getSceneTimeSeconds() - getStartedAt() > getTimeLimit()) { fail(); return; }
        for (var child : children.values()) {
            if (child.getScore().get() >= child.getGoal()) child.finishSuccessQuiet();
            else child.abortQuiet();
        }
        super.done();
    }

    @Override public synchronized void fail() {
        if (!inProgress()) return;
        children.values().forEach(WorldChallenge::abortQuiet);
        super.fail();
    }
}
