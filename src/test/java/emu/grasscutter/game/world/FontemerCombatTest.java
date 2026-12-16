package emu.grasscutter.game.world;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.excels.monster.MonsterData;
import emu.grasscutter.data.excels.scene.SceneData;
import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.systems.TestPlayers;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.proto.MonsterAlertChangeNotifyOuterClass.MonsterAlertChangeNotify;
import emu.grasscutter.server.packet.recv.HandlerMonsterAlertChangeNotify;
import emu.grasscutter.utils.JsonUtils;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
class FontemerCombatTest {
    private final TestPlayers.TestPlayer player = new TestPlayers.TestPlayer(TestPlayers.server(), 74935);
    private final Scene scene = new Scene(new World(player), JsonUtils.decode("{id:3}", SceneData.class)) {
        @Override public void broadcastPacket(BasePacket packet) { player.sent.add(packet); }
    };

    private EntityMonster spawn(int type) {
        var data = JsonUtils.decode("{id:" + type
                + ",type:'MONSTER_ORDINARY',hpBase:1000,affix:[],hpDrops:[],defenseBase:200}", MonsterData.class);
        var monster = new EntityMonster(scene, data, new Position(0, 400, 0), new Position(), 90);
        monster.setGroupId(133402148);
        scene.getEntities().put(monster.getId(), monster);
        return monster;
    }

    @Test
    void loadingAGroupDoesNotForceSwimmersIntoBattleOrReplaceTheirPoses() {
        var seal = spawn(26153101);
        seal.setPoseId(16);
        var octopus = spawn(26156101);
        var entry = new InvestigationSpawnHelper.SpawnEntry(
                55, seal.getGroupId(), 0, seal.getEntityTypeId(), seal.getPosition(), null, false);
        InvestigationSpawnHelper.forceAlertGroupMonsters(scene, entry, player);
        assertTrue(player.sent.isEmpty());
        assertEquals(0, octopus.getPoseId());
        assertEquals(16, seal.getPoseId());
        assertTrue(seal.getPlayerOnBattle().isEmpty());
        assertFalse(seal.toProto().getEntityAuthorityInfo().getAiInfo().getIsEnteredCombat());

        var landCrab = spawn(26152102);
        InvestigationSpawnHelper.forceAlertGroupMonsters(scene, entry, player);
        assertEquals(201, landCrab.getPoseId());
        assertEquals(List.of(player), landCrab.getPlayerOnBattle());
        assertEquals(1, player.sent.size());
    }

    @Test
    void underwaterTargetsCanAlertDisengageAndAlertAgain() throws Exception {
        player.setWorld(scene.getWorld());
        player.setScene(scene);
        player.getSession().setPlayer(player);
        var horse = spawn(26155101);
        var handler = new HandlerMonsterAlertChangeNotify();
        var change = MonsterAlertChangeNotify.newBuilder().addMonsterEntityList(horse.getId());
        for (int alert : new int[] {1, 1, 0, 1}) {
            handler.handle(player.getSession(), new byte[0], change.setIsAlert(alert).build().toByteArray());
            assertEquals(alert, horse.getPlayerOnBattle().size());
            assertEquals(alert == 1, horse.toProto().getEntityAuthorityInfo().getAiInfo().getIsEnteredCombat());
        }
    }

    @Test
    void landEventAndPowerSourcesAreOutsideTheSwimmerRule() {
        for (int type : new int[] {26153103, 26152102, 26153105, 26160102, 28070101})
            assertFalse(spawn(type).isUnderwaterFontemer());
        for (int type : new int[] {26153102, 26152101, 26154101, 26162201, 26157101})
            assertTrue(spawn(type).isUnderwaterFontemer());
    }
}
