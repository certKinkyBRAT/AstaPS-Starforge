package emu.grasscutter.game.world;

import emu.grasscutter.game.entity.EntityClientGadget;
import emu.grasscutter.game.entity.EntityBaseGadget;
import emu.grasscutter.game.entity.EntityGadget;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.ElementType;
import emu.grasscutter.game.props.FightProperty;
import emu.grasscutter.game.props.LifeState;
import emu.grasscutter.net.proto.VisionTypeOuterClass.VisionType;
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
                    && (wall.getGadgetId() == 73193007 || wall.getGadgetId() == 73193031
                            || wall.getGadgetId() == 42917030)
                    && wall.getOwner() == scene.getEntityByConfigId(1001, 220412001);
            var pos = new Position(notify.getInitPos());
            if ((friendly || hostile) && WanderingTideSpace.onField(pos)
                    && Math.abs(pos.getY() - 207.078f) < 1 && Float.isFinite(notify.getInitEulerAngles().getY()))
                return new WanderingTideProjectile(scene, player, notify);
        }
        return new EntityClientGadget(scene, player, notify);
    }

    boolean touches(Position before, Position after, int previous, int now) {
        if (getGadgetId() != CUBE || now < born || now - born > 10000 || now <= previous) return false;
        int from = Math.max(born, previous);
        double duration = (now - from) / 1000d;
        double fraction = (double) (now - from) / (now - previous);
        double dx = after.getX() - x - vx * (now - born) / 1000d;
        double dz = after.getZ() - z - vz * (now - born) / 1000d;
        double ux = (before.getX() - after.getX()) * fraction + vx * duration;
        double uz = (before.getZ() - after.getZ()) * fraction + vz * duration;
        double length2 = ux * ux + uz * uz;
        double t = length2 == 0 ? 0 : Math.clamp(-(dx * ux + dz * uz) / length2, 0d, 1d);
        return Math.hypot(dx + ux * t, dz + uz * t) <= .65;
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
                && shot.getGadgetId() == SHOT) shot.hitTarget(this);
    }

    void hitTarget(EntityBaseGadget target) {
        if (getGadgetId() != SHOT) return;
        var scene = getScene();
        synchronized (scene) {
            if (scene.getEntities().get(getId()) != this || scene.getEntities().get(target.getId()) != target) return;
            var current = FightProperty.FIGHT_PROP_CUR_HP;
            float hp = Math.max(0, target.getFightProperty(current) - getFightProperty(FightProperty.FIGHT_PROP_CUR_ATTACK));
            target.setFightProperty(current, hp);
            scene.broadcastPacket(new PacketEntityFightPropUpdateNotify(target, current));
            if (hp == 0) {
                scene.broadcastPacket(new PacketLifeStateChangeNotify(this, target, LifeState.LIFE_DEAD));
                if (target instanceof WanderingTideSpace.LaserCube)
                    scene.removeEntity(target, VisionType.VisionType_VISION_DIE);
                else scene.onPlayerDestroyGadget(target.getId());
            }
            scene.onPlayerDestroyGadget(getId());
        }
    }

    // Sweep relative motion between ticks: a shot travels 8 metres in one
    // 200 ms tick. Only straight cubes can be predicted from their birth pose.
    static void resolve(Scene scene, int now) {
        var cubes = new ArrayList<WanderingTideProjectile>();
        var lasers = new ArrayList<WanderingTideSpace.LaserCube>();
        var shots = new ArrayList<WanderingTideProjectile>();
        for (var entity : scene.getEntities().values()) {
            if (entity instanceof WanderingTideSpace.LaserCube laser) lasers.add(laser);
            if (!(entity instanceof WanderingTideProjectile p)) continue;
            if (p.getGadgetId() == CUBE && now - p.born <= 10000) cubes.add(p);
            if (p.getGadgetId() == SHOT && now > p.checked && now - p.born <= 1200) shots.add(p);
        }
        for (var shot : shots) {
            EntityBaseGadget nearest = null;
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
            for (var laser : lasers) {
                if (scene.getEntities().get(laser.getId()) != laser || laser.born > now) continue;
                double dx = laser.getPosition().getX() - shot.x, dz = laser.getPosition().getZ() - shot.z;
                double t = Math.clamp((dx * shot.vx + dz * shot.vz) / (shot.vx * shot.vx + shot.vz * shot.vz),
                        (Math.max(shot.checked, laser.born) - shot.born) / 1000d, (now - shot.born) / 1000d);
                if (t < first && Math.hypot(dx - shot.vx * t, dz - shot.vz * t) <= .9) {
                    first = t;
                    nearest = laser;
                }
            }
            shot.checked = now;
            if (nearest != null) shot.hitTarget(nearest);
        }
    }
}
