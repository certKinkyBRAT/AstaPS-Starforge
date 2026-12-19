package emu.grasscutter.game.shop;

import static org.junit.jupiter.api.Assertions.*;

import com.google.protobuf.CodedInputStream;
import com.google.protobuf.WireFormat;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.ItemData;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.BuyGoodsReqOuterClass.BuyGoodsReq;
import emu.grasscutter.net.proto.BuyGoodsRspOuterClass.BuyGoodsRsp;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.server.game.GameServer;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.recv.HandlerBuyGoodsReq;
import emu.grasscutter.utils.JsonUtils;
import emu.grasscutter.utils.Utils;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import sun.misc.Unsafe;

final class ShopPurchaseProtocolTest {
    private static final int SHOP_TYPE = 1001;
    private static final int GOODS_ID = 102578;
    private static final int MATERIAL_ID = 112125;
    private static final int STARDUST_ID = 222;

    @Test
    void saraKeepsDishesAndRecipesWhileGeneralGoodsKeepsAllIngredients() throws Exception {
        try (var stream = getClass().getResourceAsStream("/defaults/data/Shop.json")) {
            assertNotNull(stream);
            var shops = JsonUtils.decode(new String(stream.readAllBytes(),
                    java.nio.charset.StandardCharsets.UTF_8), ShopTable[].class);
            var stock = new java.util.HashMap<Integer, List<Integer>>();
            for (var shop : shops) {
                stock.put(shop.getShopId(), shop.getItems().stream()
                        .map(info -> info.getGoodsItem().getId()).toList());
            }
            assertEquals(List.of(108005, 108002, 108012, 109401, 109103, 109203, 109106,
                    109107, 109304, 109445, 109444, 109580, 109581), stock.get(1005));
            assertTrue(stock.get(1004).containsAll(List.of(110001, 110002, 110003, 110004,
                    110005, 110006, 100074, 110008, 110009, 110010, 110011)));
        }
    }

    @Test
    void wagnerUsesTabbedClientSlotsWithoutSharingPurchaseLimits() throws Exception {
        try (var stream = getClass().getResourceAsStream("/defaults/data/Shop.json")) {
            assertNotNull(stream);
            var shops =
                    JsonUtils.decode(
                            new String(stream.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8),
                            ShopTable[].class);
            var stock =
                    java.util.Arrays.stream(shops)
                            .filter(s -> s.getShopId() == ShopType.SHOP_TYPE_BLACKSMITH.shopTypeId)
                            .findFirst()
                            .orElseThrow()
                            .getItems();
            assertEquals(27, stock.size());
            var slots = new java.util.HashSet<Integer>();
            var materials = new java.util.HashSet<Integer>();
            for (var info : stock) {
                var entry = ShopGoodsBuilder.fromShopInfo(info, 1, 0).build();
                int slot = entry.getGoodsId();
                assertTrue(slots.add(slot), "duplicate display slot " + slot);
                int item = entry.getGoodsItem().getItemId();
                assertTrue(item >= 200103 && item <= 200129);
                assertTrue(materials.add(item));
                assertNotEquals(info.getGoodsId(), slot);
                // ShopGoodsExcelConfigData 7.2 sheet 4 only.
                assertTrue(
                        (slot >= 202001 && slot <= 202005)
                                || (slot >= 601101 && slot <= 601105)
                                || (slot >= 703101 && slot <= 703105)
                                || (slot >= 801101 && slot <= 801105)
                                || (slot >= 902006 && slot <= 902010)
                                || (slot >= 1004201 && slot <= 1004205));
                assertEquals(1, entry.getGoodsItem().getCount());
                assertEquals(0, entry.getBuyLimit());
                assertEquals(0, entry.getBoughtNum());
                assertEquals(9_999, entry.getSingleLimit());
                assertEquals(9_999, readVarints(entry.toByteArray()).get(14));
                assertEquals(1, entry.getCostItemListCount());
                assertEquals(201, entry.getCostItemList(0).getItemId());
                assertEquals(10_000, entry.getCostItemList(0).getCount());
            }
            assertEquals(27, materials.size());
        }
    }

    @Test
    void advertisesRemainingPacksOnThe73Wire() throws Exception {
        var goods = ShopGoodsBuilder.fromShopInfo(stardustGoods(), 27, 0).build();
        var fields = readVarints(goods.toByteArray());
        assertEquals(30, fields.get(4), "period limit");
        assertEquals(27, fields.get(10), "packs already exchanged");
        assertEquals(3, fields.get(14), "maximum for the next exchange");
        assertEquals(3, goods.getGoodsItem().getCount(), "materials in one pack");
    }

