package emu.grasscutter.game.world;

import emu.grasscutter.data.binout.AbilityMixinData;
import emu.grasscutter.game.ability.*;
import emu.grasscutter.game.entity.*;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.FightProperty;
import emu.grasscutter.server.packet.send.PacketVehiclePhlogistonPointsNotify;
import java.util.*;

public final class NatlanPhlogiston {
    private final Map<EntityAvatar, Integer> nextBurn = new WeakHashMap<>();
    private final Map<EntityGadget, Integer> collected = new WeakHashMap<>();
    private int lastTick = -1;

    static float delta(String type, float value, float current) {
        if (!Float.isFinite(value) || value < 0) return 0;
        if (type == null || "Cost".equals(type)) return -value;
        return switch (type) {
            case "Add" -> value;
            case "Set" -> value - current;
            default -> 0;
        };
    }

    public static boolean change(Ability ability, String type, float value) {
        var player = ability.getPlayerOwner();
        if (player == null || !player.isInNatlan() || player.getScene() != ability.getOwner().getScene())
            return false;
        if (ability.getOwner() instanceof EntityVehicle vehicle) {
            if (!NatsaurusVehicleHelper.isNatsaurusMount(vehicle) || vehicle.getOwner() != player
                    || player.getStaminaManager().getVehicleId() != vehicle.getId()) return false;
            float before = vehicle.getCurPhlogiston();
            float result = before + delta(type, value, before);
            vehicle.setCurPhlogiston(Math.clamp(result, 0f, 50f));
            if (before != vehicle.getCurPhlogiston())
                player.sendPacket(new PacketVehiclePhlogistonPointsNotify(vehicle));
            if (result < 0) player.addPhlogistonValue(result);
        } else {
            player.addPhlogistonValue(delta(type, value, player.getPhlogistonValue()));
        }
        return true;
    }

    // GenerateElemBall on this prefab is a death action. Credit once on server death,
    // even when the client skips the ability notification or sends it before the hit.
    static void brokenRock(EntityGadget g, GameEntity attacker) {
        var scene = g.getScene();
        if (scene.getEntities().get(g.getId()) != g) return;
        var player = attacker instanceof EntityAvatar a ? a.getPlayer()
                : attacker instanceof EntityVehicle v ? v.getOwner()
                : attacker instanceof EntityClientGadget c ? c.getOwner() : scene.getHost();
        if (player != null && player.getScene() == scene && player.isInNatlan()
                && player.getPosition().computeDistance(g.getPosition()) <= 40)
            player.addPhlogistonValue(20);
    }

    public static boolean pickup(Ability ability, float energy) {
        if (ability.getOwner() instanceof EntityGadget rock && rock.getGadgetId() == 73002015)
            return true;
        var player = ability.getPlayerOwner();
        if (player == null || !player.isInNatlan() || !Float.isFinite(energy) || energy <= 0) return false;
        if (ability.getOwner() instanceof EntityGadget g && (g.getGadgetId() == 70331082
                || g.getGadgetId() == 73005061)) {
            return player.getScene().getNatlan().collect(player, g, energy);
        }
        return change(ability, "Add", energy);
    }

    synchronized boolean collect(Player player, EntityGadget g, float energy) {
        var scene = player.getScene();
        if (scene == null || g.getScene() != scene || scene.getEntities().get(g.getId()) != g
                || collected.containsKey(g)) return false;
        var ride = scene.getEntities().get(player.getStaminaManager().getVehicleId());
        var position = ride instanceof EntityVehicle ? ride.getPosition() : player.getPosition();
        if (position.computeDistance(g.getPosition()) > 4) return false;
        NatlanObjectives.credit(player, g, null);
        if (ride instanceof EntityVehicle v && v.getOwner() == player && v.isAlive()
                && NatsaurusVehicleHelper.isNatsaurusMount(v) && v.getCurPhlogiston() < 50) {
            float recharge = Math.min(energy, 50 - v.getCurPhlogiston());
            v.setCurPhlogiston(v.getCurPhlogiston() + recharge);
            player.sendPacket(new PacketVehiclePhlogistonPointsNotify(v));
            energy -= recharge;
        } else if (player.getPhlogistonValue() >= 100) return false;
        collected.put(g, scene.getSceneTime() + 15000);
        if (energy > 0) player.addPhlogistonValue(energy);
        g.updateState(202);
        return true;
    }

