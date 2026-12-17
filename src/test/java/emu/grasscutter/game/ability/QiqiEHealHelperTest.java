package emu.grasscutter.game.ability;

import static org.junit.jupiter.api.Assertions.*;

import com.google.protobuf.UnknownFieldSet;
import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.config.Configuration;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.binout.AbilityData;
import emu.grasscutter.data.binout.AbilityModifier;
import emu.grasscutter.data.binout.AbilityModifier.AbilityModifierAction;
import emu.grasscutter.data.excels.ProudSkillData;
import emu.grasscutter.data.excels.avatar.AvatarSkillData;
import emu.grasscutter.game.avatar.Avatar;
import emu.grasscutter.game.entity.EntityAvatar;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.player.TeamManager;
import emu.grasscutter.game.props.FightProperty;
import emu.grasscutter.net.proto.CombatInvocationsNotifyOuterClass.CombatInvocationsNotify;
import emu.grasscutter.net.proto.EvtBeingHealedNotifyOuterClass.EvtBeingHealedNotify;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.game.GameSessionManager;
import emu.grasscutter.server.packet.send.PacketEvtBeingHealedNotify;
import emu.grasscutter.server.scheduler.ServerTaskScheduler;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@ExtendWith(ServerResourceFixture.class)
class QiqiEHealHelperTest {
    private final ServerTaskScheduler scheduler = new ServerTaskScheduler();
    private final TeamManager team = new TeamManager();
    private final Player player = new Player() {
        @Override
        public TeamManager getTeamManager() {
            return team;
        }
    };
    private int elapsedMs;
    private final int originalTickMs = Configuration.GAME_INFO.tickRateMs;
    private final List<Integer> times = new ArrayList<>();
    private final List<Float> amounts = new ArrayList<>();
    private final List<EntityAvatar> targets = new ArrayList<>();

    private EntityAvatar member(int id) {
        return new EntityAvatar(new Avatar() {
            @Override
            public int getAvatarId() {
                return id;
            }

            @Override
            public Player getPlayer() {
                return player;
            }

            @Override
            public Map<Integer, Integer> getSkillLevelMap() {
                return Map.of(10352, 10);
            }

            @Override
            public Map<Integer, Integer> getProudSkillBonusMap() {
                return Map.of(3532, 3);
            }
        }) {
            @Override
            public float heal(float amount, boolean mute) {
                times.add(elapsedMs);
                targets.add(this);
                amounts.add(amount);
                return 0f; // Even a full-HP target consumes the pulse.
            }
        };
    }

    private final EntityAvatar qiqi = member(10000035);
    private final EntityAvatar ally = member(10000003);

    @BeforeEach
    void setup() {
        Configuration.GAME_INFO.tickRateMs = 200;
        team.getActiveTeam().addAll(List.of(qiqi, ally));
        qiqi.setFightProperty(FightProperty.FIGHT_PROP_CUR_ATTACK, 1000f);
    }

    @AfterEach
    void cleanup() {
        Configuration.GAME_INFO.tickRateMs = originalTickMs;
        QiqiEHealHelper.clearPlayerState(player);
    }

    private void advanceTo(int end) {
        while (elapsedMs < end * 1000) {
            elapsedMs += Configuration.GAME_INFO.tickRateMs;
            scheduler.runTasks();
        }
    }

