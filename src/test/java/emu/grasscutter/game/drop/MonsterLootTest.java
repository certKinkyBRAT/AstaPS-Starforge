package emu.grasscutter.game.drop;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.DropTableData;
import emu.grasscutter.data.excels.ItemData;
import emu.grasscutter.data.excels.monster.MonsterData;
import emu.grasscutter.data.excels.scene.SceneData;
import emu.grasscutter.game.entity.EntityClientGadget;
import emu.grasscutter.game.entity.EntityItem;
import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.inventory.GameItem;
import emu.grasscutter.game.inventory.Inventory;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.ActionReason;
import emu.grasscutter.game.systems.TestPlayers;
import emu.grasscutter.game.world.*;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.proto.EvtCreateGadgetNotifyOuterClass.EvtCreateGadgetNotify;
import emu.grasscutter.utils.JsonUtils;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
class MonsterLootTest {
    private static final int TABLE = 98765432;
    private final Collector host = new Collector(91);
    private final Collector guest = new Collector(92);
    private final Scene scene = new Scene(new World(TestPlayers.server(), host),
            JsonUtils.decode("{id:3}", SceneData.class)) {
        @Override public void broadcastPacket(BasePacket packet) {}
    };
    private final ItemData material = JsonUtils.decode(
            "{id:112080,itemType:'ITEM_MATERIAL',gadgetId:70600051,stackLimit:9999}", ItemData.class);
    private ItemData previous;

    private static class Collector extends Player {
        final Map<Integer, Integer> received = new HashMap<>();
        final List<Integer> interactions = new ArrayList<>();
        int refused;
        final Inventory bag = new Inventory(this) {
            @Override public boolean addItem(GameItem item, ActionReason reason) {
                if (item.getItemId() == refused) return false;
                received.merge(item.getItemId(), item.getCount(), Integer::sum);
                return true;
            }
        };
        Collector(int uid) { setUid(uid); }
        @Override public Inventory getInventory() { return bag; }
        @Override public void onGadgetInteracted(int id) { interactions.add(id); }
        @Override public void sendPacket(BasePacket packet) {}
    }

    @Test
    void onlyCommonLeyLineMaterialsRepeatAndVariantsUseTheirFamily() {
        for (int city = 1; city <= 8; city++) {
            var mob = monster(20080101);
            assertEquals(1, InvestigationMonsterDropHelper.materialRolls(false, 112080, mob.getEnemyMaterialRolls()));
            mob.applyBlossom(emu.grasscutter.game.reward.BlossomTier.forCity(city));
            int normal = mob.getEnemyMaterialRolls();
            assertEquals(1, InvestigationMonsterDropHelper.materialRolls(true, 112128, normal));
            assertEquals(1, InvestigationMonsterDropHelper.materialRolls(true, 112130, normal));
            assertEquals(3, InvestigationMonsterDropHelper.materialRolls(false, 112080, normal));
            assertEquals(1, InvestigationMonsterDropHelper.materialRolls(false, 224, normal));
            assertEquals(2 + (city - 1) / 2, mob.getBlossomEnemyRolls());
        }
        assertEquals(26260101, InvestigationMonsterDropHelper.campFamily(26260901));
    }

    @BeforeEach void setup() {
        for (var player : List.of(host, guest)) {
            player.setWorld(scene.getWorld());
            player.setScene(scene);
            scene.getPlayers().add(player);
        }
        previous = GameData.getItemDataMap().put(material.getId(), material);
    }

    @AfterEach void restore() {
        if (previous == null) GameData.getItemDataMap().remove(material.getId());
        else GameData.getItemDataMap().put(material.getId(), previous);
    }

    private EntityMonster monster(int id) {
        var data = JsonUtils.decode("{id:" + id + ",killDropId:" + TABLE
                + ",type:'MONSTER_ORDINARY',hpBase:1000,affix:[],hpDrops:[],defenseBase:200}", MonsterData.class);
        return new EntityMonster(scene, data, new Position(3331,421,4094), new Position(), 90);
    }

