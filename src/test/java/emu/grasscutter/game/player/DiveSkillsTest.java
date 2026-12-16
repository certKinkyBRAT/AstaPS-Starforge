package emu.grasscutter.game.player;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.GameConstants;
import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.binout.AbilityData;
import emu.grasscutter.data.excels.avatar.AvatarData;
import emu.grasscutter.data.excels.avatar.AvatarSkillDepotData;
import emu.grasscutter.data.excels.scene.SceneData;
import emu.grasscutter.game.avatar.Avatar;
import emu.grasscutter.game.entity.EntityAvatar;
import emu.grasscutter.game.entity.EntityTeam;
import emu.grasscutter.game.systems.TestPlayers;
import emu.grasscutter.game.world.Scene;
import emu.grasscutter.game.world.World;
import emu.grasscutter.net.proto.AbilityInvokeArgumentOuterClass.AbilityInvokeArgument;
import emu.grasscutter.net.proto.AbilityInvokeEntryHeadOuterClass.AbilityInvokeEntryHead;
import emu.grasscutter.net.proto.AbilityInvokeEntryOuterClass.AbilityInvokeEntry;
import emu.grasscutter.net.proto.AbilityScalarValueEntryOuterClass.AbilityScalarValueEntry;
import emu.grasscutter.net.proto.AbilityStringOuterClass.AbilityString;
import emu.grasscutter.net.proto.AvatarSkillInfoNotifyOuterClass.AvatarSkillInfoNotify;
import emu.grasscutter.net.proto.MotionStateOuterClass.MotionState;
import emu.grasscutter.server.packet.send.PacketAvatarSkillInfoNotify;
import emu.grasscutter.utils.JsonUtils;
import emu.grasscutter.utils.Utils;
import it.unimi.dsi.fastutil.ints.IntSet;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
class DiveSkillsTest {
    private final TestPlayers.TestPlayer player = new TestPlayers.TestPlayer(TestPlayers.server(), 74922);
    private final Map<String, AbilityData> previous = new HashMap<>();
    private EntityAvatar diver;
    private EntityTeam team;

    @BeforeEach
    void setup() {
        var scene = new Scene(new World(player), JsonUtils.decode("{id:3}", SceneData.class));
        player.setWorld(scene.getWorld());
        player.setScene(scene);
        scene.getPlayers().add(player);
        team = new EntityTeam(player);
        player.getTeamManager().setEntity(team);
        var names = new ArrayList<>(List.of(GameConstants.DIVE_AVATAR_ABILITIES));
        names.add(GameConstants.DIVE_TEAM_ABILITY);
        for (String name : names) {
            var data = new AbilityData();
            data.abilityName = name;
            data.modifiers = new LinkedHashMap<>();
            previous.put(name, GameData.getAbilityDataMap().put(name, data));
        }
        var data = JsonUtils.decode("{id:10000058,name:'Test'}", AvatarData.class);
        diver = new EntityAvatar(scene, new Avatar() {
            @Override public int getAvatarId() { return 10000058; }
            @Override public AvatarData getAvatarData() { return data; }
            @Override public AvatarSkillDepotData getSkillDepot() { return new AvatarSkillDepotData(); }
            @Override public IntSet getTalentIdList() { return IntSet.of(); }
            @Override public Player getPlayer() { return player; }
            @Override public long getGuid() { return 123456L; }
        });
        player.getTeamManager().getActiveTeam().add(diver);
        scene.getEntities().put(diver.getId(), diver);
        DiveAbilityHelper.onMotionChange(player, diver, MotionState.MotionState_MOTION_DIVE_IDLE);
    }

    @AfterEach
    void cleanup() {
        DiveAbilityHelper.clearPlayer(player.getUid());
        previous.forEach((name, old) -> {
            if (old == null) GameData.getAbilityDataMap().remove(name);
            else GameData.getAbilityDataMap().put(name, old);
        });
    }

