package emu.grasscutter.game.train;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import emu.grasscutter.Grasscutter;
import emu.grasscutter.config.Configuration;
import emu.grasscutter.game.entity.EntityGadget;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.world.Position;
import emu.grasscutter.game.world.Scene;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.SnezhnayaTrainCallRspOuterClass.SnezhnayaTrainCallRsp;
import emu.grasscutter.net.proto.SnezhnayaTrainSetDestRspOuterClass.SnezhnayaTrainSetDestRsp;
import emu.grasscutter.net.proto.AbilityScalarValueEntryOuterClass.AbilityScalarValueEntry;
import emu.grasscutter.net.proto.AbilityStringOuterClass.AbilityString;
import emu.grasscutter.net.proto.VineManRunPlatformInfoOuterClass.VineManRunPlatformInfo;
import emu.grasscutter.net.proto.SnezhnayaTrainCallNotifyOuterClass.SnezhnayaTrainCallNotify;
import emu.grasscutter.net.proto.SnezhnayaTrainCallReqOuterClass.SnezhnayaTrainCallReq;
import emu.grasscutter.net.proto.SnezhnayaTrainSetDestReqOuterClass.SnezhnayaTrainSetDestReq;
import emu.grasscutter.net.proto.SnezhnayaTrainStateOuterClass.SnezhnayaTrainState;
import emu.grasscutter.net.proto.SnezhnayaTrainMapInfoNotifyOuterClass.SnezhnayaTrainMapInfoNotify;
import emu.grasscutter.server.packet.send.PacketIceCreature;
import emu.grasscutter.utils.FileUtils;
import emu.grasscutter.utils.Utils;
import java.io.Reader;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The Snezhnaya player train that Grey Eyes (widget 220133) calls.
 *
 * <p>From an official 7.1 capture: the train is a server-spawned gadget (73094085, no group) whose
 * SceneGadgetInfo field 27 carries its curve state; the client refuses to call when it does not
 * exist ("此处无法召唤列车"). The client owns it and moves it along its own curve data, so the server only
 * answers the call (9454 → 28608), follows the destination (7096) and broadcasts the train
 * position every 2 seconds (6819), taking the position from the client's movement.
 */
public final class SnezhnayaTrainSystem {
    public static final int GREY_EYES_WIDGET = 220133;
    public static final int PLAYER_TRAIN_GADGET = 73094085;
    private static final int SCENE = 3;
    private static final int BROADCAST_MS = 2000;

    /** Where the captured train stood: the park curve of station 1 (Nachalo). */
    private static final int PARK_CURVE = 371200117;

    private static final Position PARK_POS = new Position(7677.914f, 217.74f, 7673.833f);

    /** The train's global values as the capture showed them. */
    private static final Map<String, Float> TRAIN_GLOBALS = new java.util.LinkedHashMap<>();

    static {
        for (int i = 1; i <= 8; i++) TRAIN_GLOBALS.put("SGV_TrainCollection_0" + i, 1f);
        for (int i = 1; i <= 6; i++) TRAIN_GLOBALS.put("SGV_CarriageWallpaper_0" + i, 0f);
        TRAIN_GLOBALS.put("SGV_SnezhnayaTrain_TrainID", 0f);
        TRAIN_GLOBALS.put("SGV_SnezhnayaTrain_PlayerCallingStop", 2f);
    }

    private static final class TrainState {
        int entityId;
        List<Integer> route = List.of();
        java.lang.ref.WeakReference<Scene> world = new java.lang.ref.WeakReference<>(null);
        int taskId = -1;
        int curveId;
        int segment;
        int destStation;
        int sourceId;
        List<Integer> stations = List.of();
        List<Integer> reached = List.of();
        SnezhnayaTrainState state = SnezhnayaTrainState.SNEZHNAYA_TRAIN_STATE_NONE;
    }

    private static final Map<Integer, TrainState> TRAINS = new ConcurrentHashMap<>();
    private static volatile Tables tables;

    private SnezhnayaTrainSystem() {}

    /** Gadgets of the Snezhnaya trains (player trains and station trains). */
    private static final java.util.Set<Integer> TRAIN_GADGETS =
            java.util.Set.of(PLAYER_TRAIN_GADGET, 73144055, 73094006, 73144074);

    /** Whether {@code entity} is a train or something one of its abilities created. */
    public static boolean isTrainChain(emu.grasscutter.game.entity.GameEntity entity) {
        while (entity instanceof EntityGadget gadget) {
            if (TRAIN_GADGETS.contains(gadget.getGadgetId())) return true;
            if (gadget.getOwner() == null) return false;
            entity = gadget.getOwner();
        }
        return false;
    }

