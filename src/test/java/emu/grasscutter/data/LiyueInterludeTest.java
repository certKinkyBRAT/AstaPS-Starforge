package emu.grasscutter.data;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.excels.quest.QuestData;
import emu.grasscutter.game.quest.enums.QuestContent;
import emu.grasscutter.utils.JsonUtils;
import java.nio.file.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

@ExtendWith(ServerResourceFixture.class)
class LiyueInterludeTest {
    @Test
    void onlyRestoreTheHiddenBeishtDoorIfMissing(@TempDir Path dir) throws Exception {
        var script = dir.resolve("scene3_point.json");
        String doors = """
                {"points":{"461":{"$type":"DungeonEntry","forbidSimpleUnlock":true,
                "pos":{"x":1,"y":2,"z":3},"dungeonIds":[1126]},"462":{"$type":"TransPoint"}}}
                """;
        var config = JsonUtils.decode("{points:{}}", ResourceLoader.ScenePointConfig.class);
        Files.writeString(script, doors.replace("1126", "1125"));
        ResourceLoader.restoreBeishtEntry(config, script);
        assertTrue(config.points.isEmpty());
        Files.writeString(script, doors);
        ResourceLoader.restoreBeishtEntry(config, script);
        var point = config.points.get(461);
        assertEquals(1, config.points.size());
        assertArrayEquals(new int[] {1126}, point.getDungeonIds());
        ResourceLoader.restoreBeishtEntry(config, script);
        assertSame(point, config.points.get(461));
    }

    @Test
    void chasmTravelKeepsItsPrerequisitesAndAnyFutureNativeCondition() {
        String row = """
                {mainId:1019,subId:101907,beginExec:[],finishExec:[],failExec:[],failCond:[],
                 acceptCond:[{type:'QUEST_COND_STATE_EQUAL',param:[102510,3]}],finishCond:[]}
                """;
        var key = "QUEST_COND_STATE_EQUAL102510";
        var cache = GameData.getBeginCondQuestMap();
        var old = cache.remove(key);
        try {
            var travel = JsonUtils.decode(row, QuestData.class);
            travel.onLoad();
            var arrival = travel.getFinishCond().getFirst();
            assertEquals(QuestContent.QUEST_CONTENT_PRESENT_AT_SPECIFIC_SCENE, arrival.getType());
            assertArrayEquals(new int[] {6, 0}, arrival.getParam());
            assertArrayEquals(new int[] {102510, 3}, travel.getAcceptCond().getFirst().getParam());
            var nativeStep = JsonUtils.decode(row.replace("finishCond:[]",
                    "finishCond:[{type:'QUEST_CONTENT_FINISH_PLOT',param:[101907,0]}]"), QuestData.class);
            nativeStep.onLoad();
            assertEquals(QuestContent.QUEST_CONTENT_FINISH_PLOT, nativeStep.getFinishCond().getFirst().getType());
        } finally {
            cache.remove(key);
            if (old != null) cache.put(key, old);
        }
    }
}
