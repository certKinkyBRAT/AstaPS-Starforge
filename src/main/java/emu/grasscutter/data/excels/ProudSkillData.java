package emu.grasscutter.data.excels;

import dev.morphia.annotations.Transient;
import emu.grasscutter.data.*;
import emu.grasscutter.data.common.*;
import it.unimi.dsi.fastutil.objects.*;
import java.util.*;
import lombok.Getter;

@ResourceType(name = "ProudSkillExcelConfigData.json")
public class ProudSkillData extends GameResource {
    private static final int YOIMIYA_SKILL_GROUP_ID = 4932;
    private static final int YOIMIYA_BURST_GROUP_ID = 4939;
    private static final int YOIMIYA_NORMAL_ATTACK_GROUP_ID = 4931;
    private static final int SKILL_COOLDOWN_PARAM_INDEX = 2;
    private int proudSkillId;
    @Getter private int proudSkillGroupId;
    @Getter private int level;
    @Getter private int coinCost;
    @Getter private int breakLevel;
    @Getter private int proudSkillType;
    @Getter private String openConfig;
    @Getter private List<ItemParamData> costItems;
    @Getter private List<String> filterConds;
    @Getter private List<String> lifeEffectParams;
    @Getter private FightPropData[] addProps;
    @Getter private float[] paramList;
    @Getter private long[] paramDescList;
    @Getter private long nameTextMapHash;
    @Transient private Iterable<ItemParamData> totalCostItems;

    @Transient @Getter
    private Object2FloatMap<String> paramListMap = new Object2FloatOpenHashMap<>();

    @Override
    public int getId() {
        return proudSkillId;
    }

    public Iterable<ItemParamData> getTotalCostItems() {
        if (this.totalCostItems == null) {
            List<ItemParamData> total =
                    (this.costItems != null) ? new ArrayList<>(this.costItems) : new ArrayList<>(1);
            if (this.coinCost > 0) total.add(new ItemParamData(202, this.coinCost));
            this.totalCostItems = total;
        }
        return this.totalCostItems;
    }

    @Override
    public void onLoad() {
        // Fight props
        var parsed = new ArrayList<FightPropData>(getAddProps().length);
        for (var prop : getAddProps()) {
            if (prop.getPropType() != null && prop.getValue() != 0f) {
                prop.onLoad();
                parsed.add(prop);
            }
        }

        this.addProps = parsed.toArray(new FightPropData[0]);

        if (proudSkillGroupId == YOIMIYA_SKILL_GROUP_ID
                && paramList.length > SKILL_COOLDOWN_PARAM_INDEX) {
            paramList[SKILL_COOLDOWN_PARAM_INDEX] = 10f;
            // The first slot drives the arrow. The fourth includes its baseline 100%.
            float arrowBonus = (proudSkillId % 100) * 0.50f;
            paramList[0] += arrowBonus;
            if (paramList.length > 3) paramList[3] += arrowBonus;
        }
        if (proudSkillGroupId == YOIMIYA_BURST_GROUP_ID && paramList.length > 1) {
            // Initial burst and Aurous Blaze share the same additive talent bonus.
            float burstBonus = (proudSkillId % 100) * 0.75f;
            paramList[0] += burstBonus;
            paramList[1] += burstBonus;
        }
        if (proudSkillGroupId == YOIMIYA_NORMAL_ATTACK_GROUP_ID && paramList.length >= 5) {
            float bonus = (proudSkillId % 100) * 0.25f;
            paramList[1] += bonus;
            paramList[2] += bonus;
            paramList[4] += bonus;
        }
        for (int i = 0; i < paramList.length; i++) {
            this.paramListMap.put(Integer.toString(i + 1), paramList[i]);
        }
    }
}
