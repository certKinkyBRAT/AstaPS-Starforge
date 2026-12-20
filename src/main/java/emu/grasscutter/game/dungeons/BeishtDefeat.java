package emu.grasscutter.game.dungeons;

import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.props.FightProperty;

/** Mirror Eldritch_AllDie if the client reports the last head but omits the deaths. */
public final class BeishtDefeat {
    private BeishtDefeat() {}

    public static boolean check(EntityMonster center) {
        var scene = center.getScene();
        if (center.getConfigId() != 1001 || scene.getId() != 20120
                || center.getGroupId() != 220120001 || center.getEntityTypeId() != 26080101
                || center.getGlobalAbilityValues().getOrDefault("_MONSTER_Eldritch_LowHP_Count", 0f) != 3f
                || scene.getEntityById(center.getId()) != center) return false;
        var run = scene.getDungeonManager();
        if (run == null || run.getDungeonData().getId() != 1126 || run.isEnded()) return false;
        // The scene's shared count alone cannot award a clear. The native LowHP
        // modifier activates at 2% while Limbo holds each head above zero.
        var heads = new EntityMonster[3];
        for (int i = 0; i < heads.length; i++) {
            var entity = scene.getEntityByConfigId(1001 + i, 220120001);
            if (!(entity instanceof EntityMonster head) || head.getEntityTypeId() != 26080101)
                return false;
            float hp = head.getFightProperty(FightProperty.FIGHT_PROP_CUR_HP);
            float max = head.getFightProperty(FightProperty.FIGHT_PROP_MAX_HP);
            if (!(hp > 0 && Float.isFinite(max) && max > 0 && hp <= max * .02f)) return false;
            heads[i] = head;
        }
        for (var head : heads) {
            if (scene.getEntityById(head.getId()) == head) scene.killEntity(head);
        }
        return true;
    }
}
