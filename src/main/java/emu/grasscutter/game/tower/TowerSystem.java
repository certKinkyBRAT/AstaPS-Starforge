package emu.grasscutter.game.tower;

import static emu.grasscutter.config.Configuration.GAME_OPTIONS;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.data.*;
import emu.grasscutter.data.excels.tower.TowerScheduleData;
import emu.grasscutter.scripts.ScriptLoader;
import emu.grasscutter.scripts.data.SceneGroup;
import emu.grasscutter.server.game.*;
import emu.grasscutter.utils.FileUtils;
import java.nio.file.Files;
import java.time.ZoneId;
import java.util.*;
import java.util.stream.Collectors;
import javax.script.Bindings;
import javax.script.ScriptException;

/** Selects a Spiral Abyss rotation supported by the installed chamber scripts. */
public class TowerSystem extends BaseGameSystem {
    /** Daily rotation rolls over at this hour (server local time). */
    private static final int ROTATION_HOUR = 4;

    private TowerScheduleConfig towerScheduleConfig;

    /**
     * Rotations whose every chamber resolves to a scripted scene, ascending. Resolved on first use,
     * never in the constructor: the game server is built before {@code ResourceLoader.loadAll()}
     * runs, so the excel maps are still empty at that point.
     */
    private List<Integer> playableSchedules;

    private List<Integer> distinctSchedules;

    /** Answers per scene, since one rotation asks about the same scenes repeatedly. */
    private final Map<Integer, Boolean> scriptedScenes = new HashMap<>();

    public TowerSystem(GameServer server) {
        super(server);
        this.load();
    }

    public synchronized void load() {
        playableSchedules = null;
        distinctSchedules = null;
        scriptedScenes.clear();
        try {
            towerScheduleConfig =
                    DataLoader.loadClass("TowerSchedule.json", TowerScheduleConfig.class);
        } catch (Exception e) {
            Grasscutter.getLogger().error("Unable to load tower schedule config.", e);
        }
    }

    public TowerScheduleConfig getTowerScheduleConfig() {
        return towerScheduleConfig;
    }

    // region Rotation

    private boolean isScripted(int sceneId) {
        return scriptedScenes.computeIfAbsent(sceneId, TowerSystem::hasChamberScripts);
    }

    /** Follow the block and group IDs declared by the Lua scene. */
    static boolean hasChamberScripts(int sceneId) {
        String prefix = "Scene/" + sceneId + "/scene" + sceneId;
        try {
            var root = readScriptBindings(prefix + ".lua");
            if (root == null) return false;

            var serializer = ScriptLoader.getSerializer();
            var blockIds = serializer.toList(Integer.class, root.get("blocks"));
            boolean hasGroups = false;
            for (int blockId : blockIds) {
                var block = readScriptBindings(prefix + "_block" + blockId + ".lua");
                if (block == null) return false;

                for (var group : serializer.toList(SceneGroup.class, block.get("groups"))) {
                    var groupPath = FileUtils.getScriptPath(prefix + "_group" + group.id + ".lua");
                    if (!Files.isRegularFile(groupPath)) {
                        return false;
                    }
                    hasGroups = true;
                }
            }
            return hasGroups;
        } catch (ScriptException | RuntimeException e) {
            Grasscutter.getLogger().debug("Could not validate Spiral Abyss scene {}", sceneId, e);
            return false;
        }
    }

    private static Bindings readScriptBindings(String path) throws ScriptException {
        if (!Files.isRegularFile(FileUtils.getScriptPath(path))) return null;
        var script = ScriptLoader.getScript(path);
        if (script == null) return null;

        var bindings = ScriptLoader.getEngine().createBindings();
        ScriptLoader.eval(script, bindings);
        return bindings;
    }

    /** Every floor a rotation can put a player on, corridor and schedule floors alike. */
    private static List<Integer> floorsOf(TowerScheduleData schedule) {
        var floors = new ArrayList<Integer>();
        if (schedule.getEntranceFloorId() != null) floors.addAll(schedule.getEntranceFloorId());
        if (schedule.getSchedules() != null) {
            schedule.getSchedules().stream()
                    .filter(Objects::nonNull)
                    .map(TowerScheduleData.ScheduleDetail::getFloorList)
                    .filter(Objects::nonNull)
                    .forEach(floors::addAll);
        }
        return floors;
    }

