package emu.grasscutter.game.world;

import emu.grasscutter.game.entity.EntityClientGadget;
import emu.grasscutter.game.entity.EntityGadget;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.ElementType;
import emu.grasscutter.game.props.FightProperty;
import emu.grasscutter.game.props.LifeState;
import emu.grasscutter.net.proto.EvtCreateGadgetNotifyOuterClass.EvtCreateGadgetNotify;
import emu.grasscutter.server.packet.send.PacketEntityFightPropUpdateNotify;
import emu.grasscutter.server.packet.send.PacketLifeStateChangeNotify;
import java.util.ArrayList;

/** The gallery's local bullets have no server HP or movement updates by default. */
public final class WanderingTideProjectile extends EntityClientGadget {
    private static final int SHOT = 73193011, CUBE = 42917025, TRACKING = 42917026;
    private final int born;
    private final double x, z, vx, vz;
    private int checked;

    public static EntityClientGadget create(Scene scene, Player player, EvtCreateGadgetNotify notify) {
        if (WanderingTide.inSpace(scene) && player.getScene() == scene) {
            var source = scene.getEntityById(notify.getOwnerEntityId());
            int id = notify.getConfigId();
            boolean friendly = id == SHOT && notify.getCampId() == 1001
                    && source instanceof EntityClientGadget aim && aim.getGadgetId() == 73193036
                    && aim.getOwner() == player;
            boolean hostile = (id == CUBE || id == TRACKING) && notify.getCampId() == 4001
                    && source instanceof EntityGadget wall
                    && (wall.getGadgetId() == 73193007 || wall.getGadgetId() == 73193031)
                    && wall.getOwner() == scene.getEntityByConfigId(1001, 220412001);
            var pos = new Position(notify.getInitPos());
            if ((friendly || hostile) && WanderingTideSpace.onField(pos)
                    && Math.abs(pos.getY() - 207.078f) < 1 && Float.isFinite(notify.getInitEulerAngles().getY()))
                return new WanderingTideProjectile(scene, player, notify);
        }
        return new EntityClientGadget(scene, player, notify);
    }

    private WanderingTideProjectile(Scene scene, Player player, EvtCreateGadgetNotify notify) {
        super(scene, player, notify);
        born = checked = scene.getSceneTime();
        x = getPosition().getX();
        z = getPosition().getZ();
        double yaw = Math.toRadians(getRotation().getY());
        double speed = getGadgetId() == SHOT ? 40 : 5;
        vx = speed * Math.sin(yaw);
        vz = speed * Math.cos(yaw);
        float hp = getGadgetId() == TRACKING ? 500 : 10;
        setFightProperty(FightProperty.FIGHT_PROP_MAX_HP, hp);
        setFightProperty(FightProperty.FIGHT_PROP_CUR_HP, hp);
        setFightProperty(FightProperty.FIGHT_PROP_CUR_ATTACK, getGadgetId() == SHOT ? 100 : 10);
    }

    @Override
    public void damage(float amount, int killerId, ElementType element) {
        if (getGadgetId() == SHOT || !WanderingTide.inSpace(getScene())) return;
        if (getScene().getEntityById(killerId) instanceof WanderingTideProjectile shot
                && shot.getGadgetId() == SHOT) hit(shot);
    }

    private void hit(WanderingTideProjectile shot) {
        var scene = getScene();
        synchronized (scene) {
            if (scene.getEntityById(getId()) != this || scene.getEntityById(shot.getId()) != shot) return;
            var current = FightProperty.FIGHT_PROP_CUR_HP;
            float hp = Math.max(0, getFightProperty(current) - shot.getFightProperty(FightProperty.FIGHT_PROP_CUR_ATTACK));
            setFightProperty(current, hp);
            scene.broadcastPacket(new PacketEntityFightPropUpdateNotify(this, current));
            if (hp == 0) {
                scene.broadcastPacket(new PacketLifeStateChangeNotify(shot, this, LifeState.LIFE_DEAD));
                scene.onPlayerDestroyGadget(getId());
            }
            scene.onPlayerDestroyGadget(shot.getId());
        }
    }

    // Sweep relative motion between ticks: a shot travels 8 metres in one
    // 200 ms tick. Only straight cubes can be predicted from their birth pose.
    static void resolve(Scene scene, int now) {
        var cubes = new ArrayList<WanderingTideProjectile>();
        var shots = new ArrayList<WanderingTideProjectile>();
        for (var entity : scene.getEntities().values()) {
            if (!(entity instanceof WanderingTideProjectile p)) continue;
            if (p.getGadgetId() == CUBE && now - p.born <= 10000) cubes.add(p);
            if (p.getGadgetId() == SHOT && now > p.checked && now - p.born <= 1200) shots.add(p);
        }
        for (var shot : shots) {
            WanderingTideProjectile nearest = null;
            double first = Double.POSITIVE_INFINITY;
            for (var cube : cubes) {
                if (scene.getEntityById(cube.getId()) != cube) continue;
                int from = Math.max(shot.checked, cube.born);
                if (from > now) continue;
                double a = (from - shot.born) / 1000d, b = (from - cube.born) / 1000d;
                double dx = shot.x + a * shot.vx - cube.x - b * cube.vx;
                double dz = shot.z + a * shot.vz - cube.z - b * cube.vz;
                double ux = shot.vx - cube.vx, uz = shot.vz - cube.vz;
                double t = Math.clamp(-(dx * ux + dz * uz) / (ux * ux + uz * uz), 0d, (now - from) / 1000d);
                if (a + t < first && Math.hypot(dx + ux * t, dz + uz * t) <= .65) {
                    first = a + t;
                    nearest = cube;
                }
            }
            shot.checked = now;
            if (nearest != null) nearest.hit(shot);
        }
    }
}
