package emu.grasscutter.game.entity;

import static emu.grasscutter.scripts.constants.EventType.EVENT_SPECIFIC_MONSTER_HP_CHANGE;

import emu.grasscutter.data.GameData;
import emu.grasscutter.data.binout.config.ConfigEntityMonster;
import emu.grasscutter.data.common.PropGrowCurve;
import emu.grasscutter.data.excels.EnvAnimalGatherConfigData;
import emu.grasscutter.data.excels.monster.*;
import emu.grasscutter.game.dungeons.DomainDungeonHelper;
import emu.grasscutter.game.dungeons.ShogunTransformation;
import emu.grasscutter.game.dungeons.NarwhalDevour;
import emu.grasscutter.game.world.AzhdahaCombatStartHelper;
import emu.grasscutter.game.world.SignoraCombatStartHelper;
import emu.grasscutter.game.dungeons.enums.DungeonPassConditionType;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.*;
import emu.grasscutter.game.quest.enums.QuestContent;
import emu.grasscutter.game.world.*;
import emu.grasscutter.net.proto.AbilitySyncStateInfoOuterClass.AbilitySyncStateInfo;
import emu.grasscutter.net.proto.AnimatorParameterValueInfoOuterClass.AnimatorParameterValueInfo;
import emu.grasscutter.net.proto.AnimatorParameterValueInfoPairOuterClass.AnimatorParameterValueInfoPair;
import emu.grasscutter.net.proto.EntityAuthorityInfoOuterClass.EntityAuthorityInfo;
import emu.grasscutter.net.proto.EntityClientDataOuterClass.EntityClientData;
import emu.grasscutter.net.proto.EntityRendererChangedInfoOuterClass.EntityRendererChangedInfo;
import emu.grasscutter.net.proto.GadgetInteractReqOuterClass.GadgetInteractReq;
import emu.grasscutter.net.proto.MonsterBornTypeOuterClass.MonsterBornType;
import emu.grasscutter.net.proto.PropPairOuterClass.PropPair;
import emu.grasscutter.net.proto.ProtEntityTypeOuterClass.ProtEntityType;
import emu.grasscutter.net.proto.SceneEntityAiInfoOuterClass.SceneEntityAiInfo;
import emu.grasscutter.net.proto.SceneEntityInfoOuterClass.SceneEntityInfo;
import emu.grasscutter.net.proto.SceneMonsterInfoOuterClass.SceneMonsterInfo;
import emu.grasscutter.net.proto.SceneWeaponInfoOuterClass.SceneWeaponInfo;
import emu.grasscutter.net.proto.ServantInfoOuterClass.ServantInfo;
import emu.grasscutter.net.proto.VisionTypeOuterClass.VisionType;
import emu.grasscutter.scripts.constants.EventType;
import emu.grasscutter.scripts.data.*;
import emu.grasscutter.server.event.entity.EntityDamageEvent;
import emu.grasscutter.net.proto.AbilityInvokeArgumentOuterClass.AbilityInvokeArgument;
import emu.grasscutter.net.proto.AbilityInvokeEntryOuterClass.AbilityInvokeEntry;
import emu.grasscutter.net.proto.AbilityScalarValueEntryOuterClass.AbilityScalarValueEntry;
import emu.grasscutter.net.proto.AbilityStringOuterClass.AbilityString;
import emu.grasscutter.net.proto.WeeklyCombatTargetOuterClass.WeeklyCombatTarget;
import emu.grasscutter.server.packet.send.PacketAbilityInvocationsNotify;
import emu.grasscutter.net.proto.CombatInvokeEntryOuterClass.CombatInvokeEntry;
import emu.grasscutter.net.proto.CombatTypeArgumentOuterClass.CombatTypeArgument;
import emu.grasscutter.net.proto.ForwardTypeOuterClass.ForwardType;
import emu.grasscutter.net.proto.EvtSetAttackTargetInfoOuterClass.EvtSetAttackTargetInfo;
import emu.grasscutter.server.packet.send.PacketCombatInvocationsNotify;
import emu.grasscutter.server.packet.send.PacketEntityFightPropUpdateNotify;
import emu.grasscutter.server.packet.send.PacketLifeStateChangeNotify;
import emu.grasscutter.server.packet.send.PacketMonsterForceAlertNotify;
import emu.grasscutter.server.packet.send.PacketServerGlobalValueChangeNotify;
import emu.grasscutter.utils.helpers.ProtoHelper;
import it.unimi.dsi.fastutil.ints.Int2FloatOpenHashMap;
import java.util.*;
import java.util.ArrayList;
import javax.annotation.Nullable;
import lombok.*;

public class EntityMonster extends GameEntity {
    @Getter private final Int2FloatOpenHashMap fightProperties;

    @Getter private final Position position;

    @Getter private final Position rotation;

    @Getter private final MonsterData monsterData;
    @Getter @Setter private volatile emu.grasscutter.game.ability.AurousBlaze.Mark aurousBlaze;
    @Getter private final ConfigEntityMonster configEntityMonster;
    @Getter private final Position bornPos;
    @Getter private int level;
    private int blossomHp;
    @Getter private int blossomEnemyRolls = 1;
    private boolean legendFateRolled;

    /** Called from the same defeat path and recipient selection as normal monster drops. */
    public synchronized int rollLegendFate(java.util.random.RandomGenerator random) {
        if (legendFateRolled || isAlive() || isQuestEncounter()
                || !LocalLegends.isLegend(getScene(), monsterData)) return 0;
        legendFateRolled = true;
        int roll = random.nextInt(100);
        if (roll < 15) return 1;
        if (roll < 20) return 2;
        return roll == 20 ? 3 : 0;
    }

    private static boolean combatDomain(Scene scene) {
        var manager = scene.getDungeonManager();
        if (manager == null || manager.getDungeonData() == null || manager.isTowerDungeon()) return false;
        return switch (manager.getDungeonData().getType()) {
            case DUNGEON_DAILY_FIGHT, DUNGEON_WEEKLY_FIGHT, DUNGEON_FIGHT, DUNGEON_BOSS,
                    DUNGEON_ELEMENT_CHALLENGE -> true;
            default -> false;
        };
    }

    private static boolean farmingDomain(Scene scene) {
        var manager = scene.getDungeonManager();
        if (manager == null || manager.getDungeonData() == null || manager.isTowerDungeon()) return false;
        var dungeon = manager.getDungeonData();
        return dungeon.getType() == emu.grasscutter.game.dungeons.enums.DungeonType.DUNGEON_DAILY_FIGHT
                && switch (dungeon.getSubType()) {
                    case DUNGEON_SUB_TALENT, DUNGEON_SUB_WEAPON, DUNGEON_SUB_RELIQUARY -> true;
                    default -> false;
                };
    }

    public int getEnemyMaterialRolls() {
        return blossomHp == 0 ? 1 : 3;
    }

