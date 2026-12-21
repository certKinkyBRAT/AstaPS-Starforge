package emu.grasscutter.game.dungeons.challenge;

import emu.grasscutter.data.GameData;
import emu.grasscutter.game.dungeons.challenge.trigger.KillMonsterCountTrigger;
import emu.grasscutter.game.entity.EntityAvatar;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.world.Scene;
import emu.grasscutter.net.proto.AbilityMetaModifierChangeOuterClass.AbilityMetaModifierChange;
import emu.grasscutter.net.proto.ModifierActionOuterClass.ModifierAction;
import emu.grasscutter.scripts.data.SceneGroup;
import emu.grasscutter.server.packet.send.PacketChallengeDataNotify;
import java.util.*;

/** Treasure hunts count freezes separately from kills. The displayed limit is inclusive. */
public final class FreezeLimitChallenge extends WorldChallenge {
    private final int limit;
    private final Map<Integer, Set<Integer>> frozen = new HashMap<>();
    private int freezes;

    public FreezeLimitChallenge(Scene scene, SceneGroup group, int id, int index, int kills, int limit) {
        super(scene, group, id, index, List.of(kills, limit), 0, kills, List.of(new KillMonsterCountTrigger()));
        this.limit = limit;
    }

    @Override public void start() {
        super.start();
        if (inProgress()) getScene().broadcastPacket(new PacketChallengeDataNotify(this, 2, freezes));
    }

    public void modifier(Player player, int entityId, int instance, int abilityIndex, AbilityMetaModifierChange change) {
        var entity = getScene().getEntityById(entityId);
        if (!(entity instanceof EntityAvatar avatar) || avatar.getPlayer() != player) return;
        if (change.getAction() == ModifierAction.ModifierAction_REMOVED) {
            thaw(entityId, instance);
            return;
        }
        if (change.getAction() != ModifierAction.ModifierAction_ADDED
                || avatar != player.getTeamManager().getCurrentAvatarEntity()
                || !avatar.isAlive()) return;
        var parent = change.getParentAbilityName();
        String name = parent.hasHash() ? GameData.getAbilityHashes().get(parent.getHash()) : parent.getStr();
        var data = name == null || name.isEmpty() ? null : GameData.getAbilityData(name);
        if (data == null && abilityIndex > 0 && abilityIndex <= avatar.getInstancedAbilities().size()) {
            var ability = avatar.getInstancedAbilities().get(abilityIndex - 1);
            if (ability != null) data = ability.getData();
        }
        if (data == null || data.modifiers == null) return;
        String mod = data.modifierNameAt(change.getModifierLocalId());
        if (("ElementAbility_Freeze".equals(data.abilityName)
                        && ("FreezeModifier".equals(mod) || "Freeze_Alter_Modifier".equals(mod)))
                || ("ElementAbility_Frozen".equals(data.abilityName) && "FrozenModifier".equals(mod)))
            freeze(entityId, instance);
    }

    synchronized void freeze(int avatar, int instance) {
        if (!inProgress()) return;
        var active = frozen.computeIfAbsent(avatar, ignored -> new HashSet<>());
        if (!active.add(instance) || active.size() != 1) return;
        getScene().broadcastPacket(new PacketChallengeDataNotify(this, 2, ++freezes));
        if (freezes > limit) fail();
    }

    synchronized void thaw(int avatar, int instance) {
        var active = frozen.get(avatar);
        if (active != null) active.remove(instance);
    }
}
