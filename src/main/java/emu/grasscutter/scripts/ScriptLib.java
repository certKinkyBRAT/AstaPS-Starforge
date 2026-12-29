package emu.grasscutter.scripts;

import static emu.grasscutter.GameConstants.ENTITY_ID_BIT_SHIFT;
import static emu.grasscutter.game.props.EnterReason.Lua;
import static emu.grasscutter.scripts.ScriptUtils.*;
import static emu.grasscutter.scripts.constants.GroupKillPolicy.*;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.game.quest.SumeruDream;
import emu.grasscutter.data.GameData;
import emu.grasscutter.game.activity.ActivityManager;
import emu.grasscutter.game.dungeons.DungeonManager;
import emu.grasscutter.game.dungeons.TrouncePhaseTags;
import emu.grasscutter.game.dungeons.challenge.CourseChallenge;
import emu.grasscutter.game.dungeons.challenge.DungeonChallenge;
import emu.grasscutter.game.dungeons.challenge.TurningPointDefense;
import emu.grasscutter.game.dungeons.challenge.ShogunTraining;
import emu.grasscutter.game.dungeons.challenge.enums.FatherChallengeProperty;
import emu.grasscutter.game.dungeons.challenge.factory.ChallengeFactory;
import emu.grasscutter.game.entity.*;
import emu.grasscutter.game.entity.gadget.GadgetWorktop;
import emu.grasscutter.game.entity.gadget.platform.*;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.*;
import emu.grasscutter.game.quest.LiyueCloudDungeonSupport;
import emu.grasscutter.game.quest.enums.*;
import emu.grasscutter.game.world.*;
import emu.grasscutter.game.world.data.TeleportProperties;
import emu.grasscutter.net.proto.EnterTypeOuterClass;
import emu.grasscutter.net.proto.VisionTypeOuterClass.VisionType;
import emu.grasscutter.scripts.constants.*;
import emu.grasscutter.scripts.data.*;
import emu.grasscutter.server.event.player.PlayerTeleportEvent.TeleportType;
import emu.grasscutter.server.packet.send.*;
import emu.grasscutter.server.packet.send.PacketSceneEntityAppearNotify;
import emu.grasscutter.server.packet.send.PacketSceneEntityDisappearNotify;
import emu.grasscutter.server.packet.send.PacketScenePlayerLocationNotify;
import io.netty.util.concurrent.FastThreadLocal;
import java.util.*;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import lombok.val;
import org.luaj.vm2.*;
import org.slf4j.*;

@SuppressWarnings("unused")
public class ScriptLib {
    public static final Logger logger = Grasscutter.getLogger();
    private final FastThreadLocal<SceneScriptManager> sceneScriptManager;
    private final FastThreadLocal<SceneGroup> currentGroup;
    private final FastThreadLocal<ScriptArgs> callParams;
    private final FastThreadLocal<GameEntity> currentEntity;

    public ScriptLib() {
        this.sceneScriptManager = new FastThreadLocal<>();
        this.currentGroup = new FastThreadLocal<>();
        this.callParams = new FastThreadLocal<>();
        this.currentEntity = new FastThreadLocal<>();
    }

    public void setSceneScriptManager(SceneScriptManager sceneScriptManager) {
        this.sceneScriptManager.set(sceneScriptManager);
    }

    public void removeSceneScriptManager() {
        this.sceneScriptManager.remove();
    }

    public SceneScriptManager getSceneScriptManager() {

        return Optional.of(sceneScriptManager.get()).get();
    }

    public int GetDungeonId() {
        SceneScriptManager manager = sceneScriptManager.getIfExists();
        if (manager == null || manager.getScene() == null) return 0;
        DungeonManager dungeonManager = manager.getScene().getDungeonManager();
        if (dungeonManager == null || dungeonManager.getDungeonData() == null) return 0;
        return dungeonManager.getDungeonData().getId();
    }

    private String printTable(LuaTable table) {
        StringBuilder sb = new StringBuilder();
        sb.append("{");
        for (var meta : table.keys()) {
            sb.append(meta).append(":").append(table.get(meta)).append(",");
        }
        sb.append("}");
        return sb.toString();
    }

    public void setCurrentGroup(SceneGroup currentGroup) {
        this.currentGroup.set(currentGroup);
    }

    public void setCurrentCallParams(ScriptArgs callArgs) {
        this.callParams.set(callArgs);
    }

    public boolean isExecuting(SceneGroup group) {
        return currentGroup.getIfExists() == group;
    }

    public Optional<SceneGroup> getCurrentGroup() {
        return Optional.of(this.currentGroup.get());
    }

    public void removeCurrentGroup() {
        this.currentGroup.remove();
    }

    public void setCurrentEntity(GameEntity currentGroup) {
        this.currentEntity.set(currentGroup);
    }

    public void removeCurrentEntity() {
        this.currentEntity.remove();
    }

    /** Entity callbacks need the same scene and group context as scene-script triggers. */
    public <T> T withEntityContext(GameEntity entity, Supplier<T> callback) {
        return withEntityContext(entity, null, callback);
    }

    /** The authored group supplies context when it is not in scene-block metadata. */
    public <T> T withEntityContext(
            GameEntity entity, SceneGroup authoredGroup, Supplier<T> callback) {
        var previousManager = sceneScriptManager.getIfExists();
        var previousGroup = currentGroup.getIfExists();
        var previousEntity = currentEntity.getIfExists();
        var manager = entity.getScene().getScriptManager();
        var instance = manager.getGroupInstanceById(entity.getGroupId());
        sceneScriptManager.set(manager);
        currentGroup.set(instance != null ? instance.getLuaGroup() : authoredGroup);
        currentEntity.set(entity);
        try {
            return callback.get();
        } finally {
            restoreContext(sceneScriptManager, previousManager);
            restoreContext(currentGroup, previousGroup);
            restoreContext(currentEntity, previousEntity);
        }
    }

    private static <T> void restoreContext(FastThreadLocal<T> context, T previous) {
        if (previous == null) context.remove();
        else context.set(previous);
    }

    public Optional<GameEntity> getCurrentEntity() {
        return Optional.of(this.currentEntity.get());
    }

    private GameEntity createGadget(int configId, SceneGroup group) {
        var gadget = group.gadgets.get(configId);
        // A GROUP_REFRESH event can race the native-camp loader. Check and publish
        // both creation paths under the same scene monitor to prevent duplicate flowers.
        synchronized (getSceneScriptManager().getScene()) {
            var entity = getSceneScriptManager().createGadget(group.id, group.block_id, gadget);
            if (entity == null) {
                logger.debug(
                        "[LUA] Create gadget skipped cid={} gid={} bid={}",
                        configId,
                        group.id,
                        group.block_id);
                return null;
            }
            getSceneScriptManager().addEntity(entity);
            return entity;
        }
    }

    @Nullable
    public EntityGadget getCurrentEntityGadget() {
        val entity = currentEntity.getIfExists();
        if (entity instanceof EntityGadget) {
            return (EntityGadget) entity;
        }
        return null;
    }

    private int killGroupEntityWithPolicy(
            SceneScriptManager sceneScriptManager, SceneGroup group, GroupKillPolicy killPolicy) {

        var targets = new ArrayList<SceneObject>();
        if (killPolicy == GROUP_KILL_MONSTER || killPolicy == GROUP_KILL_ALL) {
            targets.addAll(group.monsters.values());
        }
        if (killPolicy == GROUP_KILL_GADGET || killPolicy == GROUP_KILL_ALL) {
            targets.addAll(group.gadgets.values());
        }

        targets.forEach(o -> {
            var entity =
                    getSceneScriptManager()
                            .getScene()
                            .getEntityByConfigId(o.config_id, getCurrentGroup().get().id);
            if (entity == null) {
                return;
            }
            getSceneScriptManager().getScene().killEntity(entity, 0);
        });
        return 0;
    }

    private int killGroupEntityWithTable(
            SceneScriptManager sceneScriptManager, SceneGroup group, LuaTable lists) {

        var monsterList = lists.get("monsters");
        var gadgetList = lists.get("gadgets");

        int[] targets = new int[monsterList.length() + gadgetList.length()];
        int targetsIndex = 0;
        for (int i = 1; i <= monsterList.length(); i++, targetsIndex++) {
            targets[targetsIndex] = monsterList.get(i).optint(-1);
        }
        for (int i = 1; i <= gadgetList.length(); i++, targetsIndex++) {
            targets[targetsIndex] = gadgetList.get(i).optint(-1);
        }

        for (int cfgId : targets) {
            var entity =
                    getSceneScriptManager()
                            .getScene()
                            .getEntityByConfigId(cfgId, getCurrentGroup().get().id);
            if (entity == null || cfgId == 0) {
                continue;
            }
            getSceneScriptManager().getScene().killEntity(entity, 0);
        }
        return 0;
    }

    private void printLog(String source, String msg) {
        var currentGroup = this.currentGroup.getIfExists();
        if (currentGroup != null) {
            logger.trace("[LUA] {} {} {}", source, currentGroup.id, msg);
        } else {
            logger.trace("[LUA] {} {}", source, msg);
        }
    }

    public int ActivateDungeonCheckPoint(int var1) {
        logger.warn("[LUA] Call untested ActivateDungeonCheckPoint with {}", var1);

        var dungeonManager = getSceneScriptManager().getScene().getDungeonManager();
        if (dungeonManager == null) {
            return 1;
        }
        return dungeonManager.activateRespawnPoint(var1) ? 0 : 2;
    }

    public synchronized int ActiveChallenge(
            int challengeId,
            int challengeIndex,
            int timeLimitOrGroupId,
            int groupId,
            int objectiveKills,
            int param5) {
        logger.debug(
                "[LUA] Call ActiveChallenge with {},{},{},{},{},{}",
                challengeId,
                challengeIndex,
                timeLimitOrGroupId,
                groupId,
                objectiveKills,
                param5);

        var scene = getSceneScriptManager().getScene();
        var existingChallenge = scene.getChallenge();
        if (existingChallenge != null && existingChallenge.inProgress()) {
            logger.warn(
                    "ActiveChallenge: tried to create challenge while one is already in progress");
            return emu.grasscutter.game.quest.AmberFlightExamSupport.isFlightChallenge(
                            scene, getCurrentGroup().get(), challengeId, challengeIndex)
                    ? 1
                    : 0;
        }

        var players = scene.getPlayers();
        var towerManager = players.isEmpty() ? null : players.get(0).getTowerManager();
        if (towerManager != null && towerManager.isAwaitingTeamReconfigure()) {
            logger.info(
                    "ActiveChallenge blocked (awaiting tower team reconfigure) id={} index={}",
                    challengeId,
                    challengeIndex);
            return 0;
        }
        // Tower lower-half lua passes TPL_TIME = remaining seconds as the 3rd ActiveChallenge arg.
        // Do NOT subtract from currentTimeLimit (old Grasscutter carry-over): that treated
        // remaining
        // as elapsed and collapsed e.g. 9:27 left into ~27 seconds.
        // Also prefer TowerManager-carried remaining when the lua variable looks corrupted.
        if (towerManager != null) {
            var dungeonManager = scene.getDungeonManager();
            if (dungeonManager != null && dungeonManager.isTowerDungeon()) {
                try {
                    var m =
                            towerManager
                                    .getClass()
                                    .getMethod("resolveAbyssChallengeTimeLimit", int.class);
                    int corrected = (Integer) m.invoke(towerManager, timeLimitOrGroupId);
                    if (corrected != timeLimitOrGroupId) {
                        timeLimitOrGroupId = corrected;
                    }
                } catch (ReflectiveOperationException ignored) {
                    // Method absent on older jars — keep lua timeLimit as-is.
                }
                logger.info(
                        "Tower ActiveChallenge uid={} id={} index={} timeLimit={} stageVar={}",
                        players.isEmpty() ? -1 : players.get(0).getUid(),
                        challengeId,
                        challengeIndex,
                        timeLimitOrGroupId,
                        getSceneScriptManager().getVariables(groupId).getOrDefault("stage", -1));
            }
        }

        var challenge =
                ChallengeFactory.getChallenge(
                        challengeId,
                        challengeIndex,
                        timeLimitOrGroupId,
                        groupId,
                        objectiveKills,
                        param5,
                        scene,
                        getCurrentGroup().get());

        if (challenge == null || challenge.getGroup() == null) {
            return 1;
        }

        if (challenge instanceof DungeonChallenge dungeonChallenge) {

            dungeonChallenge.setStage(
                    getSceneScriptManager().getVariables(groupId).getOrDefault("stage", -1) == 0);
        }

        scene.setChallenge(challenge);
        challenge.start();
        return 0;
    }

    /** Original camp-type query used by the Lua GROUP_REFRESH handler (1=gold, 3=blue). */
    public Integer GetBlossomRefreshTypeByGroupId(int groupId) {
        var manager = sceneScriptManager.getIfExists();
        if (manager == null || manager.getScene().getBlossomManager() == null) return null;
        return manager.getScene().getBlossomManager().getBlossomRefreshTypeByGroupId(groupId);
    }

    /** Stage read used by original GROUP_REFRESH and GADGET_CREATE triggers. */
    public Integer GetBlossomScheduleStateByGroupId(int groupId) {
        var group = currentGroup.getIfExists();
        int resolved = groupId == 0 && group != null ? group.id : groupId;
        var manager = sceneScriptManager.getIfExists();
        if (manager == null || manager.getScene().getBlossomManager() == null) return null;
        return manager.getScene().getBlossomManager().blossomScheduleState(resolved);
    }

    /** Original Lua reports monster progress; the last report queues its finish event. */
    public int AddBlossomScheduleProgressByGroupId(int groupId) {
        var manager = sceneScriptManager.getIfExists();
        if (manager == null || manager.getScene().getBlossomManager() == null) return 1;
        var group = currentGroup.getIfExists();
        if (group == null || group.id != groupId) return 1;
        var death = callParams.getIfExists();
        if (death == null || group.monsters == null || !group.monsters.containsKey(death.param1))
            return 0;
        return manager.getScene().getBlossomManager().addNativeScheduleProgress(groupId);
    }

    private int resolveGroupId(int groupId) {
        var group = currentGroup.getIfExists();
        return groupId == 0 && group != null ? group.id : groupId;
    }

    public int AddExtraGroupSuite(int groupId, int suite) {
        groupId = resolveGroupId(groupId);
        logger.debug("[LUA] Call AddExtraGroupSuite with {},{}", groupId, suite);
        SceneGroup group = getSceneScriptManager().getGroupById(groupId);
        SceneGroupInstance groupInstance = getSceneScriptManager().getGroupInstanceById(groupId);
        if (group == null || groupInstance == null || group.monsters == null) {
            return 1;
        }
        var suiteData = group.getSuiteByIndex(suite);
        if (suiteData == null) {
            Grasscutter.getLogger()
                    .warn("trying to get suite that doesn't exist: {} {}", groupId, suite);
            return 1;
        }
        this.getSceneScriptManager().addGroupSuite(groupInstance, suiteData);
        return 0;
    }

    public int AddPlayerGroupVisionType(int[] uids, int[] var2) {
        logger.warn("[LUA] Call unimplemented AddPlayerGroupVisionType with {} {}", uids, var2);

        return 0;
    }

