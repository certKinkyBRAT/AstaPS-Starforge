package emu.grasscutter.game.shop;

import emu.grasscutter.data.common.ItemParamData;
import emu.grasscutter.data.excels.ShopGoodsData;
import java.util.*;
import lombok.*;

public class ShopInfo {
    @Getter @Setter private int goodsId = 0;
    private int clientGoodsId;
    @Getter @Setter private ItemParamData goodsItem;
    @Getter @Setter private int scoin = 0;
    @Getter @Setter private List<ItemParamData> costItemList;
    @Getter @Setter private int boughtNum = 0;
    @Getter @Setter private int buyLimit = 0;
    @Getter @Setter private int beginTime = 0;
    @Getter @Setter private int endTime = 1924992000;
    @Getter @Setter private int minLevel = 0;
    @Getter @Setter private int maxLevel = 61;
    @Getter @Setter private List<Integer> preGoodsIdList = new ArrayList<>();
    @Getter @Setter private int mcoin = 0;
    @Getter @Setter private int hcoin = 0;
    @Getter @Setter private int disableType = 0;
    @Getter @Setter private int secondarySheetId = 0;

    private String refreshType;
    @Setter private transient ShopRefreshType shopRefreshType;
    @Getter @Setter private int shopRefreshParam;

    public ShopInfo() {
        // Gson, and the goods the server builds itself
    }

    /**
     * Tabbed shops look up the sheet by goods ID in the client's ShopGoods table.
     * A display slot is local to the requested shop. Keep goodsId for saved stock
     * so using a slot from another shop never changes that shop's purchase limits.
     */
    public int getClientGoodsId() {
        return clientGoodsId > 0 ? clientGoodsId : goodsId;
    }

    /** The display rows have client-side defaults which are unrelated to our stock. */
    public boolean isBulkExchange() {
        if (buyLimit != 0 || goodsItem == null) return false;
        int count = goodsItem.getCount();
        if (count == 1) {
            return (goodsItem.getId() == 107009 && clientGoodsId == 102004)
                    || (goodsId >= 103140 && goodsId <= 103145 && clientGoodsId >= 203001
                            && clientGoodsId <= 203006);
        }
        // The Gift Shop confirmation dialog can omit the quantity picker.
        // Separate rows let a single purchase deliver five or ten of the same item.
        int slot = goodsId - 103146;
        return slot >= 0 && slot < 12 && clientGoodsId == 302001 + slot
                && count == (slot < 6 ? 5 : 10);
    }

    /** Limit the number of items delivered, including every unit in a pack. */
    public int bulkOrderLimit() {
        return 9_999 / goodsItem.getCount();
    }

    public boolean isUnlimitedRefinementMaterial() {
        return buyLimit == 0
                && clientGoodsId > 0
                && goodsId >= 202103
                && goodsId <= 202129
                && goodsItem.getId() == goodsId - 2000
                && goodsItem.getCount() == 1;
    }

    public ShopInfo(ShopGoodsData sgd) {
        this.goodsId = sgd.getGoodsId();
        this.goodsItem = new ItemParamData(sgd.getItemId(), sgd.getItemCount());
        this.scoin = sgd.getCostScoin();
        this.mcoin = sgd.getCostMcoin();
        this.hcoin = sgd.getCostHcoin();
        this.buyLimit = sgd.getBuyLimit();

        this.minLevel = sgd.getMinPlayerLevel();
        this.maxLevel = sgd.getMaxPlayerLevel();
        var costItems = sgd.getCostItems();
        this.costItemList =
                costItems == null
                        ? new ArrayList<>()
                        : costItems.stream()
                                .filter(x -> x != null && x.getId() != 0)
                                .map(x -> new ItemParamData(x.getId(), x.getCount()))
                                .toList();
        this.secondarySheetId = sgd.getSubTabId();
        this.shopRefreshType = sgd.getRefreshType();
        this.shopRefreshParam = sgd.getRefreshParam();
    }

    public ShopRefreshType getShopRefreshType() {
        if (refreshType == null) return ShopRefreshType.NONE;
        return switch (refreshType) {
            case "SHOP_REFRESH_DAILY" -> ShopInfo.ShopRefreshType.SHOP_REFRESH_DAILY;
            case "SHOP_REFRESH_WEEKLY" -> ShopInfo.ShopRefreshType.SHOP_REFRESH_WEEKLY;
            case "SHOP_REFRESH_MONTHLY" -> ShopInfo.ShopRefreshType.SHOP_REFRESH_MONTHLY;
            default -> ShopInfo.ShopRefreshType.NONE;
        };
    }

    private boolean evaluateVirtualCost(ItemParamData item) {
        return switch (item.getId()) {
            case 201 -> {
                this.hcoin += item.getCount();
                yield true;
            }
            case 203 -> {
                this.mcoin += item.getCount();
                yield true;
            }
            default -> false;
        };
    }

    public void removeVirtualCosts() {
        if (this.costItemList != null)
            this.costItemList.removeIf(item -> evaluateVirtualCost(item));
    }

    public enum ShopRefreshType {
        NONE(0),
        SHOP_REFRESH_DAILY(1),
        SHOP_REFRESH_WEEKLY(2),
        SHOP_REFRESH_MONTHLY(3);

        private final int value;

        ShopRefreshType(int value) {
            this.value = value;
        }

        public int value() {
            return value;
        }
    }
}
