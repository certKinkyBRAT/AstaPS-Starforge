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
    private static final int BURST_SKILL_ID = 10495;
    private static final int BURST_SKILL_GROUP = 4939;
    private static final int BURST_DURATION_INDEX = 3;

    private YoimiyaConstellations() {}

    static Map<String, Float> overrides(Avatar avatar, String abilityName) {
        if (avatar.getAvatarId() != AVATAR_ID || abilityName == null) return Map.of();
        return overrides(
                abilityName,
                avatar.getTalentIdList(),
                "Avatar_Yoimiya_ElementalBurst_SetTag".equals(abilityName)
                        ? baseBurstDuration(avatar)
                        : 0f);
    }

    private static float baseBurstDuration(Avatar avatar) {
        int level = avatar.getSkillLevelMap().getOrDefault(BURST_SKILL_ID, 1);
        var skill = GameData.getProudSkillDataMap().get(BURST_SKILL_GROUP * 100 + level);
        float[] params = skill == null ? null : skill.getParamList();
        return params != null && params.length > BURST_DURATION_INDEX
                ? params[BURST_DURATION_INDEX]
                : 10f;
    }

    static Map<String, Float> overrides(String abilityName, IntSet unlocked, float burstDuration) {
        return switch (abilityName) {
            case "Avatar_Yoimiya_ElementalBurst_SetTag" -> {
                Map<String, Float> values = new HashMap<>();
                if (unlocked.contains(491)) values.put("Duration_Max", burstDuration + 4f);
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
                    unlocked.contains(496) ? Map.of("TalentArrowRatio", 1f) : Map.of();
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
