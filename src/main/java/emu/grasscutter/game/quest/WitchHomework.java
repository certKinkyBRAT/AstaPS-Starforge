package emu.grasscutter.game.quest;

import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.avatar.AvatarSkillDepotData.SpecialProudSkillOpens;
import emu.grasscutter.game.avatar.Avatar;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.quest.enums.ParentQuestState;
import emu.grasscutter.game.quest.enums.QuestCond;
import emu.grasscutter.game.quest.enums.QuestState;
import emu.grasscutter.server.packet.send.PacketProudSkillChangeNotify;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Map;

public final class WitchHomework {
    public static final String HEXEREI_LEVEL = "SGV_HexenzirkelLevel";
    private static final String HEXEREI_TAG = "AVATAR_TAG_HEXENZIRKEL";
    private static final int INTRO = 7069001;

    // Replace quest-0 placeholders for the guide and five reviewed mid-quest handoffs.
    private static final Map<Integer, Integer> PREDECESSORS =
            Map.of(
                    INTRO, 39604,
                    1000704, 1000701,
                    1000708, 1000710,
                    1001003, 1001001,
                    1000905, 1000903,
                    1000908, 1000905);

    private WitchHomework() {}

    public static int predecessor(int questId) {
        return PREDECESSORS.getOrDefault(questId, 0);
    }

    static void resumeOnLogin(QuestManager manager) {
        for (var gate : PREDECESSORS.entrySet()) {
            var data = GameData.getQuestDataMap().get(gate.getKey());
            if (data == null || manager.wasSubQuestStarted(data)) continue;
            var parent = manager.getMainQuestById(data.getMainId());
            if (parent != null && parent.isFinished()) continue;
            var accept = data.getAcceptCond();
            if (accept.size() == 1
                    && accept.getFirst().getType() == QuestCond.QUEST_COND_STATE_EQUAL
                    && Arrays.equals(
                            accept.getFirst().getParam(),
                            new int[] {gate.getValue(), QuestState.QUEST_STATE_FINISHED.getValue()})
                    && isFinished(manager, gate.getValue())) {
                manager.addQuest(data);
            }
        }
    }

    public static boolean handlesQuickLaunch(int questId) {
        var data = GameData.getQuestDataMap().get(questId);
        return questId == INTRO
                || GameData.getHexenzirkelTopicDataMap().containsKey(questId)
                || (data != null
                        && GameData.getHexenzirkelTopicDataMap().containsKey(data.getMainId() * 100 + 1));
    }

    public static boolean quickLaunch(Player player, int questId) {
        var manager = player.getQuestManager();
        if (!QuestManager.isQuestingActive()) return false;
        var existing = manager.getQuestById(questId);
        if (existing != null && existing.getState() != QuestState.QUEST_STATE_UNSTARTED) {
            return existing.getState() == QuestState.QUEST_STATE_UNFINISHED;
        }
        if (questId == INTRO) {
            return isFinished(manager, predecessor(INTRO)) && manager.addQuest(INTRO) != null;
        }

        var topic = GameData.getHexenzirkelTopicDataMap().get(questId);
        if (topic == null || !isFinished(manager, INTRO)) return false;
        var avatar = player.getAvatars().getAvatarById(topic.getAvatarId());
        if (avatar == null || avatar.getLevel() < topic.getRequiredAvatarLevel()) return false;

        for (int prerequisite : topic.getRequiredMainQuestIds()) {
            var parent = manager.getMainQuestById(prerequisite);
            if (parent == null || parent.getState() != ParentQuestState.PARENT_QUEST_STATE_FINISHED) {
                return false;
            }
        }
        return manager.addQuest(questId) != null;
    }

    public static boolean isHexereiCandidate(Avatar avatar) {
        return avatar.getAvatarData() != null
                && avatar.getAvatarData().getTags() != null
                && avatar.getAvatarData().getTags().contains(HEXEREI_TAG);
    }

    public static boolean isHexerei(Avatar avatar) {
        if (!isHexereiCandidate(avatar) || avatar.getSkillDepot() == null) return false;
        return avatar.getSkillDepot().getSpecialProudSkillOpens().stream()
                .anyMatch(skill -> skill.getProudSkillGroupId() > 0 && hasUnlocked(avatar, skill));
    }

    public static boolean hasUnlocked(Avatar avatar, SpecialProudSkillOpens skill) {
        if (!isHexereiCandidate(avatar) || avatar.isTrialAvatar()) return true;

        var player = avatar.getPlayer();
        int[] quests = skill.getRequiredQuestIds();
        return player != null
                && quests.length > 0
                && Arrays.stream(quests).allMatch(id -> isFinished(player.getQuestManager(), id));
    }

    private static boolean isFinished(QuestManager manager, int questId) {
        var quest = manager.getQuestById(questId);
        return quest != null && quest.getState() == QuestState.QUEST_STATE_FINISHED;
    }

    static void onQuestFinished(Player player, int questId) {
        boolean changed = false;
        for (var avatar : player.getAvatars()) {
            if (!isHexereiCandidate(avatar) || avatar.getSkillDepot() == null) continue;
            boolean unlocksSkill =
                    avatar.getSkillDepot().getSpecialProudSkillOpens().stream()
                            .anyMatch(skill -> Arrays.stream(skill.getRequiredQuestIds())
                                    .anyMatch(id -> id == questId));
            if (!unlocksSkill) continue;

            var previous = new HashSet<>(avatar.getProudSkillList());
            avatar.recalcStats(true);
            var entity = avatar.getAsEntity();
            if (entity != null) {
                for (int skillId : avatar.getProudSkillList()) {
                    if (previous.contains(skillId)) continue;
                    var skill = GameData.getProudSkillDataMap().get(skillId);
                    for (var ability : entity.getInstancedAbilities()) {
                        if (ability != null) ability.applyOpenConfigSpecials(skill);
                    }
                }
            }
            player.sendPacket(new PacketProudSkillChangeNotify(avatar));
            changed = true;
        }
        if (changed) player.getTeamManager().sendHexereiState();
    }
}
