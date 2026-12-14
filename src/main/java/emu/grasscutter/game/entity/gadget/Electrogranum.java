package emu.grasscutter.game.entity.gadget;

import emu.grasscutter.config.Configuration;
import emu.grasscutter.game.entity.EntityGadget;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.net.proto.GadgetInteractReqOuterClass.GadgetInteractReq;
import emu.grasscutter.net.proto.InteractTypeOuterClass.InteractType;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.net.proto.SceneGadgetInfoOuterClass.SceneGadgetInfo;
import emu.grasscutter.scripts.constants.EventType;
import emu.grasscutter.scripts.constants.ScriptGadgetState;
import emu.grasscutter.scripts.data.ScriptArgs;
import emu.grasscutter.server.packet.send.PacketGadgetInteractRsp;

/** Thunder Sakura Boughs in the six overworld areas of Inazuma. Lua owns their puzzle states. */
public final class Electrogranum extends GadgetContent implements CreditsOwnInteraction {
    public static final String SPHERE_TAG = "_IS_ELECTRIC_CORE";
    private static final int INTERACTION = 35;
    private static final int CHAIN = 100002;
    private static final int RECHARGE_MS = 10000;

    public Electrogranum(EntityGadget gadget) {
        super(gadget);
    }

    public static boolean matches(EntityGadget gadget) {
        return (gadget.getGadgetId() == 70330064 || gadget.getGadgetId() == 70330137)
                && inInazuma(gadget)
                && gadget.getMetaGadget().interact_id == INTERACTION;
    }

    public static boolean isSphere(EntityGadget gadget) {
        return (gadget.getGadgetId() == 70900380 || gadget.getGadgetId() == 70290154)
                && inInazuma(gadget);
    }

    public static boolean isChargedSphere(EntityGadget gadget) {
        return isSphere(gadget) && gadget.isAlive() && gadget.getState() == ScriptGadgetState.Default
                && gadget.getGlobalAbilityValues().getOrDefault(SPHERE_TAG, 1f) == 1f;
    }

    private static boolean inInazuma(EntityGadget gadget) {
        var meta = gadget.getMetaGadget();
        if (meta == null || gadget.getScene().getId() != 3
                || gadget.getGroupId() <= 0 || gadget.getConfigId() <= 0) return false;
        return switch (meta.area_id) {
            case 11, 12, 13, 14, 17, 18 -> true;
            default -> false;
        };
    }

    public static boolean isCarrying(Player player) {
        return player.getBuffManager().hasBuff(53);
    }

    /**
     * The five Tsurumi bough groups use the otherwise empty TsurumiBirdFather script.
     * Mirror the Pinion's host-only CircleR15H10 check and reveal just their authored suite.
     * The widget handler has already verified ownership.
     */
    public static void onPinionUse(Player player) {
        var scene = player.getScene();
        if (scene == null || scene.getId() != 3 || scene.getHost() != player) return;
        var manager = scene.getScriptManager();
        var pos = player.getPosition();
        for (var entity : scene.getEntities().values()) {
            if (!(entity instanceof EntityGadget statue) || statue.getGadgetId() != 70290160
                    || !statue.isAlive() || statue.getState() != ScriptGadgetState.GearStart) continue;
            int groupId = statue.getGroupId();
            if (groupId != 133223409 && groupId != 133223417 && groupId != 133225063
                    && groupId != 133225113 && groupId != 133225138) continue;
            var point = statue.getPosition();
            if (Math.abs(pos.getY() - point.getY()) > 10
                    || Math.hypot(pos.getX() - point.getX(), pos.getZ() - point.getZ()) > 15) continue;
            var instance = manager.getGroupInstanceById(groupId);
            if (instance == null || instance.getLuaGroup() == null) continue;
            var suite = instance.getLuaGroup().getSuiteByIndex(2);
            if (suite == null || suite.sceneGadgets == null) continue;
            var bough = suite.sceneGadgets.stream().filter(g -> g.gadget_id == 70330137
                    && g.interact_id == INTERACTION && g.area_id == 18).findFirst().orElse(null);
            if (bough == null || scene.getEntityByConfigId(bough.config_id, groupId) != null) continue;
            manager.addGroupSuite(instance, suite);
            // Only this group declares notifyQuest. Let its own triggers run the encounter.
            var variables = manager.getVariables(groupId);
            if (groupId == 133225138 && scene.getEntityByConfigId(bough.config_id, groupId) != null
                    && variables.getOrDefault("Notified", 0) == 0) {
                variables.put("Notified", 1);
                manager.callEvent(new ScriptArgs(groupId, EventType.EVENT_VARIABLE_CHANGE, 1, 0)
                        .setEventSource("Notified"));
            }
        }
    }

    @Override
    public void onBuildProto(SceneGadgetInfo.Builder info) {
        info.setInteractId(INTERACTION);
    }

    @Override
    public boolean onInteract(Player player, GadgetInteractReq request) {
        var gadget = getGadget();
        boolean accepted;
        synchronized (gadget) {
            accepted = activate(player, gadget);
        }
        player.sendPacket(new PacketGadgetInteractRsp(gadget, InteractType.InteractType_INTERACT_CONSUM,
                request.getOpType(), accepted ? 0 : Retcode.RET_SVR_ERROR_VALUE));
        if (accepted) player.onGadgetInteracted(gadget.getGadgetId());
        return false; // The bough stays in the scene.
    }

    private boolean activate(Player player, EntityGadget gadget) {
        var scene = gadget.getScene();
        if (player.getScene() != scene || scene.getEntityById(gadget.getId()) != gadget
                || gadget.getState() != ScriptGadgetState.Default || !gadget.isInteractEnabled()
                || player.getPosition().computeDistance(gadget.getPosition()) > 6) return false;

        // GadgetChain 100002 maps Sacred Sakura levels 1..15 to team buffs 500301..500315.
        int level = OfferingHelper.getGadgetChainLevels(player).getOrDefault(CHAIN, 1);
        if (!player.getBuffManager().addBuff(500300 + Math.clamp(level, 1, 15))) return false;

        // The gear state controls the prompt. Preserve any independent script interaction lock.
        gadget.updateState(ScriptGadgetState.GearStart);
        int ticks = Math.ceilDiv(RECHARGE_MS, Math.max(1, Configuration.GAME_INFO.tickRateMs));
        scene.getScheduler().scheduleDelayedTask(() -> {
            synchronized (gadget) {
                if (scene.getEntityById(gadget.getId()) != gadget
                        || gadget.getState() != ScriptGadgetState.GearStart) return;
                gadget.updateState(ScriptGadgetState.Default);
            }
        }, ticks);
        return true;
    }
}
