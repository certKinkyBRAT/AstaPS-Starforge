package emu.grasscutter.game.world;

import static emu.grasscutter.game.props.ClimateType.*;
import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import com.google.gson.JsonParser;
import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.world.WeatherData;
import emu.grasscutter.game.props.ClimateType;
import emu.grasscutter.game.props.SceneType;
import emu.grasscutter.game.quest.GameMainQuest;
import emu.grasscutter.game.quest.GameQuest;
import emu.grasscutter.game.quest.QuestManager;
import emu.grasscutter.game.quest.enums.QuestState;
import emu.grasscutter.net.proto.SceneAreaWeatherNotifyOuterClass.SceneAreaWeatherNotify;
import emu.grasscutter.server.packet.send.PacketSceneAreaWeatherNotify;
import emu.grasscutter.utils.FileUtils;
import java.nio.file.Files;
import java.util.*;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
class OrobashiWeatherTest {
    private static final Gson GSON = new Gson();

    private static class Visitor extends TestWorld.TestPlayer {
        final QuestManager quests = new QuestManager(this);
        final List<Integer> changes = new ArrayList<>();
        int area;
        ClimateType climate = CLIMATE_SUNNY;

        @Override public QuestManager getQuestManager() { return quests; }
        @Override public int getWeatherId() { return area; }
        @Override public ClimateType getClimate() { return climate; }
        @Override public void setWeather(int id, ClimateType type) {
            changes.add(id);
            area = id;
            climate = type;
        }

        GameQuest step(int id) {
            var child = new GameQuest();
            child.setState(QuestState.QUEST_STATE_UNFINISHED);
            quests.getMainQuests().put(id / 100, new GameMainQuest() {
                @Override public Map<Integer, GameQuest> getChildQuests() {
                    return Map.of(id, child);
                }
            });
            return child;
        }
    }

    private final Visitor host = new Visitor();
    private final Position arena = new Position(-3941, 261, -2340);

    private static WeatherData weather(int id, ClimateType climate) {
        return GSON.fromJson("{areaID:" + id + ",sceneID:3,isDefaultValid:true,defaultClimate:"
                + climate + "}", WeatherData.class);
    }

    @Test
    void seiraiAndTsurumiDoNotFollowYashioriCompletion() {
        host.step(7213205).setState(QuestState.QUEST_STATE_FINISHED);
        var fog = new OrobashiWeather.Region(new WorldAreaIndex.Area(3109, new float[0], new float[0], 0),
                weather(3109, CLIMATE_MIST), 500);
        var storm = new OrobashiWeather.Region(new WorldAreaIndex.Area(3097, new float[0], new float[0], 0),
                weather(3097, CLIMATE_SUNNY), 500);
        assertTrue(fog.enabled(host, true));
        assertTrue(storm.enabled(host, true));
        host.step(7215523).setState(QuestState.QUEST_STATE_FINISHED);
        assertFalse(storm.enabled(host, true));
        assertTrue(fog.enabled(host, true));
        assertTrue(InazumaHazards.cleared(host, 10));
        assertFalse(InazumaHazards.cleared(host, 11));
        host.step(7216710).setState(QuestState.QUEST_STATE_FINISHED);
        assertFalse(fog.enabled(host, true));
        assertTrue(OrobashiWeather.handles(7215523, 3098, 1));
        assertFalse(OrobashiWeather.handles(7215523, 3098, 0));
    }

    @Test
    void onlyRecognizesTheAuthoredActions() {
        assertTrue(OrobashiWeather.handles(7213006, 3136, 0));
        assertTrue(OrobashiWeather.handles(7213205, 3087, 1));
        assertFalse(OrobashiWeather.handles(7213205, 3087, 0));
        assertFalse(OrobashiWeather.handles(7212906, 3136, 0));
        assertFalse(OrobashiWeather.handles(35901, 3, 1));
    }

    @Test
    void anUnfinishedWardStillRainsAndFinalQuestWinsOnReentry() {
        var shape = new WorldAreaIndex.Area(3136, new float[]{-4000,-3800,-3900},
                new float[]{-2400,-2400,-2200}, 3);
        var rain = weather(3136, CLIMATE_RAIN);
        var clear = weather(3087, CLIMATE_SUNNY);
        var after = new WorldAreaIndex.Area(3087, new float[]{-4000,-3800,-3900},
                new float[]{-2400,-2400,-2200}, 3);
        var regions = List.of(new OrobashiWeather.Region(after, clear, 500),
                new OrobashiWeather.Region(shape, rain, 500));
        assertSame(rain, OrobashiWeather.select(regions, host, arena));
        var ward = host.step(7213006);
        assertSame(rain, OrobashiWeather.select(regions, host, arena));
        ward.setState(QuestState.QUEST_STATE_FINISHED);
        assertNull(OrobashiWeather.select(regions, host, arena));
        host.getForcedFinishedQuests().add(72132);
        assertSame(clear, OrobashiWeather.select(regions, host, arena));
        assertNull(OrobashiWeather.select(regions, host, new Position()));
    }

