package emu.grasscutter.game.world;

import emu.grasscutter.data.GameData;
import emu.grasscutter.game.entity.EntityClientGadget;
import emu.grasscutter.game.entity.EntityGadget;
import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.entity.GameEntity;
import emu.grasscutter.game.props.CampTargetType;
import emu.grasscutter.game.props.ElementType;
import emu.grasscutter.game.props.FightProperty;
import emu.grasscutter.game.props.LifeState;
import emu.grasscutter.net.proto.AbilityInvokeArgumentOuterClass.AbilityInvokeArgument;
import emu.grasscutter.net.proto.AbilityInvokeEntryOuterClass.AbilityInvokeEntry;
import emu.grasscutter.net.proto.AbilityInvokeEntryHeadOuterClass.AbilityInvokeEntryHead;
import emu.grasscutter.net.proto.AnimatorParameterValueInfoOuterClass.AnimatorParameterValueInfo;
import emu.grasscutter.net.proto.CombatInvokeEntryOuterClass.CombatInvokeEntry;
import emu.grasscutter.net.proto.CombatTypeArgumentOuterClass.CombatTypeArgument;
import emu.grasscutter.net.proto.EvtAnimatorParameterInfoOuterClass.EvtAnimatorParameterInfo;
import emu.grasscutter.net.proto.AbilityScalarValueEntryOuterClass.AbilityScalarValueEntry;
import emu.grasscutter.net.proto.AbilityStringOuterClass.AbilityString;
import emu.grasscutter.net.proto.ForwardTypeOuterClass.ForwardType;
import emu.grasscutter.net.proto.ChangHpReasonOuterClass.ChangHpReason;
import emu.grasscutter.net.proto.PropChangeReasonOuterClass.PropChangeReason;
import emu.grasscutter.net.proto.VisionTypeOuterClass.VisionType;
import emu.grasscutter.server.packet.send.PacketAbilityInvocationsNotify;
import emu.grasscutter.server.packet.send.PacketCombatInvocationsNotify;
import emu.grasscutter.server.packet.send.PacketServerGlobalValueChangeNotify;
import emu.grasscutter.server.packet.send.PacketDungeonShowReminderNotify;
import emu.grasscutter.server.packet.send.PacketEntityFightPropUpdateNotify;
import emu.grasscutter.server.packet.send.PacketLifeStateChangeNotify;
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
    private int flowerDyingAt;
    private int breakAt = -1;
    private boolean retried;
    private int deaths;
    private int defenseStart;
    private boolean beaconBroken;
    private boolean lifeCleared, deathCleared, timeCleared, timeFailed;
    private static final String HOURGLASS = "_MONSTER_METATRON_S01_HOURGLASS_STAGE_";
    private static final String MOLT_COUNT = "_MONSTER_METATRON_S01_HOURGLASS_TIMEMOLT_COUNT_";
    private static final String FROZEN = "_MONSTER_METATRON_S01_TIMEMOLT_STATE_";
    private static final int[] WAVE_MS = {13000, 14000, 20000};
    private int waveStart;
    static final String MISSED_WAVES = "_MONSTER_METATRON_S01_HOURGLASS_FAILED_COUNT_";

    boolean cleared() {
        return lifeCleared && deathCleared && timeCleared;
    }

    // The last hit can arrive in the same batch as the execution cue.
    void checkLife(Scene scene, EntityMonster boss, int now) {
        if (active != Realm.LIFE || wave != 1 || objective == null) return;
        int down = 0;
        for (var child : children)
            if (child instanceof Creation creation && creation.down(scene, now)) down++;
        signal(boss, DOWN, down);
        if (down == 5 || objective.getGlobalAbilityValues().getOrDefault(FLOWER_STAGE, 0f) == 2f)
            lifeCleared = true;
    }

    boolean unfinished(int island) {
        if (active == null || active.island != island) return false;
        return switch (active) {
            case LIFE -> !lifeCleared;
            case DEATH -> !deathCleared && (beaconBroken || beaconAtLimit());
            case EON -> !timeCleared && !lastWaveCleared();
        };
    }

    private boolean beaconAtLimit() {
        if (objective == null || active != Realm.DEATH) return false;
        float max = objective.getFightProperty(FightProperty.FIGHT_PROP_MAX_HP);
        return max > 0 && objective.getFightProperty(FightProperty.FIGHT_PROP_CUR_HP)
                <= Math.max(1f, max * .01f);
    }

    void reset(Scene scene) {
        clear(scene);
        lifeCleared = deathCleared = timeCleared = timeFailed = false;
    }
    private static final String FLOWER_STAGE = "_MONSTER_METATRON_S01_FLOWER_STAGE_";
    private static final String DOWN = "_MONSTER_METATRON_S01_LAWS_LIFE_UNDERLING_DYINGCOUNT_";
    static final String CHARGE = "_CHARGEBAR_VALUE";

    // The 7.3 Metatron combat stream sends CRC32("PoseID") = -1045283148.
    // Use the same Unity animator IDs as NarwhalDevour for these triggers.
    private static void trigger(GameEntity target, String name) {
        var hash = new java.util.zip.CRC32();
        hash.update(name.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        var param = EvtAnimatorParameterInfo.newBuilder().setEntityId(target.getId())
                .setNameId((int) hash.getValue()).setIsServerCache(true)
                .setValue(AnimatorParameterValueInfo.newBuilder().setParaType(9).setBoolVal(true)).build();
        target.getScene().broadcastPacket(new PacketCombatInvocationsNotify(
                CombatInvokeEntry.newBuilder().setCombatData(param.toByteString())
                        .setArgumentType(CombatTypeArgument.CombatTypeArgument_COMBAT_ANIMATOR_PARAMETER_CHANGED)
                        .setForwardType(ForwardType.ForwardType_FORWARD_TO_ALL).build()));
    }

    private void endCast(EntityMonster boss, int now) {
        breakAt = now;
        trigger(boss, "DivineLawsBreak");
    }

    // These are ordinary client ability values, not hashed ServerGlobalValues.
    static void signal(GameEntity entity, String key, float value) {
        if (entity.getGlobalAbilityValues().getOrDefault(key, 0f) == value) return;
        entity.getGlobalAbilityValues().put(key, value);
        var scalar = AbilityScalarValueEntry.newBuilder()
                .setKey(AbilityString.newBuilder().setStr(key)).setFloatValue(value).build();
        entity.getScene().broadcastPacket(new PacketAbilityInvocationsNotify(
                AbilityInvokeEntry.newBuilder().setEntityId(entity.getId())
                        .setHead(AbilityInvokeEntryHead.getDefaultInstance())
                        .setArgumentType(AbilityInvokeArgument.AbilityInvokeArgument_ABILITY_META_GLOBAL_FLOAT_VALUE)
                        .setForwardType(ForwardType.ForwardType_FORWARD_TO_ALL)
                        .setAbilityData(scalar.toByteString()).build()));
        if (CHARGE.equals(key) || FLOWER_STAGE.equals(key))
            entity.getScene().broadcastPacket(new PacketServerGlobalValueChangeNotify(entity, key, value));
    }

    private boolean lastWaveCleared() {
        return !timeFailed && wave == WAVE_MS.length && shattered() == wave + 1;
    }

    void tick(Scene scene, EntityMonster boss, int island, int now) {
        // The client's hourglass can report a missed wave long after the server
        // has advanced. Only an incomplete wave at its own deadline counts.
        if (active == Realm.EON && !timeCleared && lastWaveCleared()) {
            timeCleared = true;
            for (var player : scene.getPlayers()) {
                var team = player.getTeamManager().getEntity();
                if (team != null) signal(team, MISSED_WAVES, 0f);
            }
            if (objective != null && scene.getEntityById(objective.getId()) == objective) {
                signal(objective, MOLT_COUNT, wave + 1);
                signal(objective, HOURGLASS, wave * 2);
                scene.removeEntity(objective, VisionType.VisionType_VISION_REMOVE);
            }
            objective = null;
            removeChildren(scene);
            endCast(boss, now);
        }
        // A native KillSelf can retire the objective before the next scene tick.
        if (objective != null) {
            var values = objective.getGlobalAbilityValues();
            if (active == Realm.DEATH) {
                if (values.getOrDefault(CHARGE, 0f) >= 99.5f) deathCleared = true;
                else if (beaconAtLimit()) beaconBroken = true;
            }
        }
        Realm requested = null;
        for (var realm : Realm.values()) {
            if (realm.island == island && boss.getGlobalAbilityValues().getOrDefault(realm.key, 0f) == 2f)
                requested = realm;
        }
        if (requested != active) {
            clear(scene);
            if (requested == null || !GameData.getGadgetDataMap().containsKey(requested.gadget)) return;
            active = requested;
            if (active == Realm.LIFE) lifeCleared = deathCleared = timeCleared = timeFailed = false;
            objective = new Objective(scene, active, boss);
            objective.initAbilities();
            scene.addEntity(objective);
            if (active == Realm.DEATH) scene.broadcastPacket(new PacketDungeonShowReminderNotify(220384021));
            if (active == Realm.EON) scene.broadcastPacket(new PacketDungeonShowReminderNotify(220384022));
            nextSpawn = now;
            defenseStart = now;
        }
        if (active == null) return;
        if (breakAt >= 0 && !retried && now - breakAt >= 1500
                && boss.getGlobalAbilityValues().getOrDefault(WanderingTide.EFFECT, 0f) == 0f) {
            retried = true;
            trigger(boss, "DivineLawsBreak");
        }
        if (objective == null) return;
        if (!objective.isAlive() || scene.getEntityById(objective.getId()) != objective) {
            removeChildren(scene);
            objective = null; // A completed objective must not respawn on the next tick.
            return;
        }
        switch (active) {
            case LIFE -> {
                // Stage02_SummonHandler is cast by a gadget. Generic Summon requires a monster.
                float hp = objective.getFightProperty(FightProperty.FIGHT_PROP_CUR_HP);
                if (wave == 0 && (objective.getGlobalAbilityValues().getOrDefault(FLOWER_STAGE, 0f) == 1f
                        || hp > 0 && hp <= 1)) {
                    // A scaled flower can have only 8 max HP. Limbo leaves 1 HP,
                    // so the client's 1% threshold alone will never arm its shield.
                    signal(objective, FLOWER_STAGE, 1f);
                    scene.broadcastPacket(new PacketDungeonShowReminderNotify(220384020));
                    wave++;
                    for (int i = 0; i < 5; i++) {
                        summon(scene, boss, i < 2 ? 29170201 : 29170301,
                                i, 5, i < 2 ? 9 : i < 4 ? 10 : 12.5f);
                    }
                } else if (wave == 1) {
                    if (lifeCleared) {
                        signal(objective, FLOWER_STAGE, 2f);
                        wave = 2;
                        flowerDyingAt = now;
                        // The owning client may ignore a forwarded stage update.
                        // Mirror Stage03_Dying and Flower_Success explicitly.
                        objective.clearLimbo();
                        trigger(objective, "Die");
                        endCast(boss, now);
                    }
                } else if (wave == 2 && now - flowerDyingAt >= 500) {
                    // The local client must see the fifth downed Creation
                    // before a disappearance can reset its dying count.
                    if (!children.isEmpty()) removeChildren(scene);
                    if (now - flowerDyingAt < 2500) return;
                    // Allow the native Die track to retire the flower first.
                    // Never issue boss kill credit for a lingering objective.
                    scene.removeEntity(objective, VisionType.VisionType_VISION_DIE);
                    objective = null;
                }
            }
            case DEATH -> {
                if (beaconBroken || deathCleared) {
                    if (deathCleared && breakAt < 0) endCast(boss, now);
                    removeChildren(scene);
                    if (deathCleared && now - breakAt >= 2500) {
                        scene.removeEntity(objective, VisionType.VisionType_VISION_REMOVE);
                        objective = null;
                    }
                    return;
                }
                // The missing SpawnMonsters Lua callback supplies targets for the charge bar.
                // Cap concurrent attackers and replace defeated ones in batches.
                // Count each actual defeat once. A despawn or cleanup gives no credit.
                for (var it = children.iterator(); it.hasNext();) {
                    var enemy = it.next();
                    if (!enemy.isAlive()) deaths++;
                    else if (scene.getEntityById(enemy.getId()) == enemy) continue;
                    it.remove();
                }
                // Weekly ReviveBuff gains two points per second in addition
                // to Underling03's 5.8 on defeat. Never add client echoes twice.
                float charge = Math.min(100f, 2f * ((now - defenseStart) / 1000) + 5.8f * deaths);
                float reported = objective.getGlobalAbilityValues().getOrDefault(CHARGE, 0f);
                if (charge > reported) signal(objective, CHARGE, charge);
                if (Math.max(reported, charge) >= 99.5f) {
                    endCast(boss, now);
                    deathCleared = true;
                    removeChildren(scene);
                    return;
                }
                if (now - nextSpawn < 0) return;
                nextSpawn = now + 3000;
                int missing = 6 - children.size();
                for (int i = 0; i < missing; i++) summon(scene, boss, 29170401, wave++ % 6, 6, 12);
            }
            case EON -> hourglass(scene, boss, now);
        }
    }

    private int shattered() {
        int count = 0;
        for (var child : children)
            if (child instanceof ElementalTarget target && target.shattered) count++;
        return count;
    }

    private void hourglass(Scene scene, EntityMonster boss, int now) {
        if (!GameData.getGadgetDataMap().containsKey(42917020)) return;
        int stage = objective.getGlobalAbilityValues().getOrDefault(HOURGLASS, -1f).intValue();
        if (wave == 0 && stage != 0) return;
        if (wave > 0) {
            int count = shattered();
            // A client may report several shield breaks for the same orb.
            // The clock follows distinct confirmed Cryo -> Anemo pairs only.
            signal(objective, MOLT_COUNT, count);
            if (count != wave + 1) {
                int current = (wave - 1) * 2;
                if (now - waveStart < WAVE_MS[wave - 1]) {
                    if (stage != current) signal(objective, HOURGLASS, current);
                    for (int i = 0; i < children.size(); i++) {
                        var orb = (ElementalTarget) children.get(i);
                        if (orb.shattered) continue;
                        if (scene.getEntities().get(orb.getId()) != orb) {
                            // A local shield KillSelf is not a successful shatter.
                            var replacement = spawnMolt(scene, boss, i);
                            replacement.primed = orb.primed;
                            children.set(i, replacement);
                            orb = replacement;
                        }
                        signal(orb, FROZEN, orb.primed ? 1f : 0f);
                    }
                    return;
                }
                timeFailed = true;
                if (stage <= current) signal(objective, HOURGLASS, current + 1);
                // Allow the native one-second absorb animation before the next wave.
                if (stage < current + 2 && now - waveStart < WAVE_MS[wave - 1] + 1000) return;
            }
            signal(objective, HOURGLASS, wave * 2);
            if (wave == WAVE_MS.length) return;
        }
        removeChildren(scene);
        wave++;
        waveStart = now;
        signal(objective, MOLT_COUNT, 0f);
        for (int i = 0; i <= wave; i++) children.add(spawnMolt(scene, boss, i));
    }

    private ElementalTarget spawnMolt(Scene scene, EntityMonster boss, int index) {
        // Odette's shadow requires a monster as the gadget's TargetOriginOwner.
        // Link directly to the boss so native shield depletion cannot increment
        // the hourglass. Only shattered() advances the wave after Cryo then Anemo.
        var orb = new ElementalTarget(scene, 42917020, point(index, wave + 1, 6),
                CampTargetType.Enemy.getValue(), boss);
        orb.initAbilities();
        // The native shield drains ordinary damage against just 18 HP after
        // LifeTimer. Keep it intact until the elemental sequence removes it.
        for (var prop : List.of(FightProperty.FIGHT_PROP_BASE_HP, FightProperty.FIGHT_PROP_MAX_HP,
                FightProperty.FIGHT_PROP_CUR_HP)) orb.setFightProperty(prop, 1_000_000_000f);
        scene.addEntity(orb);
        return orb;
    }

    private Position point(int index, int count, float radius) {
        double angle = index * 2 * Math.PI / count;
        return new Position(active.center.getX() + radius * (float) Math.sin(angle), -.5f,
                active.center.getZ() + radius * (float) Math.cos(angle));
    }

    private void summon(Scene scene, EntityMonster boss, int id, int index, int count, float radius) {
        var data = GameData.getMonsterDataMap().get(id);
        if (data == null) return;
        var pos = point(index, count, radius);
        var rot = new Position(0, 180 + index * 360f / count, 0);
        var actor = active == Realm.LIFE
                ? new Creation(scene, id, pos, rot, boss.getLevel())
                : new EntityMonster(scene, data, pos, rot, boss.getLevel());
        actor.setOwnerEntityId(boss.getId());
        actor.setSummonedTag(id);
        var target = scene.getHost().getTeamManager().getCurrentAvatarEntity();
        if (active == Realm.DEATH) actor.setSummonAttackTargetId(objective.getId());
        else if (target != null && target.isAlive()) actor.setSummonAttackTargetId(target.getId());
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
        deaths = 0;
        beaconBroken = false;
        breakAt = -1;
        retried = false;
    }

    private static final class Creation extends EntityMonster {
        private int downAt = -1;

        Creation(Scene scene, int id, Position pos, Position rot, int level) {
            super(scene, GameData.getMonsterDataMap().get(id), pos, rot, level);
            setLimbo(.01f);
        }

        boolean down(Scene scene, int now) {
            // After revival the native HP floor can expire. A real death then
            // removes the actor before the next tick. A despawn alone is not a kill.
            if (!isAlive()) return getFightProperty(FightProperty.FIGHT_PROP_CUR_HP) == 0f;
            if (scene.getEntities().get(getId()) != this) return false;
            float max = getFightProperty(FightProperty.FIGHT_PROP_MAX_HP);
            if (max <= 0 || getFightProperty(FightProperty.FIGHT_PROP_CUR_HP) > Math.max(1f, max * .01f)) {
                downAt = -1;
                return false;
            }
            if (downAt < 0) downAt = now;
            if (now - downAt < 12000) return true;
            // Same interval as both Underling_DyingTimer modifiers.
            setFightProperty(FightProperty.FIGHT_PROP_CUR_HP, max);
            scene.broadcastPacket(new PacketEntityFightPropUpdateNotify(this, FightProperty.FIGHT_PROP_CUR_HP));
            downAt = -1;
            return false;
        }
    }

    static final class ElementalTarget extends EntityGadget {
        private volatile boolean primed, shattered;

        ElementalTarget(Scene scene, int id, Position pos, int campType, GameEntity owner) {
            super(scene, id, pos, new Position(), null, 4001, campType, false);
            setOwner(owner);
        }

        @Override
        public synchronized void damage(float amount, int killerId, ElementType element,
                PropChangeReason reason, ChangHpReason hpReason) {
            // Seal crystals remain controlled by their own charge modifier.
            if (getGadgetId() != 42917020 || shattered || getScene().getEntities().get(getId()) != this) return;
            // Shadow hits name Odette as the attacker even after a swap. The
            // active entity map no longer contains her, but the party still does.
            var source = getScene().getEntityById(killerId);
            if (!(source instanceof emu.grasscutter.game.entity.EntityAvatar)
                    && !(source instanceof EntityClientGadget)) return;
            if (element == ElementType.Ice) {
                primed = true;
                signal(this, FROZEN, 1f);
            } else if (primed && element == ElementType.Wind) {
                shattered = true;
                setFightProperty(FightProperty.FIGHT_PROP_CUR_HP, 0);
                // VISION_DIE alone leaves the shielded orb targetable on 7.3.
                // End its life explicitly, then detach without dungeon kill credit.
                checkIfDead();
                getScene().broadcastPacket(new PacketEntityFightPropUpdateNotify(this, FightProperty.FIGHT_PROP_CUR_HP));
                getScene().broadcastPacket(new PacketLifeStateChangeNotify(source, this, LifeState.LIFE_DEAD));
                getScene().removeEntity(this, VisionType.VisionType_VISION_REMOVE);
            }
        }
    }

    private static final class Objective extends EntityGadget {
        Objective(Scene scene, Realm realm, EntityMonster boss) {
            super(scene, realm.gadget, new Position(realm.center), new Position(0, 180, 0),
                    null, realm.camp, 0, false);
            setOwner(boss);
            if (realm != Realm.EON) setLimbo(.01f);
        }

        @Override
        public void damage(float amount, int killerId, ElementType element,
                PropChangeReason reason, ChangHpReason hpReason) {
            if (getGadgetId() == 42917018) {
                // The allied beacon accepts only its own wave and Death area attacks.
                var source = getScene().getEntityById(killerId);
                if (!(getOwner() instanceof EntityMonster boss)) return;
                boolean attacker = source instanceof EntityMonster add && add.getEntityTypeId() == 29170401
                        && add.getOwnerEntityId() == boss.getId();
                boolean area = source instanceof EntityClientGadget projectile
                        && projectile.getGadgetId() == 42917033 && projectile.getOwnerEntityId() == boss.getId()
                        || source instanceof EntityGadget hazard && hazard.getGadgetId() == 42917033
                        && hazard.getOwner() == boss;
                if ((!attacker && !area) || !(amount > 0) || !Float.isFinite(amount)) return;
                // The level-90 attackers report 28.5k ATK against a 40k beacon.
                // Budget a volley instead of letting two hits end the phase.
                amount = Math.min(amount, .04f * getFightProperty(FightProperty.FIGHT_PROP_MAX_HP));
            }
            super.damage(amount, killerId, element, reason, hpReason);
        }
    }
}
