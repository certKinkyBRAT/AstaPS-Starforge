package emu.grasscutter.server.packet.recv;

import static org.junit.jupiter.api.Assertions.*;

import com.google.protobuf.CodedOutputStream;
import com.google.protobuf.UnknownFieldSet;
import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.binout.ScenePointEntry;
import emu.grasscutter.data.common.PointData;
import emu.grasscutter.data.excels.dungeon.DungeonData;
import emu.grasscutter.data.excels.dungeon.DungeonEntryData;
import emu.grasscutter.game.dungeons.DungeonSystem;
import emu.grasscutter.game.dungeons.TrounceQuickChallenge;
import emu.grasscutter.game.props.PlayerProperty;
import emu.grasscutter.game.props.SceneType;
import emu.grasscutter.game.systems.TestPlayers;
import emu.grasscutter.game.world.TestWorld;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.DungeonEntryInfoReqOuterClass.DungeonEntryInfoReq;
import emu.grasscutter.net.proto.DungeonEntryInfoRspOuterClass.DungeonEntryInfoRsp;
import emu.grasscutter.net.proto.DungeonQuickOpenRsp._DungeonQuickOpenRsp;
import emu.grasscutter.net.proto.PlayerQuickEnterDungeonReqOuterClass.PlayerQuickEnterDungeonReq;
import emu.grasscutter.net.proto.PlayerQuickEnterDungeonRspOuterClass.PlayerQuickEnterDungeonRsp;
import emu.grasscutter.net.proto.GetDailyDungeonEntryInfoReqOuterClass.GetDailyDungeonEntryInfoReq;
import emu.grasscutter.net.proto.GetDailyDungeonEntryInfoRspOuterClass.GetDailyDungeonEntryInfoRsp;
import emu.grasscutter.net.proto.PacketHeadOuterClass.PacketHead;
import emu.grasscutter.scripts.ScriptLoader;
import emu.grasscutter.server.game.GameServer;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.send.PacketGetDailyDungeonEntryInfoRsp;
import emu.grasscutter.utils.JsonUtils;
import java.io.ByteArrayOutputStream;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.parallel.ResourceLock;

