/*
 * Decompiled with CFR 0.152.
 */
package emu.grasscutter.game.ability;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.data.GameData;
import emu.grasscutter.game.entity.EntityAvatar;
import emu.grasscutter.game.entity.GameEntity;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.FightProperty;
import emu.grasscutter.net.proto.PropChangeReasonOuterClass;
import emu.grasscutter.server.packet.send.PacketAvatarFightPropUpdateNotify;
import emu.grasscutter.server.packet.send.PacketCanUseSkillNotify;
import emu.grasscutter.server.packet.send.PacketEntityFightPropChangeReasonNotify;
import emu.grasscutter.server.packet.send.PacketEntityFightPropUpdateNotify;
import emu.grasscutter.server.packet.send.PacketServerGlobalValueChangeNotify;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

public final class SkirkCunningBridge {
    private static final int SKIRK_E_TAP = 11142;
    private static final int SKIRK_E_HOVER = SkirkCunningHelper.ELEMENTAL_SKILL_ALT_ID;
    private static final int SKIRK_Q_BURST = 11145;
    private static final float MIN_E_GAIN = 35.0f;
    private static final float MAX_E_GAIN = 65.0f;
    private static final long AUTH_WINDOW_MS = 1500L;
    private static final long BIG_GAIN_DEDUP_MS = 180L;
    private static final long E_GAIN_MERGE_MS = 900L;
    private static final long TAP_DEDUP_MS = 200L;
    private static final long E_ZERO_GUARD_MS = 250L;
    private static final float DRAIN_PER_TICK = 1.4f;
    private static final long DRAIN_INTERVAL_MS = 200L;
    private static final long TAP_DRAIN_DURATION_MS = 12500L;
    private static final long HOVER_FOLLOWUP_MS = 1500L;
    private static final long DRAIN_ARM_DELAY_MS = 100L;
    private static final long BURST_PAUSE_MS = 5000L;
    private static final long BURST_ECHO_GUARD_MS = 1200L;
    private static final long BURST_COMBO_WINDOW_MS = 3500L;
    private static final String BAR_GV_KEY = "_ABILITY_Avatar_SkirkNew_ElementalArt_Bar";
    private static final String TRANSFORM_FLAG_KEY =
            "_ABILITY_SkirkNew_ElementalArt_Transform_Flag";
    private static final int MODE_NONE = 0;
    private static final int MODE_HOVER = 1;
    private static final int MODE_SEVEN_FLASH = 2;
    private static final String LEGACY_AUTH_MS_KEY = "_SERVER_SkirkEAuthMs";
    private static final String LEGACY_BIG_GAIN_MS_KEY = "_SERVER_SkirkBigGainMs";
    private static final String LEGACY_E_CAST_MS_KEY = "_SERVER_SkirkECastMs";
    private static final String LEGACY_E_CAST_SKILL_KEY = "_SERVER_SkirkECastSkill";
    private static final int TS_E_CAST = 0;
    private static final int TS_AUTH = 1;
    private static final int TS_BIG_GAIN = 2;
    private static final int TS_LAST_GAIN = 3;
    private static final int TS_LAST_DRAIN = 4;
    private static final int TS_DRAIN_UNTIL = 5;
    private static final int TS_BURST_PAUSE_UNTIL = 6;
    private static final int TS_DRAIN_ARM_UNTIL = 7;
    private static final int TS_BURST_CAST = 8;
    private static final int TS_LAST_TAP_E = 9;
    private static final int TS_DRAIN_FIRST_ACTIVE = 10;
    private static final int TS_NEXT_BURST_ALLOWED = 11;
    private static final ConcurrentHashMap<Integer, long[]> TIMESTAMPS = new ConcurrentHashMap();
    private static final ConcurrentHashMap<Integer, Integer> E_CAST_SKILLS =
            new ConcurrentHashMap();
    private static final ConcurrentHashMap<Integer, Integer> E_MODES = new ConcurrentHashMap();
    private static final ConcurrentHashMap<Integer, ScheduledFuture<?>> DRAIN_TASKS =
            new ConcurrentHashMap();
    private static final ConcurrentHashMap<Integer, Integer> DRAIN_PLAYER_UID =
            new ConcurrentHashMap();

    /**
     * Serializes bar writes; ability actions run on a thread pool and concurrent +8 absorbs
     * otherwise race.
     */
    private static final ConcurrentHashMap<Integer, Object> BAR_LOCKS = new ConcurrentHashMap();

    private static final ScheduledExecutorService DRAIN_SCHEDULER =
            Executors.newSingleThreadScheduledExecutor(runnable -> {
                Thread thread = new Thread(runnable, "SkirkSevenFlashDrain");
                thread.setDaemon(true);
                return thread;
            });

    private SkirkCunningBridge() {}

    public static void onEnterScene(Player player, EntityAvatar entityAvatar) {
        if (player == null || entityAvatar == null || !NyxHelper.isSkirkEntity(entityAvatar)) {
            return;
        }
        SkirkCunningBridge.clearLegacyTimestampGvs(entityAvatar);
        SkirkCunningBridge.clearSession(entityAvatar.getId());
        SkirkCunningBridge.resetBarGv(player, entityAvatar);
        SkirkCunningBridge.syncBar(player, entityAvatar, 0.0f);
    }