    public void applyBlossom(emu.grasscutter.game.reward.BlossomTier tier) {
        if (blossomHp != 0) return;
        level += tier.levelBonus();
        blossomHp = tier.hp();
        blossomEnemyRolls = tier.enemyRolls();
        recalcStats();
    }
    @Getter private EntityWeapon weaponEntity;
    @Getter private Map<Integer, EntityMonster> summonTagMap;
    @Getter @Setter private int summonedTag;
    @Getter @Setter private int ownerEntityId;
    @Setter private int summonAttackTargetId;
    private AzhdahaCombatStartHelper.Seal openingSeal;
    private boolean shogunInShieldPhase;
    private boolean falseMoonAlertSent;
    private boolean moonwitherShadeAlertSent;

    private boolean apepIntroSent;
    private int metatronTarget;
    private WanderingTideEntrance metatronEntrance;
    @Getter @Setter private boolean tideSpace;

    public WanderingTideEntrance metatronEntrance() {
        if (metatronEntrance == null) metatronEntrance = new WanderingTideEntrance();
        return metatronEntrance;
    }

    public boolean isWeeklyMetatron() {
        return getGroupId() == 220412001 && getConfigId() == 1001
                && getMonsterId() == 29170103 && getScene().getId() == 20412;
    }

    private EntityAvatar metatronPrey() {
        var host = getScene().getHost();
        if (host == null || host.getScene() != getScene()) return null;
        var avatar = host.getTeamManager().getCurrentAvatarEntity();
        return avatar != null && avatar.isAlive()
                && avatar.getPosition().computeDistance(getPosition()) <= 40f ? avatar : null;
    }

    private void startMetatronCombat() {
        if (!isWeeklyMetatron() || !isAlive() || metatronEntrance().pending(this)) return;
        var scene = getScene();
        var avatar = metatronPrey();
        if (avatar == null || scene.getHost().getSceneLoadState() != Player.SceneLoadState.LOADED
                || scene.getEntityById(avatar.getId()) != avatar) return;
        // Let co-op AI handle changes of aggro after the initial alert.
        if (metatronTarget == avatar.getId() || (metatronTarget != 0 && scene.getPlayerCount() > 1))
            return;
        if (metatronTarget == 0) scene.broadcastPacket(new PacketMonsterForceAlertNotify(getId()));
        metatronTarget = avatar.getId();
        var target = EvtSetAttackTargetInfo.newBuilder()
                .setEntityId(getId()).setAttackTargetId(metatronTarget).build();
        scene.broadcastPacket(new PacketCombatInvocationsNotify(CombatInvokeEntry.newBuilder()
                .setArgumentType(CombatTypeArgument.CombatTypeArgument_COMBAT_SET_ATTACK_TARGET)
                .setForwardType(ForwardType.ForwardType_FORWARD_TO_ALL)
                .setCombatData(target.toByteString()).build()));
    }

    private boolean isWeeklyApepOpening() {
        return getGroupId() == 220179001 && getConfigId() == 1028
                && getMonsterId() == 29080103 && getScene().getId() == 20179;
    }

    private void alertApepOnApproach() {
        if (apepIntroSent || !isWeeklyApepOpening() || !isAlive()) return;
        // The Stage1_Alert camera only plays within 25 m. Never force it on scene load.
        if (!playerOnBattle.isEmpty()) {
            apepIntroSent = true;
            return;
        }
        for (var player : getScene().getPlayers()) {
            if (player.getSceneLoadState() == Player.SceneLoadState.LOADED
                    && player.getPosition().computeDistance(getPosition()) <= 23f) {
                apepIntroSent = true;
                getScene().broadcastPacket(new PacketMonsterForceAlertNotify(getId()));
                break;
            }
        }
    }

    @Override
    public void onAbilityValueUpdate() {
        if (getMonsterId() != 29080201 || getGroupId() != 220179001 || getScene().getId() != 20179
                || getConfigId() < 1041 || getConfigId() > 1044 || !isAlive()) return;

        // TriggerTaunt only selects prey. SwallowTarget marks the actual consumption.
        // The filtered KillSelf action handles gadgets, so retire this Karna here
        // without crediting the player for a kill or advancing cleansing progress.
        if (getGlobalAbilityValues().getOrDefault(
                "_MONSTER_Apep_Underling_SeedOfAshura_SwallowTarget", 0f) != 1f) return;
        var scene = getScene();
        synchronized (scene) {
            if (scene.getEntityById(getId()) != this
                    || !(scene.getEntityByConfigId(1045, getGroupId()) instanceof EntityMonster predator)
                    || predator.getMonsterId() != 29080301 || !predator.isAlive()) return;

            // VISION_DIE by itself leaves a full-HP copy on the client.
            setFightProperty(FightProperty.FIGHT_PROP_CUR_HP, 0f);
            setDead(true);
            scene.broadcastPacket(new PacketEntityFightPropUpdateNotify(this, FightProperty.FIGHT_PROP_CUR_HP));
            scene.broadcastPacket(new PacketLifeStateChangeNotify(predator, this, LifeState.LIFE_DEAD));
            scene.removeEntity(this, VisionType.VisionType_VISION_REMOVE);
        }
    }

    private int apepAttackTarget() {
        if (getGroupId() != 220179001 || getScene().getId() != 20179) return 0;
        // Ashura's command position follows its prey. Keep the player as its combat
        // target so it can chase them when Swallow switches it to Rage Mode.
        if (getMonsterId() == 29080301 && getConfigId() == 1045) {
            var host = getScene().getHost();
            if (host == null || host.getScene() != getScene()) return 0;
            var avatar = host.getTeamManager().getCurrentAvatarEntity();
            return avatar != null && avatar.isAlive() ? avatar.getId() : 0;
        }
        // Karna attacks the Heart; Shiva must approach it before it can detonate.
        if (getMonsterId() != 29080201 && getMonsterId() != 29080601) return 0;
        var heart = getScene().getEntityByConfigId(1001, getGroupId());
        return heart instanceof EntityGadget gadget && gadget.getGadgetId() == 70291046
                ? heart.getId() : 0;
    }

    public boolean isWeeklyApepFinalGuardian() {
        return getScene().getId() == 20179 && getGroupId() == 220179002
                && getConfigId() == 1029 && getMonsterId() == 29080104;
    }

    private boolean isMoonwitherShade() {
        return getGroupId() == 220335001 && getEntityTypeId() == 29130302;
    }

    private void alertMoonwitherShade() {
        if (!isMoonwitherShade() || moonwitherShadeAlertSent) return;
        var scene = getScene();
        var inRealm = scene.getPlayers().stream().anyMatch(player ->
                player.getSceneLoadState() == Player.SceneLoadState.LOADED
                        && player.getPosition().computeDistance(getPosition()) <= 40);
        if (!inRealm) return;
        moonwitherShadeAlertSent = true;
        scene.broadcastPacket(new PacketMonsterForceAlertNotify(getId()));
    }
    private volatile int reportedFalseMoonTarget;
    private int lastFalseMoonTarget;
    private int nextFalseMoonTargetCheck;

    public void reportFalseMoonTarget(int targetId) {
        reportedFalseMoonTarget = targetId;
    }

