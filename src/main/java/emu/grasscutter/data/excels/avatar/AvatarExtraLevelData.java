package emu.grasscutter.data.excels.avatar;

import com.google.gson.annotations.SerializedName;
import emu.grasscutter.data.GameResource;
import emu.grasscutter.data.ResourceType;
import emu.grasscutter.data.common.ItemParamData;
import java.util.List;

@ResourceType(name = "AvatarExtraLevelExcelConfigData.json")
public final class AvatarExtraLevelData extends GameResource {
    @SerializedName(
            value = "DEJBOJMHHJB",
            alternate = {"GGCNFKENPPB", "LFKJOBPEIKM"})
    private int fromLevel;

    @SerializedName(
            value = "BBPEGJLEEEC",
            alternate = {"LCBMNGNFOCE", "DKLMGPLCDGG"})
    private int toLevel;

    private List<ItemParamData> costItems;

    @Override
    public int getId() {
        return this.fromLevel;
    }

    public int getToLevel() {
        return this.toLevel;
    }

    public List<ItemParamData> getCostItems() {
        return this.costItems;
    }
}
