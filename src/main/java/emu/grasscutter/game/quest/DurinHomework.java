package emu.grasscutter.game.quest;

import static emu.grasscutter.game.quest.enums.QuestContent.QUEST_CONTENT_COMPLETE_TALK;
import static emu.grasscutter.game.quest.enums.QuestState.QUEST_STATE_UNFINISHED;

import emu.grasscutter.data.GameData;
import emu.grasscutter.game.entity.EntityNPC;
import emu.grasscutter.game.entity.GameEntity;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.world.Position;
import emu.grasscutter.game.world.Scene;
import emu.grasscutter.net.proto.VisionTypeOuterClass.VisionType;
import emu.grasscutter.utils.FileUtils;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/** Supplies the quest dialogue actors when Durin's library scene has no block script. */
public final class DurinHomework {
    static final int SCENE_ID = 20302;
    private static final int PARENT = 10006;
    private static final int DURIN_DIALOGUE = 1000602;
    private static final int SEBAS_DIALOGUE = 1000606;
    private static final int DURIN = 2624;
    private static final int SEBAS = 15861;
    private static final int DURIN_LAST_TALK = 1000605;
    private static final int SEBAS_LAST_TALK = 1000609;
    private static final Position DURIN_POSITION = new Position(1.160f, 56.703f, -21.727f);
    private static final Position SEBAS_POSITION = new Position(-0.119f, 59.263f, -35.013f);

    private final Player player;
    private final List<GameEntity> actors = new ArrayList<>();
    private Scene scene;
    private GameQuest dialogue;

    DurinHomework(Player player) {
        this.player = player;
    }

    static boolean hasNativeBlock() {
        return Files.isRegularFile(FileUtils.getResourcePath("Scripts/Scene/20302/scene20302_block20302.lua"));
    }

    void tick(Scene current) {
        if (current.getId() != SCENE_ID || hasNativeBlock()) {
            reset();
            return;
        }
        var manager = player.getQuestManager();
        var active = manager.getQuestById(DURIN_DIALOGUE);
        if (!waitingFor(active, DURIN_LAST_TALK)) {
            active = manager.getQuestById(SEBAS_DIALOGUE);
            if (!waitingFor(active, SEBAS_LAST_TALK)) {
                reset();
                return;
            }
        }
        if (scene == current && dialogue == active) return;
        reset();
        scene = current;
        dialogue = active;
        addActor(DURIN, active.getSubQuestId(), DURIN_POSITION, 199.424f);
        addActor(SEBAS, SEBAS, SEBAS_POSITION, 0);
    }

    private static boolean waitingFor(GameQuest quest, int talkId) {
        if (quest == null || quest.getMainQuestId() != PARENT || quest.getMainQuest().isFinished()
                || quest.getState() != QUEST_STATE_UNFINISHED || quest.getQuestData().getFinishCond().size() != 1) {
            return false;
        }
        var finish = quest.getQuestData().getFinishCond().getFirst();
        return finish.getType() == QUEST_CONTENT_COMPLETE_TALK
                && finish.getParam() != null && finish.getParam().length > 0
                && finish.getParam()[0] == talkId;
    }

    private void addActor(int npcId, int configId, Position point, float yaw) {
        if (!GameData.getNpcDataMap().containsKey(npcId)
                || scene.getEntities().values().stream().anyMatch(entity ->
                        entity instanceof EntityNPC && entity.getEntityTypeId() == npcId
                                && entity.getPosition().computeDistance(point) <= 3)) return;
        var npc = new EntityNPC(scene, npcId, point, new Position(0, yaw, 0));
        npc.setConfigId(configId);
        npc.setBlockId(SCENE_ID);
        actors.add(npc);
        scene.addEntity(npc);
    }

    /** The client can report the last chained line against the Durin NPC that opened the talk. */
    public static boolean matchesChainedIntro(Player player, int talkId, GameEntity entity) {
        return talkId == DURIN_LAST_TALK
                && entity instanceof EntityNPC npc && npc.isStandalone()
                && npc.getConfigId() == DURIN_DIALOGUE && npc.getEntityTypeId() == DURIN
                && player.getScene() == npc.getScene() && npc.getScene().getId() == SCENE_ID
                && npc.getPosition().computeDistance(player.getPosition()) <= 12
                && waitingFor(player.getQuestManager().getQuestById(DURIN_DIALOGUE), DURIN_LAST_TALK);
    }

    void reset() {
        if (scene != null) scene.removeEntities(actors, VisionType.VisionType_VISION_REMOVE);
        actors.clear();
        scene = null;
        dialogue = null;
    }
}