    public static void onAvatarActive(Player player, EntityAvatar entityAvatar) {
        if (player == null || entityAvatar == null || !NyxHelper.isSkirkEntity(entityAvatar)) {
            return;
        }
        SkirkCunningBridge.clearLegacyTimestampGvs(entityAvatar);
        SkirkCunningBridge.clearSession(entityAvatar.getId());
        SkirkCunningBridge.resetBarGv(player, entityAvatar);
        float f = SkirkCunningBridge.safeNyx(entityAvatar);
        float f2 = SkirkCunningBridge.safeSpecial(entityAvatar);
        float f3 = Math.max(f, f2);
        if (f3 > 0.01f) {
            SkirkCunningBridge.syncBar(player, entityAvatar, f3);
            Grasscutter.getLogger()
                    .debug(
                            "Skirk onAvatarActive keep cunning="
                                    + f3
                                    + " (nyx="
                                    + f
                                    + ", special="
                                    + f2
                                    + ")");
        }
    }

    public static void onESkillUiSync(Player player, EntityAvatar entityAvatar, int n) {
        if (player == null || entityAvatar == null || !NyxHelper.isSkirkEntity(entityAvatar)) {
            return;
        }
        if (n != 11142 && n != SKIRK_E_HOVER) {
            return;
        }
        if (n == SKIRK_E_HOVER && SkirkCunningHelper.isInSevenPhaseFlash(entityAvatar)) {
            Grasscutter.getLogger()
                    .debug("Skirk ignore hold skill during Seven-Phase Flash");
            return;
        }
        SkirkCunningBridge.refreshHoverSession(entityAvatar);
        if (!SkirkCunningBridge.markESkillCast(entityAvatar, n)) {
            Grasscutter.getLogger().debug("Skirk E skip merge (skill=" + n + ")");
            return;
        }
        long l = System.currentTimeMillis();
        long[] lArray = SkirkCunningBridge.timestamps(entityAvatar);
        lArray[1] = l;
        lArray[3] = l;
        SkirkCunningBridge.markBigGain(entityAvatar);
        if (n == SKIRK_E_HOVER) {
            SkirkCunningBridge.enterHoverMode(player, entityAvatar, l);
        } else {
            SkirkCunningBridge.onTapSkillStart(player, entityAvatar, l);
        }
        float f = SkirkCunningBridge.effectiveCunning(entityAvatar);
        float f2 = SkirkCunningBridge.eSkillGain(entityAvatar);
        float f3 = NyxHelper.clampNyx(entityAvatar, f + f2);
        SkirkCunningBridge.syncBar(player, entityAvatar, f3);
        SkirkCunningBridge.alignNyxGv(entityAvatar, f3);
        int n2 = E_MODES.getOrDefault(entityAvatar.getId(), 0);
        Grasscutter.getLogger()
                .debug(
                        "Skirk E gain now="
                                + f3
                                + " (skill="
                                + n
                                + ", +="
                                + f2
                                + ", was="
                                + f
                                + ", mode="
                                + SkirkCunningBridge.modeName(n2)
                                + ", drainOnQ="
                                + (n == 11142 && n2 != 1)
                                + ")");
    }

    private static void refreshHoverSession(EntityAvatar entityAvatar) {
        if (E_MODES.getOrDefault(entityAvatar.getId(), 0) != 1) {
            return;
        }
        Float f = entityAvatar.getGlobalAbilityValues().get(TRANSFORM_FLAG_KEY);
        if (f == null || f.floatValue() <= 0.01f) {
            E_MODES.put(entityAvatar.getId(), 0);
            Grasscutter.getLogger().debug("Skirk hover session ended (Transform_Flag=0)");
        }
    }

    private static void enterHoverMode(Player player, EntityAvatar entityAvatar, long l) {
        E_MODES.put(entityAvatar.getId(), 1);
        SkirkCunningBridge.deactivateDrain(entityAvatar);
        SkirkCunningBridge.setBarGv(player, entityAvatar, 1.0f);
        Grasscutter.getLogger().debug("Skirk mode=HOVER (11146), drain disabled for hover session");
    }

    private static void onTapSkillStart(Player player, EntityAvatar entityAvatar, long l) {
        long[] lArray = SkirkCunningBridge.timestamps(entityAvatar);
        lArray[9] = l;
        if (SkirkCunningBridge.wasRecentBurstCast(entityAvatar)) {
            Grasscutter.getLogger().debug("Skirk E tap (burst combo echo, no drain arm)");
            return;
        }
        if (E_MODES.getOrDefault(entityAvatar.getId(), 0) == 1) {
            Grasscutter.getLogger().debug("Skirk 11142 during hover session, no drain");
            return;
        }
        E_MODES.put(entityAvatar.getId(), 0);
        SkirkCunningBridge.deactivateDrain(entityAvatar);
        Grasscutter.getLogger().debug("Skirk tap E: cunning gained, drain waits for Q combo");
    }

