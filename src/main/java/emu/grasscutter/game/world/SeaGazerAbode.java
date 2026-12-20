package emu.grasscutter.game.world;

import static emu.grasscutter.game.props.FightProperty.*;

import emu.grasscutter.game.entity.*;
import emu.grasscutter.game.entity.gadget.GadgetWorktop;
import emu.grasscutter.game.quest.enums.QuestState;
import emu.grasscutter.server.packet.send.PacketEntityFightPropUpdateNotify;
import emu.grasscutter.server.packet.send.PacketWorktopOptionNotify;
import java.util.WeakHashMap;

/** Client-only rock absorption and HP phase changes in Sea Gazer's abode. Lua owns quest progress. */
final class SeaGazerAbode {
    static final int SCENE = 20121;
    private static final int SEALS = 220121002;
    private static final int ACTIVATE = 1;
    private static final int PUSH = 98;

    // Single-player story domain. Do not keep a player or scene alive after leaving.
    private record Charge(int uid, int expires, boolean struck) {}
    private static final WeakHashMap<Scene, Charge> charges = new WeakHashMap<>();

    private SeaGazerAbode() {}

    private static boolean lighting(Scene scene) {
        var quest = scene.getHost().getQuestManager().getQuestById(1101309);
        return quest != null && quest.getState() == QuestState.QUEST_STATE_UNFINISHED;
    }

    private static boolean lamp(EntityGadget g) {
        return g.getGroupId() == SEALS && g.getGadgetId() == 70330019
                && g.getConfigId() >= 2001 && g.getConfigId() <= 2003;
    }

    private static boolean source(EntityGadget g) {
        return g.getGroupId() == SEALS && g.getGadgetId() == 70330021
                && g.getConfigId() >= 2004 && g.getConfigId() <= 2006;
    }

    private static void option(EntityGadget g, int id, boolean enable) {
        if (!(g.getContent() instanceof GadgetWorktop w)) return;
        boolean changed = enable ? w.getWorktopOptions().add(id) : w.getWorktopOptions().remove(id);
        if (changed) g.getScene().broadcastPacket(new PacketWorktopOptionNotify(g));
    }

    private static void collect(Scene scene, boolean struck) {
        int now = scene.getSceneTime();
        int uid = scene.getHost().getUid();
        synchronized (charges) {
            var old = charges.get(scene);
            if (old == null || old.uid != uid || old.expires < now || struck)
                charges.put(scene, new Charge(uid, now + 20000, struck));
        }
    }

    private static boolean charged(Scene scene, boolean requireHit, boolean consume) {
        int now = scene.getSceneTime();
        int uid = scene.getHost().getUid();
        synchronized (charges) {
            var c = charges.get(scene);
            if (c == null || c.uid != uid || c.expires < now || (requireHit && !c.struck)) return false;
            if (consume) charges.remove(scene);
            return true;
        }
    }

    private static void deliver(EntityGadget g, boolean automatic) {
        var scene = g.getScene();
        synchronized (g) {
            if (g.getState() != 0 || !lighting(scene)
                    || scene.getHost().getPosition().computeDistance(g.getPosition()) > 3.5
                    || !charged(scene, automatic, true)) return;
            option(g, ACTIVATE, false);
            g.updateState(201);
        }
    }

    static void tick(Scene scene) {
        if (scene.getId() != SCENE || scene.getHost().getScene() != scene) return;
        var pos = scene.getHost().getPosition();
        boolean lighting = lighting(scene);
        for (var entity : scene.getEntities().values()) {
            if (!(entity instanceof EntityGadget g)) continue;
            // Some clients only show the star locally. Visiting the rock then using the
            // lantern provides a manual delivery even when the break event was lost.
            if (lighting && source(g) && pos.computeDistance(g.getPosition()) <= 2.5)
                collect(scene, false);
            if (lamp(g)) {
                boolean ready = lighting && g.getState() == 0 && charged(scene, false, false);
                option(g, ACTIVATE, ready);
                if (ready && pos.computeDistance(g.getPosition()) <= 3) deliver(g, true);
            }
            if (AbodeBlocks.isBlock(g)) option(g, PUSH, true);
            if (core(g) != 0) prepareCore(g);
            // Lamp_Post normally runs ExecuteGadgetLua(203) after its two-second effect.
            // Allow the client to finish first. Only the second lamp awards the Lua chest.
            if (g.getGroupId() == 220121005 && g.getConfigId() == 5004 && g.getGadgetId() == 70710006
                    && g.getState() == 201 && scene.getSceneTimeSeconds() - g.getTicksSinceChange() >= 3
                    && scene.getEntityByConfigId(5001, 220121005) == null) {
                g.updateState(203);
            }
        }
    }

