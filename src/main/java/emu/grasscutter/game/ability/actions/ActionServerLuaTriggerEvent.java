package emu.grasscutter.game.ability.actions;

import com.google.protobuf.ByteString;
import emu.grasscutter.data.binout.AbilityModifier.AbilityModifierAction;
import emu.grasscutter.game.ability.Ability;
import emu.grasscutter.game.entity.GameEntity;
import emu.grasscutter.scripts.constants.EventType;
import emu.grasscutter.scripts.data.ScriptArgs;

@AbilityAction(AbilityModifierAction.Type.ServerLuaTriggerEvent)
public final class ActionServerLuaTriggerEvent extends AbilityActionHandler {
    @Override
    public boolean execute(Ability ability, AbilityModifierAction action, ByteString data, GameEntity target) {
        if (target == null || target.getScene() == null || target.getGroupId() == 0
                || action.luaCallType != AbilityModifierAction.LuaCallType.FromGroup
                || action.sourceName == null || action.sourceName.isBlank()) return false;
        if ("KresnikMine_Broken".equals(action.sourceName)
                && target instanceof emu.grasscutter.game.entity.EntityGadget ore
                && ore.getGadgetId() == 73094084 && target.getScene().getId() == 3)
            target.getScene().getSnezhnaya().mine(ore, ability.getPlayerOwner());
        target.getScene().getScriptManager().callEvent(
                new ScriptArgs(target.getGroupId(), EventType.EVENT_LUA_NOTIFY, target.getConfigId())
                        .setSourceEntityId(target.getId()).setEventSource(action.sourceName));
        return true;
    }
}