    @Test
    void weatherChangesOncePerTransitionAndRespectsLaterOverrides() throws Exception {
        var visitor = new Visitor();
        visitor.setUid(42);
        visitor.setSceneId(3);
        visitor.area = 2021;
        var controller = new OrobashiWeather();
        var rain = weather(3136, CLIMATE_RAIN);
        controller.apply(visitor, rain);
        controller.apply(visitor, rain);
        var packet = SceneAreaWeatherNotify.parseFrom(new PacketSceneAreaWeatherNotify(visitor).getData());
        assertEquals(3136, packet.getWeatherAreaId());
        assertEquals(CLIMATE_RAIN.getValue(), packet.getClimateType());
        controller.apply(visitor, weather(3139, CLIMATE_CLOUDY));
        controller.apply(visitor, null);
        assertEquals(List.of(3136, 3139, 2021), visitor.changes);
        assertEquals(CLIMATE_SUNNY, visitor.climate);
        controller.apply(visitor, rain);
        visitor.setWeather(3, CLIMATE_THUNDERSTORM);
        controller.apply(visitor, rain);
        assertEquals(3, visitor.area);
        visitor.setWeather(0, CLIMATE_SUNNY);
        controller.apply(visitor, rain);
        assertEquals(3136, visitor.area);
        visitor.setWeather(3, CLIMATE_THUNDERSTORM);
        controller.leave(visitor);
        assertEquals(3, visitor.area);
        assertEquals(CLIMATE_THUNDERSTORM, visitor.climate);
    }

    @Test
    @Tag("integration")
    void coOpUsesTheHostWardAcrossLoadingTravelAndReentry() throws Exception {
        var table = GameData.getWeatherDataMap();
        var original = new HashMap<>(table);
        try (var reader = Files.newBufferedReader(FileUtils.getExcelPath("WeatherExcelConfigData.json"))) {
            for (var row : GSON.fromJson(reader, WeatherData[].class)) table.put(row.getId(), row);
            var scene = new TestWorld.TestScene(TestWorld.create(host), 3, SceneType.SCENE_WORLD);
            var guest = new Visitor();
            guest.setUid(43);
            guest.setScene(scene);
            guest.setSceneId(3);
            guest.getPosition().set(arena);
            guest.getForcedFinishedQuests().add(72132);
            var weather = new OrobashiWeather();
            weather.update(scene, guest);
            assertTrue(guest.changes.isEmpty());
            guest.setSceneLoadState(Visitor.SceneLoadState.LOADED);
            weather.update(scene, guest);
            weather.update(scene, guest);
            host.step(7213006).setState(QuestState.QUEST_STATE_FINISHED);
            weather.update(scene, guest);
            guest.getPosition().set(0, 0, 0);
            weather.update(scene, guest);
            guest.getPosition().set(arena);
            new OrobashiWeather().update(scene, guest);
            assertEquals(List.of(3136, 3139, 0, 3139), guest.changes);
        } finally {
            table.clear();
            table.putAll(original);
        }
    }

    @Test
    @Tag("integration")
    void installedIslandPolygonsAndWardSequence() throws Exception {
        var data = new HashMap<Integer, WeatherData>();
        try (var reader = Files.newBufferedReader(FileUtils.getExcelPath("WeatherExcelConfigData.json"))) {
            for (var row : GSON.fromJson(reader, WeatherData[].class)) data.put(row.getId(), row);
        }
        List<OrobashiWeather.Region> regions;
        try (var reader = Files.newBufferedReader(FileUtils.getScriptPath("Scene/3/scene3_weather_areas.json"))) {
            regions = OrobashiWeather.parse(JsonParser.parseReader(reader).getAsJsonArray(), data::get);
        }
        var canyon = new Position(-3600, 260, -2100);
        var pit = new Position(-4020, 220, -2360);
        var ruins = new Position(-3694, 260, -1763);
        assertNull(OrobashiWeather.select(regions, host, new Position(1639, 300, -2660)));
        assertEquals(3008, OrobashiWeather.select(regions, host, canyon).getId());
        assertEquals(3016, OrobashiWeather.select(regions, host, pit).getId());
        assertEquals(3010, OrobashiWeather.select(regions, host, new Position(-4020, 300, -2360)).getId());
        assertEquals(3136, OrobashiWeather.select(regions, host, new Position(-3927, 340, -2367)).getId());
        host.step(7212906).setState(QuestState.QUEST_STATE_FINISHED);
        assertEquals(3018, OrobashiWeather.select(regions, host, canyon).getId());
        assertEquals(3136, OrobashiWeather.select(regions, host, arena).getId());
        host.step(7213006).setState(QuestState.QUEST_STATE_FINISHED);
        assertEquals(3139, OrobashiWeather.select(regions, host, arena).getId());
        assertEquals(3016, OrobashiWeather.select(regions, host, pit).getId());
        host.step(7213106).setState(QuestState.QUEST_STATE_FINISHED);
        assertEquals(3023, OrobashiWeather.select(regions, host, pit).getId());
        assertEquals(3017, OrobashiWeather.select(regions, host, ruins).getId());
        host.step(7213204).setState(QuestState.QUEST_STATE_FINISHED);
        assertEquals(3024, OrobashiWeather.select(regions, host, ruins).getId());
        host.step(7213205).setState(QuestState.QUEST_STATE_FINISHED);
        assertEquals(3087, OrobashiWeather.select(regions, host, arena).getId());
        assertEquals(3080, OrobashiWeather.select(regions, host, ruins).getId());
        assertEquals(3089, OrobashiWeather.select(regions, host, pit).getId());
    }
}
