package emu.grasscutter.game.world;

import emu.grasscutter.game.ability.Ability;
import emu.grasscutter.game.entity.*;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.ElementType;
import emu.grasscutter.game.props.MonsterType;
import emu.grasscutter.net.proto.AbilityScalarValueEntryOuterClass.AbilityScalarValueEntry;
import emu.grasscutter.net.proto.AbilityStringOuterClass.AbilityString;
import emu.grasscutter.net.proto.VisionTypeOuterClass.VisionType;
import emu.grasscutter.server.packet.send.PacketServerGlobalValueChangeNotify;
import emu.grasscutter.utils.Utils;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** One scene's Starlight Prisms. Use scene time so pausing also pauses the reaction. */
public final class PolestarField {
    private static final String TIMER = "ElementAbility_StarSuperconductor_Timer";
    private static final String TARGETING = "StarSuperconductor_Targeting";
    static final int PRISM = 70950236;
    static final int DUNGEON = 70950239;
    static final int WORLD = 73094112;
    public static final int MITYA_FIELD = 41136005;
    static final String MODE = "_IS_IN_STARMODE";
    static final String INSIDE = "_IS_IN_STARSUPERCONDUCTOR_FIELD";
    static final String COUNT = "_StarSuperconductor_AllCountGV";
    static final String UI = COUNT + "_OnUI";
    static final String BONUS = COUNT + "_OnAvatar";
    private static final int COUNT_HASH = Utils.abilityHash(COUNT);
    private static final int UI_HASH = Utils.abilityHash(UI);
    private static final int BONUS_HASH = Utils.abilityHash(BONUS);
    private static final int LIFETIME = 6000;
    private static final int GRACE = 2000;
    private static final int PERIOD = 4000;
    private static final int MAX = 12;

    // The scene lock orders combat reports, expiry and party changes. Only the empty fast
    // paths and individual gadget removals need to access these maps outside that lock.
    private final Map<EntityBaseGadget, Integer> fields = new ConcurrentHashMap<>();
    private final Map<Player, Radiance> parties = new ConcurrentHashMap<>();
    private volatile Position reactionCenter;
    private int reactionTime;

    void onCreate(EntityBaseGadget gadget) {
        switch (gadget.getGadgetId()) {
            case MITYA_FIELD -> {
                // Mitya consumes the normal prism. His shard timer can be extended, and
                // the client moves and destroys the replacement even after a party swap.
                if (!(gadget instanceof EntityClientGadget)) return;
                fields.put(gadget, gadget.getScene().getSceneTime());
                if (reactionCenter != null && contains(gadget.getPosition(), reactionCenter)) {
                    reactionCenter = null;
                }
            }
            case PRISM, DUNGEON, WORLD -> {
                fields.put(gadget, gadget.getScene().getSceneTime());
                if (gadget.getGadgetId() == PRISM) reactionCenter = null;
            }
            // 70950240 is the inactive shadow left for Icemaking.
        }
    }

    void onRemove(EntityBaseGadget gadget) {
        fields.remove(gadget);
    }

    public static void onModifier(GameEntity target, String name) {
        if (!TIMER.equals(name) && !TARGETING.equals(name)) return;
        var scene = target.getScene();
        if (scene == null) return;
        synchronized (scene) {
            var polestar = scene.getPolestar();
            int now = scene.getSceneTime();
            if (TIMER.equals(name) && target instanceof EntityBaseGadget gadget
                    && gadget.getGadgetId() == PRISM) {
                polestar.fields.replace(gadget, now);
            } else if (TARGETING.equals(name) && target instanceof EntityMonster) {
                polestar.onReaction(target.getPosition(), now);
            }
        }
    }

    // ElementAbility_StarSuperconductor sets the field origin at the reaction target.
    // A nearby reaction restarts the existing prism without moving its center. The
    // targeting modifier can arrive without a scene gadget, or before its creation.
    private void onReaction(Position impact, int now) {
        boolean covered = false;
        for (var field : fields.keySet()) {
            if (field.isAlive() && contains(field.getPosition(), impact)) {
                // The mobile field can overlap a normal prism during the handoff.
                // Refresh the prism regardless of which one the map visits first.
                if (field.getGadgetId() == PRISM) {
                    fields.replace(field, now);
                    return;
                }
                covered = true;
            }
        }
        if (covered) return;
        if (reactionCenter == null || now - reactionTime >= LIFETIME
                || !contains(reactionCenter, impact)) {
            reactionCenter = impact.clone();
        }
        reactionTime = now;
    }

