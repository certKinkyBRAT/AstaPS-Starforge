package emu.grasscutter.game.world;

import static emu.grasscutter.scripts.constants.ScriptGadgetState.*;

import emu.grasscutter.data.GameData;
import emu.grasscutter.game.entity.EntityGadget;
import emu.grasscutter.game.entity.gadget.GadgetWorktop;
import emu.grasscutter.game.entity.gadget.platform.ConfigRoute;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.ElementType;
import emu.grasscutter.server.packet.send.PacketWorktopOptionNotify;
import java.util.*;

/** Local controllers for the three scene 3 desert doors missing group scripts. */
public final class DesertDomainPuzzles {
    static final int CITY = 727, FANE = 729, SEA = 807;
    static final int TORCH_GROUP = 133314305;
    static final int CITY_GROUP = 910030727, FANE_GROUP = 910030729, SEA_GROUP = 910030807;
    private static final int[] ROUTES = {331400187, 331400195};
    private static final int[] POINTS = {CITY, FANE, SEA};
    private static final int SWITCH = 727001;
    private final Map<Integer, EntityGadget> spawned = new HashMap<>();

    static boolean supports(int point) {
        return point == CITY || point == FANE || point == SEA;
    }

    private static boolean near(Scene scene, Position pos, double distance) {
        for (var player : scene.getPlayers())
            if (player.getPosition().computeDistance(pos) <= distance) return true;
        return false;
    }

    static ElementType element(EntityGadget gadget) {
        int id = gadget.getConfigId();
        if (gadget.getGroupId() == TORCH_GROUP && gadget.getGadgetId() == 70330394
                && id >= 305001 && id <= 305004) return ElementType.Fire;
        if (gadget.getGroupId() == SEA_GROUP && gadget.getGadgetId() == 70900050
                && id >= 807001 && id <= 807004) return ElementType.Grass;
        return null;
    }

    private static boolean solved(Scene scene, int point) {
        var host = scene.getHost();
        return host.getSolvedDomainPuzzles().contains(point)
                || host.getRewardedDungeonEntries(3).contains(point);
    }

    private static boolean enabled(Scene scene, int point) {
        var host = scene.getHost();
        return !host.isScenePointForceLocked(3, point) && !host.isScenePointHidden(3, point);
    }

    void tick(Scene scene) {
        if (scene.getId() != 3 || scene.getPlayers().isEmpty()) return;
        synchronized (scene) {
            for (int point : POINTS) {
                var entry = GameData.getScenePointEntryById(3, point);
                if (entry == null || !entry.getPointData().isGroupLimit()) continue;
                var pos = entry.getPointData().getTranPos();
                if (pos == null) continue;
                if (!near(scene, pos, point == FANE ? 155 : 95) || !enabled(scene, point)) {
                    if (!spawned.isEmpty()) remove(scene, point);
                    continue;
                }
                if (solved(scene, point)) {
                    remove(scene, point);
                    continue;
                }
                switch (point) {
                    case CITY -> city(scene, pos);
                    case FANE -> guides(scene);
                    case SEA -> monuments(scene, pos);
                }
            }
        }
    }

    private void remove(Scene scene, int point) {
        for (var it = spawned.entrySet().iterator(); it.hasNext();) {
            var entry = it.next();
            if (entry.getKey() / 1000 != point) continue;
            var obj = entry.getValue();
            it.remove();
            if (scene.getEntities().get(obj.getId()) != obj) continue;
            if (obj.getRouteConfig() != null) obj.stopPlatform();
            scene.removeEntity(obj);
        }
    }

    private EntityGadget ensure(Scene scene, int group, int config, int id, Position pos, int state,
                                int route) {
        var obj = spawned.get(config);
        if (obj != null && scene.getEntities().get(obj.getId()) == obj) return obj;
        if (!GameData.getGadgetDataMap().containsKey(id)) return null;
        obj = new EntityGadget(scene, id, pos.clone());
        obj.setGroupId(group);
        obj.setConfigId(config);
        obj.setState(state);
        if (route != 0) obj.setRouteConfig(new ConfigRoute(new Position(), false, false, route));
        obj.buildContent();

        spawned.put(config, obj);
        scene.addEntity(obj);
        return obj;
    }

