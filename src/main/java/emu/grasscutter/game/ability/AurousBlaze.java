package emu.grasscutter.game.ability;

import static emu.grasscutter.game.props.FightProperty.FIGHT_PROP_BASE_DEFENSE;
import static emu.grasscutter.game.props.FightProperty.FIGHT_PROP_CUR_DEFENSE;
import static emu.grasscutter.game.props.FightProperty.FIGHT_PROP_DEFENSE_PERCENT;

import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.MonsterType;
import emu.grasscutter.net.proto.AbilityInvokeEntryOuterClass.AbilityInvokeEntry;
import emu.grasscutter.net.proto.AbilityMetaModifierChangeOuterClass.AbilityMetaModifierChange;
import emu.grasscutter.net.proto.ForwardTypeOuterClass.ForwardType;
import emu.grasscutter.net.proto.ModifierActionOuterClass.ModifierAction;
import emu.grasscutter.server.packet.send.PacketAbilityInvocationsNotify;
import emu.grasscutter.server.packet.send.PacketEntityFightPropUpdateNotify;
import java.util.List;

/** One instance per player's AbilityManager. Transfers keep the original Burst deadline. */
public final class AurousBlaze {
    static final String TAG = "UNIQUE_Avatar_Yoimiya_ElementalBurst_Tag";
    private static final float RADIUS = 6f;
    private static final float DEF_REDUCTION = 0.45f;
    // Client modifier IDs are limited to 2000. Handles are scoped to the target entity.
    private static final int MIRROR_ID = 2049;
    private int deadline;
    private int sceneId;
    private boolean fresh = true;

    synchronized void onCast() {
        fresh = true;
    }

    void onTag(Player player, EntityMonster first, AbilityInvokeEntry entry,
               AbilityMetaModifierChange change) {
        var caster = player.getTeamManager().getActiveTeam().stream()
                .filter(member -> member.getAvatar().getAvatarId() == YoimiyaConstellations.AVATAR_ID)
                .findFirst().orElse(null);
        if (caster == null) return;
        var scene = first.getScene();
        int now = scene.getSceneTime();
        int duration = Math.round(YoimiyaConstellations.burstDuration(caster.getAvatar()) * 1000);
        spread(first, entry, change, now, duration);
    }

    synchronized void spread(EntityMonster first, AbilityInvokeEntry entry,
                             AbilityMetaModifierChange change, int now, int duration) {
        var scene = first.getScene();
        boolean initial = fresh || sceneId != scene.getId() || now - deadline >= 0;
        if (initial) {
            fresh = false;
            sceneId = scene.getId();
            deadline = now + duration;
        }
        // The client already owns the primary mark. Replay its actual parent, local
        // modifier index and caster on secondary enemies so they use the same proc.
        apply(first, new Mark(deadline, entry.getHead().getInstancedModifierId(), null));
        if (!initial) return;
        for (var entity : scene.getEntities().values()) {
            if (!(entity instanceof EntityMonster other) || other == first || !other.isAlive()
                    || first.getPosition().computeDistance(other.getPosition()) > RADIUS) continue;
            var type = other.getMonsterData().getType();
            if (type != MonsterType.MONSTER_ORDINARY && type != MonsterType.MONSTER_BOSS
                    && type != MonsterType.MONSTER_LITTLE_MONSTER) continue;

            var head = entry.getHead().toBuilder().setInstancedModifierId(MIRROR_ID);
            if (head.getTargetId() == first.getId()) head.setTargetId(other.getId());
            var meta = change.toBuilder();
            if (meta.getApplyEntityId() == first.getId()) meta.setApplyEntityId(other.getId());
            var add = entry.toBuilder().setEntityId(other.getId()).setHead(head)
                    .setForwardType(ForwardType.ForwardType_FORWARD_TO_ALL)
                    .setAbilityData(meta.build().toByteString()).build();
            var remove = add.toBuilder().setAbilityData(meta
                    .setAction(ModifierAction.ModifierAction_REMOVED).build().toByteString()).build();
            apply(other, new Mark(deadline, MIRROR_ID, remove));
            scene.broadcastPacket(new PacketAbilityInvocationsNotify(add));
        }
    }

    private static void apply(EntityMonster target, Mark mark) {
        synchronized (target) {
            var previous = target.getAurousBlaze();
            if (previous != null) previous.clear(target);
            target.setAurousBlaze(mark);
            mark.reduceDefense(target);
            sync(target);
        }
    }

    private static void sync(EntityMonster target) {
        target.getScene().broadcastPacket(new PacketEntityFightPropUpdateNotify(
                target, List.of(FIGHT_PROP_DEFENSE_PERCENT, FIGHT_PROP_CUR_DEFENSE)));
    }

    public static final class Mark {
        private final int end;
        private final int handle;
        private final AbilityInvokeEntry removal;
        private float delta;

        Mark(int end, int handle, AbilityInvokeEntry removal) {
            this.end = end;
            this.handle = handle;
            this.removal = removal;
        }

        public void reduceDefense(EntityMonster target) {
            // Same additive DEF% formula as EntityMonster.recalcStats. Undo only our share.
            delta = target.getFightProperty(FIGHT_PROP_BASE_DEFENSE) * DEF_REDUCTION;
            target.addFightProperty(FIGHT_PROP_DEFENSE_PERCENT, -DEF_REDUCTION);
            target.addFightProperty(FIGHT_PROP_CUR_DEFENSE, -delta);
        }

        private void clear(EntityMonster target) {
            target.addFightProperty(FIGHT_PROP_DEFENSE_PERCENT, DEF_REDUCTION);
            target.addFightProperty(FIGHT_PROP_CUR_DEFENSE, delta);
            target.setAurousBlaze(null);
            if (removal != null) {
                target.getScene().broadcastPacket(new PacketAbilityInvocationsNotify(removal));
            }
        }

        public void tick(EntityMonster target, int now) {
            if (now - end >= 0) remove(target, handle);
        }

        void remove(EntityMonster target, int id) {
            synchronized (target) {
                if (target.getAurousBlaze() != this || id != handle) return;
                clear(target);
                sync(target);
            }
        }
    }
}
