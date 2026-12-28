package emu.grasscutter.game.quest;

import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.quest.enums.QuestContent;
import emu.grasscutter.server.packet.send.PacketLevelTagDataNotify;

/** The three pairs of 7.3 Dream Stone level tags and their persistent scene tags. */
public enum SumeruDream {
    VANARANA(12, 133301306, 38, 1094, "3.0_Dream", 39, 1093, "3.0_Reality"),
    CAVE(19, 133303042, 56, 1120, "3.0_CaveForest_Reality", 55, 1121, "3.0_CaveForest_Dream"),
    GARDEN(20, 133301103, 57, 1110, "3.0_Mdg_real", 58, 1111, "3.0_Mdg_dream");

    private final int family, group, initial, initialScene, other, otherScene;
    private final String initialName, otherName;

    SumeruDream(int family, int group, int initial, int initialScene, String initialName,
            int other, int otherScene, String otherName) {
        this.family = family;
        this.group = group;
        this.initial = initial;
        this.initialScene = initialScene;
        this.initialName = initialName;
        this.other = other;
        this.otherScene = otherScene;
        this.otherName = otherName;
    }

    public static SumeruDream forGroup(int group) {
        for (var pair : values()) if (pair.group == group) return pair;
        return null;
    }

    public static SumeruDream forTag(int tag) {
        for (var pair : values()) if (tag == pair.initial || tag == pair.other) return pair;
        return null;
    }

    public String nameOf(int tag) {
        return tag == initial ? initialName : tag == other ? otherName : "";
    }

    public int current(Player player, int family) {
        if (family != this.family || player == null) return 0;
        return player.getProgressManager().checkSceneTag(3, otherScene) ? other : initial;
    }

    public boolean matches(Player player, int tag) {
        return current(player, family) == tag;
    }

    public boolean apply(Player player, int tag) {
        if (player == null || tag != initial && tag != other) return false;
        var progress = player.getProgressManager();
        progress.delSceneTag(3, tag == initial ? otherScene : initialScene);
        progress.addSceneTag(3, tag == initial ? initialScene : otherScene);
        player.sendPacket(new PacketLevelTagDataNotify(new int[] {tag}));
        player.getQuestManager().queueEvent(QuestContent.QUEST_CONTENT_SCENE_LEVEL_TAG_EQ, tag);
        return true;
    }
}
