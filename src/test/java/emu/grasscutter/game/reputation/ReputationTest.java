package emu.grasscutter.game.reputation;

import static emu.grasscutter.game.reputation.ReputationBoard.*;
import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.common.ItemParamData;
import emu.grasscutter.data.excels.*;
import emu.grasscutter.data.excels.monster.MonsterData;
import emu.grasscutter.game.entity.*;
import emu.grasscutter.game.inventory.*;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.ActionReason;
import emu.grasscutter.game.props.SceneType;
import emu.grasscutter.game.quest.GameMainQuest;
import emu.grasscutter.game.world.*;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.utils.JsonUtils;
import emu.grasscutter.utils.ProtoWire;
import java.time.LocalDateTime;
import java.util.*;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
class ReputationTest {
    private final Map<String, Integer> state = new HashMap<>();
    private final Map<Integer, RewardData> oldRewards = new HashMap<>();
    private final Map<Integer, ItemData> oldItems = new HashMap<>();
    private final List<BasePacket> sent = new ArrayList<>();
    private BasePacket last;
    private int charges, grants;
    private boolean reject;
    private final Player player =
            new Player() {
                private final Reputation testReputation = new Reputation(this, state);

                @Override
                public Reputation getReputation() {
                    return testReputation;
                }

                final Inventory inventory =
                        new Inventory(this) {
                            @Override
                            public boolean payItem(int id, int count) {
                                charges++;
                                return true;
                            }

                            @Override
                            public InventoryAddResult addItems(
                                    Collection<GameItem> items,
                                    ActionReason reason,
                                    InventoryAddPolicy policy,
                                    BooleanSupplier authorize,
                                    Runnable confirm) {
                                if (reject || !authorize.getAsBoolean())
                                    return InventoryAddResult.rejected(
                                            items, InventoryAddResult.Status.CAPACITY_FULL);
                                confirm.run();
                                grants++;
                                return new InventoryAddResult(
                                        items.stream()
                                                .map(i ->
                                                        new InventoryAddResult.Entry(
                                                                i.getItemId(),
                                                                i.getCount(),
                                                                i.getCount(),
                                                                InventoryAddResult.Status.ADDED))
                                                .toList());
                            }
                        };

                @Override
                public Inventory getInventory() {
                    return inventory;
                }

                @Override
                public void save() {}

                @Override
                public void dropMessage(Object message) {
                    fail("Unexpected reputation chat: " + message);
                }

                @Override
                public void sendPacket(BasePacket packet) {
                    sent.add(packet);
                    last = packet;
                }
            };

    @BeforeEach
    void setup() {
        for (int id : new int[] {202, 990888})
            oldItems.put(
                    id,
                    GameData.getItemDataMap()
                            .put(
                                    id,
                                    new Gson()
                                            .fromJson(
                                                    "{id:"
                                                            + id
                                                            + ",itemType:'ITEM_MATERIAL',stackLimit:99999}",
                                                    ItemData.class)));
        for (var b : all()) {
            if (b.token() > 0) {
                for (int i = 0; i <= 3; i++)
                    install(
                            b.jobReward(i),
                            List.of(
                                    new ItemParamData(b.token(), i == 0 ? 80 : 200),
                                    new ItemParamData(202, 1)));
            }
            for (int i = 1; i <= b.last(); i++)
                if (b.reward(i) > 0) install(b.reward(i), List.of(new ItemParamData(990888, 1)));
        }
    }

    private void install(int id, List<ItemParamData> items) {
        var row = new RewardData();
        row.rewardId = id;
        row.rewardItemList = items;
        oldRewards.put(id, GameData.getRewardDataMap().put(id, row));
    }

    @AfterEach
    void restore() {
        oldRewards.forEach((id, row) -> {
            if (row == null) GameData.getRewardDataMap().remove(id.intValue());
            else GameData.getRewardDataMap().put(id.intValue(), row);
        });
        oldItems.forEach((id, row) -> {
            if (row == null) GameData.getItemDataMap().remove(id.intValue());
            else GameData.getItemDataMap().put(id.intValue(), row);
        });
    }

