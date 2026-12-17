package emu.grasscutter.game.avatar;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.common.ItemParamData;
import emu.grasscutter.data.excels.avatar.AvatarData;
import emu.grasscutter.data.excels.avatar.AvatarExtraLevelData;
import emu.grasscutter.data.excels.avatar.AvatarPromoteData;
import emu.grasscutter.game.inventory.Inventory;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.packet.Opcodes;
import emu.grasscutter.net.proto.AvatarPromotionLevelRspOuterClass.AvatarPromotionLevelRsp;
import emu.grasscutter.net.proto.AvatarInfoOuterClass.AvatarInfo;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.recv.HandlerAvatarExtraLevelUpgradeReq;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import java.util.ArrayList;
import java.util.HexFormat;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
class AvatarExtraLevelTest {
    private static final Gson GSON = new Gson();
    private static final long GUID = 0x100000001L;
    private final ArrayList<BasePacket> packets = new ArrayList<>();
    private int stella = 3;
    private int saves;
    private int recalculations;
    private AvatarExtraLevelData old90, old95;
    private AvatarPromoteData oldPromotion;
    private Avatar avatar;
    private Player player;

    @BeforeEach
    void setup() {
        var steps = GameData.getAvatarExtraLevelDataMap();
        old90 = steps.put(90, step(90, 1));
        old95 = steps.put(95, step(95, 2));
        var promotion = GSON.fromJson(
                "{\"avatarPromoteId\":4321,\"promoteLevel\":6,\"unlockMaxLevel\":90}",
                AvatarPromoteData.class);
        oldPromotion = GameData.getAvatarPromoteDataMap().put(promotion.getId(), promotion);

        avatar = new Avatar() {
            {
                setAvatarData(GSON.fromJson(
                        "{\"id\":10000021,\"avatarPromoteId\":4321}", AvatarData.class));
            }

            @Override public long getGuid() { return GUID; }
            @Override public Player getPlayer() { return player; }
            @Override public void save() { saves++; }
            @Override public void recalcStats(boolean force) { recalculations++; }
            @Override public int getEntityId() { return 31; }
        };
        avatar.setLevel(90);
        avatar.setPromoteLevel(6);
        avatar.setExp(123);
        player = new Player() {
            final emu.grasscutter.game.player.TeamManager teams = new emu.grasscutter.game.player.TeamManager(this);
            @Override public emu.grasscutter.game.player.TeamManager getTeamManager() { return teams; }
            final AvatarStorage storage = new AvatarStorage(this) {
                @Override public Avatar getAvatarByGuid(long guid) {
                    return guid == GUID ? avatar : null;
                }
            };
            final Inventory inventory = new Inventory(this) {
                @Override public boolean payItems(Iterable<ItemParamData> items) {
                    var cost = items.iterator().next();
                    assertEquals(104300, cost.getId());
                    if (stella < cost.getCount()) return false;
                    stella -= cost.getCount();
                    return true;
                }
            };
            @Override public AvatarStorage getAvatars() { return storage; }
            @Override public Inventory getInventory() { return inventory; }
            @Override public void sendPacket(BasePacket packet) { packets.add(packet); }
        };
    }

    private static AvatarExtraLevelData step(int from, int count) {
        return GSON.fromJson("""
                {"BBPEGJLEEEC":%d,"DEJBOJMHHJB":%d,"costItems":[{"id":104300,"count":%d}]}
                """.formatted(from + 5, from, count), AvatarExtraLevelData.class);
    }

    @AfterEach
    void cleanup() {
        restore(GameData.getAvatarExtraLevelDataMap(), 90, old90);
        restore(GameData.getAvatarExtraLevelDataMap(), 95, old95);
        restore(GameData.getAvatarPromoteDataMap(), (4321 << 8) + 6, oldPromotion);
    }

    private static <T> void restore(Int2ObjectMap<T> map, int id, T previous) {
        if (previous == null) map.remove(id);
        else map.put(id, previous);
    }

