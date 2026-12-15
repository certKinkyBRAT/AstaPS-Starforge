package emu.grasscutter.data.excels;

import com.google.gson.annotations.SerializedName;
import emu.grasscutter.data.*;
import lombok.Getter;

@Getter
@ResourceType(name = "ReputationQuestExcelConfigData.json")
public class ReputationQuestData extends GameResource {
    @SerializedName(value = "ParentQuestId", alternate = {"parentQuestId"})
    private int parentQuestId;

    private int cityId;
    private int rewardId;

    @Override
    public int getId() {
        return parentQuestId;
    }
}
