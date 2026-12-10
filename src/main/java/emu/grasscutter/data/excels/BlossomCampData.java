package emu.grasscutter.data.excels;

import emu.grasscutter.data.GameResource;
import emu.grasscutter.data.ResourceType;
import com.google.gson.annotations.SerializedName;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import lombok.Getter;

/** Original 7.1 BlossomGroups: authored encounter groups and their next-camp graph. */
@Getter
@ResourceType(name = "BlossomGroupsExcelConfigData.json")
public final class BlossomCampData extends GameResource {
    private int id;
    private int cityId;
    private int sectionId;
    @SerializedName(value = "limit_level", alternate = {"limitLevel"})
    private int limit_level;
    private List<Integer> refreshTypeVec;
    private List<Integer> newGroupVec;
    private List<Integer> nextCampIdVec;

    /** Complete the 7.2 Port Belovodye rotation when loading a pre-7.2 camp table. */
    public static void addPortBelovodye(Map<Integer, BlossomCampData> camps) {
        var starts = List.of(808001001, 808002001, 808003001);
        if (!camps.containsKey(starts.getFirst())) return;
        for (int i = 0; i < 3; i++) {
            var row = new BlossomCampData();
            row.id = 808006001 + i;
            row.cityId = 8;
            row.sectionId = 8006;
            row.limit_level = 18;
            row.refreshTypeVec = List.of(1, 3);
            row.newGroupVec = List.of(133746001 + i);
            row.nextCampIdVec = i == 2 ? starts : List.of(row.id + 1);
            camps.putIfAbsent(row.id, row);
        }
        for (int start : starts) {
            var end = camps.get(start + 2);
            var oldEdges = starts.stream().filter(id -> id != start).toList();
            if (end != null && oldEdges.equals(end.nextCampIdVec)) {
                end.nextCampIdVec = new ArrayList<>(oldEdges);
                end.nextCampIdVec.add(808006001);
            }
        }
    }

    @Override
    public int getId() {
        return id;
    }

    public int getLimitLevel() {
        return limit_level;
    }
}