    private AvatarPromotionLevelRsp request(String hex) throws Exception {
        packets.clear();
        var session = new GameSession(null) {
            @Override public Player getPlayer() { return AvatarExtraLevelTest.this.player; }
            @Override public void send(BasePacket packet) { packets.add(packet); }
        };
        var handler = new HandlerAvatarExtraLevelUpgradeReq();
        assertEquals(26718, handler.getClass().getAnnotation(Opcodes.class).value());
        handler.handle(session, new byte[0], HexFormat.of().parseHex(hex));
        assertEquals(25048, packets.getLast().getOpcode());
        return AvatarPromotionLevelRsp.parseFrom(packets.getLast().getData());
    }

    @Test
    void currentLevelRequestsSpendOneThenTwoStellasOnThe73Wire() throws Exception {
        // Field 14 carries the current level (0x5a = 90, 0x5f = 95), even though
        // the generated 7.3 request calls it target_level.
        assertEquals(0, request("705a508180808010").getRetcode());
        assertEquals(95, avatar.getLevel());
        assertEquals(0, avatar.getExp());
        assertEquals(2, stella);
        assertEquals(7476, packets.get(0).getOpcode());
        assertEquals(emu.grasscutter.net.packet.PacketOpcodes.AvatarDataNotify, packets.get(1).getOpcode());
        assertEquals("608180808010685a705f", HexFormat.of().formatHex(packets.getLast().getData()));
        var info = AvatarInfo.newBuilder();
        AvatarExtraLevelHelper.applyAvatarInfoExtraLevel(info, avatar);
        assertEquals(1, info.getExtraLevel());

        var reply = request("508180808010705f");
        assertEquals(95, reply.getOldLevel());
        assertEquals(100, reply.getCurLevel());
        assertEquals(100, avatar.getLevel());
        assertEquals(6, avatar.getPromoteLevel());
        assertEquals(0, stella);
        assertEquals(2, saves);
        assertEquals(2, recalculations);
        AvatarExtraLevelHelper.applyAvatarInfoExtraLevel(info, avatar);
        assertEquals(2, info.getExtraLevel());
        assertNotEquals(0, request("705f508180808010").getRetcode());
        assertEquals(2, saves);
    }

    @Test
    void rejectSkippedAndReplayedSteps() throws Exception {
        assertEquals(Retcode.RET_AVATAR_EXTRA_LEVEL_UPGRADE_LEVEL_NOT_MATCH_VALUE,
                request("705f508180808010").getRetcode());
        assertNotEquals(0, request("7064508180808010").getRetcode());
        assertEquals(3, stella);
        assertEquals(0, request("705a508180808010").getRetcode());
        assertEquals(Retcode.RET_AVATAR_EXTRA_LEVEL_UPGRADE_LEVEL_NOT_MATCH_VALUE,
                request("705a508180808010").getRetcode());
        assertEquals(95, avatar.getLevel());
        assertEquals(2, stella);
        assertEquals(1, saves);
    }

    @Test
    void insufficientStellaLeavesAvatarAndInventoryIntact() throws Exception {
        avatar.setLevel(95);
        stella = 1;
        var reply = request("705f508180808010");
        assertEquals(Retcode.RET_ITEM_COUNT_NOT_ENOUGH_VALUE, reply.getRetcode());
        assertEquals(95, reply.getCurLevel());
        assertEquals(1, packets.size());
        assertFalse(AvatarExtraLevelHelper.upgradeAvatar(player, avatar));
        assertEquals(1, stella);
        assertEquals(123, avatar.getExp());
        assertEquals(0, saves);
    }

    @Test
    void invalidGuidPayloadPromotionAndTrialCannotSpend() throws Exception {
        assertNotEquals(0, request("705a508280808010").getRetcode());
        assertNotEquals(0, request("5080").getRetcode());
        assertNotEquals(0, request("508180808010").getRetcode());
        assertNotEquals(0, request("3801508180808010").getRetcode());
        avatar.setPromoteLevel(5);
        assertNotEquals(0, request("705a508180808010").getRetcode());
        avatar.setPromoteLevel(6);
        avatar.setTrialAvatarId(123);
        assertNotEquals(0, request("705a508180808010").getRetcode());
        assertEquals(3, stella);
        assertEquals(0, saves);
    }
}