    /** Players carrying Grey Eyes get their train in Teyvat, parked at Nachalo. */
    public static void onEnterSceneDone(Player player) {
        Scene scene = player.getScene();
        if (scene == null || scene.getId() != SCENE) return;
        if (player.getInventory().getItemCountById(GREY_EYES_WIDGET) <= 0) return;

        var train = TRAINS.computeIfAbsent(player.getUid(), uid -> new TrainState());
        synchronized (train) {
            if (train.world.get() == scene && scene.getEntityById(train.entityId) instanceof EntityGadget existing
                    && existing.getGadgetId() == PLAYER_TRAIN_GADGET) {
                return;
            }
            var gadget =
                    new EntityGadget(scene, PLAYER_TRAIN_GADGET, PARK_POS.clone(), new Position());
            TRAIN_GLOBALS.forEach((name, value) ->
                    gadget.getExtraGlobalValues()
                            .put(
                                    Utils.abilityHash(name),
                                    AbilityScalarValueEntry.newBuilder()
                                            .setKey(
                                                    AbilityString.newBuilder()
                                                            .setHash(Utils.abilityHash(name)))
                                            .setFloatValue(value)
                                            .build()));
            // Parked: on the park curve but not started, so the client neither runs it along the
            // curve nor animates it as moving. A call (3893) hands it the client's curve state.
            gadget.setCurveMoveInfo(
                    VineManRunPlatformInfo
                            .newBuilder()
                            .setStartTime(scene.getSceneTime())
                            .setCurveId(PARK_CURVE)
                            .setCurveGroupId(1)
                            .setRouteIndex(1)
                            .build());
            scene.addEntity(gadget);
            train.world = new java.lang.ref.WeakReference<>(scene);
            train.taskId = -1;
            train.state = SnezhnayaTrainState.SNEZHNAYA_TRAIN_STATE_NONE;
            train.route = train.stations = train.reached = List.of();
            train.destStation = 0;
            train.entityId = gadget.getId();
            train.curveId = PARK_CURVE;
            train.segment = 1;
            Grasscutter.getLogger()
                    .debug(
                            "[Train] uid={} train entity {} parked at {}",
                            player.getUid(),
                            gadget.getId(),
                            PARK_POS);
        }
    }

    /** Grey Eyes called the train to the curve the player stands by. */
    public static void onCall(Player player, SnezhnayaTrainCallReq req) {
        onEnterSceneDone(player);
        var info = req.getVineManRunPlatform();
        var train = TRAINS.get(player.getUid());
        int station = tables().stationOf(info.getCurveId());
        Grasscutter.getLogger()
                .debug(
                        "[Train] uid={} call: curve {} segment {} progress {} speed {} routes {} -> station {}",
                        player.getUid(),
                        info.getCurveId(),
                        info.getCurveGroupId(),
                        info.getPointProgress(),
                        info.getSpeed(),
                        info.getCurveGroupListList().size(),
                        station);
        boolean valid = ownTrain(player, train) != null && info.getCurveId() > 0;
        player.sendPacket(new PacketIceCreature(PacketOpcodes.SnezhnayaTrainCallRsp,
                SnezhnayaTrainCallRsp.newBuilder().setRetcode(valid ? 0 : -1).build()));
        if (!valid) return;
        synchronized (train) {
            train.route = List.of();
            train.curveId = info.getCurveId();
            train.segment = info.getCurveGroupId();
            train.state = SnezhnayaTrainState.SNEZHNAYA_TRAIN_STATE_NONE;
            train.destStation = 0;
            train.stations = List.of();
            train.reached = List.of();
            if (player.getScene() != null
                    && player.getScene().getEntityById(train.entityId)
                            instanceof EntityGadget gadget) {
                gadget.setCurveMoveInfo(info);
                if (gadget.getGadgetId() == PLAYER_TRAIN_GADGET && info.getCurveId() > 0
                        && player.getScene().getId() == SCENE) {
                    var pos = player.getPosition();
                    player.getQuestManager().queueEvent(
                            emu.grasscutter.game.quest.enums.QuestContent.QUEST_CONTENT_CALL_PLAYER_TRAIN_IN_RANGE,
                            SCENE, Float.floatToIntBits(pos.getX()), Float.floatToIntBits(pos.getY()),
                            Float.floatToIntBits(pos.getZ()));
                }
            }
            startBroadcast(player, train);
        }
        player.sendPacket(
                new PacketIceCreature(
                        PacketOpcodes.SnezhnayaTrainCallNotify,
                        SnezhnayaTrainCallNotify.newBuilder().setTrackId(station).build()));
    }

