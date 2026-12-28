package emu.grasscutter.game.quest;

import static emu.grasscutter.game.quest.enums.QuestContent.*;
import static emu.grasscutter.game.quest.enums.QuestState.QUEST_STATE_UNFINISHED;

import emu.grasscutter.data.GameData;
import emu.grasscutter.game.entity.EntityGadget;
import emu.grasscutter.game.entity.gadget.CreditsOwnInteraction;
import emu.grasscutter.game.entity.gadget.GadgetContent;
import emu.grasscutter.game.entity.gadget.GadgetWorktop;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.ActionReason;
import emu.grasscutter.game.quest.content.ContentCurrentState;
import emu.grasscutter.game.world.Position;
import emu.grasscutter.net.proto.GadgetInteractReqOuterClass.GadgetInteractReq;
import emu.grasscutter.net.proto.GatherGadgetInfoOuterClass.GatherGadgetInfo;
import emu.grasscutter.net.proto.InteractTypeOuterClass.InteractType;
import emu.grasscutter.net.proto.SceneGadgetInfoOuterClass.SceneGadgetInfo;
import emu.grasscutter.server.packet.send.PacketGadgetInteractRsp;
import emu.grasscutter.server.packet.send.PacketWorktopOptionNotify;
import java.util.List;

/** Q*ShareConfig opening points with MainQuestFmtQuestRelate story requirements. */
final class FontaineFieldQuests {
    record Entry(int parent, Position point, List<Integer> prerequisites) {
        Entry(int parent, float x, float y, float z, Integer... required) {
            this(parent, new Position(x, y, z), List.of(required));
        }

        boolean nearby(Position position) {
            return position != null && position.computeDistance(point) <= 35;
        }
    }

    static final List<Entry> ENTRIES = List.of(
            new Entry(74005, 2675.968f, 442.489f, 4774.264f),
            new Entry(74008, 3587.630f, 506.535f, 4623.931f),
            new Entry(74039, 2394.302f, 240.521f, 4935.007f),
            new Entry(74053, 4686.722f, 690.286f, 3985.566f, 309),
            new Entry(74091, 4953.996f, 440.594f, 4976.336f, 309),
            new Entry(74104, 4941.488f, 367.354f, 4455.214f, 309),
            new Entry(74018, 4325.494f, 570.901f, 3572.591f, 309),
            new Entry(74041, 4762.180f, 531.559f, 4261.440f),
            new Entry(74029, 2354.116f, 242.590f, 4980.429f),
            new Entry(74078, 2561.561f, -76.100f, 3378.138f),
            new Entry(74118, 3535.805f, 430.426f, 4553.841f, 4025),
            new Entry(74040, 2628.440f, 215.384f, 4971.537f, 74039),
            new Entry(74038, 2419.060f, 245.432f, 4954.057f, 74007, 74039),
            new Entry(74045, 2449.404f, 240.676f, 4721.380f, 74007),
            new Entry(74082, 3754.237f, 480.029f, 3683.157f, 309),
            new Entry(74084, 4029.712f, 483.261f, 3361.739f, 309));

    private static final int MATERIAL = 120572;
    private static final int GATHER = 707111140;
    private static final Position HARBOR = new Position(1700.392f, 280.008f, 4920.880f);
    private final Player player;
    private EntityGadget pickup;
    private EntityGadget worktop;
    private static final Position PRESS = new Position(4389.001f, 8.775f, 4618.199f);
    private static final int[] WORK_STEPS = {
        401211, 401220, 401221, 401222, 401223, 401522, 401527, 401569, 401524, 401530, 401572, 401574
    };

    FontaineFieldQuests(Player player) {
        this.player = player;
    }