    private void refreshFalseMoonTarget(int sceneSeconds) {
        if (!falseMoonAlertSent || getScene().getPlayerCount() != 1) return;
        var host = getScene().getHost();
        if (host == null || host.getScene() != getScene()) return;
        var avatar = host.getTeamManager().getCurrentAvatarEntity();
        // The flower field is a separate arena; let the shades fight there.
        if (avatar == null || !avatar.isAlive()
                || avatar.getPosition().computeDistance(getPosition()) > 60) {
            reportedFalseMoonTarget = 0;
            lastFalseMoonTarget = 0;
            return;
        }
        int id = avatar.getId();
        if (id == reportedFalseMoonTarget
                || (id == lastFalseMoonTarget && sceneSeconds < nextFalseMoonTargetCheck)) return;
        lastFalseMoonTarget = id;
        nextFalseMoonTargetCheck = sceneSeconds + 5;
        // Target selection also requires a battle marker on the candidate avatar.
        var key = "_DOTORRE_MOON_BATTLE_TARGET";
        var marker = AbilityScalarValueEntry.newBuilder()
                .setKey(AbilityString.newBuilder().setStr(key))
                .setFloatValue(1f).build();
        host.sendPacket(new PacketAbilityInvocationsNotify(AbilityInvokeEntry.newBuilder()
                .setEntityId(id)
                .setArgumentType(AbilityInvokeArgument.AbilityInvokeArgument_ABILITY_META_GLOBAL_FLOAT_VALUE)
                .setForwardType(ForwardType.ForwardType_FORWARD_TO_ALL)
                .setAbilityData(marker.toByteString()).build()));
        var data = WeeklyCombatTarget.newBuilder().setAttackerId(getId())
                .setTargetId(id).setTargetIndex(9999).build();
        host.sendPacket(new PacketCombatInvocationsNotify(CombatInvokeEntry.newBuilder()
                .setArgumentType(CombatTypeArgument.CombatTypeArgument_COMBAT_SET_ATTACK_TARGET)
                .setForwardType(ForwardType.ForwardType_FORWARD_TO_ALL)
                .setCombatData(data.toByteString()).build()));
    }

    private boolean isFalseMoonDoctor() {
        return getGroupId() == 220335001 && getConfigId() == 1001;
    }

    private void startFalseMoonCombat() {
        if (falseMoonAlertSent || !isFalseMoonDoctor() || !isAlive()) return;
        var host = getScene().getHost();
        if (host == null || host.getScene() != getScene()
                || host.getSceneLoadState() != Player.SceneLoadState.LOADED) return;
        falseMoonAlertSent = true;
        var scene = getScene();
        // The client observes Stop_AI changes only after the actor has initialized.
        var key = "SGV_Monster_Dotorre_Stop_AI";
        scene.broadcastPacket(new PacketServerGlobalValueChangeNotify(this, key, 1f));
        scene.broadcastPacket(new PacketServerGlobalValueChangeNotify(this, key, 0f));
        scene.broadcastPacket(new PacketMonsterForceAlertNotify(getId()));
        emu.grasscutter.Grasscutter.getLogger().info("Activated False Moon Doctor {}", getId());
    }

    public synchronized boolean enterShogunStun(float stage) {
        boolean refill = shogunInShieldPhase && stage == 3f;
        shogunInShieldPhase = stage == 2f;
        return refill;
    }

    private int completedInfusions;
    private int infusionModifier = -1;
    private int infusionCameraModifier = -1;
    private boolean cameraSawIdle;
    private boolean finalExitConfirmed;
    private final Map<Integer, Integer> finalAvatarProtection = new HashMap<>();

    public synchronized void trackFinalAvatarProtection(int avatarId, int modifierId) {
        if (completedInfusions == 1 && !finalExitConfirmed) finalAvatarProtection.put(avatarId, modifierId);
    }

    public synchronized void removeFinalAvatarProtection(int avatarId, int modifierId) {
        if (finalAvatarProtection.remove(avatarId, modifierId)) confirmCameraExit();
    }

    private void confirmCameraExit() {
        if (completedInfusions == 1 || completedInfusions == 2) finalExitConfirmed = true;
        if (completedInfusions < 2) finishInfusion();
        else infusionCameraModifier = -1;
    }
    private boolean firstSwitchRequested;
    private boolean finalSwitchRequested;

    public synchronized void checkInfusionThreshold(float hp, float maxHp) {
        if (completedInfusions == 0 && !firstSwitchRequested && maxHp > 0 && hp <= maxHp * 0.75f) {
            firstSwitchRequested = true;
            if (infusionModifier < 0 && infusionCameraModifier < 0) AzhdahaCombatStartHelper.enterFirstSwitch(this);
        }
        if (completedInfusions == 1 && infusionModifier < 0 && !finalSwitchRequested
                && maxHp > 0 && hp <= maxHp * 0.45f) {
            finalSwitchRequested = true;
            AzhdahaCombatStartHelper.enterFinalSwitch(this);
        }
    }

    public synchronized void beginInfusion(int number, int modifierId) {
        if (number == completedInfusions + 1) infusionModifier = modifierId;
    }

    public synchronized void beginInfusionCamera(int number, int modifierId) {
        if (number == completedInfusions + 1 || (number == 2 && completedInfusions == 2 && !finalExitConfirmed)) {
            // A camera notification can arrive after the elemental modifier has already exited.
            infusionCameraModifier = modifierId;
        }
    }

    public synchronized void onInfusionCameraMotion(emu.grasscutter.net.proto.MotionStateOuterClass.MotionState motion) {
        if (infusionCameraModifier < 0) return;
        switch (motion) {
            case MotionState_MOTION_STANDBY, MotionState_MOTION_DANGER_STANDBY -> cameraSawIdle = true;
            case MotionState_MOTION_WALK, MotionState_MOTION_RUN, MotionState_MOTION_DASH,
                    MotionState_MOTION_DANGER_WALK, MotionState_MOTION_DANGER_RUN,
                    MotionState_MOTION_DANGER_DASH, MotionState_MOTION_JUMP -> {
                if (cameraSawIdle) confirmCameraExit();
            }
            default -> { }
        }
    }

    public synchronized void onActiveAvatarSkill() {
        if (infusionCameraModifier >= 0 && cameraSawIdle) {
            confirmCameraExit();
        } else if (completedInfusions == 0 && infusionCameraModifier < 0 && infusionModifier >= 0) {
            finishInfusion();
        }
    }

    public synchronized void onFirstSwitchExit() {
        if (completedInfusions == 0) finishInfusion();
    }

    public synchronized void onBossCombatSkill(int skillId) {
        // The first infused Roar variants can run only in post-Switch01 pose 201.
        if (completedInfusions == 0 && firstSwitchRequested && (skillId == 1601 || skillId == 1611)) {
            finishInfusion();
        }
        // Only the native ElementSpring and ElementBurst skills require the final combat pose.
        // They provide an exit signal if the client omitted the entire Switch02 modifier pair.
        if (completedInfusions == 1 && finalSwitchRequested && infusionCameraModifier < 0
                && infusionModifier < 0
                && (skillId == 1201 || skillId == 1211 || skillId == 1401 || skillId == 1411)) {
            finishInfusion();
        }
    }

    public synchronized void endInfusion(int modifierId) {
        if (modifierId < 0) return;
        if (modifierId == infusionCameraModifier) {
            infusionCameraModifier = -1;
            confirmCameraExit();
        } else if (modifierId == infusionModifier) {
            infusionModifier = -1;
            if (infusionCameraModifier < 0) finishInfusion();
        }
    }