    public int AddQuestProgress(String var1) {
        if ("20105100301".equals(var1) && getSceneScriptManager().getScene().getId() == 1051
                && (!(getSceneScriptManager().getScene().getChallenge() instanceof TurningPointDefense defense)
                    || !defense.claimProgress())) return 0;
        logger.debug("[LUA] Call AddQuestProgress with {}", var1);
        boolean liyueProgress =
                getSceneScriptManager().getScene().getId() == 3
                        && ("13310390801".equals(var1)
                                || "133101914".equals(var1)
                                || "133101915".equals(var1)
                                || "133101916".equals(var1)
                                || emu.grasscutter.game.quest.LiyueChargePotRecovery.isProgressKey(
                                        var1));
        // The condition dispatcher indexes params[0] even for a string-keyed Lua notification.
        // Always provide the neutral value, including the Golden House completion callback.
        int[] params = new int[] {0};
        for (var player : getSceneScriptManager().getScene().getPlayers()) {
            if ("1331072051".equals(var1) && getSceneScriptManager().getScene().getId() == 3) {
                var group = currentGroup.getIfExists();
                if (group == null || group.id != 133107205 || player != getSceneScriptManager().getScene().getHost()
                        || !emu.grasscutter.game.quest.content.CollectionProgress.recordIron(
                                player, getSceneScriptManager().getVariables(group.id))) continue;
                player.save();
            } else {
                player.getPlayerProgress().addToCurrentProgress(var1, 1);
                if (liyueProgress) player.save();
            }
            player.getQuestManager().queueEvent(QuestCond.QUEST_COND_LUA_NOTIFY, var1, params);
            player.getQuestManager()
                    .queueEvent(QuestContent.QUEST_CONTENT_LUA_NOTIFY, var1, params);
        }

        return 0;
    }

    public int AddSceneTag(int sceneId, int sceneTagId) {
        logger.debug("[LUA] Call AddSceneTag with {}, {}", sceneId, sceneTagId);
        var scene = getSceneScriptManager().getScene();
        if (TrouncePhaseTags.isPhaseTag(scene, sceneId, sceneTagId)) {
            TrouncePhaseTags.updatePhaseTag(scene, sceneTagId, true);
            return 0;
        }
        getSceneScriptManager()
                .getScene()
                .getHost()
                .getProgressManager()
                .addSceneTag(sceneId, sceneTagId);
        return 0;
    }

    public int AddTeamEntityGlobalFloatValue(int[] sceneUidList, String var2, int var3) {
        logger.warn(
                "[LUA] Call unimplemented AddTeamEntityGlobalFloatValue with {} {} {}",
                sceneUidList,
                var2,
                var3);

        return 0;
    }

    public int StartSumeruTrampoline(int jumps) {
        var group = currentGroup.getIfExists();
        var scene = getSceneScriptManager().getScene();
        if (group == null || scene.getId() != 3 || !SumeruScripts.trampoline(group.id) || jumps != 5
                || GetGroupVariableValue("succeed") != 0) return -1;
        synchronized (scene) {
            if (scene.getChallenge() != null && scene.getChallenge().inProgress()) return -1;
            var challenge = new emu.grasscutter.game.dungeons.challenge.WorldChallenge(
                    scene, group, 84, 84, List.of(3, 99, jumps), 0, jumps, List.of());
            scene.setChallenge(challenge);
            challenge.start();
            return challenge.inProgress() ? 0 : -1;
        }
    }

    public int RecordTrampolineJump(int jumps) {
        var scene = getSceneScriptManager().getScene();
        var challenge = scene.getChallenge();
        if (challenge == null || challenge.getChallengeIndex() != 84
                || challenge.getGroup() != currentGroup.getIfExists() || !challenge.inProgress()
                || jumps != challenge.getScore().get() + 1) return -1;
        challenge.increaseScore();
        scene.broadcastPacket(new PacketChallengeDataNotify(challenge, 2, jumps));
        if (jumps == challenge.getGoal()) challenge.done();
        return 0;
    }

    public int StopSumeruTrampoline() {
        var challenge = getSceneScriptManager().getScene().getChallenge();
        if (challenge == null || challenge.getChallengeIndex() != 84
                || challenge.getGroup() != currentGroup.getIfExists() || !challenge.inProgress()) return -1;
        challenge.abortQuiet();
        SetGroupVariableValue("jumpTimes", 0);
        return 0;
    }

    public int TurnDesertHourglass(int[] ids, int duration) {
        var gadget = getCurrentEntityGadget();
        var group = currentGroup.getIfExists();
        if (gadget == null || group == null || group.id != gadget.getGroupId()) return -1;
        return getSceneScriptManager().hourglasses.turn(this, gadget, ids, duration);
    }

    public int GetChainLevel(int uid, int chain) {
        var host = getSceneScriptManager().getScene().getHost();
        return uid == host.getUid() ? DeshretClearance.levels(host).getOrDefault(chain, 0) : 0;
    }

    public int SetChainLevel(int chain, int level, boolean notify) {
        var group = currentGroup.getIfExists();
        if (group == null || level < 1) return -1;
        // The requesting altar determines the single increment. Never grant an arbitrary level.
        return DeshretClearance.upgrade(getSceneScriptManager().getScene(), group.id, chain, callParams.getIfExists());
    }

    public int ShowReminderByUid(int[] uids, int reminder) {
        for (int uid : uids) {
            var player = regionalPlayer(uid);
            if (player != null) player.sendPacket(new PacketDungeonShowReminderNotify(reminder));
        }
        return 0;
    }

    public int ChangeDeathZone(int zone, LuaTable options) {
        var group = currentGroup.getIfExists();
        var manager = getSceneScriptManager();
        if (zone != 0 || group == null || manager.getScene().getId() != 3
                || !options.get("is_open").isboolean() || !SumeruScripts.withering(group)) return -1;
        var variables = manager.getVariables(group.id);
        int phase = variables.getOrDefault("PlayPhase", 0);
        if (options.get("is_open").toboolean()) {
            // Quest suites can explicitly request an active zone on entry. A replayed
            // load event must never undo a permanent clear.
            if (phase != 3) SetGroupLogicStateValue("SGV_DeathZoneState", 1);
            return 0;
        }
        if (phase < 2) return -1;
        // Publish the cleared phase before a nearby trial can read its owner.
        if (phase == 2) SetGroupVariableValue("PlayPhase", 3);
        manager.callEvent(group.id, EventType.EVENT_DEATH_ZONE_STATUS_CHANGE);
        for (int satellite : switch (group.id) {
            case 133310150 -> new int[] {133310184};
            case 133315044 -> new int[] {133315210, 133315312};
            default -> new int[0];
        }) {
            if (manager.getGroupInstanceById(satellite) != null)
                manager.callEvent(satellite, EventType.EVENT_DEATH_ZONE_STATUS_CHANGE);
        }
        return 0;
    }

    // The three satellite trials inherit the state of the nearby Withering core.
    public int GetDeathZoneStatus(int zone) {
        var group = currentGroup.getIfExists();
        if (group == null || zone != 0) return -1;
        var manager = getSceneScriptManager();
        int owner = switch (group.id) {
            case 133310184 -> 133310150;
            case 133315210, 133315312 -> 133315044;
            default -> group.id;
        };
        var core = manager.getCachedGroupInstances().get(owner);
        if (core == null) core = manager.getGroupInstanceById(owner);
        if (core != null) {
            if (owner != group.id && core.getActiveSuiteId() == 3) return 0;
            var state = core.getCachedVariables();
            if (state != null && state.containsKey("PlayPhase"))
                return state.get("PlayPhase") == 3 ? 0 : 1;
        }
        var vars = manager.getVariables(group.id);
        if (owner == group.id && !vars.containsKey("PlayPhase") && !vars.containsKey("SGV_DeathZoneState"))
            return -1;
        return vars.getOrDefault("SGV_DeathZoneState", 0);
    }

    public int SetGroupLogicStateValue(String key, int value) {
        var group = currentGroup.getIfExists();
        if (group == null || key == null || key.isBlank()) return -1;
        var vars = getSceneScriptManager().getVariables(group.id);
        if (!vars.containsKey(key)) return -1;
        if (vars.get(key) == value) return 0;
        return SetGroupVariableValue(key, value);
    }

    private Player regionalPlayer(int uid) {
        var scene = getSceneScriptManager().getScene();
        var event = callParams.getIfExists();
        if (uid == 0 && event != null && event.target_eid != 0
                && scene.getEntityById(event.target_eid) instanceof EntityAvatar avatar)
            return avatar.getPlayer();
        if (uid == 0 || uid == scene.getHost().getUid()) return scene.getHost();
        return scene.getPlayers().stream().filter(p -> p.getUid() == uid).findFirst().orElse(null);
    }

    public int AddRegionalPlayVarValue(int uid, int type, int amount) {
        var manager = getSceneScriptManager();
        if (manager.getScene().getId() != 7 || type != 2501) return -1;
        var player = regionalPlayer(uid);
        if (player == null) return -1;
        String key = "MichiaeMatsuriCrystalEnergy_" + player.getUid();
        // The two entry regions refill the same scene-local energy pool.
        int energy = Math.clamp((long) manager.getGroupTempValue(177007001, key) + amount, 0, 100);
        if (!manager.setGroupTempValue(177007001, key, energy)) return -1;
        var packet = new emu.grasscutter.net.packet.BasePacket(
                emu.grasscutter.net.packet.PacketOpcodes.RegionalPlayInfoNotify);
        packet.setData(emu.grasscutter.net.proto.RegionalPlayInfoNotifyOuterClass.RegionalPlayInfoNotify
                .newBuilder().setPlayName("MichiaeMatsuri").setIsEnabled(true).setIsInRegion(true)
                .addVarList(emu.grasscutter.net.proto.RegionalPlayVarOuterClass.RegionalPlayVar
                        .newBuilder().setType(type).setValue(energy).setMaxValue(100).setBaseValue(100)));
        player.sendPacket(packet);
        return 0;
    }

    public int AssignPlayerShowTemplateReminder(int id, LuaTable options) {
        var data = emu.grasscutter.net.proto.ShowTemplateReminderNotifyOuterClass.ShowTemplateReminderNotify
                .newBuilder().setTemplateReminderId(id);
        var values = options.get("param_vec");
        var uids = options.get("param_uid_vec");
        var targets = options.get("uid_vec");
        if (values.istable()) for (int i = 1; i <= values.length(); i++) data.addParamList(values.get(i).toint());
        if (uids.istable()) for (int i = 1; i <= uids.length(); i++) data.addParamUidList(uids.get(i).toint());
        var packet = new emu.grasscutter.net.packet.BasePacket(
                emu.grasscutter.net.packet.PacketOpcodes.ShowTemplateReminderNotify);
        packet.setData(data);
        if (targets.istable() && targets.length() > 0) {
            for (int i = 1; i <= targets.length(); i++) {
                var player = regionalPlayer(targets.get(i).toint());
                if (player != null) player.sendPacket(packet);
            }
        } else getSceneScriptManager().getScene().broadcastPacket(packet);
        return 0;
    }

    public int AttachChildChallenge(
            int var1, int var2, int var3, int[] var4, LuaTable var5, LuaTable var6) {
        if (getSceneScriptManager().getScene().getChallenge() instanceof CourseChallenge course
                && course.getGroup() == currentGroup.getIfExists() && course.getChallengeIndex() == var1)
            return course.attach(var2, var3, var4);
        if (var1 == TurningPointDefense.INDEX
                && getSceneScriptManager().getScene().getChallenge() instanceof TurningPointDefense defense)
            return defense.attach(var2, var3, var4);
        if (var1 == ShogunTraining.PARENT
                && getSceneScriptManager().getScene().getChallenge() instanceof ShogunTraining training)
            return isExecuting(training.getGroup()) ? training.attach(var1, var2, var3, var4) : 1;
        logger.warn(
                "[LUA] Call unimplemented AttachChildChallenge with {} {} {} {} {} {}",
                var1,
                var2,
                var3,
                var4,
                var5,
                var6);

        return 0;
    }

    public int AutoMonsterTide(
            int sourceId,
            int groupId,
            Integer[] ordersConfigId,
            int tideCount,
            int sceneLimit,
            int param6) {
        logger.debug(
                "[LUA] Call AutoMonsterTide with {},{},{},{},{},{}",
                sourceId,
                groupId,
                ordersConfigId,
                tideCount,
                sceneLimit,
                param6);

        SceneGroup group = getSceneScriptManager().getGroupById(groupId);
        if (group == null || group.monsters == null) {
            return 1;
        }
        var scripts = getSceneScriptManager();
        var dungeon = scripts.getScene().getDungeonManager();
        int maximum =
                (dungeon != null && dungeon.isTowerDungeon()) || groupId == TurningPointDefense.GROUP
                        ? Math.max(sceneLimit, param6)
                        : sceneLimit;
        scripts.startMonsterTideInGroup(
                Integer.toString(sourceId), group, ordersConfigId, tideCount, sceneLimit, maximum);
        return 0;
    }

    public int KillMonsterTide(int groupId, int sourceId) {
        return EndMonsterTide(groupId, sourceId, 0);
    }

    public int EndMonsterTide(int groupId, int sourceId, int endType) {
        // Turning Point cancels individual reinforcements while other tides remain live.
        // Cancellation must not simulate kills or advance the quest.
        if (endType != 0 || groupId <= 0 || sourceId <= 0) return 1;
        getSceneScriptManager().unloadMonsterTides(groupId, Integer.toString(sourceId));
        return 0;
    }

    public int BeginCameraSceneLook(LuaTable sceneLookParams) {
        logger.warn(
                "[LUA] Call unimplemented BeginCameraSceneLook with {}",
                printTable(sceneLookParams));

        return 0;
    }

    public int CancelGroupTimerEvent(int groupID, String source) {
        logger.debug("[LUA] Call CancelGroupTimerEvent");
        return sceneScriptManager.get().cancelGroupTimerEvent(groupID, source);
    }

    public int CauseDungeonFail() {
        logger.debug("[LUA] Call CauseDungeonFail");
        var scriptManager = sceneScriptManager.getIfExists();
        if (scriptManager == null) {
            return 1;
        }

        var dungeonManager = scriptManager.getScene().getDungeonManager();
        if (dungeonManager == null) {
            return 2;
        }

        dungeonManager.failDungeon();
        return 0;
    }

    public int ChangeGroupGadget(LuaTable table) {
        logger.debug(
                "[LUA] Call ChangeGroupGadget with {}, current group {}",
                printTable(table),
                getCurrentGroup().get().id);
        var configId = table.get("config_id").toint();
        var state = table.get("state").toint();

        var entity =
                getSceneScriptManager()
                        .getScene()
                        .getEntityByConfigId(configId, getCurrentGroup().get().id);
        if (entity == null) {
            return 1;
        }

        if (entity instanceof EntityGadget entityGadget) {
            entityGadget.updateState(state);
            return 0;
        }

        return 1;
    }