    public static void onBurstSkill(Player player, EntityAvatar avatar) {
        onBurstSkill(player, avatar, SKIRK_Q_BURST);
    }

    public static void onBurstSkill(Player player, EntityAvatar avatar, int skillId) {
        if (player == null || avatar == null || !NyxHelper.isSkirkEntity(avatar)) {
            return;
        }
        synchronized (barLock(avatar.getId())) {
            applyBurst(player, avatar, skillId);
        }
    }

    private static void applyBurst(Player player, EntityAvatar avatar, int skillId) {
        long now = System.currentTimeMillis();
        long[] state = timestamps(avatar);
        if (now < state[TS_NEXT_BURST_ALLOWED]
                || now - state[TS_BURST_CAST] < BURST_ECHO_GUARD_MS) {
            return;
        }
        int mode = E_MODES.getOrDefault(avatar.getId(), MODE_NONE);
        long lastTap = state[TS_LAST_TAP_E];
        boolean tapCombo = mode != MODE_HOVER
                && lastTap > 0L && now - lastTap < BURST_COMBO_WINDOW_MS;
        boolean drainScheduled = isDrainScheduled(avatar);
        boolean flashBurst = skillId == SkirkCunningHelper.BURST_SKILL_ALT_ID
                || drainScheduled
                || tapCombo
                || mode != MODE_HOVER && SkirkCunningHelper.isInSevenPhaseFlash(avatar);
        state[TS_BURST_CAST] = now;
        if (flashBurst) {
            // Havoc: Extinction shares the Burst cooldown and preserves the Flash bar.
            int alternate = SkirkCunningHelper.BURST_SKILL_ALT_ID;
            var skill = GameData.getAvatarSkillDataMap().get(alternate);
            int cooldown = skill == null ? 15_000 : Math.round(skill.getCdTime() * 1000);
            state[TS_NEXT_BURST_ALLOWED] = now + cooldown;
            if (!drainScheduled) {
                setBarGv(player, avatar, 2.0f);
                E_MODES.put(avatar.getId(), MODE_SEVEN_FLASH);
                activateSevenFlashDrain(avatar, now);
                state[TS_DRAIN_FIRST_ACTIVE] = 0L;
                state[TS_LAST_DRAIN] = now - DRAIN_INTERVAL_MS;
                state[TS_BURST_PAUSE_UNTIL] = 0L;
                ensureDrainTicker(player, avatar);
            }
            syncBar(player, avatar, safeSpecial(avatar));
            Grasscutter.getLogger().info(
                    "Skirk: confirmed Seven-Phase Flash Burst skill={} entity={} subtlety={} cooldownMs={}",
                    skillId, avatar.getId(), safeSpecial(avatar), cooldown);
            return;
        }

        deactivateDrain(avatar);
        state[TS_BURST_PAUSE_UNTIL] = now + BURST_PAUSE_MS;
        if (mode == MODE_HOVER) {
            float cunning = effectiveCunning(avatar);
            if (cunning > 0.01f) {
                syncBar(player, avatar, cunning);
            }
        } else {
            syncBar(player, avatar, 0.0f);
        }
    }

    public static void onClientBurstAttempt(Player player, GameEntity gameEntity) {
        EntityAvatar entityAvatar;
        if (player == null
                || !(gameEntity instanceof EntityAvatar)
                || !NyxHelper.isSkirkEntity(entityAvatar = (EntityAvatar) gameEntity)) {
            return;
        }
        SkirkCunningBridge.onBurstSkill(player, entityAvatar);
    }