    private void city(Scene scene, Position door) {
        int mask = scene.getHost().getCityTorchMask();
        // Keep the original four desert torches and restore their state after a group reload.
        for (int i = 0; i < 4; i++) {
            if ((mask & (1 << i)) != 0
                    && scene.getEntityByConfigId(305001 + i, TORCH_GROUP) instanceof EntityGadget torch
                    && element(torch) == ElementType.Fire && torch.getState() != GearStart)
                torch.updateState(GearStart);
        }
        var pos = new Position(door.getX() + 2.6f, door.getY(), door.getZ() + 1.2f);
        var obj = ensure(scene, CITY_GROUP, SWITCH, 70350081, pos, GearStop, 0);
        if (obj != null && mask == 15 && obj.getContent() instanceof GadgetWorktop top
                && !top.getWorktopOptions().contains(7)) {
            obj.setInteractEnabled(true);
            obj.updateState(Default);
            top.addWorktopOptions(new int[] {7});
            scene.broadcastPacket(new PacketWorktopOptionNotify(obj));
        }
    }

    public boolean useSwitch(Player player, EntityGadget obj, int option) {
        if (obj.getGroupId() != CITY_GROUP || obj.getConfigId() != SWITCH || option != 7) return false;
        var scene = obj.getScene();
        synchronized (scene) {
            if (scene.getId() != 3 || player.getScene() != scene || spawned.get(SWITCH) != obj
                    || scene.getHost().getCityTorchMask() != 15 || solved(scene, CITY)
                    || !enabled(scene, CITY) || player.getPosition().computeDistance(obj.getPosition()) > 8)
                return false;
            obj.updateState(GearStart);
            PuzzleDomains.release(scene, CITY);
            return true;
        }
    }

    // Both platform routes already contain their positions, speeds and intermediate stops.
    // A guide is credited only when it has traversed its route to the last point.
    private void guides(Scene scene) {
        var host = scene.getHost();
        for (int i = 0; i < ROUTES.length; i++) {
            var route = scene.getSceneRouteById(ROUTES[i]);
            if (route == null || route.getPoints() == null || route.getPoints().length < 2) continue;
            var path = route.getPoints();
            int last = path.length - 1, bit = 1 << i;
            boolean arrived = (host.getPanjvaheSeelieMask() & bit) != 0;
            var lamp = ensure(scene, FANE_GROUP, 729011 + i, 70710006,
                    path[last].getPos(), arrived ? GearAction1 : Default, 0);
            if (arrived) continue;
            var guide = ensure(scene, FANE_GROUP, 729001 + i, 70710010, path[0].getPos(), Default, ROUTES[i]);
            if (guide == null || !(guide.getRouteConfig() instanceof ConfigRoute run) || run.isStarted())
                continue;
            if (run.getStartIndex() == last && guide.getPosition().computeDistance(path[last].getPos()) < 1) {
                host.setPanjvaheSeelieMask(host.getPanjvaheSeelieMask() | bit);
                if (lamp != null) lamp.updateState(GearAction1);
                spawned.remove(guide.getConfigId());
                scene.removeEntity(guide);
                if (host.getPanjvaheSeelieMask() == 3) PuzzleDomains.release(scene, FANE);
                else host.save();
            } else if (near(scene, guide.getPosition(), 6)) guide.startPlatform();
        }
    }

    private void monuments(Scene scene, Position door) {
        // No authored coordinates survive. Line up the four monuments left to right
        // as viewed facing the doorway, perpendicular to its approach.
        for (int i = 0; i < 4; i++) {
            float offset = (i - 1.5f) * 4;
            var pos = new Position(door.getX() - .8f * offset, door.getY(), door.getZ() + .6f * offset);
            ensure(scene, SEA_GROUP, 807001 + i, 70900050, pos,
                    i < scene.getHost().getSomalataMonuments() ? GearStart : Default, 0);
        }
    }

    void activate(EntityGadget obj) {
        var scene = obj.getScene();
        if (scene.getId() != 3) return;
        synchronized (scene) {
            if (scene.getEntities().get(obj.getId()) != obj || obj.getState() == GearStop) return;
            var host = scene.getHost();
            if (element(obj) == ElementType.Fire && enabled(scene, CITY) && !solved(scene, CITY)) {
                int bit = 1 << (obj.getConfigId() - 305001);
                if ((host.getCityTorchMask() & bit) != 0) return;
                host.setCityTorchMask(host.getCityTorchMask() | bit);
                obj.updateState(GearStart);
                host.save();
            } else if (element(obj) == ElementType.Grass && enabled(scene, SEA) && !solved(scene, SEA)
                    && spawned.get(obj.getConfigId()) == obj && obj.getState() == Default) {
                int index = obj.getConfigId() - 807001;
                if (index != host.getSomalataMonuments()) {
                    host.setSomalataMonuments(0);
                    for (int i = 0; i < 4; i++) {
                        var monument = spawned.get(807001 + i);
                        if (monument != null) monument.updateState(Default);
                    }
                } else {
                    host.setSomalataMonuments(index + 1);
                    obj.updateState(GearStart);
                }
                if (host.getSomalataMonuments() == 4) PuzzleDomains.release(scene, SEA);
                else host.save();
            }
        }
    }
}
