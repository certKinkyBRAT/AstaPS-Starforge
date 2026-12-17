package emu.grasscutter.game.systems;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.data.GameData;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.ElementType;
import emu.grasscutter.net.proto.GameplayRecommendationElementWeaponResponse._GameplayRecommendationElementWeaponResponse;
import emu.grasscutter.net.proto.GameplayRecommendationSkillResponseOuterClass.GameplayRecommendationSkillResponse;
import emu.grasscutter.net.proto.GameplayRecommendationWeaponResponse._GameplayRecommendationWeaponResponse;
import emu.grasscutter.net.proto.GameplayRecommendationWeaponSourceType._GameplayRecommendationWeaponSourceType;
import emu.grasscutter.net.proto.GameplayRecommendationWeaponUsageRate._GameplayRecommendationWeaponUsageRate;
import emu.grasscutter.net.proto.GameplayRecommendationWeaponUseData._GameplayRecommendationWeaponUseData;
import emu.grasscutter.net.proto.GetGameplayRecommendationReqOuterClass.GetGameplayRecommendationReq;
import emu.grasscutter.net.proto.GetGameplayRecommendationRspOuterClass.GetGameplayRecommendationRsp;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.utils.FileUtils;
import emu.grasscutter.utils.JsonUtils;
import java.nio.file.Files;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;

public final class TrainingGuide {
    private TrainingGuide() {}

    record Profile(int avatarId, ElementType elementType, int skillDepotId,
                   List<Integer> skills, List<List<Integer>> weapons, List<Integer> talents) {
        List<Integer> rankedTalents() {
            var ranked = new LinkedHashSet<>(skills);
            ranked.addAll(talents);
            return List.copyOf(ranked);
        }
    }

    private static final Map<Integer, List<Profile>> profiles = load();

    private static Map<Integer, List<Profile>> load() {
        var result = new HashMap<Integer, List<Profile>>();
        try (var in = TrainingGuide.class.getResourceAsStream("/TrainingGuideProfiles.json")) {
            var reader = new InputStreamReader(Objects.requireNonNull(in), StandardCharsets.UTF_8);
            for (var profile : JsonUtils.loadToList(reader, Profile.class)) {
                result.computeIfAbsent(profile.avatarId(), ignored -> new ArrayList<>()).add(profile);
            }
        } catch (IOException | RuntimeException e) {
            Grasscutter.getLogger().error("Unable to load Training Guide profiles", e);
        }
        var path = FileUtils.getDataUserPath("TrainingGuideProfiles.json");
        if (Files.isRegularFile(path)) {
            try (var reader = Files.newBufferedReader(path)) {
                var overrides = JsonUtils.loadToList(reader, Profile.class);
                for (var profile : overrides) {
                    var choices = result.get(profile.avatarId());
                    if (choices != null) choices.replaceAll(base -> compatible(base, profile) ? profile : base);
                }
            } catch (IOException | RuntimeException e) {
                Grasscutter.getLogger().warn("Unable to load Training Guide overrides", e);
            }
        }
        return result;
    }

    static boolean compatible(Profile base, Profile profile) {
        return base.avatarId() == profile.avatarId() && base.skillDepotId() == profile.skillDepotId()
                && base.elementType() == profile.elementType() && base.talents().equals(profile.talents())
                && profile.skills() != null && !profile.skills().isEmpty()
                && base.talents().containsAll(profile.skills())
                && profile.weapons() != null && !profile.weapons().isEmpty()
                && profile.weapons().stream().allMatch(group -> group != null && !group.isEmpty()
                        && group.stream().allMatch(id -> id != null && id > 0));
    }

    static Profile find(int avatarId, int element, int depot) {
        var choices = profiles.getOrDefault(avatarId, List.of());
        for (var profile : choices) {
            if (depot != 0 ? profile.skillDepotId() == depot
                    : element != 0 ? profile.elementType().getValue() == element
                    : choices.size() == 1) return profile;
        }
        return null;
    }

