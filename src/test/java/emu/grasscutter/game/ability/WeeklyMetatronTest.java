package emu.grasscutter.game.ability;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.binout.AbilityData;
import emu.grasscutter.data.binout.AbilityModifier;
import emu.grasscutter.data.excels.monster.MonsterData;
import emu.grasscutter.game.avatar.Avatar;
import emu.grasscutter.game.entity.EntityAvatar;
import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.props.SceneType;
import emu.grasscutter.game.systems.TestPlayers;
import emu.grasscutter.game.world.Position;
import emu.grasscutter.game.world.TestWorld;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.AbilityMetaModifierChangeOuterClass.AbilityMetaModifierChange;
import emu.grasscutter.net.proto.CombatInvocationsNotifyOuterClass.CombatInvocationsNotify;
import emu.grasscutter.net.proto.EvtSetAttackTargetInfoOuterClass.EvtSetAttackTargetInfo;
import emu.grasscutter.utils.JsonUtils;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
class WeeklyMetatronTest {
    @Test
    void trackingAttachmentDoesNotGrantInvincibility() throws Exception {
        var ability = new AbilityData();
        ability.abilityName = "Monster_Metatron_S01_StageControl";
        ability.modifiers = new LinkedHashMap<>();
        for (int i = 0; i < 19; i++) ability.modifiers.put("slot" + i, new AbilityModifier());
        var protection = new AbilityModifier();
        protection.state = AbilityModifier.State.Invincible;
        var tracking = new AbilityModifier();
        ability.modifiers.put("Monster_Metatron_S01_Invincible", protection);
        ability.modifiers.put("Monster_Metatron_S01_RandomAtk_Track", tracking);
        // Captured child of RandomAtk, eight seconds after the character entered.
        var change = AbilityMetaModifierChange.parseFrom(
                HexFormat.of().parseHex("38137208180e28ccb0ff9e077801"));
        assertSame(tracking, AbilityManager.resolveMetatronModifier(ability, change));
        assertSame(protection, AbilityManager.resolveMetatronModifier(
                ability, change.toBuilder().clearAttachedInstancedModifier().build()));
        ability.abilityName = "other";
        assertSame(protection, AbilityManager.resolveMetatronModifier(ability, change));
    }

    @Test
    void alertOnceWithHostTargetAndRetargetOnSwitch() throws Exception {
        var player = new TestPlayers.TestPlayer(TestPlayers.server(), 3);
        var sent = new ArrayList<BasePacket>();
        var scene = new TestWorld.TestScene(TestWorld.create(player), 20412, SceneType.SCENE_DUNGEON) {
            @Override public void broadcastPacket(BasePacket packet) { sent.add(packet); }
        };
        player.setScene(scene);
        player.getPosition().set(14, 0, 0);
        var team = player.getTeamManager().getActiveTeam();
        var member = new Avatar() {
            @Override public TestPlayers.TestPlayer getPlayer() { return player; }
        };
        member.setCurrentHp(100f);
        var avatar = new EntityAvatar(scene, member);

        team.add(avatar);
        scene.getEntities().put(avatar.getId(), avatar);
        var data = JsonUtils.decode("{id:29170103,hpBase:100,affix:[]}", MonsterData.class);
        var boss = new EntityMonster(scene, data, new Position(), new Position(), 1);
        boss.setGroupId(220412001);
        boss.setConfigId(1001);
        scene.getEntities().put(boss.getId(), boss);
        var view = boss.toProto();
        assertEquals(101, view.getMonster().getInitPoseId());
        assertEquals(avatar.getId(), view.getMonster().getAttackTargetId());
        assertTrue(view.getEntityAuthorityInfo().getAiInfo().containsAiThreatMap(avatar.getId()));
        assertFalse(view.getEntityAuthorityInfo().getAiInfo().getIsEnteredCombat());
        boss.onTick(1);
        boss.onTick(2);
        assertEquals(2, sent.size());
        assertEquals(PacketOpcodes.MonsterForceAlertNotify, sent.getFirst().getOpcode());
        var target = EvtSetAttackTargetInfo.parseFrom(CombatInvocationsNotify
                .parseFrom(sent.getLast().getData()).getInvokeList(0).getCombatData());
        assertEquals(boss.getId(), target.getEntityId());
        assertEquals(avatar.getId(), target.getAttackTargetId());
        var next = new EntityAvatar(scene, avatar.getAvatar());

        team.set(0, next);
        scene.getEntities().put(next.getId(), next);
        boss.onTick(3);
        assertEquals(3, sent.size());
        assertEquals(next.getId(), EvtSetAttackTargetInfo.parseFrom(CombatInvocationsNotify
                .parseFrom(sent.getLast().getData()).getInvokeList(0).getCombatData()).getAttackTargetId());
        boss.setGroupId(220412002);
        assertFalse(boss.isWeeklyMetatron());
        assertEquals(0, boss.toProto().getMonster().getAttackTargetId());
    }
}
