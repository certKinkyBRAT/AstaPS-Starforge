package emu.grasscutter.game.combine;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.data.*;
import emu.grasscutter.data.common.ItemParamData;
import emu.grasscutter.data.excels.CombineData;
import emu.grasscutter.game.inventory.ArtifactBonusMaterials;
import emu.grasscutter.game.inventory.GameItem;
import emu.grasscutter.game.inventory.ItemType;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.ActionReason;
import emu.grasscutter.game.quest.LiyuePerfumeQuestSupport;
import emu.grasscutter.game.systems.ReliquarySystem;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.server.game.*;
import emu.grasscutter.server.packet.send.*;
import it.unimi.dsi.fastutil.ints.*;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import java.util.random.RandomGenerator;
import java.util.stream.Collectors;

public class CombineManger extends BaseGameSystem {
    private static final Int2ObjectMap<List<Integer>> reliquaryDecomposeData =
            new Int2ObjectOpenHashMap<>();

    public CombineManger(GameServer server) {
        super(server);
    }

    public static void initialize() {
        try {
            DataLoader.loadList("ReliquaryDecompose.json", ReliquaryDecomposeEntry.class)
                    .forEach(entry -> {
                        reliquaryDecomposeData.put(entry.getConfigId(), entry.getItems());
                    });
            Grasscutter.getLogger()
                    .debug("Loaded {} reliquary decompose entries.", reliquaryDecomposeData.size());
        } catch (Exception ex) {
            Grasscutter.getLogger().error("Unable to load reliquary decompose data.", ex);
        }
    }

    /** Unlock all combine recipes for private server convenience. */
    public void onPlayerLogin(Player player) {
        for (CombineData data : GameData.getCombineDataMap().values()) {
            player.getUnlockedCombines().add(data.getCombineId());
        }
        Grasscutter.getLogger()
                .debug(
                        "Unlocked {} combine recipes for player {}.",
                        player.getUnlockedCombines().size(),
                        player.getUid());
        LiyuePerfumeQuestSupport.sendFormulas(player);
    }

    public boolean unlockCombineDiagram(Player player, int combineId) {
        if (!player.getUnlockedCombines().add(combineId)) {
            return false;
        }
        player.sendPacket(new PacketCombineFormulaDataNotify(combineId));
        return true;
    }

    static int affordableUpgrades(int owned, int mora, int fee) {
        return fee == 0 ? owned / 5 : Math.min(owned / 5, mora / fee);
    }

    public CombineResult combineItem(Player player, int cid, int count) {
        Grasscutter.getLogger()
                .debug(
                        "Combine request from uid {}: combineId={}, count={}",
                        player.getUid(),
                        cid,
                        count);

        if (count <= 0) {
            player.sendPacket(new PacketCombineRsp(Retcode.RET_COMBINE_COUNT_TOO_LARGE_VALUE));
            return null;
        }

        CombineData combineData = GameData.getCombineDataMap().get(cid);
        if (combineData == null) {
            Grasscutter.getLogger().warn("Unknown combineId {} for uid {}", cid, player.getUid());
            player.sendPacket(new PacketCombineRsp());
            return null;
        }

        if (combineData.getPlayerLevel() > player.getLevel()) {
            player.sendPacket(new PacketCombineRsp(Retcode.RET_PLAYER_LEVEL_LESS_THAN_VALUE));
            return null;
        }

        if (!player.getUnlockedCombines().contains(cid)) {
            player.getUnlockedCombines().add(cid);
        }

        if (combineData.isFiveToOne()) {
            var input = combineData.getMaterialItems().getFirst();
            int owned = player.getInventory().getItemCountById(input.getId());
            int fee = combineData.getScoinCost();
            int max = affordableUpgrades(owned, player.getMora(), fee);
            if (count > max) {
                player.sendPacket(new PacketCombineRsp(Retcode.RET_ITEM_EXCEED_LIMIT_VALUE));
                player.sendPacket(new emu.grasscutter.server.packet.send.PacketShowCommonTipsNotify(
                        "Crafting • 5 materials per upgrade",
                        "You can craft " + max + ". You have " + owned + " materials.\n"
                                + count + " need " + (5L * count) + " materials and "
                                + (long) fee * count + " Mora. Nothing spent.", 6));
                return null;
            }
        }

        List<ItemParamData> material = buildMaterialCost(combineData);

        long total = (long) combineData.getResultItemCount() * count;
        var output = GameData.getItemDataMap().get(combineData.getResultItemId());
        if (total <= 0 || total > Integer.MAX_VALUE || output == null) {
            player.sendPacket(new PacketCombineRsp(Retcode.RET_COMBINE_COUNT_TOO_LARGE_VALUE));
            return null;
        }
        int resultCount = (int) total;
        // 产物能完整入包后才扣材料。
        var granted =
                player.getInventory()
                        .addItems(
                                List.of(new GameItem(output, resultCount)),
                                ActionReason.Combine,
                                emu.grasscutter.game.inventory.InventoryAddPolicy.ALL_OR_NOTHING,
                                () ->
                                        player.getInventory()
                                                .payItems(material, count, ActionReason.Combine),
                                () -> {});
        if (!granted.allAccepted()) {
            player.sendPacket(new PacketCombineRsp(Retcode.RET_ITEM_EXCEED_LIMIT_VALUE));
            return null;
        }

        Grasscutter.getLogger()
                .debug(
                        "Combine success for uid {}: combineId={}, resultItem={} x{}",
                        player.getUid(),
                        cid,
                        combineData.getResultItemId(),
                        resultCount);

        CombineResult result = new CombineResult();
        result.setMaterial(scaleItems(material, count));
        result.setResult(List.of(new ItemParamData(combineData.getResultItemId(), resultCount)));
        result.setExtra(List.of());
        result.setBack(List.of());

        return result;
    }

