package emu.grasscutter.game.dungeons.challenge;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.binout.AbilityData;
import emu.grasscutter.data.binout.AbilityModifier;
import emu.grasscutter.game.avatar.Avatar;
import emu.grasscutter.game.entity.EntityAvatar;
import emu.grasscutter.game.props.SceneType;
import emu.grasscutter.game.systems.TestPlayers;
import emu.grasscutter.game.world.TestWorld;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.proto.AbilityMetaModifierChangeOuterClass.AbilityMetaModifierChange;
import emu.grasscutter.net.proto.ChallengeDataNotifyOuterClass.ChallengeDataNotify;
import emu.grasscutter.net.proto.ModifierActionOuterClass.ModifierAction;
import emu.grasscutter.scripts.data.SceneGroup;
import emu.grasscutter.server.packet.send.PacketChallengeDataNotify;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
class FreezeLimitChallengeTest {
    @Test
    void onlyDistinctFreezesOfActiveAvatarAdvanceSecondCounter() throws Exception {
        var player = new TestPlayers.TestPlayer(TestPlayers.server(), 3);
        var packets = new ArrayList<BasePacket>();
        var scene = new TestWorld.TestScene(TestWorld.create(player), 3, SceneType.SCENE_WORLD) {
            @Override public void broadcastPacket(BasePacket packet) {
                if (packet instanceof PacketChallengeDataNotify) packets.add(packet);
            }
        };
        player.setScene(scene);
        var member = new Avatar() {
            @Override public TestPlayers.TestPlayer getPlayer() { return player; }
        };
        member.setCurrentHp(100f);
        var avatar = new EntityAvatar(scene, member);
        player.getTeamManager().getActiveTeam().add(avatar);
        int entityId = avatar.getId();
        scene.getEntities().put(entityId, avatar);
        var group = SceneGroup.of(133004441);
        group.timeTrial = true;
        var data = new AbilityData();
        data.abilityName = "ElementAbility_Freeze";
        data.modifiers = new LinkedHashMap<>();
        data.modifiers.put("FreezeModifier", new AbilityModifier());
        data.modifiers.put("UnrelatedModifier", new AbilityModifier());
        var map = GameData.getAbilityDataMap();
        var old = map.put(data.abilityName, data);
        try {
            var change = AbilityMetaModifierChange.newBuilder().setAction(ModifierAction.ModifierAction_ADDED);
            change.getParentAbilityNameBuilder().setStr(data.abilityName);
            var add = change.build();
            var remove = change.setAction(ModifierAction.ModifierAction_REMOVED).build();
            var trial = new FreezeLimitChallenge(scene, group, 6, 1, 2, 3);
            scene.setChallenge(trial);
            trial.start();
            trial.modifier(player, entityId, 19, 0, add.toBuilder().setModifierLocalId(1).build());
            trial.modifier(player, -1, 20, 0, add);
            for (int i = 0; i < 3; i++) {
                trial.modifier(player, entityId, 21, 0, add);
                trial.modifier(player, entityId, 21, 0, add);
                trial.modifier(player, entityId, 22, 0, add);
                trial.modifier(player, entityId, 21, 0, remove);
                trial.modifier(player, entityId, 22, 0, remove);
            }
            assertTrue(trial.inProgress());
            trial.modifier(player, entityId, 23, 0, add);
            assertFalse(trial.inProgress());
            assertFalse(trial.isSuccess());
            var retry = new FreezeLimitChallenge(scene, group, 6, 1, 2, 3);
            scene.setChallenge(retry);
            retry.start();
            var values = new ArrayList<Integer>();
            for (var packet : packets) {
                var value = ChallengeDataNotify.parseFrom(packet.getData());
                if (value.getParamIndex() == 2) values.add(value.getValue());
            }
            assertEquals(List.of(0, 1, 2, 3, 4, 0), values);
        } finally {
            if (old == null) map.remove(data.abilityName);
            else map.put(data.abilityName, old);
        }
    }
}