    public static void applyDelta(Player player, EntityAvatar entityAvatar, float f) {
        if (player == null
                || entityAvatar == null
                || f == 0.0f
                || !NyxHelper.isSkirkEntity(entityAvatar)) {
            return;
        }
        // AbilityManager.executeAction submits to a pool; 3 rift absorbs can run concurrently and
        // all read the same bar before any write commits — only one +8 would stick.
        synchronized (SkirkCunningBridge.barLock(entityAvatar.getId())) {
            float f2 = SkirkCunningBridge.effectiveCunning(entityAvatar);
            if (f > 0.0f && SkirkCunningBridge.isBigGain(f)) {
                if (SkirkCunningBridge.isDrainScheduled(entityAvatar)
                        || SkirkCunningBridge.isDrainActive(entityAvatar)) {
                    Grasscutter.getLogger()
                            .debug(
                                    "Skirk applyDelta block +"
                                            + f
                                            + " during tap drain (cur="
                                            + f2
                                            + ")");
                    return;
                }
                if (!SkirkCunningBridge.isAuthorized(entityAvatar)) {
                    Grasscutter.getLogger()
                            .debug(
                                    "Skirk applyDelta block unauthorized +"
                                            + f
                                            + " (cur="
                                            + f2
                                            + ")");
                    return;
                }
                if (!SkirkCunningBridge.markBigGain(entityAvatar)) {
                    Grasscutter.getLogger().debug("Skirk applyDelta dedup +" + f);
                    return;
                }
                float f3 = NyxHelper.clampNyx(entityAvatar, f2 + f);
                SkirkCunningBridge.syncBar(player, entityAvatar, f3);
                Grasscutter.getLogger()
                        .debug("Skirk invoke gain now=" + f3 + " (+" + f + ", was=" + f2 + ")");
                return;
            }
            if (f > 0.0f
                    && f >= 9.5f
                    && f <= 10.5f
                    && SkirkCunningBridge.isAuthorized(entityAvatar)
                    && SkirkCunningBridge.wasRecentBigGain(entityAvatar)) {
                Grasscutter.getLogger().debug("Skirk applyDelta dedup small +" + f);
                return;
            }
            if (f < 0.0f
                    && (SkirkCunningBridge.isDrainActive(entityAvatar)
                            || SkirkCunningBridge.isDrainScheduled(entityAvatar))) {
                Grasscutter.getLogger()
                        .debug(
                                "Skirk applyDelta ignore client/ability drain "
                                        + f
                                        + " (server owns seven-flash ticks, cur="
                                        + f2
                                        + ")");
                return;
            }
            float f3 = NyxHelper.clampNyx(entityAvatar, f2 + f);
            SkirkCunningBridge.syncBar(player, entityAvatar, f3);
            if (f > 0.0f && f < 35.0f) {
                Grasscutter.getLogger()
                        .debug("Skirk rift/small gain now=" + f3 + " (+" + f + ", was=" + f2 + ")");
            }
        }
    }

    private static Object barLock(int entityId) {
        return BAR_LOCKS.computeIfAbsent(entityId, id -> new Object());
    }

    public static float eSkillGain(EntityAvatar entityAvatar) {
        float f = 45.0f;
        if (entityAvatar != null
                && entityAvatar.getAvatar() != null
                && entityAvatar.getAvatar().getTalentIdList().contains(1142)) {
            f += 10.0f;
        }
        return f;
    }

    public static void onNyxAdd(Player player, EntityAvatar entityAvatar, float f) {
        if (player == null
                || entityAvatar == null
                || f == 0.0f
                || !NyxHelper.isSkirkEntity(entityAvatar)) {
            return;
        }
        float f2 = SkirkCunningBridge.safeNyx(entityAvatar);
        float f3 = SkirkCunningBridge.safeSpecial(entityAvatar);
        if (f < 0.0f
                && (SkirkCunningBridge.isDrainActive(entityAvatar)
                        || SkirkCunningBridge.isDrainScheduled(entityAvatar))) {
            Grasscutter.getLogger()
                    .debug("Skirk NyxAdd ignore drain " + f + " during seven-flash ticks");
            return;
        }
        if (f > 0.0f && SkirkCunningBridge.isBigGain(f)) {
            if (SkirkCunningBridge.isDrainScheduled(entityAvatar)
                    || SkirkCunningBridge.isDrainActive(entityAvatar)) {
                Grasscutter.getLogger().debug("Skirk NyxAdd block +" + f + " during tap drain");
                return;
            }
            if (f3 >= 35.0f && Math.abs(f - f3) <= 1.0f) {
                SkirkCunningBridge.syncBar(player, entityAvatar, f3);
                Grasscutter.getLogger()
                        .debug("Skirk NyxAdd align special=" + f3 + " (delta=" + f + ")");
                return;
            }
            if (Math.abs(f2 - f3) <= 1.0f && f3 >= 35.0f) {
                Grasscutter.getLogger()
                        .debug("Skirk NyxAdd skip stack (already synced cur=" + f2 + ")");
                return;
            }
        }
        SkirkCunningBridge.syncBar(player, entityAvatar, NyxHelper.clampNyx(entityAvatar, f2 + f));
    }

    public static void tickModeDrain(Player player, EntityAvatar entityAvatar) {
        if (player == null || entityAvatar == null || !NyxHelper.isSkirkEntity(entityAvatar)) {
            return;
        }
        SkirkCunningBridge.refreshHoverSession(entityAvatar);
        if (E_MODES.getOrDefault(entityAvatar.getId(), 0) == 1) {
            SkirkCunningBridge.stopDrainTicker(entityAvatar.getId());
            return;
        }
        if (!SkirkCunningBridge.isDrainActive(entityAvatar)) {
            if (!SkirkCunningBridge.isDrainScheduled(entityAvatar)) {
                SkirkCunningBridge.stopDrainTicker(entityAvatar.getId());
            }
            return;
        }
        float f = SkirkCunningBridge.safeSpecial(entityAvatar);
        if (f <= 0.01f) {
            SkirkCunningBridge.deactivateDrain(entityAvatar);
            E_MODES.put(entityAvatar.getId(), 0);
            SkirkCunningBridge.stopDrainTicker(entityAvatar.getId());
            return;
        }
        long[] lArray = SkirkCunningBridge.timestamps(entityAvatar);
        long l = System.currentTimeMillis();
        if (lArray[10] <= 0L) {
            lArray[10] = l;
        }
        if (lArray[4] <= 0L) {
            lArray[4] = lArray[3] > 0L ? lArray[3] : l;
            return;
        }
        long l2 = l - lArray[4];
        if (l2 < 200L) {
            return;
        }
        int n = (int) Math.min(10L, l2 / 200L);
        float f2 = (float) n * 1.4f;
        synchronized (SkirkCunningBridge.barLock(entityAvatar.getId())) {
            float cur = SkirkCunningBridge.safeSpecial(entityAvatar);
            float f3 = NyxHelper.clampNyx(entityAvatar, cur - f2);
            if (f3 >= cur - 0.01f) {
                return;
            }
            lArray[4] = l;
            SkirkCunningBridge.syncBar(player, entityAvatar, f3);
            if (f3 <= 0.01f) {
                SkirkCunningBridge.deactivateDrain(entityAvatar);
                E_MODES.put(entityAvatar.getId(), 0);
                SkirkCunningBridge.stopDrainTicker(entityAvatar.getId());
            }
            Grasscutter.getLogger()
                    .debug(
                            "Skirk seven-flash drain tick -> "
                                    + f3
                                    + " (-"
                                    + f2
                                    + ", was="
                                    + cur
                                    + ")");
        }
    }

