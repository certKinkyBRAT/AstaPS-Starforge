package emu.grasscutter.game.drop;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.DropTableData;
import emu.grasscutter.data.excels.ItemData;
import emu.grasscutter.data.excels.monster.MonsterData;
import emu.grasscutter.data.excels.scene.SceneData;
import emu.grasscutter.game.avatar.Avatar;
import emu.grasscutter.game.entity.EntityAvatar;
import emu.grasscutter.game.entity.EntityClientGadget;
import emu.grasscutter.game.entity.EntityItem;
import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.entity.EntityTeam;
import emu.grasscutter.game.inventory.GameItem;
import emu.grasscutter.game.inventory.Inventory;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.player.TeamManager;
import emu.grasscutter.game.props.ActionReason;
import emu.grasscutter.game.systems.TestPlayers;
import emu.grasscutter.game.world.*;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.proto.EvtCreateGadgetNotifyOuterClass.EvtCreateGadgetNotify;
import emu.grasscutter.scripts.SceneScriptManager;
import emu.grasscutter.scripts.data.SceneConfig;
import emu.grasscutter.server.game.GameServer;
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
        final TeamManager team = new TeamManager(this);
        @Override public TeamManager getTeamManager() { return team; }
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

    private class HuntingScene extends Scene implements AutoCloseable {
        int deaths;
        final Map<Integer, ItemData> originals = new HashMap<>();
        final Map<Integer, DropTableData> tables = new HashMap<>();
        final SceneScriptManager scripts = new SceneScriptManager(this) {
            @Override public SceneConfig getConfig() {
                return JsonUtils.decode("{die_y:-1100}", SceneConfig.class);
            }
        };
        HuntingScene() throws ReflectiveOperationException {
            super(scene.getWorld(), JsonUtils.decode("{id:3}", SceneData.class));
            var server = getWorld().getServer();
            var drops = GameServer.class.getDeclaredField("dropSystem");
            drops.setAccessible(true);
            drops.set(server, new DropSystem(server));
            for (var p : List.of(host, guest)) {
                p.setScene(this);
                p.getTeamManager().setEntity(new EntityTeam(p));
                getPlayers().add(p);
            }
            food(100061, 70520016);
            food(100064, 70520017);
            drop(22000100, 100061, 2);
            drop(22000000, 100061, 1);
            drop(22001000, 100064, 1);
            drop(TABLE, 112080, 2);
        }
        void food(int id, int gadget) {
            var item = JsonUtils.decode("{id:" + id + ",itemType:'ITEM_MATERIAL',gadgetId:"
                    + gadget + ",materialType:'MATERIAL_EXCHANGE',stackLimit:9999}", ItemData.class);
            originals.put(id, GameData.getItemDataMap().put(id, item));
        }
        void drop(int table, int id, int count) {
            var data = JsonUtils.decode("{id:" + table + ",fallToGround:true,randomType:1,"
                    + "dropVec:[{itemId:" + id + ",countRange:'" + count + "',weight:10000}]}", DropTableData.class);
            tables.put(table, GameData.getDropTableDataMap().put(table, data));
        }
        @Override public void close() {
            originals.forEach((id, old) -> GameData.getItemDataMap().compute(id.intValue(), (k,v) -> old));
            tables.forEach((id, old) -> GameData.getDropTableDataMap().compute(id.intValue(), (k,v) -> old));
        }
        @Override public SceneScriptManager getScriptManager() { return scripts; }
        @Override public void broadcastPacket(BasePacket packet) {}
        void tickFloor() { checkPlayerRespawn(); }
        EntityMonster spawn(int id, float y) {
            int table = switch (id) {
                case 28020102 -> 22000100;
                case 28020201 -> 22000000;
                case 28030723 -> 22001000;
                default -> TABLE;
            };
            var data = JsonUtils.decode("{id:" + id + ",killDropId:" + table
                    + ",type:'MONSTER_ORDINARY',hpBase:100,affix:[],hpDrops:[],defenseBase:200}", MonsterData.class);
            var animal = new EntityMonster(this, data, new Position(3048,y,593), new Position(), 1) {
                @Override public void onDeath(int killer) { deaths++; }
            };
            getEntities().put(animal.getId(), animal);
            return animal;
        }
    }

    @Test void fallenFoxesDespawnWithoutDeathsOrHostLoot() throws Exception {
        try (var hunt = new HuntingScene()) {
            for (int y : List.of(-2451, -2433, -2421)) hunt.spawn(28020102, y);
            var normal = hunt.spawn(28020102, 225);
            hunt.tickFloor();
            assertEquals(Set.of(normal.getId()), hunt.getEntities().keySet());
            assertEquals(Map.of(), host.received);
            assertEquals(0, hunt.deaths);
            hunt.spawn(98765431, -1200);
            hunt.tickFloor();
            assertEquals(1, hunt.deaths);
            assertEquals(Map.of(112080, 2), host.received);
        }
    }

    @Test void wildlifeNeedsAHunterAndPaysTheAttackingPlayerOnly() throws Exception {
        try (var hunt = new HuntingScene()) {
            hunt.killEntity(hunt.spawn(28030723, 257), 0);
            hunt.killEntity(hunt.spawn(28020201, 238), hunt.spawn(20010101, 238).getId());
            assertEquals(Map.of(), host.received);
            assertTrue(guest.received.isEmpty());
            var avatar = new EntityAvatar(hunt, new Avatar() {
                @Override public Player getPlayer() { return guest; }
            });
            hunt.getEntities().put(avatar.getId(), avatar);
            hunt.killEntity(hunt.spawn(28030723, 257), avatar.getId());
            assertEquals(Map.of(100064, 1), guest.received);
            var shot = new EntityClientGadget(hunt, guest, EvtCreateGadgetNotify.newBuilder()
                    .setEntityId(536871000).setOwnerEntityId(avatar.getId()).build());
            hunt.getEntities().put(shot.getId(), shot);
            hunt.killEntity(hunt.spawn(28020201, 238), shot.getId());
            assertEquals(Map.of(100064, 1, 100061, 1), guest.received);
            assertTrue(host.received.isEmpty());
        }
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
