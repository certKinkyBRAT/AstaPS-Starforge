package emu.grasscutter.game.tower;

import dev.morphia.annotations.Entity;

/** Keep legacy progress at the original document root and ordered progress one level below. */
@Entity
public class TowerData extends TowerProgress {
    TowerProgress orderedProgress;
}
