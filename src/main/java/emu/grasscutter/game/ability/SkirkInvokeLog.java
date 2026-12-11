/*
 * Decompiled with CFR 0.152.
 */
package emu.grasscutter.game.ability;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.game.entity.GameEntity;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.FightProperty;
import emu.grasscutter.net.proto.AbilityInvokeArgumentOuterClass;
import emu.grasscutter.net.proto.AbilityInvokeEntryHeadOuterClass;
import emu.grasscutter.net.proto.AbilityInvokeEntryOuterClass;

public final class SkirkInvokeLog {
    private SkirkInvokeLog() {}

    public static void maybeLog(
            Player player,
            AbilityInvokeEntryOuterClass.AbilityInvokeEntry abilityInvokeEntry,
            GameEntity gameEntity) {
        if (player == null || abilityInvokeEntry == null) {
            return;
        }
        if (!SkirkCunningHelper.isSkirk(gameEntity)) {
            return;
        }
        try {
            boolean bl;
            AbilityInvokeArgumentOuterClass.AbilityInvokeArgument abilityInvokeArgument =
                    abilityInvokeEntry.getArgumentType();
            String string = abilityInvokeArgument == null ? "?" : abilityInvokeArgument.name();
            int n = abilityInvokeEntry.getArgumentTypeValue();
            int n2 = 0;
            int n3 = 0;
            try {
                AbilityInvokeEntryHeadOuterClass.AbilityInvokeEntryHead abilityInvokeEntryHead =
                        abilityInvokeEntry.getHead();
                if (abilityInvokeEntryHead != null) {
                    n2 = abilityInvokeEntryHead.getLocalId();
                    n3 = abilityInvokeEntryHead.getInstancedAbilityId();
                }
            } catch (Throwable throwable) {
                // empty catch block
            }
            if ((n2 == 98923 || n2 == 131691) && "AbilityInvokeArgument_NONE".equals(string)) {
                Grasscutter.getLogger().info(
                        "Skirk: client Burst marker localId={} ability={} entity={}",
                        n2, n3, gameEntity.getId());
            }
            boolean bl2 =
                    bl =
                            n2 == 0
                                    || n2 == 100899
                                    || string.contains("MODIFIER_DURABILITY")
                                    || string.contains("SPECIAL_ENERGY")
                                    || string.contains("GLOBAL_FLOAT");
            if (!bl) {
                Grasscutter.getLogger()
                        .debug(
                                "SkirkInvoke: arg={} typeValue={} localId={} instAbility={} entity={} uid={} curSE={}",
                                string,
                                n,
                                n2,
                                n3,
                                gameEntity.getId(),
                                player.getUid(),
                                Float.valueOf(
                                        gameEntity.getFightProperty(
                                                FightProperty.FIGHT_PROP_CUR_SPECIAL_ENERGY)));
            }
        } catch (Throwable throwable) {
            Grasscutter.getLogger().warn("SkirkInvoke log failed", throwable);
        }
    }
}
