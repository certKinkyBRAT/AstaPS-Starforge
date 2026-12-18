package emu.grasscutter.game.world;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.binout.AbilityData;
import emu.grasscutter.game.ability.Ability;
import emu.grasscutter.game.ability.AbilityMaxHpRatioHelper;
import emu.grasscutter.data.excels.GadgetData;
import emu.grasscutter.game.entity.EntityGadget;
import emu.grasscutter.net.proto.AbilityControlBlockOuterClass.AbilityControlBlock;
import emu.grasscutter.data.excels.monster.MonsterData;
import emu.grasscutter.game.ability.AbilityManager;
import emu.grasscutter.game.avatar.Avatar;
import emu.grasscutter.game.entity.EntityAvatar;
import emu.grasscutter.game.entity.EntityClientGadget;
import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.props.SceneType;
import emu.grasscutter.game.props.ElementType;
import emu.grasscutter.game.props.FightProperty;
import emu.grasscutter.game.systems.TestPlayers;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.AbilityInvokeEntryOuterClass.AbilityInvokeEntry;
import emu.grasscutter.net.proto.AbilityInvokeEntryHeadOuterClass.AbilityInvokeEntryHead;
import emu.grasscutter.net.proto.AbilityMetaModifierChangeOuterClass.AbilityMetaModifierChange;
import emu.grasscutter.net.proto.EntityFightPropUpdateNotifyOuterClass.EntityFightPropUpdateNotify;
import emu.grasscutter.net.proto.ModifierActionOuterClass.ModifierAction;
import emu.grasscutter.net.proto.AbilityInvokeArgumentOuterClass.AbilityInvokeArgument;
import emu.grasscutter.net.proto.AbilityScalarValueEntryOuterClass.AbilityScalarValueEntry;
import emu.grasscutter.net.proto.CombatInvocationsNotifyOuterClass.CombatInvocationsNotify;
import emu.grasscutter.net.proto.EvtAnimatorParameterInfoOuterClass.EvtAnimatorParameterInfo;
import emu.grasscutter.net.proto.AbilityMixinWidgetMpSupportOuterClass.AbilityMixinWidgetMpSupport;
import emu.grasscutter.net.proto.EvtCreateGadgetNotifyOuterClass.EvtCreateGadgetNotify;
import emu.grasscutter.net.proto.GadgetInteractReqOuterClass.GadgetInteractReq;
import emu.grasscutter.net.proto.SceneEntityInfoOuterClass.SceneEntityInfo;
import emu.grasscutter.utils.JsonUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@ExtendWith(ServerResourceFixture.class)
class WanderingTideTest {
    private TestPlayers.TestPlayer player;
    private Scene scene;
    private EntityMonster boss;
    private EntityAvatar avatar;
    private final EntityClientGadget[] rifts = new EntityClientGadget[4];

    @BeforeEach
    void setup() {
        player = new TestPlayers.TestPlayer(TestPlayers.server(), 3);
        scene = new TestWorld.TestScene(TestWorld.create(player), 20412, SceneType.SCENE_DUNGEON) {
            @Override public void broadcastPacket(BasePacket packet) { player.sendPacket(packet); }
        };
        player.setScene(scene);
        var member = new Avatar() {
            @Override public TestPlayers.TestPlayer getPlayer() { return player; }
        };
        member.setCurrentHp(100);
        avatar = new EntityAvatar(scene, member) {
            @Override public SceneEntityInfo toProto() {
                return SceneEntityInfo.newBuilder().setEntityId(getId()).build();
            }
        };
        player.getTeamManager().getActiveTeam().add(avatar);
        scene.getEntities().put(avatar.getId(), avatar);
        var data = JsonUtils.decode("{id:29170103,hpBase:100,affix:[]}", MonsterData.class);
        boss = new EntityMonster(scene, data, new Position(22,1292,-15121), new Position(), 1);
        boss.setGroupId(220412001);
        boss.setConfigId(1001);
        scene.getEntities().put(boss.getId(), boss);
        for (int i = 0; i < 4; i++) {
            var pos = new Position(22 + (i == 0 || i == 3 ? 22.5f : -22.5f),
                    1292.7f, -15121 + (i < 2 ? 22.5f : -22.5f));
            rifts[i] = new EntityClientGadget(scene, player, EvtCreateGadgetNotify.newBuilder()
                    .setOwnerEntityId(boss.getId()).setConfigId(42917006+i)
                    .setEntityId(536871000+i).setInitPos(pos.toProto()).build());
            scene.getEntities().put(rifts[i].getId(), rifts[i]);
        }
    }

    private void finishRecovery() {
        for (int i = 0; i < 20; i++) scene.getScheduler().runTasks();
    }

    @Test
    void rushAndTeamHandlersBelongToThisDungeonOnly() {
        var block = AbilityControlBlock.newBuilder();
        WanderingTide.appendAbilities(new TestWorld.TestScene(player.getWorld(), 20384,
                SceneType.SCENE_DUNGEON), block, false);
        assertEquals(0, block.getAbilityEmbryoListCount());
        WanderingTide.appendAbilities(scene, block, false);
        WanderingTide.appendAbilities(scene, block, false);
        assertEquals(4, block.getAbilityEmbryoListCount());
        for (int i = 0; i < 4; i++) {
            var skill = block.getAbilityEmbryoList(i);
            assertEquals(i+1, skill.getAbilityId());
            assertEquals(emu.grasscutter.utils.Utils.abilityHash(
                    "Monster_Metatron_S01_Void0" + (i+1) + "_AvatarTransmit"), skill.getAbilityNameHash());
        }
        block.clear();
        WanderingTide.appendAbilities(scene, block, true);
        assertEquals(1, block.getAbilityEmbryoListCount());
        assertEquals(emu.grasscutter.utils.Utils.abilityHash("Monster_Metatron_S01_AvatarHandler"),
                block.getAbilityEmbryoList(0).getAbilityNameHash());
    }

    @Test
    void completedClientRushIsNeverInterruptedOrReplayed() {
        player.getPosition().set(rifts[2].getPosition());
        var exit = WanderingTide.destination(player, rifts[2]);
        WanderingTide.interact(player, rifts[2], GadgetInteractReq.getDefaultInstance());
        player.getPosition().set(exit);
        player.getPosition().set(exit.getX() + 1, exit.getY(), exit.getZ());
        finishRecovery();
        assertEquals(1, player.sent.size());
        assertEquals(1, player.getPosition().computeDistance(exit), .01);
    }

    @Test
    void nativeEntranceHasExclusiveCameraAndThenReleasesCombat() {
        player.getPosition().set(35.55f,1292.5f,-15121.56f);
        var fight = new WanderingTide();
        var view = boss.toProto();
        assertEquals(254, view.getMonster().getTitleId());
        assertEquals(2027001, view.getMonster().getSpecialNameId());
        assertEquals("Matrix of Eternally Transcendent Algorithms\nTotalitarian Regulatory Overseer Network",
                view.getName());
        assertEquals(0, view.getMonster().getAttackTargetId());
        fight.tick(scene, 300);
        boss.onTick(1);
        assertTrue(player.sent.isEmpty());
        fight.tick(scene, 3550);
        boss.onTick(4);
        assertTrue(player.sent.isEmpty());
        assertEquals(0, boss.toProto().getMonster().getAttackTargetId());
        fight.tick(scene, 7300);
        assertTrue(player.sent.isEmpty());
        assertEquals(avatar.getId(), boss.toProto().getMonster().getAttackTargetId());
        player.sent.clear();
        fight.tick(scene, 7400);
        boss.onTick(8);
        assertEquals(PacketOpcodes.MonsterForceAlertNotify, player.sent.getFirst().getOpcode());
    }

    private EntityGadget gadget(int id) {
        return scene.getEntities().values().stream().filter(e -> e instanceof EntityGadget g
                && g.getGadgetId() == id).map(EntityGadget.class::cast).findFirst().orElse(null);
    }

    private long count(int id) {
        return scene.getEntities().values().stream().filter(e ->
                e instanceof EntityMonster m && m.getEntityTypeId() == id
                || e instanceof EntityGadget g && g.getGadgetId() == id).count();
    }