    static boolean select(EntityGadget g, int option) {
        var scene = g.getScene();
        if (scene.getId() != SCENE || scene.getHost().getScene() != scene
                || !(g.getContent() instanceof GadgetWorktop w)
                || !w.getWorktopOptions().contains(option)) return false;
        if (option == ACTIVATE && lamp(g)) {
            deliver(g, false);
            return true;
        }
        if (option == PUSH && AbodeBlocks.isBlock(g)) {
            AbodeBlocks.push(g, scene.getHost().getPosition());
            return true;
        }
        return false;
    }

    private static int core(EntityGadget g) {
        int n = switch (g.getGadgetId()) {
            case 70290254 -> 6;
            case 70290296 -> 7;
            case 70290297 -> 10;
            default -> 0;
        };
        return n != 0 && g.getGroupId() == 220121000 + n && g.getConfigId() == n * 1000 + 10
                ? n : 0;
    }

    private static void setHp(EntityGadget g, float hp) {
        g.setFightProperty(FIGHT_PROP_CUR_HP, hp);
        g.getScene().broadcastPacket(new PacketEntityFightPropUpdateNotify(g, FIGHT_PROP_CUR_HP));
    }

    private static void prepareCore(EntityGadget g) {
        synchronized (g) {
            float max = g.getFightProperty(FIGHT_PROP_MAX_HP);
            if (max > 0 && Float.isFinite(max) && !Float.isFinite(g.getFightProperty(FIGHT_PROP_CUR_HP)))
                setHp(g, max);
        }
    }

    // Each exposed phase is followed by a fresh monster wave. Never let a single hit
    // cross two thresholds, even if its damage exceeds the entire core's HP.
    static int floorPercent(int core, int state) {
        return switch (core) {
            case 6 -> state == 102 ? 0 : -1;
            case 7 -> state == 102 ? 50 : state == 104 ? 0 : -1;
            case 10 -> state == 102 ? 66 : state == 104 ? 33 : state == 202 ? 0 : -1;
            default -> -1;
        };
    }

    static boolean hit(EntityGadget g, int attacker, float amount) {
        var scene = g.getScene();
        if (scene.getId() != SCENE) return false;
        int core = core(g);
        if (core == 0 && !source(g) && g.getGadgetId() != 70330022 && !lamp(g)) return false;
        if (scene.getHost().getScene() != scene || scene.getEntityById(g.getId()) != g
                || scene.getEntityById(attacker) instanceof EntityMonster) return true;
        if (core == 0) {
            if (!lighting(scene)) return true;
            if (lamp(g)) deliver(g, false);
            else if (scene.getHost().getPosition().computeDistance(g.getPosition()) <= 6)
                collect(scene, true);
            return true;
        }
        synchronized (g) {
            int floor = floorPercent(core, g.getState());
            if (floor < 0 || !Float.isFinite(amount) || amount <= 0 || scene.getEntityById(g.getId()) != g)
                return true;
            prepareCore(g);
            float hp = g.getFightProperty(FIGHT_PROP_CUR_HP);
            float min = g.getFightProperty(FIGHT_PROP_MAX_HP) * floor / 100f;
            if (hp <= 0 || !Float.isFinite(hp)) return true;
            float next = Math.max(min, hp - amount);
            if (next == min && floor > 0) g.updateState(floor == 33 ? 201 : 103);
            setHp(g, next);
            if (next == 0) scene.killEntity(g, attacker);
        }
        return true;
    }
}