    @Test
    void boardReadsAreIndependentAndEveryCityIncludesAllFourSections() {
        for (int id = 1; id <= 5; id++) {
            ReputationPackets.list(player, null, new byte[] {0x50, (byte) id}, true);
            assertEquals(22403, last.getOpcode());
            assertEquals(3, ProtoWire.parse(last.getData()).get(5).size());
            ReputationPackets.list(player, null, new byte[] {0x50, (byte) id}, false);
            assertEquals(23019, last.getOpcode());
            var page = ProtoWire.parse(last.getData());
            assertEquals(List.of(id), ProtoWire.asUint32List(page.get(5)));
            var info = ProtoWire.parse((byte[]) page.get(4).getFirst());
            assertEquals(List.of(1), ProtoWire.asUint32List(info.get(8)));
            for (int tag : new int[] {3, 6, 11, 13})
                assertFalse(ProtoWire.parse((byte[]) info.get(tag).getFirst()).isEmpty());
        }
    }

    @Test
    void completedChaptersPayCityExpOnceAndRejectMixedOrRepeatedClaims() {
        var table = GameData.getReputationQuestDataMap();
        var backup = new HashMap<Integer, ReputationQuestData>();
        var ids = List.of(311, 384, 396);
        try {
            install(2010041, List.of(new ItemParamData(315, 200)));
            for (int id : ids) {
                var row = new Gson().fromJson(
                        "{ParentQuestId:" + id + ",cityId:1,rewardId:2010041}", ReputationQuestData.class);
                backup.put(id, table.put(row.getId(), row));
                player.getQuestManager().getMainQuests().put(id, new GameMainQuest() {
                    @Override
                    public boolean isFinished() {
                        return true;
                    }
                });
            }
            var rep = player.getReputation();
            assertTrue(rep.completedQuests(get(1)).containsAll(ids));
            var before = ProtoWire.parse(ReputationPackets.info(rep, get(1)));
            var quests = ProtoWire.parse((byte[]) before.get(6).getFirst());
            assertEquals(ids, ProtoWire.asUint32List(quests.get(2)));
            assertFalse(quests.containsKey(12));
            assertEquals(0, rep.claimQuests(get(2), ids));
            assertEquals(0, rep.claimQuests(get(1), List.of(311, 311)));
            assertEquals(0, rep.claimQuests(get(1), List.of(311, 9999999)));
            var req = new java.io.ByteArrayOutputStream();
            ProtoWire.writePackedUint32(req, 5, ids);
            ProtoWire.writeUint32(req, 4, 1);
            ReputationPackets.claimQuests(player, null, req.toByteArray());
            assertEquals(5577, last.getOpcode());
            assertEquals(ids, ProtoWire.asUint32List(ProtoWire.parse(last.getData()).get(1)));
            var after = ProtoWire.parse(ReputationPackets.info(rep, get(1)));
            quests = ProtoWire.parse((byte[]) after.get(6).getFirst());
            assertEquals(ids, ProtoWire.asUint32List(quests.get(12)));
            assertEquals(0, rep.claimAvailableQuests(get(1)));
            assertEquals(new Rank(2, 200, 420), rep.rank(get(1)));
            assertEquals(0, rep.claimQuests(get(1), ids));
            assertEquals(0, rep.rank(get(2)).exp());
            assertEquals(0, grants);
        } finally {
            backup.forEach((id, row) -> {
                if (row == null) table.remove(id.intValue());
                else table.put(id.intValue(), row);
            });
        }
    }

    @Test
    void ranksCarryRemaindersAndCapIndependently() {
        assertEquals(13, all().size());
        for (var b : all()) {
            int total = 0;
            for (int level = b.first(); level < b.last(); level++) {
                total += b.next(level);
                assertEquals(level, b.rank(total - 1).level());
                assertEquals(level + 1, b.rank(total).level());
                assertEquals(level + 1 == b.last() ? 0 : 1, b.rank(total + 1).exp());
            }
            assertEquals(new Rank(b.last(), 0, 0), b.rank(total + 100));
        }
    }

