package emu.grasscutter.scripts.data;

import emu.grasscutter.game.world.Position;
import lombok.*;

@ToString
@Setter
public class SceneConfig {
    public Position vision_anchor;
    public Position born_pos;
    public Position born_rot;
    public Position begin_pos;
    public Position size;
    public float die_y;

    // The 7.3 scene files also export a valid born_point_list[1] for these two
    // dungeons. Only substitute it for the known copied X coordinate or zero origin.
    void repairShadowEntry(int sceneId) {
        if (born_pos == null) return;
        if (sceneId == 51343 && born_pos.computeDistance(new Position(414.348f, 414.348f, 312.066f)) < .01) {
            born_pos = new Position(414.348f, 499.603f, 312.066f);
            born_rot = new Position(0, 307.147f, 0);
        } else if (sceneId == 51345 && born_pos.computeDistance(new Position()) == 0) {
            born_pos = new Position(365.808f, 506.227f, 352.822f);
            born_rot = new Position(.067f, 183.59f, .98f);
        }
    }

    /**
     * Spawn point for a player entering the scene with no saved position.
     *
     * <p>Not every {@code scene<id>_config.lua} declares {@code born_pos} - some only carry {@code
     * begin_pos}, and a few only {@code vision_anchor}. Reading {@code born_pos} directly left
     * those scenes with a null default, which drops the player at whatever position they carried in
     * from the previous scene. Fall through the other anchors instead.
     *
     * @return the best available spawn point, or {@code null} when the config declares none
     */
    public Position resolveBornPos() {
        if (born_pos != null) {
            return born_pos;
        }
        if (begin_pos != null) {
            return begin_pos;
        }
        return vision_anchor;
    }

    /**
     * Spawn rotation matching {@link #resolveBornPos()}.
     *
     * @return {@code born_rot}, or {@code null} when the config declares none - the caller keeps
     *     the player's current rotation, which is the right answer for a scene that never specified
     *     one
     */
    public Position resolveBornRot() {
        return born_rot;
    }
}