    // ConfigGadget_Element uses CircleR15H10, centered on the prism.
    static boolean contains(Position center, Position point) {
        float x = point.getX() - center.getX();
        float z = point.getZ() - center.getZ();
        return x * x + z * z <= 225 && Math.abs(point.getY() - center.getY()) <= 5;
    }

    private static boolean expired(EntityBaseGadget field, int start, int now) {
        return field.getGadgetId() == PRISM && now - start >= LIFETIME;
    }

    private boolean covers(Position player, Position opponent, int now) {
        for (var entry : fields.entrySet()) {
            var field = entry.getKey();
            if (!field.isAlive() || expired(field, entry.getValue(), now)) continue;
            var center = field.getPosition();
            if (contains(center, player) && (opponent == null || contains(center, opponent))) {
                return true;
            }
        }
        return reactionCenter != null && now - reactionTime < LIFETIME
                && contains(reactionCenter, player)
                && (opponent == null || contains(reactionCenter, opponent));
    }

    void tick(Scene scene, int now) {
        if (fields.isEmpty() && parties.isEmpty() && reactionCenter == null) return;
        synchronized (scene) {
            if (reactionCenter != null && now - reactionTime >= LIFETIME) reactionCenter = null;
            for (var entry : fields.entrySet()) {
                var field = entry.getKey();
                if (scene.getEntities().get(field.getId()) != field || !field.isAlive()) {
                    fields.remove(field);
                } else if (expired(field, entry.getValue(), now)) {
                    if (field instanceof EntityClientGadget) scene.onPlayerDestroyGadget(field.getId());
                    else scene.removeEntity(field, VisionType.VisionType_VISION_REMOVE);
                }
            }
            for (var player : scene.getPlayers()) {
                update(player, covers(player.getPosition(), null, now), now);
            }
        }
    }

    void leave(Player player) {
        if (parties.remove(player) != null) clear(player);
    }

    private Radiance update(Player player, boolean inside, int now) {
        var state = parties.get(player);
        if (state != null && !state.inside && now - state.leftAt >= GRACE) {
            leave(player);
            state = null;
        }
        if (player.getTeamManager().getEntity() == null) return null;
        if (state == null) {
            if (!inside) return null;
            state = new Radiance(now);
            parties.put(player, state);
        }
        if (state.inside != inside) {
            state.inside = inside;
            if (!inside) state.leftAt = now;
        }
        state.advance(player, now);
        return state;
    }

    void onHit(Scene scene, GameEntity source, EntityMonster target, ElementType element, float damage) {
        if ((fields.isEmpty() && reactionCenter == null)
                || (element != ElementType.Ice && element != ElementType.Electric)
                || !Float.isFinite(damage) || damage <= 0 || !target.isAlive()) return;
        if (target.getMonsterData() == null) return;
        var type = target.getMonsterData().getType();
        if (type == MonsterType.MONSTER_ENV_ANIMAL || type == MonsterType.MONSTER_FISH) return;
        // Off-field skills can report a projectile or its parent summon as the attacker.
        for (int depth = 0; depth < 8 && source instanceof EntityGadget gadget; depth++) {
            source = gadget.getOwner();
        }
        Player player = source instanceof EntityAvatar avatar ? avatar.getPlayer()
                : source instanceof EntityClientGadget gadget ? gadget.getOwner() : null;
        if (player == null) return;
        synchronized (scene) {
            int now = scene.getSceneTime();
            if (player.getScene() != scene || !covers(player.getPosition(), target.getPosition(), now)) return;
            var state = update(player, true, now);
            if (state != null && state.pending < MAX) {
                write(player, player.getTeamManager().getEntity(), COUNT, ++state.pending);
            }
        }
    }

    private static final class Radiance {
        boolean inside = true;
        int leftAt, nextRelease, pending, released;

        Radiance(int now) {
            nextRelease = now + PERIOD;
        }

