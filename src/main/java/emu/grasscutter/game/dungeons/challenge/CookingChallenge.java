package emu.grasscutter.game.dungeons.challenge;

import emu.grasscutter.game.dungeons.challenge.trigger.InTimeTrigger;
import emu.grasscutter.game.entity.EntityGadget;
import emu.grasscutter.game.entity.gadget.platform.ConfigRoute;
import emu.grasscutter.game.props.ElementType;
import emu.grasscutter.game.world.*;
import emu.grasscutter.scripts.constants.ScriptGadgetState;
import emu.grasscutter.scripts.data.SceneGroup;
import emu.grasscutter.server.packet.send.PacketServerGlobalValueChangeNotify;
import java.util.List;

/** Cloud Retainer's three stoves. A single flame offsets the cooling of all three pots. */
public final class CookingChallenge extends WorldChallenge {
    private final int[] temperatures = {50, 50, 50};
    private final int[] unsafe = new int[3];
    private final int base;
    private int heated = 1, lastPlate = -1, elapsed;

    public static boolean supports(int group) {
        return group == 111101148 || group == 111101164 || group == 111101184;
    }

    public CookingChallenge(Scene scene, SceneGroup group, int index, int seconds) {
        super(scene, group, 245, index, List.of(seconds, 1), seconds, 1, List.of(new InTimeTrigger(1)));
        base = group.id % 1000 * 1000;
    }

    private EntityGadget gadget(int offset) {
        var e = getScene().getEntityByConfigId(base + offset, getGroup().id);
        return e instanceof EntityGadget g ? g : null;
    }

    @Override public synchronized void start() {
        super.start();
        if (!inProgress()) return;
        for (int i = 0; i < 3; i++) {
            var pot = gadget(i + 4);
            if (pot == null) { fail(); return; }
            pot.updateState(ScriptGadgetState.GearStart);
            setHeat(i, 50);
        }
        indicate();
    }

    private void indicate() {
        var vars = getScene().getScriptManager().getVariables(getGroup().id);
        vars.put("curPos", heated + 1);
        for (int i = 0; i < 3; i++) vars.put("oven" + (char) ('A'+i) + "TempDirection", i == heated ? 1 : 2);
    }

    private void setHeat(int i, int value) {
        temperatures[i] = Math.clamp(value, 0, 100);
        var pot = gadget(i + 4);
        if (pot == null) return;
        getScene().getScriptManager().getVariables(getGroup().id)
                .put("oven" + (char) ('A'+i) + "Temp", temperatures[i]);
        getScene().broadcastPacket(new PacketServerGlobalValueChangeNotify(
                pot, "SGV_Thermometer_Value", temperatures[i]));
    }

    public synchronized void move(Position pos) {
        onCheckTimeOut();
        if (!inProgress()) return;
        int plate = -1;
        double nearest = 1.15;
        for (int i = 0; i < 2; i++) {
            var button = gadget(i + 1);
            if (button == null) continue;
            double distance = pos.computeDistance(button.getPosition());
            if (distance <= nearest) { plate = i; nearest = distance; }
        }
        if (plate == lastPlate) return;
        if (lastPlate >= 0 && gadget(lastPlate+1) != null)
            gadget(lastPlate+1).updateState(ScriptGadgetState.Default);
        lastPlate = plate;
        if (plate < 0) return;
        gadget(plate+1).updateState(ScriptGadgetState.GearStart);
        shift(plate == 0 ? -1 : 1);
    }

    private void shift(int direction) {
        int next = heated + direction;
        if (next < 0 || next > 2) return;
        // Routes in order: middle-left, left-middle, middle-right, right-middle.
        int[] routes = switch (getGroup().id) {
            case 111101148 -> new int[]{77,78,79,80};
            case 111101164 -> new int[]{92,89,90,91};
            default -> new int[]{87,84,85,86};
        };
        var stove = gadget(3);
        if (stove != null && stove.getMetaGadget() != null) {
            stove.stopPlatform();
            var route = new ConfigRoute(stove.getMetaGadget());
            route.setRouteId(110100000 + routes[next == 0 ? 0 : next == 2 ? 2 : heated == 0 ? 1 : 3]);
            route.setStartIndex(0);
            route.setStarted(false);
            stove.setRouteConfig(route);
            stove.startPlatform();
        }
        heated = next;
        indicate();
    }

    public synchronized void hit(int config, ElementType element) {
        onCheckTimeOut();
        int i = config - base - 4;
        if (!inProgress() || i < 0 || i >= 3) return;
        if (element == ElementType.Fire) setHeat(i, temperatures[i] + 10);
        if (element == ElementType.Water || element == ElementType.Ice) setHeat(i, temperatures[i] - 10);
    }

    @Override public synchronized void onCheckTimeOut() {
        if (!inProgress()) return;
        int seconds = getScene().getSceneTimeSeconds() - getStartedAt();
        while (elapsed < seconds && elapsed < getTimeLimit()) {
            elapsed++;
            for (int i = 0; i < 3; i++) {
                setHeat(i, temperatures[i] + (i == heated ? 2 : -1));
                unsafe[i] = temperatures[i] < 20 || temperatures[i] > 80 ? unsafe[i]+1 : 0;
                if (unsafe[i] >= 5) { fail(); return; }
            }
        }
        if (elapsed == getTimeLimit()) { increaseScore(); done(); }
    }

    @Override protected boolean survivedDeadline() { return elapsed == getTimeLimit(); }

    private void reset() {
        if (heated != 1) shift(1 - heated);
        for (int i = 0; i < 3; i++) {
            var pot = gadget(i+4);
            if (pot != null) pot.updateState(ScriptGadgetState.Default);
            setHeat(i, 50);
        }
        if (lastPlate >= 0 && gadget(lastPlate+1) != null)
            gadget(lastPlate+1).updateState(ScriptGadgetState.Default);
    }

    @Override public synchronized void fail() { if (inProgress()) { reset(); super.fail(); } }
    @Override public synchronized void done() { if (inProgress()) { reset(); super.done(); } }
}
