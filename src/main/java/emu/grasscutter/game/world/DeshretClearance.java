package emu.grasscutter.game.world;

import emu.grasscutter.game.entity.EntityGadget;
import emu.grasscutter.game.entity.gadget.OfferingHelper;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.quest.enums.QuestState;
import emu.grasscutter.scripts.constants.EventType;
import emu.grasscutter.scripts.data.ScriptArgs;
import java.util.*;

/** The seven SetChainLevel groups and the recovery quests listed by V3_1/SetChainLevel. */
public final class DeshretClearance {
    private DeshretClearance() {}

    private record Source(int group, int quest, int chain) {}
    private static final List<Source> SOURCES = List.of(
            new Source(133310289, 7305246, 100004),
            new Source(133309006, 7305442, 100004),
            new Source(133309499, 7322101, 100004),
            new Source(133309497, 7322201, 100004),
            new Source(133309500, 7308305, 100004),
            new Source(133309005, 7305437, 100006),
            new Source(133308095, 7308301, 100007));

    public static Map<Integer, Integer> levels(Player host) {
        var result = new HashMap<Integer, Integer>();
        synchronized (host.getDeshretClearanceSources()) {
            for (var source : SOURCES) {
                var quest = host.getQuestManager() == null ? null
                        : host.getQuestManager().getQuestById(source.quest);
                if (host.getDeshretClearanceSources().contains(source.group)
                        || (quest != null && quest.getState() == QuestState.QUEST_STATE_FINISHED))
                    result.merge(source.chain, 1, Integer::sum);
            }
        }
        return result;
    }

    public static int upgrade(Scene scene, int group, int chain, ScriptArgs event) {
        if (scene.getId() != 3 || event == null || event.type != EventType.EVENT_VARIABLE_CHANGE
                || event.group_id != group || !"Variable_Setchain".equals(event.source) || event.param1 != 1 || event.param2 == 1
                || SOURCES.stream().noneMatch(s -> s.group == group && s.chain == chain)) return -1;
        var host = scene.getHost();
        synchronized (host.getDeshretClearanceSources()) {
            if (!host.getDeshretClearanceSources().add(group)) return 0;
        }
        host.save();
        for (var player : scene.getPlayers()) OfferingHelper.sendSceneOwnerChainLevels(player, false);
        var scripts = scene.getScriptManager();
        scripts.getTriggersByEvent(EventType.EVENT_GADGET_CHAIN_LEVEL_CHANGE).stream()
                .map(t -> t.getCurrentGroup().id).distinct()
                .forEach(id -> scripts.callEvent(new ScriptArgs(id, EventType.EVENT_GADGET_CHAIN_LEVEL_CHANGE, chain)));
        return 0;
    }

    public static boolean allowed(EntityGadget gadget, int option) {
        if (gadget.getGadgetId() != 70330283 || gadget.getMetaGadget() == null) return true;
        var values = gadget.getMetaGadget().sumeruValues;
        if (!values.containsKey("SGV_CHAINTYPE")) return true;
        int chain = values.get("SGV_CHAINTYPE").intValue();
        int required = values.getOrDefault("SGV_CHAINLEVEL", 1f).intValue();
        return gadget.getState() != 202
                && (option == 495 || levels(gadget.getScene().getHost()).getOrDefault(chain, 0) >= required);
    }
}