    @Test
    void upgradingConnorsSaveAllowsHelenAndGloryWithoutTouchingTheBounty() {
        var board = get(1);
        state.put("week", Reputation.week(LocalDateTime.now()));
        state.put("jobCity", 1);
        state.put("jobSlot", 3);
        state.put("jobRegion", 1);
        state.put("jobDifficulty", 3);
        var rep = new Reputation(player, state);
        assertTrue(rep.accepted(board, 3));
        assertTrue(rep.startRequest(board, 2));
        assertTrue(rep.startRequest(board, 1));
        assertFalse(rep.startRequest(get(2), 1));
        assertFalse(rep.cancel(false));
        assertFalse(rep.deliver());
        assertEquals(0, charges);

        rep = new Reputation(player, new HashMap<>(state));
        var info = ProtoWire.parse(ReputationPackets.info(rep, board));
        assertEquals(List.of(3), ProtoWire.asUint32List(info.get(5)));
        var rows = ProtoWire.parse((byte[]) info.get(11).getFirst()).get(13);
        for (int i = 0; i < 3; i++) {
            var row = ProtoWire.parse((byte[]) rows.get(i));
            assertEquals(List.of(board.requests().get(i).quest()), ProtoWire.asUint32List(row.get(2)));
        }
        rep.questFinished(7070001);
        rep.questFinished(7070001);
        assertTrue(rep.done(board, 2));
        assertFalse(rep.accepted(board, 2));
        assertEquals(3, rep.acceptedCount());
        assertTrue(rep.cancelRequest(board, 1));
        assertTrue(rep.accepted(board, 3));
        assertTrue(rep.startRequest(get(2), 1));
        assertTrue(rep.deliver(get(2), 1));
        assertTrue(rep.deliver(board, 3));
        assertEquals(3, rep.requestCount());
        assertEquals(3, grants);
        assertEquals(2, charges);
        assertEquals(160, rep.rank(board).exp());
        assertEquals(80, rep.rank(get(2)).exp());
        assertEquals(board.hunts().get(2), rep.hunt());
        assertFalse(rep.startRequest(board, 1));
    }

    @Test
    void threeRequestsWorkTogetherOnEveryBoard() {
        for (var board : all()) {
            var rep = new Reputation(player, new HashMap<>());
            for (int slot = 1; slot <= 3; slot++) assertTrue(rep.startRequest(board, slot));
            for (int slot : new int[] {3, 1, 2}) {
                assertTrue(rep.deliver(board, slot));
                assertFalse(rep.deliver(board, slot));
            }
            assertEquals(3, rep.requestCount());
            assertEquals(3, rep.acceptedCount());
        }
    }

    @Test
    void acceptAndCancelUseTheCapturedPacketsEvenWithAnExistingRequest() {
        var world = TestWorld.create(player);
        player.setScene(new TestWorld.TestScene(world, 3, SceneType.SCENE_WORLD));
        player.getPosition().set(new Position(2325.2f, 210f, -888.4f));
        var rep = player.getReputation();
        assertTrue(rep.startRequest(get(1), 3));
        var helen = HexFormat.of().parseHex("200178a608");
        ReputationPackets.request(player, null, helen, false);
        assertEquals(emu.grasscutter.net.packet.PacketOpcodes.AcceptCityReputationRequestRsp, last.getOpcode());
        assertFalse(ProtoWire.parse(last.getData()).containsKey(11));
        ReputationPackets.request(player, null, helen, false);
        assertEquals(List.of(7106), ProtoWire.asUint32List(ProtoWire.parse(last.getData()).get(11)));
        assertTrue(rep.startRequest(get(2), 2));
        ReputationPackets.request(player, null, HexFormat.of().parseHex("200178a508"), false);
        assertEquals(List.of(7108), ProtoWire.asUint32List(ProtoWire.parse(last.getData()).get(11)));
        ReputationPackets.request(player, null, HexFormat.of().parseHex("780158a608"), true);
        assertEquals(emu.grasscutter.net.packet.PacketOpcodes.CancelCityReputationRequestRsp, last.getOpcode());
        assertFalse(rep.accepted(get(1), 2));
        assertTrue(rep.accepted(get(1), 3));
        assertTrue(rep.accepted(get(2), 2));
    }

    @Test
    void pendingRequestsSurviveResetIndividuallyWhileUnfinishedOnesExpire() {
        state.put("week", Reputation.week(LocalDateTime.now()));
        state.put("jobCity", 1);
        state.put("jobSlot", 1);
        state.put("jobDelivered", 1);
        var rep = new Reputation(player, state);
        assertTrue(rep.startRequest(get(1), 2));
        assertTrue(rep.startRequest(get(1), 3));
        reject = true;
        rep.questFinished(7070001);
        state.put("week", 0);
        rep.refresh();
        assertFalse(rep.accepted(get(1), 3));
        assertEquals(0, rep.acceptedCount());
        reject = false;
        assertTrue(rep.deliver(get(1), 2));
        assertTrue(rep.deliver(get(1), 1));
        assertEquals(0, charges);
        assertEquals(2, grants);
        assertEquals(0, rep.acceptedCount());
    }

