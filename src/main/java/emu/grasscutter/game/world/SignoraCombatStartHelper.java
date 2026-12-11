package emu.grasscutter.game.world;

import emu.grasscutter.game.entity.EntityGadget;
import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.entity.GameEntity;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.PlayerProperty;

/** Encounter rules shared by the two Narukami Island: Tenshukaku arenas. */
public final class SignoraCombatStartHelper {
    private static final int CLIMATE_AREA = 1;
    private static final int COLD = 3;
    private static final int HEAT = 4;
    private static final int FULL_METER = 10_000;
    private static final int GAIN_PER_SECOND = 300;
    private static final int NEAR_DEVICE_PER_SECOND = -1700;
    private static final int FULL_METER_BUFF_GROUP = 31;
    private SignoraCombatStartHelper() {}

    public static boolean hasWeeklyIntro(EntityMonster monster) {
        return isWeeklyForm(monster, 1003, 29050103);
    }

    public static boolean isCrimsonLotusMoth(GameEntity entity) {
        return entity instanceof EntityGadget gadget
                && gadget.getGadgetId() == 42905101
                && gadget.getOwner() instanceof EntityMonster signora
                && hasWeeklyIntro(signora);
    }

    public static boolean usesClientPlacement(EntityMonster monster, int gadgetId) {
        if (hasWeeklyIntro(monster)) {
            return gadgetId == 42905101 || (gadgetId >= 42905018 && gadgetId <= 42905021);
        }
        return isWeeklyForm(monster, 1004, 29050104)
                && gadgetId >= 42905217 && gadgetId <= 42905220;
    }

    public static boolean isWeeklyArena(Scene scene) {
        return scene != null && (scene.getId() == 20114 || scene.getId() == 20115);
    }

    public static void syncClimate(Player player, int climate) {
        var buffs = player.getBuffManager();
        buffs.removeBuff(30);
        buffs.removeBuff(FULL_METER_BUFF_GROUP);
        buffs.removeBuff(32);
        if (climate == COLD) {
            buffs.addBuff(300005);
            buffs.addBuff(300015);
        } else if (climate == HEAT) {
            buffs.addBuff(300011);
            buffs.addBuff(300009);
        }
        if (climate != player.getProperty(PlayerProperty.PROP_CUR_CLIMATE_TYPE) || climate == 0) {
            updateProperty(player, PlayerProperty.PROP_CUR_CLIMATE_METER, 0);
        }
        updateProperty(player, PlayerProperty.PROP_CUR_CLIMATE_AREA_ID, climate == 0 ? 0 : CLIMATE_AREA);
        updateProperty(player, PlayerProperty.PROP_CUR_CLIMATE_AREA_CLIMATE_TYPE, climate);
        updateProperty(player, PlayerProperty.PROP_CUR_CLIMATE_TYPE, climate);
    }

    public static boolean ownsClimateProperty(Player player, PlayerProperty property) {
        if (!isWeeklyArena(player.getScene())) return false;
        return switch (property) {
            case PROP_CUR_CLIMATE_METER,
                    PROP_CUR_CLIMATE_TYPE,
                    PROP_CUR_CLIMATE_AREA_ID,
                    PROP_CUR_CLIMATE_AREA_CLIMATE_TYPE -> true;
            default -> false;
        };
    }

    static void tickClimate(Scene scene, int elapsedMillis) {
        int climate = scene.getSignoraClimate();
        if (climate == 0) return;
        int firstDevice = climate == COLD ? 42905018 : 42905217;
        var devices =
                scene.getEntities().values().stream()
                        .filter(EntityGadget.class::isInstance)
                        .map(EntityGadget.class::cast)
                        .filter(gadget -> gadget.isAlive()
                                && gadget.getGadgetId() >= firstDevice
                                && gadget.getGadgetId() < firstDevice + 4)
                        .toList();
        for (Player player : scene.getPlayers()) {
            if (player.getSceneLoadState() != Player.SceneLoadState.LOADED
                    || player.getProperty(PlayerProperty.PROP_CUR_CLIMATE_TYPE) != climate) {
                continue;
            }
            var avatar = player.getTeamManager().getCurrentAvatarEntity();
            if (avatar == null || !avatar.isAlive()) continue;
            boolean nearDevice =
                    devices.stream()
                            .anyMatch(gadget ->
                                    isNearDevice(avatar.getPosition(), gadget.getPosition()));
            var meter = PlayerProperty.PROP_CUR_CLIMATE_METER;
            int next = advanceMeter(player.getProperty(meter), elapsedMillis, nearDevice);
            updateProperty(player, meter, next);
            var buffs = player.getBuffManager();
            if (next == FULL_METER && !buffs.hasBuff(FULL_METER_BUFF_GROUP)) {
                buffs.addBuff(climate == COLD ? 300004 : 300010);
            } else if (next < FULL_METER && buffs.hasBuff(FULL_METER_BUFF_GROUP)) {
                buffs.removeBuff(FULL_METER_BUFF_GROUP);
            }
        }
    }

    static int advanceMeter(int current, int elapsedMillis, boolean nearDevice) {
        // The client divides the wire value by 100. The arena adds 3 units per second, and
        // nearby corner devices remove 4 units every 200 milliseconds.
        int rate = nearDevice ? NEAR_DEVICE_PER_SECOND : GAIN_PER_SECOND;
        int change = Math.round(rate * Math.clamp(elapsedMillis, 0, 1000) / 1000f);
        return Math.clamp(current + change, 0, FULL_METER);
    }

    private static boolean isNearDevice(Position avatar, Position device) {
        double x = avatar.getX() - device.getX();
        double z = avatar.getZ() - device.getZ();
        return x * x + z * z <= 9 && Math.abs(avatar.getY() - device.getY()) <= 5;
    }

    private static void updateProperty(Player player, PlayerProperty property, int value) {
        if (player.getProperty(property) != value) player.setProperty(property, value);
    }

    private static boolean isWeeklyForm(EntityMonster monster, int configId, int monsterId) {
        int sceneId = monster.getScene().getId();
        int groupId = monster.getGroupId();
        return ((sceneId == 20114 && groupId == 220114001)
                        || (sceneId == 20115 && groupId == 220115001))
                && monster.getConfigId() == configId
                && monster.getEntityTypeId() == monsterId;
    }
}
