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
        return id == 111101014 || id == 111101031 || id == 133316094 || id == 133316095
                || id == 133210208;
    }

    public static boolean isTrial(SceneGroup group) {
        if (group.id == 133008492 || group.id == 133008514 || group.id == 133002083
                || group.id == 133217135 || group.id == 166001582 || group.id == 133314102
                || emu.grasscutter.game.dungeons.challenge.CookingChallenge.supports(group.id)
                || emu.grasscutter.game.dungeons.challenge.CourseChallenge.supports(group.id, 2008)
                || emu.grasscutter.game.dungeons.challenge.CourseChallenge.supports(group.id, 2010050)
                || group.id == 133103571 || group.id == 133103579 || group.id == 133220185
                || group.id == 133220675 || group.id == 111101038 || group.id == 133210208 || ringCourse(group.id)
                || group.id == 111101055 || group.id == 111101056 || group.id == 111101087
                || group.id == 133212160 || group.id == 133212575) return true;
        return group.triggers != null && group.gadgets != null
                && group.triggers.values().stream().anyMatch(t -> t.getEvent() == EventType.EVENT_CHALLENGE_SUCCESS)
                && group.gadgets.values().stream().anyMatch(g -> isStarter(g.gadget_id));
    }

    private static boolean isStarter(int id) {
        return switch (id) {
            case 70350357, 70350082, 70350083, 70350084, 70350092, 70350093, 70350094,
                    70330334, 70330343, 70330344, 70330138, 70330139, 70330140,
                    70330438, 70330439, 70330440, 70360001, 70360005, 70290206, 70290437 -> true;
            default -> false;
        };
    }

    public static boolean temporaryOperator(SceneGroup group, int config) {
        if (!group.timeTrial) return false;
        var gadget = group.gadgets.get(config);
        if (gadget == null) return false;
        return switch (gadget.gadget_id) {
            case 70360001, 70290206, 70350085, 70710126, 70360025 -> true;
            default -> false;
        };
    }

    public static boolean isTrialStarter(EntityGadget gadget) {
        // This worktop selects a branch during the balloon escort.
        if (gadget.getGroupId() == 133003534 && gadget.getConfigId() == 534007) return false;
        var meta = gadget.getMetaGadget();
        return meta != null && meta.group != null && meta.group.timeTrial
                && (isStarter(gadget.getGadgetId())
                        || (gadget.getGroupId() == 133002083 && gadget.getConfigId() == 83018))
                && gadget.getScene().getSceneType() == SceneType.SCENE_WORLD;
    }

    /** Quest 1911502 unregisters the group after all three talks, without notifying its Lua. */
    public static void finishHousekeeping(Player owner) {
        var scene = owner.getScene();
        if (scene == null || scene.getHost() != owner) return;
        var trial = scene.getChallenge();
        if (trial != null && trial.inProgress() && trial.getChallengeId() == 253
                && trial.getGroup() != null && trial.getGroup().id == 133220675
                && scene.getScriptManager().getVariables(133220675).getOrDefault("variable1", 0) == 6) {
            trial.done();
        }
    }

    public static boolean busy(Scene scene) {
        var challenge = scene.getChallenge();
        return challenge != null && challenge.inProgress();
    }

    public static boolean interact(EntityGadget gadget, Player player) {
        boolean tablet = gadget.getGadgetId() == 70900051
                && (gadget.getGroupId() == 111101055 || gadget.getGroupId() == 111101056
                        || gadget.getGroupId() == 111101087);
        if (!tablet && (gadget.getGadgetId() != 70290206 || !isTrialStarter(gadget))) return false;
        boolean allowed = !busy(gadget.getScene())
                && (gadget.getState() == ScriptGadgetState.Default || (tablet && gadget.getState() == 901))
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
        if (!particleTrial(id) && id != 200 && id != 201 && id != 132 && id != 221 && id != 75
                && id != 63 && id != 2012001) return true;
        if (challenge.getGroup() == null || challenge.getGroup().gadgets == null) return false;
        var meta = challenge.getGroup().gadgets.get(config);
        if (id == 2012001) return meta != null && meta.gadget_id == 70290624;
        return meta != null && (particle(id, meta.gadget_id) || destructible(id, meta.gadget_id));
    }

    private static boolean active(WorldChallenge trial, EntityGadget gadget) {
        return trial != null && trial.inProgress() && trial.getGroup() != null
                && trial.getGroup().id == gadget.getGroupId()
                && trial.getScene().getSceneType() == SceneType.SCENE_WORLD
                && trial.getScene().getEntities().get(gadget.getId()) == gadget;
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
        int group = gadget.getGroupId(), type = gadget.getGadgetId();
        if (trial instanceof emu.grasscutter.game.dungeons.challenge.CookingChallenge pots && type == 70310078) {
            pots.hit(gadget.getConfigId(), element);
            return true;
        }
        if ((group == 133103571 || group == 133103579) && id == 210
                && (type == 70900009 || type == 70900064)) {
            if (element == emu.grasscutter.game.props.ElementType.Ice && gadget.getState() == ScriptGadgetState.Default)
                gadget.updateState(ScriptGadgetState.GearStart);
            return true;
        }
        // The event gadget ability is absent. A hit can cleanse the active escort's mud cores.
        if (group == 166001582 && id == 2009006 && (type == 70290204 || type == 70290205)) {
            consume(trial, gadget, attackerId);
            return true;
        }
        if (group == 133220675 && id == 253 && type == 70710407) {
            consume(trial, gadget, attackerId);
            return true;
        }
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

    static boolean ringCourse(int groupId) {
        return groupId == 133004275 || groupId == 133004436 || groupId == 133105903;
    }

    public static void move(WorldChallenge trial, Position from, Position to) {
        if (trial == null || !trial.inProgress() || trial.getScene().getSceneType() != SceneType.SCENE_WORLD)
            return;
        if (trial instanceof WindrestTrial windrest) {
            windrest.move(from, to);
            return;
        }
        int id = trial.getChallengeId();
        if (trial instanceof emu.grasscutter.game.dungeons.challenge.CookingChallenge pots) {
            pots.move(to);
            return;
        }
        boolean rings = trial.getGroup() != null && ringCourse(trial.getGroup().id);
        if (!particleTrial(id) && id != 82 && !rings && id != 235
                && !(trial instanceof emu.grasscutter.game.dungeons.challenge.CourseChallenge)) return;
        for (var entity : trial.getScene().getEntities().values()) {
            if (!(entity instanceof EntityGadget gadget) || !active(trial, gadget)) continue;
            if (trial instanceof emu.grasscutter.game.dungeons.challenge.CourseChallenge course) {
                if (touches(from, to, gadget.getPosition()) && course.collect(gadget)) consume(trial, gadget, 0);
            } else if (id == 235 && gadget.getGroupId() == 133220185 && gadget.getGadgetId() == 70290072
                    && touches(from, to, gadget.getPosition())) {
                consume(trial, gadget, 0);
            } else if (rings) {
                // Only the loaded checkpoint can reveal the next ring. Lua gates the finish region.
                if (gadget.getGadgetId() == 70360024 && gadget.getState() == ScriptGadgetState.Default
                        && touches(from, to, gadget.getPosition())) {
                    gadget.updateState(ScriptGadgetState.GearStart);
                    return;
                }
            } else if (id == 82 && gadget.getGadgetId() == 70290529) {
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

    /** Survive the attack cycle inside the arena without taking five hits. */
    public static final class Dodge extends WorldChallenge {
        public Dodge(Scene scene, SceneGroup group, int index, int seconds, int maxHits) {
            super(scene, group, 2012004, index, java.util.List.of(seconds, maxHits), seconds, maxHits,
                    java.util.List.of(new emu.grasscutter.game.dungeons.challenge.trigger.InTimeTrigger(1)));
        }

        @Override protected boolean survivedDeadline() {
            return getScene().getSceneTimeSeconds() - getStartedAt() >= getTimeLimit()
                    && getScore().get() < getGoal();
        }

        @Override public void onCheckTimeOut() {
            if (inProgress() && survivedDeadline()) done();
        }

        void struck() {
            int hits = increaseScore();
            getScene().broadcastPacket(new emu.grasscutter.server.packet.send.PacketChallengeDataNotify(this, 2, hits));
            if (hits >= getGoal()) fail();
        }
    }

    /** Aimed attacks for the four rock challenges and the timed dodge arena. */
    public static final class Sandworm {
        private WorldChallenge attempt;
        private EntityGadget warning;
        private int nextAim, impact;
        private boolean second;

        public void tick(Scene scene, Position player) {
            var trial = scene.getChallenge();
            if (attempt != null && (trial != attempt || !attempt.inProgress())) {
                clear(scene);
                attempt = null;
            }
            if (trial == null || !trial.inProgress()
                    || (trial.getChallengeId() != 2012001 && !(trial instanceof Dodge))) return;
            var group = trial.getGroup();
            if (group == null || !group.timeTrial) return;
            int now = scene.getSceneTimeSeconds();
            if (trial instanceof Dodge dodge) {
                var arena = group.regions.get(102002);
                if (player == null || arena == null || !arena.contains(player)) dodge.fail();
                else dodge.onCheckTimeOut();
                if (!dodge.inProgress()) { clear(scene); return; }
            }
            if (attempt == null) {
                attempt = trial;
                nextAim = now + 1;
                second = false;
            }
            if (warning != null) {
                if (now < impact) return;
                var center = warning.getPosition().clone();
                clear(scene);
                if (trial instanceof Dodge dodge) {
                    if (center.computeDistance(player) <= 4) dodge.struck();
                    return;
                }
                for (var entity : scene.getEntities().values()) {
                    if (entity instanceof EntityGadget rock && rock.getGadgetId() == 70290624
                            && active(trial, rock) && center.computeDistance(rock.getPosition()) <= 6)
                        consume(trial, rock, 0);
                }
                return;
            }
            if (now < nextAim || player == null || !(trial instanceof Dodge) && group.gadgets.values().stream().noneMatch(
                    g -> g.gadget_id == 70290624 && player.computeDistance(g.pos) <= 60)) return;
            for (var meta : group.gadgets.values()) {
                if (meta.gadget_id != 70290628) continue;
                warning = scene.getScriptManager().createGadget(group.id, group.block_id, meta);
                if (warning == null) return;
                warning.getPosition().set(player);
                scene.addEntity(warning);
                impact = now + 2;
                nextAim = now + (trial instanceof Dodge ? 4 : second ? 9 : 6);
                second = !second;
                break;
            }
        }

        private void clear(Scene scene) {
            if (warning != null && scene.getEntities().get(warning.getId()) == warning)
                scene.removeEntity(warning);
            warning = null;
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
                    // This quest route starts from EVENT_QUEST_START, even though it has a board.
                    if (board.getGroupId() == 133302722) continue;
                    board.updateState(ScriptGadgetState.GearStart);
                    return;
                }
            }
        }
    }
}