    private void report(int selection, boolean hashed, int localId) throws Exception {
        var key = AbilityString.newBuilder();
        if (hashed) key.setHash(Utils.abilityHash(DiveSkills.AVATAR));
        else key.setStr(DiveSkills.AVATAR);
        var scalar = AbilityScalarValueEntry.newBuilder().setKey(key).setFloatValue(selection).build();
        player.getAbilityManager().onAbilityInvoke(AbilityInvokeEntry.newBuilder()
                .setArgumentType(AbilityInvokeArgument.AbilityInvokeArgument_ABILITY_META_GLOBAL_FLOAT_VALUE)
                .setHead(AbilityInvokeEntryHead.newBuilder().setLocalId(localId))
                .setEntityId(diver.getId()).setAbilityData(scalar.toByteString()).build());
    }

    @Test
    void absorptionRefreshesChargesWithoutStartingCooldown() throws Exception {
        assertArrayEquals(new int[] {20059, 20050, 20062, 20060, 20063},
                java.util.stream.IntStream.rangeClosed(1, 5).map(DiveSkills::skill).toArray());
        for (int choice = 1; choice <= 5; choice++) {
            player.sent.clear();
            report(choice, choice % 2 == 1, choice == 2 ? 65538 : 0);
            report(choice, true, 0);
            assertEquals((float) choice, diver.getGlobalAbilityValues().get(DiveSkills.AVATAR));
            assertEquals(1, player.sent.size());
            assertInstanceOf(PacketAvatarSkillInfoNotify.class, player.sent.getFirst());
            var info = AvatarSkillInfoNotify.parseFrom(player.sent.getFirst().getData());
            assertEquals(123456L, info.getGuid());
            assertEquals(Set.of(20046,20050,20059,20060,20061,20062,20063), info.getSkillMapMap().keySet());
            info.getSkillMapMap().forEach((id, skill) -> {
                assertEquals(id == 20050 ? 2 : 1, skill.getMaxChargeCount());
                assertEquals(0, skill.getFullCdTimeListCount());
            });
        }
    }

    @Test
    void teamUsesAdvertisedSlotEvenWithFewerLoadedDefaults() {
        var block = player.getTeamManager().getAbilityControlBlock();
        int id = block.getAbilityEmbryoListCount();
        assertTrue(id > team.getInstancedAbilities().size());
        assertNull(DiveAbilityHelper.resolveTeamDive(player, team, id - 1));
        assertEquals(GameConstants.DIVE_TEAM_ABILITY,
                DiveAbilityHelper.resolveTeamDive(player, team, id).getData().abilityName);
    }

    @Test
    void lazyInitializationMatchesAvatarSlotsAndSurfacingCleansUp() throws Exception {
        assertTrue(diver.getInstancedAbilities().isEmpty());
        report(3, true, 0);
        DiveAbilityHelper.onMotionChange(player, diver, MotionState.MotionState_MOTION_FIGHT);
        assertTrue(DiveAbilityHelper.isAttached(player));
        var block = diver.getAbilityControlBlock();
        int start = block.getAbilityEmbryoListCount() - 7;
        assertTrue(start > 0);
        for (int i = 0; i < 7; i++) {
            var ability = diver.getInstancedAbilities().get(start + i);
            assertEquals(GameConstants.DIVE_AVATAR_ABILITIES[i], ability.getData().abilityName);
            assertEquals(ability.getHash(), block.getAbilityEmbryoList(start + i).getAbilityNameHash());
        }
        DiveAbilityHelper.onMotionChange(player, diver, MotionState.MotionState_MOTION_SWIM_IDLE);
        assertFalse(DiveAbilityHelper.isAttached(player));
        assertFalse(diver.getGlobalAbilityValues().containsKey(DiveSkills.AVATAR));
        assertEquals(start, diver.getInstancedAbilities().size());
        assertEquals(start, diver.getAbilityControlBlock().getAbilityEmbryoListCount());
        DiveAbilityHelper.attach(player);
        assertEquals(start + 7, diver.getInstancedAbilities().size());
    }
}
