package emu.grasscutter.game.quest;

import emu.grasscutter.data.GameData;
import emu.grasscutter.data.common.PointData;
import emu.grasscutter.data.excels.avatar.AvatarSkillDepotData.SpecialProudSkillOpens;
import emu.grasscutter.data.excels.quest.HexenzirkelTopicData;
import emu.grasscutter.data.excels.quest.QuestData;
import emu.grasscutter.game.avatar.Avatar;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.quest.enums.QuestCond;
import emu.grasscutter.game.quest.enums.QuestContent;
import emu.grasscutter.game.quest.enums.QuestState;
import emu.grasscutter.server.packet.send.PacketAvatarSkillDepotChangeNotify;
import emu.grasscutter.server.packet.send.PacketProudSkillChangeNotify;
import emu.grasscutter.server.packet.send.PacketScenePointUnlockNotify;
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

    private record DungeonEntrance(int pointId, int dungeonId, int destinationScene) {}

    // The resources retain the dungeon/scene objectives and the later LOCK_POINT actions.
    // Restore access to the corresponding temporary doors when the player reaches the entry step.
    private static final Map<Integer, DungeonEntrance> DUNGEON_ENTRANCES =
            Map.of(
                    1000316, new DungeonEntrance(1766, 1277, 20299),
                    1000404, new DungeonEntrance(1798, 1278, 20300),
                    1000607, new DungeonEntrance(1797, 1280, 20302),
                    1000812, new DungeonEntrance(1809, 1279, 20301),
                    1000810, new DungeonEntrance(1809, 1279, 20301),
                    1000811, new DungeonEntrance(1809, 1279, 20301),
                    7009204, new DungeonEntrance(2049, 1324, 20355),
                    7009608, new DungeonEntrance(2112, 1337, 20369),
                    7615905, new DungeonEntrance(1998, 1323, 20354));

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

    static boolean matchesDungeonEntrance(QuestData data, PointData point, int destinationScene) {
        var door = DUNGEON_ENTRANCES.get(data.getSubId());
        if (door == null
                || point == null
                || destinationScene != door.destinationScene()
                || !"DungeonEntry".equals(point.getType())
                || !point.isForbidSimpleUnlock()
                || point.getDungeonIds() == null
                || Arrays.stream(point.getDungeonIds()).noneMatch(id -> id == door.dungeonId())) {
            return false;
        }
        for (var objective : data.getFinishCond()) {
            int[] params = objective.getParam();
            if (params == null || params.length == 0) continue;
            if (objective.getType() == QuestContent.QUEST_CONTENT_PRESENT_AT_SPECIFIC_SCENE
                    && params[0] == destinationScene) return true;
            if (objective.getType() == QuestContent.QUEST_CONTENT_ENTER_DUNGEON
                    && params.length >= 2
                    && params[0] == door.dungeonId()
                    && params[1] == door.pointId()
                    && "3".equals(objective.getParamStr())) return true;
        }
        return false;
    }

    static void enableDungeonEntrance(GameQuest quest) {
        var door = DUNGEON_ENTRANCES.get(quest.getSubQuestId());
        if (door == null || !QuestManager.isQuestingActive()
                || quest.getState() != QuestState.QUEST_STATE_UNFINISHED
                || quest.getMainQuest().isFinished()) return;
        int sceneId = 3;
        var entry = GameData.getScenePointEntryById(sceneId, door.pointId());
        var dungeon = GameData.getDungeonDataMap().get(door.dungeonId());
        if (entry == null || dungeon == null
                || !matchesDungeonEntrance(quest.getQuestData(), entry.getPointData(), dungeon.getSceneId())) return;

        var player = quest.getOwner();
        boolean changed = player.getUnlockedScenePoints(sceneId).add(door.pointId());
        changed |= player.getForceLockedScenePoints(sceneId).remove(door.pointId());
        if (changed) player.save();
        player.sendPacket(new PacketScenePointUnlockNotify(sceneId, door.pointId()));
    }

    public static boolean handlesQuickLaunch(int questId) {
        var data = GameData.getQuestDataMap().get(questId);
        return questId == INTRO
                || GameData.getHexenzirkelTopicDataMap().containsKey(questId)
                || (data != null
                        && GameData.getHexenzirkelTopicDataMap().containsKey(data.getMainId() * 100 + 1));
    }

    static boolean isHomeworkParent(int parentQuestId) {
        var intro = GameData.getQuestDataMap().get(INTRO);
        return (intro != null && intro.getMainId() == parentQuestId)
                || findTopicForParent(parentQuestId) != null;
    }

    private static HexenzirkelTopicData findTopicForParent(int parentQuestId) {
        return GameData.getHexenzirkelTopicDataMap().values().stream()
                .filter(entry -> {
                    var starter = GameData.getQuestDataMap().get(entry.getQuestId());
                    return starter != null && starter.getMainId() == parentQuestId;
                })
                .findFirst()
                .orElse(null);
    }

    public static boolean acceptFromDictionary(Player player, int parentQuestId) {
        var topic = findTopicForParent(parentQuestId);
        if (topic == null || !QuestManager.isQuestingActive()) return false;

        var manager = player.getQuestManager();
        var parent = manager.getMainQuestById(parentQuestId);
        if (parent != null && !QuestManager.canResumeUnlinkedParent(parent)) return true;
        return quickLaunch(player, topic.getQuestId());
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

        // The Dictionary can send these requests before the suggested story quests are cleared.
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
            player.sendPacket(new PacketAvatarSkillDepotChangeNotify(avatar));
            changed = true;
        }
        if (changed) player.getTeamManager().sendHexereiState();
    }
}
