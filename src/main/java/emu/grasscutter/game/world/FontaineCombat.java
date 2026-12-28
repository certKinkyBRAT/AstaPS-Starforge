package emu.grasscutter.game.world;

import static emu.grasscutter.game.world.FontaineExploration.*;
import static emu.grasscutter.scripts.constants.ScriptGadgetState.*;

import emu.grasscutter.GameConstants;
import emu.grasscutter.data.GameData;
import emu.grasscutter.game.entity.*;
import emu.grasscutter.game.player.*;
import emu.grasscutter.net.proto.AbilityControlBlockOuterClass.AbilityControlBlock;
import emu.grasscutter.net.proto.AbilityEmbryoOuterClass.AbilityEmbryo;
import emu.grasscutter.net.proto.AttackResultOuterClass.AttackResult;
import emu.grasscutter.server.packet.send.*;
import emu.grasscutter.utils.Utils;
import java.util.*;

/** Scene-local Arkhe charges, Meka suppression and borrowed skill contacts. */
public final class FontaineCombat {
    static final int OUSIA = 501, PNEUMA = 502;
    private static final String LAND = "Avatar_DiveSkill_Octopus_OnGround";
    private static final String CHARGED = "_MACHINAIUSTITIA_CHARGED_";
    private static final String SHIELD = "_ABILITY_CrabShield_Shield_State_Mark";
    private record Charge(int type, int expiry) {}

    private final Map<Player, Charge> blocks = new WeakHashMap<>();
    private final Map<EntityAvatar, Charge> strikes = new WeakHashMap<>();
    private final Map<EntityAvatar, Charge> casts = new WeakHashMap<>();
    private final Map<EntityAvatar, Integer> shields = new WeakHashMap<>();
    private final Map<EntityGadget, Integer> respawn = new WeakHashMap<>();
    private record Stun(int until, float coil, float charged) {}
    private static final String COIL = "_MACHINAIUSTITIA_COIL_STATE_";
    private final Map<EntityMonster, Stun> disabled = new WeakHashMap<>();
    private final Map<EntityGadget, Integer> turning = new WeakHashMap<>();
    private final Map<EntityAvatar, Position> borrowed = Collections.synchronizedMap(new WeakHashMap<>());

    static boolean seed(int id) {
        return id == 70330511 || id == 70330679;
    }

    static boolean opposite(int a, int b) {
        return a == OUSIA && b == PNEUMA || a == PNEUMA && b == OUSIA;
    }

    static boolean shielded(EntityAvatar avatar) {
        return DiveAbilityHelper.isAttached(avatar.getPlayer())
                && avatar.getGlobalAbilityValues().getOrDefault(SHIELD, 0f) > 0;
    }

    static int meka(EntityMonster m) {
        if (m.getMonsterData() == null) return 0;
        int id = m.getMonsterData().getId();
        if (id < 24060100 || id >= 24066300) return 0;
        String type = m.getMonsterData().getArkheGradeType();
        return "Pneuma".equals(type) ? PNEUMA : "Ousia".equals(type) ? OUSIA : 0;
    }

    public synchronized boolean stunned(EntityMonster m) {
        var stun = disabled.get(m);
        return stun != null && stun.until - m.getScene().getSceneTime() > 0;
    }

    private void stun(EntityMonster monster, int now) {
        if (!monster.isAlive() || meka(monster) == 0 || stunned(monster)) return;
        var values = monster.getGlobalAbilityValues();
        disabled.put(monster, new Stun(now + 10000, values.getOrDefault(COIL, 0f),
                values.getOrDefault(CHARGED, 1f)));
        global(monster, CHARGED, 0);
        global(monster, COIL, -1);
    }

    private static void showBlock(Player player, int type) {
        var team = player.getTeamManager().getEntity();
        if (team == null || team.getScene() == null) return;
        global(team, "SGV_BallOP_Pneuma", type == PNEUMA ? 1 : 0);
        global(team, "SGV_BallOP_Ousia", type == OUSIA ? 1 : 0);
    }