    @Test
    void jobsShareLimitsButNotCityPoints() {
        var rep = new Reputation(player, state);
        for (int id = 1; id <= 3; id++) {
            var board = get(id);
            assertTrue(rep.startRequest(board, 1));
            assertFalse(rep.startRequest(board, 1));
            assertTrue(rep.deliver());
            assertFalse(rep.deliver());
            assertFalse(rep.startRequest(board, 1));
            state.put("jobRegion", id);
            state.put("jobDifficulty", 1);
            assertFalse(rep.collect());
            state.put("jobDefeated", 1);
            assertTrue(rep.collect());
            assertFalse(rep.collect());
            assertEquals(280, rep.rank(board).exp());
        }
        assertFalse(rep.startRequest(get(4), 1));
        assertEquals(0, rep.rank(get(4)).exp());
        assertEquals(3, charges);
        assertEquals(6, grants);
        assertEquals(3, rep.bountyCount());
        state.put("week", 0);
        rep.refresh();
        assertEquals(0, rep.requestCount());
        assertEquals(0, rep.bountyCount());
        assertEquals(280, rep.rank(get(1)).exp());
        assertTrue(rep.startRequest(get(1), 1));
    }

    @Test
    void rejectedRewardsDoNotConsumeRequestsOrClaims() {
        var rep = new Reputation(player, state);
        assertTrue(rep.startRequest(get(61), 1));
        reject = true;
        assertFalse(rep.deliver());
        assertEquals(0, charges);
        assertFalse(rep.claimed(1, 1));
        assertTrue(rep.claim(1, 1).isEmpty());
        reject = false;
        assertTrue(rep.deliver());
        assertEquals(1, charges);
        assertTrue(rep.claim(1, 2).isEmpty());
        assertEquals(1, rep.claim(1, 1).size());
        var reload = new Reputation(player, new HashMap<>(state));
        assertTrue(reload.claim(1, 1).isEmpty());
        var info = ProtoWire.parse(ReputationPackets.info(reload, get(1)));
        assertEquals(List.of(1), ProtoWire.asUint32List(info.get(14)));
        assertEquals(List.of(1), ProtoWire.asUint32List(info.get(8)));
        assertTrue(reload.claim(6, 1).isEmpty());
    }

    @Test
    void cityHuntsRestoreSearchAndFinalNavigationWithoutExtendingTimers() {
        for (var board : all()) {
            var data = new HashMap<String, Integer>();
            var rep = new Reputation(player, data);
            rep.refresh();
            data.put("jobRegion", board.id());
            data.put("jobDifficulty", 3);
            last = null;
            rep.syncBounty();
            if (!board.city()) {
                assertNull(last);
                continue;
            }
            assertTrue(board.area().contains(board.site()));
            assertEquals(599, last.getOpcode());
            var ongoing = ProtoWire.parse(last.getData());
            assertFalse(ongoing.containsKey(1));
            assertFalse(ongoing.containsKey(3));
            assertFalse(ongoing.containsKey(4));
            assertArrayEquals(board.area().center().toProto().toByteArray(), (byte[]) ongoing.get(5).getFirst());
            var pair = ProtoWire.parse((byte[]) ongoing.get(11).getFirst());
            assertEquals(List.of(board.hunts().get(2).config()), ProtoWire.asUint32List(pair.get(12)));
            assertEquals(List.of(board.hunts().get(2).refresh()), ProtoWire.asUint32List(pair.get(4)));

            int deadline = (int) java.time.Instant.now().getEpochSecond() + 300;
            data.put("jobDeadline", deadline);
            rep = new Reputation(player, data);
            rep.syncBounty();
            ongoing = ProtoWire.parse(last.getData());
            assertEquals(List.of(deadline), ProtoWire.asUint32List(ongoing.get(1)));
            assertEquals(List.of(1), ProtoWire.asUint32List(ongoing.get(3)));
            assertEquals(List.of(1), ProtoWire.asUint32List(ongoing.get(4)));
            assertArrayEquals(board.site().toProto().toByteArray(), (byte[]) ongoing.get(5).getFirst());
            data.put("jobDeadline", 1);
            rep.syncBounty();
            assertEquals(29889, last.getOpcode());
            assertArrayEquals((byte[]) ongoing.get(11).getFirst(),
                    (byte[]) ProtoWire.parse(last.getData()).get(3).getFirst());
            assertNull(rep.hunt());
            last = null;
            rep.syncBounty();
            assertNull(last);
        }
    }

