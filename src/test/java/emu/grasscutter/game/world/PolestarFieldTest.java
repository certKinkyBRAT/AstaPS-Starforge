package emu.grasscutter.game.world;

import static emu.grasscutter.game.world.PolestarField.*;
import static org.junit.jupiter.api.Assertions.*;

import com.google.protobuf.ByteString;
import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.binout.AbilityData;
import emu.grasscutter.data.binout.AbilityModifier.AbilityModifierAction;
import emu.grasscutter.data.excels.avatar.AvatarData;
import emu.grasscutter.data.excels.avatar.AvatarSkillDepotData;
import emu.grasscutter.data.excels.monster.MonsterData;
import emu.grasscutter.data.excels.scene.SceneData;
import emu.grasscutter.game.ability.Ability;
import emu.grasscutter.game.ability.actions.ActionCopyGlobalValue;
import emu.grasscutter.game.ability.actions.ActionCreateGadget;
import emu.grasscutter.game.ability.actions.ActionSetGlobalValue;
import emu.grasscutter.game.avatar.Avatar;
import emu.grasscutter.game.dps.DPSEntity;
import emu.grasscutter.game.entity.*;
import emu.grasscutter.game.props.ElementType;
import emu.grasscutter.game.systems.TestPlayers;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.proto.AbilityInvokeArgumentOuterClass.AbilityInvokeArgument;
import emu.grasscutter.net.proto.AbilityInvokeEntryHeadOuterClass.AbilityInvokeEntryHead;
import emu.grasscutter.net.proto.AbilityInvokeEntryOuterClass.AbilityInvokeEntry;
import emu.grasscutter.net.proto.AbilityMetaModifierChangeOuterClass.AbilityMetaModifierChange;
import emu.grasscutter.net.proto.AbilityScalarValueEntryOuterClass.AbilityScalarValueEntry;
import emu.grasscutter.net.proto.AbilityStringOuterClass.AbilityString;
import emu.grasscutter.net.proto.AttackResultOuterClass.AttackResult;
import emu.grasscutter.net.proto.ClientAbilityChangeNotifyOuterClass.ClientAbilityChangeNotify;
import emu.grasscutter.net.proto.EvtCreateGadgetNotifyOuterClass.EvtCreateGadgetNotify;
import emu.grasscutter.net.proto.ForwardTypeOuterClass.ForwardType;
import emu.grasscutter.net.proto.ModifierActionOuterClass.ModifierAction;
import emu.grasscutter.net.proto.ServerGlobalValueChangeNotifyOuterClass.ServerGlobalValueChangeNotify;
import emu.grasscutter.server.packet.recv.HandlerClientAbilityChangeNotify;
import emu.grasscutter.server.packet.send.PacketAbilityInvocationsNotify;
import emu.grasscutter.server.packet.send.PacketServerGlobalValueChangeNotify;
import emu.grasscutter.utils.JsonUtils;
import emu.grasscutter.utils.Utils;
import it.unimi.dsi.fastutil.ints.IntSet;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
class PolestarFieldTest {
    private final AtomicLong nanos = new AtomicLong();
    private final TestPlayers.TestPlayer player = new TestPlayers.TestPlayer(TestPlayers.server(), 74921);
    private final Scene scene = new Scene(new World(player),
            JsonUtils.decode("{id:3}", SceneData.class), nanos::get) {
        @Override public void broadcastPacket(BasePacket packet) {}
    };
    private final PolestarField field = scene.getPolestar();
    private EntityTeam team;
    private EntityAvatar first, second;
    private DPSEntity enemy;
    private int nextId = 50001;

    @BeforeEach
    void setup() {
        player.setWorld(scene.getWorld());
        player.setScene(scene);
        player.getPosition().set(0, 0, 0);
        scene.getPlayers().add(player);
        team = new EntityTeam(player);
        player.getTeamManager().setEntity(team);
        first = member(10000015);
        second = member(10000031);
        enemy = new DPSEntity(scene, JsonUtils.decode(
                "{id:20010101,type:'MONSTER_ORDINARY',hpBase:1000,hpDrops:[],defenseBase:200}", MonsterData.class),
                new Position(4, 0, 0), new Position(), 90);
        scene.getEntities().put(enemy.getId(), enemy);
    }

