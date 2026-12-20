package emu.grasscutter.game.world;

import static emu.grasscutter.game.props.FightProperty.*;
import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.GadgetData;
import emu.grasscutter.data.excels.quest.QuestData;
import emu.grasscutter.game.entity.EntityGadget;
import emu.grasscutter.game.entity.gadget.GadgetWorktop;
import emu.grasscutter.game.props.SceneType;
import emu.grasscutter.game.quest.*;
import emu.grasscutter.game.quest.enums.QuestState;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.utils.JsonUtils;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
class SeaGazerAbodeTest {
    private final TestWorld.TestPlayer host = new TestWorld.TestPlayer();
    private final List<Runnable> cleanup = new ArrayList<>();
    private int ms;
    private TestWorld.TestScene scene;

    @BeforeEach
    void setup() {
        scene = new TestWorld.TestScene(TestWorld.create(host), 20121, SceneType.SCENE_DUNGEON) {
            @Override public void broadcastPacket(BasePacket packet) {}
            @Override public int getSceneTime() { return ms; }
        };
        host.setScene(scene);
    }

    @AfterEach
    void restore() {
        cleanup.reversed().forEach(Runnable::run);
    }

    private EntityGadget gadget(int id, int config) {
        var map = GameData.getGadgetDataMap();
        var old = map.put(id, JsonUtils.decode("{id:" + id + ",type:'Gadget'}", GadgetData.class));
        cleanup.add(() -> { if (old == null) map.remove(id); else map.put(id, old); });
        var g = new EntityGadget(scene, id, new Position());
        g.setConfigId(config);
        g.setGroupId(220121000 + config / 1000);
        scene.getEntities().put(g.getId(), g);
        return g;
    }

    @Test
    void sourceVisitIsRequiredAndSpentOnce() {
        var data = JsonUtils.decode("{mainId:11013,subId:1101309,finishCond:[],failCond:[]}", QuestData.class);
        var map = GameData.getQuestDataMap();
        var old = map.put(1101309, data);
        cleanup.add(() -> { if (old == null) map.remove(1101309); else map.put(1101309, old); });
        var main = new GameMainQuest(host, 11013);
        host.getQuestManager().getMainQuests().put(11013, main);
        var step = new GameQuest(main, data);
        main.getChildQuests().put(1101309, step);
        step.setState(QuestState.QUEST_STATE_UNFINISHED);
        var source = gadget(70330021, 2004);
        source.getPosition().set(12, 0, 0);
        var lamp = gadget(70330019, 2001);
        lamp.replaceContent(new GadgetWorktop(lamp));
        var second = gadget(70330019, 2002);
        second.replaceContent(new GadgetWorktop(second));
        host.getPosition().set(lamp.getPosition());
        SeaGazerAbode.tick(scene);
        assertFalse(SeaGazerAbode.select(lamp, 1));
        host.getPosition().set(source.getPosition());
        SeaGazerAbode.tick(scene);
        SeaGazerAbode.tick(scene);
        assertTrue(SeaGazerAbode.select(lamp, 1));
        assertEquals(0, lamp.getState());
        host.getPosition().set(lamp.getPosition());
        assertTrue(SeaGazerAbode.select(lamp, 1));
        assertEquals(201, lamp.getState());
        SeaGazerAbode.select(second, 1);
        assertEquals(0, second.getState());
        host.getPosition().set(source.getPosition());
        SeaGazerAbode.hit(source, 0, 1);
        host.getPosition().set(second.getPosition());
        ms = 21000;
        SeaGazerAbode.tick(scene);
        assertEquals(0, second.getState());
    }

    @Test
    void eachWaveProtectsTheCoreEvenAgainstLethalDamage() {
        for (int[] row : new int[][] {{70290254, 6010}, {70290296, 7010, 50}, {70290297, 10010, 66, 33}}) {
            var g = gadget(row[0], row[1]);
            g.setFightProperty(FIGHT_PROP_MAX_HP, 10000);
            g.setFightProperty(FIGHT_PROP_CUR_HP, Float.POSITIVE_INFINITY);
            SeaGazerAbode.tick(scene);
            g.setState(101);
            SeaGazerAbode.hit(g, 0, 50000);
            assertEquals(10000, g.getFightProperty(FIGHT_PROP_CUR_HP));
            g.setState(102);
            for (int i = 2; i < row.length; i++) {
                SeaGazerAbode.hit(g, 0, 50000);
                assertEquals(i == 2 ? 103 : 201, g.getState());
                SeaGazerAbode.hit(g, 0, 50000);
                assertEquals(row[i] * 100, g.getFightProperty(FIGHT_PROP_CUR_HP));
                g.setState(i == 2 ? 104 : 202);
            }
            SeaGazerAbode.hit(g, 0, 50000);
            assertEquals(0, g.getFightProperty(FIGHT_PROP_CUR_HP));
        }
        assertEquals(3, scene.kills);
    }

    @Test
    void onlySettledSeelieReleasesChest() {
        var lamp = gadget(70710006, 5004);
        var guide = gadget(70710010, 5001);
        lamp.updateState(201);
        ms = 3000;
        SeaGazerAbode.tick(scene);
        assertEquals(201, lamp.getState());
        scene.getEntities().remove(guide.getId());
        SeaGazerAbode.tick(scene);
        assertEquals(203, lamp.getState());
    }

    @Test
    void blockPushesFollowBoardAxesAndStopAtWalls() {
        assertEquals(10, AbodeBlocks.destination(9, 0, 3));
        assertEquals(2, AbodeBlocks.destination(1, 0, 3));
        assertEquals(11, AbodeBlocks.destination(5, 3, 0));
        assertEquals(7, AbodeBlocks.destination(6, 0, 3));
        assertEquals(0, AbodeBlocks.destination(10, 0, 3));
        assertEquals(0, AbodeBlocks.destination(1, -3, 0));
        assertEquals(0, AbodeBlocks.destination(8, 0, 3));
    }
}
