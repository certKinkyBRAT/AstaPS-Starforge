package emu.grasscutter.game.ability;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.config.Configuration;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.binout.AbilityData;
import emu.grasscutter.data.binout.AbilityModifier.AbilityModifierAction;
import emu.grasscutter.game.avatar.Avatar;
import emu.grasscutter.game.entity.EntityAvatar;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.FightProperty;
import emu.grasscutter.server.packet.send.PacketEvtBeingHealedNotify;
import emu.grasscutter.server.scheduler.ServerTaskScheduler;
import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Herald of Frost heals the current character on cast, then at 5, 10 and 15 seconds. */
public final class QiqiEHealHelper {
    public static final int QIQI_AVATAR_ID = 10000035;
    public static final int FALLBACK_SKILL_E = 10352;

    private static final String ABILITY = "Avatar_Qiqi_ElementalArt_Bullet";
    private static final String HANDLER = "Qiqi_ElementalArt_HealHp_Handler";
    // The 7.2 handler has a 5s think interval and lasts 15.3s, including the last pulse.
    private static final int INTERVAL_MS = 5000;
    private static final int REPEAT_COUNT = 3;
    private static final HealParams LEVEL_ONE = new HealParams(0.696f, 450.5507f);
    private static final Map<Integer, Herald> ACTIVE = new ConcurrentHashMap<>();

    private QiqiEHealHelper() {}

    public static void clearPlayerState(Player player) {
        if (player == null) return;
        var herald = ACTIVE.get(player.getUid());
        if (herald != null && herald.player == player) herald.cancel();
    }

    public static void clearEntityState(int entityId) {
        // Switching characters removes Qiqi from the scene but must keep her Herald.
    }

    public static void onSkillStart(Player player, EntityAvatar caster, int skillId) {
        if (skillId != FALLBACK_SKILL_E
                || player == null
                || caster == null
                || caster.getAvatar() == null
                || caster.getAvatar().getAvatarId() != QIQI_AVATAR_ID) {
            return;
        }
        start(player, caster, Grasscutter.getGameServer().getScheduler());
    }

    // Client HealHP invocations point to the same actions as the modifier's local ID table.
    // Only these two are server-timed. The same ability also heals the party on attack hits.
    public static boolean isHeraldPulse(AbilityData data, AbilityModifierAction action) {
        if (data == null || !ABILITY.equals(data.abilityName) || data.modifiers == null) return false;
        var handler = data.modifiers.get(HANDLER);
        return handler != null
                && ((handler.onAdded != null && Arrays.asList(handler.onAdded).contains(action))
                        || (handler.onThinkInterval != null
                                && Arrays.asList(handler.onThinkInterval).contains(action)));
    }

    static void start(Player player, EntityAvatar caster, ServerTaskScheduler scheduler) {
        var herald = new Herald(player, caster, scheduler);
        var previous = ACTIVE.put(player.getUid(), herald);
        if (previous != null) previous.cancel();
        tickHeal(player, caster, herald.params);
    }

    private static final class Herald implements Runnable {
        private final Player player;
        private final EntityAvatar caster;
        private final HealParams params;
        private final ServerTaskScheduler scheduler;
        private final int taskId;
        private int remaining = REPEAT_COUNT;

        Herald(Player player, EntityAvatar caster, ServerTaskScheduler scheduler) {
            this.player = player;
            this.caster = caster;
            this.params = readParams(caster.getAvatar());
            this.scheduler = scheduler;
            int tickMs = Math.max(1, Configuration.GAME_INFO.tickRateMs);
            int interval = Math.ceilDiv(INTERVAL_MS, tickMs);
            this.taskId = scheduler.scheduleDelayedRepeatingTask(this, interval, interval);
        }

        @Override
        public void run() {
            // A cancelled task may still be in the scheduler's current iteration.
            if (ACTIVE.get(player.getUid()) != this
                    || !player.getTeamManager().getActiveTeam().contains(caster)) {
                cancel();
                return;
            }
            if (--remaining == 0) cancel();
            tickHeal(player, caster, params);
        }

        void cancel() {
            scheduler.cancelTask(taskId);
            ACTIVE.remove(player.getUid(), this);
        }
    }

    private static void tickHeal(Player player, EntityAvatar qiqi, HealParams params) {
        EntityAvatar active = player.getTeamManager().getCurrentAvatarEntity();
        if (active == null || !active.isAlive()) return;
        float atk = qiqi.getFightProperty(FightProperty.FIGHT_PROP_CUR_ATTACK);
        float amount = atk * params.ratio + params.flat;
        float healAdd = qiqi.getFightProperty(FightProperty.FIGHT_PROP_HEAL_ADD);
        float healedAdd = active.getFightProperty(FightProperty.FIGHT_PROP_HEALED_ADD);
        float finalAmount = amount * (1.0f + healAdd + healedAdd);
        if (finalAmount <= 0f) return;
        float real = active.heal(finalAmount, false);
        if (real > 0f && player.getWorld() != null) {
            player.getWorld()
                    .broadcastPacket(
                            new PacketEvtBeingHealedNotify(qiqi, active, finalAmount, real));
        }
    }

    private record HealParams(float ratio, float flat) {}

    private static HealParams readParams(Avatar avatar) {
        var skill = GameData.getAvatarSkillDataMap().get(FALLBACK_SKILL_E);
        if (skill == null) return LEVEL_ONE;

        int group = skill.getProudSkillGroupId();
        int level = avatar.getSkillLevelMap().getOrDefault(FALLBACK_SKILL_E, 1);
        int bonus = avatar.getProudSkillBonusMap().getOrDefault(group, 0);
        var skills = GameData.getProudSkillDataMap();
        var proud = skills.get(group * 100 + level + bonus);
        if (proud == null) proud = skills.get(group * 100 + level);
        if (proud == null || proud.getParamList() == null || proud.getParamList().length < 4) {
            return LEVEL_ONE;
        }
        // Qiqi_SkillUpgrade_2 uses %3 and %4 for the Herald, %1 and %2 for attack hits.
        var p = proud.getParamList();
        return new HealParams(p[2], p[3]);
    }
}