    public LuaValue ChangeGroupVariableValue(String var, int value) {
        logger.debug("[LUA] Call ChangeGroupVariableValue with {},{}", var, value);
        val groupId = currentGroup.get().id;
        val variables = getSceneScriptManager().getVariables(groupId);

        // These three seals store pickup receipts as bits, not a numeric counter.
        // Repeated or concurrent reports for one light must not add its bit twice.
        if (groupId >= 133007228
                && groupId <= 133007230
                && "Temp_Point_Value".equals(var)
                && (value == 1 || value == 2 || value == 4)) {
            final int old;
            final int updated;
            synchronized (variables) {
                old = variables.getOrDefault(var, 0);
                updated = old | value;
                variables.put(var, updated);
            }
            if (updated != old) {
                getSceneScriptManager()
                        .callEvent(
                                new ScriptArgs(
                                                groupId,
                                                EventType.EVENT_VARIABLE_CHANGE,
                                                updated,
                                                old)
                                        .setEventSource(var));
            }
            return LuaValue.ZERO;
        }

        val old = variables.getOrDefault(var, 0);
        variables.put(var, old + value);
        if (groupId == ShogunTraining.GROUP && "beHitTimes".equals(var) && value == 1
                && getSceneScriptManager().getScene().getChallenge() instanceof ShogunTraining training)
            training.hit();
        getSceneScriptManager()
                .callEvent(
                        new ScriptArgs(groupId, EventType.EVENT_VARIABLE_CHANGE, old + value, old)
                                .setEventSource(var));
        return LuaValue.ZERO;
    }

    public int ChangeGroupVariableValueByGroup(String var, int value, int groupId) {
        logger.debug("[LUA] Call ChangeGroupVariableValueByGroup with {},{}", var, groupId);
        val variables = getSceneScriptManager().getVariables(groupId);

        val old = variables.getOrDefault(var, 0);
        variables.put(var, old + value);
        getSceneScriptManager()
                .callEvent(
                        new ScriptArgs(groupId, EventType.EVENT_VARIABLE_CHANGE, old + value, old)
                                .setEventSource(var));
        return 0;
    }

    public LuaTable GetCurrentLevelTagVec(int family) {
        var result = new LuaTable();
        var group = currentGroup.getIfExists();
        var pair = group == null ? null : SumeruDream.forGroup(group.id);
        if (pair != null) {
            int tag = pair.current(getSceneScriptManager().getScene().getHost(), family);
            if (tag > 0) result.set(1, LuaValue.valueOf(tag));
        }
        return result;
    }

    public String GetLevelTagNameById(int tag) {
        var pair = SumeruDream.forTag(tag);
        return pair == null ? "" : pair.nameOf(tag);
    }

    public int ChangeToTargetLevelTag(int var1) {
        var group = currentGroup.getIfExists();
        if (group != null && group.id == 220127002 && getSceneScriptManager().getScene().getId() == 20127)
            return changeChasmPlatform(var1);
        var pair = group == null ? null : SumeruDream.forGroup(group.id);
        if (pair != null && getSceneScriptManager().getScene().getId() == 3)
            return pair.apply(getSceneScriptManager().getScene().getHost(), var1) ? 0 : 1;
        logger.debug("[LUA] Call ChangeToTargetLevelTag with {}", var1);
        var scene = getSceneScriptManager().getScene();
        var world = scene == null ? null : scene.getWorld();
        var host = world == null ? null : world.getHost();
        if (host == null || host.getProgressManager() == null) {
            return -1;
        }
        return host.getProgressManager().changeSceneLevelTag(var1) ? 0 : -1;
    }

    private int changeChasmPlatform(int tag) {
        var scripts = getSceneScriptManager();
        var scene = scripts.getScene();
        int config = tag / 100;
        int state = tag % 100;
        if (config < 2040 || config > 2043 || state > 13 || state % 10 > 3
                || !(scene.getEntityByConfigId(config, 220127002) instanceof EntityGadget gear))
            return 1;
        // LF_Rotate writes SGV_<config> before it requests the matching environment tag.
        int[] tags = new int[4];
        for (int i = 0; i < tags.length; i++) {
            int id = 2040 + i;
            tags[i] = id == config ? tag : id * 100 + scripts.getGroupTempValue(220127002, "SGV_" + id);
        }
        scene.broadcastPacket(new PacketLevelTagDataNotify(tags));
        // A client that never sends the idle transition must not leave the worktop disabled.
        int revision = scripts.getGroupTempValue(220127002, "turn_" + config) + 1;
        scripts.setGroupTempValue(220127002, "turn_" + config, revision);
        scene.getScheduler().scheduleDelayedTask(() -> {
            if (scene.getEntities().get(gear.getId()) == gear
                    && scripts.getGroupTempValue(220127002, "turn_" + config) == revision
                    && gear.getState() == ScriptGadgetState.GearStart)
                gear.updateState(ScriptGadgetState.Default);
        }, LiyueCloudDungeonSupport.ticksForSeconds(4));
        return 0;
    }

    public boolean CheckIsInMpMode() {
        logger.debug("[LUA] Call CheckIsInMpMode");
        return this.getSceneScriptManager().getScene().getWorld().isMultiplayer();
    }

    /**
     * Whether the entity with this config id is currently alive in this group.
     *
     * <p>Returns a boolean rather than the usual 0-for-success int: the scripts use it directly as
     * a condition ({@code return not ScriptLib.CheckIsInGroup(...)}), and in Lua every number is
     * truthy - a 0 would read as "yes it is there" and invert the check.
     */
    public boolean CheckIsInGroup(int groupId, int configId) {
        logger.debug("[LUA] Call CheckIsInGroup with {},{}", groupId, configId);
        return getSceneScriptManager().getScene().getEntityByConfigId(configId, groupId) != null;
    }

    public int CheckRemainGadgetCountByGroupId(LuaTable table) {
        logger.debug("[LUA] Call CheckRemainGadgetCountByGroupId with {}", printTable(table));
        var groupId = table.get("group_id").toint();
        if (groupId == emu.grasscutter.game.quest.SwordCemetery.LAKE)
            return emu.grasscutter.game.quest.SwordCemetery.remaining(
                    getSceneScriptManager().getScene());

        var count =
                getSceneScriptManager().getScene().getEntities().values().stream()
                        .filter(g ->
                                g instanceof EntityGadget entityGadget
                                        && entityGadget.getGroupId() == groupId)
                        .count();
        return (int) count;
    }

    public boolean CheckSceneTag(int sceneId, int sceneTagId) {
        logger.debug("[LUA] Call CheckSceneTag with {}, {}", sceneId, sceneTagId);
        var scene = getSceneScriptManager().getScene();
        if (TrouncePhaseTags.isPhaseTag(scene, sceneId, sceneTagId)) {
            return TrouncePhaseTags.isPhaseTagActive(scene, sceneTagId);
        }
        return getSceneScriptManager()
                .getScene()
                .getHost()
                .getProgressManager()
                .checkSceneTag(sceneId, sceneTagId);
    }

    public int ClearPlayerEyePoint(int var1) {
        // No-op stub: Cryo Regisvine (and similar) scripts spam this every tick.
        return 0;
    }

    /**
     * Boss arenas (Cryo Regisvine and ten other groups) call this on entering their region to steer
     * the camera towards the boss. Camera framing is client-side; without the stub the enter-region
     * trigger died with "attempt to call nil".
     */
    public int TrySetPlayerEyePoint(
            LuaTable smallRegion, LuaTable bigRegion, int var3, LuaTable var4) {
        logger.debug("[LUA] Call TrySetPlayerEyePoint (camera framing, no-op)");
        return 0;
    }

    public int SetPlayerGroupVisionType(int[] uids, int[] visionTypes) {
        // Entity visibility is already managed by Scene. Oceanid still needs its leave action
        // to continue to the platform reset after requesting a client vision change.
        return 0;
    }

    /** Original Lua names its reward config; Java owns the reward entity and receipt. */
    public int CreateBlossomChestByGroupId(int groupId, int configId) {
        var group = currentGroup.getIfExists();
        if (group == null || group.id != groupId || group.gadgets == null) return 1;
        var reward = group.gadgets.get(configId);
        if (reward == null || !reward.is_blossom_chest) return 1;
        var manager = sceneScriptManager.getIfExists();
        if (manager == null || manager.getScene().getBlossomManager() == null) return 1;
        return manager.getScene().getBlossomManager().completeLuaEncounter(groupId, reward) ? 0 : 1;
    }

    public int CreateChannellerSlabCampRewardGadget(int configId) {
        logger.warn("[LUA] Call unimplemented CreateChannellerSlabCampRewardGadget {}", configId);

        var group = currentGroup.getIfExists();
        if (group == null) {
            return 1;
        }
        createGadget(configId, group);

        return 0;
    }

    public int CreateEffigyChallengeMonster(int var1, int[] var2) {
        logger.warn("[LUA] Call unimplemented CreateEffigyChallengeMonster with {} {}", var1, var2);

        return 0;
    }

    public int SetChallengeEventMark(int index, int kind) {
        if (getSceneScriptManager().getScene().getChallenge() instanceof CourseChallenge course
                && course.getGroup() == currentGroup.getIfExists()) return course.mark(index, kind);
        return 1;
    }

    public int CreateFatherChallenge(int var1, int var2, int var3, LuaTable var4) {
        var owner = currentGroup.getIfExists();
        if (owner != null && CourseChallenge.supports(owner.id, var2)) {
            var world = getSceneScriptManager().getScene();
            if (var3 <= 0 || emu.grasscutter.game.world.TimeTrial.busy(world)) return 1;
            world.setChallenge(new CourseChallenge(world, owner, var2, var1, var3));
            return 0;
        }
        if (var1 == TurningPointDefense.INDEX && var2 == var1) {
            var scene = getSceneScriptManager().getScene();
            var group = currentGroup.getIfExists();
            if (scene.getId() == 1051 && group != null && group.id == TurningPointDefense.GROUP) {
                if (scene.getChallenge() != null && scene.getChallenge().inProgress()) return 1;
                scene.setChallenge(new TurningPointDefense(scene, group, var3));
                return 0;
            }
        }
        if (var1 == ShogunTraining.PARENT && owner != null && owner.id == ShogunTraining.GROUP)
            return ShogunTraining.create(getSceneScriptManager().getScene(), owner, var1, var2, var3);
        logger.warn(
                "[LUA] Call unimplemented CreateFatherChallenge with {} {} {} {}",
                var1,
                var2,
                var3,
                var4);

        return 0;
    }

    public int CreateGadget(LuaTable table) {
        logger.debug("[LUA] Call CreateGadget with {}", printTable(table));
        var configId = table.get("config_id").toint();

        if (configId <= 0) {
            Grasscutter.getLogger().warn("Invalid CreateGadget config_id: {}", printTable(table));
            return 1;
        }

        var group = currentGroup.getIfExists();
        if (group == null || group.gadgets == null || !group.gadgets.containsKey(configId)) {
            return 1;
        }
        var definition = group.gadgets.get(configId);
        var scene = getSceneScriptManager().getScene();
        // A repeated Lens event must respect the same one-off reward checks as suite loading.
        if (scene.getId() == 3 && InazumaScripts.region(group.id)
                && definition.isOneoff && definition.persistent && definition.drop_tag != null) {
            var instance = getSceneScriptManager().getGroupInstanceById(group.id);
            if (instance != null && (instance.getDeadEntities().contains(configId)
                    || instance.isScriptGadgetDestroyed(configId))) return 0;
        }
        // The native boss-death timer can fire after the first flower has already been claimed.
        if (group.id == WorldBossSpawnHelper.OCEANID_GROUP
                && configId == OceanidCombat.FLOWER_CONFIG_ID) {
            var boss = scene.getEntityByConfigId(OceanidCombat.BOSS_CONFIG_ID, group.id);
            if (WorldBossClaimHelper.isFlowerSuppressed(group.id)
                    || (boss != null && boss.isAlive())) return 0;
        }
        // A restored reward keeps the authored Group active without recreating the worktop.
        if (scene.getBlossomManager() != null
                && scene.getBlossomManager().isAuthoredWorktop(group.id, definition.gadget_id)
                && scene.getBlossomManager().isRewardPending(group.id)) return 0;
        var existing = scene.getEntityByConfigId(configId, group.id);
        if (existing instanceof EntityGadget live && live.getGadgetId() == definition.gadget_id) {
            return 0;
        }
        if (createGadget(configId, group) != null) return 0;
        Grasscutter.getLogger()
                .warn(
                        "Lua CreateGadget failed scene={} group={} config={}",
                        scene.getId(),
                        group.id,
                        configId);
        // Original blossom scripts ignore this function's return value, so
        // abort the trigger if the selected worktop could not be produced.
        if (scene.getBlossomManager() != null
                && scene.getBlossomManager().isAuthoredWorktop(group.id, definition.gadget_id)) {
            throw new LuaError("Failed to create selected ley-line gadget " + configId);
        }
        return 1;
    }

    public int CreateGadgetByConfigIdByPos(int configId, LuaTable bornPos, LuaTable face) {
        var group = currentGroup.getIfExists();
        if (group == null || group.gadgets == null) return 1;
        var definition = group.gadgets.get(configId);
        var pos = luaTablePosition(bornPos);
        var rot = luaTablePosition(face);
        if (definition == null || pos == null || rot == null) return 1;
        var manager = getSceneScriptManager();
        var scene = manager.getScene();
        synchronized (scene) {
            if (scene.getEntityByConfigId(configId, group.id) != null) return 0;
            var entity = manager.createGadget(group.id, group.block_id, definition);
            if (entity == null) return 1;
            // Each Fantastic Compass has its own saved angle. Keep shared Lua data intact.
            entity.getPosition().set(pos);
            entity.getRotation().set(rot);
            manager.addEntity(entity);
        }
        return 0;
    }

    public int CreateGroupTimerEvent(int groupID, String source, double time) {
        logger.debug("[LUA] Call CreateGroupTimerEvent with {} {} {}", groupID, source, time);
        return sceneScriptManager.get().createGroupTimerEvent(groupID, source, time);
    }

    public int CreateMonster(LuaTable table) {
        logger.debug("[LUA] Call CreateMonster with {}", printTable(table));
        var configId = table.get("config_id").toint();
        var delayTime = table.get("delay_time").toint();

        if (getCurrentGroup().isEmpty()) {
            return 1;
        }

        // After weekly-boss settle, TransPlayerToPos used to ENTER_GOTO and re-fire ENTER_REGION,
        // which CreateMonster'd Dvalin again (flower unclaimable + BOSS NAME bar). Block it.
        try {
            var scene = getSceneScriptManager().getScene();
            var dm = scene != null ? scene.getDungeonManager() : null;
            if (dm != null && dm.isFinishedSuccessfully()) {
                logger.info(
                        "[LUA] CreateMonster blocked after dungeon settle scene={} config={}",
                        scene.getId(),
                        configId);
                return 0;
            }
        } catch (Throwable ignored) {
        }

        if (emu.grasscutter.game.quest.RazorWolfQuestSupport.scheduleStoryWolf(
                getSceneScriptManager().getScene(), getCurrentGroup().get(), configId, delayTime))
            return 0;
        getSceneScriptManager()
                .spawnMonstersByConfigId(getCurrentGroup().get(), configId, delayTime);
        return 0;
    }

    /** Spawns a monster from the group's config at a position the script chooses. */
    public int CreateMonsterByConfigIdByPos(int configId, LuaTable bornPos, LuaTable face) {
        logger.debug(
                "[LUA] Call CreateMonsterByConfigIdByPos with {}, {}, {}", configId, bornPos, face);

        var group = this.currentGroup.getIfExists();
        if (group == null) return 1;

        var entity =
                getSceneScriptManager()
                        .createMonsterByConfigIdByPos(
                                group, configId, luaTablePosition(bornPos), luaTablePosition(face));
        if (entity == null) return 2;

        getSceneScriptManager().addEntity(entity);
        return 0;
    }

    private static Position luaTablePosition(LuaTable table) {
        if (table == null || table.isnil()) return null;
        return new Position(
                table.get("x").tofloat(), table.get("y").tofloat(), table.get("z").tofloat());
    }

