package emu.grasscutter.game.world;

import emu.grasscutter.data.GameData;
import emu.grasscutter.game.entity.EntityGadget;
import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.entity.GameEntity;
import emu.grasscutter.game.props.FightProperty;
import emu.grasscutter.net.proto.VisionTypeOuterClass.VisionType;
import java.util.ArrayList;
import java.util.List;

/** One set of Divine Laws objectives per encounter, shared by the whole party. */
final class WanderingTideObjectives {
    private enum Realm {
        LIFE(1, 42917014, 4001, -701.2f, -12507.06f),
        DEATH(2, 42917018, 5004, 1796.54f, -10021.08f),
        EON(3, 42917019, 4001, -721.5f, -10002.30f);

        final int island, gadget, camp;
        final Position center;
        final String key;

        Realm(int island, int gadget, int camp, float x, float z) {
            this.island = island;
            this.gadget = gadget;
            this.camp = camp;
            center = new Position(x, -.6f, z);
            key = "_MONSTER_METATRON_S01_LAWS_" + name() + "_STATE_";
        }
    }

    private Realm active;
    private EntityGadget objective;
    private final List<GameEntity> children = new ArrayList<>();
    private int wave;
    private int nextSpawn;

    void tick(Scene scene, EntityMonster boss, int island, int now) {
        Realm requested = null;
        for (var realm : Realm.values()) {
            if (realm.island == island && boss.getGlobalAbilityValues().getOrDefault(realm.key, 0f) == 2f)
                requested = realm;
        }
        if (requested != active) {
            clear(scene);
            if (requested == null || !GameData.getGadgetDataMap().containsKey(requested.gadget)) return;
            active = requested;
            objective = new Objective(scene, active, boss);
            objective.initAbilities();
            scene.addEntity(objective);
            nextSpawn = now;
        }
        if (active == null || objective == null) return;
        if (!objective.isAlive() || scene.getEntityById(objective.getId()) != objective) {
            removeChildren(scene);
            objective = null; // A completed objective must not respawn on the next tick.
            return;
        }
        switch (active) {
            case LIFE -> {
                // Stage02_SummonHandler is cast by a gadget. Generic Summon requires a monster.
                float hp = objective.getFightProperty(FightProperty.FIGHT_PROP_CUR_HP);
                if (wave == 0 && (objective.getGlobalAbilityValues()
                        .getOrDefault("_MONSTER_METATRON_S01_FLOWER_STAGE_", 0f) == 1f
                        || hp > 0 && hp <= 1)) {
                    wave++;
                    for (int i = 0; i < 5; i++) {
                        summon(scene, boss, i < 2 ? 29170201 : 29170301,
                                i, 5, i < 2 ? 9 : i < 4 ? 10 : 12.5f);
                    }
                }
            }
            case DEATH -> {
                // The missing SpawnMonsters Lua callback supplies targets for the charge bar.
                // Cap concurrent attackers and replace defeated ones in batches.
                if (now - nextSpawn < 0) return;
                nextSpawn = now + 3000;
                children.removeIf(e -> scene.getEntityById(e.getId()) != e || !e.isAlive());
                int missing = 6 - children.size();
                for (int i = 0; i < missing; i++) summon(scene, boss, 29170401, wave++ % 6, 6, 12);
            }
            case EON -> {
                // The hourglass alternating spawn/absorb stages request 2, 3 and 4 Time Molts.
                int stage = objective.getGlobalAbilityValues()
                        .getOrDefault("_MONSTER_METATRON_S01_HOURGLASS_STAGE_", -1f).intValue();
                if (stage < 0 || stage > 4 || stage % 2 != 0 || stage / 2 < wave) return;
                removeChildren(scene);
                wave = stage / 2 + 1;
                if (!GameData.getGadgetDataMap().containsKey(42917020)) return;
                for (int i = 0; i <= wave; i++) {
                    var molt = new EntityGadget(scene, 42917020, point(i, wave + 1, 6),
                            new Position(), null, 4001, 0, false);
                    molt.setOwner(objective);
                    molt.initAbilities();
                    scene.addEntity(molt);
                    children.add(molt);
                }
            }
        }
    }

    private Position point(int index, int count, float radius) {
        double angle = index * 2 * Math.PI / count;
        return new Position(active.center.getX() + radius * (float) Math.sin(angle), -.5f,
                active.center.getZ() + radius * (float) Math.cos(angle));
    }

    private void summon(Scene scene, EntityMonster boss, int id, int index, int count, float radius) {
        var data = GameData.getMonsterDataMap().get(id);
        if (data == null) return;
        var actor = new EntityMonster(scene, data, point(index, count, radius),
                new Position(0, 180 + index * 360f / count, 0), boss.getLevel());
        actor.setOwnerEntityId(boss.getId());
        actor.setSummonedTag(id);
        var target = scene.getHost().getTeamManager().getCurrentAvatarEntity();
        if (target != null && target.isAlive()) actor.setSummonAttackTargetId(target.getId());
        scene.addEntity(actor);
        children.add(actor);
    }

    private void removeChildren(Scene scene) {
        for (var child : children) {
            if (scene.getEntityById(child.getId()) == child)
                scene.removeEntity(child, VisionType.VisionType_VISION_REMOVE);
        }
        children.clear();
    }

    void clear(Scene scene) {
        removeChildren(scene);
        if (objective != null && scene.getEntityById(objective.getId()) == objective)
            scene.removeEntity(objective, VisionType.VisionType_VISION_REMOVE);
        objective = null;
        active = null;
        wave = 0;
    }

    private static final class Objective extends EntityGadget {
        Objective(Scene scene, Realm realm, EntityMonster boss) {
            super(scene, realm.gadget, new Position(realm.center), new Position(0, 180, 0),
                    null, realm.camp, 0, false);
            setOwner(boss);
            if (realm != Realm.EON) setLimbo(.01f);
        }
    }
}