    private static byte[] bountyRequest(Board board, int slot, boolean claim) {
        var job = board.hunts().get(slot - 1);
        var pair = new java.io.ByteArrayOutputStream();
        ProtoWire.writeUint32(pair, 12, job.config());
        ProtoWire.writeUint32(pair, 4, job.refresh());
        var out = new java.io.ByteArrayOutputStream();
        ProtoWire.writeUint32(out, claim ? 3 : 12, board.id());
        ProtoWire.writeBytes(out, claim ? 1 : 15, pair.toByteArray());
        return out.toByteArray();
    }

    @Test
    void onlyMatchingManualClaimPaysAndRefreshesAllThreeOffers() {
        var rep = player.getReputation();
        rep.refresh();
        var city = get(1);
        var claim = bountyRequest(city, 3, true);
        state.put("jobRegion", 1);
        state.put("jobDifficulty", 3);
        assertTrue(ReputationPackets.handle(player, 9219, null, claim));
        assertEquals(0, grants);
        state.put("jobDefeated", 1);
        assertTrue(ReputationPackets.handle(player, 21311, null, bountyRequest(city, 3, false)));
        assertTrue(ReputationPackets.handle(player, 9219, null, bountyRequest(city, 2, true)));
        assertTrue(ReputationPackets.handle(player, 9219, null, bountyRequest(get(2), 3, true)));
        reject = true;
        assertTrue(ReputationPackets.handle(player, 9219, null, claim));
        assertEquals(0, grants);
        assertEquals(0, rep.rank(city).exp());
        assertEquals(1, state.get("jobDefeated"));
        reject = false;
        sent.clear();
        assertTrue(ReputationPackets.handle(player, 9219, new byte[] {1}, claim));
        assertEquals(List.of(28891, 22403), sent.stream().map(BasePacket::getOpcode).toList());
        assertArrayEquals(new byte[] {1}, sent.getFirst().getHeader());
        assertFalse(ProtoWire.parse(sent.getFirst().getData()).containsKey(2));
        var offers = ProtoWire.parse(last.getData());
        assertEquals(3, offers.get(5).size());
        for (int i = 0; i < 3; i++) {
            var row = ProtoWire.parse((byte[]) offers.get(5).get(i));
            assertEquals(List.of(2), ProtoWire.asUint32List(row.get(14)));
            var pair = ProtoWire.parse((byte[]) row.get(9).getFirst());
            assertEquals(List.of(4 + i), ProtoWire.asUint32List(pair.get(4)));
        }
        assertFalse(offers.containsKey(2));
        assertTrue(ReputationPackets.handle(player, 9219, null, claim));
        assertTrue(ReputationPackets.handle(player, 21311, null, bountyRequest(city, 3, false)));
        assertEquals(rotation(1, 1), rep.offersFor(city));
        assertNull(rep.bountyBoard());
        assertEquals(1, grants);
        assertEquals(200, rep.rank(city).exp());
        assertEquals(1, rep.bountyCount());
    }

