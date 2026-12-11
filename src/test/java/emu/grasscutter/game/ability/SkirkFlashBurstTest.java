package emu.grasscutter.game.ability;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.game.avatar.Avatar;
import emu.grasscutter.game.entity.EntityAvatar;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.FightProperty;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.AvatarSkillInfoNotifyOuterClass.AvatarSkillInfoNotify;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.ints.IntSet;
import java.util.ArrayList;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@ExtendWith(ServerResourceFixture.class)
class SkirkFlashBurstTest {
    private static final FightProperty ENERGY = FightProperty.FIGHT_PROP_CUR_SPECIAL_ENERGY;
    private final ArrayList<BasePacket> packets = new ArrayList<>();
    private boolean constellationTwo;
    private final Player player = new Player() {
        @Override
        public void sendPacket(BasePacket packet) {
            packets.add(packet);
        }
    };
    private final EntityAvatar skirk = new EntityAvatar(new Avatar() {
        @Override
        public int getAvatarId() {
            return SkirkCunningHelper.SKIRK_AVATAR_ID;
        }

        @Override
        public Player getPlayer() {
            return player;
        }

        @Override
        public IntSet getTalentIdList() {
            return constellationTwo ? new IntOpenHashSet(new int[] {1142}) : new IntOpenHashSet();
        }

        @Override
        public Set<Integer> getProudSkillList() {
            return Set.of(SkirkCunningHelper.PERMANENT_SKILL_1_ID);
        }
    });

    @AfterEach
    void stopDrainTicker() {
        SkirkCunningBridge.clearEntityState(skirk.getId());
    }

    @ParameterizedTest
    @ValueSource(floats = {80f, 100f})
    void flashBurstOnlyDrainsOverTimeAndLeavesCooldownToTheClient(float initial) {
        skirk.setFightProperty(ENERGY, initial);
        skirk.getGlobalAbilityValues().put("NyxValue", initial);
        skirk.getGlobalAbilityValues().put("_ABILITY_SkirkNew_ElementalArt_Transform_Flag", 1f);

        SkirkCunningHelper.onSkillStart(player, SkirkCunningHelper.BURST_SKILL_ALT_ID, skirk);
        SkirkCunningHelper.onBurstSkillStart(player, SkirkCunningHelper.BURST_SKILL_ID, skirk);
        SkirkCunningHelper.onBurstSkillStart(player, SkirkCunningHelper.BURST_SKILL_ALT_ID, skirk);

        // One normal drain tick may run before skill-start processing returns.
        float remaining = skirk.getFightProperty(ENERGY);
        assertTrue(remaining <= initial && remaining >= initial - 1.4f);
        assertTrue(packets.stream().noneMatch(
                packet -> packet.getOpcode() == PacketOpcodes.AvatarSkillInfoNotify));
    }

    @Test
    void redundantBarRefreshSendsNoPacketsAndKeepsThresholdStable() {
        var start = FightProperty.FIGHT_PROP_START_SPECIAL_ENERGY;
        SkirkCunningBridge.syncBar(player, skirk, 100f);
        assertEquals(50f, skirk.getFightProperty(start));
        skirk.getGlobalAbilityValues().put("_ABILITY_SkirkNew_ElementalArt_Transform_Flag", 1f);
        SpecialEnergyBarHelper.ensureAndSync(skirk);
        assertEquals(50f, skirk.getFightProperty(start));

        packets.clear();
        SkirkCunningBridge.syncBar(player, skirk, 100f);
        SpecialEnergyBarHelper.ensureAndSync(skirk);
        assertTrue(packets.isEmpty());

        skirk.getGlobalAbilityValues().put("_ABILITY_SkirkNew_ElementalArt_Transform_Flag", 0f);
        SpecialEnergyBarHelper.ensureAndSync(skirk);
        assertEquals(50f, skirk.getFightProperty(start));
        assertTrue(packets.stream().noneMatch(
                packet -> packet.getOpcode() == PacketOpcodes.CanUseSkillNotify));
    }