    /** the player picked a destination; the train starts running. */
    public static void onSetRoute(Player player, SnezhnayaTrainSetDestReq req) {
        var train = TRAINS.get(player.getUid());
        var route = new ArrayList<Integer>();
        req.getCurveGroupListList().forEach(r -> route.addAll(r.getCurveIdListList()));
        Grasscutter.getLogger()
                .debug(
                        "[Train] uid={} route to station {} via {} stations {}",
                        player.getUid(),
                        req.getDestId(),
                        route,
                        req.getStationIdListList());
        boolean valid = ownTrain(player, train) != null && req.getDestId() > 0
                && !route.isEmpty() && !route.contains(0);
        var response = SnezhnayaTrainSetDestRsp.newBuilder().setRetcode(valid ? 0 : -1);
        if (valid) response.setSourceId(req.getSourceId()).setDestId(req.getDestId())
                .addAllCurveGroupList(req.getCurveGroupListList())
                .addAllStationIdList(req.getStationIdListList());
        player.sendPacket(new PacketIceCreature(PacketOpcodes.SnezhnayaTrainSetDestRsp, response.build()));
        if (!valid) return;
        synchronized (train) {
            train.route = List.copyOf(route);
            int calledAt = tables().stationOf(train.curveId);
            train.curveId = tables().nextCurve(train.curveId, route);
            train.destStation = req.getDestId();
            train.sourceId = req.getSourceId();
            train.stations = List.copyOf(req.getStationIdListList());
            train.reached = passed(train.stations, calledAt, List.of());
            train.state = SnezhnayaTrainState.SNEZHNAYA_TRAIN_STATE_RUNNING;
            startBroadcast(player, train);
            sendState(player, train);
        }
    }

    static List<Integer> passed(List<Integer> stops, int current, List<Integer> previous) {
        int index = stops.indexOf(current);
        return current <= 0 || index < previous.size() ? previous : List.copyOf(stops.subList(0, index + 1));
    }

    private static EntityGadget ownTrain(Player player, TrainState train) {
        Scene scene = player.getScene();
        if (scene == null || scene.getId() != SCENE || train == null || train.world.get() != scene
                || player.getInventory().getItemCountById(GREY_EYES_WIDGET) <= 0) return null;
        return scene.getEntityById(train.entityId) instanceof EntityGadget g
                && g.getGadgetId() == PLAYER_TRAIN_GADGET ? g : null;
    }

    public static void board(Player player) {
        var train = TRAINS.get(player.getUid());
        var gadget = ownTrain(player, train);
        if (gadget == null) return;
        var pos = gadget.getPosition().clone();
        if (!emu.grasscutter.game.player.SnezhnayaFrigid.contains(SCENE, pos)
                || !Float.isFinite(pos.getY())) return;
        player.getWorld().transferPlayerToScene(player, SCENE, pos.addY(1.5f));
    }

    /** Client movement names the current curve. Do not infer arrivals from elapsed wall time. */
    public static void moved(Player player, EntityGadget trainGadget, int curve, float speed) {
        var train = TRAINS.get(player.getUid());
        if (train == null || train.entityId != trainGadget.getId() || train.world.get() != player.getScene()) return;
        synchronized (train) {
            if (train.state != SnezhnayaTrainState.SNEZHNAYA_TRAIN_STATE_RUNNING
                    || !train.route.contains(curve)) return;
            train.curveId = curve;
            int station = tables().stationOf(curve);
            train.reached = passed(train.stations, station, train.reached);
            if (station == train.destStation && speed < .1f) {
                train.state = SnezhnayaTrainState.SNEZHNAYA_TRAIN_STATE_STOPPED;
                sendState(player, train);
            }
        }
    }