    @Test
    void buysTheAdvertisedPacksAndReturnsPurchaseQuantityAndUpdatedStock() throws Exception {
        var player =
                new Player() {
                    @Override
                    public void save() {}

                    @Override
                    public void sendPacket(BasePacket packet) {}
                };
        var session = new RecordingSession(serverWith(stardustGoods()));
        session.setPlayer(player);
        var inventory = player.getInventory();
        var items = GameData.getItemDataMap();
        var oldStardust = items.putIfAbsent(STARDUST_ID, material(STARDUST_ID));
        var oldMaterial = items.putIfAbsent(MATERIAL_ID, material(MATERIAL_ID));
        try {
            assertTrue(inventory.addItem(STARDUST_ID, 200));
            player.addShopLimit(GOODS_ID, 27, Utils.getCurrentSeconds() + 86400);

            var rejected = exchange(session, 4);
            assertEquals(Retcode.RET_SHOP_BATCH_BUY_COUNT_LIMIT.getNumber(), rejected.getRetcode());
            assertEquals(200, inventory.getFirstItem(STARDUST_ID).getCount());
            assertNull(inventory.getFirstItem(MATERIAL_ID));
            assertEquals(27, player.getGoodsLimit(GOODS_ID).getHasBoughtInPeriod());

            var accepted = exchange(session, 3);
            assertEquals(Retcode.RET_SUCC.getNumber(), accepted.getRetcode());
            assertEquals(3, accepted.getBuyCount());
            assertEquals(185, inventory.getFirstItem(STARDUST_ID).getCount());
            assertEquals(9, inventory.getFirstItem(MATERIAL_ID).getCount());
            assertEquals(30, player.getGoodsLimit(GOODS_ID).getHasBoughtInPeriod());
            var updated = accepted.getGoodsList(0);
            assertEquals(30, updated.getBuyLimit());
            assertEquals(30, updated.getBoughtNum());
            assertEquals(0, updated.getSingleLimit());
        } finally {
            if (oldMaterial == null) items.remove(MATERIAL_ID);
            if (oldStardust == null) items.remove(STARDUST_ID);
        }
    }

    @Test
    void paimonExchangeKeepsTheResinSlotUniqueAndDoesNotSellAcquaintFates() throws Exception {
        for (String file : List.of("data/Shop.json", "src/main/resources/defaults/data/Shop.json")) {
            var shops = JsonUtils.decode(java.nio.file.Files.readString(java.nio.file.Path.of(file)),
                    ShopTable[].class);
            var exchange = java.util.Arrays.stream(shops).filter(s -> s.getShopId() == 1001)
                    .findFirst().orElseThrow().getItems();
            var slots = new java.util.HashSet<Integer>();
            for (var good : exchange) {
                assertTrue(slots.add(good.getClientGoodsId()), file + " slot " + good.getClientGoodsId());
                assertNotEquals(224, good.getGoodsItem().getId(), file);
                assertFalse(good.isFateExchange(), file);
            }
            var resin = exchange.stream().filter(g -> g.getClientGoodsId() == 102004)
                    .findFirst().orElseThrow();
            assertEquals(107009, resin.getGoodsItem().getId());
            assertEquals(221, resin.getCostItemList().getFirst().getId());
            assertEquals(25, resin.getCostItemList().getFirst().getCount());
        }
    }

