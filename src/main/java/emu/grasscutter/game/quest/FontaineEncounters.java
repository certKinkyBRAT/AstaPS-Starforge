package emu.grasscutter.game.quest;

import static emu.grasscutter.game.quest.enums.QuestContent.*;
import static emu.grasscutter.game.quest.enums.QuestState.QUEST_STATE_UNFINISHED;

import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.quest.QuestData;
import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.entity.GameEntity;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.quest.content.ContentCurrentState;
import emu.grasscutter.game.world.Position;
import emu.grasscutter.game.world.Scene;
import emu.grasscutter.net.proto.VisionTypeOuterClass.VisionType;
import emu.grasscutter.utils.FileUtils;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/** Solo quest encounters whose referenced groups are absent from the 7.3 pack. */
final class FontaineEncounters {
    record Fight(int step, int group, String signal, int gadget, List<List<Integer>> waves) {
        boolean matches(QuestData data) {
            if (data == null || data.getSubId() != step || data.getMainId() != step / 100
                    || data.getFinishCond() == null || data.getFinishCond().size() != 1) return false;
            var c = data.getFinishCond().getFirst();
            if (gadget == 0) return c.getType() == QUEST_CONTENT_LUA_NOTIFY
                    && signal.equals(c.getParamStr()) && c.getCount() == 1;
            return c.getType() == QUEST_CONTENT_GADGET_STATE_CHANGE
                    && java.util.Arrays.equals(c.getParam(), new int[] {group, gadget})
                    && "201".equals(c.getParamStr());
        }

        boolean nativeScript() {
            if (step == 7400516) {
                // The exported group contains just an already-open marker and no monsters.
                var path = FileUtils.getResourcePath("Scripts/Scene/3/scene3_group133403066.lua");
                try {
                    if (!Files.isRegularFile(path)) return false;
                    var script = Files.readString(path);
                    return script.contains("monster_id") || !script.contains("config_id = 66003");
                } catch (java.io.IOException e) {
                    return true;
                }
            }
            if (step == 402415) return Files.isRegularFile(FileUtils.getResourcePath(
                    "Scripts/Scene/20198/scene20198_block20198.lua"));
            if (step == 802005) return Files.isRegularFile(FileUtils.getResourcePath(
                    "Scripts/Scene/20222/scene20222_group220222005.lua"));
            return groupPresent(group) || (step == 7408515 && groupPresent(133402879))
                    || (step == 7411640 && groupPresent(133403544));
        }
    }

    static boolean groupPresent(int group) {
        return Files.isRegularFile(FileUtils.getResourcePath(
                "Scripts/Scene/3/scene3_group" + group + ".lua"));
    }

    private static Fight lua(int step, int group, String signal, Integer... enemies) {
        return new Fight(step, group, signal, 0, List.of(List.of(enemies)));
    }

    private static final List<Integer> HOUNDS = List.of(22040201, 22040101, 22050201);
    private static final List<Integer> MEKA = List.of(24060101, 24060301);
    private static final List<Integer> FATUI = List.of(23010601, 23010301, 23010101);
    static final List<Fight> FIGHTS = List.of(
            lua(400503, 133401161, "400503", 25010201, 25010201, 25010201, 25020101),
            // Dungeon 143's preview uses the story version, not the weekly boss.
            lua(402415, 0, "402415", 29090102),
            lua(801906, 133304602, "Q801906_Finish", 22010101, 22010201, 22010301, 22010401),
            lua(802005, 220222005, "802005", 22020101),
            new Fight(7400516, 133403066, "", 66003,
                    List.of(List.of(25210101, 25210201, 25210301, 25210501))),
            new Fight(7400609, 133403084, "", 84005, List.of(HOUNDS)),
            new Fight(7400625, 133403092, "", 92008, List.of(HOUNDS)),
            new Fight(7400620, 133403094, "", 94005, List.of(HOUNDS)),
            new Fight(7400709, 133403044, "", 44008, List.of(HOUNDS)),
            new Fight(7400813, 133401226, "", 226004, List.of(MEKA)),
            new Fight(7403903, 133403139, "", 139004,
                    List.of(List.of(22110402, 22110402, 22110402, 22110402),
                            List.of(22110402, 22110402, 22110402, 22110402, 22110301))),
            new Fight(7403905, 133403140, "", 140009,
                    List.of(List.of(20011201, 20011201, 20011201), List.of(20011201, 20011201, 20011301))),
            lua(7401207, 133408119, "wq7401207", FATUI.toArray(Integer[]::new)),
            lua(7401828, 133409031, "74018击退盗宝团", 25010201, 25020101),
            lua(7402603, 133408126, "7402603", 24060101, 24060301, 24060301),
            lua(7402605, 133408126, "7402605", 24060801, 24061001),
            lua(7405322, 133409056, "WQ7405322", 24060301, 24060101, 24060301),
            lua(7405326, 133409106, "WQ7405326", 24060101, 24060301),
            lua(7405342, 133409063, "WQ7405342", 24060101, 24060301, 24060301),
            lua(7405353, 133409066, "WQ7405353", 24060101, 24060301),
            lua(7408116, 133409124, "7408116", 24060101, 24060301),
            lua(7408133, 133409216, "7408133", 24060101),
            lua(7408515, 133402116, "Q7408515", HOUNDS.toArray(Integer[]::new)),
            lua(7408802, 133409059, "WQ7408802", 24060801, 24061001),
            lua(7411624, 133404170, "Q7411624", 23010601, 23010301),
            lua(7411627, 133404178, "Q7411627", 23010601, 23010301, 23010101, 23010401),
            lua(7411640, 133402537, "Q7411640", FATUI.toArray(Integer[]::new)));

