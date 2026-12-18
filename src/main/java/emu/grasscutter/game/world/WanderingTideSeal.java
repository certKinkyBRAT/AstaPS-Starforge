package emu.grasscutter.game.world;

import emu.grasscutter.data.GameData;
import emu.grasscutter.game.entity.EntityGadget;
import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.props.CampTargetType;
import emu.grasscutter.net.proto.VisionTypeOuterClass.VisionType;
import emu.grasscutter.server.packet.send.PacketDungeonShowReminderNotify;
import java.util.ArrayList;
import java.util.List;

/** The three Luminedrons created together by Seal_Aura in the main arena. */
final class WanderingTideSeal {
    static final String MESH = "_MONSTER_METATRON_S01_MESHTYPE_";
    static final String COUNT = "_MONSTER_METATRON_S01_ORIGINALENERGY_COUNT_";
    static final int ENERGY = 42917023;
    // Seal_Aura gives all three crystals a one-metre vertical offset.
    // Their pivot is at the centre of the crystal, above the arena floor.
    private static final float CRYSTAL_Y = 1292f + 1f;
    private static final float[][] OFFSETS = {{-6.155f,-3.622f}, {0,7.18f}, {6.201f,-3.529f}};
    private final List<EntityGadget> targets = new ArrayList<>();
    private int start = -1;
    private volatile boolean spawned;
    private int absorbed;
    private volatile EntityMonster impact;
    private boolean resolved;

    void reportImpact(EntityMonster boss) {
        if (spawned) impact = boss;
    }

    void tick(Scene scene, EntityMonster boss, int arena, int now) {
        var values = boss.getGlobalAbilityValues();
        if (arena != 0 || values.getOrDefault(MESH, 0f) != 1f
                || values.getOrDefault("_MONSTER_METATRON_S01_SEALWEAK_STATE_", 0f) == 1f) {
            clear(scene);
            return;
        }
        if (start < 0) {
            start = now;
            impact = null;
            WanderingTideObjectives.signal(boss, COUNT, 0f);
        }
        if (!spawned) {
            // Seal_BS signals its mesh change before the third effect. Let the
            // boss rise first. The native attack owns the failure timer.
            if (now - start < 4000 || !GameData.getGadgetDataMap().containsKey(ENERGY)) return;
            spawned = true;
            double yaw = Math.toRadians(boss.getRotation().getY());
            for (float[] offset : OFFSETS) {
                float x = (float) (Math.cos(yaw)*offset[0] + Math.sin(yaw)*offset[1]);
                float z = (float) (Math.cos(yaw)*offset[1] - Math.sin(yaw)*offset[0]);
                var target = new WanderingTideObjectives.ElementalTarget(scene, ENERGY,
                        new Position(22+x, CRYSTAL_Y, -15120.94f+z), CampTargetType.Enemy.getValue(), boss);
                target.initAbilities();
                scene.addEntity(target);
                targets.add(target);
            }
            scene.broadcastPacket(new PacketDungeonShowReminderNotify(220384018));
        }
        // ElementConvertToChargeBarValueMixin decides which hits charge a target.
        // Do not count a despawn as a successful elemental attack.
        for (var it = targets.iterator(); it.hasNext();) {
            var target = it.next();
            float charge = target.getGlobalAbilityValues().getOrDefault(WanderingTideObjectives.CHARGE, 0f);
            if (!(charge >= 99.5f && charge <= 100.5f))
                continue;
            if (scene.getEntityById(target.getId()) == target)
                scene.removeEntity(target, VisionType.VisionType_VISION_REMOVE);
            it.remove();
            absorbed++;
        }
        if (absorbed > values.getOrDefault(COUNT, 0f))
            WanderingTideObjectives.signal(boss, COUNT, absorbed);
        // Count any last-frame charge before resolving the four party reports
        // as one hit. A mesh change or a crystal despawn alone is never lethal.
        if (!resolved && impact == boss) {
            resolved = true;
            if (absorbed < 3 && values.getOrDefault(COUNT, 0f) < 3)
                WanderingTide.executeActive(scene, boss, 0);
        }
    }

    void clear(Scene scene) {
        for (var target : targets) {
            if (scene.getEntityById(target.getId()) == target)
                scene.removeEntity(target, VisionType.VisionType_VISION_REMOVE);
        }
        targets.clear();
        start = -1;
        spawned = false;
        impact = null;
        resolved = false;
        absorbed = 0;
    }
}
