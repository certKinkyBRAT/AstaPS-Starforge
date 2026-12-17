package emu.grasscutter.game.world;

import emu.grasscutter.data.GameData;
import emu.grasscutter.game.quest.enums.ParentQuestState;

/** Handbook 105 uses independent groups. Never repurpose a quest or blossom group for farming. */
final class IceboundCamps {
    static final int MONSTER = 20090101;
    static final int INVESTIGATION = 105;

    private IceboundCamps() {}

    static boolean available(World world, int groupId) {
        // The reconstructed 7.2 camp occupies the centre of Shellspinner's 7.3 arena.
        if (groupId == 133719047 && GameData.getMonsterDataMap().containsKey(26311001)) return false;
        int parentId = switch (groupId) {
            case 133722953 -> 77113; // Awake and Sing, Ye Sleepers in the Dust
            case 133723954 -> 77135; // Where Scales and Calamitous Crystals Remain
            case 133724958 -> 77136; // Let Not All Rivers Run Dry
            default -> 0;
        };
        if (parentId == 0) return true;
        var host = world == null ? null : world.getHost();
        if (host == null || host.getQuestManager() == null) return false;
        var quest = host.getQuestManager().getMainQuestById(parentId);
        return quest != null && (quest.isFinished()
                || quest.getState() == ParentQuestState.PARENT_QUEST_STATE_FINISHED);
    }

    static int mapLayer(int groupId) {
        return switch (groupId) {
            case 133723299, 133723300, 133723301 -> 2901; // Underground Novokitezhgrad
            case 133722952, 133722953 -> 3101; // Kresnik Kristall Mines
            case 133724955 -> 3303; // Waterway to the Falls
            case 133724956, 133724957, 133724958 -> 3302; // Crystal-Tree Grotto
            default -> 0;
        };
    }
}