    private final Player player;
    private final List<GameEntity> alive = new ArrayList<>();
    private GameQuest active;
    private Scene scene;
    private Fight fight;
    private int started;
    private int wave;

    FontaineEncounters(Player player) {
        this.player = player;
    }

    static boolean solo(Player player, Scene scene) {
        return QuestManager.isQuestingActive() && scene != null && player.getScene() == scene
                && scene.getWorld().getHost() == player && !scene.getWorld().isMultiplayer()
                && player.getSceneLoadState() == Player.SceneLoadState.LOADED;
    }

    synchronized void tick() {
        var current = player.getScene();
        if (solo(player, current)) {
            for (var candidate : FIGHTS) {
                int sceneId = switch (candidate.step()) {
                    case 402415 -> 20198;
                    case 802005 -> 20222;
                    default -> 3;
                };
                if (current.getId() != sceneId) continue;
                var quest = player.getQuestManager().getQuestById(candidate.step());
                if (quest == null || quest.getState() != QUEST_STATE_UNFINISHED
                        || quest.getMainQuest().isFinished() || !candidate.matches(quest.getQuestData())) continue;
                Position center;
                if (sceneId != 3) {
                    var dungeon = current.getDungeonManager();
                    if (dungeon == null || dungeon.getDungeonData() == null
                            || dungeon.getDungeonData().getId() != (sceneId == 20198 ? 143 : 1207)) continue;
                    center = sceneId == 20198 ? new Position(0, 0, 0) : new Position(312.559f, 28.803f, -0.023f);
                } else {
                    var guide = quest.getQuestData().getGuide();
                    if (guide == null || guide.getParam() == null || guide.getParam().isEmpty()) continue;
                    center = ContentCurrentState.parsePoint(guide.getParam().getFirst(), 3);
                    if (center == null || player.getPosition().computeDistance(center) > 25) continue;
                }
                if (active != quest || scene != current || started != quest.getStartTime()) {
                    reset();
                    if (candidate.nativeScript()) return;
                    active = quest;
                    started = quest.getStartTime();
                    fight = candidate;
                    scene = current;
                }
                if (alive.stream().anyMatch(entity -> current.getEntityById(entity.getId()) != entity)) {
                    // A despawn is not a defeat. Recreate the fight on the next tick.
                    reset();
                    return;
                }
                if (alive.isEmpty() && wave < fight.waves().size()) spawn(center);
                return;
            }
        }
        reset();
    }

    private void spawn(Position center) {
        var enemies = fight.waves().get(wave);
        if (!enemies.stream().allMatch(GameData.getMonsterDataMap()::containsKey)) return;
        for (int i = 0; i < enemies.size(); i++) {
            var pos = new Position(center);
            if (scene.getId() == 3) pos.add(new Position((i - (enemies.size() - 1) / 2f) * 2f, 0, 2f));
            var monster = new EntityMonster(scene, GameData.getMonsterDataMap().get(enemies.get(i).intValue()),
                    pos, new Position(), Math.clamp(player.getWorldLevel() * 8 + 12, 12, 90)) {
                @Override
                public boolean isQuestEncounter() {
                    return true;
                }

                @Override
                public void onDeath(int killerId) {
                    super.onDeath(killerId);
                    defeated(this);
                }
            };
            alive.add(monster);
        }
        alive.forEach(scene::addEntity);
    }

    private synchronized void defeated(EntityMonster monster) {
        if (!alive.remove(monster) || !alive.isEmpty()) return;
        if (!solo(player, scene) || active.getState() != QUEST_STATE_UNFINISHED
                || started != active.getStartTime()) {
            reset();
            return;
        }
        wave++;
        if (wave < fight.waves().size()) return;
        var quest = active;
        var arena = scene;
        var completed = fight;
        int attempt = started;
        QuestManager.eventExecutor.execute(() -> {
            if (!solo(player, arena) || quest.getState() != QUEST_STATE_UNFINISHED
                    || quest.getStartTime() != attempt || quest.getMainQuest().isFinished()
                    || player.getQuestManager().getQuestById(completed.step()) != quest) return;
            if (completed.gadget() != 0) {
                player.getQuestManager().triggerEvent(QUEST_CONTENT_GADGET_STATE_CHANGE, "",
                        completed.group(), completed.gadget(), 201);
            } else {
                var progress = player.getPlayerProgress();
                if (progress.getCurrentProgress(completed.signal()) == 0) {
                    progress.addToCurrentProgress(completed.signal(), 1);
                    player.save();
                }
                player.getQuestManager().triggerEvent(QUEST_CONTENT_LUA_NOTIFY, completed.signal(), 0);
            }
        });
    }

    private void reset() {
        if (scene != null && !alive.isEmpty()) scene.removeEntities(alive, VisionType.VisionType_VISION_REMOVE);
        alive.clear();
        active = null;
        scene = null;
        fight = null;
        wave = 0;
    }
}