    private EntityAvatar member(int id) {
        var data = JsonUtils.decode("{id:" + id + ",name:'Test'}", AvatarData.class);
        var member = new EntityAvatar(scene, new Avatar() {
            @Override public int getAvatarId() { return id; }
            @Override public AvatarData getAvatarData() { return data; }
            @Override public AvatarSkillDepotData getSkillDepot() { return new AvatarSkillDepotData(); }
            @Override public IntSet getTalentIdList() { return IntSet.of(); }
            @Override public TestPlayers.TestPlayer getPlayer() { return player; }
        });
        player.getTeamManager().getActiveTeam().add(member);
        scene.getEntities().put(member.getId(), member);
        return member;
    }

    private EntityClientGadget spawn(int id, int x) {
        return spawn(id, x, first);
    }

    private EntityClientGadget spawn(int id, int x, EntityAvatar owner) {
        var gadget = new EntityClientGadget(scene, player, EvtCreateGadgetNotify.newBuilder()
                .setEntityId(nextId++).setConfigId(id).setOwnerEntityId(owner.getId())
                .setInitPos(new Position(x, 0, 0).toProto()).build());
        scene.onPlayerCreateGadget(gadget);
        tick(scene.getSceneTime());
        return gadget;
    }

    private void tick(int time) {
        nanos.set(time * 1_000_000L);
        field.tick(scene, scene.getSceneTime());
    }

    private void hit(GameEntity attacker, ElementType element) {
        scene.handleAttack(AttackResult.newBuilder().setAttackerId(attacker.getId())
                .setDefenseId(enemy.getId()).setElementType(element.getValue()).setDamage(10).build());
    }

    private float value(GameEntity entity, String key) {
        return entity.getGlobalAbilityValues().getOrDefault(key, 0f);
    }

    private int packets(GameEntity entity, String key, float expected) throws Exception {
        int count = 0;
        for (var packet : player.sent) {
            if (!(packet instanceof PacketServerGlobalValueChangeNotify)) continue;
            var report = ServerGlobalValueChangeNotify.parseFrom(packet.getData());
            if (report.getEntityId() == entity.getId() && report.getKeyHash() == Utils.abilityHash(key)
                    && report.getValue() == expected) count++;
        }
        return count;
    }

    @Test
    void delayedClientReportsCannotSplitMityasPartyFromTheUi() throws Exception {
        var mitya = member(10000136);
        member(10000133);
        spawn(MITYA_FIELD, 0, mitya);
        for (int i = 0; i < 12; i++) hit(mitya, ElementType.Electric);
        tick(4000);
        for (int i = 0; i < 4; i++) hit(second, ElementType.Ice);
        tick(7200);
        report(team, UI, 4, false);
        report(team, COUNT, null, false);
        assertEquals(12, value(team, UI));
        assertEquals(4, value(team, COUNT));
        assertEquals(2, packets(team, UI, 12));
        tick(8000);
        tick(8100);
        for (var avatar : player.getTeamManager().getActiveTeam()) {
            report(avatar, BONUS, 12, avatar == mitya);
            assertEquals(4, value(avatar, BONUS));
            assertEquals(2, packets(avatar, BONUS, 4));
        }
        report(mitya, BONUS, 4, false);
        assertEquals(2, packets(mitya, BONUS, 4));
        tick(11200);
        report(team, UI, null, true);
        report(mitya, BONUS, null, false);
        assertEquals(4, value(team, UI));
        assertEquals(4, value(mitya, BONUS));
        tick(12000);
        assertEquals(0, value(team, UI));
        assertEquals(0, value(mitya, BONUS));
        assertEquals(0, packets(team, COUNT, 0));
    }

    private void report(GameEntity entity, String key, Integer value, boolean hash) throws Exception {
        report(entity, key, value, hash, 0);
    }