    @Test
    void resinAndFateShopsPayForTheExactQuantityAndReturnTheSameSlot() throws Exception {
        ShopTable[] shops;
        try (var stream = getClass().getResourceAsStream("/defaults/data/Shop.json")) {
            assertNotNull(stream);
            shops = JsonUtils.decode(new String(stream.readAllBytes(),
                    java.nio.charset.StandardCharsets.UTF_8), ShopTable[].class);
        }
        int tested = 0;
        var prices = Map.of(113021, 5, 105006, 10, 105005, 15, 104319, 25, 104300, 100, 223, 3);
        var slots = new java.util.HashSet<Integer>();
        var offers = new java.util.HashSet<Integer>();
        for (var shop : shops) {
            int type = shop.getShopId();
            if (type != 1001 && type != 902) continue;
            for (var goods : shop.getItems()) {
                int item = goods.getGoodsItem().getId();
                boolean fate = goods.isFateExchange();
                if (type == 1001) {
                    assertFalse(fate, "Acquaint Fate offers belong only to Gift Shop");
                    assertNotEquals(104300, item);
                    if (item != 107009) continue;
                }
                assertTrue(goods.isBulkExchange());
                int currency = fate ? 224 : 221;
                int unit = goods.getCostItemList().getFirst().getCount();
                int size = goods.getGoodsItem().getCount();
                if (fate) {
                    assertEquals(902, type);
                    assertTrue(slots.add(goods.getClientGoodsId()));
                    assertTrue(offers.add(item));
                    assertEquals(item == 223 ? 5 : 1, size);
                    assertEquals(0, goods.getBuyLimit());
                    assertEquals(1, goods.getCostItemList().size());
                    assertEquals(224, goods.getCostItemList().getFirst().getId());
                    assertEquals(prices.get(item) * size, unit);
                    assertEquals(0, goods.getSecondarySheetId());
                }
                int qty = !fate ? 76 : List.of(2, 3, 7, 13, 17, 37).get(offers.size() - 1);
                var server = serverWith(goods);
                server.getShopSystem().getShopData().put(type, shop.getItems());
                var session = new RecordingSession(server);
                var player = new Player() {
                    @Override public void save() {}
                    @Override public void sendPacket(BasePacket packet) {}
                };
                session.setPlayer(player);
                var items = GameData.getItemDataMap();
                var oldCurrency = items.putIfAbsent(currency, material(currency));
                var oldItem = items.putIfAbsent(item, material(item));
                try {
                    var bag = player.getInventory();
                    var offer = ShopGoodsBuilder.fromShopInfo(goods, 1, 0).build();
                    assertEquals(9999 / size, offer.getSingleLimit());
                    assertEquals(0, offer.getBuyLimit());
                    if (fate) {
                        var fields = readVarints(offer.toByteArray());
                        assertFalse(fields.containsKey(4));
                        assertEquals(9999 / size, fields.get(14));
                    }
                    assertEquals(size, offer.getGoodsItem().getCount());
                    assertEquals(unit, offer.getCostItemList(0).getCount());
                    assertEquals(0, offer.getBoughtNum());
                    var req = BuyGoodsReq.newBuilder().setShopType(type).setGoods(offer).setBuyCount(qty).build();
                    if (item == 223) {
                        var single = req.toBuilder().setBuyCount(1).build();
                        assertEquals(15, unit);
                        assertTrue(bag.addItem(224, 14));
                        new HandlerBuyGoodsReq().handle(session, new byte[0], single.toByteArray());
                        assertNotEquals(0, BuyGoodsRsp.parseFrom(session.reply.getData()).getRetcode());
                        assertEquals(14, bag.getItemCountById(224));
                        assertEquals(0, bag.getItemCountById(223));
                        assertTrue(bag.addItem(224, 1));
                        new HandlerBuyGoodsReq().handle(session, new byte[0], single.toByteArray());
                        assertEquals(0, BuyGoodsRsp.parseFrom(session.reply.getData()).getRetcode());
                        assertEquals(0, bag.getItemCountById(224));
                        assertEquals(5, bag.getItemCountById(223));
                    }
                    int initial = bag.getItemCountById(item);
                    assertTrue(bag.addItem(currency, qty * unit + 1));
                    new HandlerBuyGoodsReq().handle(session, new byte[0], req.toByteArray());
                    var rsp = BuyGoodsRsp.parseFrom(session.reply.getData());
                    assertEquals(0, rsp.getRetcode());
                    assertEquals(initial + qty * size, bag.getItemCountById(item));
                    assertEquals(1, bag.getItemCountById(currency));
                    assertEquals(offer, rsp.getGoodsList(0));
                    new HandlerBuyGoodsReq().handle(session, new byte[0], req.toByteArray());
                    assertNotEquals(0, BuyGoodsRsp.parseFrom(session.reply.getData()).getRetcode());
                    assertEquals(initial + qty * size, bag.getItemCountById(item));
                    assertEquals(1, bag.getItemCountById(currency));
                    var oversized = req.toBuilder().setBuyCount(9999 / size + 1).build();
                    new HandlerBuyGoodsReq().handle(session, new byte[0], oversized.toByteArray());
                    assertEquals(Retcode.RET_SHOP_BATCH_BUY_COUNT_LIMIT.getNumber(),
                            BuyGoodsRsp.parseFrom(session.reply.getData()).getRetcode());
                    assertEquals(1, bag.getItemCountById(currency));
                    tested++;
                } finally {
                    if (oldCurrency == null) items.remove(currency);
                    if (oldItem == null) items.remove(item);
                }
            }
        }
        assertEquals(prices.keySet(), offers);
        assertEquals(7, tested);
    }