    synchronized void pickup(EntityGadget g, Player p) {
        if (!active(g) || !seed(g.getGadgetId()) || (g.getState() != OUSIA && g.getState() != PNEUMA)
                || g.getScene() != p.getScene()
                || g.getPosition().computeDistance(p.getPosition()) > 2 || respawn.containsKey(g)) return;
        var avatar = p.getTeamManager().getCurrentAvatarEntity();
        if (avatar == null || !avatar.isAlive()) return;
        int now = g.getScene().getSceneTime();
        int type = g.getState();
        blocks.put(p, new Charge(type, now + 60000));
        respawn.put(g, now + 10000);
        g.updateState(Default);
        showBlock(p, type);
    }

    static int nativeStrike(String ability, String modifier) {
        if (ability == null || modifier == null) return 0;
        return switch (ability) {
            case "Avatar_Linette_ArkheGrade" -> "ArkheGrade_Timer".equals(modifier) ? OUSIA : 0;
            case "Avatar_PlayerBoy_ElementalArt_Water", "Avatar_PlayerGirl_ElementalArt_Water" ->
                    "Ousia_Shoot".equals(modifier) ? PNEUMA : 0;
            case "Avatar_Furina_ArkheGrade_Handler" -> switch (modifier) {
                case "Furina_ArkheGrade_Attack_Ousia" -> OUSIA;
                case "Furina_ArkheGrade_Attack_Pneuma" -> PNEUMA;
                default -> 0;
            };
            default -> 0;
        };
    }

    static int castSkill(String ability, String name) {
        if (ability == null || name == null) return 0;
        return switch (ability) {
            case "Ability_Avatar_Dive_CrabShield" ->
                    Set.of("CrabShield_Long_Back", "CrabShield_Long_V2", "CrabShield_Short").contains(name) ? 1 : 0;
            case "Avatar_Absorb_SwordFishSlash" ->
                    Set.of("Shoot_Long", "Shoot_Short", "Shoot_Long_Delay").contains(name) ? 2 : 0;
            case "Ability_Avatar_Dive_SealEcho" ->
                    name.equals("SealEcho_Short") || name.equals("Avatar_Dive_SealEcho_Hold_Handler") ? 3 : 0;
            case "Ability_Avatar_Dive_JellyfishBomb" ->
                    name.equals("JellyFish_Long") || name.equals("JellyFish_Short") ? 4 : 0;
            case "Avatar_DiveSkill_Octopus", LAND -> name.startsWith("Octopus_Aim_TriggerAttack") ? 5 : 0;
            default -> 0;
        };
    }

    public synchronized void modifier(GameEntity entity, String ability, String name, boolean added) {
        if (name == null || entity == null || entity.getScene() == null) return;
        var scene = entity.getScene();
        if (entity instanceof EntityTeam && "UNIQUE_Dive_Crab_Shield".equals(name)) {
            for (var p : scene.getPlayers()) {
                if (p.getTeamManager().getEntity() == entity)
                    modifier(p.getTeamManager().getCurrentAvatarEntity(), ability, name, added);
            }
            return;
        }
        if (entity instanceof EntityAvatar a) {
            int skill = castSkill(ability, name);
            if (added && skill > 0) casts.put(a, new Charge(skill, scene.getSceneTime() + 1500));
            int type = nativeStrike(ability, name);
            if (added && type != 0) strikes.put(a, new Charge(type, scene.getSceneTime() + 1500));
            if (("UNIQUE_Dive_Crab_Shield".equals(name) || "UNIQUE_Dive_Crab_Shield_Child".equals(name))
                    && "Ability_Avatar_Dive_CrabShield".equals(ability)) {
                if (added) shields.put(a, scene.getSceneTime() + 10200);
                else shields.remove(a);
                a.getGlobalAbilityValues().put(SHIELD, added ? 1f : 0f);
            }
        } else if (added && entity instanceof EntityMonster m && "Annihilate".equals(name)
                && "ArkheAbility_Annihilate".equals(ability)) {
            stun(m, scene.getSceneTime());
        } else if (added && entity instanceof EntityGadget g && active(g)) {
            if ("BeHitBlunt".equals(name) && rock(g.getGadgetId())) breakRock(g);
            if ("Octopus_Aim_TriggerAttack_OnGadget".equals(name)
                    && ("Avatar_DiveSkill_Octopus".equals(ability) || LAND.equals(ability)))
                turn(g, scene.getSceneTime());
        }
    }

