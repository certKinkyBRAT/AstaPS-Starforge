package emu.grasscutter.data.excels;

import emu.grasscutter.data.*;
import emu.grasscutter.data.ResourceType.LoadPriority;
import emu.grasscutter.data.common.ItemParamData;
import java.util.List;
import lombok.Getter;

@ResourceType(
        name = {"ForgeExcelConfigData.json"},
        loadPriority = LoadPriority.HIGHEST)
@Getter
public class ForgeData extends GameResource {
    private static final int MYSTIC_ENHANCEMENT_ORE = 104013;

    @Getter
    private int id;

    private int playerLevel;
    private boolean isDefaultShow;
    private int forgeType;
    private int showItemId;
    private int resultItemId;
    private int resultItemCount;
    private int forgeTime;
    private int queueNum;
    private int scoinCost;
    private int priority;
    private int forgePoint;
    private List<ItemParamData> materialItems;

    // Both starting and cancelling an order must use the same point cost.
    public int getForgePoint() {
        return 0;
    }

    public boolean standardMystic() {
        return resultItemId == MYSTIC_ENHANCEMENT_ORE && resultItemCount == 1;
    }

    public int getQueueNum() {
        return standardMystic() ? 100 : queueNum;
    }

    public int getScoinCost() {
        return Math.multiplyExact(scoinCost, 5);
    }

    public int getForgeTime() {
        // The Resin recipe already produces six ores in five seconds.
        return standardMystic() ? 5 : forgeTime;
    }
}
