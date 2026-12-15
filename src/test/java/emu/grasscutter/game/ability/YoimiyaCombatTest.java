package emu.grasscutter.game.ability;

import static emu.grasscutter.game.props.FightProperty.*;
import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.binout.AbilityData;
import emu.grasscutter.data.excels.ProudSkillData;
import emu.grasscutter.data.excels.avatar.AvatarData;
import emu.grasscutter.data.excels.avatar.AvatarSkillDepotData;
import emu.grasscutter.data.excels.monster.MonsterData;
import emu.grasscutter.data.excels.scene.SceneData;
import emu.grasscutter.game.avatar.Avatar;
import emu.grasscutter.game.dps.DPSEntity;
import emu.grasscutter.game.entity.EntityAvatar;
import emu.grasscutter.game.entity.EntityClientGadget;
import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.systems.TestPlayers;
import emu.grasscutter.game.world.Position;
import emu.grasscutter.game.world.Scene;
import emu.grasscutter.game.world.World;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.proto.AbilityIdentifierOuterClass.AbilityIdentifier;
import emu.grasscutter.net.proto.AbilityInvocationsNotifyOuterClass.AbilityInvocationsNotify;
import emu.grasscutter.net.proto.AbilityInvokeArgumentOuterClass.AbilityInvokeArgument;
import emu.grasscutter.net.proto.AbilityInvokeEntryHeadOuterClass.AbilityInvokeEntryHead;
import emu.grasscutter.net.proto.AbilityInvokeEntryOuterClass.AbilityInvokeEntry;
import emu.grasscutter.net.proto.AbilityMetaModifierChangeOuterClass.AbilityMetaModifierChange;
import emu.grasscutter.net.proto.AbilityStringOuterClass.AbilityString;
import emu.grasscutter.net.proto.AttackResultOuterClass.AttackResult;
import emu.grasscutter.net.proto.CombatInvocationsNotifyOuterClass.CombatInvocationsNotify;
import emu.grasscutter.net.proto.CombatInvokeEntryOuterClass.CombatInvokeEntry;
import emu.grasscutter.net.proto.CombatTypeArgumentOuterClass.CombatTypeArgument;
import emu.grasscutter.net.proto.EvtBeingHitInfoOuterClass.EvtBeingHitInfo;
import emu.grasscutter.net.proto.EvtCreateGadgetNotifyOuterClass.EvtCreateGadgetNotify;
import emu.grasscutter.net.proto.ModifierActionOuterClass.ModifierAction;
import emu.grasscutter.server.packet.recv.HandlerCombatInvocationsNotify;
import emu.grasscutter.server.packet.recv.HandlerEvtCreateGadgetNotify;
import emu.grasscutter.server.packet.send.PacketAbilityInvocationsNotify;
import emu.grasscutter.utils.JsonUtils;
import it.unimi.dsi.fastutil.ints.IntSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
class YoimiyaCombatTest {
    private final List<BasePacket> packets = new ArrayList<>();
    private final Scene scene = new Scene(new World(new TestPlayers.TestPlayer(TestPlayers.server(), 74900)),
            JsonUtils.decode("{id:3}", SceneData.class)) {
        @Override public void broadcastPacket(BasePacket packet) {
            if (packet instanceof PacketAbilityInvocationsNotify) packets.add(packet);
        }
    };

    private EntityMonster enemy(float x, String type) {
        var data = JsonUtils.decode("{id:20010101,type:'%s',hpBase:1000,defenseBase:200}".formatted(type),
                MonsterData.class);
        var enemy = new EntityMonster(scene, data, new Position(x, 0, 0), new Position(), 1);
        scene.getEntities().put(enemy.getId(), enemy);
        return enemy;
    }

    private void tag(AurousBlaze blaze, EntityMonster target, int now, int duration) {
        var meta = AbilityMetaModifierChange.newBuilder().setApplyEntityId(123)
                .setModifierLocalId(4).setAction(ModifierAction.ModifierAction_ADDED).build();
        var entry = AbilityInvokeEntry.newBuilder().setEntityId(target.getId())
                .setHead(AbilityInvokeEntryHead.newBuilder().setInstancedModifierId(7).setTargetId(123))
                .setAbilityData(meta.toByteString()).build();
        blaze.spread(target, entry, meta, now, duration);
    }

