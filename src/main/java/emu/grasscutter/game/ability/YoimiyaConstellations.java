package emu.grasscutter.game.ability;

import emu.grasscutter.data.GameData;
import emu.grasscutter.game.avatar.Avatar;
import emu.grasscutter.net.proto.AbilityInvokeArgumentOuterClass.AbilityInvokeArgument;
import emu.grasscutter.net.proto.AbilityInvokeEntryHeadOuterClass.AbilityInvokeEntryHead;
import emu.grasscutter.net.proto.AbilityInvokeEntryOuterClass.AbilityInvokeEntry;
import emu.grasscutter.net.proto.AbilityScalarValueEntryOuterClass.AbilityScalarValueEntry;
import emu.grasscutter.net.proto.AbilityStringOuterClass.AbilityString;
import emu.grasscutter.utils.Utils;
import it.unimi.dsi.fastutil.ints.IntSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class YoimiyaConstellations {
    static final int AVATAR_ID = 10000049;
    static final int BURST_SKILL_ID = 10495;
    private static final int BURST_SKILL_GROUP = 4939;
    private static final int BURST_DURATION_INDEX = 3;
    static final int SKILL_ID = 10492;
    private static final int SKILL_GROUP = 4932;
    private static final int NORMAL_ATTACK_ID = 10491;
    private static final int NORMAL_ATTACK_GROUP = 4931;

    private YoimiyaConstellations() {}

    // Niwabi Fire-Dance's five normal arrow types and the initial Burst projectile.
    static boolean isSkillProjectile(int gadgetId) {
        return (gadgetId >= 41049021 && gadgetId <= 41049025) || gadgetId == 41049014;
    }

    static float burstDuration(Avatar avatar) {
        var params = effectiveSkillParams(avatar, BURST_SKILL_ID, BURST_SKILL_GROUP);
        return extendedDuration(avatar.getTalentIdList(), baseDuration(params));
    }

    private static float baseDuration(float[] params) {
        return params != null && params.length > BURST_DURATION_INDEX
                ? params[BURST_DURATION_INDEX] : 10f;
    }

    private static float extendedDuration(IntSet unlocked, float base) {
        return unlocked.contains(491) ? base + 4f : base;
    }

    static Map<String, Float> overrides(Avatar avatar, String abilityName) {
        if (avatar.getAvatarId() != AVATAR_ID || abilityName == null) return Map.of();
        var unlocked = avatar.getTalentIdList();
        if ("Avatar_Yoimiya_ElementalBurst_SetTag".equals(abilityName)) {
            float[] params = effectiveSkillParams(avatar, BURST_SKILL_ID, BURST_SKILL_GROUP);
            float duration = baseDuration(params);
            var values = new HashMap<>(overrides(abilityName, unlocked, duration));
            if (params != null && params.length > 1) values.put("Damage_Perhit", params[1]);
            return values;
        }
        if ("Bullet_Yoimiya_ElementalBurst_Material".equals(abilityName)) {
            float[] params = effectiveSkillParams(avatar, BURST_SKILL_ID, BURST_SKILL_GROUP);
            return params != null && params.length > 0
                    ? Map.of("ElementalBurst_Damage", params[0]) : Map.of();
        }
        if ("Bullet_Yoimiya_NormalAttack_Handler".equals(abilityName)) {
            float[] params = effectiveSkillParams(avatar, SKILL_ID, SKILL_GROUP);
            var values = new HashMap<>(overrides(abilityName, unlocked, 0f));
            if (params != null && params.length > 0) values.put("ElementalArtRaito", 1f + params[0]);
            float[] normal = effectiveSkillParams(avatar, NORMAL_ATTACK_ID, NORMAL_ATTACK_GROUP);
            if (normal != null && normal.length >= 5) {
                values.put("NormalAttack_02", normal[1]);
                values.put("NormalAttack_03", normal[2]);
                values.put("NormalAttack_05", normal[4]);
            }
            return values;
        }
        return overrides(abilityName, unlocked, 0f);
    }

    private static float[] effectiveSkillParams(Avatar avatar, int skillId, int skillGroup) {
        if (avatar.getSkillDepot() == null) return null;
        int baseLevel = avatar.getSkillLevelMap().getOrDefault(skillId, 1);
        int bonus = avatar.getProudSkillBonusMap().getOrDefault(skillGroup, 0);
        var rows = GameData.getProudSkillDataMap();
        var skill = rows.get(skillGroup * 100 + Math.min(15, baseLevel + bonus));
        if (skill == null) skill = rows.get(skillGroup * 100 + baseLevel);
        return skill == null ? null : skill.getParamList();
    }

    static Map<String, Float> overrides(String abilityName, IntSet unlocked, float burstDuration) {
        return switch (abilityName) {
            case "Avatar_Yoimiya_ElementalBurst_SetTag" -> {
                Map<String, Float> values = new HashMap<>();
                if (unlocked.contains(491)) values.put("Duration_Max", extendedDuration(unlocked, burstDuration));
                if (unlocked.contains(494)) values.put("CdDelta", -2.5f);
                yield Map.copyOf(values);
            }
            case "Avatar_Yoimiya_Talent_KillAndAdd" ->
                    unlocked.contains(491) ? Map.of("Rate", 0.4f, "Time", 30f) : Map.of();
            case "Avatar_Yoimiya_Talent_FireUpWhenCritic" ->
                    unlocked.contains(492) ? Map.of("FireUp", 0.5f, "Dura", 10f) : Map.of();
            case "Avatar_Yoimiya_Talent_ExtraBullet" ->
                    unlocked.contains(496) ? Map.of("Chance", 1f) : Map.of();
            case "Bullet_Yoimiya_NormalAttack_Handler" ->
                    unlocked.contains(496) ? Map.of("TalentArrowRatio", 4f) : Map.of();
            default -> Map.of();
        };
    }

    static List<AbilityInvokeEntry> buildInvokes(
            int entityId, int instanceId, Map<String, Float> overrides) {
        return overrides.entrySet().stream()
                .map(entry -> AbilityInvokeEntry.newBuilder()
                        .setEntityId(entityId)
                        .setArgumentType(
                                AbilityInvokeArgument.AbilityInvokeArgument_ABILITY_META_OVERRIDE_PARAM)
                        .setHead(AbilityInvokeEntryHead.newBuilder().setInstancedAbilityId(instanceId))
                        .setAbilityData(AbilityScalarValueEntry.newBuilder()
                                .setKey(AbilityString.newBuilder()
                                        .setHash(Utils.abilityHash(entry.getKey())))
                                .setFloatValue(entry.getValue())
                                .build()
                                .toByteString())
                        .build())
                .toList();
    }
}
