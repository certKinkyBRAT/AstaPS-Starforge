package emu.grasscutter.game.entity;

import static emu.grasscutter.scripts.constants.EventType.EVENT_SPECIFIC_GADGET_HP_CHANGE;

import emu.grasscutter.data.binout.config.ConfigEntityGadget;
import emu.grasscutter.game.dungeons.challenge.TurningPointDefense;
import emu.grasscutter.game.props.ElementType;
import emu.grasscutter.game.props.FightProperty;
import emu.grasscutter.game.quest.enums.QuestContent;
import emu.grasscutter.game.world.*;
import emu.grasscutter.net.proto.ChangHpReasonOuterClass.ChangHpReason;
import emu.grasscutter.net.proto.PropChangeReasonOuterClass.PropChangeReason;
import emu.grasscutter.net.proto.SceneEntityAiInfoOuterClass.SceneEntityAiInfo;
import emu.grasscutter.scripts.data.ScriptArgs;
import emu.grasscutter.server.event.entity.EntityDamageEvent;
import lombok.Getter;

public abstract class EntityBaseGadget extends GameEntity {
    @Getter protected final Position position;

    @Getter protected final Position rotation;

    @Getter private final int campId;
    @Getter private final int campType;

    public EntityBaseGadget(Scene scene) {
        this(scene, null, null);
    }

    public EntityBaseGadget(Scene scene, Position position, Position rotation) {
        this(scene, position, rotation, 0, 0);
    }

    public EntityBaseGadget(
            Scene scene, Position position, Position rotation, int campId, int campType) {
        super(scene);
        this.position = position != null ? position.clone() : new Position();
        this.rotation = rotation != null ? rotation.clone() : new Position();
        this.campId = campId;
        this.campType = campType;
    }

    /** 机关、掉落物、载具下发时不标记「已进入战斗」。带战斗锁定配置的机关（如风神瞳） 被标成战斗中后，7.1 客户端会把镜头一直锁在它身上，走出锁定范围才松开。 */
    public static SceneEntityAiInfo.Builder gadgetAiInfo() {
        return SceneEntityAiInfo.newBuilder().setIsEnteredCombat(false);
    }

    public abstract int getGadgetId();

    @Override
    public int getEntityTypeId() {
        return this.getGadgetId();
    }

    @Override
    public void onDeath(int killerId) {
        super.onDeath(killerId); // Invoke super class's onDeath() method.

        getScene()
                .getPlayers()
                .forEach(p ->
                        p.getQuestManager()
                                .queueEvent(
                                        QuestContent.QUEST_CONTENT_DESTROY_GADGET,
                                        this.getGadgetId()));
    }

    @Override
    public void runLuaCallbacks(EntityDamageEvent event) {
        super.runLuaCallbacks(event);
        if (this instanceof EntityGadget gadget) {
            EnvironmentalSealHelper.tryProcess(gadget, event);
            try {
                emu.grasscutter.game.entity.gadget.GatherInteractHelper.tryUnlockElementalFlora(
                        gadget, event.getAttackElementType());
            } catch (Throwable ignored) {
            }
        }
        getScene()
                .getScriptManager()
                .callEvent(
                        new ScriptArgs(
                                        this.getGroupId(),
                                        EVENT_SPECIFIC_GADGET_HP_CHANGE,
                                        getConfigId(),
                                        getGadgetId())
                                .setSourceEntityId(getId())
                                .setParam3(
                                        (int)
                                                this.getFightProperty(
                                                        FightProperty.FIGHT_PROP_CUR_HP))
                                .setEventSource(getConfigId()));

        var challenge = getScene().getChallenge();
        if (challenge != null && this instanceof EntityGadget gadget) {
            challenge.onGadgetDamage(gadget);
        }
    }

    // The three ballistas are created before their group and config IDs are assigned.
    private boolean isTurningPointBallista() {
        return getGadgetId() == 72000007 && getScene() != null && getScene().getId() == 1051;
    }

    private boolean isTowerMonolith() {
        // These two Mamolu variants share the invincible overworld gadget template.
        if (getGadgetId() != 70350450 && getGadgetId() != 70350035) return false;
        var dungeon = getScene().getDungeonManager();
        return dungeon != null && dungeon.isTowerDungeon();
    }

    @Override
    public void damage(float amount, int killerId, ElementType attackType,
            PropChangeReason propChangeReason, ChangHpReason changeHpReason) {
        if (isTurningPointBallista()) {
            if (!(getScene().getChallenge() instanceof TurningPointDefense defense)
                    || !defense.isDefending(this)) return;
            var attacker = getScene().getEntityById(killerId);
            if (attacker instanceof EntityClientGadget projectile)
                attacker = getScene().getEntityById(projectile.getOriginalOwnerEntityId());
            if (!(attacker instanceof EntityMonster)) return;
        } else if (isTowerMonolith()) {
            var challenge = getScene().getChallenge();
            if (challenge == null || !challenge.inProgress() || challenge.getGuardEntity() != this)
                return;
            var attacker = getScene().getEntityById(killerId);
            if (attacker instanceof EntityClientGadget projectile) {
                attacker = getScene().getEntityById(projectile.getOriginalOwnerEntityId());
            }
            if (attacker instanceof EntityAvatar) return;
        }
        super.damage(amount, killerId, attackType, propChangeReason, changeHpReason);
    }

    protected void fillFightProps(ConfigEntityGadget configGadget) {
        if (configGadget == null || configGadget.getCombat() == null) {
            return;
        }
        var combatData = configGadget.getCombat();
        var combatProperties = combatData.getProperty();

        var targetHp = combatProperties.getHP();
        setFightProperty(FightProperty.FIGHT_PROP_MAX_HP, targetHp);
        setFightProperty(FightProperty.FIGHT_PROP_BASE_HP, targetHp);
        if (combatProperties.isInvincible() && !isTowerMonolith() && !isTurningPointBallista()) {
            targetHp = Float.POSITIVE_INFINITY;
        }
        setFightProperty(FightProperty.FIGHT_PROP_CUR_HP, targetHp);

        var atk = combatProperties.getAttack();
        setFightProperty(FightProperty.FIGHT_PROP_BASE_ATTACK, atk);
        setFightProperty(FightProperty.FIGHT_PROP_CUR_ATTACK, atk);

        var def = combatProperties.getDefence();
        setFightProperty(FightProperty.FIGHT_PROP_BASE_DEFENSE, def);
        setFightProperty(FightProperty.FIGHT_PROP_CUR_DEFENSE, def);

        setLockHP(combatProperties.isLockHP());
    }
}