    private void finishInfusion() {
        cameraSawIdle = false;
        completedInfusions++;
        infusionCameraModifier = -1;
        infusionModifier = -1;
        emu.grasscutter.Grasscutter.getLogger().info(
                "Weekly Azhdaha {} finished infusion {}", getId(), completedInfusions);
        if (completedInfusions == 1) AzhdahaCombatStartHelper.finishFirstSwitch(this);
        else if (completedInfusions == 2) AzhdahaCombatStartHelper.finishFinalSwitch(this);
    }

    public synchronized boolean hasFinalInfusion() {
        return completedInfusions == 2;
    }

    public synchronized float limitInfusionDamage(float hp, float maxHp, float damage) {
        if (infusionModifier >= 0 || infusionCameraModifier >= 0
                || (completedInfusions == 1 && finalSwitchRequested)) return 0f;
        if (completedInfusions >= 2) return damage;
        // StageControl triggers at 75/45% and sets its Limbo floors at 65/35%.
        float floor = Math.max(1f, maxHp * (completedInfusions == 0 ? 0.65f : 0.35f));
        return Math.min(damage, Math.max(0f, hp - floor));
    }

    public synchronized AzhdahaCombatStartHelper.Seal openingSeal() {
        if (openingSeal == null) openingSeal = new AzhdahaCombatStartHelper.Seal();
        return openingSeal;
    }

    @Getter private final NarwhalDevour narwhalDevour;
    @Getter @Setter private int poseId;
    @Getter @Setter private int aiId = -1;

    @Getter private List<Player> playerOnBattle;
    @Nullable @Getter private SceneMonster metaMonster;

    public void setMetaMonster(SceneMonster monster) {
        boolean first = this.metaMonster == null && monster != null;
        this.metaMonster = monster;
        if (first && getScene().getId() == 20120 && getMonsterId() == 26080101) {
            initAbilities();
        }
    }

    /**
     * Set when gather reward was already granted via interact (avoid double drop on killEntity).
     */
    @Getter @Setter private boolean envGatherRewarded;

    private boolean commissionDeathReported;
    private boolean sideQuestDeathReported;
    @Getter @Setter private boolean goldenHousePhaseTransitionPending;

    public EntityMonster(
            Scene scene, MonsterData monsterData, Position pos, Position rot, int level) {
        super(scene);

        this.id = this.getWorld().getNextEntityId(EntityIdType.MONSTER);
        this.monsterData = monsterData;
        this.narwhalDevour = scene.getId() == 20199 && monsterData.getId() == 29090101
                ? new NarwhalDevour() : null;
        this.fightProperties = new Int2FloatOpenHashMap();
        this.position = new Position(pos);
        this.rotation = new Position(rot);
        this.bornPos = this.getPosition().clone();
        this.level = combatDomain(scene) ? level + 25 : LocalLegends.level(scene, monsterData, level);
        this.playerOnBattle = new ArrayList<>();
        this.summonTagMap = new HashMap<>();
        this.summonedTag = 0;
        this.ownerEntityId = 0;

        if (GameData.getMonsterMappingMap().containsKey(this.getMonsterId())) {
            this.configEntityMonster =
                    GameData.getMonsterConfigData()
                            .get(
                                    GameData.getMonsterMappingMap()
                                            .get(this.getMonsterId())
                                            .getMonsterJson());
        } else {
            this.configEntityMonster = null;
        }

        if (this.configEntityMonster != null
                && this.configEntityMonster.getCombat() != null
                && this.configEntityMonster.getCombat().getSummon() != null
                && this.configEntityMonster.getCombat().getSummon().getSummonTags() != null) {
            this.configEntityMonster
                    .getCombat()
                    .getSummon()
                    .getSummonTags()
                    .forEach(t -> this.summonTagMap.put(t.getSummonTag(), null));
        }

        // Monster weapon
        if (getMonsterWeaponId() > 0) {
            this.weaponEntity = new EntityWeapon(scene, getMonsterWeaponId());
            scene.getWeaponEntities().put(this.weaponEntity.getId(), this.weaponEntity);
            // this.weaponEntityId = getWorld().getNextEntityId(EntityIdType.WEAPON);
        }

        this.recalcStats();
        // Beisht's pre-add abilities depend on the head's scene metadata. The scene
        // loader assigns that after construction, before announcing the monster.
        if (scene.getId() != 20120 || getMonsterId() != 26080101) this.initAbilities();
    }

    private void addConfigAbility(String name) {
        var data = GameData.getAbilityData(name);
        if (data != null) {
            this.getWorld().getHost().getAbilityManager().addAbilityToEntity(this, data);
        }
    }

    @Override
    public void initAbilities() {
        // Affix abilities
        var optionalGroup =
                this.getScene().getLoadedGroups().stream()
                        .filter(g -> g.id == this.getGroupId())
                        .findAny();
        List<Integer> affixes = null;
        if (getScene().getId() == 20120 && getGroupId() == 220120001
                && getMonsterId() == 26080101 && metaMonster != null) {
            affixes = metaMonster.affix;
        } else if (optionalGroup.isPresent()) {
            var group = optionalGroup.get();

            var monster = group.monsters.get(getConfigId());
            if (monster != null) affixes = monster.affix;
        }

        if (monsterData != null) {
            // TODO: Research if group affixes goes first
            // Copied rather than appended to: affixes is the scene group's own list, shared by
            // every spawn from that group, so addAll here grew it on each respawn.
            if (affixes == null) affixes = monsterData.getAffix();
            else {
                affixes = new ArrayList<>(affixes);
                affixes.addAll(monsterData.getAffix());
            }
        }

        if (affixes != null) {
            for (var affixId : affixes) {
                var affix = GameData.getMonsterAffixDataMap().get(affixId.intValue());
                // An id the affix table does not carry, which a resource set is free to contain.
                if (affix == null || !affix.isPreAdd()) continue;

                // Add the ability
                for (var name : affix.getAbilityName()) {
                    this.addConfigAbility(name);
                }
            }
        }

        // TODO: Research if any monster is non humanoid
        for (var ability :
                GameData.getConfigGlobalCombat()
                        .getDefaultAbilities()
                        .getNonHumanoidMoveAbilities()) {
            this.addConfigAbility(ability);
        }

        if (this.configEntityMonster != null && this.configEntityMonster.getAbilities() != null) {
            for (var configAbilityData : this.configEntityMonster.getAbilities()) {
                String abilityName = configAbilityData.abilityName;
                this.addConfigAbility(abilityName);
            }
        }

        try {
            emu.grasscutter.game.world.EffigyCombatHelper.onMonsterInit(this);
        } catch (Throwable ignored) {
        }

        if (optionalGroup.isPresent()) {
            var group = optionalGroup.get();
            var monster = group.monsters.get(getConfigId());
            var eliteAbility =
                    GameData.getConfigGlobalCombat()
                            .getDefaultAbilities()
                            .getMonterEliteAbilityName();
            if (monster != null && monster.isElite && eliteAbility != null) {
                this.addConfigAbility(eliteAbility);
            }
        }

        if (affixes != null) {
            for (var affixId : affixes) {
                var affix = GameData.getMonsterAffixDataMap().get(affixId.intValue());
                // As above: an id the affix table does not carry.
                if (affix == null || affix.isPreAdd()) continue;

                // Add the ability
                for (var name : affix.getAbilityName()) {
                    this.addConfigAbility(name);
                }
            }
        }

        var levelEntityConfig = getScene().getSceneData().getLevelEntityConfig();
        var config = GameData.getConfigLevelEntityDataMap().get(levelEntityConfig);
        if (config == null) {
            return;
        }

        if (config.getMonsterAbilities() != null) {
            for (var monsterAbility : config.getMonsterAbilities()) {
                addConfigAbility(monsterAbility.abilityName);
            }
        }
    }