    public int CreateMonsterFaceAvatar(LuaTable var1) {
        logger.warn("[LUA] Call unimplemented CreateMonsterFaceAvatar with {}", printTable(var1));

        return 0;
    }

    public int DelPlayerGroupVisionType(int[] uids, int[] var2) {
        logger.warn("[LUA] Call unimplemented DelPlayerGroupVisionType with {} {}", uids, var2);

        return 0;
    }

    public int DelSceneTag(int sceneId, int sceneTagId) {
        logger.debug("[LUA] Call DelSceneTag with {}, {}", sceneId, sceneTagId);
        var scene = getSceneScriptManager().getScene();
        if (TrouncePhaseTags.isPhaseTag(scene, sceneId, sceneTagId)) {
            TrouncePhaseTags.updatePhaseTag(scene, sceneTagId, false);
            return 0;
        }
        getSceneScriptManager()
                .getScene()
                .getHost()
                .getProgressManager()
                .delSceneTag(sceneId, sceneTagId);
        return 0;
    }

    public int DelWorktopOption(int var1) {
        logger.debug("[LUA] Call DelWorktopOption with {}", var1);
        var callParams = this.callParams.getIfExists();
        var group = this.currentGroup.getIfExists();
        if (callParams == null || group == null) {
            return 1;
        }
        var configId = callParams.param1;
        var entity =
                getSceneScriptManager()
                        .getScene()
                        .getEntityByConfigId(configId, getCurrentGroup().get().id);
        if (!(entity instanceof EntityGadget gadget)) {
            return 1;
        }

        if (!(gadget.getContent() instanceof GadgetWorktop worktop)) {
            return 2;
        }

        worktop.removeWorktopOption(callParams.param2);

        var scene = getSceneScriptManager().getScene();
        Grasscutter.getGameServer()
                .getScheduler()
                .scheduleDelayedTask(
                        () -> {
                            scene.broadcastPacket(new PacketWorktopOptionNotify(gadget));
                        },
                        1);

        return 0;
    }

    public int DelWorktopOptionByGroupId(int groupId, int configId, int option) {
        logger.debug(
                "[LUA] Call DelWorktopOptionByGroupId with {},{},{}", groupId, configId, option);
        val entity = getSceneScriptManager().getScene().getEntityByConfigId(configId, groupId);

        if (!(entity instanceof EntityGadget gadget)) {
            return 1;
        }

        if (!(gadget.getContent() instanceof GadgetWorktop worktop)) {
            return 1;
        }

        worktop.removeWorktopOption(option);
        getSceneScriptManager().getScene().broadcastPacket(new PacketWorktopOptionNotify(gadget));

        return 0;
    }

    public int EndTimeAxis(String identifier) {
        logger.debug("[LUA] Call EndTimeAxis");
        var manager = sceneScriptManager.getIfExists();
        var group = currentGroup.getIfExists();
        if (manager == null || group == null || identifier == null) return 1;
        manager.stopTimeAxis(group.id, identifier);
        return 0;
    }

    public int EnterWeatherArea(int var1) {
        logger.warn("[LUA] Call unimplemented EnterWeatherArea with {}", var1);

        return 0;
    }

    public int ExpeditionChallengeEnterRegion(boolean var1) {
        logger.warn("[LUA] unimplemented Call ExpeditionChallengeEnterRegion with {}", var1);

        return 0;
    }

    public int FinishExpeditionChallenge() {
        logger.warn("[LUA] unimplemented Call FinishExpeditionChallenge");

        return 0;
    }

    public int ForceRefreshAuthorityByConfigId(int var1, int uid) {
        logger.warn(
                "[LUA] Call unimplemented ForceRefreshAuthorityByConfigId with {} {}", var1, uid);

        return 0;
    }

    public int GadgetPlayUidOp(
            int groupId, int gadget_crucible, int var3, int var4, String var5, int var6) {
        logger.warn(
                "[LUA] Call unimplemented GadgetPlayUidOp with {}, {}, {}, {}, {}, {}",
                groupId,
                gadget_crucible,
                var3,
                var4,
                var5,
                var6);

        return 0;
    }

    public LuaTable GetActivityOpenAndCloseTimeByScheduleId(int scheduleId) {
        logger.debug("[LUA] Call GetActivityOpenAndCloseTimeByScheduleId with {}", scheduleId);
        var result = new LuaTable();
        var activityConfig = ActivityManager.getScheduleActivityConfigMap().get(scheduleId);

        if (activityConfig != null) {
            result.set(1, LuaValue.valueOf(activityConfig.getBeginTime().getTime()));
            result.set(2, LuaValue.valueOf(activityConfig.getEndTime().getTime()));
        } else {
            // Scripts compare both bounds even when no replacement activity is scheduled.
            result.set(1, LuaValue.ZERO);
            result.set(2, LuaValue.ZERO);
        }

        return result;
    }

    public int GetAvatarEntityIdByUid(int uid) {
        logger.debug("[LUA] Call unchecked GetAvatarEntityIdByUid with {}", uid);

        var entity =
                getSceneScriptManager().getScene().getEntities().values().stream()
                        .filter(e ->
                                e instanceof EntityAvatar
                                        && ((EntityAvatar) e).getPlayer().getUid() == uid)
                        .findFirst();
        return entity.map(GameEntity::getId).orElse(0);
    }

    public int GetChannellerSlabLoopDungeonLimitTime() {
        logger.warn("[LUA] Call unimplemented GetChannellerSlabLoopDungeonLimitTime");

        return 0;
    }

    public int GetContextGroupId() {
        logger.debug("[LUA] Call GetContextGroupId");
        EntityGadget gadget = getCurrentEntityGadget();
        if (gadget == null) return -1;

        return gadget.getGroupId();
    }

    public int GetCurTriggerCount() {
        logger.debug("[LUA] Call GetCurTriggerCount");

        return getSceneScriptManager().getTriggerCount();
    }

    public int GetEffigyChallengeMonsterLevel() {
        logger.warn("[LUA] Call unimplemented GetEffigyChallengeMonsterLevel");

        return 0;
    }

    public int GetEntityIdByConfigId(int configId) {
        logger.warn("[LUA] Call GetEntityIdByConfigId with {}", configId);

        var entity =
                getSceneScriptManager()
                        .getScene()
                        .getEntityByConfigId(configId, getCurrentGroup().get().id);
        return entity != null ? entity.getId() : 0;
    }

    public int GetGadgetConfigId(LuaTable params) {
        int id = params.get("gadget_eid").optint(0);
        var scene = getSceneScriptManager().getScene();
        // Group ability calls provide the source gadget through setCurrentEntity.
        var entity = id == 0 ? currentEntity.getIfExists() : scene.getEntityById(id);
        return entity instanceof EntityGadget && entity.getScene() == scene
                        && scene.getEntityById(entity.getId()) == entity
                ? entity.getConfigId() : 0;
    }

    public int GetGadgetIdByEntityId(int entityId) {
        logger.debug("[LUA] Call GetGadgetIdByEntityId with {}", entityId);
        var entity = getSceneScriptManager().getScene().getEntityById(entityId);
        if (!(entity instanceof EntityBaseGadget)) {
            return 0;
        }
        return ((EntityBaseGadget) entity).getGadgetId();
    }

    public int GetGadgetStateByConfigId(int groupId, int configId) {
        logger.debug("[LUA] Call GetGadgetStateByConfigId with {},{}", groupId, configId);
        val scene = getSceneScriptManager().getScene();
        val gadget =
                groupId == 0
                        ? scene.getEntityByConfigId(configId, getCurrentGroup().get().id)
                        : scene.getEntityByConfigId(configId, groupId);
        if (!(gadget instanceof EntityGadget)) {
            return -1;
        }
        return ((EntityGadget) gadget).getState();
    }

    public int GetGameHour() {
        logger.debug("[LUA] Call GetGameHour");
        return getSceneScriptManager().getScene().getWorld().getGameTimeHours();
    }

    private int groupMonsterCount(int groupId) {
        var manager = getSceneScriptManager();
        var scene = manager.getScene();
        var authored =
                scene.getBlossomManager() != null
                                && scene.getBlossomManager().isNativeCampGroup(groupId)
                        ? manager.getGroupById(groupId)
                        : null;
        return (int)
                scene.getEntities().values().stream()
                        .filter(entity ->
                                entity instanceof EntityMonster && entity.getGroupId() == groupId)
                        .filter(entity ->
                                groupId != WorldBossSpawnHelper.OCEANID_GROUP || entity.isAlive())
                        .filter(entity ->
                                authored == null
                                        || authored.monsters == null
                                        || authored.monsters.containsKey(entity.getConfigId()))
                        .count();
    }

    public int GetGroupMonsterCount() {
        int count = groupMonsterCount(currentGroup.get().id);
        logger.debug("[LUA] Call GetGroupMonsterCount = {}", count);
        return count;
    }

    public int GetGroupMonsterCountByGroupId(int groupId) {
        int count = groupMonsterCount(groupId);
        logger.debug("[LUA] Call GetGroupMonsterCountByGroupId with {} = {}", groupId, count);
        return count;
    }

    public int GetGroupSuite(int groupId) {
        if (groupId == 0 && SumeruScripts.withering(currentGroup.getIfExists()))
            groupId = resolveGroupId(groupId);
        logger.debug("[LUA] Call GetGroupSuite with {}", groupId);
        var instance = getSceneScriptManager().getGroupInstanceById(groupId);
        if (instance != null) return instance.getActiveSuiteId();
        return 0;
    }

    public int ChangeGroupTempValue(String name, int delta, LuaTable options) {
        var manager = getSceneScriptManager();
        int groupId = tempValueGroup(options);
        if (manager == null || groupId <= 0 || name == null || name.isEmpty()) return 1;
        synchronized (manager) {
            return manager.setGroupTempValue(groupId, name, manager.getGroupTempValue(groupId, name) + delta)
                    ? 0 : 1;
        }
    }

    public int GetGroupTempValue(String name, LuaTable options) {
        var manager = sceneScriptManager.getIfExists();
        int groupId = tempValueGroup(options);
        return manager == null || groupId <= 0 || name == null
                ? 0
                : manager.getGroupTempValue(groupId, name);
    }

    public int GetGroupVariableValue(String var) {
        int returnValue =
                getSceneScriptManager().getVariables(currentGroup.get().id).getOrDefault(var, 0);
        logger.debug("[LUA] Call GetGroupVariableValue with {} = {}", var, returnValue);
        return returnValue;
    }

    public int GetGroupVariableValueByGroup(String var, int groupId) {
        int returnValue = getSceneScriptManager().getVariables(groupId).getOrDefault(var, 0);
        logger.debug(
                "[LUA] Call GetGroupVariableValueByGroup with {},{} = {}",
                var,
                groupId,
                returnValue);
        return returnValue;
    }

    public int GetHostQuestState(int questId) {
        logger.debug("[LUA] Call GetHostQuestState with {}", questId);
        val player = getSceneScriptManager().getScene().getWorld().getHost();
        val quest = player.getQuestManager().getQuestById(questId);
        if (quest == null) {
            return QuestState.QUEST_STATE_NONE.getValue();
        }

        return quest.getState().getValue();
    }

    public int GetHuntingMonsterExtraSuiteIndexVec() {
        logger.warn("[LUA] Call unimplemented GetHuntingMonsterExtraSuiteIndexVec");

        return 0;
    }

    public int GetLanternRiteValue() {
        logger.warn("[LUA] Call unimplemented GetLanternRiteValue");

        return 0;
    }

    public int GetMonsterIdByEntityId(int entityId) {
        logger.debug("[LUA] Call GetMonsterIdByEntityId with {}", entityId);
        var entity = getSceneScriptManager().getScene().getEntityById(entityId);
        if (!(entity instanceof EntityMonster)) {
            return 0;
        }
        return ((EntityMonster) entity).getMonsterData().getId();
    }

    public int[] GetOpeningDungeonListByRosterId(int var1) {
        logger.warn("[LUA] Call unimplemented GetOpeningDungeonListByRosterId with {}", var1);
        return new int[] {0, 0};
    }

    public LuaTable GetPosByEntityId(int entityId) {
        logger.debug("[LUA] Call unchecked GetPosByEntityId with {}", entityId);

        var entity = getSceneScriptManager().getScene().getEntityById(entityId);
        return posToLua(entity != null ? entity.getPosition() : null);
    }

    public int GetOfferingLevel(int offeringId) {
        var manager = sceneScriptManager.getIfExists();
        if (manager == null
                || manager.getScene() == null
                || manager.getScene().getWorld() == null
                || manager.getScene().getWorld().getHost() == null
                || offeringId <= 0) return 0;
        return emu.grasscutter.game.entity.gadget.OfferingHelper.getLevel(
                manager.getScene().getWorld().getHost(), offeringId);
    }

    public int GetQuestState(int entityId, int questId) {
        logger.debug("[LUA] Call GetQuestState with {} {}", entityId, questId);

        val player = getSceneScriptManager().getScene().getWorld().getHost();
        val quest = player.getQuestManager().getQuestById(questId);
        if (quest == null) {
            return QuestState.QUEST_STATE_NONE.getValue();
        }

        return quest.getState().getValue();
    }

    public int GetRegionConfigId(LuaTable var1) {
        logger.debug("[LUA] Call GetRegionConfigId with {}", printTable(var1));
        var EntityId = var1.get("region_eid").toint();
        var entity = getSceneScriptManager().getScene().getScriptManager().getRegionById(EntityId);
        if (entity == null) {
            return -1;
        }
        return entity.getConfigId();
    }

    /** Eagle's Gate still opens on approach when the one-off Eye encounter is removed. */
    public int UnlockEaglesGate() {
        var scene = getSceneScriptManager().getScene();
        var group = currentGroup.getIfExists();
        if (scene.getId() != 3 || group == null || group.id != 133001112) return 1;
        var host = scene.getWorld().getHost();
        if (host.getScene() != scene || host.isScenePointForceLocked(3, 40)
                || host.isScenePointHidden(3, 40)) return 1;
        if (!host.getUnlockedScenePoints(3).contains(40)) {
            host.getProgressManager().unlockTransPoint(3, 40, false);
        }
        return 0;
    }

    public int GetRegionEntityCount(LuaTable table) {
        logger.debug("[LUA] Call GetRegionEntityCount with {}", printTable(table));
        var regionId = table.get("region_eid").toint();
        var entityType = table.get("entity_type").toint();
        var region = this.getSceneScriptManager().getRegionById(regionId);
        if (region == null) {
            return 0;
        }
        return (int)
                region.getEntities().stream()
                        .filter(e -> e >> ENTITY_ID_BIT_SHIFT == entityType)
                        .count();
    }

    public LuaTable GetRotationByEntityId(int entityId) {
        logger.debug("[LUA] Call unchecked GetRotationByEntityId with {}", entityId);

        var entity = getSceneScriptManager().getScene().getEntityById(entityId);
        return posToLua(entity != null ? entity.getRotation() : null);
    }

    public boolean IsGalleryStart(int id) {
        var group = currentGroup.getIfExists();
        return id > 0 && group != null
                && getSceneScriptManager().getGroupTempValue(group.id, "active_gallery") == id;
    }

