package emu.grasscutter.game.world;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.excels.monster.MonsterData;
import emu.grasscutter.game.ability.AbilityManager;
import emu.grasscutter.game.avatar.Avatar;
import emu.grasscutter.game.entity.EntityAvatar;
import emu.grasscutter.game.entity.EntityClientGadget;
import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.props.SceneType;
import emu.grasscutter.game.systems.TestPlayers;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.AbilityInvokeEntryOuterClass.AbilityInvokeEntry;
import emu.grasscutter.net.proto.AbilityInvokeArgumentOuterClass.AbilityInvokeArgument;
import emu.grasscutter.net.proto.AbilityScalarValueEntryOuterClass.AbilityScalarValueEntry;
import emu.grasscutter.net.proto.AbilityMixinWidgetMpSupportOuterClass.AbilityMixinWidgetMpSupport;
import emu.grasscutter.net.proto.EvtCreateGadgetNotifyOuterClass.EvtCreateGadgetNotify;
import emu.grasscutter.net.proto.GadgetInteractReqOuterClass.GadgetInteractReq;
import emu.grasscutter.net.proto.SceneEntityInfoOuterClass.SceneEntityInfo;
import emu.grasscutter.utils.JsonUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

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

    @Test
    void allFourRiftsLeadToFollowingCorner() {
        for (int i = 0; i < 4; i++) {
            var from = rifts[i];
            player.getPosition().set(from.getPosition());
            var req = GadgetInteractReq.newBuilder().setGadgetEntityId(from.getId())
                    .setGadgetId(from.getGadgetId()).build();
            assertTrue(WanderingTide.interact(player, from, req));
            assertEquals(42.5, player.getPosition().computeDistance(from.getPosition()), .01);
            assertEquals(2.5, player.getPosition().computeDistance(rifts[(i+1)%4].getPosition()), .01);
            assertEquals(PacketOpcodes.SceneEntityAppearNotify, player.sent.getLast().getOpcode());
            assertNull(WanderingTide.destination(player, from));
        }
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
