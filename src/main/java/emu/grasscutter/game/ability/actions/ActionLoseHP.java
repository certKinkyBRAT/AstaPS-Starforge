package emu.grasscutter.game.ability.actions;

import com.google.protobuf.ByteString;
import emu.grasscutter.data.binout.AbilityModifier.AbilityModifierAction;
import emu.grasscutter.game.ability.Ability;
import emu.grasscutter.game.entity.*;
import emu.grasscutter.game.props.FightProperty;
import emu.grasscutter.game.world.OceanidCombat;
import emu.grasscutter.game.world.KnuckleDuckleCombat;

@AbilityAction(AbilityModifierAction.Type.LoseHP)
public final class ActionLoseHP extends AbilityActionHandler {
    @Override
    public boolean execute(
            Ability ability,
            AbilityModifierAction action,
            ByteString abilityData,
            GameEntity target) {
        var owner = ability.getOwner();
        if (target instanceof EntityAvatar avatar && ability.getData() != null
                && avatar.getScene() != null && avatar.getScene().getId() == 3
                && avatar.getScene().getInazuma().handlesHazard(avatar, ability.getData().abilityName))
            return true;

        // The encounter resolves the weekly strike at camera exit. A client
        // replay must never claim the character switched in after that hit.
        if (owner instanceof EntityMonster caster && caster.isWeeklyMetatron()
                && target instanceof EntityAvatar
                && "Monster_Metatron_S01_DivineLaws".equals(ability.getData().abilityName)
                && action.amountByTargetMaxHPRatio.get(ability) == 1f)
            return true;

        // The weekly final shield is settled exactly once by the four-realm controller.
        if (target instanceof EntityMonster boss && boss.isWeeklyMetatron()
                && "Monster_Metatron_S01_StageControl".equals(ability.getData().abilityName)
                && Math.abs(action.amountByTargetMaxHPRatio.get(ability) - .4f) < .0001f)
            return true;

        if (owner instanceof EntityClientGadget ownerGadget) {
            owner = ownerGadget.getScene().getEntityById(ownerGadget.getOwnerEntityId());

            if (ownerGadget.getOwner().getAbilityManager().isAbilityInvulnerable()) return true;
        }

        if (OceanidCombat.isBoss(target)
                        && "Monster_Oceanid_StageControl".equals(ability.getData().abilityName)
                || KnuckleDuckleCombat.ownsStampingDamage(target, ability.getData().abilityName))
            return true;

        if (action.enableLockHP && target.isLockHP()) {
            return true;
        }

        if (action.disableWhenLoading
                && target.getScene().getWorld().getHost().getSceneLoadState().getValue() < 2) {
            return true;
        }

        var amountByCasterMaxHPRatio = action.amountByCasterMaxHPRatio.get(ability);
        var amountByCasterAttackRatio = action.amountByCasterAttackRatio.get(ability);
        var amountByCasterCurrentHPRatio = action.amountByCasterCurrentHPRatio.get(ability);
        var amountByTargetCurrentHPRatio = action.amountByTargetCurrentHPRatio.get(ability);
        var amountByTargetMaxHPRatio = action.amountByTargetMaxHPRatio.get(ability);
        var limboByTargetMaxHPRatio = action.limboByTargetMaxHPRatio.get(ability);

        var amountToLose = action.amount.get(ability);
        amountToLose +=
                amountByCasterMaxHPRatio * owner.getFightProperty(FightProperty.FIGHT_PROP_MAX_HP);
        amountToLose +=
                amountByCasterAttackRatio
                        * owner.getFightProperty(FightProperty.FIGHT_PROP_CUR_ATTACK);
        amountToLose +=
                amountByCasterCurrentHPRatio
                        * owner.getFightProperty(FightProperty.FIGHT_PROP_CUR_HP);

        var currentHp = target.getFightProperty(FightProperty.FIGHT_PROP_CUR_HP);
        var maxHp = target.getFightProperty(FightProperty.FIGHT_PROP_MAX_HP);
        // Must use current HP — e.g. Hu Tao E costs 30% current HP (CrimsonPlum_LifeCostRatio).
        amountToLose += amountByTargetCurrentHPRatio * currentHp;
        amountToLose += amountByTargetMaxHPRatio * maxHp;

        if (limboByTargetMaxHPRatio > 1.192093e-07) {
            amountToLose =
                    (float)
                            Math.min(
                                    Math.max(
                                            currentHp
                                                    - Math.max(
                                                            limboByTargetMaxHPRatio * maxHp, 1.0),
                                            0.0),
                                    amountToLose);
        } else if (!action.lethal) {
            // Non-lethal (Hu Tao E): leave at least 1 HP instead of skipping the entire cost.
            amountToLose = Math.min(amountToLose, Math.max(currentHp - 1f, 0f));
        }

        if (amountToLose <= 0) return true;
        target.loseHpByAbility(amountToLose, action.enableLockHP);
        return true;
    }
}
