package emu.grasscutter.game.quest;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.game.world.Position;
import java.util.Map;
import org.junit.jupiter.api.Test;

class LiyueRuneRoomTest {
    @Test
    void everyWallCanReachTheFloorAndReturnWithoutDrift() {
        var start = LiyueRuneRoom.Frame.read(Map.of());
        var walls = new Position[] {new Position(0, 0, -44), new Position(-44, 0, 0),
                new Position(0, 0, 44), new Position(44, 0, 0)};
        for (int i = 0; i < 4; i++) {
            var face = start.turn(i + 1);
            assertEquals(-44, face.map(walls[i]).getY());
            assertEquals(start, face.turn((i + 2) % 4 + 1));
            assertEquals(2, -face.turn(i + 1).y());
            assertEquals(start, face.turn(i + 1).turn(i + 1).turn(i + 1));
        }
        assertThrows(IllegalArgumentException.class, () -> start.turn(0));
    }

    @Test
    void restoredWallUsesOriginalTileCoordinates() {
        var frame = LiyueRuneRoom.Frame.read(Map.of("cube_x", 1, "cube_y", -3, "cube_z", 2));
        var original = new Position(11, 14, 44);
        var placed = frame.map(original);
        assertEquals(11, placed.getX());
        assertEquals(-44, placed.getY());
        assertEquals(14, placed.getZ());
        assertEquals(44, original.getZ());
        var flat = frame.rotate(new Position(90, 180, 0));
        assertEquals(0, flat.getX(), 0.001);
        assertEquals(0, flat.getZ(), 0.001);
    }
}