    @Test
    void spreadCopiesNativeMarkAndExpiresWithoutStackingOrLosingOtherDefChanges() throws Exception {
        var first = enemy(20, "MONSTER_ORDINARY");
        var boss = enemy(26, "MONSTER_BOSS");
        var far = enemy(26.01f, "MONSTER_ORDINARY");
        var animal = enemy(21, "MONSTER_ENV_ANIMAL");
        var dead = enemy(22, "MONSTER_ORDINARY");
        dead.setFightProperty(FIGHT_PROP_CUR_HP, 0f);
        var blaze = new AurousBlaze();
        tag(blaze, first, 0, 10000);
        assertEquals(1, packets.size());
        var add = AbilityInvocationsNotify.parseFrom(packets.getFirst().getData()).getInvokes(0);
        assertEquals(boss.getId(), add.getEntityId());
        assertEquals(123, add.getHead().getTargetId());
        assertEquals(4, AbilityMetaModifierChange.parseFrom(add.getAbilityData()).getModifierLocalId());
        assertEquals(110f, first.getFightProperty(FIGHT_PROP_CUR_DEFENSE));
        assertEquals(110f, boss.getFightProperty(FIGHT_PROP_CUR_DEFENSE));
        for (var other : List.of(far, dead, animal)) assertNull(other.getAurousBlaze());
        var old = boss.getAurousBlaze();
        blaze.onCast();
        tag(blaze, first, 3000, 14000);
        old.tick(boss, 10000);
        boss.recalcStats();
        assertEquals(110f, boss.getFightProperty(FIGHT_PROP_CUR_DEFENSE));
        boss.addFightProperty(FIGHT_PROP_CUR_DEFENSE, -20f);
        boss.getAurousBlaze().tick(boss, 16999);
        assertEquals(-0.45f, boss.getFightProperty(FIGHT_PROP_DEFENSE_PERCENT));
        boss.getAurousBlaze().tick(boss, 17000);
        assertNull(boss.getAurousBlaze());
        assertEquals(180f, boss.getFightProperty(FIGHT_PROP_CUR_DEFENSE));
        var remove = AbilityInvocationsNotify.parseFrom(packets.getLast().getData()).getInvokes(0);
        assertEquals(ModifierAction.ModifierAction_REMOVED,
                AbilityMetaModifierChange.parseFrom(remove.getAbilityData()).getAction());
        first.getAurousBlaze().remove(first, 7);
        assertEquals(200f, first.getFightProperty(FIGHT_PROP_CUR_DEFENSE));
    }

    @Test
    void transferDoesNotPropagateOrRestartDuration() {
        var first = enemy(0, "MONSTER_ORDINARY");
        var second = enemy(8, "MONSTER_ORDINARY");
        var third = enemy(10, "MONSTER_ORDINARY");
        var blaze = new AurousBlaze();
        tag(blaze, first, 100, 10000);
        tag(blaze, second, 3000, 10000);
        assertNull(third.getAurousBlaze());
        second.getAurousBlaze().tick(second, 10100);
        assertNull(second.getAurousBlaze());
    }

    private EntityAvatar equipYoimiya() {
        var player = (TestPlayers.TestPlayer) scene.getWorld().getHost();
        player.setScene(scene);
        var data = JsonUtils.decode("{name:'Yoimiya',id:10000049}", AvatarData.class);
        var caster = new EntityAvatar(scene, new Avatar() {
            @Override public int getAvatarId() { return 10000049; }
            @Override public int getLevel() { return 90; }
            @Override public AvatarData getAvatarData() { return data; }
            @Override public AvatarSkillDepotData getSkillDepot() { return new AvatarSkillDepotData(); }
            @Override public IntSet getTalentIdList() { return IntSet.of(); }
            @Override public Map<Integer, Integer> getSkillLevelMap() { return Map.of(10492, 7, 10495, 7); }
            @Override public Map<Integer, Integer> getProudSkillBonusMap() { return Map.of(4932, 3, 4939, 3); }
            @Override public TestPlayers.TestPlayer getPlayer() { return player; }
        });
        player.getTeamManager().getActiveTeam().add(caster);
        scene.getEntities().put(caster.getId(), caster);
        return caster;
    }

    @Test
    void nativeBurstInvokeTriggersSpreadAndEarlyRemovalRestoresPrimaryDefense() throws Exception {
        var caster = equipYoimiya();
        var first = enemy(0, "MONSTER_ORDINARY");
        var second = enemy(3, "MONSTER_ORDINARY");
        String name = "Avatar_Yoimiya_ElementalBurst_SetTag";
        var ability = JsonUtils.decode("{abilityName:'" + name + "',modifiers:{'"
                + AurousBlaze.TAG + "':{}}}", AbilityData.class);
        var prior = GameData.getAbilityDataMap().put(name, ability);
        try {
            var manager = scene.getWorld().getHost().getAbilityManager();
            var meta = AbilityMetaModifierChange.newBuilder().setApplyEntityId(caster.getId())
                    .setParentAbilityName(AbilityString.newBuilder().setStr(name))
                    .setAction(ModifierAction.ModifierAction_ADDED);
            var invoke = AbilityInvokeEntry.newBuilder().setEntityId(first.getId())
                    .setArgumentType(AbilityInvokeArgument.AbilityInvokeArgument_ABILITY_META_MODIFIER_CHANGE)
                    .setHead(AbilityInvokeEntryHead.newBuilder().setTargetId(caster.getId())
                            .setInstancedModifierId(88));
            manager.onAbilityInvoke(invoke.setAbilityData(meta.build().toByteString()).build());
            assertEquals(110f, first.getFightProperty(FIGHT_PROP_CUR_DEFENSE));
            assertEquals(110f, second.getFightProperty(FIGHT_PROP_CUR_DEFENSE));
            meta.setAction(ModifierAction.ModifierAction_REMOVED);
            manager.onAbilityInvoke(invoke.setAbilityData(meta.build().toByteString()).build());
            assertEquals(200f, first.getFightProperty(FIGHT_PROP_CUR_DEFENSE));
            assertEquals(110f, second.getFightProperty(FIGHT_PROP_CUR_DEFENSE));
        } finally {
            GameData.getAbilityDataMap().compute(name, (k, v) -> prior);
        }
    }