    /** True when each floor has its three chambers and the required scene scripts. */
    private boolean isPlayable(TowerScheduleData schedule) {
        if (schedule.getSchedules() == null || schedule.getSchedules().isEmpty()) return false;
        var floors = floorsOf(schedule);
        if (floors.isEmpty()) return false;

        for (int floorId : floors) {
            var floorData = GameData.getTowerFloorDataMap().get(floorId);
            if (floorData == null) return false;

            var levels =
                    GameData.getTowerLevelDataMap().values().stream()
                            .filter(level -> level.getLevelGroupId() == floorData.getLevelGroupId())
                            .toList();
            var chamberIndices =
                    levels.stream().map(level -> level.getLevelIndex()).collect(Collectors.toSet());
            if (!chamberIndices.equals(Set.of(1, 2, 3))) return false;

            for (var level : levels) {
                var dungeon = GameData.getDungeonDataMap().get(level.getDungeonId());
                if (dungeon == null || !isScripted(dungeon.getSceneId())) return false;
            }
        }
        return true;
    }

    /** Playable rotations, ascending. Worked out once, after the resources are in. */
    public synchronized List<Integer> getPlayableSchedules() {
        if (playableSchedules != null) return playableSchedules;

        var all = GameData.getTowerScheduleDataMap();
        if (all.isEmpty()) return List.of(); // Resources are not in yet; do not cache that.

        var playable =
                all.values().stream()
                        .filter(this::isPlayable)
                        .map(TowerScheduleData::getScheduleId)
                        .sorted()
                        .toList();

        if (playable.isEmpty()) {
            Grasscutter.getLogger()
                    .error(
                            "No Spiral Abyss rotation is playable: each schedule has missing"
                                + " chamber data or scripts.");
        } else {
            Grasscutter.getLogger()
                    .info(
                            "Spiral Abyss: {} of {} rotations are playable, newest is {}.",
                            playable.size(),
                            all.size(),
                            playable.get(playable.size() - 1));
        }

        playableSchedules = playable;
        return playableSchedules;
    }

    /** A positive pool caps the daily cycle at the newest playable schedules. */
    private synchronized List<Integer> getRotationPool() {
        var playable = getPlayableSchedules();
        if (ordered()) {
            // Adjacent official editions can share floors 9 and 10. Never deduplicate by scene.
            var ids = Arrays.stream(GAME_OPTIONS.tower.orderedScheduleIds).boxed().toList();
            if (!playable.containsAll(ids) || new HashSet<>(ids).size() != ids.size()) {
                return List.of();
            }
            return ids;
        }
        if (playable.isEmpty()) return List.of();
        if (distinctSchedules == null) {
            var usedScenes = new HashSet<Integer>();
            var selected = new ArrayList<Integer>();
            // Keep whole authored lineups so the client preview and spawned rooms agree.
            for (int id : playable.reversed()) {
                var schedule = GameData.getTowerScheduleDataMap().get(id);
                var scenes = new HashSet<Integer>();
                for (int floorId : schedule.getSchedules().getFirst().getFloorList()) {
                    int group = GameData.getTowerFloorDataMap().get(floorId).getLevelGroupId();
                    for (var level : GameData.getTowerLevelDataMap().values()) {
                        if (level.getLevelGroupId() == group) {
                            scenes.add(
                                    GameData.getDungeonDataMap()
                                            .get(level.getDungeonId())
                                            .getSceneId());
                        }
                    }
                }
                if (Collections.disjoint(usedScenes, scenes)) {
                    selected.add(id);
                    usedScenes.addAll(scenes);
                }
            }
            distinctSchedules = List.copyOf(selected.reversed());
        }
        int pool = GAME_OPTIONS.tower.rotationPool;
        return pool <= 0 || pool >= distinctSchedules.size()
                ? distinctSchedules
                : distinctSchedules.subList(
                        distinctSchedules.size() - pool, distinctSchedules.size());
    }

    /** The newest rotation this server can actually build, or 0 if none can be. */
    private int getNewestPlayable() {
        var playable = getPlayableSchedules();
        return playable.isEmpty() ? 0 : playable.get(playable.size() - 1);
    }