    static boolean protectedFromLava(int ride, int avatar, boolean moving) {
        return ride == 45003031 || ride == 45003060 || ride == 45003061
                || moving && (avatar == 10000102 || avatar == 10000106 || avatar == 10000110 || avatar == 10000111);
    }

    private static boolean hot(GameEntity entity) {
        if (entity == null) return false;
        if (entity.getGlobalAbilityValues().getOrDefault("GV_Is_In_LiquidPhlogiston", 0f) > 0) return true;
        return entity.getInstancedModifiers().values().stream().anyMatch(c -> {
            var data = c.getAbilityData();
            return data != null && "SceneAbility_LiquidPhlogistonArea".equals(data.abilityName)
                    && data.modifiers != null && c.getModifierData() != null
                    && (data.modifiers.get("LiquidPhlogistonAreaModifier_UI") == c.getModifierData()
                        || data.modifiers.get("UNIQUE_LiquidPhlogistonAreaModifier_Eff") == c.getModifierData());
        });
    }

    private static void drain(GameEntity entity, float elapsed) {
        if (entity == null) return;
        for (var controller : entity.getInstancedModifiers().values()) {
            var modifier = controller.getModifierData();
            var ability = controller.getAbility();
            if (modifier == null || modifier.modifierMixins == null || ability == null) continue;
            for (var mixin : modifier.modifierMixins) {
                if (mixin == null || mixin.type != AbilityMixinData.Type.ChangePhlogistonMixin) continue;
                change(ability, mixin.costType, mixin.speed.get(ability) * elapsed);
            }
        }
    }

    synchronized void tick(Scene scene) {
        int now = scene.getSceneTime();
        if (lastTick >= 0 && now - lastTick < 200) return;
        float elapsed = lastTick < 0 ? 0 : Math.min(1f, (now - lastTick) / 1000f);
        lastTick = now;
        collected.entrySet().removeIf(entry -> {
            var g = entry.getKey();
            if (scene.getEntities().get(g.getId()) != g) return true;
            if (now < entry.getValue()) return false;
            g.updateState(0);
            return true;
        });
        for (var player : scene.getPlayers()) {
            if (player.getTeamManager() == null || !player.isInNatlan()) continue;
            var avatar = player.getTeamManager().getCurrentAvatarEntity();
            if (avatar == null || !avatar.isAlive()) continue;
            var ride = scene.getEntities().get(player.getStaminaManager().getVehicleId());
            int vehicle = ride instanceof EntityVehicle v ? v.getGadgetId() : 0;
            var pos = vehicle == 0 ? player.getPosition() : ride.getPosition();
            for (var entity : scene.getEntities().values()) {
                if (!(entity instanceof EntityGadget g) || pos.computeDistance(g.getPosition()) > 2.5) continue;
                int id = g.getGadgetId();
                NatlanExploration.touch(player, g);
                if (id == 70331082 || id == 73005061) {
                    collect(player, g, id == 70331082 ? 60 : 30);
                } else if (id == 70331097 || id == 70331070 || id == 70331417) {
                    NatlanObjectives.credit(player, g, null);
                }
            }
            drain(vehicle == 0 ? avatar : ride, elapsed);
            if ((!hot(avatar) && !hot(player.getTeamManager().getEntity()) && !hot(ride))
                    || protectedFromLava(vehicle, avatar.getAvatar().getAvatarId(),
                            NightsoulStaminaExempt.shouldSkipCharacterStamina(avatar))) {
                nextBurn.remove(avatar);
            } else if (now >= nextBurn.computeIfAbsent(avatar, k -> now + 1000)) {
                nextBurn.put(avatar, now + 1000);
                avatar.loseHpByAbility(avatar.getFightProperty(FightProperty.FIGHT_PROP_MAX_HP) * .1f, true);
            }
        }
    }
}