@ResourceLock("GameData")
@ExtendWith(ServerResourceFixture.class)
final class TrounceQuickChallengeTest {
    @Test
    void undiscoveredSoloChallengeRequiresAr40AndDoesNotDiscoverThePoint() throws Exception {
        int sceneId = 993, arenaId = 990881, pointId = 801, configId = 990882;
        int easier = 990883, recommended = 990884, tooHigh = 990885;
        int pointKey = (sceneId << 16) + pointId;
        ScriptLoader.init();
        var entries = GameData.getDungeonEntryDataMap();
        var points = GameData.getScenePointEntryMap();
        var dungeons = GameData.getDungeonDataMap();
        var scenes = GameData.getSceneDataMap();
        try {
            entries.put(
                    configId,
                    JsonUtils.decode(
                            """
                            {"id":990882,"sceneId":993,"dungeonEntryId":801,
                             "type":"DUNGEON_ENTRY_TYPE_TRIAL","isShowInAdvHandbook":true}
                            """,
                            DungeonEntryData.class));
            var point =
                    JsonUtils.decode(
                            """
                            {"id":801,"$type":"DungeonEntry","pos":{"x":1000},
                             "dungeonIds":[990883,990884,990885]}
                            """,
                            PointData.class);
            points.put(pointKey, new ScenePointEntry(sceneId, point));
            for (int id : List.of(easier, recommended, tooHigh)) {
                int rank = id == easier ? 35 : id == recommended ? 40 : 45;
                dungeons.put(
                        id,
                        JsonUtils.decode(
                                """
                                {"id":%d,"sceneId":%d,"limitLevel":%d,"showLevel":%d,
                                 "type":"DUNGEON_BOSS","subType":"DUNGEON_SUB_BOSS"}
                                """
                                        .formatted(id, arenaId, rank, rank * 2),
                                DungeonData.class));
            }
            scenes.put(arenaId, TestWorld.sceneData(arenaId, SceneType.SCENE_DUNGEON));
            var server = TestPlayers.server();
            var field = GameServer.class.getDeclaredField("dungeonSystem");
            field.setAccessible(true);
            field.set(server, new DungeonSystem(server));
            var player = new TestPlayers.TestPlayer(server, 990886);
            var replies = new ArrayList<BasePacket>();
            var session =
                    new GameSession(server) {
                        @Override
                        public void send(BasePacket packet) {
                            replies.add(packet);
                        }
                    };
            session.setPlayer(player);
            player.setSession(session);
            var world = TestWorld.create(player);
            var origin = new TestWorld.TestScene(world, sceneId, SceneType.SCENE_WORLD);
            var arena = new TestWorld.TestScene(world, arenaId, SceneType.SCENE_DUNGEON);
            player.setScene(origin);
            player.setSceneId(sceneId);
            player.getPosition().set(15, 20, 25);
            world.transferResult = true;
            world.transferEffect = (who, transfer) -> who.setScene(arena);
            var header = PacketHead.newBuilder().setClientSequenceId(42).build().toByteArray();
            var request = new ByteArrayOutputStream();
            var encoded = CodedOutputStream.newInstance(request);
            encoded.writeUInt32(14, configId);
            encoded.flush();
            var quick = new HandlerDungeonQuickOpenReq();
            var start = new HandlerDungeonQuickStartReq();
            var startRequest = new ByteArrayOutputStream();
            var encodedStart = CodedOutputStream.newInstance(startRequest);
            encodedStart.writeUInt32(7, easier);
            encodedStart.flush();

            player.setProperty(PlayerProperty.PROP_PLAYER_LEVEL, 39, false);
            assertFalse(quickAvailable(player, sceneId));
            quick.handle(session, header, request.toByteArray());
            assertNotEquals(
                    0, _DungeonQuickOpenRsp.parseFrom(replies.getLast().getData()).getRetcode());
            var errorWire = UnknownFieldSet.parseFrom(replies.getLast().getData());
            assertTrue(errorWire.hasField(7));
            assertTrue(world.transfers.isEmpty());

            player.setProperty(PlayerProperty.PROP_PLAYER_LEVEL, 40, false);
            assertTrue(quickAvailable(player, sceneId));
            start.handle(session, header, startRequest.toByteArray());
            assertTrue(UnknownFieldSet.parseFrom(replies.getLast().getData()).hasField(1));
            assertTrue(world.transfers.isEmpty());
            assertFalse(TrounceQuickChallenge.canEnterSelectedTier(player, pointId, tooHigh));
            assertFalse(TrounceQuickChallenge.canEnterSelectedTier(player, pointId + 1, easier));
            var multiplayer = world.getClass().getSuperclass().getDeclaredField("isMultiplayer");
            multiplayer.setAccessible(true);
            multiplayer.setBoolean(world, true);
            assertFalse(quickAvailable(player, sceneId));
            multiplayer.setBoolean(world, false);

            var elapsed = new AtomicLong();
            var handbook = new HandlerGetDailyDungeonEntryInfoReq(elapsed::get);
            var handbookRequest =
                    GetDailyDungeonEntryInfoReq.newBuilder().setSceneId(sceneId).build().toByteArray();
            handbook.handle(session, header, handbookRequest);
            assertEquals(PacketOpcodes.GetDailyDungeonEntryInfoRsp, replies.getLast().getOpcode());

            quick.handle(session, header, request.toByteArray());
            var response = _DungeonQuickOpenRsp.parseFrom(replies.getLast().getData());
            assertEquals(0, response.getRetcode());
            assertEquals(configId, response.getDungeonEntryConfigId());
            var wire = UnknownFieldSet.parseFrom(replies.getLast().getData());
            assertEquals(List.of((long) configId), wire.getField(2).getVarintList());
            assertFalse(wire.hasField(7));
            assertEquals(
                    42, PacketHead.parseFrom(replies.getLast().getHeader()).getClientSequenceId());
            assertTrue(world.transfers.isEmpty(), "opening the picker must not enter the arena");

            new HandlerDungeonEntryInfoReq().handle(session, header, DungeonEntryInfoReq.newBuilder()
                    .setSceneId(sceneId).setPointId(pointId).build().toByteArray());
            var menu = DungeonEntryInfoRsp.parseFrom(player.sent.getLast().getData())
                    .getDungeonEntryPointList(0);
            assertEquals(3, menu.getDungeonEntryListCount());
            assertEquals(recommended, menu.getRecommendDungeonId());

            int replyCount = replies.size();
            for (int poll = 0; poll < 3; poll++) {
                elapsed.addAndGet(Duration.ofSeconds(6).toNanos());
                handbook.handle(session, header, handbookRequest);
                assertEquals(replyCount, replies.size(), "a poll must not reset the weekly picker");
                assertEquals(configId, session.getTrounceQuickChallengeEntryId());
            }

            start.handle(
                    session,
                    header,
                    PlayerQuickEnterDungeonReq.newBuilder().setDungeonId(tooHigh).build().toByteArray());
            assertNotEquals(
                    0, PlayerQuickEnterDungeonRsp.parseFrom(replies.getLast().getData()).getRetcode());
            assertTrue(world.transfers.isEmpty());

            start.handle(session, header, startRequest.toByteArray());
            var startReply = replies.getLast();
            assertEquals(PacketOpcodes.PlayerQuickEnterDungeonRsp, startReply.getOpcode());
            assertEquals(0, PlayerQuickEnterDungeonRsp.parseFrom(startReply.getData()).getRetcode());
            assertEquals(
                    List.of((long) easier),
                    UnknownFieldSet.parseFrom(startReply.getData()).getField(4).getVarintList());
            assertEquals(42, PacketHead.parseFrom(startReply.getHeader()).getClientSequenceId());
            assertEquals(easier, world.transfers.getLast().getDungeonId());
            assertEquals(sceneId, player.getPrevSceneForDungeon());
            assertEquals(15, player.getPrevPosForDungeon().getX());
            assertEquals(0, arena.getPrevScenePoint());
            assertFalse(player.getUnlockedScenePoints(sceneId).contains(pointId));
            assertEquals(0, session.getTrounceQuickChallengeEntryId());
        } finally {
            entries.remove(configId);
            points.remove(pointKey);
            for (int id : List.of(easier, recommended, tooHigh)) dungeons.remove(id);
            scenes.remove(arenaId);
        }
    }

    private static boolean quickAvailable(TestPlayers.TestPlayer player, int sceneId)
            throws Exception {
        var row = GetDailyDungeonEntryInfoRsp.parseFrom(
                        new PacketGetDailyDungeonEntryInfoRsp(player, sceneId).getData())
                .getDailyDungeonInfoList(0);
        return row.getIsOpen() && !row.getOONKFEGJOMM() && !row.getIsQuickOpen();
    }
}