    private static void startBroadcast(Player player, TrainState train) {
        Scene scene = player.getScene();
        if (scene == null || train.taskId >= 0) return;
        int ticks = Math.max(1, BROADCAST_MS / Math.max(1, Configuration.GAME_INFO.tickRateMs));
        int[] task = new int[1];
        train.taskId = task[0] =
                scene.getScheduler()
                        .scheduleRepeatingTask(
                                () -> {
                                    synchronized (train) {
                                        if (train.world.get() != scene || train.taskId != task[0]) {
                                            scene.getScheduler().cancelTask(task[0]);
                                            return;
                                        }
                                        if (!player.isOnline()
                                                || player.getScene() != scene
                                                || !(scene.getEntityById(train.entityId)
                                                        instanceof EntityGadget)) {
                                            scene.getScheduler().cancelTask(train.taskId);
                                            train.taskId = -1;
                                            return;
                                        }
                                        sendState(player, train);
                                    }
                                },
                                ticks);
    }

    private static void sendState(Player player, TrainState train) {
        var scene = player.getScene();
        if (scene == null || !(scene.getEntityById(train.entityId) instanceof EntityGadget gadget))
            return;
        var notify =
                SnezhnayaTrainMapInfoNotify.newBuilder()
                        .setPos(gadget.getPosition().toProto())
                        .setCurveId(train.curveId)
                        .setPointIndex(train.segment)
                        .setState(train.state);
        if (train.state != SnezhnayaTrainState.SNEZHNAYA_TRAIN_STATE_NONE) {
            notify.setDestId(train.destStation)
                    .setSourceId(train.sourceId)
                    .addAllStationIdList(train.stations)
                    .addAllPassedStationIdList(train.reached);
        }
        player.sendPacket(
                new PacketIceCreature(PacketOpcodes.SnezhnayaTrainMapInfoNotify, notify.build()));
    }

    static Tables tables() {
        var t = tables;
        if (t == null) {
            synchronized (SnezhnayaTrainSystem.class) {
                if (tables == null) tables = Tables.load();
                t = tables;
            }
        }
        return t;
    }

    /**
     * SnezhnayaTrainStationMapConfigData and SnezhnayaTrackToCurveConfigData, field names
     * obfuscated.
     */
    static final class Tables {
        /** Curve id → station id (HKHLDFJLLGA lists a station's curves). */
        final Map<Integer, Integer> stationByCurve = new HashMap<>();

        /** Curve id → the curve it leads into (CHIDBFEHEGB group → HGGFDDEOEBD). */
        final Map<Integer, Integer> forwardByCurve = new HashMap<>();

        int stationOf(int curve) {
            return this.stationByCurve.getOrDefault(curve, 0);
        }

        /**
         * The curve after {@code current} on {@code route}: its successor in the list, else its
         * forward link.
         */
        int nextCurve(int current, List<Integer> route) {
            int i = route.indexOf(current);
            if (i >= 0 && i + 1 < route.size()) return route.get(i + 1);
            var forward = this.forwardByCurve.get(current);
            if (forward != null && route.contains(forward)) return forward;
            return route.isEmpty() ? current : route.get(0);
        }

        static Tables load() {
            var t = new Tables();
            try {
                for (JsonObject row : rows("SnezhnayaTrainStationMapConfigData.json")) {
                    int station = row.has("id") ? row.get("id").getAsInt() : 0;
                    if (station == 0) continue;
                    if (row.has("OKLBGKJEHMM")) t.stationByCurve.put(row.get("OKLBGKJEHMM").getAsInt(), station);
                    if (!row.has("HKHLDFJLLGA")) continue;
                    for (JsonElement c : row.getAsJsonArray("HKHLDFJLLGA"))
                        t.stationByCurve.put(c.getAsInt(), station);
                }
                for (JsonObject row : rows("SnezhnayaTrackToCurveConfigData.json")) {
                    if (!row.has("CHIDBFEHEGB") || !row.has("HGGFDDEOEBD")) continue;
                    int forward = row.get("HGGFDDEOEBD").getAsInt();
                    for (String c : row.get("CHIDBFEHEGB").getAsString().split(",")) {
                        if (!c.isBlank()) t.forwardByCurve.put(Integer.parseInt(c.trim()), forward);
                    }
                }
            } catch (Exception e) {
                Grasscutter.getLogger().warn("Failed to read the Snezhnaya train tables", e);
            }
            return t;
        }

        private static List<JsonObject> rows(String file) throws Exception {
            var out = new ArrayList<JsonObject>();
            var path = FileUtils.getExcelPath(file);
            if (!Files.isRegularFile(path)) return out;
            try (Reader reader = Files.newBufferedReader(path)) {
                JsonElement root = JsonParser.parseReader(reader);
                if (root instanceof JsonArray array) {
                    for (JsonElement e : array) if (e.isJsonObject()) out.add(e.getAsJsonObject());
                }
            }
            return out;
        }
    }
}