    @Test
    void sealCreatesThreeIndependentElementalTargetsOnlyDuringTheCast() {
        var id = WanderingTideSeal.ENERGY;
        var old = GameData.getGadgetDataMap().put(id, JsonUtils.decode("{id:" + id + ",type:Gadget}", GadgetData.class));
        try {
            var seal = new WanderingTideSeal();
            var values = boss.getGlobalAbilityValues();
            values.put(WanderingTideSeal.MESH, 1f);
            seal.tick(scene, boss, 0, 0);
            seal.tick(scene, boss, 0, 3900);
            assertNull(gadget(id));
            seal.tick(scene, boss, 0, 4000);
            assertEquals(3, count(id));
            for (int i = 1; i <= 3; i++) {
                var crystal = gadget(id);
                assertSame(boss, crystal.getOwner());
                assertEquals(1293f, crystal.getPosition().getY());
                assertEquals(1293f, crystal.toProto().getMotionInfo().getPos().getY());
                crystal.setFightProperty(FightProperty.FIGHT_PROP_CUR_HP, 100);
                crystal.damage(10000, avatar.getId(), ElementType.None);
                assertEquals(100, crystal.getFightProperty(FightProperty.FIGHT_PROP_CUR_HP));
                crystal.getGlobalAbilityValues().put(WanderingTideObjectives.CHARGE, 100f);
                seal.tick(scene, boss, 0, 4000 + i * 500);
                assertEquals(3-i, count(id));
                assertEquals((float)i, values.get(WanderingTideSeal.COUNT));
            }
            seal.tick(scene, boss, 0, 6000);
            assertNull(gadget(id));
            values.remove(WanderingTideSeal.MESH);
            seal.tick(scene, boss, 0, 7000);
            values.put(WanderingTideSeal.MESH, 1f);
            seal.tick(scene, boss, 0, 90000);
            seal.tick(scene, boss, 0, 94000);
            assertEquals(3, count(id));
            seal.tick(scene, boss, 1, 95000);
            assertNull(gadget(id));
        } finally {
            GameData.getGadgetDataMap().compute(id, (k,v) -> old);
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {99, 100})
    void sealFinisherResolvesOnceAgainstTheLastCrystalCharge(int lastCharge) throws Exception {
        int id = WanderingTideSeal.ENERGY;
        var saved = GameData.getGadgetDataMap().put(id,
                JsonUtils.decode("{id:" + id + ",type:Gadget}", GadgetData.class));
        try {
            var team = player.getTeamManager();
            team.setEntity(new emu.grasscutter.game.entity.EntityTeam(player));
            var reserve = new EntityAvatar(scene, new Avatar() {
                @Override public TestPlayers.TestPlayer getPlayer() { return player; }
            });
            team.getActiveTeam().add(reserve);
            scene.getPlayers().add(player);
            player.getPosition().set(boss.getPosition());
            for (var member : team.getActiveTeam()) {
                var handler = new AbilityData();
                handler.abilityName = "Monster_Metatron_S01_AvatarHandler";
                member.getInstancedAbilities().add(new Ability(handler, member, player));
                member.setFightProperty(FightProperty.FIGHT_PROP_MAX_HP, 100);
                member.setFightProperty(FightProperty.FIGHT_PROP_CUR_HP, 100);
            }
            var fight = scene.getWanderingTide();
            var manager = new AbilityManager(player);
            var change = AbilityMetaModifierChange.newBuilder().setModifierLocalId(7)
                    .setApplyEntityId(boss.getId()).setAction(ModifierAction.ModifierAction_ADDED);
            change.getParentAbilityNameBuilder().setStr("Monster_Metatron_S01_Seal");
            var hit = AbilityInvokeEntry.newBuilder().setEntityId(avatar.getId())
                    .setHead(AbilityInvokeEntryHead.newBuilder().setInstancedAbilityId(20)
                            .setInstancedModifierId(29).setModifierConfigLocalId(7).setTargetId(boss.getId()))
                    .setArgumentType(AbilityInvokeArgument.AbilityInvokeArgument_ABILITY_META_MODIFIER_CHANGE)
                    .setAbilityData(change.build().toByteString());
            boss.getGlobalAbilityValues().put(WanderingTideSeal.MESH, 1f);
            fight.tick(scene, 0);
            manager.processAbilityInvoke(hit.build()); // too early
            fight.tick(scene, 4000);
            assertTrue(avatar.isAlive());
            for (int i = 1; i <= 2; i++) {
                gadget(id).getGlobalAbilityValues().put(WanderingTideObjectives.CHARGE, 100f);
                fight.tick(scene, 4000 + i * 1000);
            }
            avatar.setLockHP(true);
            gadget(id).getGlobalAbilityValues().put(WanderingTideObjectives.CHARGE, (float) lastCharge);
            manager.processAbilityInvoke(hit.build());
            fight.tick(scene, 30000);
            assertEquals(lastCharge == 100, avatar.isAlive());
            if (!avatar.isAlive()) {
                team.getActiveTeam().remove(avatar);
                scene.getEntities().put(reserve.getId(), reserve);
            }
            manager.processAbilityInvoke(hit.setEntityId(reserve.getId()).build());
            fight.tick(scene, 30200);
            assertEquals(100, reserve.getFightProperty(FightProperty.FIGHT_PROP_CUR_HP));
            assertEquals(lastCharge == 100 ? 0 : 1, ((TestWorld.TestScene) scene).kills);
        } finally {
            GameData.getGadgetDataMap().compute(id, (k, v) -> saved);
        }
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
            "Metatron_S01_Flower_CommonSettings, 42917014, 13, -0.92",
            "Metatron_S01_Flower_CommonSettings, 42917014, 16, -0.92",
            "Metatron_S01_ReviveBuff_CommonSettings, 42917018, 7, -0.96",
            "Metatron_S01_TimeMolt_CommonSettings, 42917020, 1, -0.82",
            "Monster_Metatron_S01_Underling01_StageControl, 29170201, 1, -0.6",
            "Monster_Metatron_S01_Underling02_StageControl, 29170301, 1, -0.6"
    })
    void objectiveCannotRescaleItsOwner(String name, int id, int slot, float ratio) throws Exception {
        var data = JsonUtils.decode("""
                {abilityName:%s,
                 onAdded:[{"$type":"ApplyModifier",modifierName:SelfStats}],
                 modifiers:{SelfStats:{state:Limbo,properties:{Actor_MaxHPRatio:%s}}}}
                """.formatted(name, ratio), AbilityData.class);
        var saved = GameData.getAbilityDataMap().put(name, data);
        boolean gadget = id >= 40000000;
        var savedGadget = gadget ? GameData.getGadgetDataMap().put(id,
                JsonUtils.decode("{id:" + id + ",type:Gadget}", GadgetData.class)) : null;
        var pos = new Position(-701.2f, -.6f, -12507.06f);
        emu.grasscutter.game.entity.GameEntity objective = gadget
                ? new EntityGadget(scene, id, pos)
                : new EntityMonster(scene, JsonUtils.decode("{id:" + id + ",hpBase:100,affix:[]}",
                        MonsterData.class), pos, new Position(), 1);
        try {
            scene.getEntities().put(objective.getId(), objective);
            objective.setFightProperty(FightProperty.FIGHT_PROP_BASE_HP, 100);
            objective.setFightProperty(FightProperty.FIGHT_PROP_MAX_HP, 100);
            objective.setFightProperty(FightProperty.FIGHT_PROP_CUR_HP, 100);
            objective.getInstancedAbilities().add(new Ability(data, objective, player));
            boss.setFightProperty(FightProperty.FIGHT_PROP_BASE_HP, 122430950f);
            boss.setFightProperty(FightProperty.FIGHT_PROP_MAX_HP, 122430950f);
            boss.setFightProperty(FightProperty.FIGHT_PROP_CUR_HP, 60793784f);
            var change = AbilityMetaModifierChange.newBuilder().setAction(ModifierAction.ModifierAction_ADDED)
                    .setApplyEntityId(objective.getId()).setModifierLocalId(slot);
            change.getParentAbilityNameBuilder().setStr(name);
            new AbilityManager(player).processAbilityInvoke(AbilityInvokeEntry.newBuilder()
                    .setEntityId(boss.getId())
                    .setHead(AbilityInvokeEntryHead.newBuilder().setInstancedAbilityId(1)
                            .setInstancedModifierId(18).setModifierConfigLocalId(slot).setTargetId(objective.getId()))
                    .setArgumentType(AbilityInvokeArgument.AbilityInvokeArgument_ABILITY_META_MODIFIER_CHANGE)
                    .setAbilityData(change.build().toByteString()).build());
            assertEquals(100 * (1 + ratio), objective.getFightProperty(FightProperty.FIGHT_PROP_MAX_HP), .001);
            assertEquals(122430950f, boss.getFightProperty(FightProperty.FIGHT_PROP_MAX_HP));
            assertEquals(60793784f, boss.getFightProperty(FightProperty.FIGHT_PROP_CUR_HP));
            assertFalse(boss.isLimbo());
            assertEquals(0f, AbilityMaxHpRatioHelper.totalRatio(boss));
        } finally {
            AbilityMaxHpRatioHelper.clear(objective);
            AbilityMaxHpRatioHelper.clear(boss);
            GameData.getAbilityDataMap().compute(name, (k, v) -> saved);
            if (gadget) GameData.getGadgetDataMap().compute(id, (k, v) -> savedGadget);
        }
    }

    @Test
    void spaceRequiresTheGateAndAwardsTheLastShieldOnlyOnceOnSuccess() throws Exception {
        int[] ids = {73193006, 73193031, 73193032, 73193009, 73193010, 73193007, 73193019, 42917026, 42917029, 42917030};
        var saved = new java.util.HashMap<Integer, GadgetData>();
        try {
            for (int id : ids) saved.put(id, GameData.getGadgetDataMap().put(id,
                    JsonUtils.decode("{id:" + id + ",type:Gadget}", GadgetData.class)));
            player.getTeamManager().setEntity(new emu.grasscutter.game.entity.EntityTeam(player));
            scene.getPlayers().add(player);
            for (boolean cleared : new boolean[]{false, true}) {
                var stage = new WanderingTideSpace();
                boss.getGlobalAbilityValues().put(WanderingTideSpace.STATE, 2f);
                boss.getGlobalAbilityValues().put(WanderingTideSpace.SHIELDS, 1f);
                boss.setFightProperty(FightProperty.FIGHT_PROP_MAX_HP, 1000);
                boss.setFightProperty(FightProperty.FIGHT_PROP_CUR_HP, 500);
                player.getPosition().set(1793,.5f,-12528);
                stage.tick(scene, boss, 4, 0, cleared);
                assertTrue(WanderingTide.inSpace(scene));
                var block = AbilityControlBlock.newBuilder();
                WanderingTide.appendAbilities(scene, block, false);
                assertEquals(5, block.getAbilityEmbryoListCount());
                for (int i=0; i<5; i++) assertEquals(1, count(ids[i]));
                var surface = gadget(73193010).getPosition().getY() + .5f;
                assertEquals(207.078f, surface, .001f);
                assertTrue(gadget(73193009).getPosition().getY() < surface - 32);
                var camera = gadget(73193006);
                assertEquals(85f, camera.getRotation().getX());
                assertEquals(-12323.175f, camera.getPosition().getZ(), .01f);
                player.getPosition().set(1789.913f,207.26f,-12321.749f);
                stage.tick(scene, boss, 4, 1700, cleared);
                assertEquals(207.26f, player.getPosition().getY());
                assertTrue(WanderingTideSpace.onField(player.getPosition()));
                player.getPosition().set(1799, surface,-12318);
                var emitter = gadget(73193031);
                if (cleared) emitter.getGlobalAbilityValues().put("GV_MetatronBullet", 4f);
                stage.tick(scene, boss, 4, 2600, cleared);
                assertEquals(1799f, player.getPosition().getX());
                assertEquals(-12318f, player.getPosition().getZ());
                assertEquals(cleared ? 0 : 4, count(73193007));
                assertEquals(cleared ? 0 : 1, count(42917026));
                player.getPosition().setY(-.6f);
                stage.tick(scene, boss, 4, 4600, cleared);
                assertEquals(207.26f, player.getPosition().getY());
                assertEquals(cleared ? 0 : 1, count(42917030));
                stage.tick(scene, boss, 4, 8600, cleared);
                assertEquals(cleared ? 0 : 2, count(42917029));
                stage.tick(scene, boss, 4, 14600, cleared);
                assertEquals(cleared ? 0 : 3, count(42917029));
                stage.tick(scene, boss, 4, 19999, cleared);
                assertNull(gadget(73193019));
                stage.tick(scene, boss, 4, 20000, cleared);
                var gate = gadget(73193019);
                assertNotNull(gate);
                double angle = Math.toRadians(camera.getRotation().getX());
                assertEquals(gate.getPosition().getZ(), camera.getPosition().getZ() + 18 / Math.tan(angle), .01);
                assertEquals(surface, gate.getPosition().getY(), .01f);
                assertEquals(18, camera.getPosition().getY()-gate.getPosition().getY(), .01f);
                assertEquals(0, count(73193007) + count(73193031) + count(73193032)
                        + count(42917026) + count(42917029) + count(42917030));
                stage.tick(scene, boss, 4, 23000, cleared);
                assertTrue(boss.isTideSpace());
                player.getPosition().set(gate.getPosition());
                player.getRotation().set(85, 177, 0);
                boss.getPosition().set(1793.26f, -.6f, -12500);
                player.sent.clear();
                stage.tick(scene, boss, 4, 24000, cleared);
                assertFalse(boss.isTideSpace());
                var packets = player.sent.stream().map(BasePacket::getOpcode).toList();
                int endLook = packets.indexOf(PacketOpcodes.EndCameraSceneLookNotify);
                assertTrue(endLook > 0 && endLook < packets.indexOf(PacketOpcodes.AbilityChangeNotify));
                assertEquals(PacketOpcodes.SceneEntityDisappearNotify, packets.get(endLook - 1));
                assertEquals(0f, player.getRotation().getX());
                assertEquals(0f, player.getRotation().getY());
                assertEquals(-12528.18f, player.getPosition().getZ(), .01f);
                for (int id : ids) assertNull(gadget(id));
                assertEquals(500, boss.getFightProperty(FightProperty.FIGHT_PROP_CUR_HP));
                player.sent.clear();
                stage.tick(scene, boss, 4, 27000, cleared);
                stage.tick(scene, boss, 4, 30000, cleared);
                var updates = player.sent.stream().map(BasePacket::getOpcode).toList();
                int end = updates.indexOf(PacketOpcodes.ServerGlobalValueChangeNotify);
                int hp = updates.indexOf(PacketOpcodes.EntityFightPropUpdateNotify);
                assertTrue(end >= 0 && hp > end, "refresh the bar after releasing the last shield");
                assertEquals(hp, updates.lastIndexOf(PacketOpcodes.EntityFightPropUpdateNotify));
                var bar = EntityFightPropUpdateNotify.parseFrom(player.sent.get(hp).getData());
                assertEquals(boss.getId(), bar.getEntityId());
                assertEquals(1000f, bar.getFightPropMapOrThrow(FightProperty.FIGHT_PROP_MAX_HP.getId()));
                assertEquals(cleared ? 100f : 500f,
                        bar.getFightPropMapOrThrow(FightProperty.FIGHT_PROP_CUR_HP.getId()));
                assertEquals(1f, boss.getGlobalAbilityValues().get(WanderingTideSpace.END));
                assertEquals(cleared ? 100 : 500, boss.getFightProperty(FightProperty.FIGHT_PROP_CUR_HP));
                assertEquals(0, ((TestWorld.TestScene) scene).kills);
            }
        } finally {
            saved.forEach((id, old) -> GameData.getGadgetDataMap().compute(id.intValue(), (k,v) -> old));
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2})
    void stunUsesTheReportedLastShieldBreakAfterMissingTimeOrbs(int shieldsAtGate) throws Exception {
        var saved = new java.util.HashMap<Integer, GadgetData>();
        try {
            for (int id : new int[]{73193010, 73193019})
                saved.put(id, GameData.getGadgetDataMap().put(id,
                        JsonUtils.decode("{id:" + id + ",type:Gadget}", GadgetData.class)));
            player.getTeamManager().setEntity(new emu.grasscutter.game.entity.EntityTeam(player));
            scene.getPlayers().add(player);
            var stage = new WanderingTideSpace();
            var manager = new AbilityManager(player);
            var hp = FightProperty.FIGHT_PROP_CUR_HP;
            var max = FightProperty.FIGHT_PROP_MAX_HP;
            boss.setFightProperty(max, 122430950f);
            boss.setFightProperty(hp, 56837456f);
            boss.getGlobalAbilityValues().put(WanderingTideSpace.STATE, 2f);
            report(manager, boss.getId(), WanderingTideSpace.SHIELDS, shieldsAtGate);
            stage.tick(scene, boss, 4, 0, false);
            stage.tick(scene, boss, 4, 20000, false);
            player.getPosition().set(gadget(73193019).getPosition());
            stage.tick(scene, boss, 4, 22000, false);
            stage.tick(scene, boss, 4, 25000, false);
            assertEquals(56837456f, boss.getFightProperty(hp));
            assertEquals(1f, boss.getGlobalAbilityValues().get(WanderingTideSpace.END));
            player.sent.clear();
            // The 7.3 client reports zero just after Stage02_End, before the first attack.
            report(manager, boss.getId(), WanderingTideSpace.SHIELDS, 0f);
            stage.tick(scene, boss, 4, 25200, false);
            float expected = shieldsAtGate == 1 ? 56837456f - .4f * 122430950f : 56837456f;
            assertEquals(expected, boss.getFightProperty(hp));
            if (shieldsAtGate == 1) {
                var packet = player.sent.stream()
                        .filter(p -> p.getOpcode() == PacketOpcodes.EntityFightPropUpdateNotify)
                        .findFirst().orElseThrow();
                var bar = EntityFightPropUpdateNotify.parseFrom(packet.getData());
                assertEquals(boss.getId(), bar.getEntityId());
                assertEquals(expected, bar.getFightPropMapOrThrow(hp.getId()));
                assertEquals(122430950f, bar.getFightPropMapOrThrow(max.getId()));
            }
            boss.damage(1000f, avatar.getId(), ElementType.None);
            report(manager, boss.getId(), WanderingTideSpace.SHIELDS, 0f);
            stage.tick(scene, boss, 4, 25400, false);
            assertEquals(expected - 1000f, boss.getFightProperty(hp));
        } finally {
            saved.forEach((id, old) -> GameData.getGadgetDataMap().compute(id.intValue(), (k,v) -> old));
        }
    }

