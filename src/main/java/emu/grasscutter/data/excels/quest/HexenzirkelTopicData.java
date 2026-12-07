package emu.grasscutter.data.excels.quest;

import com.google.gson.annotations.SerializedName;
import emu.grasscutter.data.GameResource;
import emu.grasscutter.data.ResourceType;
import lombok.Getter;

@ResourceType(name = "HexenzirkelTopicExcelConfigData.json")
@Getter
public class HexenzirkelTopicData extends GameResource {
    private int questId;
    private int avatarId;

    @SerializedName(value = "requiredAvatarLevel", alternate = "JIOBOGGBONI")
    private int requiredAvatarLevel;

    @SerializedName(value = "requiredMainQuestIds", alternate = "ILADHBPPBNA")
    private int[] requiredMainQuestIds = {};

    @Override
    public int getId() {
        return questId;
    }
}