    /** Start of the daily rotation period holding {@code now}, at {@link #ROTATION_HOUR}. */
    private static Calendar periodStart(Date now) {
        var calendar = Calendar.getInstance();
        calendar.setTime(now);

        // Hours before the rollover still belong to yesterday's rotation.
        if (calendar.get(Calendar.HOUR_OF_DAY) < ROTATION_HOUR) {
            calendar.add(Calendar.DAY_OF_MONTH, -1);
        }

        calendar.set(Calendar.HOUR_OF_DAY, ROTATION_HOUR);
        calendar.set(Calendar.MINUTE, 0);
        calendar.set(Calendar.SECOND, 0);
        calendar.set(Calendar.MILLISECOND, 0);
        return calendar;
    }

    private static Calendar periodEnd(Calendar start) {
        var calendar = (Calendar) start.clone();
        calendar.add(Calendar.DAY_OF_MONTH, 1);
        return calendar;
    }

    long rotationPeriod(Date now) {
        return isRotating() ? periodStart(now).getTimeInMillis() : 0;
    }

    /** Whether the rotation moves on its own, rather than staying on the newest playable one. */
    private static boolean isRotating() {
        return GAME_OPTIONS.tower.rotate
                && (GAME_OPTIONS.tower.trialScheduleId > 0 || GAME_OPTIONS.tower.scheduleId <= 0);
    }

    public static boolean ordered() {
        var options = GAME_OPTIONS.tower;
        return options.scheduleId == 0 && options.trialScheduleId == 0
                && options.orderedScheduleIds != null && options.orderedScheduleIds.length > 0;
    }

    public static boolean isSkippedInOrderedCycle(int floorId) {
        if (!ordered()) return false;
        var floor = GameData.getTowerFloorDataMap().get(floorId);
        return floor != null && (floor.getFloorIndex() == 9 || floor.getFloorIndex() == 10);
    }

    public static boolean isCompletionResetEnabled() {
        return ordered() || GAME_OPTIONS.tower.resetOnFullClear;
    }

    public static boolean hasResetDeadline() {
        return ordered() || !isCompletionResetEnabled() || isRotating();
    }

    TowerScheduleData getPlayerSchedule(TowerProgress data, Date now) {
        if (ordered()) {
            var pool = getRotationPool();
            if (pool.isEmpty()) return null;
            int id = data != null && pool.contains(data.lastScheduleId)
                    ? data.lastScheduleId : pool.getFirst();
            return GameData.getTowerScheduleDataMap().get(id);
        }
        if (GAME_OPTIONS.tower.trialScheduleId > 0) return getCurrentTowerScheduleData(now);
        long period = rotationPeriod(now);
        if (isCompletionResetEnabled()
                && GAME_OPTIONS.tower.scheduleId <= 0
                && (period == 0
                        || data.lastRotationPeriod == 0
                        || data.lastRotationPeriod == period)
                && getPlayableSchedules().contains(data.lastScheduleId)) {
            return GameData.getTowerScheduleDataMap().get(data.lastScheduleId);
        }
        return getCurrentTowerScheduleData(now);
    }

    TowerScheduleData getNextPersonalSchedule(TowerScheduleData current) {
        if (GAME_OPTIONS.tower.trialScheduleId > 0 || GAME_OPTIONS.tower.scheduleId > 0)
            return current;
        var pool = getRotationPool();
        if (pool.isEmpty()) return current;
        int next = (pool.indexOf(current.getScheduleId()) + 1) % pool.size();
        return GameData.getTowerScheduleDataMap().get(pool.get(next).intValue());
    }

    public record ScheduleWindow(Date startTime, Date endTime) {}

    public ScheduleWindow getPlayerWindow(TowerProgress data, Date now) {
        if (!ordered()) return getScheduleWindow(now);
        long start = data != null && data.cycleStartMillis > 0 ? data.cycleStartMillis : now.getTime();
        return new ScheduleWindow(new Date(start), new Date(start + 86_400_000L));
    }

    public ScheduleWindow getScheduleWindow() {
        return getScheduleWindow(new Date());
    }

    ScheduleWindow getScheduleWindow(Date now) {
        if (ordered()) return getPlayerWindow(null, now);
        if (isRotating()) {
            var start = periodStart(now);
            return new ScheduleWindow(start.getTime(), periodEnd(start).getTime());
        }
        if (towerScheduleConfig != null) {
            var start = towerScheduleConfig.getScheduleStartTime();
            var end = towerScheduleConfig.getNextScheduleChangeTime();
            if (start != null && end != null && start.before(end) && end.after(now)) {
                return new ScheduleWindow(start, end);
            }
        }

        // Older deployments may still hold an expired TowerSchedule.json after a jar update.
        var start = periodStart(now);
        return new ScheduleWindow(start.getTime(), periodEnd(start).getTime());
    }