    public LuaTable GetGroupAliveMonsterList(int groupId) {
        var result = new LuaTable();
        int i = 1;
        for (var entity : getSceneScriptManager().getScene().getEntities().values()) {
            if (entity instanceof EntityMonster monster && monster.getGroupId() == groupId && monster.isAlive())
                result.set(i++, LuaValue.valueOf(monster.getConfigId()));
        }
        return result;
    }

    public LuaTable GetPlatformPointArray(int configId) {
        var result = new LuaTable();
        var group = currentGroup.getIfExists();
        if (group == null) return result;
        var entity = getSceneScriptManager().getScene().getEntityByConfigId(configId, group.id);
        if (entity instanceof EntityGadget g && g.getRouteConfig() instanceof PointArrayRoute route) {
            result.set(1, LuaValue.valueOf(route.getPointArrayId()));
            result.set(2, LuaValue.valueOf(route.getCurrentPoint()));
        }
        return result;
    }

    public float GetGadgetHpPercent(int groupId, int configId) {
        var entity = getSceneScriptManager().getScene().getEntityByConfigId(configId, groupId);
        if (!(entity instanceof EntityGadget g)) return 0;
        float max = g.getFightProperty(FightProperty.FIGHT_PROP_MAX_HP);
        if (!(max > 0) || !Float.isFinite(max)) return 100;
        return Math.clamp(100f * g.getFightProperty(FightProperty.FIGHT_PROP_CUR_HP) / max, 0f, 100f);
    }

    public int SetGadgetHp(int groupId, int configId, float percent) {
        // The island party repair callback supplies a percentage, not absolute health.
        var group = currentGroup.getIfExists();
        if (group == null || group.id != groupId || (groupId != 199001001 && groupId != 199003126)
                || !(percent > 0) || !Float.isFinite(percent)) return 1;
        var scene = getSceneScriptManager().getScene();
        if (!(scene.getEntityByConfigId(configId, groupId) instanceof EntityGadget g)) return 1;
        float max = g.getFightProperty(FightProperty.FIGHT_PROP_MAX_HP);
        if (!(max > 0) || !Float.isFinite(max)) return 1;
        g.setFightProperty(FightProperty.FIGHT_PROP_CUR_HP, max * (Math.min(percent, 100f) / 100f));
        scene.broadcastPacket(new PacketEntityFightPropUpdateNotify(g, FightProperty.FIGHT_PROP_CUR_HP));
        return 0;
    }

    public LuaTable GetSceneUidList() {
        logger.debug("[LUA] Call GetSceneUidList");
        var result = new LuaTable();
        var scriptManager = sceneScriptManager.getIfExists();
        if (scriptManager == null) return result;
        int index = 1;
        for (var player : scriptManager.getScene().getPlayers()) {
            result.set(index++, LuaValue.valueOf(player.getUid()));
        }
        return result;
    }

    public long GetServerTime() {
        logger.debug("[LUA] Call unchecked GetServerTime");

        return new Date().getTime();
    }

    public int GetSceneOwnerUid() {
        return getSceneScriptManager().getScene().getHost().getUid();
    }

    public boolean IsChallengeStartedByChallengeId(int id) {
        var challenge = getSceneScriptManager().getScene().getChallenge();
        return challenge != null && challenge.inProgress() && challenge.getChallengeId() == id
                && challenge.getGroup() == currentGroup.getIfExists();
    }

    public int RemoveExtraFlowSuite(int groupId, int suite, int policy) {
        if (groupId == 133301508 && suite == 2) {
            RemoveExtraGroupSuite(groupId, suite);
            // An incorrect sequence returns to the initial, unlit activator.
            return SetGadgetStateByConfigId(508001, ScriptGadgetState.Default);
        }
        if (!emu.grasscutter.game.world.TimeTrial.flowTrial(groupId)) return -1;
        return RemoveExtraGroupSuite(groupId, suite);
    }

    public int KillExtraFlowSuite(int groupId, int suite, int policy) {
        if (!emu.grasscutter.game.world.TimeTrial.flowTrial(groupId)) return -1;
        return KillExtraGroupSuite(groupId, suite);
    }

    public int SetFlowSuite(int groupId, int suite) {
        var instance = getSceneScriptManager().getGroupInstanceById(groupId);
        if (InazumaScripts.flow(instance)) return InazumaScripts.checkpoint(instance, suite);
        if (!emu.grasscutter.game.world.TimeTrial.flowTrial(groupId)) return -1;
        return GoToFlowSuite(groupId, suite);
    }

    public int AddExtraFlowSuite(int groupId, int suite, int policy) {
        var instance = getSceneScriptManager().getGroupInstanceById(groupId);
        if (InazumaScripts.flow(instance)) return AddExtraGroupSuite(groupId, suite);
        if (groupId == 133301508 && (suite == 1 || suite == 2)) return GoToGroupSuite(groupId, suite);
        if (emu.grasscutter.game.world.TimeTrial.flowTrial(groupId))
            return AddExtraGroupSuite(groupId, suite);
        if (suite != 2 || policy != 1) return -1;
        return advanceDreams(groupId, suite);
    }

    public int GoToFlowSuite(int groupId, int suite) {
        var instance = getSceneScriptManager().getGroupInstanceById(groupId);
        if (InazumaScripts.flow(instance)) {
            var route = instance.getLuaGroup();
            if (route.getSuiteByIndex(suite) == null) return -1;
            var previous = route.getSuiteByIndex(instance.getActiveSuiteId());
            if (previous != null && suite != instance.getActiveSuiteId())
                getSceneScriptManager().removeGroupSuite(route, previous);
            if (AddExtraGroupSuite(groupId, suite) != 0) return -1;
            return InazumaScripts.checkpoint(instance, suite);
        }
        if (groupId == 133301508 && suite == 3) {
            RemoveExtraGroupSuite(groupId, 2);
            return GoToGroupSuite(groupId, suite);
        }
        if (groupId == 133210208) {
            if (suite != 2 && suite != 3 && suite != 5) return -1;
            if (suite == 5) RemoveExtraGroupSuite(groupId, 4);
            return GoToGroupSuite(groupId, suite);
        }
        if (emu.grasscutter.game.world.TimeTrial.flowTrial(groupId)) {
            if (suite == 1) return RemoveExtraGroupSuite(groupId, 3);
            if (suite != 3) return -1;
            RemoveExtraGroupSuite(groupId, 2);
            var group = getSceneScriptManager().getGroupById(groupId);
            for (var gadget : group.getSuiteByIndex(3).sceneGadgets) {
                if (gadget.gadget_id == 70350083 || gadget.gadget_id == 70350084)
                    SetGadgetStateByConfigId(gadget.config_id, ScriptGadgetState.GearStop);
            }
            return GoToGroupSuite(groupId, suite);
        }
        if (suite != 3) return -1;
        return advanceDreams(groupId, suite);
    }

    private int advanceDreams(int groupId, int suite) {
        if (groupId != emu.grasscutter.game.world.PuzzleDomains.DREAMS) return -1;
        var manager = getSceneScriptManager();
        var instance = manager.getGroupInstanceById(groupId);
        if (instance == null || instance.getActiveSuiteId() != suite - 1) return -1;
        if (!manager.refreshGroupSuite(groupId, suite)) return -1;
        instance.save();
        return 0;
    }

    public int GoToGroupSuite(int groupId, int suite) {
        logger.debug("[LUA] Call GoToGroupSuite with {},{}", groupId, suite);
        SceneGroup group = getSceneScriptManager().getGroupById(groupId);
        SceneGroupInstance groupInstance = getSceneScriptManager().getGroupInstanceById(groupId);
        if (group == null || groupInstance == null || group.monsters == null) {
            return 1;
        }
        var suiteData = group.getSuiteByIndex(suite);
        if (suiteData == null) {
            return 1;
        }

        if (groupInstance.getActiveSuiteId() == 0 || groupInstance.getActiveSuiteId() != suite) {
            groupInstance.getDeadEntities().clear();
            this.getSceneScriptManager().addGroupSuite(groupInstance, suiteData);
            groupInstance.setActiveSuiteId(suite);
        }

        return 0;
    }

    public int InitTimeAxis(String identifier, int[] delays, boolean shouldLoop) {
        var manager = sceneScriptManager.getIfExists();
        var group = currentGroup.getIfExists();
        if (manager == null
                || group == null
                || identifier == null
                || identifier.isBlank()
                || delays == null
                || delays.length == 0) return 1;
        int previousOffset = 0;
        for (int offset : delays) {
            if (offset < previousOffset) return 1;
            previousOffset = offset;
        }
        if (shouldLoop && previousOffset == 0) return 1;
        // The water-level deck is static, so it uses the native sink timeout to acknowledge tiles.
        if (group.id == WorldBossSpawnHelper.OCEANID_GROUP
                && "sink".equals(identifier)
                && !shouldLoop
                && delays.length == 1) delays = new int[] {4};
        return manager.initTimeAxis(
                        new SceneTimeAxis(manager, group.id, identifier, delays, shouldLoop))
                ? 0
                : 1;
    }

    public boolean IsPlayerAllAvatarDie(int sceneUid) {
        logger.debug("[LUA] Call IsPlayerAllAvatarDie with {}", sceneUid);
        var manager = sceneScriptManager.getIfExists();
        if (manager == null) return false;
        for (var player : manager.getScene().getPlayers()) {
            if (player.getUid() != sceneUid || player.getTeamManager() == null) continue;
            var team = player.getTeamManager().getActiveTeam();
            synchronized (team) {
                return !team.isEmpty() && team.stream().noneMatch(EntityAvatar::isAlive);
            }
        }
        return false;
    }

    /** Use Lua's explicit target group when a quest event affects another group. */
    static int killEntityTargetGroup(int requestedGroupId, int currentGroupId) {
        return requestedGroupId > 0 ? requestedGroupId : currentGroupId;
    }

    public int KillEntityByConfigId(LuaTable table) {
        logger.debug("[LUA] Call KillEntityByConfigId with {}", printTable(table));
        var configId = table.get("config_id");
        if (!configId.isnumber() || configId.toint() <= 0) return 1;
        var groupValue = table.get("group_id");
        var activeGroup = getCurrentGroup().get();
        int groupId =
                killEntityTargetGroup(
                        groupValue.isnumber() ? groupValue.toint() : 0,
                        activeGroup != null ? activeGroup.id : 0);
        if (groupId <= 0) return 1;
        var scriptManager = getSceneScriptManager();
        // Q39403 can remove an off-grid seal gadget from another Lua group.
        // Record the explicit script kill before looking up a spawned entity.
        var group = scriptManager.getGroupById(groupId);
        if (group != null && group.gadgets != null && group.gadgets.containsKey(configId.toint())) {
            var instance = scriptManager.getGroupInstanceById(groupId);
            if (instance != null
                    && !SumeruScripts.trampoline(groupId)
                    && !emu.grasscutter.game.world.TimeTrial.temporaryOperator(group, configId.toint())
                    && instance.markScriptGadgetDestroyed(configId.toint())) {
                instance.save();
            }
        }
        var entity = scriptManager.getScene().getEntityByConfigId(configId.toint(), groupId);
        if (entity != null) {
            getSceneScriptManager().getScene().killEntity(entity, 0);
        }
        return 0;
    }

    public int KillExtraGroupSuite(int groupId, int suite) {
        logger.debug("[LUA] Call KillExtraGroupSuite with {},{}", groupId, suite);
        SceneGroup group = getSceneScriptManager().getGroupById(groupId);
        if (group == null || group.monsters == null) {
            return 1;
        }
        var suiteData = group.getSuiteByIndex(suite);
        if (suiteData == null) {
            return 1;
        }
        this.getSceneScriptManager().killGroupSuite(group, suiteData);
        return 0;
    }

    public int KillGroupEntity(LuaTable var1) {
        logger.debug("[LUA] Call KillGroupEntity with {}", printTable(var1));

        var sceneManager = sceneScriptManager.getIfExists();
        var groupId = var1.get("group_id").optint(-1);
        var killPolicyId = var1.get("kill_policy").optint(-1);
        var gadgetList = var1.get("gadgets");
        if (groupId == -1 || sceneManager == null) {
            return 1;
        }
        var group = sceneManager.getGroupById(groupId);
        if (group == null) {
            return 2;
        }
        if (killPolicyId != -1) {
            var killPolicy = GroupKillPolicy.values()[killPolicyId];
            return killGroupEntityWithPolicy(sceneManager, group, killPolicy);
        }
        return killGroupEntityWithTable(sceneManager, group, var1);
    }

    public int MarkPlayerAction(int var1, int var2, int var3) {
        logger.warn("[LUA] Call unimplemented MarkPlayerAction with {},{},{}", var1, var2, var3);

        return 0;
    }

    public int ModifyClimatePolygonParamTable(int areaId, LuaTable params) {
        var scene = getSceneScriptManager().getScene();
        if (areaId == 1 && SignoraCombatStartHelper.isWeeklyArena(scene)) {
            int climate = params.get("climate_type").optint(scene.getSignoraClimate());
            if (climate != 0 && climate != 3 && climate != 4) return 1;
            if (scene.getSignoraClimate() != climate) {
                scene.setSignoraClimate(climate);
                if (climate == 0) {
                    var moths =
                            scene.getEntities().values().stream()
                                    .filter(SignoraCombatStartHelper::isCrimsonLotusMoth)
                                    .toList();
                    scene.removeEntities(
                            moths,
                            VisionType.VisionType_VISION_REMOVE);
                }
                scene.getPlayers().stream()
                        .filter(p -> p.getSceneLoadState() == Player.SceneLoadState.LOADED)
                        .forEach(p -> SignoraCombatStartHelper.syncClimate(p, climate));
            }
            return 0;
        }
        logger.warn("[LUA] Unimplemented climate polygon {} {}", areaId, printTable(params));

        return 0;
    }

    public int ModifyFatherChallengeProperty(int challengeId, int propertyTypeIndex, int value) {
        val propertyType = FatherChallengeProperty.values()[propertyTypeIndex];
        logger.warn(
                "[LUA] Call unimplemented ModifyFatherChallengeProperty with {} {} {}",
                challengeId,
                propertyType.name(),
                value);

        return 0;
    }

    public int MoveAvatarByPointArray(int uid, int targetId, LuaTable var3, String var4) {
        logger.warn(
                "[LUA] Call unimplemented MoveAvatarByPointArray with {} {} {} {}",
                uid,
                targetId,
                printTable(var3),
                var4);

        return 0;
    }

    public int MoveAvatarByPointArrayWithTemplate(
            int uid, int pointarray_id, int[] routelist, int var4, LuaTable var5) {
        logger.warn(
                "[LUA] Call unimplemented MoveAvatarByPointArrayWithTemplate with {} {} {} {} {}",
                uid,
                pointarray_id,
                routelist,
                var4,
                printTable(var5));

        return 0;
    }

    public int MovePlayerToPos(LuaTable var1) {
        logger.debug("[LUA] Call unchecked MovePlayerToPos with {}", printTable(var1));

        return TransPlayerToPos(var1);
    }

    /** A same-scene transfer changes coordinates before the player finishes loading. */
    public boolean IsApepFinalArenaLoaded() {
        var scene = getSceneScriptManager().getScene();
        if (scene.getId() != 20179 || scene.getPlayers().isEmpty()) return false;
        var center = new Position(300f, 10.271f, 100f);
        return scene.getPlayers().stream().allMatch(player ->
                player.getSceneLoadState() == Player.SceneLoadState.LOADED
                        && player.getPosition().computeDistance(center) <= 35);
    }