    private int consume(EntityAvatar avatar, int now) {
        var player = avatar.getPlayer();
        var block = blocks.remove(player);
        var strike = strikes.remove(avatar);
        if (block != null) {
            showBlock(player, 0);
            if (block.expiry - now > 0) return block.type;
        }
        return strike != null && strike.expiry - now > 0 ? strike.type : 0;
    }

    static boolean rock(int id) {
        return switch (id) {
            case 70330543, 70330675, 70330676, 70330755, 70330756, 70291467, 70291468 -> true;
            default -> false;
        };
    }

    private static void breakRock(EntityGadget g) {
        var scene = g.getScene();
        var instance = scene.getScriptManager().getGroupInstanceById(g.getGroupId());
        if (instance == null || instance.getLuaGroup() != g.getMetaGadget().group
                || !instance.markScriptGadgetDestroyed(g.getConfigId())) return;
        g.updateState(GearStart);
        scene.removeEntity(g);
        instance.save();
    }

    static int projectileSkill(int id) {
        return switch (id) {
            case 40034104, 40034105, 40034106, 40034110 -> 1;
            case 40034102 -> 2;
            case 40034109, 40034112, 40034113 -> 3;
            case 40034107, 40034108 -> 4;
            case 40034114 -> 5;
            default -> 0;
        };
    }

    private static GameEntity source(GameEntity entity) {
        for (int i = 0; i < 4; i++) {
            if (entity instanceof EntityGadget g) entity = g.getOwner();
            else if (entity instanceof EntityClientGadget c)
                entity = c.getScene().getEntities().get(c.getOwnerEntityId());
            else break;
        }
        return entity;
    }

