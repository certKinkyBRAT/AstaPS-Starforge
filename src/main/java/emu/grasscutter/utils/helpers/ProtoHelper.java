package emu.grasscutter.utils.helpers;

import emu.grasscutter.game.props.PlayerProperty;
import emu.grasscutter.net.proto.PropValueOuterClass.PropValue;

public interface ProtoHelper {
    static PropValue newPlayerPropValue(int id, int value) {
        // The client checks the nominal points for a full 100-craft queue.
        if (id == PlayerProperty.PROP_PLAYER_FORGE_POINT.getId()) {
            value = Math.max(value, 100 * 10_000);
        }
        return PropValue.newBuilder().setType(id).setIval(value).setVal(value).build();
    }

    static PropValue newPropValue(PlayerProperty key, int value) {
        return PropValue.newBuilder().setType(key.getId()).setIval(value).setVal(value).build();
    }
}