    @Test
    void bountiesSpawnOnlyAtTheSiteAndCreditExactlyTheirOwnTarget() {
        var world = TestWorld.create(player);
        var scene =
                new Scene(world, TestWorld.sceneData(3, SceneType.SCENE_WORLD)) {
                    @Override
                    public synchronized void addEntity(GameEntity entity) {
                        getEntities().put(entity.getId(), entity);
                    }
                };
        player.setScene(scene);
        player.setSceneLoadState(Player.SceneLoadState.LOADED);
        var rep = player.getReputation();
        for (var b : all()) {
            for (int slot = 1; slot <= 3; slot++) {
                int id = b.hunts().get(slot - 1).monster();
                var previous =
                        GameData.getMonsterDataMap()
                                .put(
                                        id,
                                        JsonUtils.decode(
                                                "{id:" + id + ",hpBase:50,type:MONSTER_ORDINARY}",
                                                MonsterData.class));
                try {
                    int before = grants;
                    var jobState = new HashMap<String, Integer>();
                    rep = new Reputation(player, jobState);
                    assertTrue(rep.startBounty(b, slot));
                    assertFalse(rep.startBounty(b, slot));
                    player.getPosition().set(new Position());
                    rep.tick();
                    assertTrue(scene.getEntities().isEmpty());
                    if (b.city()) {
                        assertEquals(599, last.getOpcode());
                        player.getPosition().set(b.area().center());
                    } else player.getPosition().set(b.site());
                    rep.tick();
                    if (b.city()) {
                        assertEquals(28157, last.getOpcode());
                        var start = ProtoWire.parse(last.getData());
                        assertEquals(List.of(jobState.get("jobDeadline")), ProtoWire.asUint32List(start.get(8)));
                        assertEquals(List.of(1), ProtoWire.asUint32List(start.get(13)));
                        assertArrayEquals(b.site().toProto().toByteArray(), (byte[]) start.get(7).getFirst());
                    }
                    last = null;
                    rep.tick();
                    assertNull(last);
                    assertEquals(1, scene.getEntities().size());
                    var monster = (EntityMonster) scene.getEntities().values().iterator().next();
                    assertEquals(id, monster.getEntityTypeId());
                    rep.killed(
                            new EntityMonster(
                                    scene,
                                    GameData.getMonsterDataMap().get(id),
                                    b.site(),
                                    new Position(),
                                    10));
                    assertEquals(before, grants);
                    assertNull(last);
                    sent.clear();
                    rep.killed(monster);
                    rep.killed(monster);
                    assertEquals(before, grants);
                    assertEquals(0, rep.bountyCount());
                    assertFalse(jobState.containsKey("jobDeadline"));
                    assertEquals(1, jobState.get("jobDefeated"));
                    if (b.city()) {
                        assertEquals(List.of(3285, 22403),
                                sent.stream().map(BasePacket::getOpcode).toList());
                        var success = ProtoWire.parse(sent.getFirst().getData());
                        assertEquals(22403, last.getOpcode());
                        var offers = ProtoWire.parse(last.getData());
                        assertFalse(offers.containsKey(11));
                        var row = ProtoWire.parse((byte[]) offers.get(5).get(slot - 1));
                        assertEquals(List.of(3), ProtoWire.asUint32List(row.get(14)));
                        assertArrayEquals((byte[]) row.get(9).getFirst(), (byte[]) success.get(8).getFirst());
                    } else {
                        assertTrue(sent.isEmpty());
                    }
                    rep = new Reputation(player, new HashMap<>(jobState));
                    last = null;
                    rep.syncBounty();
                    rep.tick();
                    assertNull(last);
                    assertFalse(rep.cancel(true));
                    assertFalse(rep.startBounty(b, slot));
                    assertTrue(rep.collect());
                    assertFalse(rep.collect());
                    assertEquals(before + 1, grants);
                    if (b.city()) assertNotEquals(b.hunts(), rep.offersFor(b).hunts());
                    else assertFalse(rep.startBounty(b, slot));
                    assertEquals(1, rep.bountyCount());
                    scene.getEntities().clear();
                } finally {
                    if (previous == null) GameData.getMonsterDataMap().remove(id);
                    else GameData.getMonsterDataMap().put(id, previous);
                }
            }
        }
    }