    public static List<Integer> talentPriority(int id, int depot) {
        var profile = find(id, 0, depot);
        return profile == null ? List.of() : List.copyOf(profile.skills());
    }

    public static List<Integer> talentSlots(int id, int depot) {
        var profile = find(id, 0, depot);
        if (profile != null) return List.copyOf(profile.talents());
        // New characters can be bookmarked before a ranked build is available.
        var data = GameData.getAvatarSkillDepotDataMap().get(depot);
        if (data == null || data.getSkills() == null || data.getSkills().size() < 2
                || data.getEnergySkill() <= 0) return List.of();
        var slots = List.of(data.getSkills().get(0), data.getSkills().get(1), data.getEnergySkill());
        return slots.stream().allMatch(skill -> skill > 0) ? slots : List.of();
    }

    static GetGameplayRecommendationRsp gameplay(
            GetGameplayRecommendationReq req, int avatarElement, Player player) {
        int id = req.getAvatarId();
        var response = GetGameplayRecommendationRsp.newBuilder().setAvatarId(id).setType(req.getType());
        switch (req.getDetailCase()) {
            case SKILLREQUEST -> {
                int depot = req.getSkillRequest().getSkillDepotId();
                var profile = find(id, avatarElement, depot);
                var skills = GameplayRecommendationSkillResponse.newBuilder().setSkillDepotId(depot);
                skills.addAllSkillIdList(profile == null ? talentSlots(id, depot) : profile.rankedTalents());
                response.setSkillResponse(skills);
            }
            case WEAPONREQUEST -> response.setWeaponResponse(
                    _GameplayRecommendationWeaponResponse.newBuilder()
                            .addAllWeaponList(weapons(find(id, avatarElement, 0), player)));
            case ELEMENTWEAPONREQUEST -> {
                int element = req.getElementWeaponRequest().getElementType();
                var profile = find(id, element == 0 ? avatarElement : element, 0);
                response.setElementWeaponResponse(_GameplayRecommendationElementWeaponResponse.newBuilder()
                        .setElementType(element).addAllWeaponList(weapons(profile, player)));
            }
            default -> response.setRetcode(Retcode.RET_FAIL_VALUE);
        }
        return response.build();
    }

    private static List<_GameplayRecommendationWeaponUseData> weapons(Profile profile, Player player) {
        if (profile == null) return List.of();
        var forgeable = new HashSet<Integer>();
        for (var recipe : GameData.getForgeDataMap().values()) {
            if (recipe.getPlayerLevel() <= player.getLevel() && (recipe.isDefaultShow()
                    || player.getUnlockedForgingBlueprints().contains(recipe.getId()))) {
                forgeable.add(recipe.getResultItemId());
            }
        }
        var result = new ArrayList<_GameplayRecommendationWeaponUseData>();
        // The guide ranks options, including ties. Translate ranks into the three client tiers.
        int rank = 0;
        for (var group : profile.weapons()) {
            var tier = rank == 0 ? _GameplayRecommendationWeaponUsageRate._GameplayRecommendationWeaponUsageRate_HIGH
                    : rank <= 2 ? _GameplayRecommendationWeaponUsageRate._GameplayRecommendationWeaponUsageRate_MID
                    : _GameplayRecommendationWeaponUsageRate._GameplayRecommendationWeaponUsageRate_LOW;
            for (int weapon : group) {
                var source = player.getInventory().getItemCountById(weapon) > 0
                        ? _GameplayRecommendationWeaponSourceType._GameplayRecommendationWeaponSourceType_IN_BAG
                        : forgeable.contains(weapon) ? _GameplayRecommendationWeaponSourceType._GameplayRecommendationWeaponSourceType_CAN_FORGE
                        : _GameplayRecommendationWeaponSourceType._GameplayRecommendationWeaponSourceType_NONE;
                result.add(_GameplayRecommendationWeaponUseData.newBuilder().setUseWeaponId(weapon)
                        .setSource(source).setUsageRate(tier).build());
            }
            rank++;
        }
        return result;
    }
}
