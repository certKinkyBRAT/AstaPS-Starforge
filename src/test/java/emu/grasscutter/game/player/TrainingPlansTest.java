package emu.grasscutter.game.player;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.game.avatar.Avatar;
import emu.grasscutter.game.props.PlayerProperty;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.proto.AddAvatarTrainingPlanReqOuterClass.AddAvatarTrainingPlanReq;
import emu.grasscutter.net.proto.RemoveAvatarTrainingPlanReqOuterClass.RemoveAvatarTrainingPlanReq;
import emu.grasscutter.net.proto.AvatarTrainingPlanDataNotifyOuterClass.AvatarTrainingPlanDataNotify;
import java.util.HexFormat;
import emu.grasscutter.net.proto.AvatarTrainingPlanOuterClass.AvatarTrainingPlan;
import emu.grasscutter.net.proto.SetAvatarTrainingPlanReqOuterClass.SetAvatarTrainingPlanReq;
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
    void replayFaruzanToggleAndRestoreTargets() throws Exception {
        var player = new Player() {
            int saves;
            @Override public void save() { saves++; }
            @Override public void sendPacket(BasePacket p) {}
        };
        player.getProperties().put(PlayerProperty.PROP_PLAYER_WORLD_LEVEL.getId(), 9);
        var hex = HexFormat.of();
        int add = AddAvatarTrainingPlanReq.parseFrom(hex.parseHex("60ccade204")).getAvatarId();
        int remove = RemoveAvatarTrainingPlanReq.parseFrom(hex.parseHex("78ccade204")).getAvatarId();
        assertEquals(10000076, add);
        assertEquals(add, remove);
        var avatar = new Avatar() {
            @Override public int getSkillDepotId() { return 7601; }
        };
        player.getAvatars().getAvatars().put(add, avatar);
        TrainingPlans.toggle(player, add, true);
        TrainingPlans.toggle(player, add, true);
        assertEquals(1, player.saves);
        var snapshot = AvatarTrainingPlanDataNotify.parseFrom(TrainingPlans.snapshot(player).getData());
        assertEquals(1, snapshot.getPlanListCount());
        assertEquals(90, snapshot.getPlanList(0).getAvatarLevel());
        assertEquals(java.util.List.of(10761, 10762, 10765), snapshot.getPlanList(0).getSkillIdListList());
        assertEquals(java.util.List.of(1, 10, 10), snapshot.getPlanList(0).getSkillLevelListList());
        TrainingPlans.toggle(player, remove, false);
        assertEquals(2, player.saves);
        assertTrue(player.getPlayerProgress().trainingPlans().isEmpty());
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
        assertEquals(74, request.toByteArray()[0]);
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
