package emu.grasscutter.utils.helpers;

import emu.grasscutter.game.props.PlayerProperty;
import emu.grasscutter.net.proto.PropValueOuterClass.PropValue;

public interface ProtoHelper {
    static PropValue newPlayerPropValue(int id, int value) {
        // The client checks the original 10,000 points per Mystic Ore before sending a
        // request. Keep a full batch selectable even when other ores spent the daily pool.
        // Only the wire value changes. Other recipes still check the saved balance.
        if (id == PlayerProperty.PROP_PLAYER_FORGE_POINT.getId()) {
            value = Math.max(value, 10 * 10_000);
        }
        return PropValue.newBuilder().setType(id).setIval(value).setVal(value).build();
    }

    static PropValue newPropValue(PlayerProperty key, int value) {
        return PropValue.newBuilder().setType(key.getId()).setIval(value).setVal(value).build();
    }
}