    synchronized void tick() {
        var scene = player.getScene();
        boolean ready = FontaineEncounters.solo(player, scene) && scene.getId() == 3;
        var manager = player.getQuestManager();
        if (FontaineEncounters.solo(player, scene)) {
            // Absent arrival callbacks. Require the authored room and its actual guide point.
            if (scene.getId() == 1083) arrival(400112, "400112");
            if (scene.getId() == 1086) arrival(401003, "133408593");
            if (ready) checkEremites(manager);
        }
        if (ready) {
            for (var entry : ENTRIES) {
                if (!entry.nearby(player.getPosition()) || !entry.prerequisites().stream().allMatch(manager::finishedStory)
                        || !manager.canStartMainQuestIfUnlinked(entry.parent()))
                    continue;
                QuestManager.eventExecutor.execute(() -> {
                    if (FontaineEncounters.solo(player, scene) && entry.nearby(player.getPosition())
                            && entry.prerequisites().stream().allMatch(manager::finishedStory))
                        manager.startMainQuestIfUnlinked(entry.parent());
                });
            }
        }
        updatePress(ready && player.getPosition().computeDistance(PRESS) < 25);
        int need = ready && player.getPosition().computeDistance(HARBOR) < 45 ? needed() : 0;
        if (pickup != null && (need == 0 || pickup.getScene() != scene
                || scene.getEntityById(pickup.getId()) != pickup)) {
            pickup.getScene().removeEntity(pickup);
            pickup = null;
        }
        if (need == 0 || pickup != null || !GameData.getGadgetDataMap().containsKey(GATHER)
                || FontaineEncounters.groupPresent(133405002)) return;
        var position = new Position(HARBOR);
        position.addX((need - 2) * 2f);
        pickup = new EntityGadget(scene, GATHER, position);
        pickup.setInteractEnabled(true);
        pickup.replaceContent(new PocketMaterial(pickup));
        scene.addEntity(pickup);
    }

    private GameQuest working() {
        for (int id : WORK_STEPS) {
            var quest = player.getQuestManager().getQuestById(id);
            if (quest != null && quest.getState() == QUEST_STATE_UNFINISHED && !quest.getMainQuest().isFinished())
                return quest;
        }
        return null;
    }

    // Require an interaction for each exported production step while the factory group is missing.
    private void updatePress(boolean nearby) {
        var step = nearby ? working() : null;
        if (worktop != null && (step == null || worktop.getConfigId() != step.getSubQuestId()
                || worktop.getScene() != player.getScene()
                || player.getScene().getEntityById(worktop.getId()) != worktop)) {
            worktop.getScene().removeEntity(worktop);
            worktop = null;
        }
        if (step == null || worktop != null || FontaineEncounters.groupPresent(133408515)
                || !GameData.getGadgetDataMap().containsKey(70360003)) return;
        var gadget = new EntityGadget(player.getScene(), 70360003, new Position(PRESS));
        gadget.setConfigId(step.getSubQuestId());
        gadget.setInteractEnabled(true);
        var control = new GadgetWorktop(gadget);
        control.addWorktopOptions(new int[] {1000});
        control.setOnSelectWorktopOptionEvent((context, option) -> operate(gadget, step, context, option));
        gadget.replaceContent(control);
        worktop = gadget;
        player.getScene().addEntity(gadget);
        player.sendPacket(new PacketWorktopOptionNotify(gadget));
    }

    private synchronized boolean operate(EntityGadget gadget, GameQuest step, GadgetWorktop control, int option) {
        if (worktop != gadget || option != 1000 || !control.getWorktopOptions().contains(option)
                || !FontaineEncounters.solo(player, gadget.getScene()) || player.getPosition().computeDistance(PRESS) > 6
                || working() != step) return false;
        var conditions = step.getQuestData().getFinishCond();
        if (conditions.isEmpty() || conditions.getFirst().getType() != QUEST_CONTENT_LUA_NOTIFY) return false;
        var signal = conditions.getFirst().getParamStr();
        if (!List.of("4015_worksuccess", "4015work11111", "4015work22222", "4015work33333").contains(signal))
            return false;
        control.removeWorktopOption(option);
        QuestManager.eventExecutor.execute(() -> {
            if (working() != step || !FontaineEncounters.solo(player, gadget.getScene())) return;
            int id = step.getSubQuestId();
            if ((id == 401223 || id == 401569 || id == 401574)
                    && player.getInventory().getItemCountById(120524) == 0
                    && !player.getInventory().addItem(120524, 1, ActionReason.QuestItem)) {
                control.addWorktopOptions(new int[] {1000});
                player.sendPacket(new PacketWorktopOptionNotify(gadget));
                return;
            }
            // Alternative work signals are failure conditions on the next step.
            var progress = player.getPlayerProgress();
            for (var key : List.of("4015_worksuccess", "4015work11111", "4015work22222", "4015work33333"))
                progress.resetCurrentProgress(key);
            progress.addToCurrentProgress(signal, 1);
            player.save();
            player.getQuestManager().triggerEvent(QUEST_CONTENT_LUA_NOTIFY, signal, 0);
        });
        return true;
    }

