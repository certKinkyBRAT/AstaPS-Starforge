package emu.grasscutter.game.quest;

import static emu.grasscutter.game.quest.enums.QuestContent.*;

import emu.grasscutter.data.GameData;
import emu.grasscutter.game.entity.EntityGadget;
import emu.grasscutter.game.entity.gadget.GadgetWorktop;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.quest.content.ContentCurrentState;
import emu.grasscutter.game.quest.enums.QuestState;
import emu.grasscutter.game.world.Position;
import emu.grasscutter.server.packet.send.PacketWorktopOptionNotify;
import emu.grasscutter.utils.FileUtils;
import java.nio.file.Files;

/**
 * Scene 20238 has no block or map controller in the 7.3 pack. Let the host explicitly
 * accept the next reinforcement at a nearby worktop. Reaching a region is separate from
 * accepting a mission, and neither event gives battle credit.
 */
final class NatlanWar {
    static final int SCENE = 20238;
    private static final int MARKER = 70360003;
    private static final int OPTION = 1000;
    private EntityGadget marker;
    private GameQuest selection;

    private static boolean available(Player player) {
        var scene = player.getScene();
        return scene != null && scene.getId() == SCENE && QuestManager.isQuestingActive()
                && player.getSceneLoadState() == Player.SceneLoadState.LOADED
                && scene.getWorld().getHost() == player && !scene.getWorld().isMultiplayer()
                && !Files.isRegularFile(FileUtils.getResourcePath("Scripts/Scene/20238/scene20238_block20238.lua"));
    }

    synchronized void tick(Player player) {
        if (!available(player)) {
            clear();
            return;
        }
        for (int id = 5011; id <= 5013; id++) {
            var parent = player.getQuestManager().getMainQuestById(id);
            if (parent == null || parent.isFinished()) continue;
            for (var active : parent.getActiveQuests()) {
                var data = active.getQuestData();
                if (data == null || data.getFinishCond().isEmpty()) continue;
                var condition = data.getFinishCond().getFirst();
                var params = condition.getParam();
                if (params == null || params.length < 2 || params[1] != 3) continue;
                if (condition.getType() == QUEST_CONTENT_ABYSS_WAR_LEVEL_STATE_EQUAL) {
                    if (marker == null || marker.getScene() != player.getScene() || selection != active
                            || marker.getPosition().computeDistance(player.getPosition()) > 25) {
                        clear();
                        place(player, active, params[0]);
                    }
                    return;
                }
                if (condition.getType() == QUEST_CONTENT_ABYSS_WAR_LIMIT_REIGON_STATE_EQUAL
                        && data.getGuide() != null && data.getGuide().getGuideScene() == SCENE
                        && data.getGuide().getParam() != null && !data.getGuide().getParam().isEmpty()) {
                    var target = ContentCurrentState.parsePoint(data.getGuide().getParam().getFirst(), SCENE);
                    if (target != null && player.getPosition().computeDistance(target) <= 30)
                        player.getQuestManager().queueEvent(condition.getType(), active.getSubQuestId(), params[0], 3);
                }
            }
        }
        clear();
    }

    private void place(Player player, GameQuest active, int level) {
        if (!GameData.getGadgetDataMap().containsKey(MARKER)) return;
        selection = active;
        var position = new Position(player.getPosition());
        position.addX(1.5f);
        var point = new EntityGadget(player.getScene(), MARKER, position);
        marker = point;
        point.setConfigId(active.getSubQuestId());
        point.setInteractEnabled(true);
        var worktop = new GadgetWorktop(point);
        worktop.addWorktopOptions(new int[] {OPTION});
        worktop.setOnSelectWorktopOptionEvent((context, option) -> {
            synchronized (this) {
                if (point != marker || option != OPTION || !available(player)
                        || point.getScene() != player.getScene() || active.getMainQuest().isFinished()
                        || active.getState() != QuestState.QUEST_STATE_UNFINISHED
                        || !context.getWorktopOptions().contains(option)
                        || player.getPosition().computeDistance(point.getPosition()) > 6) return false;
                context.removeWorktopOption(option);
                player.getQuestManager().queueEvent(QUEST_CONTENT_ABYSS_WAR_LEVEL_STATE_EQUAL,
                        active.getSubQuestId(), level, 3);
                return true;
            }
        });
        point.replaceContent(worktop);
        player.getScene().addEntity(point);
        player.sendPacket(new PacketWorktopOptionNotify(point));
    }

    private void clear() {
        if (marker != null && marker.getScene().getEntityById(marker.getId()) == marker)
            marker.getScene().removeEntity(marker);
        marker = null;
        selection = null;
    }
}
