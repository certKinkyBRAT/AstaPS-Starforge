package emu.grasscutter.game.dungeons;

import static org.junit.jupiter.api.Assertions.*;

import com.google.protobuf.ByteString;
import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.binout.AbilityData;
import emu.grasscutter.data.binout.AbilityModifier.AbilityModifierAction;
import emu.grasscutter.data.excels.GadgetData;
import emu.grasscutter.data.excels.dungeon.DungeonData;
import emu.grasscutter.data.excels.monster.MonsterData;
import emu.grasscutter.game.ability.Ability;
import emu.grasscutter.game.ability.actions.ActionCreateGadget;
import emu.grasscutter.game.avatar.Avatar;
import emu.grasscutter.game.entity.EntityAvatar;
import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.entity.GameEntity;
import emu.grasscutter.game.player.TeamManager;
import emu.grasscutter.game.props.FightProperty;
import emu.grasscutter.game.props.SceneType;
import emu.grasscutter.game.world.Position;
import emu.grasscutter.game.world.TestWorld;
import emu.grasscutter.net.proto.AbilityActionCreateGadgetOuterClass.AbilityActionCreateGadget;
import emu.grasscutter.scripts.data.SceneMonster;
import emu.grasscutter.utils.JsonUtils;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
class BeishtHeadTest {
    @Test
    void centerTargetStaysOnThePlatformWhenAHeadReplaysInitialize() {
        var player = new TestWorld.TestPlayer();
        var scene = new TestWorld.TestScene(TestWorld.create(player), 20120, SceneType.SCENE_DUNGEON);
        player.setScene(scene);
        var data = JsonUtils.decode("{id:26080101,hpBase:100,affix:[]}", MonsterData.class);
        var action = new AbilityModifierAction();
        action.gadgetID = 42608006;
        action.campTargetType = "SelfCamp";
        action.campID = 4001;
        var abilityData = new AbilityData();
        abilityData.abilityName = "Monster_Eldritch_Minor_Initialize";
        var create = new ActionCreateGadget();
        var gadgets = GameData.getGadgetDataMap();
        var old = gadgets.put(action.gadgetID, JsonUtils.decode("{id:42608006}", GadgetData.class));
        try {
            var head = new EntityMonster(scene, data, new Position(), new Position(), 1);
            head.setGroupId(220120001);
            var ability = new Ability(abilityData, head, null);
            int config = 1001;
            for (var origin : List.of(new Position(488.363f, 54.92f, 460.01f),
                    new Position(542.78f, 55.37f, 471.47f), new Position(535.13f, 77.86f, 459.95f))) {
                head.setConfigId(config++);
                head.move(origin, new Position());
                var payload = head.getConfigId() == 1003
                        ? AbilityActionCreateGadget.newBuilder().setPos(origin.toProto()).build().toByteString()
                        : ByteString.EMPTY;
                assertTrue(create.execute(ability, action, payload, head));
                assertEquals(1, scene.getEntities().size());
                var marker = scene.getEntities().values().iterator().next();
                assertEquals(0, marker.getPosition().computeDistance(
                        new Position(524.89f, 80.51267f, 460.01f)), .001);
                assertEquals(0, head.getPosition().computeDistance(origin), .001);
            }
            head.setGroupId(0);
            assertTrue(create.execute(ability, action, ByteString.EMPTY, head));
            assertEquals(0, scene.getEntities().values().iterator().next()
                    .getPosition().computeDistance(head.getPosition()), .001);
        } finally {
            if (old == null) gadgets.remove(action.gadgetID);
            else gadgets.put(action.gadgetID, old);
        }
    }

    @Test
    void inwardTurnsRespectTheOriginalSideAndPreserveAttackHeight() {
        for (int yaw : new int[] {0, 90, 180, 270, 315}) {
            double angle = Math.toRadians(yaw);
            var pos = new Position(524.89f - (float) Math.sin(angle) * 36, 55.37f,
                    460.01f - (float) Math.cos(angle) * 36);
            var rot = new Position(2, yaw + 180, 3);
            assertTrue(BeishtArena.adjust(pos, rot));
            assertEquals(yaw, rot.getY(), .01f);
            assertEquals(2, rot.getX());
            assertEquals(3, rot.getZ());
            assertFalse(BeishtArena.adjust(pos, rot));
        }
        var pos = new Position(524.89f, 55.37f, 450.01f);
        var rot = new Position(0, 0, 0);
        assertTrue(BeishtArena.adjust(pos, rot));
        assertEquals(441.60f, pos.getZ(), .01f);
        assertEquals(55.37f, pos.getY());
        pos.set(574.89f, 55.37f, 460.01f);
        assertTrue(BeishtArena.adjust(pos, rot));
        assertEquals(560.89f, pos.getX(), .01f);
        assertEquals(270f, rot.getY());
        rot.set(0, -70, 0);
        assertFalse(BeishtArena.adjust(pos, rot));
    }