    private static void ensureDrainTicker(Player player, EntityAvatar entityAvatar) {
        if (player == null || entityAvatar == null) {
            return;
        }
        int n = entityAvatar.getId();
        DRAIN_PLAYER_UID.put(n, player.getUid());
        ScheduledFuture<?> scheduledFuture = DRAIN_TASKS.get(n);
        if (scheduledFuture != null && !scheduledFuture.isCancelled()) {
            return;
        }
        ScheduledFuture<?> scheduledFuture2 =
                DRAIN_SCHEDULER.scheduleAtFixedRate(
                        () -> {
                            try {
                                Integer n2 = DRAIN_PLAYER_UID.get(n);
                                if (n2 == null) {
                                    SkirkCunningBridge.stopDrainTicker(n);
                                    return;
                                }
                                Player currentPlayer =
                                        Grasscutter.getGameServer() != null
                                                ? Grasscutter.getGameServer().getPlayerByUid(n2)
                                                : null;
                                if (currentPlayer == null || currentPlayer.getScene() == null) {
                                    SkirkCunningBridge.stopDrainTicker(n);
                                    return;
                                }
                                GameEntity gameEntity = currentPlayer.getScene().getEntityById(n);
                                if (!(gameEntity instanceof EntityAvatar)
                                        || !NyxHelper.isSkirkEntity((EntityAvatar) gameEntity)) {
                                    SkirkCunningBridge.stopDrainTicker(n);
                                    return;
                                }
                                SkirkCunningBridge.tickModeDrain(
                                        currentPlayer, (EntityAvatar) gameEntity);
                            } catch (Throwable throwable) {
                                Grasscutter.getLogger()
                                        .warn(
                                                "Skirk drain ticker failed: {}",
                                                (Object) throwable.toString());
                            }
                        },
                        200L,
                        200L,
                        TimeUnit.MILLISECONDS);
        DRAIN_TASKS.put(n, scheduledFuture2);
    }

    private static void stopDrainTicker(int n) {
        ScheduledFuture<?> scheduledFuture = DRAIN_TASKS.remove(n);
        DRAIN_PLAYER_UID.remove(n);
        if (scheduledFuture != null) {
            scheduledFuture.cancel(false);
        }
    }