    /** When the rotation on offer began. */
    public Date getScheduleStartTime() {
        return getScheduleWindow().startTime();
    }

    /** When it gives way to the next one. The client counts down to this. */
    public Date getNextScheduleChangeTime() {
        return getScheduleWindow().endTime();
    }

    // endregion

    public TowerScheduleData getCurrentTowerScheduleData() {
        return getCurrentTowerScheduleData(new Date());
    }

    TowerScheduleData getCurrentTowerScheduleData(Date now) {
        if (ordered()) return getPlayerSchedule(null, now);
        int trial = GAME_OPTIONS.tower.trialScheduleId;
        if (trial > 0) {
            return getPlayableSchedules().contains(trial)
                    ? GameData.getTowerScheduleDataMap().get(trial)
                    : null;
        }
        // A pinned id is served as asked, playable or not - that is what pinning is for.
        int pinned = GAME_OPTIONS.tower.scheduleId;
        if (pinned > 0) {
            var data = GameData.getTowerScheduleDataMap().get(pinned);
            if (data != null) return data;
        }

        if (isRotating()) {
            var pool = getRotationPool();
            if (!pool.isEmpty()) {
                // Select by the local calendar day, including on daylight-saving transitions.
                long day = periodStart(now).toInstant().atZone(ZoneId.systemDefault())
                        .toLocalDate().toEpochDay();
                int index = Math.floorMod(day, pool.size());
                return GameData.getTowerScheduleDataMap().get(pool.get(index).intValue());
            }
        } else {
            // The newest rotation the resources can build is as close to the live game as this
            // server gets; anything older is a step backwards from it.
            var newest = getNewestPlayable();
            if (newest > 0) {
                var data = GameData.getTowerScheduleDataMap().get(newest);
                if (data != null) return data;
            }
        }

        return null;
    }

    public List<Integer> getAllFloors() {
        var schedule = this.getCurrentTowerScheduleData();
        if (schedule == null) return List.of();

        List<Integer> floors = new ArrayList<>(schedule.getEntranceFloorId());
        floors.addAll(this.getScheduleFloors());
        return floors;
    }

    public List<Integer> getScheduleFloors() {
        return getScheduleFloors(getCurrentTowerScheduleData());
    }

    public static List<Integer> getScheduleFloors(TowerScheduleData schedule) {
        // TowerScheduleData.onLoad drops the empty slots, so the first one left is the live half.
        if (schedule == null || schedule.getSchedules().isEmpty()) return List.of();
        return schedule.getSchedules().get(0).getFloorList();
    }

    public int getNextFloorId(int floorId) {
        return getNextFloorId(getCurrentTowerScheduleData(), floorId);
    }

    static int getNextFloorId(TowerScheduleData schedule, int floorId) {
        if (schedule == null) return 0;

        var entranceFloors = schedule.getEntranceFloorId();
        var scheduleFloors = getScheduleFloors(schedule);
        if (ordered()) {
            scheduleFloors = scheduleFloors.stream().filter(id -> !isSkippedInOrderedCycle(id)).toList();
        }
        var nextId = 0;

        // find in entrance floors first
        for (int i = 0; i < entranceFloors.size() - 1; i++) {
            if (floorId == entranceFloors.get(i)) {
                nextId = entranceFloors.get(i + 1);
            }
        }

        if (!entranceFloors.isEmpty()
                && floorId == entranceFloors.get(entranceFloors.size() - 1)
                && !scheduleFloors.isEmpty()) {
            nextId = scheduleFloors.get(0);
        }

        if (nextId != 0) {
            return nextId;
        }

        // find in schedule floors
        for (int i = 0; i < scheduleFloors.size() - 1; i++) {
            if (floorId == scheduleFloors.get(i)) {
                nextId = scheduleFloors.get(i + 1);
            }
        }
        return nextId;
    }

    public Integer getLastEntranceFloor() {
        var schedule = this.getCurrentTowerScheduleData();
        if (schedule == null || schedule.getEntranceFloorId().isEmpty()) return 0;
        return schedule.getEntranceFloorId().get(schedule.getEntranceFloorId().size() - 1);
    }
}
