package emu.grasscutter.game.player;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.excels.avatar.AvatarSkillDepotData;
import emu.grasscutter.game.avatar.Avatar;
import emu.grasscutter.game.props.PlayerProperty;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.packet.PacketHandler;
import emu.grasscutter.net.proto.AvatarTrainingPlanDataNotifyOuterClass.AvatarTrainingPlanDataNotify;
import emu.grasscutter.net.proto.AvatarTrainingPlanOuterClass.AvatarTrainingPlan;
import emu.grasscutter.net.proto.SetAvatarTrainingPlanReqOuterClass.SetAvatarTrainingPlanReq;
import emu.grasscutter.server.game.GameServerPacketHandler;
import emu.grasscutter.server.game.GameSession;
import java.util.HexFormat;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
final class TrainingPlansTest {
    @Test
    void syncMissingWorldLimitAndPreserveHigherMaximumAfterReduction() {
        var player = new Player();
        var limit = PlayerProperty.PROP_PLAYER_WORLD_LEVEL_LIMIT;
        var world = PlayerProperty.PROP_PLAYER_WORLD_LEVEL;
        player.getProperties().put(world.getId(), 9);
        player.getProperties().put(limit.getId(), 0);
        player.syncWorldLevelLimit(false);
        assertEquals(9, player.getProperty(limit));
        player.getProperties().put(world.getId(), 8);
        player.syncWorldLevelLimit(false);
        assertEquals(9, player.getProperty(limit));
        assertEquals(8, player.getWorldLevel());
    }

    @Test
    void dispatchFaruzanBookmarkEditReconnectAndRemoval() throws Exception {
        var player = new Player() {
            int saves;
            @Override public void save() { saves++; }
        };
        var session = new GameSession(null) {
            BasePacket last;
            @Override public void send(BasePacket packet) { last = packet; }
        };
        session.setPlayer(player);
        session.setState(GameSession.SessionState.ACTIVE);
        var router = new GameServerPacketHandler(PacketHandler.class);
        player.getProperties().put(PlayerProperty.PROP_PLAYER_WORLD_LEVEL.getId(), 9);
        var hex = HexFormat.of();
        var depot = new Gson().fromJson(
                "{\"id\":7601,\"skills\":[10761,10762,0,0],\"energySkill\":10765}", AvatarSkillDepotData.class);
        var avatar = new Avatar() {
            @Override public int getSkillDepotId() { return 7601; }
            @Override public AvatarSkillDepotData getSkillDepot() { return depot; }
            @Override public Map<Integer, Integer> getSkillLevelMap() { return Map.of(); }
        };
        player.getAvatars().getAvatars().put(10000076, avatar);
        router.handle(session, 23884, null, hex.parseHex("60ccade204"));
        router.handle(session, 23884, null, hex.parseHex("60ccade204"));
        assertEquals(1, player.saves);
        assertEquals(7441, session.last.getOpcode());
        var snapshot = AvatarTrainingPlanDataNotify.parseFrom(session.last.getData());
        assertEquals(1, snapshot.getPlanListCount());
        assertEquals(90, snapshot.getPlanList(0).getAvatarLevel());
        assertEquals(java.util.List.of(10761, 10762, 10765), snapshot.getPlanList(0).getSkillIdListList());
        assertEquals(java.util.List.of(1, 10, 10), snapshot.getPlanList(0).getSkillLevelListList());
        // Only the level list is sent by the editor. The server restores the skill IDs.
        router.handle(session, 4539, null, hex.parseHex("0a0e084610503a0306080940ccade204"));
        assertEquals(2, player.saves);
        byte[] edited = hex.parseHex("7a16084610503a0306080940ccade2044a0689548a548d54");
        assertArrayEquals(edited, session.last.getData());
        router.handle(session, 4539, null, hex.parseHex("0a0d084610503a02060840ccade204"));
        assertEquals(2, player.saves);
        assertArrayEquals(edited, session.last.getData());

        var gson = new Gson();
        var saved = gson.toJson(player.getPlayerProgress().trainingPlans().get(10000076));
        var reconnected = new Player();
        reconnected.getAvatars().getAvatars().put(10000076, avatar);
        reconnected.getPlayerProgress().updateTrainingPlan(10000076, gson.fromJson(saved, TrainingPlans.Goal.class));
        assertArrayEquals(edited, TrainingPlans.snapshot(reconnected).getData());
        router.handle(session, 5373, null, hex.parseHex("70ccade204"));
        assertEquals(3, player.saves);
        assertEquals(7441, session.last.getOpcode());
        assertArrayEquals(new byte[0], session.last.getData());
        assertTrue(player.getPlayerProgress().trainingPlans().isEmpty());
    }