    @Override
    public int getEntityTypeId() {
        return getMonsterId();
    }

    public int getMonsterWeaponId() {
        return this.getMonsterData().getWeaponId();
    }

    private int getMonsterId() {
        return this.getMonsterData().getId();
    }

    public boolean dropsUnderwater() {
        if (isUnderwaterFontemer()) return true;
        // Recon, Nautilus and Frigate meks use Dive navigation in the 7.2 monster configs.
        return getScene().getId() == 3 && switch (getMonsterId()) {
            case 24060301, 24060302, 24065301, 24065302, 24060501, 24060502,
                    24065501, 24065502, 24060601, 24060602, 24065601, 24065602 -> true;
            default -> false;
        };
    }

    // Sea variants only. Land, fishing event and power-granting creatures have separate IDs.
    public boolean isUnderwaterFontemer() {
        return getScene().getId() == 3 && switch (getMonsterId()) {
            case 26151001, 26151002, 26151101, 26151102, 26152101, 26152201,
                    26153101, 26153102, 26154101, 26154102, 26154201, 26154202,
                    26155101, 26155201, 26155301, 26156101, 26156201, 26157101, 26157201,
                    26160101, 26160201, 26160301, 26162101, 26162201, 26162301,
                    26162401, 26162501 -> true;
            default -> false;
        };
    }

    @Override
    public boolean isAlive() {
        return this.getFightProperty(FightProperty.FIGHT_PROP_CUR_HP) > 0f;
    }

    @Override
    public void onInteract(Player player, GadgetInteractReq interactReq) {
        EnvAnimalGatherConfigData gatherData =
                GameData.getEnvAnimalGatherConfigDataMap().get(this.getMonsterData().getId());

        if (gatherData == null) {
            return;
        }

        // Reward once, and only once the item is in the bag.
        if (this.envGatherRewarded
                || !player.getInventory()
                        .addItem(gatherData.getGatherItem(), ActionReason.SubfieldDrop)) {
            return;
        }
        this.envGatherRewarded = true;
        player.onGadgetInteracted(interactReq.getGadgetId());

        this.getScene().killEntity(this);
    }

    // Some 7.2 client-only phases never deliver their matching modifier removal.
    // Preserve short immunity windows. Only recover after a hit has been blocked.
    private int protectionSince = -1;

    public boolean staleLegendProtection(boolean blocked) {
        if (!blocked) {
            protectionSince = -1;
            return false;
        }
        // Kenki's RemoveLimboForSure normally releases StateInitial after ten seconds.
        // Only recover a missing phase transition, never a different shield or HP lock.
        boolean kenkiPhase = isLimbo() && getLimboHpThreshold() == 0.7f
                && !isModifierInvincible() && !isLockHP() && WorldBossSpawnHelper.isTowerKenki(this);
        if (!kenkiPhase && !LocalLegends.isLegend(getScene(), monsterData)) {
            protectionSince = -1;
            return false;
        }
        int now = getScene().getSceneTime();
        if (protectionSince < 0) protectionSince = now;
        return now - protectionSince >= (getMonsterId() == 25133801 ? 3000 : 10000);
    }

    @Override
    public void onTick(int sceneTime) {
        if (!isModifierInvincible() && !isLockHP() && !isLimbo()) protectionSince = -1;
        super.onTick(sceneTime);
        if (getGroupId() == 220120001) {
            if (emu.grasscutter.game.dungeons.BeishtDefeat.check(this)) return;
            emu.grasscutter.game.dungeons.BeishtArena.correctLanding(this);
        }
        var mark = aurousBlaze;
        if (mark != null) mark.tick(this, getScene().getSceneTime());
        startFalseMoonCombat();
        startMetatronCombat();
        alertMoonwitherShade();
        alertApepOnApproach();
        if (isFalseMoonDoctor()) refreshFalseMoonTarget(sceneTime);
        emu.grasscutter.game.dungeons.DoctorCastWall.onTick(this);
        if (emu.grasscutter.game.dungeons.TrounceDefeat.checkDoctor(this)) return;
        emu.grasscutter.game.dungeons.TrounceDefeat.checkChessPair(this);


        try {
            emu.grasscutter.game.world.EffigyCombatHelper.onMonsterTick(this);
        } catch (Throwable ignored) {
        }

        // Lua event
        getScene()
                .getScriptManager()
                .callEvent(
                        new ScriptArgs(
                                this.getGroupId(),
                                EventType.EVENT_ANY_MONSTER_LIVE,
                                this.getConfigId()));
    }

    @Override
    public void damage(float amount, int killerId, ElementType attackType) {
        // Get HP before damage.
        float hpBeforeDamage = this.getFightProperty(FightProperty.FIGHT_PROP_CUR_HP);

        try {
            if (emu.grasscutter.game.world.EffigyCombatHelper.tryInterceptDamage(this, amount)) {
                return;
            }
        } catch (Throwable ignored) {
        }

        // Apply damage.
        super.damage(amount, killerId, attackType);

        // Get HP after damage.
        float hpAfterDamage = this.getFightProperty(FightProperty.FIGHT_PROP_CUR_HP);
        if (hpAfterDamage < hpBeforeDamage) {
            emu.grasscutter.game.world.KnuckleDuckleCombat.afterDeviceDamage(this, killerId);
        }

        emu.grasscutter.game.quest.LiyueGoldenHouseCombatSupport.afterDamage(
                this, hpBeforeDamage, amount, killerId);

        // Invoke energy drop logic.
        for (Player player : this.getScene().getPlayers()) {
            player.getEnergyManager().handleMonsterEnergyDrop(this, hpBeforeDamage, hpAfterDamage);
        }
    }

    @Override
    public void runLuaCallbacks(EntityDamageEvent event) {
        super.runLuaCallbacks(event);
        getScene()
                .getScriptManager()
                .callEvent(
                        new ScriptArgs(
                                        this.getGroupId(),
                                        EVENT_SPECIFIC_MONSTER_HP_CHANGE,
                                        getConfigId(),
                                        monsterData.getId())
                                .setSourceEntityId(getId())
                                .setParam3(
                                        hpPercentage(
                                                this.getFightProperty(
                                                        FightProperty.FIGHT_PROP_CUR_HP),
                                                this.getFightProperty(
                                                        FightProperty.FIGHT_PROP_MAX_HP)))
                                .setEventSource(getConfigId()));
    }

    static int hpPercentage(float currentHp, float maxHp) {
        if (!Float.isFinite(currentHp) || !Float.isFinite(maxHp) || maxHp <= 0f) return 100;
        return (int) Math.max(0d, Math.min(100d, 100d * currentHp / maxHp));
    }