    public static void syncFromClient(Player player, EntityAvatar entityAvatar, float f) {
        if (player == null
                || entityAvatar == null
                || Float.isNaN(f)
                || !NyxHelper.isSkirkEntity(entityAvatar)) {
            return;
        }
        boolean bl = SkirkCunningBridge.isBurstPause(entityAvatar);
        if (!bl) {
            SkirkCunningBridge.tickModeDrain(player, entityAvatar);
        }
        float f2 = SkirkCunningBridge.safeNyx(entityAvatar);
        float f3 = SkirkCunningBridge.safeSpecial(entityAvatar);
        float f4 = SkirkCunningBridge.effectiveCunning(entityAvatar);
        if (bl) {
            if (f <= 0.01f) {
                if (f4 >= 50.0f) {
                    float f5 = NyxHelper.clampNyx(entityAvatar, f4 - 50.0f);
                    SkirkCunningBridge.syncBar(player, entityAvatar, f5);
                    SkirkCunningBridge.alignNyxGv(entityAvatar, f5);
                    Grasscutter.getLogger()
                            .debug("Skirk burst cost -50 -> " + f5 + " (was=" + f4 + ")");
                } else {
                    SkirkCunningBridge.alignNyxGvOnly(player, entityAvatar, 0.0f);
                    Grasscutter.getLogger()
                            .debug(
                                    "Skirk burst nyx gv align 0 (special="
                                            + f3
                                            + ", effective="
                                            + f4
                                            + ")");
                }
                return;
            }
            if (f < f4 - 0.01f) {
                SkirkCunningBridge.syncBar(player, entityAvatar, f);
                Grasscutter.getLogger()
                        .debug("Skirk burst cost sync -> " + f + " (was=" + f4 + ")");
                return;
            }
            if (Math.abs(f - f2) < 0.01f && Math.abs(f - f3) < 0.01f) {
                return;
            }
            SkirkCunningBridge.syncBar(player, entityAvatar, f);
            return;
        }
        if (SkirkCunningBridge.isDrainActive(entityAvatar)
                || SkirkCunningBridge.isDrainScheduled(entityAvatar)) {
            if (f <= 0.01f || f < f3 - 0.01f) {
                Grasscutter.getLogger()
                        .debug(
                                "Skirk ignore client drain desync (target="
                                        + f
                                        + ", nyx="
                                        + f2
                                        + ", special="
                                        + f3
                                        + ")");
            } else if (f > f3 + 1.0f && f >= 99.0f) {
                Grasscutter.getLogger()
                        .debug(
                                "Skirk ignore client cap spike during tap mode (target="
                                        + f
                                        + ", special="
                                        + f3
                                        + ")");
            }
            return;
        }
        if (f <= 0.01f && f4 >= 35.0f) {
            Grasscutter.getLogger()
                    .debug("Skirk ignore client zero desync (nyx=" + f2 + ", special=" + f3 + ")");
            return;
        }
        if (f > 0.01f && f < f4 - 0.01f && SkirkCunningBridge.wasRecentBigGain(entityAvatar)) {
            Grasscutter.getLogger()
                    .debug(
                            "Skirk ignore client nyx drop after E gain (effective="
                                    + f4
                                    + ", target="
                                    + f
                                    + ")");
            return;
        }
        if (Math.abs(f - f2) < 0.01f && Math.abs(f - f3) < 0.01f) {
            return;
        }
        Grasscutter.getLogger()
                .debug("Skirk client sync target=" + f + " (nyx=" + f2 + ", special=" + f3 + ")");
        SkirkCunningBridge.syncBar(player, entityAvatar, f);
    }

    public static void syncBar(Player player, EntityAvatar avatar, float value) {
        if (!NyxHelper.isSkirkEntity(avatar)) {
            return;
        }
        synchronized (barLock(avatar.getId())) {
            publishBar(player, avatar, value);
        }
    }

    static void syncCurrentBar(EntityAvatar avatar) {
        synchronized (barLock(avatar.getId())) {
            publishBar(avatar.getPlayer(), avatar, safeSpecial(avatar));
        }
    }

    public static void onGlobalValueChanged(GameEntity entity, String key, float previous, float value) {
        if (!SkirkCunningHelper.TRANSFORM_FLAG.equals(key)
                || (previous > 0.5f) == (value > 0.5f)
                || !(entity instanceof EntityAvatar avatar)
                || !NyxHelper.isSkirkEntity(avatar)) {
            return;
        }
        synchronized (barLock(avatar.getId())) {
            Player player = avatar.getPlayer();
            if (value <= 0.5f) {
                deactivateDrain(avatar);
                E_MODES.remove(avatar.getId());
            }
            publishBar(player, avatar, safeSpecial(avatar));
            if (value > 0.5f && player != null
                    && System.currentTimeMillis() >= timestamps(avatar)[TS_NEXT_BURST_ALLOWED]) {
                // Re-enable input once when E replaces the Burst. Bar ticks must not unlock it.
                player.sendPacket(new PacketCanUseSkillNotify(true));
            }
            Grasscutter.getLogger().info(
                    "Skirk: Seven-Phase Flash active={} entity={} subtlety={} burstThreshold={}",
                    value > 0.5f, avatar.getId(), safeSpecial(avatar),
                    avatar.getFightProperty(FightProperty.FIGHT_PROP_START_SPECIAL_ENERGY));
        }
    }

