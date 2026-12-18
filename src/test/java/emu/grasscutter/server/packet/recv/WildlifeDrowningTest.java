package emu.grasscutter.server.packet.recv;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.excels.monster.MonsterData;
import emu.grasscutter.data.excels.scene.SceneData;
import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.entity.GameEntity;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.FightProperty;
import emu.grasscutter.game.systems.TestPlayers;
import emu.grasscutter.game.world.Position;
import emu.grasscutter.game.world.Scene;
import emu.grasscutter.game.world.World;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.proto.SceneEntityDrownReqOuterClass.SceneEntityDrownReq;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.utils.JsonUtils;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
class WildlifeDrowningTest {
    private final Player player = new TestPlayers.TestPlayer(TestPlayers.server(), 991289);
    private final GameSession session = new GameSession(null);
    private int kills;
    private int packets;
    private final Scene scene = new Scene(new World(TestPlayers.server(), player),
            JsonUtils.decode("{id:3}", SceneData.class)) {
        @Override public void killEntity(GameEntity entity, int killer) { kills++; }
        @Override public void broadcastPacket(BasePacket packet) { packets++; }
    };

    @BeforeEach
    void setup() {
        player.setWorld(scene.getWorld());
        player.setScene(scene);
        player.setSceneLoadState(Player.SceneLoadState.LOADED);
        session.setPlayer(player);
        player.getPosition().set(2195.906f, 211.806f, -1001.295f);
    }

    private EntityMonster report(int monsterId, Position pos) throws Exception {
        var data = JsonUtils.decode("{id:" + monsterId
                + ",type:'MONSTER_ORDINARY',hpBase:100,affix:[],hpDrops:[],defenseBase:200}", MonsterData.class);
        var entity = new EntityMonster(scene, data, pos, new Position(), 1);
        entity.setFightProperty(FightProperty.FIGHT_PROP_CUR_HP, 100f);
        scene.getEntities().put(entity.getId(), entity);
        var req = SceneEntityDrownReq.newBuilder().setEntityId(entity.getId()).build();
        new HandlerSceneEntityDrownReq().handle(session, new byte[0], req.toByteArray());
        return entity;
    }

    @Test
    void remoteMondstadtAnimalsSurviveReportsAfterLoading() throws Exception {
        var crane = report(28030101, new Position(1725.181f, 197.839f, -1596.049f));
        var squirrel = report(28020201, new Position(1179.957f, 262.562f, -1879.499f));
        assertEquals(0, kills);
        assertEquals(0, packets);
        assertTrue(crane.isAlive());
        assertTrue(squirrel.isAlive());
    }

    @Test
    void loadingClientCannotDrownNearbyWildlife() throws Exception {
        for (var state : new Player.SceneLoadState[] {
                Player.SceneLoadState.LOADING, Player.SceneLoadState.INIT}) {
            player.setSceneLoadState(state);
            assertTrue(report(28030101, new Position(2196, 211, -1002)).isAlive());
        }
        assertEquals(0, kills);
        assertEquals(0, packets);
    }

    @Test
    void nearbyDrowningStillWorks() throws Exception {
        assertFalse(report(28020201, new Position(2196, 211, -1002)).isAlive());
        assertEquals(1, kills);
    }

    @Test
    void combatMonstersKeepExistingRules() throws Exception {
        assertFalse(report(20010101, new Position(1725, 197, -1596)).isAlive());
        assertEquals(1, kills);
    }
}