    private void report(GameEntity entity, String key, Integer value, boolean hash, int localId) throws Exception {
        var name = AbilityString.newBuilder();
        if (hash) name.setHash(Utils.abilityHash(key));
        else name.setStr(key);
        var scalar = AbilityScalarValueEntry.newBuilder().setKey(name);
        if (value != null) scalar.setFloatValue(value);
        var invoke = AbilityInvokeEntry.newBuilder().setEntityId(entity.getId())
                .setHead(AbilityInvokeEntryHead.newBuilder().setLocalId(localId))
                .setArgumentType(value == null
                        ? AbilityInvokeArgument.AbilityInvokeArgument_ABILITY_META_CLEAR_GLOBAL_FLOAT_VALUE
                        : AbilityInvokeArgument.AbilityInvokeArgument_ABILITY_META_GLOBAL_FLOAT_VALUE)
                .setForwardType(ForwardType.ForwardType_FORWARD_TO_HOST)
                .setAbilityData(scalar.build().toByteString());
        player.getSession().setPlayer(player);
        new HandlerClientAbilityChangeNotify().handle(player.getSession(), new byte[0],
                ClientAbilityChangeNotify.newBuilder().addInvokes(invoke).build().toByteArray());
        player.getAbilityInvokeHandler().update(player);
    }

    @Test
    void swapRepairsUiDriftAndLocalActionsCannotRebroadcastOldBonuses() throws Exception {
        spawn(MITYA_FIELD, 0, member(10000136));
        hit(first, ElementType.Ice);
        tick(4000);
        var newcomer = member(10000133);
        player.getTeamManager().setCurrentCharacterIndex(3);
        team.getGlobalAbilityValues().put(UI, 0f);
        player.sent.clear();
        tick(4200);
        tick(4400);
        assertEquals(1, value(team, UI));
        assertEquals(1, value(newcomer, BONUS));
        assertEquals(1, packets(team, UI, 1));
        assertEquals(1, packets(newcomer, BONUS, 1));
        report(newcomer, BONUS, 12, true, 65538);
        assertEquals(2, packets(newcomer, BONUS, 1));
        assertFalse(player.sent.stream().anyMatch(PacketAbilityInvocationsNotify.class::isInstance));
    }

    @Test
    void lateReportsAfterExitCannotRestoreOrRelayStacksButOtherGlobalsStillWork() throws Exception {
        spawn(DUNGEON, 0);
        hit(first, ElementType.Ice);
        tick(4000);
        field.leave(player);
        player.sent.clear();
        report(team, UI, 1, true);
        report(team, COUNT, 1, false);
        report(first, BONUS, 1, false);
        assertEquals(0, value(team, UI));
        assertEquals(0, value(team, COUNT));
        assertEquals(0, value(first, BONUS));
        assertEquals(1, packets(first, BONUS, 0));
        assertFalse(player.sent.stream().anyMatch(PacketAbilityInvocationsNotify.class::isInstance));
        report(team, "unrelated", 7, false);
        assertEquals(7, value(team, "unrelated"));
        assertTrue(player.sent.stream().anyMatch(PacketAbilityInvocationsNotify.class::isInstance));
        report(team, "unrelated", null, false);
        assertFalse(team.getGlobalAbilityValues().containsKey("unrelated"));
    }