    private static void publishBar(Player player, EntityAvatar avatar, float value) {
        var globals = avatar.getGlobalAbilityValues();
        Float previousMax = globals.put(NyxHelper.NYX_MAX_KEY, SkirkCunningHelper.BAR_MAX);
        Float previousMin = globals.put(NyxHelper.NYX_MIN_KEY, 0f);
        float current = NyxHelper.clampNyx(avatar, value);
        Float previousNyx = globals.put(NyxHelper.NYX_KEY, current);
        float before = safeSpecial(avatar);
        boolean inFlash = isDrainScheduled(avatar) || SkirkCunningHelper.isInSevenPhaseFlash(avatar);

        var changes = EnumSet.noneOf(FightProperty.class);
        setBarProperty(avatar, changes, FightProperty.FIGHT_PROP_MAX_SPECIAL_ENERGY,
                SkirkCunningHelper.BAR_MAX);
        setBarProperty(avatar, changes, FightProperty.FIGHT_PROP_START_SPECIAL_ENERGY,
                inFlash ? 0f : SkirkCunningHelper.BURST_COST);
        setBarProperty(avatar, changes, FightProperty.FIGHT_PROP_CUR_SPECIAL_ENERGY, current);

        boolean nyxChanged = previousNyx == null || Math.abs(previousNyx - current) > 0.001f;
        if (nyxChanged || !changes.isEmpty()) {
            avatar.onAbilityValueUpdate();
        }
        if (player == null) {
            return;
        }
        if (!changes.isEmpty()) {
            var entityUpdate = new PacketEntityFightPropUpdateNotify(avatar, changes);
            player.sendPacket(entityUpdate);
            if (avatar.getScene() != null) {
                avatar.getScene().broadcastPacketToOthers(player, entityUpdate);
            }
            Map<Integer, Float> props = new HashMap<>();
            changes.forEach(prop -> props.put(prop.getId(), avatar.getFightProperty(prop)));
            player.sendPacket(new PacketAvatarFightPropUpdateNotify(avatar.getAvatar(), props));
        }
        if (previousMax == null || previousMax != SkirkCunningHelper.BAR_MAX) {
            player.sendPacket(new PacketServerGlobalValueChangeNotify(
                    avatar, NyxHelper.NYX_MAX_KEY, SkirkCunningHelper.BAR_MAX));
        }
        if (previousMin == null || previousMin != 0f) {
            player.sendPacket(new PacketServerGlobalValueChangeNotify(avatar, NyxHelper.NYX_MIN_KEY, 0f));
        }
        if (nyxChanged) {
            player.sendPacket(new PacketServerGlobalValueChangeNotify(avatar, NyxHelper.NYX_KEY, current));
        }
        float delta = current - before;
        if (Math.abs(delta) > 0.001f) {
            var reason = new PacketEntityFightPropChangeReasonNotify(
                    avatar, FightProperty.FIGHT_PROP_CUR_SPECIAL_ENERGY, delta,
                    PropChangeReasonOuterClass.PropChangeReason.PropChangeReason_PROP_CHANGE_ABILITY);
            player.sendPacket(reason);
            if (avatar.getScene() != null) {
                avatar.getScene().broadcastPacketToOthers(player, reason);
            }
        }
    }

    private static void setBarProperty(
            EntityAvatar avatar, EnumSet<FightProperty> changes, FightProperty property, float value) {
        if (avatar.getFightProperty(property) != value) {
            avatar.setFightProperty(property, value);
            changes.add(property);
        }
    }

    private static boolean markESkillCast(EntityAvatar entityAvatar, int n) {
        long l = System.currentTimeMillis();
        long[] lArray = SkirkCunningBridge.timestamps(entityAvatar);
        if (lArray[3] > 0L && l - lArray[3] < 900L) {
            return false;
        }
        if (lArray[0] > 0L) {
            long l2 = l - lArray[0];
            if (n == 11142 && l2 < 200L) {
                return false;
            }
            Integer n2 = E_CAST_SKILLS.get(entityAvatar.getId());
            if (n == SKIRK_E_HOVER && n2 != null && n2 == SKIRK_E_HOVER && l2 < 200L) {
                return false;
            }
        }
        lArray[0] = l;
        E_CAST_SKILLS.put(entityAvatar.getId(), n);
        return true;
    }

    private static boolean isAuthorized(EntityAvatar entityAvatar) {
        long[] lArray = TIMESTAMPS.get(entityAvatar.getId());
        if (lArray == null || lArray[1] <= 0L) {
            return false;
        }
        return System.currentTimeMillis() - lArray[1] < 1500L;
    }

    private static boolean wasRecentBigGain(EntityAvatar entityAvatar) {
        long[] lArray = TIMESTAMPS.get(entityAvatar.getId());
        if (lArray == null || lArray[2] <= 0L) {
            return false;
        }
        return System.currentTimeMillis() - lArray[2] < 250L;
    }

    private static boolean markBigGain(EntityAvatar entityAvatar) {
        long l = System.currentTimeMillis();
        long[] lArray = SkirkCunningBridge.timestamps(entityAvatar);
        if (lArray[2] > 0L && l - lArray[2] < 180L) {
            return false;
        }
        lArray[2] = l;
        return true;
    }

    private static boolean isBigGain(float f) {
        return f >= 35.0f && f <= 65.0f;
    }

    private static void activateSevenFlashDrain(EntityAvatar entityAvatar, long l) {
        long[] lArray = SkirkCunningBridge.timestamps(entityAvatar);
        lArray[7] = l + 100L;
        lArray[5] = l + 100L + 12500L;
    }

    private static void deactivateDrain(EntityAvatar entityAvatar) {
        long[] lArray = SkirkCunningBridge.timestamps(entityAvatar);
        lArray[5] = 0L;
        lArray[7] = 0L;
        lArray[10] = 0L;
        SkirkCunningBridge.stopDrainTicker(entityAvatar.getId());
    }

    private static boolean isDrainScheduled(EntityAvatar entityAvatar) {
        if (E_MODES.getOrDefault(entityAvatar.getId(), 0) == 1) {
            return false;
        }
        long[] lArray = TIMESTAMPS.get(entityAvatar.getId());
        if (lArray == null || lArray[5] <= 0L) {
            return false;
        }
        return System.currentTimeMillis() < lArray[5];
    }