    @Test
    void successiveHealsReachTheTransportWithIncreasingSequenceNumbers() throws Exception {
        var frames = new ArrayList<byte[]>();
        var session = new GameSession(null);
        var tunnel = GameSession.class.getDeclaredField("tunnel");
        tunnel.setAccessible(true);
        tunnel.set(session, new GameSessionManager.KcpTunnel() {
            public InetSocketAddress getAddress() { return new InetSocketAddress("127.0.0.1", 1); }
            public void writeData(byte[] data) { frames.add(data); }
            public void close() {}
            public int getSrtt() { return 0; }
        });
        qiqi.setId(101);
        ally.setId(102);
        long previous = 0;
        for (var target : List.of(qiqi, ally)) {
            var packet = new PacketEvtBeingHealedNotify(qiqi, target, 3000f, 725.5f);
            packet.shouldEncrypt = false;
            session.send(packet);
            assertEquals(1, frames.size());
            var frame = ByteBuffer.wrap(frames.removeFirst());
            assertEquals(0x4567, frame.getShort());
            assertEquals(4369, frame.getShort());
            var header = new byte[frame.getShort()];
            var body = new byte[frame.getInt()];
            frame.get(header).get(body);
            var sequences = UnknownFieldSet.parseFrom(header).getField(3).getVarintList();
            assertEquals(1, sequences.size(), "Missing combat sequence");
            assertTrue(sequences.getFirst() > previous);
            previous = sequences.getFirst();
            var combat = CombatInvocationsNotify.parseFrom(body);
            assertEquals(previous, combat.getClientSequenceId());
            assertEquals(1, combat.getInvokeListCount());
            var entry = combat.getInvokeList(0);
            assertEquals(16, entry.getArgumentTypeValue());
            assertEquals(1, entry.getForwardTypeValue());
            assertEquals(target.getId(), EvtBeingHealedNotify.parseFrom(entry.getCombatData()).getTargetId());
        }
    }

    @Test
    void heraldAndTaggedHealsUseClientFloatFieldsEvenWhenCapped() throws Exception {
        qiqi.setId(101);
        ally.setId(102);
        for (var target : List.of(qiqi, ally)) {
            boolean self = target == qiqi;
            var packet = self
                    ? new PacketEvtBeingHealedNotify(qiqi, target, 3932.9658f, 3932.9658f)
                    : new PacketEvtBeingHealedNotify(qiqi, target, 492.09534f, 159.21582f, "test");
            // Inspect the nested payload independently of the generated heal schema.
            var fields = UnknownFieldSet.parseFrom(healPayload(packet));
            assertEquals(List.of(101L), fields.getField(1).getVarintList());
            assertEquals(List.of((long) target.getId()), fields.getField(7).getVarintList());
            int bits = Float.floatToRawIntBits(self ? 3932.9658f : 159.21582f);
            assertEquals(List.of(bits), fields.getField(4).getFixed32List());
            int requested = Float.floatToRawIntBits(self ? 3932.9658f : 492.09534f);
            assertEquals(List.of(requested), fields.getField(15).getFixed32List());
            assertFalse(fields.hasField(20001));
            assertFalse(fields.hasField(20003));
            assertFalse(fields.hasField(11));
            if (!self) assertEquals("test", fields.getField(10).getLengthDelimitedList().getFirst().toStringUtf8());
        }
    }

    @Test
    void dionaBurstFieldCarriesTheRestoredAmountAfterSwapping() throws Exception {
        var diona = member(10000039);
        diona.setId(103);
        ally.setId(104);
        var packet = new PacketEvtBeingHealedNotify(diona, ally, 3000f, 725.5f);
        var fields = UnknownFieldSet.parseFrom(healPayload(packet));
        assertEquals(List.of(103L), fields.getField(1).getVarintList());
        assertEquals(List.of(104L), fields.getField(7).getVarintList());
        assertEquals(List.of(Float.floatToRawIntBits(725.5f)), fields.getField(4).getFixed32List());
        assertEquals(List.of(Float.floatToRawIntBits(3000f)), fields.getField(15).getFixed32List());
    }

    @Test
    void anotherHealerTargetingQiqiUsesTheSameDisplayPacket() throws Exception {
        var packet = new PacketEvtBeingHealedNotify(ally, qiqi, 1500f, 500f);
        var heal = EvtBeingHealedNotify.parseFrom(healPayload(packet));
        assertEquals(1500f, heal.getHealAmount());
        assertEquals(500f, heal.getRealHealAmount());
        assertTrue(heal.getUnknownFields().asMap().isEmpty());
    }

    private static byte[] healPayload(PacketEvtBeingHealedNotify packet) throws Exception {
        assertEquals(4369, packet.getOpcode());
        var combat = CombatInvocationsNotify.parseFrom(packet.getData());
        return combat.getInvokeList(0).getCombatData().toByteArray();
    }

    @Test
    void attacksBurstAndReviveDoNotStartTheHerald() {
        for (int id : new int[] {10351, 10353, 10355}) {
            QiqiEHealHelper.onSkillStart(player, qiqi, id);
        }
        QiqiEHealHelper.onSkillStart(player, ally, 10352);
        assertTrue(times.isEmpty());
    }