    synchronized boolean hit(Scene scene, GameEntity target, AttackResult result) {
        var attacker = scene.getEntities().get(result.getAttackerId());
        var owner = source(attacker);
        if (owner instanceof EntityMonster m && stunned(m)) return true;
        if (target instanceof EntityAvatar diver && attacker instanceof EntityBaseGadget bullet
                && bullet.getGadgetId() == 70330476 && shielded(diver)) {
            // The client creates the reflected crab bullet on the charging hit mark.
            global(diver, "_ABILITY_Dive_CrabShield_Charging_Hit_Mark", 1);
            return true;
        }
        if (!(target instanceof EntityGadget) && !(target instanceof EntityMonster)) return false;
        if (!(owner instanceof EntityAvatar a) || !a.isAlive() || a.getPlayer() == null
                || a.getPlayer().getTeamManager() == null
                || a.getPlayer().getTeamManager().getCurrentAvatarEntity() != a) return false;
        int now = scene.getSceneTime();
        if (target instanceof EntityMonster monster && meka(monster) != 0
                && monster.isAlive() && a.getPosition().computeDistance(monster.getPosition()) <= 65) {
            int energy = consume(a, now);
            if (opposite(energy, meka(monster))) stun(monster, now);
            return false;
        }
        if (!(target instanceof EntityGadget g) || !active(g)
                || a.getPosition().computeDistance(g.getPosition()) > 65) return false;
        int id = g.getGadgetId();
        if (id == 70330490 || id == 70330516 || id == 70330523 || id == 70320091) {
            if (id == 70330490 && FontaineTravel.otherStop(g) == null) return false;
            if (id == 70330490 && g.getState() == Default && otherDock(g)) {
                FontaineTravel.fly(g, true);
            } else if (g.getState() == PNEUMA || g.getState() == OUSIA) {
                if (opposite(consume(a, now), g.getState())) {
                    if (id == 70330490) FontaineTravel.fly(g, false);
                    else scene.getFontaine().modifier(g, "ArkheGadget_FusionEffect", true);
                }
            }
            return true;
        }
        int skill = borrowed.containsKey(a) ? 5 : DiveSkills.selected(a);
        if (attacker instanceof EntityBaseGadget bullet) {
            if (projectileSkill(bullet.getGadgetId()) != skill) skill = 0;
        } else {
            var cast = casts.get(a);
            if (cast == null || cast.type != skill || cast.expiry - now <= 0) skill = 0;
        }
        if (Puzzle.GRASS.input(id) && puzzle(g.getGroupId()) == Puzzle.GRASS) {
            if (skill == 2) scene.getFontaine().signal(g, Puzzle.GRASS, true);
            return true;
        }
        if (rock(id) && (skill == 1 || skill == 4)) {
            breakRock(g);
            return true;
        }
        if (rock(id) && DiveAbilityHelper.isAttached(a.getPlayer())) return true;
        if (skill == 3 && id == 70330540) {
            scene.getFontaine().reveal(g);
            return true;
        }
        if (skill == 3 && id == 70330539) {
            g.updateState(GearStart);
            return true;
        }
        if (valve(id)) {
            if (skill == 5) turn(g, now);
            return true;
        }
        return false;
    }

    private static boolean otherDock(EntityGadget ship) {
        return ship.getPosition().computeDistance(ship.getMetaGadget().pos) < 1;
    }

    static boolean valve(int id) {
        return switch (id) {
            case 70900591, 70900594, 70900542, 70900519, 70320105, 70291619 -> true;
            default -> false;
        };
    }

    private void turn(EntityGadget g, int now) {
        if (!valve(g.getGadgetId()) || g.getState() == GearStop || g.getState() == Action01) return;
        var scene = g.getScene();
        // A wheel and its emitter receive the same beam contact. Drive the pair once.
        if (g.getGadgetId() == 70900594) {
            for (var meta : g.getMetaGadget().group.gadgets.values()) {
                if (meta.gadget_id == 70900591
                        && scene.getEntityByConfigId(meta.config_id, g.getGroupId()) instanceof EntityGadget wheel) {
                    turn(wheel, now);
                    return;
                }
            }
            return;
        }
        if (now - turning.getOrDefault(g, now) < 0) return;
        turning.put(g, now + 250);
        if (g.getGadgetId() == 70320105 || g.getGadgetId() == 70291619) {
            g.updateState(g.getState() >= 101 && g.getState() < 104 ? g.getState() + 1 : 101);
            return;
        }
        boolean laser = g.getGadgetId() == 70900591;
        float delta = laser ? 15f : 90f;
        float angle = (g.getGlobalAbilityValues().getOrDefault("gv_DriveRotation", 0f) + delta) % 360;
        global(g, "gv_DriveRotation", angle);
        global(g, "gv_Rotation", angle);
        g.getRotation().setY(g.getMetaGadget().rot.getY() + angle);
        InazumaPuzzles.move(g);
        if (!laser) return;
        for (var meta : g.getMetaGadget().group.gadgets.values()) {
            if (meta.gadget_id == 70900594
                    && scene.getEntityByConfigId(meta.config_id, g.getGroupId()) instanceof EntityGadget emitter) {
                global(emitter, "SGV_Yaw", angle);
                emitter.getRotation().setY(meta.rot.getY() + angle);
                InazumaPuzzles.move(emitter);
            }
        }
        // Rotation alone does not credit receivers. Wait for the actual laser hit callbacks.
    }