    private static boolean isDrainActive(EntityAvatar entityAvatar) {
        if (E_MODES.getOrDefault(entityAvatar.getId(), 0) != 2) {
            return false;
        }
        long[] lArray = TIMESTAMPS.get(entityAvatar.getId());
        if (lArray == null || lArray[5] <= 0L) {
            return false;
        }
        long l = System.currentTimeMillis();
        if (l < lArray[7]) {
            return false;
        }
        if (l >= lArray[5]) {
            return false;
        }
        return lArray[6] <= 0L || l >= lArray[6];
    }

    private static boolean wasRecentBurstCast(EntityAvatar entityAvatar) {
        long[] lArray = TIMESTAMPS.get(entityAvatar.getId());
        if (lArray == null || lArray[8] <= 0L) {
            return false;
        }
        return System.currentTimeMillis() - lArray[8] < 1200L;
    }

    private static boolean isBurstPause(EntityAvatar entityAvatar) {
        long[] lArray = TIMESTAMPS.get(entityAvatar.getId());
        if (lArray == null || lArray[6] <= 0L) {
            return false;
        }
        return System.currentTimeMillis() < lArray[6];
    }

    private static String modeName(int n) {
        return switch (n) {
            case 1 -> "HOVER";
            case 2 -> "SEVEN_FLASH";
            default -> "NONE";
        };
    }

    private static void setBarGv(Player player, EntityAvatar entityAvatar, float f) {
        float f2 = f < 1.0f ? 1.0f : (f > 2.0f ? 2.0f : f);
        entityAvatar.getGlobalAbilityValues().put(BAR_GV_KEY, Float.valueOf(f2));
        if (player != null) {
            player.sendPacket(
                    new PacketServerGlobalValueChangeNotify(entityAvatar, BAR_GV_KEY, f2));
        }
    }

    private static void alignNyxGvOnly(Player player, EntityAvatar entityAvatar, float f) {
        float f2 = NyxHelper.clampNyx(entityAvatar, f);
        entityAvatar.getGlobalAbilityValues().put("NyxValue", Float.valueOf(f2));
        if (player != null) {
            player.sendPacket(
                    new PacketServerGlobalValueChangeNotify(entityAvatar, "NyxValue", f2));
        }
    }

    private static float effectiveCunning(EntityAvatar entityAvatar) {
        return Math.max(
                SkirkCunningBridge.safeNyx(entityAvatar),
                SkirkCunningBridge.safeSpecial(entityAvatar));
    }

    private static void alignNyxGv(EntityAvatar entityAvatar, float f) {
        entityAvatar.getGlobalAbilityValues().put("NyxValue", Float.valueOf(f));
    }

    private static void resetBarGv(Player player, EntityAvatar entityAvatar) {
        Float f = entityAvatar.getGlobalAbilityValues().get(BAR_GV_KEY);
        if (f != null && f.floatValue() >= 1.0f && f.floatValue() <= 2.0f) {
            return;
        }
        entityAvatar.getGlobalAbilityValues().put(BAR_GV_KEY, Float.valueOf(1.0f));
        player.sendPacket(new PacketServerGlobalValueChangeNotify(entityAvatar, BAR_GV_KEY, 1.0f));
    }

    private static void clearLegacyTimestampGvs(EntityAvatar entityAvatar) {
        entityAvatar.getGlobalAbilityValues().remove(LEGACY_AUTH_MS_KEY);
        entityAvatar.getGlobalAbilityValues().remove(LEGACY_BIG_GAIN_MS_KEY);
        entityAvatar.getGlobalAbilityValues().remove(LEGACY_E_CAST_MS_KEY);
        entityAvatar.getGlobalAbilityValues().remove(LEGACY_E_CAST_SKILL_KEY);
    }

    private static void clearSession(int n) {
        TIMESTAMPS.remove(n);
        E_CAST_SKILLS.remove(n);
        E_MODES.remove(n);
        BAR_LOCKS.remove(n);
        SkirkCunningBridge.stopDrainTicker(n);
    }

    public static void clearPlayerState(Player player) {
        if (player == null || player.getTeamManager() == null) {
            return;
        }
        for (EntityAvatar entityAvatar : new ArrayList<>(player.getTeamManager().getActiveTeam())) {
            if (entityAvatar != null) {
                clearSession(entityAvatar.getId());
            }
        }
    }

    public static void clearEntityState(int entityId) {
        clearSession(entityId);
    }

    private static long[] timestamps(EntityAvatar entityAvatar) {
        return TIMESTAMPS.computeIfAbsent(entityAvatar.getId(), n -> new long[12]);
    }

    private static float safeNyx(EntityAvatar entityAvatar) {
        float f = NyxHelper.getNyx(entityAvatar);
        return Float.isNaN(f) ? 0.0f : f;
    }

    private static float safeSpecial(EntityAvatar entityAvatar) {
        float f = entityAvatar.getFightProperty(FightProperty.FIGHT_PROP_CUR_SPECIAL_ENERGY);
        return Float.isNaN(f) ? 0.0f : f;
    }
}