    @ParameterizedTest
    @ValueSource(ints = {200, 1000})
    void castAndThreePulsesFollowTheActiveAvatar(int tickMs) {
        Configuration.GAME_INFO.tickRateMs = tickMs;
        QiqiEHealHelper.start(player, qiqi, scheduler);
        advanceTo(4);
        team.setCurrentCharacterIndex(1);
        QiqiEHealHelper.clearEntityState(qiqi.getId());
        advanceTo(10);
        team.setCurrentCharacterIndex(0);
        advanceTo(15);
        assertNull(scheduler.getTask(0));
        advanceTo(30);
        assertEquals(List.of(0, 5000, 10000, 15000), times);
        assertEquals(List.of(qiqi, ally, ally, qiqi), targets);
        assertEquals(1146.5507f, amounts.getFirst(), 0.001f);
    }

    @Test
    void recastReplacesTheTimerAndLogoutCancelsIt() {
        QiqiEHealHelper.start(player, qiqi, scheduler);
        var stale = scheduler.getTask(0);
        advanceTo(7);
        QiqiEHealHelper.start(player, qiqi, scheduler);
        stale.run();
        advanceTo(13);
        QiqiEHealHelper.clearPlayerState(player);
        advanceTo(30);
        assertEquals(List.of(0, 5000, 7000, 12000), times);
        assertNull(scheduler.getTask(1));
    }

    @Test
    void removingQiqiFromThePartyStopsTheHerald() {
        QiqiEHealHelper.start(player, qiqi, scheduler);
        team.getActiveTeam().remove(qiqi);
        advanceTo(20);
        assertEquals(List.of(0), times);
        assertNull(scheduler.getTask(0));
    }

    @Test
    void scalesFromBoostedTalentAndCurrentBonuses() {
        var skills = GameData.getAvatarSkillDataMap();
        var talents = GameData.getProudSkillDataMap();
        var oldSkill = skills.put(10352, new AvatarSkillData() {
            @Override
            public int getProudSkillGroupId() {
                return 3532;
            }
        });
        var oldTalent = talents.put(353213, new ProudSkillData() {
            @Override
            public float[] getParamList() {
                return new float[] {0.2244f, 185.388f, 1.479f, 1239.1239f};
            }
        });
        try {
            QiqiEHealHelper.start(player, qiqi, scheduler);
            qiqi.setFightProperty(FightProperty.FIGHT_PROP_CUR_ATTACK, 2000f);
            qiqi.setFightProperty(FightProperty.FIGHT_PROP_HEAL_ADD, 0.3f);
            ally.setFightProperty(FightProperty.FIGHT_PROP_HEALED_ADD, 0.2f);
            team.setCurrentCharacterIndex(1);
            advanceTo(5);
            assertEquals(2718.1239f, amounts.getFirst(), 0.01f);
            assertEquals((2000f * 1.479f + 1239.1239f) * 1.5f, amounts.get(1), 0.01f);
        } finally {
            if (oldSkill == null) skills.remove(10352);
            else skills.put(10352, oldSkill);
            if (oldTalent == null) talents.remove(353213);
            else talents.put(353213, oldTalent);
        }
    }

    @Test
    void onlyHeraldActionsAreHandledByTheTimer() {
        var data = new AbilityData();
        data.abilityName = "Avatar_Qiqi_ElementalArt_Bullet";
        var herald = new AbilityModifier();
        herald.onAdded = new AbilityModifierAction[] {new AbilityModifierAction()};
        herald.onThinkInterval = new AbilityModifierAction[] {new AbilityModifierAction()};
        var hit = new AbilityModifier();
        hit.onAdded = new AbilityModifierAction[] {new AbilityModifierAction()};
        data.modifiers = Map.of("Qiqi_ElementalArt_HealHp_Handler", herald,
                "HealHp_Teammate_Modifier", hit);
        data.initialize();
        assertEquals(3, data.localIdToAction.size());
        for (var action : data.localIdToAction.values()) {
            assertEquals(action != hit.onAdded[0], QiqiEHealHelper.isHeraldPulse(data, action));
        }
        data.abilityName = "Avatar_Qiqi_ElementalBurst";
        assertFalse(QiqiEHealHelper.isHeraldPulse(data, herald.onAdded[0]));
    }
}
