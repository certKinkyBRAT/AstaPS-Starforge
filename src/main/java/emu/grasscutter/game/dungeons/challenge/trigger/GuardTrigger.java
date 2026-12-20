package emu.grasscutter.game.dungeons.challenge.trigger;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.game.dungeons.challenge.TurningPointDefense;
import emu.grasscutter.game.dungeons.challenge.WorldChallenge;
import emu.grasscutter.game.entity.EntityGadget;
import emu.grasscutter.game.props.FightProperty;
import emu.grasscutter.server.packet.send.PacketChallengeDataNotify;
import emu.grasscutter.server.packet.send.PacketEntityFightPropUpdateNotify;

public class GuardTrigger extends ChallengeTrigger {
    private final int entityToProtectCFGId;
    private int lastSendPercent = 100;

    public GuardTrigger(int entityToProtectCFGId) {
        this.entityToProtectCFGId = entityToProtectCFGId;
    }

    private static int hpSlot(WorldChallenge challenge) {
        // The three Turning Point sub-progress templates each display #1#%.
        return TurningPointDefense.isBallistaChallenge(challenge) ? 1 : 2;
    }

    @Override
    public void onBegin(WorldChallenge challenge) {
        var scene = challenge.getScene();
        var group = challenge.getGroup();
        var guard = scene.getEntityByConfigId(entityToProtectCFGId, group.id);
        var dungeon = scene.getDungeonManager();
        if (dungeon != null && dungeon.isTowerDungeon()) {
            // Some suites start their monsters without adding the authored objective.
            if (guard == null && group.gadgets != null) {
                var config = group.gadgets.get(entityToProtectCFGId);
                if (config != null) {
                    guard = scene.getScriptManager().createGadget(group.id, group.block_id, config);
                    if (guard != null) scene.addEntity(guard);
                }
            }
            if (!(guard instanceof EntityGadget)
                    || !(guard.getFightProperty(FightProperty.FIGHT_PROP_MAX_HP) > 0)) {
                Grasscutter.getLogger().warn("Missing tower guard group={} config={}",
                        group.id, entityToProtectCFGId);
                challenge.fail();
                return;
            }
            // A gadget spawned before the dungeon manager was attached may still have infinite
            // HP. Never refill a damaged monolith when the second team takes over.
            if (guard.getFightProperty(FightProperty.FIGHT_PROP_CUR_HP) == Float.POSITIVE_INFINITY) {
                guard.setFightProperty(FightProperty.FIGHT_PROP_CUR_HP,
                        guard.getFightProperty(FightProperty.FIGHT_PROP_MAX_HP));
                scene.broadcastPacket(new PacketEntityFightPropUpdateNotify(
                        guard, FightProperty.FIGHT_PROP_CUR_HP));
            }
        }
        challenge.setGuardEntity(guard);
        lastSendPercent = challenge.getGuardEntityHpPercent();
        challenge
                .getScene()
                .broadcastPacket(new PacketChallengeDataNotify(challenge, hpSlot(challenge), lastSendPercent));
    }

    @Override
    public void onGadgetDamage(WorldChallenge challenge, EntityGadget gadget) {
        if (gadget.getConfigId() != entityToProtectCFGId) {
            return;
        }
        var percent = challenge.getGuardEntityHpPercent();

        if (percent != lastSendPercent) {
            challenge
                    .getScene()
                    .broadcastPacket(new PacketChallengeDataNotify(challenge, hpSlot(challenge), percent));
            lastSendPercent = percent;
        }

        if (percent <= 0) {
            challenge.fail();
        }
    }
}
