package emu.grasscutter.game.quest;

/** 7.3 parent quest IDs, so alternative endings share the same completion receipt. */
public final class QuestFateRewards {
    static final int INTERTWINED_FATE = 223;

    private QuestFateRewards() {}

    public static int count(int parentQuestId) {
        return switch (parentQuestId) {
            // Regional finales through Nod-Krai, then the last available Snezhnaya act in 7.3.
            case 396, 1025, 2021, 3026, 4025, 5029, 6038, 7037 -> 50;
            // Other Archon act endings and interludes. Chapter 1306 has no act ending.
            case 311, 384, 602, 1018, 1016, 8003, 2002, 2007, 2009, 11015, 8007, 1031,
                    3006, 3012, 3018, 3021, 3032, 8012, 4006, 4002, 4018, 4019, 8021,
                    5002, 5007, 5017, 5014, 5026, 8018, 6002, 6011, 6006, 6014, 6020,
                    6026, 6028, 6023, 6017, 3036, 7014, 7009, 7017, 7020, 7031, 7028,
                    7034 -> 10;
            // Last available Story Quest act for each character. For multi-act stories only
            // the second acts of Zhongli, Raiden, Yoimiya, Nahida and Cyno qualify.
            case 463, 466, 485, 10101, 454, 490, 11005, 12003, 10202, 10502,
                    11103, 11012, 10113, 11032, 11045, 11113, 10122, 11123, 12008,
                    12024, 12031, 12026, 12042, 12035, 11026, 13003, 12039, 13008,
                    13022, 13026, 11029, 13032, 13027, 14003, 14009, 14006, 14012,
                    14017, 11035, 14022, 14026, 14030, 13039, 14034, 14039, 5034,
                    16004, 12048, 14046, 15038, 16011, 10013, 16020 -> 10;
            // Only the last part of each Natlan Tribal Chronicle.
            case 15004, 15010, 15016, 15023, 15029, 15032 -> 10;
            default -> 0;
        };
    }
}
