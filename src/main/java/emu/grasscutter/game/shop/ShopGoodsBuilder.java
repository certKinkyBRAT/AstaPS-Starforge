package emu.grasscutter.game.shop;

import emu.grasscutter.net.proto.ItemParamOuterClass.ItemParam;
import emu.grasscutter.net.proto.ShopGoodsOuterClass.ShopGoods;
import java.util.stream.Collectors;

/** Builds client ShopGoods payloads from server ShopInfo. */
public final class ShopGoodsBuilder {
    private ShopGoodsBuilder() {}

    public static ShopGoods.Builder fromShopInfo(
            ShopInfo info, int boughtNum, int nextRefreshTime) {
        int buyLimit = info.getBuyLimit();
        int bought = boughtNum;
        if (buyLimit > 0) {
            bought = Math.min(Math.max(0, bought), buyLimit);
        } else {
            bought = Math.max(0, bought);
        }
        int singleLimit = buyLimit > 0 ? buyLimit - bought : 0;
        if (info.isUnlimitedRefinementMaterial() || info.isBulkExchange()) {
            singleLimit = info.bulkOrderLimit();
            bought = 0;
        }
        // Unpurchased outfits have no stock history. Let the client use its own
        // one-time outfit metadata instead of sending exchange quantity overrides.
        // The original ShopInfo still enforces one purchase on the server.
        boolean availableOutfit = info.isOutfit() && bought == 0;
        if (availableOutfit) {
            buyLimit = 0;
            singleLimit = 0;
        }
        int disableType = info.getDisableType();

        ShopGoods.Builder goods =
                ShopGoods.newBuilder()
                        .setGoodsId(info.getClientGoodsId())
                        .setGoodsItem(
                                ItemParam.newBuilder()
                                        .setItemId(info.getGoodsItem().getId())
                                        .setCount(info.getGoodsItem().getCount())
                                        .build())
                        .setHcoin(info.getHcoin())
                        .setMcoin(info.getMcoin())
                        .setBuyLimit(buyLimit)
                        .setSingleLimit(singleLimit)
                        .setBeginTime(info.getBeginTime())
                        .setEndTime(info.getEndTime())
                        .setMinLevel(availableOutfit ? 0 : info.getMinLevel())
                        .setMaxLevel(info.getMaxLevel())
                        .setDisableType(disableType)
                        .setBoughtNum(bought)
                        .setNextRefreshTime(nextRefreshTime);

        if (info.getCostItemList() != null) {
            goods.addAllCostItemList(
                    info.getCostItemList().stream()
                            .map(x ->
                                    ItemParam.newBuilder()
                                            .setItemId(x.getId())
                                            .setCount(x.getCount())
                                            .build())
                            .collect(Collectors.toList()));
        }

        // 7.3 interprets the separate scoin field as a second Genesis Crystal price.
        // Advertise Mora only as item 202.
        addCurrencyCost(goods, 202, info.getScoin());
        addCurrencyCost(goods, 201, info.getHcoin());
        addCurrencyCost(goods, 203, info.getMcoin());
        // pre_goods_id_list is unnamed (PreGoodsIdList) and unplaced in 7.1.
        if (info.getPreGoodsIdList() != null && !info.getPreGoodsIdList().isEmpty()) {
            goods.addAllPreGoodsIdList(info.getPreGoodsIdList());
        }

        return goods;
    }

    private static void addCurrencyCost(ShopGoods.Builder goods, int itemId, int count) {
        if (count <= 0) return;
        goods.addCostItemList(ItemParam.newBuilder().setItemId(itemId).setCount(count).build());
    }
}