    private static List<ItemParamData> buildMaterialCost(CombineData combineData) {
        List<ItemParamData> material = new ArrayList<>(combineData.getMaterialItems());
        if (combineData.getScoinCost() > 0) {
            material.add(new ItemParamData(202, combineData.getScoinCost()));
        }
        return material;
    }

    private static List<ItemParamData> scaleItems(List<ItemParamData> items, int count) {
        return items.stream()
                .map(item -> new ItemParamData(item.getId(), item.getCount() * count))
                .collect(Collectors.toList());
    }

    public void decomposeReliquaries(
            Player player, int configId, int count, List<Long> input) {
        List<Integer> possibleDrops = reliquaryDecomposeData.get(configId);
        if (possibleDrops == null
                || possibleDrops.isEmpty()
                || count <= 0
                || input.size() != count * 3L
                || new HashSet<>(input).size() != input.size()) {
            player.sendPacket(
                    new PacketReliquaryDecomposeRsp(Retcode.RET_RELIQUARY_DECOMPOSE_PARAM_ERROR));
            return;
        }

        var inventory = player.getInventory();
        synchronized (inventory) {
            for (long guid : input) {
                var relic = inventory.getItemByGuid(guid);
                if (relic == null
                        || relic.getItemType() != ItemType.ITEM_RELIQUARY
                        || relic.getItemData().getRankLevel() != 5
                        || !relic.isDestroyable()
                        || ReliquarySystem.pending(player, relic)) {
                    player.sendPacket(new PacketReliquaryDecomposeRsp(
                            Retcode.RET_RELIQUARY_DECOMPOSE_PARAM_ERROR));
                    return;
                }
            }

            var rewards = rollStrongboxes(possibleDrops, count, ThreadLocalRandom.current());
            var bonuses = rewards.subList(count, rewards.size());
            // Spending three artifacts frees room for each result even when the bag is full.
            var tab = inventory.getInventoryTab(ItemType.ITEM_RELIQUARY);
            if (tab.getSize() - input.size() + count > tab.getMaxCapacity()
                    || !inventory.canAcceptMaterials(bonuses)) {
                player.sendPacket(new PacketReliquaryDecomposeRsp(Retcode.RET_ITEM_EXCEED_LIMIT));
                return;
            }
            for (long guid : input) {
                if (!inventory.removeItem(guid)) {
                    player.sendPacket(new PacketReliquaryDecomposeRsp(
                            Retcode.RET_RELIQUARY_DECOMPOSE_PARAM_ERROR));
                    return;
                }
            }
            if (!inventory.addItems(rewards).allAccepted()) {
                player.sendPacket(new PacketReliquaryDecomposeRsp(Retcode.RET_ITEM_EXCEED_LIMIT));
                return;
            }
            if (!bonuses.isEmpty()) {
                player.sendPacket(new PacketItemAddHintNotify(bonuses, ActionReason.Combine));
            }
            player.sendPacket(new PacketReliquaryDecomposeRsp(
                    rewards.subList(0, count).stream().map(GameItem::getGuid).toList()));
        }
    }

    /** The Strongbox response takes only artifact GUIDs. Stacked materials follow the artifacts. */
    static List<GameItem> rollStrongboxes(
            List<Integer> possibleDrops, int count, RandomGenerator random) {
        List<GameItem> rewards = new ArrayList<>(count + 2);
        for (int i = 0; i < count; i++) {
            var artifact = new GameItem(possibleDrops.get(random.nextInt(possibleDrops.size())));
            artifact.rollDomainStartingStats();
            rewards.add(artifact);
        }
        ArtifactBonusMaterials.reroll(rewards, count, random);
        return rewards;
    }
}