    @Test
    void mityaTakesOverPrismWithoutBreakingTheFourSecondWindow() throws Exception {
        var mitya = member(10000136);
        var sandrone = member(10000133);
        player.getTeamManager().setCurrentCharacterIndex(2);
        var prism = spawn(PRISM, 4);
        for (int i = 0; i < 4; i++) hit(mitya, ElementType.Electric);
        tick(800);
        var mobile = spawn(41136005, 0, mitya);
        scene.onPlayerDestroyGadget(prism.getId());
        player.getTeamManager().setCurrentCharacterIndex(3);
        tick(1000);
        assertEquals(1, value(sandrone, INSIDE));
        assertEquals(0, value(mitya, INSIDE));
        var partner = spawn(41136001, 3, mitya);
        for (int i = 0; i < 4; i++) hit(partner, ElementType.Electric);
        tick(3200);
        assertEquals(8, value(team, COUNT));
        for (int i = 0; i < 5; i++) hit(first, ElementType.Ice);
        tick(3999);
        assertEquals(12, value(team, COUNT));
        tick(4000);
        assertEquals(1, packets(team, UI, 12));
        assertEquals(1, packets(mitya, BONUS, 12));
        assertEquals(1, packets(sandrone, BONUS, 12));
        tick(7100);
        assertSame(mobile, scene.getEntityById(mobile.getId()));
        assertEquals(1, value(team, MODE));
        scene.onPlayerDestroyGadget(mobile.getId());
        tick(7200);
        assertEquals(0, value(sandrone, INSIDE));
        tick(9199);
        assertEquals(1, value(team, MODE));
        tick(9200);
        assertEquals(0, value(team, MODE));
        assertEquals(0, value(mitya, BONUS));
        assertEquals(0, value(team, UI));
    }

    @Test
    void mobileFieldUsesCurrentPositionAndRetiresTheTemporaryReactionCenter() {
        var mitya = member(10000136);
        PolestarField.onModifier(enemy, "StarSuperconductor_Targeting");
        tick(100);
        var mobile = spawn(41136005, 0, mitya);
        mobile.getPosition().setX(30);
        tick(300);
        assertEquals(0, value(first, INSIDE));
        player.getPosition().setX(30);
        tick(600);
        assertEquals(1, value(first, INSIDE));
        hit(first, ElementType.Ice);
        assertEquals(0, value(team, COUNT));
        enemy.getPosition().setX(32);
        hit(mitya, ElementType.Electric);
        assertEquals(1, value(team, COUNT));
        PolestarField.onModifier(enemy, "StarSuperconductor_Targeting");
        scene.onPlayerDestroyGadget(mobile.getId());
        tick(700);
        tick(2700);
        assertEquals(0, value(team, MODE));
    }

    @Test
    void overlappingMobileFieldDoesNotDoubleCountOrStealAPrismRefresh() {
        var mitya = member(10000136);
        var mobile = spawn(41136005, 0, mitya);
        var prism = spawn(PRISM, 3);
        tick(5000);
        PolestarField.onModifier(enemy, "StarSuperconductor_Targeting");
        hit(mitya, ElementType.Electric);
        assertEquals(1, value(team, COUNT));
        scene.onPlayerDestroyGadget(mobile.getId());
        tick(8100);
        assertSame(prism, scene.getEntityById(prism.getId()));
        assertEquals(1, value(team, UI));
        assertEquals(1, value(first, INSIDE));
        tick(11000);
        assertNull(scene.getEntityById(prism.getId()));
    }

    @Test
    void shardCreationDoesNotReplayASecondFieldOrTouchThePartner() {
        var mitya = member(10000136);
        var partner = spawn(41136001, 1, mitya);
        assertEquals(0, value(team, MODE));
        var ability = new Ability(JsonUtils.decode(
                "{abilityName:'Avatar_Mitya_Shard_CreateShard',modifiers:{}}", AbilityData.class),
                mitya, player);
        var create = new AbilityModifierAction();
        create.gadgetID = 41136005;
        create.campTargetType = "All";
        var handler = new ActionCreateGadget();
        assertTrue(handler.execute(ability, create, ByteString.EMPTY, mitya));
        var mobile = spawn(41136005, 0, mitya);
        assertTrue(handler.execute(ability, create, ByteString.EMPTY, mitya));
        assertEquals(1, scene.getEntities().values().stream()
                .filter(e -> e instanceof EntityBaseGadget g && g.getGadgetId() == 41136005).count());
        assertSame(partner, scene.getEntityById(partner.getId()));
        assertSame(mobile, scene.getEntityById(mobile.getId()));
    }