    private void checkEremites(QuestManager manager) {
        var step = manager.getQuestById(7400503);
        if (step == null || step.getState() != QUEST_STATE_UNFINISHED || step.getMainQuest().isFinished()) return;
        var group = player.getScene().getScriptManager().getGroupInstanceById(133403013);
        // The marker starts in state 201. An empty scene on its own isn't a kill.
        if (group != null && group.getDeadEntities() != null && group.getDeadEntities().containsAll(List.of(13001, 13002, 13003))) {
            manager.queueEvent(QUEST_CONTENT_GADGET_STATE_CHANGE,
                    133403013, 13005, 201);
        }
    }

    private void arrival(int id, String signal) {
        var step = player.getQuestManager().getQuestById(id);
        if (step == null || step.getState() != QUEST_STATE_UNFINISHED || step.getMainQuest().isFinished()) return;
        var guide = step.getQuestData().getGuide();
        if (guide == null || guide.getParam() == null || guide.getParam().isEmpty()) return;
        var scene = player.getScene();
        var point = ContentCurrentState.parsePoint(
                guide.getParam().getFirst(), scene.getId());
        if (point == null || player.getPosition().computeDistance(point) > 5) return;
        QuestManager.eventExecutor.execute(() -> {
            if (step.getState() != QUEST_STATE_UNFINISHED || !FontaineEncounters.solo(player, scene)
                    || player.getPosition().computeDistance(point) > 5) return;
            var progress = player.getPlayerProgress();
            if (progress.getCurrentProgress(signal) == 0) {
                progress.addToCurrentProgress(signal, 1);
                player.save();
            }
            player.getQuestManager().triggerEvent(
                    QUEST_CONTENT_LUA_NOTIFY, signal, 0);
        });
    }

    private int needed() {
        var main = player.getQuestManager().getMainQuestById(4004);
        if (main == null || main.isFinished()) return 0;
        for (int id : new int[] {400410, 400420, 400419}) {
            var step = main.getChildQuestById(id);
            if (step == null || step.getState() != QUEST_STATE_UNFINISHED) continue;
            var conditions = step.getQuestData().getFinishCond();
            if (conditions.size() != 1) return 0;
            var c = conditions.getFirst();
            if (c.getType() == QUEST_CONTENT_OBTAIN_ITEM && c.getParam()[0] == MATERIAL
                    && c.getCount() >= 1 && c.getCount() <= 3
                    && player.getInventory().getItemCountById(MATERIAL) < c.getCount()) return c.getCount();
        }
        return 0;
    }

    private final class PocketMaterial extends GadgetContent implements CreditsOwnInteraction {
        PocketMaterial(EntityGadget gadget) {
            super(gadget);
        }

        @Override
        public boolean onInteract(Player actor, GadgetInteractReq req) {
            synchronized (FontaineFieldQuests.this) {
                if (actor != player || pickup != getGadget() || !FontaineEncounters.solo(actor, pickup.getScene())
                        || actor.getPosition().computeDistance(pickup.getPosition()) > 5 || needed() == 0
                        || !actor.getInventory().addItem(MATERIAL, 1, ActionReason.QuestItem)) return false;
                pickup = null;
                actor.sendPacket(new PacketGadgetInteractRsp(getGadget(), InteractType.InteractType_INTERACT_GATHER));
                actor.getQuestManager().queueEvent(QUEST_CONTENT_OBTAIN_ITEM, MATERIAL);
                return true;
            }
        }

        @Override
        public void onBuildProto(SceneGadgetInfo.Builder builder) {
            builder.setGatherGadget(GatherGadgetInfo.newBuilder().setItemId(MATERIAL).setIsForbidGuest(true));
        }
    }
}