    @Test
    void spaceExitReleasesTheTenPercentFloorOnlyAfterTheReturn() {
        var saved = new java.util.HashMap<Integer, GadgetData>();
        try {
            for (int id : new int[]{73193010,73193019}) saved.put(id, GameData.getGadgetDataMap().put(id,
                    JsonUtils.decode("{id:" + id + ",type:Gadget}", GadgetData.class)));
            player.getTeamManager().setEntity(new emu.grasscutter.game.entity.EntityTeam(player));
            scene.getPlayers().add(player);
            var stage = new WanderingTideSpace();
            boss.getGlobalAbilityValues().put(WanderingTideSpace.STATE, 2f);
            boss.getGlobalAbilityValues().put(WanderingTideSpace.SHIELDS, 1f);
            boss.setFightProperty(FightProperty.FIGHT_PROP_MAX_HP, 9794474f);
            boss.setFightProperty(FightProperty.FIGHT_PROP_CUR_HP, 4844854.5f);
            var data = new emu.grasscutter.data.binout.AbilityData();
            data.abilityName = "Monster_Metatron_S01_StageControl";
            var ability = new emu.grasscutter.game.ability.Ability(data, boss, player);
            boss.trackLimboModifier(ability, "UNIQUE_Monster_Metatron_S01_Stage2_Eonothem", .1f);
            var lock = new emu.grasscutter.data.binout.AbilityModifier();
            lock.state = emu.grasscutter.data.binout.AbilityModifier.State.LockHP;
            boss.onAddAbilityModifier(lock);
            boss.setModifierInvincible(true);
            stage.tick(scene,boss,4,0,true);
            stage.tick(scene,boss,4,20000,true);
            player.getPosition().set(gadget(73193019).getPosition());
            stage.tick(scene,boss,4,22000,true);
            stage.tick(scene,boss,4,24999,true);
            assertTrue(boss.isLimbo() && boss.isLockHP() && boss.isModifierInvincible());
            stage.tick(scene,boss,4,25000,true);
            assertEquals(927064.75f, boss.getFightProperty(FightProperty.FIGHT_PROP_CUR_HP));
            boss.trackLimboModifier(ability, "UNIQUE_Monster_Metatron_S01_Stage2_Eonothem", .1f);
            stage.tick(scene,boss,4,25200,true);
            assertFalse(boss.isLimbo() || boss.isLockHP() || boss.isModifierInvincible());
            boss.damage(100, avatar.getId(), ElementType.None);
            assertEquals(926964.75f, boss.getFightProperty(FightProperty.FIGHT_PROP_CUR_HP));
            assertTrue(boss.isAlive());
            boss.damage(1000000, avatar.getId(), ElementType.None);
            assertEquals(1, ((TestWorld.TestScene) scene).kills);
        } finally {
            saved.forEach((id, old) -> GameData.getGadgetDataMap().compute(id.intValue(), (k,v) -> old));
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2})
    void spaceContactCostsTwoPercentAndLasersAllowDodging(int mode) {
        var saved = new java.util.HashMap<Integer, GadgetData>();
        try {
            for (int id : new int[]{73193010,73193007,42917026,42917029,42917030}) saved.put(id,
                    GameData.getGadgetDataMap().put(id, JsonUtils.decode("{id:" + id + ",type:Gadget}", GadgetData.class)));
            player.getTeamManager().setEntity(new emu.grasscutter.game.entity.EntityTeam(player));
            scene.getPlayers().add(player);
            var stage = new WanderingTideSpace();
            boss.getGlobalAbilityValues().put(WanderingTideSpace.STATE, 2f);
            avatar.setFightProperty(FightProperty.FIGHT_PROP_CUR_HP, 1000f);
            avatar.setFightProperty(FightProperty.FIGHT_PROP_MAX_HP, 1000f);
            player.getPosition().set(1798.25f,207.078f,-12321.6f);
            int now = scene.getSceneTime();
            stage.tick(scene,boss,4,now-2500,true);
            // Start the encounter clock 2.5s before the first wall volley.
            stage.tick(scene,boss,4,now,true);
            assertEquals(1, count(42917026));
            if (mode == 0) {
                var wall = gadget(73193007);
                projectile(42917025, wall.getId(), 536879003, 1797.75f,-12321.6f,90);
                stage.tick(scene,boss,4,now+200,true);
                assertNull(scene.getEntityById(536879003));
                assertEquals(980f, avatar.getFightProperty(FightProperty.FIGHT_PROP_CUR_HP));
            }
            player.getPosition().set(1794.25f,207.078f,-12321.6f);
            stage.tick(scene,boss,4,now+1999,true);
            assertEquals(mode == 0 ? 980f : 1000f, avatar.getFightProperty(FightProperty.FIGHT_PROP_CUR_HP));
            if (mode == 1) player.getPosition().set(gadget(42917026).getPosition());
            stage.tick(scene,boss,4,now+2000,true);
            stage.tick(scene,boss,4,now+2200,true);
            assertEquals(mode == 2 ? 1000f : 980f, avatar.getFightProperty(FightProperty.FIGHT_PROP_CUR_HP));
            assertEquals(1, count(42917030));
            player.getPosition().set(1794.25f,207.078f,-12321.6f);
            stage.tick(scene,boss,4,now+6000,true);
            assertEquals(2, count(42917029));
            if (mode != 2) player.getPosition().addX(3).addZ(3);
            stage.tick(scene,boss,4,now+7999,true);
            assertEquals(mode == 2 ? 1000f : 980f, avatar.getFightProperty(FightProperty.FIGHT_PROP_CUR_HP));
            stage.tick(scene,boss,4,now+8000,true);
            assertEquals(980f, avatar.getFightProperty(FightProperty.FIGHT_PROP_CUR_HP));
            stage.reset(scene);
            assertEquals(0, count(42917026) + count(42917029) + count(42917030));
        } finally {
            saved.forEach((id, old) -> GameData.getGadgetDataMap().compute(id.intValue(), (k,v) -> old));
        }
    }