    @Test
    void infusedNormalsCreateOnlyTheirOwnProjectileAndChargedKindlingStaysNative() throws Exception {
        var caster = equipYoimiya();
        var player = caster.getPlayer();
        player.getSession().setPlayer(player);
        var dummy = new DPSEntity(scene, JsonUtils.decode(
                "{id:20010101,type:'MONSTER_ORDINARY',hpBase:1000,defenseBase:200}", MonsterData.class),
                new Position(8, 0, 0), new Position(), 90);
        scene.getEntities().put(dummy.getId(), dummy);
        int count = scene.getEntities().size();
        var create = new HandlerEvtCreateGadgetNotify();
        for (int config : List.of(41049021, 41049022, 41049023, 41049024, 41049025, 41049011)) {
            var shot = EvtCreateGadgetNotify.newBuilder().setConfigId(config).setEntityId(config)
                    .setOwnerEntityId(caster.getId()).setTargetEntityId(dummy.getId()).build();
            create.handle(player.getSession(), new byte[0], shot.toByteArray());
            assertEquals(++count, scene.getEntities().size());
            assertEquals(config, ((EntityClientGadget) scene.getEntityById(config)).getGadgetId());
        }
        assertFalse(YoimiyaConstellations.isSkillProjectile(41049011));
        assertFalse(YoimiyaConstellations.isSkillProjectile(41049026));
        assertTrue(YoimiyaConstellations.overrides(
                caster.getAvatar(), "Bullet_Yoimiya_GoldFish_Material").isEmpty());

        var hit = AttackResult.newBuilder().setAttackerId(41049011).setDefenseId(dummy.getId())
                .setElementType(1).setDamage(11409.215f).setAbilityIdentifier(AbilityIdentifier.newBuilder()
                        .setInstancedAbilityId(1).setLocalId(1041)).build();
        var entry = CombatInvokeEntry.newBuilder()
                .setArgumentType(CombatTypeArgument.CombatTypeArgument_COMBAT_EVT_BEING_HIT)
                .setCombatData(EvtBeingHitInfo.newBuilder().setAttackResult(hit).build().toByteString());
        var packet = CombatInvocationsNotify.newBuilder().addInvokeList(entry).build();
        new HandlerCombatInvocationsNotify().handle(player.getSession(), new byte[0], packet.toByteArray());
        assertEquals(1, dummy.getHitCount());
        assertEquals(hit.getDamage(), dummy.getTotalDamage());
    }

    @Test
    void skillAndBurstUseEffectiveTalentLevelIncludingBonusRanks() {
        var avatar = equipYoimiya().getAvatar();
        var skill = JsonUtils.decode("{proudSkillId:493210,proudSkillGroupId:4932,addProps:[],"
                + "paramList:[0.61744,10,10,1.61744]}", ProudSkillData.class);
        var burst = JsonUtils.decode("{proudSkillId:493910,proudSkillGroupId:4939,addProps:[],"
                + "paramList:[2.2896,2.196,2,10]}", ProudSkillData.class);
        skill.onLoad();
        burst.onLoad();
        var rows = GameData.getProudSkillDataMap();
        var oldSkill = rows.put(493210, skill);
        var oldBurst = rows.put(493910, burst);
        try {
            assertTrue(YoimiyaConstellations.isSkillProjectile(41049021));
            assertTrue(YoimiyaConstellations.isSkillProjectile(41049014));
            var normal = YoimiyaConstellations.overrides(avatar, "Bullet_Yoimiya_NormalAttack_Handler");
            var opening = YoimiyaConstellations.overrides(avatar, "Bullet_Yoimiya_ElementalBurst_Material");
            var blaze = YoimiyaConstellations.overrides(avatar, "Avatar_Yoimiya_ElementalBurst_SetTag");
            assertEquals(6.61744f, normal.get("ElementalArtRaito"), 0.00001f);
            assertEquals(9.7896f, opening.get("ElementalBurst_Damage"), 0.00001f);
            assertEquals(9.696f, blaze.get("Damage_Perhit"), 0.00001f);
            assertEquals(10f, YoimiyaConstellations.burstDuration(avatar));
        } finally {
            rows.compute(493210, (k, v) -> oldSkill);
            rows.compute(493910, (k, v) -> oldBurst);
        }
    }
}
