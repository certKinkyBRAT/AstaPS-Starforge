package emu.grasscutter.game.world;

import emu.grasscutter.game.dungeons.challenge.WorldChallenge;
import emu.grasscutter.game.entity.*;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.SceneType;
import emu.grasscutter.net.proto.InteractTypeOuterClass.InteractType;
import emu.grasscutter.scripts.constants.EventType;
import emu.grasscutter.scripts.constants.ScriptGadgetState;
import emu.grasscutter.scripts.data.*;
import emu.grasscutter.server.packet.send.PacketGadgetInteractRsp;

/** Physical inputs for world challenges. Lua still controls spawning, gates, retries and rewards. */
public final class TimeTrial {
    private TimeTrial() {}

    public static boolean flowTrial(int id) {
        return id == 111101014 || id == 111101031 || id == 133316094 || id == 133316095;
    }

    public static boolean isTrial(SceneGroup group) {
        return group.triggers != null && group.gadgets != null
                && group.triggers.values().stream().anyMatch(t -> t.getEvent() == EventType.EVENT_CHALLENGE_SUCCESS)
                && group.gadgets.values().stream().anyMatch(g -> isStarter(g.gadget_id));
    }

    private static boolean isStarter(int id) {
        return switch (id) {
            case 70350082, 70350083, 70350084, 70350092, 70350093, 70350094,
                    70330334, 70330343, 70330344, 70330138, 70330139, 70330140,
                    70330438, 70330439, 70330440, 70360001, 70360005, 70290206, 70290437 -> true;
            default -> false;
        };
    }

    public static boolean temporaryOperator(SceneGroup group, int config) {
        if (!group.timeTrial) return false;
        var gadget = group.gadgets.get(config);
        return gadget != null && (gadget.gadget_id == 70360001 || gadget.gadget_id == 70290206);
    }

    public static boolean isTrialStarter(EntityGadget gadget) {
        var meta = gadget.getMetaGadget();
        return meta != null && meta.group != null && meta.group.timeTrial
                && isStarter(gadget.getGadgetId())
                && gadget.getScene().getSceneType() == SceneType.SCENE_WORLD;
    }

    public static boolean busy(Scene scene) {
        var challenge = scene.getChallenge();
        return challenge != null && challenge.inProgress();
    }

    public static boolean interact(EntityGadget gadget, Player player) {
        if (gadget.getGadgetId() != 70290206 || !isTrialStarter(gadget)) return false;
        boolean allowed = !busy(gadget.getScene()) && gadget.getState() == ScriptGadgetState.Default
                && player.getPosition().computeDistance(gadget.getPosition()) <= 5;
        if (allowed) gadget.updateState(ScriptGadgetState.GearStart);
        player.sendPacket(new PacketGadgetInteractRsp(
                gadget, InteractType.InteractType_INTERACT_CONSUM, null, allowed ? 0 : -1));
        return true;
    }

    public static boolean particleTrial(int id) {
        return switch (id) {
            case 77, 218, 247, 259, 271, 2030, 2005019 -> true;
            default -> false;
        };
    }

    private static boolean particle(int challenge, int gadget) {
        return switch (challenge) {
            case 218 -> gadget == 70360094;
            case 77, 247, 2005019 -> gadget == 70290150;
            case 259 -> gadget == 70290352;
            case 271 -> gadget == 70290501;
            case 2030 -> gadget == 70360094 || gadget == 70290150;
            default -> false;
        };
    }

    private static boolean destructible(int challenge, int gadget) {
        return switch (challenge) {
            case 200, 201 -> switch (gadget) {
                case 70220005, 70220043, 70220045, 70220072, 70220107, 70290308, 70950087 -> true;
                default -> false;
            };
            case 63 -> gadget == 70350264 || gadget == 70350265 || gadget == 70350267;
            case 132 -> gadget == 70380002;
            case 221 -> gadget == 70220054;
            case 75 -> gadget == 70710422 || gadget == 70710424;
            default -> false;
        };
    }

    // EVENT_ANY_GADGET_DIE also fires when Lua removes a worktop, platform or indicator.
    public static boolean acceptsDeath(WorldChallenge challenge, int config) {
        int id = challenge.getChallengeId();
        if (!particleTrial(id) && id != 200 && id != 201 && id != 132 && id != 221 && id != 75 && id != 63)
            return true;
        var meta = challenge.getGroup().gadgets.get(config);
        return meta != null && (particle(id, meta.gadget_id) || destructible(id, meta.gadget_id));
    }