    @Test
    void spaceLaserCubeCanBeShotDownBeforeItsExpiry() {
        var saved = new java.util.HashMap<Integer, GadgetData>();
        try {
            for (int id : new int[]{73193010,42917026}) saved.put(id, GameData.getGadgetDataMap().put(id,
                    JsonUtils.decode("{id:" + id + ",type:Gadget}", GadgetData.class)));
            var stage = new WanderingTideSpace();
            boss.getGlobalAbilityValues().put(WanderingTideSpace.STATE, 2f);
            int now = scene.getSceneTime();
            stage.tick(scene,boss,4,now-2500,true);
            stage.tick(scene,boss,4,now,true);
            var laser = gadget(42917026);
            var aim = new EntityClientGadget(scene, player, EvtCreateGadgetNotify.newBuilder()
                    .setEntityId(536879001).setConfigId(73193036).build());
            scene.getEntities().put(aim.getId(), aim);
            for (int i=1; i<=5; i++) {
                var pos = laser.getPosition();
                var shot = projectile(73193011, aim.getId(), 536879001+i, pos.getX()-5, pos.getZ(), 90);
                WanderingTideProjectile.resolve(scene, scene.getSceneTime()+200);
                assertFalse(scene.getEntities().containsKey(shot.getId()));
                assertEquals(500f - 100f*i, laser.getFightProperty(FightProperty.FIGHT_PROP_CUR_HP));
                assertEquals(i<5, scene.getEntities().containsKey(laser.getId()));
            }
            assertTrue(boss.isTideSpace());
            assertEquals(0, ((TestWorld.TestScene) scene).kills);
            stage.reset(scene);
        } finally {
            saved.forEach((id, old) -> GameData.getGadgetDataMap().compute(id.intValue(), (k,v) -> old));
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2, 3})
    void spaceShotsHitOnlyTheFirstCrossingCube(int mode) {
        int wallId = 73193007;
        var old = GameData.getGadgetDataMap().put(wallId,
                JsonUtils.decode("{id:73193007,type:Gadget}", GadgetData.class));
        try {
            boss.setTideSpace(true);
            var wall = new EntityGadget(scene, wallId, new Position(1804,207.078f,-12321));
            wall.setOwner(boss);
            scene.getEntities().put(wall.getId(), wall);
            var aim = new EntityClientGadget(scene, player, EvtCreateGadgetNotify.newBuilder()
                    .setEntityId(536879001).setConfigId(73193036).build());
            scene.getEntities().put(aim.getId(), aim);
            var shot = projectile(73193011, aim.getId(), 536879002, 1790, mode == 1 ? -12319 : -12321, 90);
            var cube = projectile(42917025, wall.getId(), 536879003, 1795, -12321, -90);
            var far = projectile(42917025, wall.getId(), 536879004, 1797, -12321, -90);
            assertEquals(10f, cube.getFightProperty(FightProperty.FIGHT_PROP_CUR_HP));
            if (mode == 2) {
                var hit = emu.grasscutter.net.proto.AttackResultOuterClass.AttackResult.newBuilder()
                        .setAttackerId(shot.getId()).setDefenseId(cube.getId()).setDamage(100).build();
                scene.handleAttack(hit);
                assertNull(scene.getEntityById(cube.getId()));
                scene.handleAttack(hit);
            }
            if (mode == 3) scene.onPlayerDestroyGadget(shot.getId());
            WanderingTideProjectile.resolve(scene, scene.getSceneTime() + 200);
            assertSame(far, scene.getEntityById(far.getId()));
            assertEquals(mode == 1 || mode == 3, scene.getEntityById(cube.getId()) == cube);
            assertEquals(mode == 1, scene.getEntityById(shot.getId()) == shot);
            assertTrue(boss.isTideSpace());
            assertFalse(boss.getGlobalAbilityValues().containsKey(WanderingTideSpace.END));
            assertEquals(0, ((TestWorld.TestScene) scene).kills);
            boss.setTideSpace(false);
            assertFalse(projectile(73193011, aim.getId(), 536879005,1790,-12321,90)
                    instanceof WanderingTideProjectile);
        } finally {
            GameData.getGadgetDataMap().compute(wallId, (k,v) -> old);
        }
    }

