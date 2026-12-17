package emu.grasscutter.game.player;

import dev.morphia.annotations.Entity;
import emu.grasscutter.game.props.PlayerProperty;
import emu.grasscutter.game.systems.TrainingGuide;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.AvatarTrainingPlanDataNotifyOuterClass.AvatarTrainingPlanDataNotify;
import emu.grasscutter.net.proto.AvatarTrainingPlanOuterClass.AvatarTrainingPlan;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class TrainingPlans {
    private TrainingPlans() {}

    static final int MAX_PLANS = 4;

    @Entity(useDiscriminator = false)
    public static final class Goal {
        private int avatarLevel;
        private int weaponLevel;
        private List<Integer> skillIds = new ArrayList<>();
        private List<Integer> skillLevels = new ArrayList<>();

        public Goal() {}

        Goal(AvatarTrainingPlan plan) {
            avatarLevel = plan.getAvatarLevel();
            weaponLevel = plan.getWeaponLevel();
            skillIds.addAll(plan.getSkillIdListList());
            skillLevels.addAll(plan.getSkillLevelListList());
        }

        AvatarTrainingPlan toProto(int id) {
            return AvatarTrainingPlan.newBuilder().setAvatarId(id)
                    .setAvatarLevel(avatarLevel).setWeaponLevel(weaponLevel)
                    .addAllSkillIdList(skillIds).addAllSkillLevelList(skillLevels).build();
        }
    }

    static boolean valid(AvatarTrainingPlan plan, Set<Integer> skills) {
        if (plan.getAvatarLevel() < 0 || plan.getAvatarLevel() > 100
                || plan.getWeaponLevel() < 0 || plan.getWeaponLevel() > 90
                || plan.getSkillIdListCount() != plan.getSkillLevelListCount()
                || plan.getSkillIdListCount() > 3) return false;
        var seen = new HashSet<Integer>();
        for (int id : plan.getSkillIdListList()) {
            if (id <= 0 || !seen.add(id) || !skills.contains(id)) return false;
        }
        return plan.getSkillLevelListList().stream().allMatch(level -> level >= 0 && level <= 10);
    }

    // Plan slots follow the depot order. A guide can omit an attack that needs no investment.
    // Keep existing targets by ID and leave omitted talents at their current base levels.
    static AvatarTrainingPlan withSlots(AvatarTrainingPlan plan, int depot, java.util.Map<Integer, Integer> levels) {
        var slots = TrainingGuide.talentSlots(plan.getAvatarId(), depot);
        if (slots.isEmpty()) return plan;
        var result = plan.toBuilder().clearSkillIdList().clearSkillLevelList();
        for (int skill : slots) {
            int i = plan.getSkillIdListList().indexOf(skill);
            int target = i >= 0 && i < plan.getSkillLevelListCount()
                    ? plan.getSkillLevelList(i) : levels.getOrDefault(skill, 1);
            result.addSkillIdList(skill).addSkillLevelList(Math.min(10, target));
        }
        return result.build();
    }

    private static AvatarTrainingPlan withSlots(AvatarTrainingPlan plan, emu.grasscutter.game.avatar.Avatar avatar) {
        return withSlots(plan, avatar.getSkillDepotId(),
                avatar.getSkillDepot() == null ? java.util.Map.of() : avatar.getSkillLevelMap());
    }

    // TrainingGuideAdviserLevel and TrainingGuideAdviserWeapon share the same level caps.
    static int targetLevel(int worldLevel) {
        return switch (worldLevel) {
            case 0 -> 20;
            case 1 -> 40;
            case 2 -> 50;
            case 3 -> 60;
            case 4 -> 70;
            case 5, 6 -> 80;
            default -> 90;
        };
    }

    public static void toggle(Player player, int id, boolean add) {
        var progress = player.getPlayerProgress();
        var avatar = player.getAvatars().getAvatarById(id);
        if (avatar == null || avatar.isTrialAvatar()) return;
        if (progress.trainingPlans().containsKey(id) == add) {
            player.sendPacket(snapshot(player));
            return;
        }

        Goal goal = null;
        if (add) {
            int limit = Math.max(player.getWorldLevel(),
                    player.getProperties().getOrDefault(PlayerProperty.PROP_PLAYER_WORLD_LEVEL_LIMIT.getId(), 0));
            int target = targetLevel(limit);
            var weapon = avatar.getWeapon();
            int weaponCap = weapon == null ? 0 : switch (weapon.getItemData().getRankLevel()) {
                case 1, 2 -> 70;
                default -> 90;
            };
            var plan = AvatarTrainingPlan.newBuilder().setAvatarId(id)
                    .setAvatarLevel(Math.max(target, avatar.getLevel()))
                    .setWeaponLevel(Math.min(weaponCap, target));
            int talentLevel = switch (limit) {
                case 0, 1 -> 1;
                case 2 -> 2;
                case 3 -> 4;
                case 4 -> 6;
                case 5, 6 -> 8;
                default -> 10;
            };
            for (int skill : TrainingGuide.talentPriority(id, avatar.getSkillDepotId())) {
                plan.addSkillIdList(skill).addSkillLevelList(talentLevel);
            }
            goal = new Goal(withSlots(plan.build(), avatar));
        }
        if (progress.updateTrainingPlan(id, goal)) player.save();
        player.sendPacket(snapshot(player));
    }

    public static boolean update(Player player, AvatarTrainingPlan plan) {
        int id = plan.getAvatarId();
        var avatar = player.getAvatars().getAvatarById(id);
        if (avatar == null || avatar.isTrialAvatar() || avatar.getSkillDepot() == null) return false;
        // The 7.3 editor sends targets in slot order without the skill IDs in the login snapshot.
        if (plan.getSkillIdListCount() == 0 && plan.getSkillLevelListCount() != 0) {
            var slots = TrainingGuide.talentSlots(id, avatar.getSkillDepotId());
            if (slots.size() != plan.getSkillLevelListCount()) return false;
            plan = plan.toBuilder().addAllSkillIdList(slots).build();
        }
        var skills = new HashSet<Integer>();
        avatar.getSkillDepot().getSkillsAndEnergySkill().forEach(skills::add);
        if (!valid(plan, skills)) return false;
        boolean clear = plan.getAvatarLevel() == 0 && plan.getWeaponLevel() == 0
                && plan.getSkillIdListCount() == 0;
        return player.getPlayerProgress().updateTrainingPlan(id, clear ? null : new Goal(plan));
    }

    public static BasePacket snapshot(Player player) {
        var data = AvatarTrainingPlanDataNotify.newBuilder();
        player.getPlayerProgress().trainingPlans().forEach((id, goal) -> {
            var avatar = player.getAvatars().getAvatarById(id);
            if (avatar != null && !avatar.isTrialAvatar()) data.addPlanList(withSlots(goal.toProto(id), avatar));
        });
        var packet = new BasePacket(PacketOpcodes.AvatarTrainingPlanDataNotify, true);
        packet.setData(data);
        return packet;
    }
}