    @Test
    void releasesTwelveOnceToTeamAndBothAvatarsThenCountsANewWindow() throws Exception {
        spawn(DUNGEON, 0);
        var summon = spawn(41049011, 0);
        for (int i = 0; i < 6; i++) hit(first, ElementType.Ice);
        player.getTeamManager().setCurrentCharacterIndex(1);
        for (int i = 0; i < 8; i++) hit(summon, ElementType.Electric);
        tick(3999);
        assertEquals(12, value(team, COUNT));
        assertEquals(0, value(team, UI));
        assertEquals(0, value(first, INSIDE));
        assertEquals(1, value(second, INSIDE));
        tick(4000);
        tick(4400);
        assertEquals(0, value(team, COUNT));
        assertEquals(1, packets(team, UI, 12));
        assertEquals(1, packets(first, BONUS, 12));
        assertEquals(1, packets(second, BONUS, 12));
        assertEquals(140, enemy.getTotalDamage());
        hit(second, ElementType.Electric);
        tick(8000);
        assertEquals(1, value(team, UI));
        assertEquals(1, value(first, BONUS));
        tick(12000);
        assertEquals(0, value(team, UI));
        assertEquals(0, value(second, BONUS));
    }

    @Test
    void delayedCopiesAndResetsCannotOverwriteASecondFullWindow() throws Exception {
        spawn(DUNGEON, 0);
        var ability = new Ability(JsonUtils.decode(
                "{abilityName:'TeamAbility_StarSuperconductor',modifiers:{}}", AbilityData.class),
                team, player);
        var copy = new AbilityModifierAction();
        copy.srcTarget = "Team";
        copy.srcKey = COUNT;
        copy.dstTarget = "CurTeamAvatars";
        copy.dstKey = BONUS;
        var reset = new AbilityModifierAction();
        reset.key = COUNT;
        for (int i = 0; i < 12; i++) hit(first, ElementType.Ice);
        tick(4000);
        hit(second, ElementType.Electric);
        assertTrue(new ActionCopyGlobalValue().execute(ability, copy, ByteString.EMPTY, first));
        assertTrue(new ActionSetGlobalValue().execute(ability, reset, ByteString.EMPTY, team));
        assertEquals(12, value(first, BONUS));
        assertEquals(1, value(team, COUNT));
        for (int i = 0; i < 11; i++) hit(first, ElementType.Ice);
        tick(8000);
        assertEquals(2, packets(team, UI, 12));
        assertEquals(2, packets(first, BONUS, 12));
        assertEquals(0, packets(team, COUNT, 0));
    }

    @Test
    void exitClearsPartyAndUiAfterGraceAndReentryCancelsPendingExit() throws Exception {
        spawn(WORLD, 0);
        hit(first, ElementType.Ice);
        tick(4000);
        player.getPosition().setX(16);
        tick(4200);
        assertEquals(0, value(first, INSIDE));
        tick(6100);
        assertEquals(1, value(team, MODE));
        player.getPosition().setX(15);
        tick(6199);
        tick(6400);
        assertEquals(1, value(team, UI));
        hit(first, ElementType.Ice);
        player.getPosition().setY(5.01f);
        tick(6500);
        tick(8500);
        assertEquals(0, value(team, MODE));
        assertEquals(0, value(team, UI));
        assertEquals(0, value(team, COUNT));
        assertEquals(1, packets(first, MODE, 0));
        assertEquals(1, packets(second, MODE, 0));
        assertEquals(0, value(second, BONUS));
    }

    @Test
    void countsOnlyQualifyingHitsAndOnlyOnceInOverlappingFields() {
        spawn(70950240, 0);
        hit(first, ElementType.Ice);
        assertEquals(0, value(team, MODE));
        spawn(WORLD, 0);
        spawn(DUNGEON, 0);
        hit(first, ElementType.Fire);
        hit(first, ElementType.None);
        enemy.getPosition().setX(15.01f);
        hit(first, ElementType.Ice);
        enemy.getPosition().set(15, 5, 0);
        hit(first, ElementType.Electric);
        field.onHit(scene, first, enemy, ElementType.Ice, 0);
        field.onHit(scene, enemy, enemy, ElementType.Ice, 10);
        player.getPosition().setX(-16);
        hit(first, ElementType.Ice);
        assertEquals(1, value(team, COUNT));
    }