    private EntityClientGadget projectile(int id, int owner, int entity, float x, float z, float yaw) {
        var p = WanderingTideProjectile.create(scene, player, EvtCreateGadgetNotify.newBuilder()
                .setConfigId(id).setEntityId(entity).setOwnerEntityId(owner)
                .setCampId(id == 73193011 ? 1001 : 4001)
                .setInitPos(new Position(x,207.078f,z).toProto())
                .setInitEulerAngles(new Position(0,yaw,0).toProto()).build());
        scene.onPlayerCreateGadget(p);
        return p;
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3, 4})
    void divineLawsHitsOnlyTheActiveCharacterOnceAtImpact(int island) {
        var saved = new java.util.HashMap<Integer, GadgetData>();
        try {
            for (int id : new int[]{42917014, 42917018, 42917019, 73193006, 73193031, 73193032, 73193010})
                saved.put(id, GameData.getGadgetDataMap().put(id,
                        JsonUtils.decode("{id:" + id + ",type:Gadget}", GadgetData.class)));
            var fight = new WanderingTide();
            var team = player.getTeamManager();
            team.setEntity(new emu.grasscutter.game.entity.EntityTeam(player));
            scene.getPlayers().add(player);
            var reserve = new EntityAvatar(scene, new Avatar() {
                @Override public TestPlayers.TestPlayer getPlayer() { return player; }
            });
            team.getActiveTeam().add(reserve);
            avatar.setFightProperty(FightProperty.FIGHT_PROP_MAX_HP, 100);
            avatar.setFightProperty(FightProperty.FIGHT_PROP_CUR_HP, 100);
            reserve.setFightProperty(FightProperty.FIGHT_PROP_CUR_HP, 100);
            reserve.setFightProperty(FightProperty.FIGHT_PROP_MAX_HP, 100);
            boss.getPosition().set(switch (island) {
                case 1 -> new Position(-701,-.5f,-12507);
                case 2 -> new Position(1796,-.5f,-10021);
                case 3 -> new Position(-721,-.5f,-10002);
                default -> new Position(1794,-.5f,-12521);
            });
            player.getPosition().set(boss.getPosition());
            var values = boss.getGlobalAbilityValues();
            String key = "_MONSTER_METATRON_S01_LAWS_"
                    + java.util.List.of("LIFE","DEATH","EON","EONOTHEM").get(island-1) + "_STATE_";
            values.put(key, 2f);
            fight.tick(scene, 0);
            if (island == 2) {
                var beacon = gadget(42917018);
                beacon.setFightProperty(FightProperty.FIGHT_PROP_MAX_HP, 40000);
                beacon.setFightProperty(FightProperty.FIGHT_PROP_CUR_HP, 1);
                // The logged client sent both changes before the next tick.
                values.put(key, 0f);
            }
            values.put(WanderingTide.EFFECT, 1f);
            fight.tick(scene, 1000);
            fight.tick(scene, 7000);
            assertTrue(avatar.isAlive());
            avatar.setLockHP(true);
            values.put(key, 0f);
            values.put(WanderingTide.EFFECT, 0f);
            fight.tick(scene, 9000);
            assertFalse(avatar.isAlive());
            assertEquals(0, avatar.getFightProperty(FightProperty.FIGHT_PROP_CUR_HP));
            team.getActiveTeam().remove(avatar);
            scene.getEntities().put(reserve.getId(), reserve);
            values.put(key, 2f);
            values.put(WanderingTide.EFFECT, 1f);
            fight.tick(scene, 9200);
            values.put(WanderingTide.EFFECT, 0f);
            fight.tick(scene, 9400);
            assertEquals(100, reserve.getFightProperty(FightProperty.FIGHT_PROP_CUR_HP));
            assertEquals(1, ((TestWorld.TestScene) scene).kills);
        } finally {
            saved.forEach((id, old) -> GameData.getGadgetDataMap().compute(id.intValue(), (k,v) -> old));
        }
    }

    @Test
    void defendBeaconIgnoresFriendlyHitsAndCannotExecuteWhileIntact() {
        var old = GameData.getGadgetDataMap().put(42917018,
                JsonUtils.decode("{id:42917018,type:Gadget}", GadgetData.class));
        var oldAdd = GameData.getMonsterDataMap().put(29170401,
                JsonUtils.decode("{id:29170401,hpBase:100,affix:[]}", MonsterData.class));
        try {
            var fight = new WanderingTide();
            player.getTeamManager().setEntity(new emu.grasscutter.game.entity.EntityTeam(player));
            scene.getPlayers().add(player);
            boss.getPosition().set(1796,-.5f,-10021);
            player.getPosition().set(boss.getPosition());
            avatar.setFightProperty(FightProperty.FIGHT_PROP_MAX_HP, 100);
            avatar.setFightProperty(FightProperty.FIGHT_PROP_CUR_HP, 100);
            var values = boss.getGlobalAbilityValues();
            values.put("_MONSTER_METATRON_S01_LAWS_DEATH_STATE_", 2f);
            fight.tick(scene, 0);
            var beacon = gadget(42917018);
            beacon.setFightProperty(FightProperty.FIGHT_PROP_MAX_HP, 40000);
            beacon.setFightProperty(FightProperty.FIGHT_PROP_CUR_HP, 40000);
            beacon.damage(250000, avatar.getId(), ElementType.Wind);
            assertEquals(40000, beacon.getFightProperty(FightProperty.FIGHT_PROP_CUR_HP));
            for (var e : scene.getEntities().values())
                if (e instanceof EntityMonster m && m.getEntityTypeId() == 29170401)
                    beacon.damage(28547, m.getId(), ElementType.None);
            assertEquals(30400, beacon.getFightProperty(FightProperty.FIGHT_PROP_CUR_HP));
            values.put(WanderingTide.EFFECT, 1f);
            fight.tick(scene, 5000);
            assertEquals(10f, beacon.getGlobalAbilityValues().get(WanderingTideObjectives.CHARGE));
            values.put(WanderingTide.EFFECT, 0f);
            fight.tick(scene, 13000);
            assertTrue(avatar.isAlive());
            fight.tick(scene, 50000);
            assertEquals(100f, beacon.getGlobalAbilityValues().get(WanderingTideObjectives.CHARGE));
            assertEquals(0, count(29170401));
        } finally {
            GameData.getGadgetDataMap().compute(42917018, (k,v) -> old);
            GameData.getMonsterDataMap().compute(29170401, (k,v) -> oldAdd);
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void lifeRetiresTheOneHpFlowerAndRetriesOnlyWhileTheCastRemains(boolean revived) throws Exception {
        var saved = new java.util.HashMap<Integer, GadgetData>();
        var actors = new java.util.HashMap<Integer, MonsterData>();
        try {
            saved.put(42917014, GameData.getGadgetDataMap().put(42917014,
                    JsonUtils.decode("{id:42917014,type:Gadget}", GadgetData.class)));
            for (int id : new int[]{29170201,29170301}) actors.put(id, GameData.getMonsterDataMap().put(id,
                    JsonUtils.decode("{id:" + id + ",hpBase:100,affix:[]}", MonsterData.class)));
            var fight = new WanderingTide();
            boss.getPosition().set(-701,-.5f,-12507);
            boss.getGlobalAbilityValues().put("_MONSTER_METATRON_S01_LAWS_LIFE_STATE_", 2f);
            player.getTeamManager().setEntity(new emu.grasscutter.game.entity.EntityTeam(player));
            player.getPosition().set(boss.getPosition());
            scene.getPlayers().add(player);
            fight.tick(scene, 0);
            var flower = gadget(42917014);
            flower.setFightProperty(FightProperty.FIGHT_PROP_MAX_HP, 8);
            flower.setFightProperty(FightProperty.FIGHT_PROP_CUR_HP, 8);
            flower.damage(999, avatar.getId(), ElementType.Wind);
            fight.tick(scene, 100);
            assertEquals(1, flower.getFightProperty(FightProperty.FIGHT_PROP_CUR_HP));
            var creations = scene.getEntities().values().stream().filter(e ->
                    e instanceof EntityMonster m && m.getOwnerEntityId() == boss.getId()).toList();
            assertEquals(5, creations.size());
            for (var child : creations) {
                child.setFightProperty(FightProperty.FIGHT_PROP_MAX_HP, 100);
                child.setFightProperty(FightProperty.FIGHT_PROP_CUR_HP, 1);
            }
            creations.getLast().setFightProperty(FightProperty.FIGHT_PROP_CUR_HP, 100);
            fight.tick(scene, 200);
            assertTrue(flower.isLimbo());
            if (revived) {
                // Replay the live run: four deaths after revival, then the last
                // actor disappears just as the boss starts her execution.
                fight.tick(scene, 12200);
                assertEquals(100, creations.getFirst().getFightProperty(FightProperty.FIGHT_PROP_CUR_HP));
                int[] times = {25000, 29000, 29000, 35000};
                for (int i = 0; i < 4; i++) {
                    var child = creations.get(i);
                    child.setFightProperty(FightProperty.FIGHT_PROP_CUR_HP, 0);
                    child.checkIfDead();
                    scene.getEntities().remove(child.getId());
                    fight.tick(scene, times[i]);
                }
                var last = creations.getLast();
                scene.getEntities().remove(last.getId());
                fight.tick(scene, 42000);
                assertTrue(flower.isLimbo());
                last.setFightProperty(FightProperty.FIGHT_PROP_CUR_HP, 0);
                last.checkIfDead();
                boss.getGlobalAbilityValues().put(WanderingTide.EFFECT, 1f);
                fight.tick(scene, 43000);
                assertFalse(flower.isLimbo());
                assertEquals(2f, flower.getGlobalAbilityValues().get("_MONSTER_METATRON_S01_FLOWER_STAGE_"));
                boss.getGlobalAbilityValues().put(WanderingTide.EFFECT, 0f);
                fight.tick(scene, 46000);
                assertNull(gadget(42917014));
                assertTrue(avatar.isAlive());
                assertEquals(0, ((TestWorld.TestScene)scene).kills);
                return;
            }
            player.sent.clear();
            creations.getLast().setFightProperty(FightProperty.FIGHT_PROP_CUR_HP, 1);
            fight.tick(scene, 300);
            assertFalse(flower.isLimbo());
            assertEquals(5, count(29170201) + count(29170301));
            fight.tick(scene, 800);
            assertEquals(0, count(29170201) + count(29170301));
            fight.tick(scene, 2799);
            assertSame(flower, gadget(42917014));
            fight.tick(scene, 2800);
            fight.tick(scene, 3100);
            assertNull(gadget(42917014));
            assertEquals(0, ((TestWorld.TestScene) scene).kills);
            var triggers = new java.util.ArrayList<Integer>();
            for (var packet : player.sent) {
                if (packet.getOpcode() != PacketOpcodes.CombatInvocationsNotify) continue;
                for (var entry : CombatInvocationsNotify.parseFrom(packet.getData()).getInvokeListList()) {
                    var trigger = EvtAnimatorParameterInfo.parseFrom(entry.getCombatData());
                    triggers.add(trigger.getEntityId());
                    assertEquals(trigger.getEntityId() == boss.getId() ? -1537694875 : 20298039,
                            trigger.getNameId());
                }
            }
            assertEquals(java.util.List.of(flower.getId(), boss.getId(), boss.getId()), triggers);
        } finally {
            saved.forEach((id, old) -> GameData.getGadgetDataMap().compute(id.intValue(), (k,v) -> old));
            actors.forEach((id, old) -> GameData.getMonsterDataMap().compute(id.intValue(), (k,v) -> old));
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2})
    void onlyTheActualBlossomReturnsThePlayerOnceAfterDeath(int cancel) throws Exception {
        int id = 70210106;
        var old = GameData.getGadgetDataMap().put(id,
                JsonUtils.decode("{id:70210106,type:Gadget}", GadgetData.class));
        try {
            var fight = new WanderingTide();
            scene.getPlayers().add(player);
            player.getPosition().set(1788.0762f, -.6f, -12517.472f);
            boss.getPosition().set(player.getPosition());
            fight.tick(scene, 0);
            scene.getEntities().remove(boss.getId());
            fight.tick(scene, 200);
            assertEquals(-.6f, player.getPosition().getY());
            var blossom = new EntityGadget(scene, id, new Position(22,1292,-15120.94f));
            blossom.setConfigId(1002);
            scene.getEntities().put(blossom.getId(), blossom);
            fight.tick(scene, 400);
            assertEquals(-.6f, player.getPosition().getY());
            blossom.setGroupId(220412001);
            player.sent.clear();
            fight.tick(scene, 600);
            assertEquals(-.6f, player.getPosition().getY());
            assertTrue(player.sent.isEmpty());
            int tick = Math.max(1, emu.grasscutter.config.Configuration.GAME_INFO.tickRateMs);
            for (int i = 0; i < Math.ceilDiv(1800, tick); i++) scene.getScheduler().runTasks();
            assertEquals(1, player.sent.size());
            assertEquals(PacketOpcodes.CutSceneBeginNotify, player.sent.getFirst().getOpcode());
            var begin = emu.grasscutter.net.proto.CutSceneBeginNotifyOuterClass.CutSceneBeginNotify
                    .parseFrom(player.sent.getFirst().getData());
            assertEquals(9999, begin.getCutsceneId());
            assertTrue(begin.getIsWaitOthers());
            assertEquals(-.6f, player.getPosition().getY());
            if (cancel == 1) scene.getEntities().put(boss.getId(), boss);
            if (cancel == 2) player.setScene(new TestWorld.TestScene(player.getWorld(), 3, SceneType.SCENE_WORLD));
            for (int i = 0; i < 2 + Math.ceilDiv(2200, tick); i++) scene.getScheduler().runTasks();
            if (cancel != 0) {
                assertEquals(-.6f, player.getPosition().getY());
                assertEquals(cancel == 1 ? 2 : 1, player.sent.size());
                return;
            }
            assertEquals(java.util.List.of(PacketOpcodes.CutSceneBeginNotify, PacketOpcodes.SceneEntityAppearNotify,
                    PacketOpcodes.CutSceneEndNotify), player.sent.stream().map(BasePacket::getOpcode).toList());
            assertEquals(9999, emu.grasscutter.net.proto.CutSceneEndNotifyOuterClass.CutSceneEndNotify
                    .parseFrom(player.sent.getLast().getData()).getCutsceneId());
            assertEquals(1292.5f, player.getPosition().getY());
            assertEquals(270, player.getRotation().getY());
            assertSame(blossom, scene.getEntities().get(blossom.getId()));
            player.getPosition().set(1788, -.6f, -12517);
            fight.tick(scene, 800);
            for (int i = 0; i < 6 + Math.ceilDiv(5000, tick); i++) scene.getScheduler().runTasks();
            assertEquals(-.6f, player.getPosition().getY());
            assertEquals(3, player.sent.size());
            assertEquals(0, ((TestWorld.TestScene)scene).kills);
        } finally {
            GameData.getGadgetDataMap().compute(id, (k,v) -> old);
        }
    }

    @Test
    void localTimeBoltsAreRemovedOnlyForTheWeeklyHourglass() throws Exception {
        var saved = new java.util.HashMap<Integer, GadgetData>();
        try {
            for (int id : new int[]{42917019,42917020}) saved.put(id, GameData.getGadgetDataMap().put(id,
                    JsonUtils.decode("{id:" + id + ",type:Gadget}", GadgetData.class)));
            var clock = new EntityGadget(scene, 42917019, new Position(-721.5f,-.6f,-10002.3f));
            scene.getEntities().put(clock.getId(), clock);
            var request = EvtCreateGadgetNotify.newBuilder().setConfigId(42917020).setCampId(4001)
                    .setEntityId((int)2687501590L).setOwnerEntityId(clock.getId()).setLocalId(68331);
            var local = new EntityClientGadget(scene, player, request.build());
            assertFalse(WanderingTide.discardLocalTimeMolt(local));
            clock.setOwner(boss);
            player.sent.clear();
            assertTrue(WanderingTide.discardLocalTimeMolt(local));
            assertEquals(1, player.sent.size());
            var packet = player.sent.getFirst();
            assertEquals(PacketOpcodes.SceneEntityDisappearNotify, packet.getOpcode());
            var data = emu.grasscutter.net.proto.SceneEntityDisappearNotifyOuterClass.SceneEntityDisappearNotify
                    .parseFrom(packet.getData());
            assertEquals(java.util.List.of(local.getId()), data.getEntityListList());
            assertEquals(emu.grasscutter.net.proto.VisionTypeOuterClass.VisionType.VisionType_VISION_REMOVE,
                    data.getDisappearType());
            assertFalse(WanderingTide.discardLocalTimeMolt(
                    new EntityClientGadget(scene, player, request.setConfigId(42917025).build())));
            assertSame(clock, gadget(42917019));
        } finally {
            saved.forEach((id, old) -> GameData.getGadgetDataMap().compute(id.intValue(), (k,v) -> old));
        }
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"false,false", "true,false", "false,true", "true,true"})
    void odetteShadowCanPrimeOnlyItsTargetWithoutAdvancingTheHourglass(boolean replace, boolean swap)
            throws Exception {
        var saved = new java.util.HashMap<Integer, GadgetData>();
        try {
            for (int id : new int[]{42917019, 42917020}) saved.put(id, GameData.getGadgetDataMap().put(id,
                    JsonUtils.decode("{id:" + id + ",type:Gadget}", GadgetData.class)));
            var objectives = new WanderingTideObjectives();
            boss.getGlobalAbilityValues().put("_MONSTER_METATRON_S01_LAWS_EON_STATE_", 2f);
            objectives.tick(scene, boss, 3, 0);
            var clock = gadget(42917019);
            String countKey = "_MONSTER_METATRON_S01_HOURGLASS_TIMEMOLT_COUNT_";
            String frozen = "_MONSTER_METATRON_S01_TIMEMOLT_STATE_";
            clock.getGlobalAbilityValues().put("_MONSTER_METATRON_S01_HOURGLASS_STAGE_", 0f);
            objectives.tick(scene, boss, 3, 200);
            var orb = gadget(42917020);
            // Odette's MoveAsist selects gadgets whose TargetOriginOwner is a monster.
            var packet = new emu.grasscutter.server.packet.send.PacketSceneEntityAppearNotify(orb);
            var spawn = emu.grasscutter.net.proto.SceneEntityAppearNotifyOuterClass.SceneEntityAppearNotify
                    .parseFrom(packet.getData()).getEntityList(0).getGadget();
            assertSame(boss, scene.getEntityById(spawn.getOwnerEntityId()));
            assertNotEquals(clock.getId(), spawn.getOwnerEntityId());
            // TestWorld allocates legacy 24-bit IDs. Scene resolves off-field
            // party members by the live 7.3 avatar prefix.
            scene.getEntities().remove(avatar.getId());
            avatar.setId(134219052);
            scene.getEntities().put(avatar.getId(), avatar);
            var assist = new EntityClientGadget(scene, player, EvtCreateGadgetNotify.newBuilder()
                    .setConfigId(41150002).setEntityId(536871020).setOwnerEntityId(avatar.getId()).build());
            scene.getEntities().put(assist.getId(), assist);
            var shadow = new EntityClientGadget(scene, player, EvtCreateGadgetNotify.newBuilder()
                    .setConfigId(41150001).setEntityId(536871021).setOwnerEntityId(assist.getId()).build());
            scene.getEntities().put(shadow.getId(), shadow);
            var wind = avatar;
            if (swap) {
                var team = player.getTeamManager();
                team.setEntity(new emu.grasscutter.game.entity.EntityTeam(player));
                scene.getPlayers().add(player);
                wind = new EntityAvatar(scene, new Avatar() {
                    @Override public TestPlayers.TestPlayer getPlayer() { return player; }
                });
                team.getActiveTeam().add(wind);
                team.setCurrentCharacterIndex(1);
                scene.getEntities().remove(avatar.getId());
                scene.getEntities().put(wind.getId(), wind);
                assertSame(wind, team.getCurrentAvatarEntity());
                assertSame(avatar, scene.getEntityById(avatar.getId()));
            }
            var hit = emu.grasscutter.net.proto.AttackResultOuterClass.AttackResult.newBuilder()
                    .setDefenseId(orb.getId()).setAttackerId(wind.getId()).setDamage(100000);
            scene.handleAttack(hit.setElementType(ElementType.Wind.getValue()).build());
            assertSame(orb, scene.getEntityById(orb.getId()));
            // Live 7.3 credits the hit to off-field Odette while her shadow is the caster.
            hit.setAttackerId(swap ? avatar.getId() : shadow.getId()).setElementType(ElementType.Ice.getValue());
            hit.getAbilityIdentifierBuilder().setAbilityCasterId(shadow.getId()).setLocalId(98507);
            scene.handleAttack(hit.build());
            scene.handleAttack(hit.build());
            assertEquals(1f, orb.getGlobalAbilityValues().get(frozen));
            // Even a native shield-depletion callback on the owner cannot count a shatter.
            report(new AbilityManager(player), spawn.getOwnerEntityId(), countKey, 1f);
            if (replace) scene.getEntities().remove(orb.getId());
            objectives.tick(scene, boss, 3, 400);
            assertEquals(2, count(42917020));
            assertEquals(0f, clock.getGlobalAbilityValues().getOrDefault(countKey, 0f));
            var primed = scene.getEntities().values().stream()
                    .filter(e -> e instanceof EntityGadget g && g.getGadgetId() == 42917020
                            && g.getGlobalAbilityValues().getOrDefault(frozen, 0f) == 1f)
                    .toList();
            assertEquals(1, primed.size());
            var target = primed.getFirst();
            assertEquals(replace, target != orb);
            assertEquals(boss.getId(), target.toProto().getGadget().getOwnerEntityId());
            hit.clearAbilityIdentifier().setAttackerId(wind.getId()).setDefenseId(target.getId())
                    .setElementType(ElementType.Wind.getValue());
            scene.handleAttack(hit.build());
            scene.handleAttack(hit.build());
            objectives.tick(scene, boss, 3, 600);
            assertNull(scene.getEntityById(target.getId()));
            assertEquals(1, count(42917020));
            assertEquals(1f, clock.getGlobalAbilityValues().get(countKey));
        } finally {
            saved.forEach((id, old) -> GameData.getGadgetDataMap().compute(id.intValue(), (k,v) -> old));
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2, 3})
    void timeExecutionFollowsActualMissesEvenWhenClientTimersRunLate(int missedWave) throws Exception {
        var saved = new java.util.HashMap<Integer, GadgetData>();
        try {
            for (int id : new int[]{42917019, 42917020}) saved.put(id, GameData.getGadgetDataMap().put(id,
                    JsonUtils.decode("{id:" + id + ",type:Gadget}", GadgetData.class)));
            var fight = new WanderingTide();
            var team = new emu.grasscutter.game.entity.EntityTeam(player);
            player.getTeamManager().setEntity(team);
            scene.getPlayers().add(player);
            avatar.setFightProperty(FightProperty.FIGHT_PROP_CUR_HP, 100f);
            boss.getPosition().set(-721, -.5f, -10002);
            player.getPosition().set(boss.getPosition());
            var values = boss.getGlobalAbilityValues();
            String state = "_MONSTER_METATRON_S01_LAWS_EON_STATE_";
            values.put(state, 2f);
            fight.tick(scene, 0);
            var clock = gadget(42917019);
            String stage = "_MONSTER_METATRON_S01_HOURGLASS_STAGE_";
            clock.getGlobalAbilityValues().put(stage, 0f);
            int now = 200;
            fight.tick(scene, now);
            for (int wave = 1; wave <= 3; wave++) {
                assertEquals(wave + 1, count(42917020));
                // A late report for wave one arrived during wave two in the live run.
                if (wave == 2) {
                    team.getGlobalAbilityValues().put(WanderingTideObjectives.MISSED_WAVES, 1f);
                    clock.getGlobalAbilityValues().put(stage, 1f);
                    fight.tick(scene, now + 100);
                }
                int required = wave + 1 - (wave == missedWave ? 1 : 0);
                for (int i = 0; i < required; i++) {
                    var orb = gadget(42917020);
                    orb.damage(0, avatar.getId(), ElementType.Ice);
                    orb.damage(0, avatar.getId(), ElementType.Wind);
                }
                now += wave == missedWave ? 22000 : 7000;
                if (wave == 3) player.sent.clear();
                fight.tick(scene, now);
            }
            boolean brokeCast = player.sent.stream().anyMatch(p -> p.getOpcode() == PacketOpcodes.CombatInvocationsNotify);
            assertEquals(missedWave == 0, brokeCast);
            if (missedWave == 0) {
                assertEquals(0, count(42917019));
                assertEquals(0f, team.getGlobalAbilityValues().get(WanderingTideObjectives.MISSED_WAVES));
                fight.tick(scene, now + 100);
                assertEquals(0, count(42917019) + count(42917020));
            }
            team.getGlobalAbilityValues().put(WanderingTideObjectives.MISSED_WAVES, 3f);
            values.put(WanderingTide.EFFECT, 1f);
            values.put(state, 0f);
            fight.tick(scene, now + 200);
            values.put(WanderingTide.EFFECT, 0f);
            fight.tick(scene, now + 2000);
            assertEquals(missedWave == 0, avatar.isAlive());
            assertEquals(missedWave == 0 ? 0 : 1, ((TestWorld.TestScene) scene).kills);
        } finally {
            saved.forEach((id, old) -> GameData.getGadgetDataMap().compute(id.intValue(), (k,v) -> old));
        }
    }

    @Test
    void timeRequiresTwoOrderedHitsPerOrbEvenWithNativeProgressReports() throws Exception {
        var saved = new java.util.HashMap<Integer, GadgetData>();
        try {
            for (int id : new int[]{42917019,42917020}) saved.put(id, GameData.getGadgetDataMap().put(id,
                    JsonUtils.decode("{id:" + id + ",type:Gadget}", GadgetData.class)));
            var objectives = new WanderingTideObjectives();
            boss.getGlobalAbilityValues().put("_MONSTER_METATRON_S01_LAWS_EON_STATE_", 2f);
            objectives.tick(scene,boss,3,0);
            var clock = gadget(42917019);
            String stage = "_MONSTER_METATRON_S01_HOURGLASS_STAGE_";
            String countKey = "_MONSTER_METATRON_S01_HOURGLASS_TIMEMOLT_COUNT_";
            clock.getGlobalAbilityValues().put(stage, 0f);
            objectives.tick(scene,boss,3,200);
            var first = gadget(42917020);
            assertEquals(boss.getId(), first.toProto().getGadget().getOwnerEntityId());
            float hp = first.getFightProperty(FightProperty.FIGHT_PROP_CUR_HP);
            for (var type : ElementType.values()) {
                if (type != ElementType.Ice) first.damage(Float.MAX_VALUE, avatar.getId(), type);
            }
            assertEquals(hp, first.getFightProperty(FightProperty.FIGHT_PROP_CUR_HP));
            clock.getGlobalAbilityValues().put(countKey, 6f);
            clock.getGlobalAbilityValues().put(stage, 6f);
            objectives.tick(scene,boss,3,400);
            assertEquals(0f, clock.getGlobalAbilityValues().get(stage));
            assertEquals(0f, clock.getGlobalAbilityValues().get(countKey));
            assertEquals(2, count(42917020));
            var hit = emu.grasscutter.net.proto.AttackResultOuterClass.AttackResult.newBuilder()
                    .setAttackerId(avatar.getId()).setDefenseId(first.getId()).setDamage(0);
            scene.handleAttack(hit.setElementType(ElementType.Ice.getValue()).build());
            first.damage(1_000_000, avatar.getId(), ElementType.Fire);
            first.damage(1_000_000, avatar.getId(), ElementType.Ice);
            assertEquals(hp, first.getFightProperty(FightProperty.FIGHT_PROP_CUR_HP));
            player.sent.clear();
            scene.handleAttack(hit.setElementType(ElementType.Wind.getValue()).build());
            assertFalse(first.isAlive());
            var packets = player.sent.stream().map(BasePacket::getOpcode).toList();
            int death = packets.indexOf(PacketOpcodes.LifeStateChangeNotify);
            assertTrue(death > 0);
            assertEquals(PacketOpcodes.EntityFightPropUpdateNotify, packets.get(death - 1));
            assertEquals(PacketOpcodes.SceneEntityDisappearNotify, packets.get(death + 1));
            var removed = emu.grasscutter.net.proto.SceneEntityDisappearNotifyOuterClass.SceneEntityDisappearNotify
                    .parseFrom(player.sent.get(death + 1).getData());
            assertEquals(java.util.List.of(first.getId()), removed.getEntityListList());
            assertEquals(emu.grasscutter.net.proto.VisionTypeOuterClass.VisionType.VisionType_VISION_REMOVE,
                    removed.getDisappearType());
            assertEquals(0, ((TestWorld.TestScene)scene).kills);
            first.damage(9000, avatar.getId(), ElementType.Wind);
            assertEquals(packets.size(), player.sent.size());
            assertEquals(1, count(42917020));
            var second = gadget(42917020);
            second.damage(9000, avatar.getId(), ElementType.Wind);
            objectives.tick(scene,boss,3,600);
            assertEquals(1f, clock.getGlobalAbilityValues().get(countKey));
            assertSame(second, gadget(42917020));
            scene.getEntities().remove(second.getId());
            objectives.tick(scene,boss,3,800);
            assertEquals(1, count(42917020));
            assertNotSame(second, gadget(42917020));
            objectives.tick(scene,boss,3,13200);
            assertEquals(1f, clock.getGlobalAbilityValues().get(stage));
            assertTrue(objectives.unfinished(3));
            objectives.tick(scene,boss,3,14200);
            assertEquals(3, count(42917020));
        } finally {
            saved.forEach((id, old) -> GameData.getGadgetDataMap().compute(id.intValue(), (k,v) -> old));
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void realmObjectivesAndWavesFollowCombatAndCleanUpWithoutBossCredit(boolean staleTimeout) throws Exception {
        int[] gadgets = {42917014, 42917018, 42917019, 42917020, 73193006, 73193031, 73193032, 73193019, 73193010};
        int[] actors = {29170201, 29170301, 29170401};
        var savedGadgets = new java.util.HashMap<Integer, GadgetData>();
        var savedActors = new java.util.HashMap<Integer, MonsterData>();
        try {
            for (int id : gadgets) savedGadgets.put(id, GameData.getGadgetDataMap().put(id,
                    JsonUtils.decode("{id:" + id + ",type:Gadget}", GadgetData.class)));
            for (int id : actors) savedActors.put(id, GameData.getMonsterDataMap().put(id,
                    JsonUtils.decode("{id:" + id + ",hpBase:100,affix:[]}", MonsterData.class)));
            var fight = new WanderingTide();
            var values = boss.getGlobalAbilityValues();
            boss.getPosition().set(-701,-.5f,-12480);
            values.put("_MONSTER_METATRON_S01_LAWS_LIFE_STATE_", 1f);
            fight.tick(scene, 0);
            assertNull(gadget(42917014));
            values.put("_MONSTER_METATRON_S01_LAWS_LIFE_STATE_", 2f);
            fight.tick(scene, 200);
            var flower = gadget(42917014);
            assertSame(boss, flower.getOwner());
            assertTrue(flower.isLimbo());
            assertEquals(0, count(29170201));
            flower.setFightProperty(FightProperty.FIGHT_PROP_MAX_HP, 8f);
            flower.setFightProperty(FightProperty.FIGHT_PROP_CUR_HP, 1f);
            fight.tick(scene, 400);
            fight.tick(scene, 600);
            assertEquals(1, count(42917014));
            assertEquals(2, count(29170201));
            assertEquals(3, count(29170301));
            assertEquals(1f, flower.getGlobalAbilityValues().get("_MONSTER_METATRON_S01_FLOWER_STAGE_"));
            var creations = scene.getEntities().values().stream().filter(e ->
                    e instanceof EntityMonster m && m.getOwnerEntityId() == boss.getId()).toList();
            for (var creation : creations) {
                creation.setFightProperty(FightProperty.FIGHT_PROP_CUR_HP, 100f);
                creation.setFightProperty(FightProperty.FIGHT_PROP_MAX_HP, 100f);
            }
            creations.getFirst().damage(1000, avatar.getId(), ElementType.Wind);
            fight.tick(scene, 700);
            assertEquals(1, creations.getFirst().getFightProperty(FightProperty.FIGHT_PROP_CUR_HP));
            fight.tick(scene, 12700);
            assertEquals(100, creations.getFirst().getFightProperty(FightProperty.FIGHT_PROP_CUR_HP));
            for (var creation : creations) creation.damage(1000, avatar.getId(), ElementType.Wind);
            fight.tick(scene, 12800);
            assertEquals(2f, flower.getGlobalAbilityValues().get("_MONSTER_METATRON_S01_FLOWER_STAGE_"));
            assertEquals(5, count(29170201) + count(29170301));
            values.put("_MONSTER_METATRON_S01_LAWS_DEATH_STATE_", 2f);
            boss.getPosition().set(1796,-.5f,-10021);
            fight.tick(scene, 13000);
            assertNull(gadget(42917014));
            assertEquals(0, count(29170201) + count(29170301));
            assertSame(boss, gadget(42917018).getOwner());
            assertEquals(6, count(29170401));
            var foe = scene.getEntities().values().stream().filter(e ->
                    e instanceof EntityMonster m && m.getEntityTypeId() == 29170401).findFirst().orElseThrow();
            assertEquals(gadget(42917018).getId(), foe.toProto().getMonster().getAttackTargetId());
            foe.setFightProperty(FightProperty.FIGHT_PROP_CUR_HP, 0f);
            foe.checkIfDead();
            scene.getEntities().remove(foe.getId());
            fight.tick(scene, 13400);
            fight.tick(scene, 13900);
            assertEquals(5.8f, gadget(42917018).getGlobalAbilityValues().get(WanderingTideObjectives.CHARGE));
            assertEquals(5, count(29170401));
            fight.tick(scene, 16000);
            assertEquals(6, count(29170401));
            for (int batch = 0; batch < 3; batch++) {
                var enemies = scene.getEntities().values().stream().filter(e ->
                        e instanceof EntityMonster m && m.getEntityTypeId() == 29170401).toList();
                assertEquals(6, enemies.size());
                for (var enemy : enemies) {
                    enemy.setFightProperty(FightProperty.FIGHT_PROP_CUR_HP, 0f);
                    enemy.checkIfDead();
                    scene.getEntities().remove(enemy.getId());
                }
                fight.tick(scene, 19000 + batch*3000);
            }
            assertEquals(100f, gadget(42917018).getGlobalAbilityValues().get(WanderingTideObjectives.CHARGE));
            values.put("_MONSTER_METATRON_S01_LAWS_EON_STATE_", 2f);
            boss.getPosition().set(-721,-.5f,-10002);
            player.getTeamManager().setEntity(new emu.grasscutter.game.entity.EntityTeam(player));
            scene.getPlayers().add(player);
            player.getPosition().set(boss.getPosition());
            var teamValues = player.getTeamManager().getEntity().getGlobalAbilityValues();
            fight.tick(scene, 25400);
            assertEquals(0, count(29170401) + count(42917018));
            var clock = gadget(42917019);
            for (int i = 0; i < 3; i++) {
                teamValues.put(WanderingTideObjectives.MISSED_WAVES, staleTimeout && i == 1 ? 1f : 0f);
                clock.getGlobalAbilityValues().put("_MONSTER_METATRON_S01_HOURGLASS_STAGE_", 2f*i);
                fight.tick(scene, 25600 + i*200);
                assertEquals(2+i, count(42917020));
                var particle = gadget(42917020);
                assertEquals(boss.getId(), particle.toProto().getGadget().getOwnerEntityId());
                particle.setFightProperty(FightProperty.FIGHT_PROP_CUR_HP, 100);
                particle.damage(10000, avatar.getId(), ElementType.Wind);
                assertEquals(100, particle.getFightProperty(FightProperty.FIGHT_PROP_CUR_HP));
                particle.damage(10000, avatar.getId(), ElementType.Ice);
                assertEquals(1f, particle.getGlobalAbilityValues().get("_MONSTER_METATRON_S01_TIMEMOLT_STATE_"));
                for (int j = 0; j < i + 2; j++) {
                    var orb = gadget(42917020);
                    orb.damage(0, avatar.getId(), ElementType.Ice);
                    orb.damage(0, avatar.getId(), ElementType.Wind);
                }
                assertEquals(0, count(42917020));
            }
            clock.getGlobalAbilityValues().put("_MONSTER_METATRON_S01_HOURGLASS_STAGE_", 6f);
            scene.getEntities().remove(clock.getId());
            fight.tick(scene, 26200);
            fight.tick(scene, 26400);
            assertEquals(0, count(42917019) + count(42917020));
            values.put(WanderingTideSpace.STATE, 2f);
            values.put(WanderingTideSpace.SHIELDS, 1f);
            boss.getPosition().set(1794,-.5f,-12521);
            boss.setFightProperty(FightProperty.FIGHT_PROP_MAX_HP, 1000);
            boss.setFightProperty(FightProperty.FIGHT_PROP_CUR_HP, 500);
            player.getPosition().set(boss.getPosition());
            fight.tick(scene, 30000);
            fight.tick(scene, 50000);
            player.getPosition().set(gadget(73193019).getPosition());
            for (int now : new int[]{52000, 55000, 56000}) fight.tick(scene, now);
            assertEquals(100, boss.getFightProperty(FightProperty.FIGHT_PROP_CUR_HP));
            report(new AbilityManager(player), boss.getId(), WanderingTideSpace.SHIELDS, 0f);
            fight.tick(scene, 56200);
            assertEquals(100, boss.getFightProperty(FightProperty.FIGHT_PROP_CUR_HP));
            assertTrue(avatar.isAlive());
            assertSame(boss, scene.getEntityById(boss.getId()));
            assertEquals(0, ((TestWorld.TestScene) scene).kills);
        } finally {
            savedGadgets.forEach((id, old) -> GameData.getGadgetDataMap().compute(id.intValue(), (k,v) -> old));
            savedActors.forEach((id, old) -> GameData.getMonsterDataMap().compute(id.intValue(), (k,v) -> old));
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {0,1,2,3})
    void riftFloorDamageOnlyStopsDuringVerifiedTravel(int corner) {
        var source = rifts[corner];
        avatar.setFightProperty(FightProperty.FIGHT_PROP_MAX_HP, 156586f);
        avatar.setFightProperty(FightProperty.FIGHT_PROP_CUR_HP, 156586f);
        player.getPosition().set(source.getPosition());
        var req = GadgetInteractReq.newBuilder().setGadgetId(source.getGadgetId()).build();
        var hit = emu.grasscutter.net.proto.AttackResultOuterClass.AttackResult.newBuilder()
                .setAttackerId(boss.getId()).setDefenseId(avatar.getId()).setDamage(22691f).build();
        scene.handleAttack(hit);
        assertEquals(133895f, avatar.getFightProperty(FightProperty.FIGHT_PROP_CUR_HP));
        WanderingTide.interact(player, source, req);
        var crossing = avatar.getTideCrossing();
        assertNotNull(crossing);
        WanderingTide.interact(player, source, req);
        assertSame(crossing, avatar.getTideCrossing());
        var end = WanderingTide.destination(player, source);
        var start = source.getPosition();
        player.getPosition().set((start.getX()+end.getX())/2,1292,(start.getZ()+end.getZ())/2);
        assertTrue(crossing.protects(avatar, crossing.started()+599_999_999L));
        scene.handleAttack(hit);
        assertEquals(133895f, avatar.getFightProperty(FightProperty.FIGHT_PROP_CUR_HP));
        assertFalse(crossing.protects(avatar, crossing.started()+700_000_000L));
        player.getPosition().set(end);
        finishRecovery();
        assertNull(avatar.getTideCrossing());
        scene.handleAttack(hit);
        assertEquals(111204f, avatar.getFightProperty(FightProperty.FIGHT_PROP_CUR_HP));
    }

    @Test
    void allFourRiftsLeadToFollowingCorner() {
        for (int i = 0; i < 4; i++) {
            var from = rifts[i];
            player.getPosition().set(from.getPosition());
            var req = GadgetInteractReq.newBuilder().setGadgetEntityId(from.getId())
                    .setGadgetId(from.getGadgetId()).build();
            assertTrue(WanderingTide.interact(player, from, req));
            assertEquals(0, player.getPosition().computeDistance(from.getPosition()));
            finishRecovery();
            assertEquals(42.5, player.getPosition().computeDistance(from.getPosition()), .01);
            assertEquals(2.5, player.getPosition().computeDistance(rifts[(i+1)%4].getPosition()), .01);
            assertEquals(PacketOpcodes.SceneEntityAppearNotify, player.sent.getLast().getOpcode());
            assertNull(WanderingTide.destination(player, from));
        }
    }

    @Test
    void reportedRiftsBlockClientFloorHitsButPreserveHpCosts() throws Exception {
        var manager = new AbilityManager(player);
        for (String name : WanderingTide.RUSHES) {
            var data = new emu.grasscutter.data.binout.AbilityData();
            data.abilityName = name;
            avatar.getInstancedAbilities().add(new emu.grasscutter.game.ability.Ability(data, avatar, player));
        }
        var floor = new EntityClientGadget(scene, player, EvtCreateGadgetNotify.newBuilder()
                .setOwnerEntityId(boss.getId()).setEntityId(536871081).setConfigId(42917010).build());
        scene.getEntities().put(floor.getId(), floor);
        var hit = emu.grasscutter.net.proto.AttackResultOuterClass.AttackResult.newBuilder()
                .setAttackerId(floor.getId()).setDefenseId(avatar.getId()).setDamage(22691.32f).build();
        avatar.setFightProperty(FightProperty.FIGHT_PROP_MAX_HP, 156586f);
        avatar.setFightProperty(FightProperty.FIGHT_PROP_CUR_HP, 156586f);
        // Portal placements and the three final avatar reports from the same run.
        rifts[0].getPosition().set(3.458069f,1292.7f,-15146.809f);
        rifts[1].getPosition().set(47.82603f,1292.7f,-15139.479f);
        rifts[2].getPosition().set(40.47022f,1292.7f,-15095.081f);
        rifts[3].getPosition().set(-3.946896f,1292.7f,-15102.418f);
        float[][] reports = {{45.38957f,1292,-15139.881f}, {40.89787f,1292,-15097.547f},
                {-1.461277f,1292,-15102.009f}};
        player.getPosition().set(5.672758f,1292,-15145.109f);
        for (int i = 0; i < reports.length; i++) {
            for (int axis = 0; axis < 3; axis++) {
                var key = "_MONSTER_METATRON_S01_AVATARTRANS_POS0" + (i + 1) + "__" + axis;
                report(manager, avatar.getId(), key, reports[i][axis]);
            }
            assertEquals(rifts[i].getId(), avatar.getTideCrossing().riftId());
            scene.handleAttack(hit);
            avatar.loseHpByAbility(10f, false);
            assertEquals(156586f - (i + 1) * 10f, avatar.getFightProperty(FightProperty.FIGHT_PROP_CUR_HP));
            player.getPosition().set(reports[i][0],1292,reports[i][2]);
            finishRecovery();
        }
        scene.handleAttack(hit);
        assertEquals(133864.68f, avatar.getFightProperty(FightProperty.FIGHT_PROP_CUR_HP), .02f);
    }

    @Test
    void liveAvatarRushOnRotatedSquare() throws Exception {
        var manager = new AbilityManager(player);
        var ability = new emu.grasscutter.data.binout.AbilityData();
        ability.abilityName = "Monster_Metatron_S01_Void01_AvatarTransmit";
        avatar.getInstancedAbilities().add(new emu.grasscutter.game.ability.Ability(ability, avatar, player));
        player.getPosition().set(38.401108f, 1292, -15148.221f);
        rifts[0].getPosition().set(37.63f, 1292.7f, -15148.66f);
        rifts[1].getPosition().set(49.72f, 1292.7f, -15105.32f);
        float[] coordinates = {49.04169f, 1292, -15107.722f};
        for (int axis = 0; axis < 3; axis++) {
            String key = "_MONSTER_METATRON_S01_AVATARTRANS_POS01__" + axis;
            for (float value : new float[] {0, coordinates[axis]}) {
                assertTrue(player.sent.isEmpty());
                var scalar = AbilityScalarValueEntry.newBuilder().setFloatValue(value);
                scalar.getKeyBuilder().setStr(key);
                manager.processAbilityInvoke(AbilityInvokeEntry.newBuilder()
                        .setEntityId(avatar.getId())
                        .setArgumentType(AbilityInvokeArgument.AbilityInvokeArgument_ABILITY_META_GLOBAL_FLOAT_VALUE)
                        .setAbilityData(scalar.build().toByteString()).build());
            }
        }
        assertTrue(player.sent.isEmpty());
        finishRecovery();
        assertEquals(1, player.sent.size());
        assertEquals(PacketOpcodes.SceneEntityAppearNotify, player.sent.getFirst().getOpcode());
        assertEquals(coordinates[0], player.getPosition().getX(), .03);
        assertEquals(coordinates[2], player.getPosition().getZ(), .03);
    }

    @Test
    void teamTransferFollowsBossSignalThroughAllFourRealmsAndBack() throws Exception {
        var manager = new AbilityManager(player);
        var team = new emu.grasscutter.game.entity.EntityTeam(player);
        player.getTeamManager().setEntity(team);
        scene.getPlayers().add(player);
        player.getPosition().set(39.338f, 1292, -15120.763f);
        var arrivals = new Position[] {
            new Position(-702.2f, -.5f, -12514.06f),
            new Position(1795.54f, -.5f, -10028.08f),
            new Position(-722.5f, -.5f, -10009.3f),
            new Position(1793.26f, .5f, -12528.18f),
            new Position(35.55f, 1292.5f, -15121.56f)
        };
        for (int i = 1; i <= 5; i++) {
            if (i < 5) report(manager, boss.getId(), "_MONSTER_METATRON_S01_LAWS_STATE_", i);
            report(manager, team.getId(), "_MONSTER_METATRON_S01_AVATARTRANS_STATE_", i);
            finishRecovery();
            assertEquals(0, player.getPosition().computeDistance(arrivals[i-1]), .01);
            assertSame(boss, scene.getEntityById(boss.getId()));
        }
    }

    private static void report(AbilityManager manager, int entity, String key, float value)
            throws Exception {
        var scalar = AbilityScalarValueEntry.newBuilder().setFloatValue(value);
        scalar.getKeyBuilder().setStr(key);
        manager.processAbilityInvoke(AbilityInvokeEntry.newBuilder().setEntityId(entity)
                .setArgumentType(AbilityInvokeArgument.AbilityInvokeArgument_ABILITY_META_GLOBAL_FLOAT_VALUE)
                .setAbilityData(scalar.build().toByteString()).build());
    }

    @Test
    void lifeBlinkDoesNotKillBossAsPlatformLoads() {
        for (float y : new float[] {-15.86f, -31.09f, -35.25f}) {
            var pos = new Position(-701.2f, y, -12480.06f);
            var landing = WanderingTide.realmLanding(boss, pos);
            assertEquals(-.5f, landing.getY());
            assertFalse(scene.belowSceneFloor(landing, 1282));
        }
        var outside = new Position(22, -35, -15121);
        assertSame(outside, WanderingTide.realmLanding(boss, outside));
        boss.setGroupId(0);
        var pos = new Position(-701.2f, -35.25f, -12480.06f);
        assertSame(pos, WanderingTide.realmLanding(boss, pos));
    }

    @Test
    void rejectsStaleOrMismatchedRiftCoordinates() {
        player.getPosition().set(rifts[0].getPosition());
        var key = "_MONSTER_METATRON_S01_AVATARTRANS_POS01__";
        var expected = WanderingTide.destination(player, rifts[0]);
        WanderingTide.onRiftPosition(player, avatar, key + "2", expected.getZ());
        avatar.getGlobalAbilityValues().put(key + "0", expected.getX());
        avatar.getGlobalAbilityValues().put(key + "1", expected.getY());
        WanderingTide.onRiftPosition(player, avatar, key + "2", expected.getZ() + 5);
        WanderingTide.onRiftPosition(player, boss, key + "2", expected.getZ());
        WanderingTide.onRiftPosition(player, avatar, key + "2", Float.NaN);
        assertNull(avatar.getTideCrossing());
        assertTrue(player.sent.isEmpty());
        assertEquals(0, player.getPosition().computeDistance(rifts[0].getPosition()));
    }

    @Test
    void widgetOnlyMovesTheInteractingAvatar() throws Exception {
        player.getPosition().set(rifts[0].getPosition());
        var entry = AbilityInvokeEntry.newBuilder().setEntityId(rifts[0].getId());
        var other = AbilityMixinWidgetMpSupport.newBuilder().setTargetEntityId(avatar.getId()+1);
        WanderingTide.widget(player, entry.setAbilityData(other.build().toByteString()).build());
        assertEquals(0, player.getPosition().computeDistance(rifts[0].getPosition()));
        other.setTargetEntityId(avatar.getId());
        WanderingTide.widget(player, entry.setAbilityData(other.build().toByteString()).build());
        finishRecovery();
        assertEquals(2.5, player.getPosition().computeDistance(rifts[1].getPosition()), .01);
    }

    @Test
    void requiresLiveBossAndValidExit() {
        player.getPosition().set(rifts[0].getPosition());
        boss.setGroupId(0);
        assertNull(WanderingTide.destination(player, rifts[0]));
        boss.setGroupId(220412001);
        rifts[1].getPosition().set(0,0,0);
        assertNull(WanderingTide.destination(player, rifts[0]));
        scene.getEntities().remove(rifts[1].getId());
        assertNull(WanderingTide.destination(player, rifts[0]));
    }

    @Test
    void realmFloorDoesNotDisableOpeningFallRecovery() {
        assertTrue(scene.belowSceneFloor(new Position(22,1282,-15121), 1282f));
        assertFalse(scene.belowSceneFloor(new Position(-701,-.5f,-12507), 1282f));
        assertTrue(scene.belowSceneFloor(new Position(-701,-21,-12507), 1282f));
        Scene other = new TestWorld.TestScene(player.getWorld(), 20384, SceneType.SCENE_DUNGEON);
        assertTrue(other.belowSceneFloor(new Position(-701,-.5f,-12507), 1282f));
    }

    @Test
    void waitsForNativeTransitionAndOnlyCorrectsStragglers() {
        var fight = new WanderingTide();
        player.getTeamManager().setEntity(new emu.grasscutter.game.entity.EntityTeam(player));
        scene.getPlayers().add(player);
        player.getPosition().set(22,1292,-15121);
        fight.tick(scene, 0);
        boss.getPosition().set(-701,-.5f,-12480);
        fight.tick(scene, 500);
        fight.tick(scene, 3400);
        assertEquals(1292f, player.getPosition().getY());
        fight.tick(scene, 3500);
        assertEquals(-702.2f, player.getPosition().getX());
        boss.getPosition().set(1796,-.5f,-10021);
        fight.tick(scene, 5000);
        player.getPosition().set(1790,0,-10023);
        fight.tick(scene, 8200);
        assertEquals(1790f, player.getPosition().getX());
        assertSame(boss, scene.getEntityById(boss.getId()));
    }
}
