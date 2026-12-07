package emu.grasscutter.data.excels.dungeon;

import static org.junit.jupiter.api.Assertions.assertEquals;

import emu.grasscutter.utils.JsonUtils;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class AscensionDungeonSceneTest {
    @Test
    void ar58UsesTheInstalledAscensionFourSceneWithItsOwnDungeonRules(@TempDir Path scenes)
            throws Exception {
        var ascensionFour =
                JsonUtils.decode("{id:2016,sceneId:20028,showLevel:90,passCond:36}", DungeonData.class);
        var ar58 =
                JsonUtils.decode("{id:2017,sceneId:20029,showLevel:100,passCond:36}", DungeonData.class);
        var shared = Files.createDirectory(scenes.resolve("20028"));
        Files.createFile(shared.resolve("scene20028.lua"));

        ar58.reuseAscensionEncounter(scenes);
        assertEquals(20029, ar58.getSceneId());

        Files.createFile(shared.resolve("scene20028_block20028.lua"));
        ar58.reuseAscensionEncounter(scenes);
        ascensionFour.reuseAscensionEncounter(scenes);

        assertEquals(20028, ar58.getSceneId());
        assertEquals(2017, ar58.getId());
        assertEquals(100, ar58.getShowLevel());
        assertEquals(36, ar58.getPassCond());
        assertEquals(2016, ascensionFour.getId());
        assertEquals(20028, ascensionFour.getSceneId());
        assertEquals(90, ascensionFour.getShowLevel());
    }
}