    @Test
    void cityBoardsAllowThreeSuccessiveFiveStarBountiesAndKeepTheWeeklyCap() {
        for (int city = 1; city <= 5; city++) {
            state.clear();
            var rep = player.getReputation();
            rep.refresh();
            var seen = new HashSet<Integer>();
            for (int round = 0; round < 3; round++) {
                var board = rep.offersFor(get(city));
                for (var job : board.hunts()) assertTrue(seen.add(job.refresh()));
                assertTrue(board.area().contains(board.site()));
                var hunt = board.hunts().get(2);
                int id = hunt.monster();
                var old = GameData.getMonsterDataMap().put(id, JsonUtils.decode(
                        "{id:" + id + ",hpBase:50,type:MONSTER_ORDINARY}", MonsterData.class));
                try {
                    assertTrue(ReputationPackets.handle(player, 21311, null, bountyRequest(board, 3, false)));
                    assertEquals(hunt, rep.hunt());
                    assertEquals(board, new Reputation(player, new HashMap<>(state)).bountyBoard());
                    assertEquals(599, last.getOpcode());
                    assertArrayEquals(board.area().center().toProto().toByteArray(),
                            (byte[]) ProtoWire.parse(last.getData()).get(5).getFirst());
                    state.put("jobDefeated", 1);
                    assertEquals(board, rep.offersFor(get(city)));
                    assertTrue(ReputationPackets.handle(player, 9219, null, bountyRequest(board, 3, true)));
                    assertEquals(round + 1, rep.bountyCount());
                    assertNull(rep.hunt());
                    assertEquals(3, ProtoWire.parse(last.getData()).get(5).size());
                } finally {
                    if (old == null) GameData.getMonsterDataMap().remove(id);
                    else GameData.getMonsterDataMap().put(id, old);
                }
            }
            assertFalse(rep.startBounty(get(city), 3));
            assertFalse(rep.startBounty(get(city == 1 ? 2 : 1), 1));
            state.put("week", 0);
            rep.refresh();
            assertEquals(0, rep.bountyCount());
            assertEquals(get(city), rep.offersFor(get(city)));
        }
    }

    @Test
    void legacyPaymentsRotateWithoutMovingAnExistingHunt() {
        state.put("week", Reputation.week(LocalDateTime.now()));
        state.put("jobBounties", 1);
        state.put("jobDone1_6", 1);
        var rep = new Reputation(player, state);
        assertEquals(rotation(1, 1), rep.offersFor(get(1)));
        assertEquals(get(2), rep.offersFor(get(2)));
        state.put("jobRegion", 1);
        state.put("jobDifficulty", 2);
        assertEquals(get(1), rep.offersFor(get(1)));
        state.put("jobDefeated", 1);
        assertTrue(rep.collect());
        assertEquals(rotation(1, 2), rep.offersFor(get(1)));
        assertEquals(2, rep.bountyCount());
    }

    @Test
    void pendingPayoutsSurviveWeeklyResetWithoutNewChargesOrQuotaUse() {
        var rep = new Reputation(player, state);
        assertTrue(rep.startRequest(get(1), 1));
        reject = true;
        rep.questFinished(get(1).requests().getFirst().quest());
        state.put("jobRegion", 2);
        state.put("jobDifficulty", 3);
        state.put("jobDefeated", 1);
        assertFalse(rep.collect());
        state.put("week", 0);
        rep = new Reputation(player, state);
        rep.refresh();
        reject = false;
        assertTrue(rep.deliver());
        assertTrue(rep.collect());
        assertFalse(rep.deliver());
        assertFalse(rep.collect());
        assertEquals(0, charges);
        assertEquals(2, grants);
        assertEquals(0, rep.requestCount());
        assertEquals(0, rep.bountyCount());
        assertEquals(80, rep.rank(get(1)).exp());
        assertEquals(200, rep.rank(get(2)).exp());
        assertTrue(rep.startRequest(get(1), 1));
        assertFalse(rep.done(get(2), 6));
    }

    @Test
    void identifiesHerthaBeforeTheClientLocalNpcSendsItsFirstTalk() {
        var world = TestWorld.create(player);
        player.setScene(new TestWorld.TestScene(world, 3, SceneType.SCENE_WORLD));
        player.getPosition().set(new Position(2325.2f, 210f, -888.4f));
        var rep = player.getReputation();
        assertTrue(rep.atBoard(1));
        assertFalse(rep.atBoard(2));
        assertFalse(rep.atBoard(0));
        player.getPosition().set(new Position(2325.2f, 210f, -920f));
        assertFalse(rep.atBoard(1));
        player.setScene(new TestWorld.TestScene(world, 2001, SceneType.SCENE_DUNGEON));
        player.getPosition().set(new Position(2329.9f, 210f, -887f));
        assertFalse(rep.atBoard(1));
    }

    @Test
    void weeklyBoundaryIsMondayAtFour() {
        var monday = LocalDateTime.of(2026, 12, 14, 4, 0);
        assertEquals(Reputation.week(monday) - 7, Reputation.week(monday.minusSeconds(1)));
        assertEquals(Reputation.week(monday), Reputation.week(monday.plusDays(6)));
    }
}