    @Test
    void flashEntryPublishesAlternateChargeOnceWithTheSameBurstThreshold() throws Exception {
        var start = FightProperty.FIGHT_PROP_START_SPECIAL_ENERGY;
        var flag = SkirkCunningHelper.TRANSFORM_FLAG;
        SkirkCunningBridge.syncBar(player, skirk, 45f);
        assertEquals(50f, skirk.getFightProperty(start));

        skirk.getGlobalAbilityValues().put(flag, 1f);
        SkirkCunningBridge.onGlobalValueChanged(skirk, flag, 0f, 1f);
        assertEquals(50f, skirk.getFightProperty(start));
        assertEquals(45f, skirk.getFightProperty(ENERGY));
        SkirkCunningBridge.onGlobalValueChanged(skirk, flag, 1f, 2f);
        SpecialEnergyBarHelper.ensureAndSync(skirk);
        var updates = packets.stream()
                .filter(packet -> packet.getOpcode() == PacketOpcodes.AvatarSkillInfoNotify)
                .toList();
        assertEquals(1, updates.size());
        var info = AvatarSkillInfoNotify.parseFrom(updates.getFirst().getData());
        var alternate = info.getSkillMapOrThrow(SkirkCunningHelper.BURST_SKILL_ALT_ID);
        assertEquals(1, alternate.getMaxChargeCount());
        assertEquals(0, alternate.getFullCdTimeListCount());

        skirk.getGlobalAbilityValues().put(flag, 0f);
        SkirkCunningBridge.onGlobalValueChanged(skirk, flag, 1f, 0f);
        assertEquals(50f, skirk.getFightProperty(start));
    }

    @Test
    void holdReleaseDoesNotGrantEnergyEvenWithoutARecentSkillEvent() {
        SkirkCunningBridge.syncBar(player, skirk, 55f);
        SkirkCunningHelper.onSkillStart(player, SkirkCunningHelper.ELEMENTAL_SKILL_ALT_ID, skirk);
        assertEquals(55f, skirk.getFightProperty(ENERGY));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void initialSkillGrantsEnergyOnceAndUnattributedReportsCannotRefillIt(boolean c2) {
        constellationTwo = c2;
        SkirkCunningHelper.onSkillStart(player, SkirkCunningHelper.ELEMENTAL_SKILL_ID, skirk);
        float expected = c2 ? 55f : 45f;
        assertEquals(expected, skirk.getFightProperty(ENERGY));

        SkirkCunningHelper.applyReportedEnergy(player, skirk, null, 45f);
        SkirkCunningHelper.applyReportedEnergy(player, skirk, null, 10f);
        SkirkCunningHelper.applyReportedEnergy(player, skirk, null, 0f);
        SkirkCunningHelper.onSkillStart(player, SkirkCunningHelper.ELEMENTAL_SKILL_ALT_ID, skirk);
        assertEquals(expected, skirk.getFightProperty(ENERGY));
    }

    @Test
    void genuineRiftAbsorbStillAddsEightSubtlety() {
        SkirkCunningBridge.syncBar(player, skirk, 55f);
        SkirkCunningHelper.onPickableGlobalFloat(
                player, skirk, "_ABILITY_SkirkNew_Pickable_Count", 0f, 1f);
        assertEquals(63f, skirk.getFightProperty(ENERGY));
    }

    @Test
    void regularBurstSpendsSubtletyEvenAfterAnEThatDidNotStartFlash() {
        SkirkCunningBridge.syncBar(player, skirk, 55f);
        SkirkCunningHelper.onSkillStart(player, SkirkCunningHelper.ELEMENTAL_SKILL_ID, skirk);
        assertEquals(100f, skirk.getFightProperty(ENERGY));

        SkirkCunningHelper.onSkillStart(player, SkirkCunningHelper.BURST_SKILL_ID, skirk);

        assertEquals(0f, skirk.getFightProperty(ENERGY));
    }
}