    @Test
    void needsThreeDownedHeadsAndTheFinalSharedCount() {
        var player = new TestWorld.TestPlayer();
        var scene = new TestWorld.TestScene(TestWorld.create(player), 20120, SceneType.SCENE_DUNGEON) {
            @Override public void killEntity(GameEntity target, int attacker) {
                kills++;
                getEntities().remove(target.getId());
            }
        };
        player.setScene(scene);
        scene.setDungeonManager(new DungeonManager(scene,
                JsonUtils.decode("{id:1126,sceneId:20120}", DungeonData.class)));
        var data = JsonUtils.decode("{id:26080101,hpBase:100,affix:[]}", MonsterData.class);
        var heads = new EntityMonster[3];
        for (int i = 0; i < 3; i++) {
            var head = new EntityMonster(scene, data, new Position(), new Position(), 1);
            head.setGroupId(220120001);
            head.setConfigId(1001 + i);
            head.setFightProperty(FightProperty.FIGHT_PROP_CUR_HP, 1);
            head.setFightProperty(FightProperty.FIGHT_PROP_MAX_HP, 12766);
            scene.getEntities().put(head.getId(), head);
            heads[i] = head;
        }
        var center = heads[0];
        center.getGlobalAbilityValues().put("_MONSTER_Eldritch_LowHP_Count", 2f);
        assertFalse(BeishtDefeat.check(center));
        center.getGlobalAbilityValues().put("_MONSTER_Eldritch_LowHP_Count", 3f);
        heads[2].setFightProperty(FightProperty.FIGHT_PROP_CUR_HP, 256);
        assertFalse(BeishtDefeat.check(center));
        heads[2].setFightProperty(FightProperty.FIGHT_PROP_CUR_HP, 1);
        heads[2].setGroupId(0);
        assertFalse(BeishtDefeat.check(center));
        heads[2].setGroupId(220120001);
        assertFalse(BeishtDefeat.check(heads[2]));
        assertEquals(0, scene.kills);
        assertTrue(BeishtDefeat.check(center));
        assertFalse(BeishtDefeat.check(center));
        assertEquals(3, scene.kills);
    }

    @Test
    void headRolesAndInitialPosesSurviveResyncWithoutSharingAffixes() {
        var player = new TestWorld.TestPlayer() {
            private final TeamManager team = new TeamManager(this);
            @Override public TeamManager getTeamManager() { return team; }
        };
        var scene = new TestWorld.TestScene(TestWorld.create(player), 20120, SceneType.SCENE_DUNGEON);
        player.setScene(scene);
        var avatar = new EntityAvatar(scene, new Avatar());
        avatar.setFightProperty(FightProperty.FIGHT_PROP_CUR_HP, 100);
        player.getTeamManager().getActiveTeam().add(avatar);
        var data = JsonUtils.decode("{id:26080101,hpBase:100,affix:[]}", MonsterData.class);
        int config = 1001;
        for (var roles : List.of(List.of(5127, 5151), List.of(5126), List.of(5128))) {
            var head = new EntityMonster(scene, data, new Position(), new Position(), 1);
            var meta = new SceneMonster();
            meta.affix = roles;
            meta.pose_id = config == 1001 ? 101 : 102;
            head.setGroupId(220120001);
            head.setConfigId(config++);
            head.setPoseId(meta.pose_id);
            head.setMetaMonster(meta);
            var info = head.toProto().getMonster();
            assertEquals(roles, info.getAffixListList());
            assertEquals(meta.pose_id, info.getInitPoseId());
            assertEquals(avatar.getId(), info.getAttackTargetId());
            int abilities = head.getInstancedAbilities().size();
            head.setFightProperty(FightProperty.FIGHT_PROP_CUR_HP, 1);
            head.setMetaMonster(meta);
            assertEquals(abilities, head.getInstancedAbilities().size());
            assertEquals(roles, head.toProto().getMonster().getAffixListList());
            assertEquals(1f, head.getFightProperty(FightProperty.FIGHT_PROP_CUR_HP));
            assertTrue(data.getAffix().isEmpty());
            head.setGroupId(0);
            assertTrue(head.toProto().getMonster().getAffixListList().isEmpty());
        }
    }
}
