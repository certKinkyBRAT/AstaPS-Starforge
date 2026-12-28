package emu.grasscutter.game.ability.actions;

import com.google.protobuf.ByteString;
import emu.grasscutter.data.binout.AbilityModifier.AbilityModifierAction;
import emu.grasscutter.game.ability.Ability;
import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.entity.GameEntity;
import emu.grasscutter.game.quest.content.ContentCaptureAnimal;

/** The capture action is in the success branch of Linnea's fully charged arrow. */
@AbilityAction(AbilityModifierAction.Type.AvatarCaptureAnimal)
public final class ActionCaptureAnimal extends AbilityActionHandler {
    @Override
    public boolean execute(Ability ability, AbilityModifierAction action, ByteString data, GameEntity target) {
        var player = ability.getPlayerOwner();
        if (player == null || !(target instanceof EntityMonster animal)
                || !"Bullet_Linnea_ShootArrow_Special".equals(ability.getData().abilityName)) return false;
        var current = player.getTeamManager().getCurrentAvatarEntity();
        return current != null && ability.getCasterEntity() == current
                && ContentCaptureAnimal.report(player, current.getEntityTypeId(), animal);
    }
}