    public boolean isQuestEncounter() {
        return false;
    }

    @Override
    public void onDeath(int killerId) {
        emu.grasscutter.game.dungeons.DoctorCastWall.clear(this);
        super.onDeath(killerId); // Invoke super class's onDeath() method.
        if (isQuestEncounter()) return;
        emu.grasscutter.game.quest.NodKraiObjectives.onDeath(this);
        var scene = this.getScene();
        if (!sideQuestDeathReported && scene.getId() == 3 && scene.getHost() != null) {
            sideQuestDeathReported = true;
            try {
                scene.getHost().getReputation().killed(this);
                emu.grasscutter.game.entity.gadget.CrimsonAgates.onKill(this);
            } catch (RuntimeException error) {
                emu.grasscutter.Grasscutter.getLogger()
                        .warn("Side quest credit failed for monster {}", getMonsterId(), error);
            }
        }
        emu.grasscutter.game.world.RegionalCampChests.onDeath(this);
        try {
            emu.grasscutter.game.world.EffigyCombatHelper.onMonsterDeath(this);
        } catch (Throwable ignored) {
        }
        // The reward flower belongs to the monster's actual death. Handle it before
        // unrelated Lua/challenge callbacks, which may fail and abort death processing.
        try {
            emu.grasscutter.game.world.WorldBossSpawnHelper.onWorldBossKilled(this);
        } catch (Throwable t) {
            emu.grasscutter.Grasscutter.getLogger()
                    .error(
                            "World boss death handling failed scene={} group={} cfg={} monster={}",
                            scene.getId(),
                            getGroupId(),
                            getConfigId(),
                            getEntityTypeId(),
                            t);
        }
        var challenge = Optional.ofNullable(scene.getChallenge());
        var scriptManager = scene.getScriptManager();

        Optional.ofNullable(this.getSpawnEntry()).ifPresent(scene.getDeadSpawnedEntities()::add);

        // first set the challenge data
        challenge.ifPresent(c -> c.onMonsterDeath(this));

        if (scene.getBlossomManager() != null
                && scene.getBlossomManager().isNativeCampGroup(this.getGroupId())) {
            emu.grasscutter.Grasscutter.getLogger()
                    .info(
                            "Ley-line monster death scene={} group={} config={} deathTriggers={}",
                            scene.getId(),
                            this.getGroupId(),
                            this.getConfigId(),
                            scriptManager
                                    .getTriggersByEvent(EventType.EVENT_ANY_MONSTER_DIE)
                                    .stream()
                                    .filter(trigger ->
                                            trigger.getCurrentGroup().id == this.getGroupId())
                                    .count());
        }
        try {
            OpenWorldSpawnHelper.onMonsterKilled(this);
        } catch (Throwable ignored) {
            // Open-world cooldown persistence must not interrupt death processing.
        }
        if (this.getGroupId() > 0
                && (scriptManager.isInit()
                        || (scene.getBlossomManager() != null
                                && scene.getBlossomManager().isNativeCampGroup(this.getGroupId())
                                && scriptManager.getGroupInstanceById(this.getGroupId())
                                        != null))) {
            Optional.ofNullable(scriptManager.getScriptMonsterSpawnService())
                    .ifPresent(s -> s.onMonsterDead(this));

            // Ensure each EVENT_ANY_MONSTER_DIE runs to completion.
            // Multiple such events firing at the same time may cause
            // the same lua trigger to fire multiple times, when it
            // should happen only once.
            var future =
                    scriptManager.callEvent(
                            new ScriptArgs(
                                            this.getGroupId(),
                                            EventType.EVENT_ANY_MONSTER_DIE,
                                            this.getConfigId())
                                    .setTargetEntityId(this.getId()));
            try {
                // Trial and Withering actions can kill another entity in their own FIFO. Waiting for
                // that nested event here would block both the action and all later retries.
                if (getMetaMonster() == null || getMetaMonster().group == null
                        || !(getMetaMonster().group.timeTrial
                                || emu.grasscutter.scripts.SumeruScripts.sequenced(getMetaMonster().group))
                        || !emu.grasscutter.scripts.ScriptLoader.getScriptLib()
                                .isExecuting(getMetaMonster().group)) future.get();
            } catch (Exception e) {
                e.printStackTrace();
            }
        }
        // Commission progress lives with the world host, once per monster.
        var host = scene.getWorld().getHost();
        if (!commissionDeathReported && host != null && host.getDailyTaskManager() != null) {
            commissionDeathReported = true;
            host.getDailyTaskManager().onMonsterDeath(scene, getGroupId(), getPosition());
        }
        // The open-world Wolf of the North uses a scene group instead of a
        // weekly boss dungeon. Mission 73020 identifies this group/config pair.
        for (var member : scene.getPlayers()) {
            var pass = member.getBattlePassManager();
            if (pass == null) continue;
            pass.triggerMission(WatcherTriggerType.TRIGGER_MONSTER_DIE, getMonsterId(), 1);
            if (getGroupId() == 133002259 && getConfigId() == 954) {
                pass.triggerMission(WatcherTriggerType.TRIGGER_WEEKLY_BOSS_KILL);
            }
        }

        scene.getPlayers()
                .forEach(p ->
                        p.getQuestManager()
                                .queueEvent(
                                        QuestContent.QUEST_CONTENT_MONSTER_DIE,
                                        this.getMonsterId()));
        scene.getPlayers()
                .forEach(p ->
                        p.getQuestManager()
                                .queueEvent(
                                        QuestContent.QUEST_CONTENT_KILL_MONSTER,
                                        this.getMonsterId()));
        scene.getPlayers()
                .forEach(p ->
                        p.getQuestManager()
                                .queueEvent(
                                        QuestContent.QUEST_CONTENT_CLEAR_GROUP_MONSTER,
                                        this.getGroupId()));

        SceneGroupInstance groupInstance =
                scene.getScriptManager().getGroupInstanceById(this.getGroupId());
        if (groupInstance != null && metaMonster != null)
            groupInstance.getDeadEntities().add(metaMonster.config_id);

        scene.triggerDungeonEvent(
                DungeonPassConditionType.DUNGEON_COND_KILL_GROUP_MONSTER, this.getGroupId());
        scene.triggerDungeonEvent(
                DungeonPassConditionType.DUNGEON_COND_KILL_TYPE_MONSTER,
                this.getMonsterData().getType().getValue());
        scene.triggerDungeonEvent(
                DungeonPassConditionType.DUNGEON_COND_KILL_MONSTER, this.getMonsterId());

        // If this entity spawned servants, kill those too.
        if (emu.grasscutter.game.world.WorldBossSpawnHelper.isKnuckleArenaBoss(this)) {
            emu.grasscutter.game.world.KnuckleDuckleCombat.clearDevices(this);
        } else {
            summonTagMap.values().stream()
                    .filter(Objects::nonNull)
                    .forEach(entity -> scene.killEntity(entity, killerId));
        }
        try {
            emu.grasscutter.game.world.AndriusTrialStartHelper.onBossKilled(this);
        } catch (Throwable ignored) {
        }
        try {
            InvestigationSpawnHelper.markKilled(this);
        } catch (Throwable ignored) {
        }
    }