    private EntityMonster narwhalBoss() {
        var group = currentGroup.getIfExists();
        if (group == null || group.id != 220199001) return null;
        return emu.grasscutter.game.dungeons.NarwhalDevour.boss(getSceneScriptManager().getScene());
    }

    public boolean BeginNarwhalDevour() {
        var boss = narwhalBoss();
        return boss != null && boss.getNarwhalDevour().begin(boss);
    }

    public boolean PrepareNarwhalShadow() {
        var boss = narwhalBoss();
        return boss != null && boss.getNarwhalDevour().prepareShadow(boss.getScene());
    }

    public int CancelNarwhalDevour() {
        var boss = narwhalBoss();
        if (boss != null) boss.getNarwhalDevour().cancel();
        return 0;
    }

    public boolean DefeatNarwhalShadow() {
        var boss = narwhalBoss();
        return boss != null && boss.getNarwhalDevour().defeated(boss);
    }

    public int ReturnFromMoonwitherRealm() {
        var scene = getSceneScriptManager().getScene();
        var group = currentGroup.getIfExists();
        if (scene.getId() != 20335 || group == null || group.id != 220335001) return 1;

        for (var player : List.copyOf(scene.getPlayers())) {
            if (!isInsideMoonwitherRealm(player, scene)) continue;
            var team = player.getTeamManager().getEntity();
            if (team != null) {
                // The exit portal uses this team value to restore the main-arena visuals and move the avatar.
                player.sendPacket(new PacketServerGlobalValueChangeNotify(team, "_TRASPORT_TYPE", 2f));
            }
            scene.getScheduler().scheduleDelayedTask(() -> {
                if (!isInsideMoonwitherRealm(player, scene)) return;
                player.getWorld().transferPlayerToScene(player, TeleportProperties.builder()
                        .sceneId(scene.getId())
                        .teleportType(TeleportType.SCRIPT)
                        .enterReason(Lua)
                        .enterType(EnterTypeOuterClass.EnterType.EnterType_ENTER_GOTO)
                        .teleportTo(new Position(800.1f, 1200.1f, 817.5f))
                        .teleportRot(new Position(0, 180, 0))
                        .build());
            }, 2);
        }
        return 0;
    }

    private static boolean isInsideMoonwitherRealm(Player player, Scene scene) {
        return player.getScene() == scene && player.getPosition().getX() < -450;
    }

    public int PlayCutScene(int cutsceneId, int var2) {
        logger.debug("[LUA] Call PlayCutScene with {} {}", cutsceneId, var2);
        var scriptManager = getSceneScriptManager();
        getCurrentGroup().ifPresent(group -> scriptManager.registerCutscene(cutsceneId, group.id));
        if (emu.grasscutter.config.Configuration.GAME_OPTIONS.disableCutscenes) {
            logger.debug("Cutscene {} suppressed by game.disableCutscenes.", cutsceneId);
            scriptManager.finishCutscene(cutsceneId);
            return 0;
        }
        // Scene triggers need the client's finish acknowledgement to resume after the movie.
        var scene = scriptManager.getScene();
        boolean soloSkippable = scene.getId() == 20214 || (scene.getId() == 20342 && cutsceneId == 213);
        boolean waitForOthers = !soloSkippable || scene.getPlayers().size() > 1;
        scene.broadcastPacket(new PacketCutsceneBeginNotify(cutsceneId, waitForOthers));

        return 0;
    }

    public int PlayCutSceneWithParam(int cutsceneId, int var2, LuaTable var3) {
        logger.warn("[LUA] Call unimplemented PlayCutScene with {} {} {}", cutsceneId, var2, var3);

        return 0;
    }

    public void PrintGroupWarning(String message) {
        logger.warn("[LUA] {}", message);
    }

    public void PrintContextLog(String msg) {
        var group = currentGroup.getIfExists();
        var manager = sceneScriptManager.getIfExists();
        if (msg != null
                && msg.contains("LUA_WARNING")
                && group != null
                && manager != null
                && manager.getScene().getBlossomManager() != null
                && manager.getScene().getBlossomManager().isNativeCampGroup(group.id)) {
            logger.warn("Ley-line Lua warning group={} {}", group.id, msg);
        } else {
            printLog("PrintContextLog", msg);
        }
    }

    public void PrintLog(String msg) {
        printLog("PrintLog", msg);
    }

    /** The reward is rolled and charged once by Java at claim time. */
    public int RefreshBlossomDropRewardByGroupId(int groupId) {
        var group = currentGroup.getIfExists();
        return group != null && group.id == groupId ? 0 : 1;
    }

    /** Route the original blossom suite refresh through the existing scene group engine. */
    public int RefreshBlossomGroup(LuaTable table) {
        var manager = sceneScriptManager.getIfExists();
        var group = currentGroup.getIfExists();
        if (manager == null || group == null) return 1;
        int requested = table.get("group_id").optint(0);
        int groupId = requested == 0 ? group.id : requested;
        int suite = table.get("suite").optint(0);
        var instance = manager.getGroupInstanceById(groupId);
        if (instance == null
                || instance.getLuaGroup() == null
                || instance.getLuaGroup().getSuiteByIndex(suite) == null) return 1;
        return manager.refreshGroup(instance, suite, table.get("exclude_prev").optboolean(false))
                        == 0
                ? 1
                : 0;
    }

    public int RefreshGroup(LuaTable table) {
        int groupId = table.get("group_id").optint(0);
        int suite = table.get("suite").optint(0);
        boolean excludePrev = table.get("exclude_prev").optboolean(false);
        int refreshLevelRevise = table.get("refresh_level_revise").optint(0);

        var manager = sceneScriptManager.getIfExists();
        if (manager == null) {
            logger.warn("[LUA] RefreshGroup without scene context for group {}", groupId);
            return 1;
        }

        var currentEvent = callParams.getIfExists();

        // The tablets have already reset to Default and removed their targets in the fail
        // handler. Refreshing the one-off tablet as well removes the only way to retry.
        if ((groupId == 111101055 || groupId == 111101056 || groupId == 111101087) && suite == 1
                && currentEvent != null && currentEvent.type == EventType.EVENT_CHALLENGE_FAIL)
            return 0;

        // This Qingyun Peak gadget is part of suite 1. Refreshing that suite from its creation
        // event spawns the same gadget and queues another identical event.
        if (isQingyunCreationRefresh(manager.getScene().getId(), groupId, suite, currentEvent)) {
            return 0;
        }

        SceneGroupInstance groupInstance = manager.getGroupInstanceById(groupId);
        if (groupInstance == null) {
            logger.warn("[LUA] trying to refresh unloaded group {}", groupId);
            return 1;
        }

        if (isSelfCreationRefresh(groupInstance, suite, currentEvent)) {
            logger.debug(
                    "[LUA] Suppressing recursive RefreshGroup(group={}, suite={}) triggered by"
                        + " gadget create {}",
                    groupId,
                    suite,
                    currentEvent.param1);
            return 0;
        }

        if (refreshLevelRevise != 0) {
            logger.warn(
                    "[LUA] RefreshGroup refresh_level_revise={} is not implemented for group {}",
                    refreshLevelRevise,
                    groupId);
        }

        manager.refreshGroup(groupInstance, suite, excludePrev);
        // Only re-enable a previously unlocked pedestal on failure. Initial load stays locked.
        if (groupId == 177007002 && suite == 1 && currentEvent != null
                && currentEvent.type == EventType.EVENT_CHALLENGE_FAIL)
            SetGadgetStateByConfigId(2006, ScriptGadgetState.Default);
        return 0;
    }

    static boolean isSelfCreationRefresh(
            SceneGroupInstance groupInstance, int suite, ScriptArgs event) {
        if (groupInstance == null
                || event == null
                || event.type != EventType.EVENT_GADGET_CREATE
                || event.getGroupId() != groupInstance.getGroupId()
                || suite <= 0
                || groupInstance.getActiveSuiteId() != suite) {
            return false;
        }
        var luaGroup = groupInstance.getLuaGroup();
        if (luaGroup == null) return false;
        var suiteData = luaGroup.getSuiteByIndex(suite);
        return suiteData != null
                && suiteData.gadgets != null
                && suiteData.gadgets.contains(event.param1);
    }

    static boolean isQingyunCreationRefresh(int sceneId, int groupId, int suite, ScriptArgs event) {
        return sceneId == 3
                && groupId == 133103157
                && suite == 1
                && event != null
                && event.type == EventType.EVENT_GADGET_CREATE
                && event.getGroupId() == groupId
                && event.param1 == 157001;
    }

    public int RefreshHuntingClueGroup() {
        logger.warn("[LUA] Call unimplemented RefreshHuntingClueGroup");

        return 0;
    }

    public int RemoveEntityByConfigId(int groupId, int entityType, int configId) {
        logger.debug("[LUA] Call RemoveEntityByConfigId");
        val entity = getSceneScriptManager().getScene().getEntityByConfigId(configId, groupId);
        if (entity == null || entity.getEntityType().getValue() != entityType) {
            return 1;
        }
        getSceneScriptManager()
                .getScene()
                .removeEntity(entity, VisionType.VisionType_VISION_REMOVE);
        return 0;
    }

    public int RemoveExtraGroupSuite(int groupId, int suite) {
        groupId = resolveGroupId(groupId);
        logger.debug("[LUA] Call RemoveExtraGroupSuite with {},{}", groupId, suite);
        SceneGroup group = getSceneScriptManager().getGroupById(groupId);
        if (group == null || group.monsters == null) {
            return 1;
        }
        var suiteData = group.getSuiteByIndex(suite);
        if (suiteData == null) {
            return 1;
        }
        this.getSceneScriptManager().removeGroupSuite(group, suiteData);
        return 0;
    }

    public int RevokePlayerShowTemplateReminder(int var1, LuaValue var2) {
        logger.warn("[LUA] Call unimplemented RevokePlayerShowTemplateReminder {} {}", var1, var2);

        return 0;
    }

    public int ScenePlaySound(LuaTable soundInfo) {
        logger.debug("[LUA] Call ScenePlaySound with {}", printTable(soundInfo));
        val luaSoundName = soundInfo.get("sound_name");
        val luaIsBroadcast = soundInfo.get("is_broadcast");
        val luaPlayPosition = soundInfo.get("play_pos");
        val luaPlayType = soundInfo.get("play_type");
        val soundName = luaSoundName.optjstring(null);
        val isBroadcast = luaIsBroadcast.optboolean(true);
        val playPosition = luaToPos(luaPlayPosition);
        val playType = luaPlayType.optint(0);
        sceneScriptManager
                .get()
                .getScene()
                .broadcastPacket(
                        new PacketScenePlayerSoundNotify(playPosition, soundName, playType));
        return 0;
    }

    public int sendCloseCommonTipsToClient() {
        logger.debug("[LUA] Call unchecked sendCloseCommonTipsToClient");
        sceneScriptManager.get().getScene().broadcastPacket(new PacketCloseCommonTipsNotify());
        return 0;
    }

    public int SendServerMessageByLuaKey(String var1, int[] var2) {
        logger.warn("[LUA] Call unimplemented SendServerMessageByLuaKey with {} {}", var1, var2);

        return 0;
    }

    public int sendShowCommonTipsToClient(String title, String content, int closeTime) {
        logger.debug(
                "[LUA] Call sendShowCommonTipsToClient with {}, {}, {}", title, content, closeTime);
        sceneScriptManager
                .get()
                .getScene()
                .broadcastPacket(new PacketShowCommonTipsNotify(title, content, closeTime));
        return 0;
    }

    public int SetBlossomScheduleStateByGroupId(int groupId, int state) {
        var manager = sceneScriptManager.getIfExists();
        if (manager == null || manager.getScene().getBlossomManager() == null) return 1;
        return manager.getScene().getBlossomManager().setBlossomScheduleState(groupId, state);
    }

    public int SetEntityServerGlobalValueByConfigId(int cfgId, String sgvName, int value) {
        logger.debug(
                "[LUA] Call SetEntityServerGlobalValueByConfigId with {}, {}, {}",
                cfgId,
                sgvName,
                value);
        var scriptManager = this.getSceneScriptManager();
        if (scriptManager == null) return 1;
        var scene = scriptManager.getScene();
        var entity = scene.getEntityByConfigId(cfgId, getCurrentGroup().get().id);
        if (entity == null) return 2;
        scene.runWhenHostInitialized(() ->
                scene.broadcastPacket(
                        new PacketServerGlobalValueChangeNotify(entity, sgvName, value)));
        return 0;
    }

    public int SetEntityServerGlobalValueByEntityId(int entityId, String sgvName, int value) {
        logger.debug(
                "[LUA] Call SetEntityServerGlobalValueByEntityId with {}, {}, {}",
                entityId,
                sgvName,
                value);
        var scriptManager = this.getSceneScriptManager();
        if (scriptManager == null) return 1;
        var scene = scriptManager.getScene();
        scene.runWhenHostInitialized(() ->
                scene.broadcastPacket(
                        new PacketServerGlobalValueChangeNotify(entityId, sgvName, value)));
        return 0;
    }

    public int SetEnvironmentEffectState(int var1, String var2, int[] var3, int[] var4) {
        logger.warn(
                "[LUA] Call unimplemented SetEnvironmentEffectState with {} {} {} {}",
                var1,
                var2,
                var3,
                var4);
        return 0;
    }

    public int SetGadgetEnableInteract(int groupId, int configId, boolean enable) {
        logger.debug("[LUA] Call SetGadgetEnableInteract with {} {} {}", groupId, configId, enable);

        EntityGadget gadget = null;

        // ExecuteGadgetLua controller callbacks carry currentEntity but do not necessarily
        // install a SceneScriptManager context. Prefer the exact context gadget first.
        var current = getCurrentEntityGadget();
        if (current != null
                && current.getGroupId() == groupId
                && current.getConfigId() == configId) {
            gadget = current;
        }

        // Group scripts normally have SceneScriptManager context, so retain the scene lookup
        // for calls targeting another gadget.
        if (gadget == null) {
            var manager = sceneScriptManager.getIfExists();
            if (manager != null && manager.getScene() != null) {
                var entity = manager.getScene().getEntityByConfigId(configId, groupId);
                if (entity instanceof EntityGadget found) {
                    gadget = found;
                }
            }
        }

        if (gadget == null) {
            logger.warn(
                    "SetGadgetEnableInteract: no gadget group={} config={} enable={}",
                    groupId,
                    configId,
                    enable);
            return -1;
        }
        if (enable) {
            try {
                emu.grasscutter.game.entity.gadget.GatherInteractHelper.onGatherReady(gadget);
            } catch (Throwable ignored) {
            }
            if (!gadget.isInteractEnabled()) {
                gadget.setInteractEnabled(true);
            }
        } else {
            try {
                emu.grasscutter.game.entity.gadget.GatherInteractHelper.markGatherInteractDisabled(
                        gadget);
            } catch (Throwable ignored) {
            }
            gadget.setInteractEnabled(false);
        }
        return 0;
    }

    public int SetGadgetStateByConfigId(int configId, int gadgetState) {
        logger.debug(
                "[LUA] Call SetGadgetStateByConfigId with {},{}, current group {}",
                configId,
                gadgetState,
                getCurrentGroup().get().id);
        GameEntity entity =
                getSceneScriptManager()
                        .getScene()
                        .getEntityByConfigId(configId, getCurrentGroup().get().id);
        if (!(entity instanceof EntityGadget gadget)) {
            return 1;
        }
        gadget.updateState(gadgetState);
        return 0;
    }

