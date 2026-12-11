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
import java.util.ArrayList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@ExtendWith(ServerResourceFixture.class)
class SkirkFlashBurstTest {
    private static final FightProperty ENERGY = FightProperty.FIGHT_PROP_CUR_SPECIAL_ENERGY;
    private final ArrayList<BasePacket> packets = new ArrayList<>();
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
    });

    @AfterEach
    void stopDrainTicker() {
        SkirkCunningBridge.clearEntityState(skirk.getId());
    }

    @ParameterizedTest
    @ValueSource(floats = {80f, 100f})
    void flashBurstOnlyDrainsOverTimeAndPublishesCooldownOnce(float initial) throws Exception {
        skirk.setFightProperty(ENERGY, initial);
        skirk.getGlobalAbilityValues().put("NyxValue", initial);
        skirk.getGlobalAbilityValues().put("_ABILITY_SkirkNew_ElementalArt_Transform_Flag", 1f);

        SkirkCunningHelper.onSkillStart(player, SkirkCunningHelper.BURST_SKILL_ALT_ID, skirk);
        SkirkCunningHelper.onBurstSkillStart(player, SkirkCunningHelper.BURST_SKILL_ID, skirk);
        SkirkCunningHelper.onBurstSkillStart(player, SkirkCunningHelper.BURST_SKILL_ALT_ID, skirk);

        // One normal drain tick may run before skill-start processing returns.
        float remaining = skirk.getFightProperty(ENERGY);
        assertTrue(remaining <= initial && remaining >= initial - 1.4f);
        var updates = packets.stream()
                .filter(packet -> packet.getOpcode() == PacketOpcodes.AvatarSkillInfoNotify)
                .toList();
        assertEquals(1, updates.size());
        var skillInfo = AvatarSkillInfoNotify.parseFrom(updates.getFirst().getData());
        assertEquals(15_000, skillInfo.getSkillMapOrThrow(11145).getFullCdTimeList(0));
        assertEquals(15_000, skillInfo.getSkillMapOrThrow(11147).getFullCdTimeList(0));
    }

    @Test
    void redundantBarRefreshSendsNoPacketsAndKeepsThresholdStable() {
        var start = FightProperty.FIGHT_PROP_START_SPECIAL_ENERGY;
        SkirkCunningBridge.syncBar(player, skirk, 100f);
        assertEquals(50f, skirk.getFightProperty(start));
        skirk.getGlobalAbilityValues().put("_ABILITY_SkirkNew_ElementalArt_Transform_Flag", 1f);
        SpecialEnergyBarHelper.ensureAndSync(skirk);
        assertEquals(0f, skirk.getFightProperty(start));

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
    void regularBurstStillSpendsSubtlety() {
        skirk.setFightProperty(ENERGY, 100f);
        skirk.getGlobalAbilityValues().put("NyxValue", 100f);

        SkirkCunningHelper.onSkillStart(player, SkirkCunningHelper.BURST_SKILL_ID, skirk);

        assertEquals(0f, skirk.getFightProperty(ENERGY));
    }
}