    public void recalcStats() {
        // Monster data
        MonsterData data = this.getMonsterData();

        // Get hp percent, set to 100% if none
        float hpPercent =
                this.getFightProperty(FightProperty.FIGHT_PROP_MAX_HP) <= 0
                        ? 1f
                        : this.getFightProperty(FightProperty.FIGHT_PROP_CUR_HP)
                                / this.getFightProperty(FightProperty.FIGHT_PROP_MAX_HP);

        // Clear properties
        this.getFightProperties().clear();

        // Base stats
        MonsterData.definedFightProperties.forEach(
                prop -> this.setFightProperty(prop, data.getFightProperty(prop)));

        // Level curve. Resource rows may omit the grow curves entirely.
        MonsterCurveData curve = GameData.getMonsterCurveDataMap().get(this.getLevel());
        var growCurves = data.getPropGrowCurves();
        if (curve != null && growCurves != null) {
            for (PropGrowCurve growCurve : growCurves) {
                FightProperty prop = FightProperty.getPropByName(growCurve.getType());
                this.setFightProperty(
                        prop,
                        this.getFightProperty(prop)
                                * curve.getMultByProp(growCurve.getGrowCurve()));
            }
        }

        // Scale the freshly calculated base once, before deriving max HP and restoring HP ratio.
        float legendHp = LocalLegends.hpMultiplier(getScene(), data);
        if (legendHp != 1f) {
            setFightProperty(FightProperty.FIGHT_PROP_BASE_HP,
                    getFightProperty(FightProperty.FIGHT_PROP_BASE_HP) * legendHp);
        }

        // Set % stats
        FightProperty.forEachCompoundProperty(c ->
                this.setFightProperty(
                        c.getResult(),
                        this.getFightProperty(c.getFlat())
                                + (this.getFightProperty(c.getBase())
                                        * (1f + this.getFightProperty(c.getPercent())))));

        var dungeonManager = getScene().getDungeonManager();
        if (dungeonManager != null && dungeonManager.isTowerDungeon()) {
            // Monsters can be constructed before a player joins the scene.
            var players = getScene().getPlayers();
            var towerManager = players.isEmpty() ? null : players.getFirst().getTowerManager();
            int floor = towerManager == null ? 0 : towerManager.getCurrentFloorNumber();
            float floorMultiplier = 1f;
            if (floor >= 12) {
                floorMultiplier = 5f;
            } else if (floor >= 9) {
                floorMultiplier = 4f;
            } else if (floor >= 8) {
                floorMultiplier = 2f;
            } else if (floor >= 3) {
                floorMultiplier = 1.5f;
            }

            this.setFightProperty(
                    FightProperty.FIGHT_PROP_MAX_HP,
                    this.getFightProperty(FightProperty.FIGHT_PROP_MAX_HP)
                            * floorMultiplier
                            * 5f);
        }

        boolean overworld = getScene().getSceneType() == SceneType.SCENE_WORLD;
        boolean weeklyBoss =
                dungeonManager != null
                        && dungeonManager.getDungeonData() != null
                        && dungeonManager.getDungeonData().getType()
                                == emu.grasscutter.game.dungeons.enums.DungeonType.DUNGEON_BOSS;
        // All spawn paths have resolved the level and applied its curve at this point.
        float multiplier = 1f;
        // The six beacon attackers are tagged MONSTER_BOSS in 7.3.
        boolean beaconAttacker = getScene().getId() == 20412 && data.getId() == 29170401;
        if (blossomHp != 0) {
            multiplier = blossomHp;
        } else if (farmingDomain(getScene())) {
            multiplier = 5f;
        } else if ((overworld || weeklyBoss) && !beaconAttacker && data.getType() == MonsterType.MONSTER_BOSS) {
            multiplier = WorldBossSpawnHelper.bossHpMultiplier(getWorld().getWorldLevel());
        } else if (overworld && dungeonManager == null && data.isRegularEnemy()) {
            multiplier = 5f;
        }
        if (multiplier != 1f) {
            setFightProperty(
                    FightProperty.FIGHT_PROP_BASE_HP,
                    getFightProperty(FightProperty.FIGHT_PROP_BASE_HP) * multiplier);
            setFightProperty(
                    FightProperty.FIGHT_PROP_MAX_HP,
                    getFightProperty(FightProperty.FIGHT_PROP_MAX_HP) * multiplier);
        }

        var mark = aurousBlaze;
        if (mark != null) mark.reduceDefense(this);

        // Set current hp
        this.setFightProperty(
                FightProperty.FIGHT_PROP_CUR_HP,
                this.getFightProperty(FightProperty.FIGHT_PROP_MAX_HP) * hpPercent);
    }