    @Test
    void timerRefreshExtendsPrismAndExpiryDoesNotRemoveShadow() {
        var prism = spawn(PRISM, 0);
        var shadow = spawn(70950240, 0);
        tick(5000);
        PolestarField.onModifier(prism, "ElementAbility_StarSuperconductor_Timer");
        tick(10999);
        assertSame(prism, scene.getEntityById(prism.getId()));
        tick(11000);
        assertNull(scene.getEntityById(prism.getId()));
        assertFalse(player.getTeamManager().getGadgets().contains(prism));
        tick(13000);
        assertEquals(0, value(team, MODE));
        assertSame(shadow, scene.getEntityById(shadow.getId()));
    }

    @Test
    void nativeReactionBeforeGadgetUsesFixedImpactPointAndYieldsToRealPrism() throws Exception {
        String name = "ElementAbility_StarSuperconductor";
        var data = JsonUtils.decode("{abilityName:'" + name
                + "',modifiers:{StarSuperconductor_Targeting:{}}}", AbilityData.class);
        var previous = GameData.getAbilityDataMap().put(name, data);
        try {
            var change = AbilityMetaModifierChange.newBuilder()
                    .setParentAbilityName(AbilityString.newBuilder().setStr(name))
                    .setAction(ModifierAction.ModifierAction_ADDED).setApplyEntityId(first.getId()).build();
            player.getAbilityManager().onAbilityInvoke(AbilityInvokeEntry.newBuilder()
                    .setArgumentType(AbilityInvokeArgument.AbilityInvokeArgument_ABILITY_META_MODIFIER_CHANGE)
                    .setHead(AbilityInvokeEntryHead.newBuilder().setInstancedModifierId(10))
                    .setEntityId(enemy.getId()).setAbilityData(change.toByteString()).build());
            hit(first, ElementType.Ice);
            assertEquals(1, value(team, COUNT));
            enemy.getPosition().setX(20);
            hit(first, ElementType.Ice);
            assertEquals(1, value(team, COUNT));
            var prism = spawn(PRISM, 4);
            scene.onPlayerDestroyGadget(prism.getId());
            tick(200);
            tick(2200);
            assertEquals(0, value(team, MODE));
        } finally {
            GameData.getAbilityDataMap().compute(name, (key, unused) -> previous);
        }
    }

    @Test
    void nearbyReactionRenewsLifetimeWithoutMovingTheCenterOrResettingCount() {
        var prism = spawn(PRISM, 0);
        tick(3000);
        hit(first, ElementType.Ice);
        enemy.getPosition().setX(12);
        PolestarField.onModifier(enemy, "StarSuperconductor_Targeting");
        tick(4000);
        assertEquals(1, value(team, UI));
        tick(6100);
        assertSame(prism, scene.getEntityById(prism.getId()));
        player.getPosition().setX(17);
        tick(6300);
        assertEquals(0, value(first, INSIDE));
        tick(8300);
        assertEquals(0, value(team, MODE));
        tick(9000);
        assertNull(scene.getEntityById(prism.getId()));
    }

    @Test
    void removalAndSceneTransferClearOnlyStellarConduct() {
        var prism = spawn(PRISM, 0);
        hit(first, ElementType.Ice);
        scene.onPlayerDestroyGadget(prism.getId());
        tick(100);
        first.getGlobalAbilityValues().put(MODE, 2f);
        tick(2100);
        assertEquals(2, value(first, MODE));
        assertEquals(0, value(second, MODE));
        spawn(DUNGEON, 0);
        hit(second, ElementType.Electric);
        field.leave(player);
        assertEquals(0, value(team, COUNT));
        assertEquals(0, value(team, MODE));
        assertEquals(0, value(first, MODE));
    }
}
