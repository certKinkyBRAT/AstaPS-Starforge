package emu.grasscutter.game.quest;

import emu.grasscutter.game.entity.EntityGadget;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.ElementType;
import emu.grasscutter.game.quest.enums.QuestCond;
import emu.grasscutter.game.quest.enums.QuestContent;
import emu.grasscutter.game.world.Scene;
import emu.grasscutter.net.proto.VisionTypeOuterClass.VisionType;
import emu.grasscutter.scripts.constants.ScriptGadgetState;

/** Quest 418. The three camps can be loaded independently of the lake and of one another. */
public final class SwordCemetery {
    public static final int LAKE = 133001088;
    private static final int CHEST_GROUP = 133001109;
    private static final int CHEST = 1781;
    private static final int MASK = 910418;

    record Seal(int group, int config, int gadget, ElementType element, int barrier, int bit) {}

    private static final Seal[] SEALS = {
        new Seal(133001090, 1717, 70900007, ElementType.Fire, 1776, 1),
        new Seal(133001108, 1778, 70900008, ElementType.Electric, 1775, 2),
        new Seal(133001106, 3022, 70900009, ElementType.Ice, 1715, 4)
    };

    private SwordCemetery() {}

    static Seal find(int group, int config, int gadget) {
        for (var seal : SEALS)
            if (group == seal.group && config == seal.config && gadget == seal.gadget) return seal;
        return null;
    }

    private static int mask(Player host) {
        return host.getQuestGlobalVariables().getOrDefault(MASK, 0) & 7;
    }

    public static int remaining(Scene scene) {
        return 3 - Integer.bitCount(mask(scene.getHost()));
    }

    public static boolean skipBarrier(Scene scene, int group, int config) {
        if (group != LAKE || scene.getId() != 3) return false;
        for (var seal : SEALS)
            if (seal.barrier == config) return (mask(scene.getHost()) & seal.bit) != 0;
        return false;
    }

    public static int spawnState(Scene scene, int group, int config, int gadget, int state) {
        if (group == CHEST_GROUP && config == CHEST && state != ScriptGadgetState.ChestOpened)
            return remaining(scene) == 0
                    ? ScriptGadgetState.Default
                    : ScriptGadgetState.ChestLocked;
        var seal = find(group, config, gadget);
        if (seal != null && (mask(scene.getHost()) & seal.bit) != 0)
            return ScriptGadgetState.GearStart;
        return state;
    }

    public static boolean clientActivation(EntityGadget gadget, int param) {
        if (param != ScriptGadgetState.GearStart
                || find(gadget.getGroupId(), gadget.getConfigId(), gadget.getGadgetId()) == null)
            return false;
        if (gadget.getState() == ScriptGadgetState.Default)
            gadget.updateState(ScriptGadgetState.GearStart);
        return true;
    }

    public static boolean hit(EntityGadget target, ElementType element) {
        var seal = find(target.getGroupId(), target.getConfigId(), target.getGadgetId());
        if (seal == null) return false;
        // GearStop belongs to the camp/challenge. Never break the tablet with ordinary damage.
        if (target.getState() == ScriptGadgetState.Default && seal.element == element)
            target.updateState(ScriptGadgetState.GearStart);
        return true;
    }

    public static void activated(EntityGadget target) {
        if (target.getState() != ScriptGadgetState.GearStart) return;
        var seal = find(target.getGroupId(), target.getConfigId(), target.getGadgetId());
        if (seal == null) return;
        var scene = target.getScene();
        var host = scene.getHost();
        synchronized (host.getQuestGlobalVariables()) {
            int old = mask(host);
            if ((old & seal.bit) == 0) {
                host.getQuestGlobalVariables().put(MASK, old | seal.bit);
                progress(host, "13300108801");
                if ((old | seal.bit) == 7) progress(host, "jianzhong");
                host.save();
            }
        }
        refreshLake(scene);
    }

    public static boolean isLakeGroup(int group) {
        return group == LAKE || group == CHEST_GROUP;
    }

    /** A wall has no combat death sequence. Despawn every loaded copy, even on a replay. */
    public static void refreshLake(Scene scene) {
        if (scene.getId() != 3 || mask(scene.getHost()) == 0) return;
        synchronized (scene) {
            var walls = scene.getEntities().values().stream()
                    .filter(e -> e instanceof EntityGadget)
                    .filter(e -> skipBarrier(scene, e.getGroupId(), e.getConfigId()))
                    .toList();
            if (!walls.isEmpty()) scene.removeEntities(walls, VisionType.VisionType_VISION_REMOVE);
            if (remaining(scene) == 0
                    && scene.getEntityByConfigId(CHEST, CHEST_GROUP) instanceof EntityGadget chest
                    && chest.getState() == ScriptGadgetState.ChestLocked)
                chest.updateState(ScriptGadgetState.Default);
        }
    }

    private static void progress(Player host, String key) {
        if (host.getPlayerProgress().getCurrentProgress(key) > 0) return;
        host.getPlayerProgress().addToCurrentProgress(key, 1);
        host.getQuestManager().queueEvent(QuestCond.QUEST_COND_LUA_NOTIFY, key, 0);
        host.getQuestManager().queueEvent(QuestContent.QUEST_CONTENT_LUA_NOTIFY, key, 0);
    }
}