    @Override
    public SceneEntityInfo toProto() {
        var data = this.getMonsterData();

        // These encounters initialize the debut or transformation controls on the first alert.
        boolean signoraIntro = SignoraCombatStartHelper.hasWeeklyIntro(this);
        boolean apepIntro = isWeeklyApepOpening();
        boolean metatron = isWeeklyMetatron();
        boolean beisht = getScene().getId() == 20120 && getGroupId() == 220120001
                && getMonsterId() == 26080101 && metaMonster != null && metaMonster.affix != null;
        boolean needsFirstAlert = isUnderwaterFontemer() || apepIntro || signoraIntro || metatron
                || AzhdahaCombatStartHelper.hasWeeklyIntro(this)
                || ShogunTransformation.isWeeklyBoss(this)
                || isFalseMoonDoctor()
                || isMoonwitherShade()
                || (getGroupId() == 220214001 && getConfigId() == 1002);
        var aiInfo = SceneEntityAiInfo.newBuilder().setIsEnteredCombat(
                !needsFirstAlert || !playerOnBattle.isEmpty());
        int apepTarget = apepAttackTarget();
        var prey = metatron && !metatronEntrance().pending(this) ? metatronPrey() : null;
        if (prey != null) aiInfo.putAiThreatMap(prey.getId(), 1);
        if (apepTarget != 0) aiInfo.putAiThreatMap(apepTarget, 1);
        // The weekly Doctor and Beisht need a combat target when their controllers start.
        // Seed the arena host only on spawn. The client handles later target changes.
        EntityAvatar spawnTarget = null;
        if (isFalseMoonDoctor() || beisht) {
            var host = getScene().getHost();
            if (host != null && host.getScene() == getScene()) {
                spawnTarget = host.getTeamManager().getCurrentAvatarEntity();
                if (spawnTarget != null && spawnTarget.isAlive()) {
                    aiInfo.setIsEnteredCombat(true).putAiThreatMap(spawnTarget.getId(), 1);
                } else {
                    spawnTarget = null;
                }
            }
        }
        if (ownerEntityId != 0) {
            aiInfo.setServantInfo(ServantInfo.newBuilder().setMasterEntityId(ownerEntityId));
        }

        var abilityInfo = AbilitySyncStateInfo.newBuilder();
        ShogunTransformation.addSpawnState(this, abilityInfo);
        var authority =
                EntityAuthorityInfo.newBuilder()
                        .setAbilityInfo(abilityInfo)
                        .setRendererChangedInfo(EntityRendererChangedInfo.newBuilder())
                        .setAiInfo(aiInfo)
                        .setBornPos(this.getBornPos().toProto())
                        .build();

        var entityInfo =
                SceneEntityInfo.newBuilder()
                        .setEntityId(this.getId())
                        .setEntityType(ProtEntityType.ProtEntityType_PROT_ENTITY_MONSTER)
                        .setMotionInfo(this.getMotionInfo())
                        .addAnimatorParaList(AnimatorParameterValueInfoPair.newBuilder())
                        .setEntityClientData(EntityClientData.newBuilder())
                        .setEntityAuthorityInfo(authority)
                        .setLifeState(this.getLifeState().getValue());

        this.addAllFightPropsToEntityInfo(entityInfo);
        this.injectIntMotionInfo(entityInfo);

        entityInfo.addPropList(
                PropPair.newBuilder()
                        .setType(PlayerProperty.PROP_LEVEL.getId())
                        .setPropValue(
                                ProtoHelper.newPropValue(
                                        PlayerProperty.PROP_LEVEL, this.getLevel()))
                        .build());

        var monsterInfo =
                SceneMonsterInfo.newBuilder()
                        .setMonsterId(getMonsterId())
                        .setGroupId(this.getGroupId())
                        .setConfigId(this.getConfigId())
                        .addAllAffixList(data.getAffix())
                        .setAuthorityPeerId(this.getWorld().getHostPeerId())
                        .setPoseId(signoraIntro && getPoseId() == 0 ? 100 : getPoseId())
                        .setBlockId(DomainDungeonHelper.notifySceneId(this.getScene().getId()))
                        .setSummonedTag(this.summonedTag)
                        .setOwnerEntityId(this.ownerEntityId)
                        .setBornType(MonsterBornType.MonsterBornType_MONSTER_BORN_DEFAULT);
        // Tower waves omit the solo boss's authored overworld start pose.
        if (getPoseId() == 0 && WorldBossSpawnHelper.isTowerKenki(this)) {
            monsterInfo.setPoseId(1);
        }
        if (apepIntro && !apepIntroSent && playerOnBattle.isEmpty() && getPoseId() == 0) {
            monsterInfo.setPoseId(1);
        }
        if (apepTarget != 0) monsterInfo.setAttackTargetId(apepTarget);
        if (metatron) {
            monsterInfo.setInitPoseId(101).setPoseId(getPoseId() == 0 ? 101 : getPoseId());
            if (prey != null) monsterInfo.setAttackTargetId(prey.getId());
        }
        if (narwhalDevour != null && narwhalDevour.awaitingReturn()) {
            monsterInfo.setPoseId(301).setInitPoseId(301);
        }
        if (spawnTarget != null) {
            monsterInfo.setAttackTargetId(spawnTarget.getId()).setInitPoseId(getPoseId());
        }
        if (beisht) {
            // Center controls RoundStart and NextHead. Side heads start underwater.
            var affixes = new LinkedHashSet<>(metaMonster.affix);
            affixes.addAll(data.getAffix());
            monsterInfo.clearAffixList().addAllAffixList(affixes).setInitPoseId(metaMonster.pose_id);
        }
        if (summonAttackTargetId != 0 && getScene().getEntityById(summonAttackTargetId) instanceof EntityAvatar target
                && target.isAlive()) {
            monsterInfo.setAttackTargetId(summonAttackTargetId);
        }
        if (getMonsterId() == 29170401 && summonAttackTargetId != 0
                && getScene().getEntityById(summonAttackTargetId) instanceof EntityGadget vessel
                && vessel.isAlive() && vessel.getGadgetId() == 42917018
                && vessel.getOwner() instanceof EntityMonster master && master.isWeeklyMetatron()
                && master.getId() == ownerEntityId) {
            monsterInfo.setAttackTargetId(summonAttackTargetId);
        }
        summonTagMap.forEach((k, v) -> monsterInfo.putSummonTagMap(k, v == null ? 0 : 1));

        var names = MonsterNameResolver.resolve(data, this.metaMonster);
        monsterInfo.setTitleId(names.titleId()).setSpecialNameId(names.specialNameId());
        if (metatron) {
            // The shipped describe row still points at Ronova (253). The first
            // new 7.3 title and special-name pair share lab 254. Keep an explicit
            // two-line fallback for views using SceneEntityInfo.name.
            monsterInfo.setTitleId(254).setSpecialNameId(2027001);
            entityInfo.setName(WanderingTideEntrance.NAME + "\n" + WanderingTideEntrance.SUBTITLE);
        }
        // The two scriptless 7.3 encounters need the named boss display on every appearance.
        if (getScene().getId() == 3) {
            if (getGroupId() == WorldBossSpawnHelper.WAVEBINDER_GROUP && getMonsterId() == 25134601) {
                monsterInfo.setIsElite(true);
                entityInfo.setName("Wavebinder");
            } else if (getGroupId() == WorldBossSpawnHelper.SHELLSPINNER_GROUP && getMonsterId() == 26311001) {
                monsterInfo.setIsElite(true);
                entityInfo.setName("Chimeric Shellspinner");
            }
        }

        if (this.getMonsterWeaponId() > 0) {
            SceneWeaponInfo weaponInfo =
                    SceneWeaponInfo.newBuilder()
                            .setEntityId(
                                    this.getWeaponEntity() != null
                                            ? this.getWeaponEntity().getId()
                                            : 0)
                            .setGadgetId(this.getMonsterWeaponId())
                            .setAbilityInfo(AbilitySyncStateInfo.newBuilder())
                            .build();

            monsterInfo.addWeaponList(weaponInfo);
        }
        if (this.aiId != -1) {
            monsterInfo.setAiConfigId(aiId);
        }

        // Golden House starts with a form that lacks describeId. The client also
        // needs the entity name, even when the scripted special name is valid.
        if (getEntityTypeId() == 29030104 && getGroupId() == 220034001 && getConfigId() == 1001) {
            entityInfo.setName("Childe");
            if (metaMonster != null) monsterInfo.setMarkFlag(metaMonster.mark_flag);
            if (names.titleId() == 0 || names.specialNameId() == 0)
                monsterInfo.setTitleId(121).setSpecialNameId(2012101);
        }
        if (isWeeklyApepFinalGuardian()) {
            // The named boss bar is bound to the opening encounter slot. Only alias
            // the client view: death, dungeon credit and the blossom use 220179002/1029.
            monsterInfo.setGroupId(220179001).setConfigId(1028);
            monsterInfo.setTitleId(173).setSpecialNameId(2017301);
            // Stage3 starts with initial pose 11 and runs its attack set in pose 301.
            monsterInfo.setInitPoseId(11).setPoseId(getPoseId() == 0 ? 301 : getPoseId());
            entityInfo.clearAnimatorParaList().addAnimatorParaList(
                    AnimatorParameterValueInfoPair.newBuilder()
                            .setNameId(62766189) // Animator.StringToHash("Stage")
                            .setAnimatorPara(AnimatorParameterValueInfo.newBuilder().setIntVal(3)));
        }
        entityInfo.setMonster(monsterInfo);

        return entityInfo.build();
    }
}