    @Test void landAndUnderwaterMaterialsAndMoraSkipSceneSpawns() {
        var mora = JsonUtils.decode("{id:202,itemType:'ITEM_VIRTUAL',materialType:'MATERIAL_ADSORBATE',"
                + "gadgetId:70590011}", ItemData.class);
        for (int id : List.of(26153101, 26153103)) {
            InvestigationMonsterDropHelper.deliver(monster(id), host,
                    List.of(new GameItem(material, 3), new GameItem(mora, 80)));
        }
        assertEquals(Map.of(112080, 6, 202, 160), host.received);
        assertEquals(List.of(70600051,70590011,70600051,70590011), host.interactions);
        assertTrue(guest.received.isEmpty());
        assertTrue(scene.getEntities().isEmpty());
    }

    @Test void fullBagLeavesOnlyRefusedStackForLaterPickup() {
        var mora = JsonUtils.decode("{id:202,itemType:'ITEM_VIRTUAL'}", ItemData.class);
        host.refused = material.getId();
        InvestigationMonsterDropHelper.deliver(monster(26153101), host,
                List.of(new GameItem(mora, 55), new GameItem(material, 3)));
        assertEquals(Map.of(202, 55), host.received);
        assertEquals(1, scene.getEntities().size());
        var drop = (EntityItem) scene.getEntities().values().iterator().next();
        assertEquals(3, drop.getCount());
        assertEquals(112080, drop.getItem().getItemId());
        assertTrue(drop.isFloating());
        assertTrue(host.interactions.isEmpty());
    }

    @Test void energyParticlesRemainPhysical() {
        var data = JsonUtils.decode("{id:2001,itemType:'ITEM_MATERIAL',materialType:'MATERIAL_ADSORBATE',"
                + "gadgetId:70610009}", ItemData.class);
        assertFalse(MonsterLoot.collect(host, new GameItem(data, 1), ActionReason.MonsterDie));
        assertTrue(host.received.isEmpty());
    }

    @Test void nativeGroundTablePaysKillerExactlyOnce() {
        var table = JsonUtils.decode("{id:" + TABLE + ",fallToGround:true,randomType:1,"
                + "dropVec:[{itemId:112080,countRange:'3',weight:10000}]}", DropTableData.class);
        var old = GameData.getDropTableDataMap().put(TABLE, table);
        try {
            var enemy = monster(98765431);
            var attacker = new EntityClientGadget(scene, guest, EvtCreateGadgetNotify.newBuilder()
                    .setOwnerEntityId(scene.getWorld().getLevelEntityId()).build());
            assertSame(host, MonsterLoot.recipient(enemy, null));
            assertSame(guest, MonsterLoot.recipient(enemy, attacker));
            assertTrue(new DropSystem(TestPlayers.server()).handleMonsterDrop(enemy, guest));
            assertEquals(Map.of(112080, 3), guest.received);
            assertTrue(host.received.isEmpty());
            assertTrue(scene.getEntities().isEmpty());
        } finally {
            if (old == null) GameData.getDropTableDataMap().remove(TABLE);
            else GameData.getDropTableDataMap().put(TABLE, old);
        }
    }

    @Test @SuppressWarnings("deprecation")
    void legacyPrivateRollsPayEachOwnerAndSharedRollPaysOnlyOnce() {
        var enemy = monster(26151101);
        var table = new DropSystemLegacy(TestPlayers.server());
        var row = JsonUtils.decode("{itemId:112080,minWeight:1,maxWeight:10001,"
                + "minCount:2,maxCount:2,share:false}", DropData.class);
        table.getDropData().put(enemy.getEntityTypeId(), List.of(row));
        table.callDrop(enemy, guest);
        row.setIsShare(true);
        table.callDrop(enemy, guest);
        assertEquals(Map.of(112080, 2), host.received);
        assertEquals(Map.of(112080, 4), guest.received);
        assertTrue(scene.getEntities().isEmpty());
    }
}