    @Test
    void fifthBookmarkCannotDisplaceExistingGoals() {
        var progress = new PlayerProgress();
        for (int i = 1; i <= 4; i++) assertTrue(progress.updateTrainingPlan(i, new TrainingPlans.Goal()));
        assertFalse(progress.updateTrainingPlan(5, new TrainingPlans.Goal()));
        assertEquals(Set.of(1, 2, 3, 4), progress.trainingPlans().keySet());
        assertTrue(progress.updateTrainingPlan(2, null));
        assertTrue(progress.updateTrainingPlan(5, new TrainingPlans.Goal()));
    }

    @Test
    void restorePartialChascaTargetsInDepotOrderWithoutChangingPriorities() {
        var partial = AvatarTrainingPlan.newBuilder().setAvatarId(10000104).setAvatarLevel(90)
                .setWeaponLevel(70).addSkillIdList(11045).addSkillLevelList(8)
                .addSkillIdList(11042).addSkillLevelList(10).build();
        var plan = TrainingPlans.withSlots(partial, 10401, java.util.Map.of(11041, 6));
        assertEquals(java.util.List.of(11041,11042,11045), plan.getSkillIdListList());
        assertEquals(java.util.List.of(6,10,8), plan.getSkillLevelListList());
        assertEquals(70, plan.getWeaponLevel());
        assertEquals(plan, TrainingPlans.withSlots(plan, 10401, java.util.Map.of()));
    }

    @Test
    void emptySnapshotAndOwnedRosterOnly() {
        var player = new Player();
        var packet = TrainingPlans.snapshot(player);
        assertEquals(emu.grasscutter.net.packet.PacketOpcodes.AvatarTrainingPlanDataNotify, packet.getOpcode());
        assertArrayEquals(new byte[0], packet.getData());
        assertFalse(TrainingPlans.update(player, AvatarTrainingPlan.newBuilder()
                .setAvatarId(10000049).setAvatarLevel(90).build()));
    }

    @Test
    void planTargetsRoundTripAndRejectInconsistentSkills() throws Exception {
        var plan = AvatarTrainingPlan.newBuilder().setAvatarId(10000049).setAvatarLevel(90)
                .setWeaponLevel(80).addSkillIdList(10491).addSkillLevelList(9).build();
        var request = SetAvatarTrainingPlanReq.newBuilder().setPlan(plan).build();
        assertEquals(10, request.toByteArray()[0]);
        var parsed = SetAvatarTrainingPlanReq.parseFrom(request.toByteArray()).getPlan();
        assertTrue(TrainingPlans.valid(parsed, Set.of(10491)));
        assertFalse(TrainingPlans.valid(parsed, Set.of(10492)));
        assertFalse(TrainingPlans.valid(plan.toBuilder().clearSkillLevelList().build(), Set.of(10491)));
        assertFalse(TrainingPlans.valid(plan.toBuilder().setWeaponLevel(100).build(), Set.of(10491)));
        var progress = new PlayerProgress();
        var goal = new TrainingPlans.Goal(parsed);
        assertTrue(progress.updateTrainingPlan(plan.getAvatarId(), goal));
        var snapshot = progress.trainingPlans();
        assertTrue(progress.updateTrainingPlan(plan.getAvatarId(), null));
        assertTrue(progress.trainingPlans().isEmpty());
        assertEquals(plan, snapshot.get(plan.getAvatarId()).toProto(plan.getAvatarId()));
    }
}