    private static boolean active(WorldChallenge trial, EntityGadget gadget) {
        return trial != null && trial.inProgress() && trial.getGroup() != null
                && trial.getGroup().id == gadget.getGroupId()
                && trial.getScene().getSceneType() == SceneType.SCENE_WORLD
                && trial.getScene().getEntityById(gadget.getId()) == gadget;
    }

    /** The combat configs mark these targets invincible. An actual hit drives their scripted death. */
    public static boolean hit(EntityGadget gadget, int attackerId, emu.grasscutter.game.props.ElementType element) {
        var trial = gadget.getScene().getChallenge();
        if (gadget.getGadgetId() == 70290437 && isTrialStarter(gadget)
                && gadget.getState() == ScriptGadgetState.Default
                && (active(trial, gadget) || !busy(gadget.getScene()))) {
            gadget.updateState(ScriptGadgetState.GearStop);
            return true;
        }
        if (!active(trial, gadget)) return false;
        int id = trial.getChallengeId();
        if (id == 143 && gadget.getGadgetId() == 70310001) {
            if (element == emu.grasscutter.game.props.ElementType.Fire)
                gadget.updateState(ScriptGadgetState.GearStart);
            return true;
        }
        if (!destructible(id, gadget.getGadgetId())) return false;
        consume(trial, gadget, attackerId);
        return true;
    }

    private static void consume(WorldChallenge trial, EntityGadget gadget, int attackerId) {
        synchronized (gadget) {
            if (active(trial, gadget)) trial.getScene().killEntity(gadget, attackerId);
        }
    }

    /** Short sweeps cover fast gliding between packets without collecting along teleports. */
    static boolean touches(Position from, Position to, Position target) {
        double dx = to.getX() - from.getX(), dy = to.getY() - from.getY(), dz = to.getZ() - from.getZ();
        double x = target.getX() - from.getX(), y = target.getY() - from.getY() - 0.8, z = target.getZ() - from.getZ();
        double length = dx * dx + dy * dy + dz * dz;
        double t = length > 0 && length <= 144
                ? Math.clamp((x * dx + y * dy + z * dz) / length, 0, 1) : 1;
        x -= dx * t;
        y -= dy * t;
        z -= dz * t;
        return x * x + y * y + z * z <= 1.65 * 1.65;
    }

    public static void move(WorldChallenge trial, Position from, Position to) {
        if (trial == null || !trial.inProgress() || trial.getScene().getSceneType() != SceneType.SCENE_WORLD)
            return;
        int id = trial.getChallengeId();
        if (!particleTrial(id) && id != 82) return;
        for (var entity : trial.getScene().getEntities().values()) {
            if (!(entity instanceof EntityGadget gadget) || !active(trial, gadget)) continue;
            if (id == 82 && gadget.getGadgetId() == 70290529) {
                var manager = trial.getScene().getScriptManager();
                var vars = manager.getVariables(gadget.getGroupId());
                if (vars.getOrDefault("isMoving", 0) != 0) continue;
                if (vars.getOrDefault("isFinished", 0) == 1) {
                    if (touches(from, to, gadget.getPosition())) gadget.updateState(ScriptGadgetState.GearStop);
                } else if (to.computeDistance(gadget.getPosition()) <= 5) {
                    manager.callEvent(new ScriptArgs(gadget.getGroupId(), EventType.EVENT_AVATAR_NEAR_PLATFORM,
                            gadget.getConfigId()).setSourceEntityId(gadget.getId()));
                }
            } else if (particle(id, gadget.getGadgetId()) && touches(from, to, gadget.getPosition())) {
                consume(trial, gadget, 0);
            }
        }
    }

    public static void tick(Scene scene) {
        if (scene.getSceneType() != SceneType.SCENE_WORLD) return;
        for (var player : scene.getPlayers()) {
            var avatar = player.getTeamManager().getCurrentAvatarEntity();
            if (avatar == null || !avatar.isAlive()) continue;
            var pos = avatar.getPosition();
            if (busy(scene)) {
                move(scene.getChallenge(), pos, pos);
                continue;
            }
            for (var entity : scene.getEntities().values()) {
                if (entity instanceof EntityGadget board && board.getGadgetId() == 70360005
                        && board.getState() == ScriptGadgetState.Default && isTrialStarter(board)
                        && pos.computeDistance(board.getPosition()) <= 1.5) {
                    board.updateState(ScriptGadgetState.GearStart);
                    return;
                }
            }
        }
    }
}
