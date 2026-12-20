package emu.grasscutter.game.dungeons.challenge;

import emu.grasscutter.game.dungeons.challenge.trigger.GuardTrigger;
import emu.grasscutter.game.entity.*;
import emu.grasscutter.game.world.Scene;
import emu.grasscutter.scripts.data.SceneGroup;
import emu.grasscutter.server.packet.send.PacketChallengeDataNotify;
import java.util.*;

/** Turning Point uses three concurrent guard objectives and one Lua settlement. */
public final class TurningPointDefense extends WorldChallenge {
    public static final int GROUP = 201051003;
    public static final int INDEX = 110100;
    private final Map<Integer, WorldChallenge> guards = new LinkedHashMap<>();
    private boolean credited;

    public TurningPointDefense(Scene scene, SceneGroup group, int seconds) {
        super(scene, group, INDEX, INDEX, List.of(seconds), seconds, 3, List.of());
    }

    public synchronized int attach(int index, int id, int[] args) {
        if (inProgress() || args.length != 4 || args[1] != GROUP || index != id
                || index < INDEX + 1 || index > INDEX + 3 || args[2] < 3035 || args[2] > 3037
                || guards.containsKey(args[2])) return 1;
        guards.put(args[2], new WorldChallenge(getScene(), getGroup(), id, index,
                Arrays.stream(args).boxed().toList(), args[0], 1, List.of(new GuardTrigger(args[2]))));
        return 0;
    }

    @Override
    public synchronized void start() {
        if (inProgress() || guards.size() != 3) return;
        super.start();
        if (inProgress()) guards.values().forEach(WorldChallenge::start);
    }

    public static boolean isBallistaChallenge(WorldChallenge challenge) {
        return challenge.getGroup() != null && challenge.getGroup().id == GROUP
                && challenge.getChallengeIndex() > INDEX && challenge.getChallengeIndex() <= INDEX + 3;
    }

    public boolean isDefending(EntityBaseGadget gadget) {
        return inProgress() && gadget.getGroupId() == GROUP && guards.containsKey(gadget.getConfigId());
    }

    @Override
    public synchronized void onGadgetDamage(EntityGadget gadget) {
        var child = guards.get(gadget.getConfigId());
        if (!inProgress() || child == null || gadget.getGroupId() != GROUP) return;
        child.setGuardEntity(gadget);
        if (child.getGuardEntityHpPercent() == 0) {
            getScene().broadcastPacket(new PacketChallengeDataNotify(child, 1, 0));
            fail();
        } else child.onGadgetDamage(gadget);
    }

    @Override
    public synchronized void onGadgetDeath(EntityGadget gadget) {
        if (gadget.getGroupId() == GROUP && guards.containsKey(gadget.getConfigId())) fail();
    }

    @Override
    public synchronized void onCheckTimeOut() {
        if (!inProgress()) return;
        for (var player : getScene().getPlayers()) {
            var team = player.getTeamManager();
            if (team != null && !team.getActiveTeam().isEmpty()
                    && team.getActiveTeam().stream().noneMatch(EntityAvatar::isAlive)) {
                fail();
                return;
            }
        }
        if (getScene().getSceneTimeSeconds() - getStartedAt() >= getTimeLimit()) done();
    }

    private void cleanup(boolean won) {
        var scripts = getScene().getScriptManager();
        scripts.cancelGroupTimers(GROUP);
        scripts.unloadMonsterTides(GROUP);
        for (var child : guards.values()) {
            if (won) child.finishSuccessQuiet();
            else child.abortQuiet();
        }
    }

    @Override
    public synchronized void done() {
        if (!inProgress()) return;
        cleanup(true);
        super.done();
    }

    @Override
    public synchronized void fail() {
        if (!inProgress()) return;
        cleanup(false);
        super.fail();
    }

    /** Both event23 and CHALLENGE_SUCCESS in the installed Lua award the same progress key. */
    public synchronized boolean claimProgress() {
        if (inProgress() || !isSuccess() || credited) return false;
        credited = true;
        return true;
    }
}