    public synchronized boolean borrow(Player p, EntityGadget seed, int option) {
        if (option != 7 || (seed.getGadgetId() != 70900518 && seed.getGadgetId() != 70291462)
                || !active(seed) || seed.getScene() != p.getScene() || DiveAbilityHelper.isAttached(p)
                || seed.getPosition().computeDistance(p.getPosition()) > 5) return false;
        var avatar = p.getTeamManager().getCurrentAvatarEntity();
        if (avatar == null || !avatar.isAlive() || GameData.getAbilityData(LAND) == null) return false;
        borrowed.put(avatar, seed.getPosition().clone());
        if (avatar.getInstancedAbilities().stream().noneMatch(a -> a != null && LAND.equals(a.getData().abilityName)))
            p.getAbilityManager().addAbilityToEntity(avatar, LAND);
        p.sendPacket(new PacketAbilityChangeNotify(avatar));
        p.sendPacket(new PacketAvatarSkillInfoNotify(avatar.getAvatar().getGuid(), 20067, 0, 1));
        global(avatar, "_ABILITY_MagicWave_IsSwitchSkill", 1);
        return true;
    }

    public void appendLandSkill(EntityAvatar avatar, AbilityControlBlock.Builder block) {
        if (!borrowed.containsKey(avatar)) return;
        int hash = Utils.abilityHash(LAND);
        if (block.getAbilityEmbryoListList().stream().anyMatch(e -> e.getAbilityNameHash() == hash)) return;
        block.addAbilityEmbryoList(AbilityEmbryo.newBuilder().setAbilityId(block.getAbilityEmbryoListCount() + 1)
                .setAbilityNameHash(hash).setAbilityOverrideNameHash(GameConstants.DEFAULT_ABILITY_NAME));
    }

    synchronized void tick(Scene scene) {
        int now = scene.getSceneTime();
        for (var a : new ArrayList<>(shields.keySet())) {
            if (a == null || (shields.get(a) - now > 0 && DiveAbilityHelper.isAttached(a.getPlayer()))) continue;
            shields.remove(a);
            a.getGlobalAbilityValues().remove(SHIELD);
        }
        for (var g : new ArrayList<>(respawn.keySet())) {
            if (g == null || now - respawn.getOrDefault(g, now) < 0) continue;
            respawn.remove(g);
            if (active(g) && g.getState() == Default) g.updateState(g.getMetaGadget().state);
        }
        for (var m : new ArrayList<>(disabled.keySet())) {
            if (m == null || now - disabled.get(m).until < 0) continue;
            var previous = disabled.remove(m);
            if (scene.getEntities().get(m.getId()) != m || !m.isAlive()) continue;
            global(m, COIL, previous.coil);
            global(m, CHARGED, previous.charged);
        }
        for (var p : new ArrayList<>(blocks.keySet())) {
            if (p == null) continue;
            if (p.getScene() != scene || blocks.get(p).expiry - now <= 0) {
                blocks.remove(p);
                if (p.getScene() == scene) showBlock(p, 0);
            }
        }
        for (var a : new ArrayList<>(borrowed.keySet())) {
            if (a == null) continue;
            var p = a.getPlayer();
            if (p.getScene() == scene && scene.getEntities().get(a.getId()) == a && a.isAlive() && !DiveAbilityHelper.isAttached(p)
                    && p.getTeamManager().getCurrentAvatarEntity() == a
                    && a.getPosition().computeDistance(borrowed.get(a)) <= 120) continue;
            borrowed.remove(a);
            a.getInstancedAbilities().removeIf(v -> v != null && LAND.equals(v.getData().abilityName));
            if (p.getScene() == scene) {
                global(a, "_ABILITY_MagicWave_IsSwitchSkill", 0);
                p.sendPacket(new PacketAbilityChangeNotify(a));
            }
        }
    }
}