    @Test
    void soldOutOutfitsKeepTheirPurchaseLimitWithoutTheStellaWarning() throws Exception {
        try (var stream = getClass().getResourceAsStream("/defaults/data/Shop.json")) {
            assertNotNull(stream);
            var shops = JsonUtils.decode(new String(stream.readAllBytes(),
                    java.nio.charset.StandardCharsets.UTF_8), ShopTable[].class);
            var outfits = java.util.Arrays.stream(shops).filter(x -> x.getShopId() == 1052)
                    .findFirst().orElseThrow().getItems();
            assertFalse(outfits.isEmpty());
            for (var item : outfits) {
                var available = ShopGoodsBuilder.fromShopInfo(item, 0, 0).build();
                assertEquals(1, item.getBuyLimit());
                var fields = readVarints(available.toByteArray());
                for (int field : List.of(2, 4, 10, 14, 275)) assertFalse(fields.containsKey(field));
                assertEquals(0, available.getSingleLimit());
                assertEquals(1, available.getGoodsItem().getCount());
                assertEquals(item.getHcoin(), available.getHcoin());
                assertEquals(0, available.getBoughtNum());
                var owned = ShopGoodsBuilder.fromShopInfo(item, 1, 0).build();
                assertEquals(1, owned.getBuyLimit());
                assertEquals(1, owned.getBoughtNum());
                assertEquals(0, owned.getSingleLimit());
                assertFalse(readVarints(owned.toByteArray()).containsKey(275));
                assertEquals(available.getCostItemListList(), owned.getCostItemListList());
            }
        }
        var locked = stardustGoods();
        locked.setDisableType(2);
        assertEquals(2, ShopGoodsBuilder.fromShopInfo(locked, 30, 0).getDisableType());
    }

    private static ShopInfo stardustGoods() {
        return JsonUtils.decode(
                """
                {"goodsId":102578,"goodsItem":{"id":112125,"count":3},
                 "costItemList":[{"id":222,"count":5}],"buyLimit":30,
                 "refreshType":"SHOP_REFRESH_MONTHLY","shopRefreshParam":1}
                """,
                ShopInfo.class);
    }

    private static ItemData material(int id) {
        return JsonUtils.decode(
                """
                {"id":%d,"itemType":"ITEM_MATERIAL","materialType":"MATERIAL_NONE","stackLimit":9999}
                """
                        .formatted(id),
                ItemData.class);
    }

    private static BuyGoodsRsp exchange(RecordingSession session, int quantity) throws Exception {
        var request =
                BuyGoodsReq.newBuilder()
                        .setShopType(SHOP_TYPE)
                        .setGoods(ShopGoodsBuilder.fromShopInfo(stardustGoods(), 27, 0))
                        .setBuyCount(quantity)
                        .build();
        session.reply = null;
        new HandlerBuyGoodsReq().handle(session, new byte[0], request.toByteArray());
        assertNotNull(session.reply);
        return BuyGoodsRsp.parseFrom(session.reply.getData());
    }

    private static Map<Integer, Integer> readVarints(byte[] payload) throws Exception {
        var fields = new HashMap<Integer, Integer>();
        var input = CodedInputStream.newInstance(payload);
        for (int tag; (tag = input.readTag()) != 0; ) {
            if (WireFormat.getTagWireType(tag) == WireFormat.WIRETYPE_VARINT) {
                fields.put(WireFormat.getTagFieldNumber(tag), input.readUInt32());
            } else {
                input.skipField(tag);
            }
        }
        return fields;
    }

    private static GameServer serverWith(ShopInfo goods) throws Exception {
        var unsafe = Unsafe.class.getDeclaredField("theUnsafe");
        unsafe.setAccessible(true);
        var server = (GameServer) ((Unsafe) unsafe.get(null)).allocateInstance(GameServer.class);
        var shop = new ShopSystem(server);
        shop.getShopData().put(SHOP_TYPE, List.of(goods));
        var field = GameServer.class.getDeclaredField("shopSystem");
        field.setAccessible(true);
        field.set(server, shop);
        return server;
    }

    private static final class RecordingSession extends GameSession {
        private BasePacket reply;

        private RecordingSession(GameServer server) {
            super(server);
        }

        @Override
        public void send(BasePacket packet) {
            if (packet.getOpcode() == PacketOpcodes.BuyGoodsRsp) reply = packet;
        }
    }
}