    public int SetGroupGadgetStateByConfigId(int groupId, int configId, int gadgetState) {
        groupId = resolveGroupId(groupId);
        logger.debug(
                "[LUA] Call SetGroupGadgetStateByConfigId with {},{},{}",
                groupId,
                configId,
                gadgetState);
        val entity = getSceneScriptManager().getScene().getEntityByConfigId(configId, groupId);
        if (!(entity instanceof EntityGadget gadget)) {
            // Same story as SetWorktopOptionsByGroupId: the caller aborts on this, so say which
            // gadget was missing rather than failing the whole Lua action quietly.
            logger.warn(
                    "SetGroupGadgetStateByConfigId: no gadget {} in group {} of scene {}",
                    configId,
                    groupId,
                    getSceneScriptManager().getScene().getId());
            return -1;
        }
        int previous = gadget.getState();
        gadget.updateState(gadgetState);
        if (gadget.getState() != previous)
            OceanidCombat.onGadgetState(gadget, previous, gadget.getState());
        return 0;
    }

    public int SetGroupReplaceable(int groupId, boolean value) {
        logger.debug("[LUA] Call unchecked SetGroupReplaceable with {} {}", groupId, value);
        var group = getSceneScriptManager().getGroupById(groupId);
        if (group != null && group.is_replaceable != null) {
            group.is_replaceable.value = value;
            return 0;
        }
        return 1;
    }

    public int SetGroupTempValue(String name, int value, LuaTable options) {
        var manager = sceneScriptManager.getIfExists();
        int groupId = tempValueGroup(options);
        if (manager == null || groupId <= 0 || name == null) return 1;
        return manager.setGroupTempValue(groupId, name, value) ? 0 : 1;
    }

    private int tempValueGroup(LuaTable options) {
        int explicitGroup = options == null ? 0 : options.get(1).optint(0);
        if (explicitGroup > 0) return explicitGroup;
        var group = currentGroup.getIfExists();
        return group == null ? 0 : group.id;
    }

    public int SetGroupVariableValue(String var, int value) {
        logger.debug("[LUA] Call SetGroupVariableValue with {},{}", var, value);
        val groupId = currentGroup.get().id;
        if (groupId == emu.grasscutter.game.quest.LiyueRuneRoom.GROUP && "Turn".equals(var)
                && value >= 1 && value <= 4 && getSceneScriptManager().getScene().getId() == 20128) {
            emu.grasscutter.game.quest.LiyueRuneRoom.turn(getSceneScriptManager(), value);
            return 0;
        }
        val variables = getSceneScriptManager().getVariables(groupId);
        val old = variables.getOrDefault(var, value);
        if ("PlayPhase".equals(var) && old == value && SumeruScripts.withering(currentGroup.get()))
            return 0;
        variables.put(var, value);
        getSceneScriptManager()
                .callEvent(
                        new ScriptArgs(groupId, EventType.EVENT_VARIABLE_CHANGE, value, old)
                                .setEventSource(var));
        return 0;
    }

    public int SetGroupVariableValueByGroup(String var, int value, int groupId) {
        logger.debug("[LUA] Call SetGroupVariableValueByGroup with {},{},{}", var, value, groupId);
        val variables = getSceneScriptManager().getVariables(groupId);
        val old = variables.getOrDefault(var, value);
        variables.put(var, value);
        getSceneScriptManager()
                .callEvent(
                        new ScriptArgs(groupId, EventType.EVENT_VARIABLE_CHANGE, value, old)
                                .setEventSource(var));
        return 0;
    }

    public int SetHandballGalleryBallPosAndRot(
            int galleryId, LuaTable position, LuaTable rotation) {
        logger.warn(
                "[LUA] Call unimplemented SetHandballGalleryBallPosAndRot with {} {} {}",
                galleryId,
                printTable(position),
                printTable(rotation));

        return 0;
    }

    public int SetIsAllowUseSkill(int canUse) {
        logger.debug("[LUA] Call SetIsAllowUseSkill with {}", canUse);
        getSceneScriptManager()
                .getScene()
                .broadcastPacket(new PacketCanUseSkillNotify(canUse == 1));
        return 0;
    }

    public int SetMonsterBattleByGroup(int configId, int groupId) {
        logger.debug("[LUA] Call SetMonsterBattleByGroup with {} {}", configId, groupId);

        // Hard-disable ForceAlert from LUA. ENTER_REGION false-fires on group load under the
        // player and MonsterForceAlertNotify plays the hilichurl charge horn globally via
        // broadcast. Real aggro still happens through normal AI / damage.
        return 0;
    }

    public int SetPlatformPointArray(
            int entityConfigId, int pointArrayId, int[] var3, LuaTable var4) {
        var scene = getSceneScriptManager().getScene();
        var group = currentGroup.getIfExists();
        if (scene.getId() == 20129 && group != null && group.id >= 220129016 && group.id <= 220129019) {
            return CompassRoute.move(scene, group.id, entityConfigId, pointArrayId, var3);
        }
        if (scene.getId() == 20111 && group != null)
            return PoliceStationWall.move(scene, group.id, entityConfigId, pointArrayId, var3);
        logger.debug(
                "[LUA] Call unchecked SetPlatformPointArray with {} {} {} {}",
                entityConfigId,
                pointArrayId,
                var3,
                printTable(var4));

        val entity =
                getSceneScriptManager()
                        .getScene()
                        .getEntityByConfigId(entityConfigId, getCurrentGroup().get().id);
        if (entity == null) {
            return 1;
        }
        if (!(entity instanceof EntityGadget entityGadget)) {
            return 2;
        }

        if (scene.getId() == 3 && group != null && group.id == 133401005 && entityConfigId == 5001
                && pointArrayId == 340100001 && var3 != null && var3.length == 1)
            return TrialRoute.lift(entityGadget, var3[0]);

        if (group != null && "Seelie".equals(group.inazuma) && entityGadget.getGadgetId() == 70350292)
            return TrialRoute.move(entityGadget, pointArrayId, var3);

        if (group != null && SumeruScripts.oasis(group.id) && entityGadget.getGadgetId() == 70290606)
            return TrialRoute.move(entityGadget, pointArrayId, var3);
        if (group != null && group.timeTrial
                && (entityGadget.getGadgetId() == 70290529
                        || (group.id == 177008022 && entityConfigId == 22056)))
            return emu.grasscutter.game.entity.gadget.platform.TrialRoute.move(entityGadget, pointArrayId, var3);

        synchronized (entityGadget) {
            var routeConfig = entityGadget.getRouteConfig();
            if (!(routeConfig instanceof PointArrayRoute)) {
                // A config route's scheduled points must not keep moving the gadget after the swap.
                entityGadget.invalidatePlatformRouteRun();
                if (routeConfig instanceof ConfigRoute configRoute) {
                    for (int id : configRoute.getScheduledIndexes()) {
                        sceneScriptManager.get().getScene().getScheduler().cancelTask(id);
                    }
                    configRoute.getScheduledIndexes().clear();
                }
                routeConfig = new PointArrayRoute((entityGadget).getMetaGadget());
                entityGadget.setRouteConfig(routeConfig);
            }

            val configRoute = (PointArrayRoute) routeConfig;

            if (configRoute.getPointArrayId() == pointArrayId) {
                return -1;
            }

            configRoute.setPointArrayId(pointArrayId);
        }

        sceneScriptManager
                .get()
                .getScene()
                .broadcastPacket(new PacketPlatformChangeRouteNotify(entityGadget));

        return -1;
    }

    public int SetPlatformRouteId(int entityConfigId, int routeId) {
        logger.debug("[LUA] Call SetPlatformRouteId {} {}", entityConfigId, routeId);

        val entity =
                getSceneScriptManager()
                        .getScene()
                        .getEntityByConfigId(entityConfigId, getCurrentGroup().get().id);
        if (entity == null) {
            return 1;
        }
        if (!(entity instanceof EntityGadget entityGadget)) {
            return 2;
        }

        synchronized (entityGadget) {
            var routeConfig = entityGadget.getRouteConfig();
            if (!(routeConfig instanceof ConfigRoute)) {
                routeConfig = new ConfigRoute(entityGadget.getMetaGadget());
                entityGadget.setRouteConfig(routeConfig);
            }

            val configRoute = (ConfigRoute) routeConfig;
            if (configRoute.getRouteId() == routeId) {
                return 0;
            }

            entityGadget.invalidatePlatformRouteRun();
            configRoute.setRouteId(routeId);
            configRoute.setStartIndex(0);
            configRoute.setStarted(false);
            for (var task : configRoute.getScheduledIndexes()) {
                sceneScriptManager.get().getScene().getScheduler().cancelTask(task);
            }
            configRoute.getScheduledIndexes().clear();

            if (emu.grasscutter.net.packet.PacketOpcodes.PlatformChangeRouteNotify > 0) {
                sceneScriptManager
                        .get()
                        .getScene()
                        .broadcastPacket(new PacketPlatformChangeRouteNotify(entityGadget));
            } else {
                var scene = sceneScriptManager.get().getScene();
                scene.broadcastPacket(
                        new PacketSceneEntityDisappearNotify(
                                entityGadget, VisionType.VisionType_VISION_REFRESH));
                scene.broadcastPacket(
                        new PacketSceneEntityAppearNotify(
                                entityGadget, VisionType.VisionType_VISION_REFRESH, 0));
            }
            return 0;
        }
    }

    public int SetPlayerInteractOption(String var1) {
        logger.warn("[LUA] Call unimplemented SetPlayerInteractOption {}", var1);

        return 0;
    }

    public int SetTeamEntityGlobalFloatValue(int[] sceneUidList, String var2, int var3) {
        if ("_ABILITY_Activity_Trampoline_JumpTimes".equals(var2)) {
            for (int uid : sceneUidList) SetTeamServerGlobalValue(uid, var2, var3);
            return 0;
        }
        logger.warn(
                "[LUA] Call unimplemented SetTeamEntityGlobalFloatValue with {} {} {}",
                sceneUidList,
                var2,
                var3);

        return 0;
    }

    public int SetTeamServerGlobalValue(int sceneUid, String var2, int var3) {
        if ("SGV_Drum_Play_Start".equals(var2) || "SGV_ENERGY_LEVEL".equals(var2)
                || "_ABILITY_Activity_Trampoline_JumpTimes".equals(var2)) {
            var player = regionalPlayer(sceneUid);
            if (player == null || player.getTeamManager() == null
                    || player.getTeamManager().getEntity() == null) return -1;
            player.sendPacket(new PacketServerGlobalValueChangeNotify(
                    player.getTeamManager().getEntity(), var2, var3));
            return 0;
        }
        logger.warn(
                "[LUA] Call unimplemented SetTeamServerGlobalValue with {} {} {}",
                sceneUid,
                var2,
                var3);

        return 0;
    }

    /**
     * Official Lua: {@code SetWeatherAreaState(context, weatherAreaId, state)} where {@code state}
     * is 1=enable / 0=disable — not a ClimateType.
     *
     * <p>Previously treated {@code state} as climate and always applied {@code weatherAreaId}, so
     * {@code SetWeatherAreaState(4, 0)} after Andrius left players stuck on {@code
     * ESP_Monster_LupiBoreas} (cyan fog / silhouette open-world).
     */
    public int SetWeatherAreaState(int weatherAreaId, int state) {
        logger.debug("[LUA] Call SetWeatherAreaState with {} {}", weatherAreaId, state);
        var scene = this.getSceneScriptManager().getScene();
        if (scene == null) {
            return 0;
        }
        if (state != 0) {
            // Enable: apply this weather area; climate comes from WeatherExcel defaultClimate.
            scene.getPlayers().forEach(p -> p.setWeather(weatherAreaId, ClimateType.CLIMATE_NONE));
        } else {
            // Disable: only clear players still holding this area, restore open-world sunny.
            scene.getPlayers()
                    .forEach(p -> {
                        if (p.getWeatherId() == weatherAreaId) {
                            p.setWeather(1, ClimateType.CLIMATE_SUNNY);
                        }
                    });
        }
        return 0;
    }

    public int SetWorktopOptions(LuaTable table) {
        logger.debug("[LUA] Call SetWorktopOptions with {}", printTable(table));
        var callParams = this.callParams.getIfExists();
        var group = this.currentGroup.getIfExists();
        if (callParams == null || group == null) {
            return 1;
        }
        var configId = callParams.type == EventType.EVENT_GADGET_STATE_CHANGE
                ? callParams.param2 : callParams.param1;
        var entity =
                getSceneScriptManager()
                        .getScene()
                        .getEntityByConfigId(configId, getCurrentGroup().get().id);

        var worktopOptions = new int[table.length()];
        for (int i = 1; i <= table.length(); i++) {
            worktopOptions[i - 1] = table.get(i).optint(-1);
        }
        if (!(entity instanceof EntityGadget gadget) || worktopOptions.length == 0) {
            return 2;
        }

        if (!(gadget.getContent() instanceof GadgetWorktop worktop)) {
            return 3;
        }

        worktop.addWorktopOptions(worktopOptions);
        var scene = this.getSceneScriptManager().getScene();

        synchronized (this.getSceneScriptManager().getScene()) {
            scene.broadcastPacket(new PacketWorktopOptionNotify(gadget));
        }
        return 0;
    }

    public int SetWorktopOptionsByGroupId(int groupId, int configId, int[] options) {
        groupId = resolveGroupId(groupId);
        logger.debug(
                "[LUA] Call SetWorktopOptionsByGroupId with {},{},{}", groupId, configId, options);
        val entity = getSceneScriptManager().getScene().getEntityByConfigId(configId, groupId);

        // Both failures abort the whole Lua action that called this - the abyss puts its
        // second-half
        // worktop up this way, and a silent 1 here left the half swapped in with nothing to start
        // it.
        if (!(entity instanceof EntityGadget gadget)) {
            logger.warn(
                    "SetWorktopOptionsByGroupId: no gadget {} in group {} of scene {}",
                    configId,
                    groupId,
                    getSceneScriptManager().getScene().getId());
            return 1;
        }

        if (!(gadget.getContent() instanceof GadgetWorktop worktop)) {
            logger.warn(
                    "SetWorktopOptionsByGroupId: gadget {} in group {} is not a worktop but {}",
                    configId,
                    groupId,
                    gadget.getContent() == null
                            ? "nothing"
                            : gadget.getContent().getClass().getSimpleName());
            return 2;
        }

        if (gadget.getGadgetId() == 70330283 || gadget.getGadgetId() == 70900431
                || (groupId == 133317049 && configId == 49004))
            worktop.getWorktopOptions().clear();
        worktop.addWorktopOptions(options);
        this.getSceneScriptManager()
                .getScene()
                .broadcastPacket(new PacketWorktopOptionNotify(gadget));

        return 0;
    }

    public int ShowClientGuide(String guideName) {
        logger.debug("[LUA] Call unchecked ShowClientGuide with {}", guideName);
        if (GameData.getGuideTriggerDataStringMap().get(guideName) != null) {

            return 1;
        }
        sceneScriptManager
                .get()
                .getScene()
                .broadcastPacket(new PacketShowClientGuideNotify(guideName));
        return 0;
    }

    public int ShowReminder(int reminderId) {
        logger.debug("[LUA] Call ShowReminder with {}", reminderId);
        getSceneScriptManager()
                .getScene()
                .broadcastPacket(new PacketDungeonShowReminderNotify(reminderId));
        return 0;
    }

