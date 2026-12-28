package emu.grasscutter.game.world;

import static emu.grasscutter.scripts.InazumaScripts.defs;
import static emu.grasscutter.scripts.constants.ScriptGadgetState.GearStart;

import emu.grasscutter.game.entity.EntityGadget;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.net.proto.QuickUseWidgetReqOuterClass.QuickUseWidgetReq;
import emu.grasscutter.scripts.constants.EventType;
import emu.grasscutter.scripts.data.ScriptArgs;

/** Called only after the equipped widget and its inventory count have been checked. */
public final class InazumaWidgets {
    private InazumaWidgets() {}

    public static boolean use(Player player, int item, QuickUseWidgetReq request) {
        var scene = player.getScene();
        if (scene == null || scene.getId() != 3 || scene.getHost() != player) return false;
        if (item == 220036) {
            int id = request.getCameraInfo().getTargetEntityId();
            if (!(scene.getEntityById(id) instanceof EntityGadget statue)
                    || statue.getGadgetId() != 70330092 || statue.getState() != GearStart
                    || !statue.isAlive() || statue.getPosition().computeDistance(player.getPosition()) > 15)
                return false;
            var instance = scene.getScriptManager().getGroupInstanceById(statue.getGroupId());
            if (instance == null || instance.getLuaGroup() == null || statue.getMetaGadget() == null
                    || statue.getMetaGadget().group != instance.getLuaGroup()) return false;
            var event = new ScriptArgs(statue.getGroupId(), EventType.EVENT_USE_WIDGET_TOY_FOX_CAMERA)
                    .setSourceEntityId(id);
            event.uid = player.getUid();
            scene.getScriptManager().callEvent(event);
            return true;
        }
        if (item != 220039 && item != 220040) return false;
        var targets = request.getThunderBirdFeatherInfo().getEntityIdListList();
        boolean used = false;
        for (var entity : scene.getEntities().values()) {
            if (!(entity instanceof EntityGadget statue) || !statue.isAlive()
                    || (statue.getGadgetId() != 70290160 && statue.getGadgetId() != 70290172)
                    || statue.getState() != GearStart || statue.getMetaGadget() == null
                    || (!targets.isEmpty() && !targets.contains(statue.getId()))) continue;
            var p = player.getPosition();
            var q = statue.getPosition();
            if (Math.abs(p.getY() - q.getY()) > 10 || Math.hypot(p.getX() - q.getX(), p.getZ() - q.getZ()) > 15)
                continue;
            var manager = scene.getScriptManager();
            var instance = manager.getGroupInstanceById(statue.getGroupId());
            if (instance == null || instance.getLuaGroup() == null
                    || statue.getMetaGadget().group != instance.getLuaGroup()
                    || !"TsurumiBirdFather".equals(instance.getLuaGroup().inazuma)) continue;
            var data = defs(instance.getLuaGroup());
            synchronized (instance) {
                var vars = instance.getCachedVariables();
                if (vars.getOrDefault("Finish", 0) != 0) continue;
                boolean reveal = false;
                if (data.get("hasChild").optboolean(false)) {
                    var children = data.get("child_group");
                    if (children.istable()) for (var child : children.checktable().keys()) {
                        int group = child.toint();
                        if (group <= 0 || group == instance.getGroupId()) continue;
                        manager.getGroupById(group);
                        var other = manager.getGroupInstanceById(group);
                        if (other != null) reveal |= reveal(scene, other, children.get(child).toint());
                    }
                } else {
                    int suite = data.get("hasMultiStatues").optboolean(false)
                            ? data.get("statuesMap").get(statue.getConfigId()).optint(0)
                            : data.get("selfSuiteId").optint(0);
                    reveal = reveal(scene, instance, suite);
                }
                if (data.get("notifyQuest").optboolean(false)) {
                    InazumaPuzzles.signal(scene, instance, "Notified");
                    reveal = true;
                }
                used |= reveal;
            }
        }
        return used;
    }

    private static boolean reveal(Scene scene, SceneGroupInstance instance, int index) {
        var group = instance.getLuaGroup();
        if (group == null || group.getSuiteByIndex(index) == null || index == instance.getActiveSuiteId())
            return false;
        var suite = group.getSuiteByIndex(index);
        // Do not replay an encounter when the player uses the feather again mid-fight.
        if (suite.sceneMonsters.stream().anyMatch(m -> scene.getEntityByConfigId(m.config_id, group.id) != null))
            return false;
        scene.getScriptManager().addGroupSuite(instance, suite);
        return true;
    }
}