        void advance(Player player, int now) {
            var team = player.getTeamManager();
            boolean release = now - nextRelease >= 0;
            if (release) {
                int periods = (now - nextRelease) / PERIOD + 1;
                nextRelease += periods * PERIOD;
                released = periods == 1 ? pending : 0;
                pending = 0;
                // The native listener also resets COUNT after taking its snapshot. An
                // early zero packet here can erase the last hits just before that copy.
                team.getEntity().getGlobalAbilityValues().put(COUNT, 0f);
            }
            // Avatar_StarSuperconductor_Field_Checker shares mode with the party. The
            // physical inside flag belongs to the active avatar, including after swaps.
            if (inside) write(player, team.getEntity(), MODE, 1);
            var members = new ArrayList<>(team.getActiveTeam());
            int active = team.getCurrentCharacterIndex();
            for (int i = 0; i < members.size(); i++) {
                var member = members.get(i);
                write(player, member, INSIDE, i == active && inside ? 1 : 0);
                if (inside) write(player, member, MODE, 1);
            }
            syncReleased(player, members, released, release);
        }
    }

    private static void clear(Player player) {
        var team = player.getTeamManager();
        write(player, team.getEntity(), COUNT, 0);
        var members = new ArrayList<>(team.getActiveTeam());
        syncReleased(player, members, 0, false);
        write(player, team.getEntity(), MODE, 0);
        for (var member : members) {
            write(player, member, INSIDE, 0);
            write(player, member, MODE, 0);
        }
    }

    // Commit the entire snapshot before callbacks or packets can observe it. Each
    // four-second release must still be sent even when the previous one was identical.
    private static void syncReleased(Player player, List<EntityAvatar> members, int value, boolean release) {
        var team = player.getTeamManager().getEntity();
        boolean changed = release || (team != null && team.getGlobalAbilityValues().getOrDefault(UI, 0f) != value);
        for (var member : members) {
            if (member.getGlobalAbilityValues().getOrDefault(BONUS, 0f) != value) changed = true;
        }
        if (!changed) return;
        for (var member : members) member.getGlobalAbilityValues().put(BONUS, (float) value);
        if (team != null) team.getGlobalAbilityValues().put(UI, (float) value);
        for (var member : members) notifyValue(player, member, BONUS, value);
        if (team != null) notifyValue(player, team, UI, value);
    }

    private static boolean matches(AbilityString key, String name, int hash) {
        return key.hasHash() ? key.getHash() == hash : name.equals(key.getStr());
    }

    // The native listener copies and clears these globals on its own clock. Never
    // relay its partial snapshot or let it overwrite the next window's hit count.
    public static boolean consumeReport(Player player, GameEntity entity, AbilityScalarValueEntry report,
                                        boolean clear) {
        var key = report.getKey();
        String field;
        if (entity instanceof EntityTeam) {
            if (matches(key, COUNT, COUNT_HASH)) return true;
            if (!matches(key, UI, UI_HASH)) return false;
            field = UI;
        } else if (entity instanceof EntityAvatar && matches(key, BONUS, BONUS_HASH)) {
            field = BONUS;
        } else return false;

        var scene = player.getScene();
        if (scene == null) return true;
        synchronized (scene) {
            var team = player.getTeamManager();
            if (entity != team.getEntity() && !team.getActiveTeam().contains(entity)) return true;
            var state = scene.getPolestar().parties.get(player);
            int released = state == null ? 0 : state.released;
            if ((clear ? 0 : report.getFloatValue()) != released) {
                player.sendPacket(new PacketServerGlobalValueChangeNotify(entity, field, released));
            }
        }
        return true;
    }

    private static void write(Player player, GameEntity entity, String key, int value) {
        if (entity == null) return;
        var globals = entity.getGlobalAbilityValues();
        float previous = globals.getOrDefault(key, 0f);
        // Stellar Swirl shares this key and uses mode 2.
        if (previous == value || (MODE.equals(key) && value == 0 && previous != 1)) return;
        publish(player, entity, key, value);
    }

    private static void publish(Player player, GameEntity entity, String key, int value) {
        entity.getGlobalAbilityValues().put(key, (float) value);
        notifyValue(player, entity, key, value);
    }

    private static void notifyValue(Player player, GameEntity entity, String key, int value) {
        entity.onAbilityValueUpdate();
        player.sendPacket(new PacketServerGlobalValueChangeNotify(entity, key, value));
    }

    /** The generic action path has no CurTeamAvatars fan-out and runs copies and resets
     * independently. Let the field's single four-second snapshot drive these values. */
    public static boolean owns(Ability ability, String key) {
        if (ability == null || ability.getData() == null || key == null) return false;
        var name = ability.getData().abilityName;
        return ("TeamAbility_StarSuperconductor".equals(name)
                        && (COUNT.equals(key) || UI.equals(key) || BONUS.equals(key)))
                || ("Avatar_StarSuperconductor_Field_Checker".equals(name) && MODE.equals(key));
    }
}
