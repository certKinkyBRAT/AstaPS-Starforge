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
import emu.grasscutter.server.packet.send.PacketAvatarSkillInfoNotify;
import emu.grasscutter.server.packet.send.PacketEntityFightPropChangeReasonNotify;
import emu.grasscutter.server.packet.send.PacketEntityFightPropUpdateNotify;
import emu.grasscutter.server.packet.send.PacketServerGlobalValueChangeNotify;
import it.unimi.dsi.fastutil.ints.Int2IntArrayMap;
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
    private static final int SKIRK_Q_BURST = 11145;
    private static final long E_GAIN_MERGE_MS = 900L;
    private static final float DRAIN_PER_TICK = 1.4f;
    private static final long DRAIN_INTERVAL_MS = 200L;
    private static final long TAP_DRAIN_DURATION_MS = 12500L;
    private static final long DRAIN_ARM_DELAY_MS = 100L;
    private static final long BURST_ECHO_GUARD_MS = 1200L;
    private static final String BAR_GV_KEY = "_ABILITY_Avatar_SkirkNew_ElementalArt_Bar";
    private static final int MODE_NONE = 0;
    private static final int MODE_SEVEN_FLASH = 2;
    private static final String LEGACY_AUTH_MS_KEY = "_SERVER_SkirkEAuthMs";
    private static final String LEGACY_BIG_GAIN_MS_KEY = "_SERVER_SkirkBigGainMs";
    private static final String LEGACY_E_CAST_MS_KEY = "_SERVER_SkirkECastMs";
    private static final String LEGACY_E_CAST_SKILL_KEY = "_SERVER_SkirkECastSkill";
    private static final int TS_E_CAST = 0;
    private static final int TS_LAST_DRAIN = 4;
    private static final int TS_DRAIN_UNTIL = 5;
    private static final int TS_DRAIN_ARM_UNTIL = 7;
    private static final int TS_BURST_CAST = 8;
    private static final int TS_DRAIN_FIRST_ACTIVE = 10;
    private static final int TS_NEXT_BURST_ALLOWED = 11;
    private static final ConcurrentHashMap<Integer, long[]> TIMESTAMPS = new ConcurrentHashMap();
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
        float f3 = f2;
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

    public static void onESkillUiSync(Player player, EntityAvatar avatar, int skillId) {
        // 11146 is the second press that ends the hold movement. It never grants energy.
        if (player == null || !NyxHelper.isSkirkEntity(avatar) || skillId != SKIRK_E_TAP) {
            return;
        }
        synchronized (barLock(avatar.getId())) {
            long now = System.currentTimeMillis();
            long[] state = timestamps(avatar);
            if (now - state[TS_E_CAST] < E_GAIN_MERGE_MS) {
                return;
            }
            state[TS_E_CAST] = now;
            float before = safeSpecial(avatar);
            float gain = SkirkCunningHelper.skillGainFor(avatar.getAvatar());
            publishBar(player, avatar, before + gain);
            Grasscutter.getLogger().info(
                    "Skirk: E Subtlety grant entity={} before={} grant={} after={}",
                    avatar.getId(), before, gain, safeSpecial(avatar));
        }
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
        boolean drainScheduled = isDrainScheduled(avatar);
        boolean flashBurst = skillId == SkirkCunningHelper.BURST_SKILL_ALT_ID
                || drainScheduled
                || SkirkCunningHelper.isInSevenPhaseFlash(avatar);
        state[TS_BURST_CAST] = now;
        var skill = GameData.getAvatarSkillDataMap().get(
                flashBurst ? SkirkCunningHelper.BURST_SKILL_ALT_ID : SKIRK_Q_BURST);
        int cooldown = skill == null ? 15_000 : Math.round(skill.getCdTime() * 1000);
        state[TS_NEXT_BURST_ALLOWED] = now + cooldown;
        if (flashBurst) {
            // Havoc: Extinction shares the Burst cooldown and preserves the Flash bar.
            if (!drainScheduled) {
                setBarGv(player, avatar, 2.0f);
                E_MODES.put(avatar.getId(), MODE_SEVEN_FLASH);
                activateSevenFlashDrain(avatar, now);
                state[TS_DRAIN_FIRST_ACTIVE] = 0L;
                state[TS_LAST_DRAIN] = now - DRAIN_INTERVAL_MS;
                ensureDrainTicker(player, avatar);
            }
            syncBar(player, avatar, safeSpecial(avatar));
            Grasscutter.getLogger().info(
                    "Skirk: confirmed Seven-Phase Flash Burst skill={} entity={} subtlety={} cooldownMs={}",
                    skillId, avatar.getId(), safeSpecial(avatar), cooldown);
            return;
        }

        deactivateDrain(avatar);
        syncBar(player, avatar, 0.0f);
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

    public static void applyDelta(Player player, EntityAvatar avatar, float delta) {
        if (player == null || !NyxHelper.isSkirkEntity(avatar) || delta == 0f) {
            return;
        }
        synchronized (barLock(avatar.getId())) {
            // While Flash is active the server timer is the single source of spend.
            if (delta < 0f && isDrainScheduled(avatar)) {
                return;
            }
            publishBar(player, avatar, safeSpecial(avatar) + delta);
        }
    }

    private static Object barLock(int entityId) {
        return BAR_LOCKS.computeIfAbsent(entityId, id -> new Object());
    }

    public static void tickModeDrain(Player player, EntityAvatar entityAvatar) {
        if (player == null || entityAvatar == null || !NyxHelper.isSkirkEntity(entityAvatar)) {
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
            lArray[4] = l;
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
            boolean entered = value > 0.5f;
            if (value <= 0.5f) {
                deactivateDrain(avatar);
                E_MODES.remove(avatar.getId());
            } else if (!isDrainScheduled(avatar)) {
                long now = System.currentTimeMillis();
                E_MODES.put(avatar.getId(), MODE_SEVEN_FLASH);
                activateSevenFlashDrain(avatar, now);
                long[] state = timestamps(avatar);
                state[TS_LAST_DRAIN] = now;
                ensureDrainTicker(player, avatar);
            }
            publishBar(player, avatar, entered ? safeSpecial(avatar) : 0f);
            if (entered && player != null
                    && System.currentTimeMillis() >= timestamps(avatar)[TS_NEXT_BURST_ALLOWED]) {
                // The alternate skill is installed by the Flash modifier. Send its charge count
                // once on entry using the standard skill-info packet.
                var charges = new Int2IntArrayMap();
                charges.put(SkirkCunningHelper.BURST_SKILL_ALT_ID, 1);
                player.sendPacket(new PacketAvatarSkillInfoNotify(avatar.getAvatar().getGuid(), charges));
            }
            Grasscutter.getLogger().info(
                    "Skirk: Seven-Phase Flash active={} entity={} subtlety={} burstThreshold={}",
                    entered, avatar.getId(), safeSpecial(avatar),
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
        var changes = EnumSet.noneOf(FightProperty.class);
        setBarProperty(avatar, changes, FightProperty.FIGHT_PROP_MAX_SPECIAL_ENERGY,
                SkirkCunningHelper.BAR_MAX);
        setBarProperty(avatar, changes, FightProperty.FIGHT_PROP_START_SPECIAL_ENERGY,
                SkirkCunningHelper.BURST_COST);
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

    private static void setBarGv(Player player, EntityAvatar entityAvatar, float f) {
        float f2 = f < 1.0f ? 1.0f : (f > 2.0f ? 2.0f : f);
        entityAvatar.getGlobalAbilityValues().put(BAR_GV_KEY, Float.valueOf(f2));
        if (player != null) {
            player.sendPacket(
                    new PacketServerGlobalValueChangeNotify(entityAvatar, BAR_GV_KEY, f2));
        }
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