    public int ShowReminderRadius(int var1, LuaTable var2, int var3) {
        var manager = sceneScriptManager.getIfExists();
        var group = currentGroup.getIfExists();
        boolean inazuma = group != null && (group.id == 133220074 || group.id == 133220078
                || group.id == 133220142 || group.id == 133209024);
        if (manager != null && (manager.getScene().getId() == 20121 || inazuma)) {
            var center = luaTablePosition(var2);
            if (center == null || var3 <= 0) return 1;
            for (var player : manager.getScene().getPlayers()) {
                if (player.getPosition() != null && player.getPosition().computeDistance(center) <= var3)
                    player.sendPacket(new PacketDungeonShowReminderNotify(var1));
            }
            return 0;
        }
        logger.warn(
                "[LUA] Call unimplemented ShowReminderRadius with {} {} {}",
                var1,
                printTable(var2),
                var3);

        return 0;
    }

    public int StartFatherChallenge(int var1) {
        if (getSceneScriptManager().getScene().getChallenge() instanceof CourseChallenge course
                && course.getGroup() == currentGroup.getIfExists() && course.getChallengeIndex() == var1) {
            course.start();
            return course.inProgress() ? 0 : 1;
        }
        if (var1 == TurningPointDefense.INDEX
                && getSceneScriptManager().getScene().getChallenge() instanceof TurningPointDefense defense) {
            defense.start();
            return defense.inProgress() ? 0 : 1;
        }
        if (var1 == ShogunTraining.PARENT
                && getSceneScriptManager().getScene().getChallenge() instanceof ShogunTraining training)
            return isExecuting(training.getGroup()) ? training.begin(var1) : 1;
        logger.warn("[LUA] Call unimplemented StartFatherChallenge with {}", var1);

        return 0;
    }

    public int StartGallery(int galleryId) {
        logger.warn("[LUA] Call unimplemented StartGallery with {}", galleryId);

        return 0;
    }

    public int StartHomeGallery(int galleryId, int uid) {
        logger.warn("[LUA] Call unimplemented StartHomeGallery with {} {}", galleryId, uid);

        return 0;
    }

    public int StartPlatform(int configId) {
        logger.debug("[LUA] Call StartPlatform {} ", configId);
        val entity =
                sceneScriptManager
                        .get()
                        .getScene()
                        .getEntityByConfigId(configId, getCurrentGroup().get().id);
        if (!(entity instanceof EntityGadget entityGadget)) {
            return 1;
        }

        return entityGadget.startPlatform() ? 0 : 2;
    }

    public int StartSealBattle(int gadgetId, LuaTable parameters) {
        var group = getCurrentGroup().get();
        if (group == null) return 1;
        return getSceneScriptManager()
                .getSealBattleManager()
                .start(
                        group.id,
                        gadgetId,
                        parameters.get("monster_group_id").toint(),
                        parameters.get("max_progress").toint(),
                        parameters.get("kill_time").toint(),
                        parameters.get("radius").todouble(),
                        parameters.get("battle_type").toint());
    }

    public int StopChallenge(int challengeIndex, int result) {
        var scene = getSceneScriptManager().getScene();
        if (scene.getChallenge() instanceof ShogunTraining training) {
            if (!isExecuting(training.getGroup())) return 1;
            if (challengeIndex != ShogunTraining.PARENT)
                return training.stopChild(challengeIndex, result);
        }
        if (LiyueCloudDungeonSupport.isTargetScene(scene)
                && challengeIndex >= 100
                && challengeIndex <= 102)
            return LiyueCloudDungeonSupport.stopFireChallenge(scene, challengeIndex, result);
        var challenge = scene.getChallenge();
        if (challenge == null
                || challenge.getChallengeIndex() != challengeIndex
                || !challenge.inProgress()) return 1;
        switch (result) {
            case 0 -> challenge.fail();
            case 1 -> challenge.done();
            default -> {
                return 1;
            }
        }
        return 0;
    }

    public int StopGallery(int galleryId, boolean var2) {
        logger.warn("[LUA] Call unimplemented StopGallery with {} {}", galleryId, var2);

        return 0;
    }

    public int StopPlatform(int configId) {
        logger.debug("[LUA] Call StopPlatform {} ", configId);
        val entity =
                sceneScriptManager
                        .get()
                        .getScene()
                        .getEntityByConfigId(configId, getCurrentGroup().get().id);
        if (!(entity instanceof EntityGadget entityGadget)) {
            return 1;
        }

        return entityGadget.stopPlatform() ? 0 : 2;
    }

    public int TowerCountTimeStatus(int isDone, int var2) {
        logger.warn("[LUA] Call unimplemented TowerCountTimeStatus with {},{}", isDone, var2);

        return 0;
    }

    public int TowerMirrorTeamSetUp(int team) {
        return TowerMirrorTeamSetUp(team, 0);
    }

    public int TowerMirrorTeamSetUp(int team, int var1) {
        logger.debug("[LUA] Call TowerMirrorTeamSetUp with {},{}", team, var1);
        getSceneScriptManager().unloadCurrentMonsterTide();
        // This is the mid-chamber team swap on two-team floors, driven from the floor's Lua.
        var players = getSceneScriptManager().getScene().getPlayers();
        if (players.isEmpty()) {
            return 0;
        }
        players.get(0).getTowerManager().mirrorTeamSetUp(team - 1);
        return 0;
    }

    public int TransPlayerToPos(LuaTable var1) {
        logger.debug("[LUA] Call unchecked TransPlayerToPos with {}", printTable(var1));

        var targetsTable = var1.get("uid_list");
        var pos = var1.get("pos");
        var rot = var1.get("rot");
        var radius = var1.get("radius");
        if (targetsTable.isnil()
                || !targetsTable.istable()
                || targetsTable.length() == 0
                || pos.isnil()) {
            return 1;
        }
        ArrayList<Integer> targets = new ArrayList<>(targetsTable.length());
        for (int i = 1; i <= targetsTable.length(); i++) {
            targets.add(targetsTable.get(i).optint(-1));
        }

        var x = pos.get("x");
        var y = pos.get("y");
        var z = pos.get("z");

        var scriptManager = sceneScriptManager.getIfExists();
        if (scriptManager == null || !x.isnumber() || !y.isnumber() || !z.isnumber()) {
            return 2;
        }

        var targetPos = new Position(x.tofloat(), y.tofloat(), z.tofloat());
        Position targetRot = null;
        if (!rot.isnil() && rot.istable()) {
            float rx = rot.get("x").isnumber() ? rot.get("x").tofloat() : 0f;
            float ry = rot.get("y").isnumber() ? rot.get("y").tofloat() : 0f;
            float rz = rot.get("z").isnumber() ? rot.get("z").tofloat() : 0f;
            targetRot = new Position(rx, ry, rz);
        }

        var scene = scriptManager.getScene();
        // Settle teleports must NOT removePlayer/ENTER_GOTO — that reloads the group, re-registers
        // ENTER_REGION triggers, and respawns weekly bosses (Dvalin) on the flower platform.
        final boolean softTeleport;
        {
            boolean soft = false;
            try {
                var dm = scene.getDungeonManager();
                soft = dm != null && dm.isFinishedSuccessfully();
            } catch (Throwable ignored) {
            }
            softTeleport = soft;
        }

        final Position finalRot = targetRot;
        final Position dest = targetPos;
        boolean accepted = true;
        for (var p : List.copyOf(scene.getPlayers())) {
            if (!targets.contains(p.getUid())) continue;
            if (softTeleport) {
                softTeleportInScene(scene, p, dest, finalRot);
                continue;
            }
            // Through the world: a same-scene transfer keeps the scene and its scripts alive.
            accepted &=
                    p.getWorld()
                            .transferPlayerToScene(
                                    p,
                                    TeleportProperties.builder()
                                            .sceneId(scene.getId())
                                            .teleportType(TeleportType.SCRIPT)
                                            .enterReason(Lua)
                                            .enterType(
                                                    EnterTypeOuterClass.EnterType
                                                            .EnterType_ENTER_GOTO)
                                            .teleportTo(dest)
                                            .teleportRot(finalRot)
                                            .build());
        }
        return accepted ? 0 : 3;
    }

    /** Move player/avatars in-place without leaving the scene (no group reload). */
    private static void softTeleportInScene(
            Scene scene, Player p, Position targetPos, Position targetRot) {
        p.getPosition().set(targetPos);
        if (targetRot != null && p.getRotation() != null) {
            p.getRotation().set(targetRot);
        }
        var team = p.getTeamManager().getActiveTeam();
        if (team == null || team.isEmpty()) {
            return;
        }
        List<GameEntity> entities = new ArrayList<>(team);
        scene.broadcastPacket(
                new PacketSceneEntityDisappearNotify(
                        entities, VisionType.VisionType_VISION_REMOVE));
        for (var avatar : team) {
            avatar.getPosition().set(targetPos);
            if (targetRot != null && avatar.getRotation() != null) {
                avatar.getRotation().set(targetRot);
            }
        }
        scene.broadcastPacket(
                new PacketSceneEntityAppearNotify(entities, VisionType.VisionType_VISION_BORN));
        p.sendPacket(new PacketScenePlayerLocationNotify(scene));
        logger.info(
                "[LUA] soft TransPlayerToPos uid={} scene={} -> {}",
                p.getUid(),
                scene.getId(),
                targetPos);
    }

    public int TryReallocateEntityAuthority(int uid, int endConfig, int var3) {
        logger.warn(
                "[LUA] Call unimplemented TryReallocateEntityAuthority with {} {} {}",
                uid,
                endConfig,
                var3);

        return 0;
    }

    public int UnfreezeGroupLimit(int dungeonEntryId) {

        logger.debug("[LUA] Call UnfreezeGroupLimit with {}", dungeonEntryId);

        var scene = sceneScriptManager.get().getScene();
        emu.grasscutter.game.world.PuzzleDomains.release(scene, dungeonEntryId);

        return 0;
    }

    public int UnlockFloatSignal(int groupId, int gadgetSignalId) {
        logger.warn(
                "[LUA] Call unimplemented UnlockFloatSignal with {} {}", groupId, gadgetSignalId);

        return 0;
    }

    public int UnlockForce(int force) {
        logger.debug("[LUA] Call UnlockForce {}", force);
        getSceneScriptManager().getScene().unlockForce(force);
        return 0;
    }

    public int UpdatePlayerGalleryScore(int galleryId, LuaTable var2) {
        logger.warn(
                "[LUA] Call unimplemented UpdatePlayerGalleryScore with {} {}",
                galleryId,
                printTable(var2));

        return 0;
    }

    public int CreateVariable(String type, Object value) {
        logger.warn("[LUA] Call unimplemented CreateVariable with {} {}", type, value);

        switch (type) {
            case "int":
            default:
                logger.warn(
                        "[LUA] Call CreateVariable with unsupported type {} and value {}",
                        type,
                        value);
        }
        return 0;
    }

    public int SetVariableValue(int var1) {
        logger.warn("[LUA] Call unimplemented SetVariableValue with {}", var1);

        return 0;
    }

    public int GetVariableValue(int var1) {
        logger.warn("[LUA] Call unimplemented GetVariableValue with {}", var1);

        return 0;
    }

    public int GetEntityType(int entityId) {
        logger.debug("[LUA] Call GetEntityType with {}", entityId);
        var entity = getSceneScriptManager().getScene().getEntityById(entityId);
        if (entity == null) {
            return EntityType.None.getValue();
        }

        return entity.getEntityType().getValue();
    }

    public int GetSeaLampActivityPhase() {
        logger.warn("[LUA] Call unimplemented GetSeaLampActivityPhase");

        return 0;
    }

    public long GetServerTimeByWeek() {
        logger.debug("[LUA] Call GetServerTimeByWeek");
        return Calendar.getInstance().get(Calendar.DAY_OF_WEEK);
    }

    public int LockForce(int force) {
        logger.debug("[LUA] Call LockForce {}", force);
        getSceneScriptManager().getScene().lockForce(force);
        return 0;
    }

    public int GetMonsterID(int var1) {

        return 0;
    }

    public int SetGadgetState(int gadgetState) {
        logger.debug("[LUA] Call SetGadgetState with {}", gadgetState);
        EntityGadget gadget = getCurrentEntityGadget();
        if (gadget == null) return -1;

        if (!SumeruScripts.allowClientState(gadget, gadgetState)) return -1;
        gadget.updateState(gadgetState);
        return 0;
    }

    public int GetGadgetState(int gadgetState) {
        logger.debug("[LUA] Call GetGadgetState with {}", gadgetState);
        EntityGadget gadget = getCurrentEntityGadget();
        if (gadget == null) return -1;

        return gadget.getState();
    }

    public int ResetGadgetState(int gadgetState) {
        logger.debug("[LUA] Call ResetGadgetState with {}", gadgetState);
        EntityGadget gadget = getCurrentEntityGadget();
        if (gadget == null) return -1;

        gadget.getPosition().set(gadget.getBornPos());
        gadget.getRotation().set(gadget.getBornRot());
        gadget.setStartValue(0);
        gadget.setStopValue(0);
        gadget.updateState(gadgetState);
        return 0;
    }

    public int SetGearStartValue(int startValue) {
        logger.debug("[LUA] Call SetGearStartValue with {}", startValue);
        EntityGadget gadget = getCurrentEntityGadget();
        if (gadget == null) return -1;

        gadget.setStartValue(startValue);
        return 0;
    }

    public int GetGearStartValue() {
        logger.debug("[LUA] Call GetGearStartValue");
        EntityGadget gadget = getCurrentEntityGadget();
        if (gadget == null) return -1;

        return gadget.getStartValue();
    }

    public int SetGearStopValue(int stopValue) {
        logger.debug("[LUA] Call SetGearStopValue with {}", stopValue);
        EntityGadget gadget = getCurrentEntityGadget();
        if (gadget == null) return -1;

        gadget.setStopValue(stopValue);
        return 0;
    }

    public int GetGearStopValue() {
        logger.debug("[LUA] Call GetGearStopValue");
        EntityGadget gadget = getCurrentEntityGadget();
        if (gadget == null) return -1;

        return gadget.getStopValue();
    }

    public int GetGadgetStateBeginTime() {
        logger.debug("[LUA] Call GetGadgetStateBeginTime");
        EntityGadget gadget = getCurrentEntityGadget();
        if (gadget == null) return -1;

        return gadget.getTicksSinceChange();
    }

    public int GetContextGadgetConfigId() {
        logger.debug("[LUA] Call GetContextGadgetConfigId");
        EntityGadget gadget = getCurrentEntityGadget();
        if (gadget == null) return -1;

        return gadget.getConfigId();
    }

    public int DropSubfield(LuaTable table) {
        logger.debug("[LUA] Call DropSubfield with {}", printTable(table));
        String subfield_name = table.get("subfield_name").toString();
        var entity = getCurrentEntity();
        if (!entity.isPresent()) return -1;

        entity.get().dropSubfield(subfield_name);

        return -1;
    }

    public int[] GetGatherConfigIdList() {
        logger.debug("[LUA] Call GetGatherConfigIdList");
        EntityGadget gadget = getCurrentEntityGadget();

        var children = gadget.getChildren();

        int[] configIds = new int[children.size()];
        for (int i = 0; i < children.size(); i++) {
            configIds[i] = children.get(i).getConfigId();
        }

        return configIds;
    }
}
