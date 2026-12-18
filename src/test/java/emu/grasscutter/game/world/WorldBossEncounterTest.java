package emu.grasscutter.game.world;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.binout.AbilityData;
import emu.grasscutter.data.binout.AbilityModifier;
import emu.grasscutter.data.excels.dungeon.DungeonData;
import emu.grasscutter.data.excels.monster.MonsterData;
import emu.grasscutter.game.ability.AbilityModifierController;
import emu.grasscutter.game.dungeons.DungeonManager;
import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.ClimateType;
import emu.grasscutter.game.props.FightProperty;
import emu.grasscutter.game.props.SceneType;
import emu.grasscutter.game.systems.TestPlayers;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.proto.SceneAreaWeatherNotifyOuterClass.SceneAreaWeatherNotify;
import emu.grasscutter.data.excels.InvestigationMonsterData;
import emu.grasscutter.utils.JsonUtils;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
final class WorldBossEncounterTest {
    @Test
    void missingArenaScriptsStillProduceNativeHandbookAndMapDetails() {
        assertBossMarker(104, 133719015, 25134601, 3801);
        assertBossMarker(106, 133720005, 26311001, 0);
        assertNull(WorldBossSpawnHelper.getPatchedBossSpawn(139000001));
    }

    private static void assertBossMarker(int id, int group, int monster, int layer) {
        var row = JsonUtils.decode(
                """
                {"id":%d,"cityId":1,"monsterCategory":"Boss","groupIdList":[%d],
                 "monsterIdList":[%d],"mapMarkCreateType":"ExtraConditions"}
                """.formatted(id, group, monster), InvestigationMonsterData.class);
        var marker = InvestigationTrackHelper.buildInvestigationMonster(null, row);
        assertNotNull(marker);
        assertEquals(id, marker.getId());
        assertEquals(1, marker.getInvestigationMonsterDetailListCount());
        var detail = marker.getInvestigationMonsterDetailList(0);
        assertEquals(3, detail.getMonsterConfig().getSceneId());
        assertEquals(group, detail.getMonsterConfig().getGroupId());
        assertEquals(monster, detail.getMonsterConfig().getMonsterId());
        assertEquals(layer, detail.getMapLayerId());
        assertEquals(40, detail.getResin());
        var spawn = WorldBossSpawnHelper.getPatchedBossSpawn(group);
        assertEquals(id, spawn.investigationId);
        assertEquals(spawn.position.toProto(), detail.getPos());
    }

    @Test
    void lockedBossSuitesResolveToTheirAuthoredFights() {
        assertEquals(1, WorldBossSpawnHelper.selectEncounterSuite(133008657, 0));
        assertEquals(1, WorldBossSpawnHelper.selectEncounterSuite(133008657, 2));
        assertEquals(1, WorldBossSpawnHelper.selectEncounterSuite(133008657, 3));
        assertEquals(2, WorldBossSpawnHelper.selectEncounterSuite(155005095, 1));
        assertEquals(0, WorldBossSpawnHelper.selectEncounterSuite(133102769, 0));
        assertEquals(2, WorldBossSpawnHelper.selectEncounterSuite(133212378, 2));
    }

    @Test
    void unsupportedBossIntroPosesChangeOnlyForTheMatchingEncounter() {
        assertEquals(0, WorldBossSpawnHelper.resolveEncounterPose(133705121, 26310501, 1));
        assertEquals(201, WorldBossSpawnHelper.resolveEncounterPose(133607102, 24100101, 223));
        assertTrue(WorldBossSpawnHelper.isQuestOnlyArenaGadget(133607102, 70220229));
        assertFalse(WorldBossSpawnHelper.isQuestOnlyArenaGadget(133607103, 70220229));
        assertEquals(1, WorldBossSpawnHelper.resolveEncounterPose(133212378, 25090101, 1));
        assertEquals(1, WorldBossSpawnHelper.selectEncounterSuite(133222181, 2));
        assertEquals(26020201, WorldBossSpawnHelper.resolveEncounterMonster(133104394, 25520101));
        assertEquals(25520101, WorldBossSpawnHelper.resolveEncounterMonster(133509493, 25520101));
        assertTrue(WorldBossSpawnHelper.isBaptistForm(22100201));
        assertTrue(WorldBossSpawnHelper.isPrimoGeovishapForm(26050401));
        assertTrue(WorldBossSpawnHelper.isKnuckleStampingDevice(24100201));
        assertTrue(WorldBossSpawnHelper.isKnuckleStampingDevice(24100202));
        assertFalse(WorldBossSpawnHelper.isKnuckleStampingDevice(24100103));
        assertEquals(24100103, WorldBossSpawnHelper.resolveEncounterMonster(133607102, 24100101));
        assertEquals(24100101, WorldBossSpawnHelper.resolveEncounterMonster(133607103, 24100101));
        assertTrue(WorldBossSpawnHelper.isOceanidPlatform(133102769, 70380017));
        assertFalse(WorldBossSpawnHelper.isOceanidPlatform(133102770, 70380017));
        assertEquals(1, WorldBossSpawnHelper.resolveEncounterPose(999999999, 25090101, 1));
        assertEquals(201, WorldBossSpawnHelper.resolveEncounterPose(133212378, 25090101, 201));
    }

    @Test
    void bossHpUsesTheRebalancedWorldLevelTiers() {
        for (int level = 0; level <= 6; level++) {
            assertEquals(5, WorldBossSpawnHelper.bossHpMultiplier(level));
        }
        assertEquals(10, WorldBossSpawnHelper.bossHpMultiplier(7));
        assertEquals(25, WorldBossSpawnHelper.bossHpMultiplier(8));
        assertEquals(25, WorldBossSpawnHelper.bossHpMultiplier(9));
    }

    @Test
    void oceanidUsesTheCenterTileForAllFourNativeChallengeWorktops() {
        var original = new Position(1800f, 195.5f, 285f);
        for (int configId = 769062; configId <= 769065; configId++) {
            var position = WorldBossSpawnHelper.resolveOceanidGadgetPosition(
                    133102769, configId, 70360001, original);
            assertEquals(1788.556f, position.getX());
            assertEquals(200.94901f, position.getY(), 0.00002f);
            assertEquals(277.001f, position.getZ());
        }
        var tile = WorldBossSpawnHelper.resolveOceanidGadgetPosition(133102769, 769005, 70380016, original);
        assertEquals(195.49901f, tile.getY(), 0.00002f);
        assertEquals(200.54901f, tile.getY() + 5.05f, 0.00002f);
        assertTrue(WorldBossSpawnHelper.isQuestOnlyArenaGadget(133102112, 70360149));
        assertFalse(WorldBossSpawnHelper.isQuestOnlyArenaGadget(133102769, 70360149));
        assertEquals(195.5f, original.getY());
        assertSame(original, WorldBossSpawnHelper.resolveOceanidGadgetPosition(
                133102770, 769062, 70360001, original));
    }

    private int millis;

    private EntityMonster boss(int id, int group, boolean tower) {
        var world = TestWorld.create(new TestWorld.TestPlayer());
        var scene = new TestWorld.TestScene(world, tower ? 34780 : 3,
                tower ? SceneType.SCENE_DUNGEON : SceneType.SCENE_WORLD) {
            @Override public void broadcastPacket(BasePacket packet) {}
            @Override public int getSceneTime() { return millis; }
        };
        if (tower) {
            var dungeon = new DungeonManager(scene, JsonUtils.decode("{id:3240}", DungeonData.class));
            dungeon.setTowerDungeon(true);
            scene.setDungeonManager(dungeon);
        }
        var data = JsonUtils.decode("{id:" + id + ",type:MONSTER_BOSS,hpBase:1000,affix:[]}", MonsterData.class);
        var boss = new EntityMonster(scene, data, new Position(), new Position(), 115);
        boss.setGroupId(group);
        boss.setConfigId(tower ? 8001 : 378001);
        return boss;
    }

    @Test
    void soloKenkiUsesTheSamePhantomsAndIntroInBothArenas() {
        var tower = boss(25090101, 234780008, true);
        var spawn = tower.toProto().getMonster();
        assertEquals(1, spawn.getPoseId());
        assertEquals(234780008, spawn.getGroupId());
        assertEquals(8001, spawn.getConfigId());
        tower.setPoseId(201);
        assertEquals(201, tower.toProto().getMonster().getPoseId());
        for (var kenki : java.util.List.of(tower, boss(25090101, 133212378, false))) {
            assertTrue(WorldBossSpawnHelper.isMaguuClientPhantom(kenki, 42509005));
            assertTrue(WorldBossSpawnHelper.isMaguuClientPhantom(kenki, 42509010));
            assertFalse(WorldBossSpawnHelper.isMaguuClientPhantom(kenki, 42509008));
            int instance = 0;
            for (String name : java.util.List.of("Samurai_Ningyo_SpecailAlertAction",
                    "Monster_Samurai_Ningyo_OutOfBattle", "Monster_Samurai_Ningyo_01_AlertEndure",
                    "Monster_Samurai_Ningyo_01_BeforBattleEndure", "Monster_Samurai_Ningyo_Alert")) {
                var state = name.endsWith("_Alert") ? "LockHP" : "Invincible";
                var ability = JsonUtils.decode("{modifiers:{" + name + ":{state:" + state + "}}}", AbilityData.class);
                var data = ability.modifiers.get(name);
                assertEquals(AbilityModifier.State.valueOf(state), data.state);
                kenki.onAddAbilityModifier(data, null, name);
                kenki.getInstancedModifiers().put(++instance, new AbilityModifierController(null, ability, data));
                assertFalse(kenki.isModifierInvincible() || kenki.isLockHP());
            }
            kenki.refreshModifierInvincible();
            kenki.refreshModifierLockHP();
            kenki.damage(kenki.getFightProperty(FightProperty.FIGHT_PROP_MAX_HP));
            assertFalse(kenki.isAlive());
            assertEquals(1, ((TestWorld.TestScene) kenki.getScene()).kills);
        }
        tower.getScene().getDungeonManager().setTowerDungeon(false);
        for (var other : java.util.List.of(tower, boss(25090101, 133212377, false),
                boss(25090103, 133212378, false), boss(25090201, 234780008, true))) {
            assertFalse(WorldBossSpawnHelper.isMaguuClientPhantom(other, 42509010));
            assertFalse(WorldBossSpawnHelper.isUnsupportedBossIntroModifier(other, "Monster_Samurai_Ningyo_Alert"));
        }
    }

    @Test
    void dryArenaIsPerPlayerAndRestoresWeatherOnExitOrDefeat() throws Exception {
        var kenki = boss(25090101, 133212378, false);
        var scene = kenki.getScene();
        var server = TestPlayers.server();
        var player = new TestPlayers.TestPlayer(server, 90001);
        var outside = new TestPlayers.TestPlayer(server, 90002);
        for (var p : java.util.List.of(player, outside)) {
            p.setSceneId(3);
            p.setScene(scene);
            scene.getPlayers().add(p);
        }
        player.getPosition().set(-3941, 261, -2340);
        outside.getPosition().set(-3900, 261, -2340);
        scene.updateKenkiWeather();
        assertTrue(player.sent.isEmpty());
        scene.getEntities().put(kenki.getId(), kenki);
        scene.updateKenkiWeather();
        scene.updateKenkiWeather();
        assertEquals(1, player.sent.size());
        var dry = SceneAreaWeatherNotify.parseFrom(player.sent.getFirst().getData());
        assertEquals(3087, dry.getWeatherAreaId());
        assertEquals(ClimateType.CLIMATE_SUNNY.getValue(), dry.getClimateType());
        assertEquals(0, player.getWeatherId());
        player.getPosition().setX(-3900);
        scene.updateKenkiWeather();
        assertEquals(0, SceneAreaWeatherNotify.parseFrom(player.sent.getLast().getData()).getWeatherAreaId());
        player.getPosition().setX(-3941);
        player.setSceneLoadState(Player.SceneLoadState.NONE);
        scene.updateKenkiWeather();
        assertEquals(2, player.sent.size());
        player.setSceneLoadState(Player.SceneLoadState.LOADED);
        scene.updateKenkiWeather();
        kenki.setFightProperty(FightProperty.FIGHT_PROP_CUR_HP, 0);
        scene.updateKenkiWeather();
        assertEquals(4, player.sent.size());
        assertEquals(0, SceneAreaWeatherNotify.parseFrom(player.sent.getLast().getData()).getWeatherAreaId());
        assertTrue(outside.sent.isEmpty());
    }

    @Test
    void onlyStuckSoloTowerPhaseRecoversAfterTenSeconds() {
        var kenki = boss(25090101, 234780008, true);
        var variant = boss(25090301, 234780008, true);
        var phase = JsonUtils.decode("{state:Limbo,properties:{Actor_HpThresholdRatio:0.7}}", AbilityModifier.class);
        for (var enemy : java.util.List.of(kenki, variant)) {
            millis = 0;
            enemy.onAddAbilityModifier(phase);
            float hp = enemy.getFightProperty(FightProperty.FIGHT_PROP_MAX_HP);
            enemy.damage(hp * .5f);
            enemy.damage(hp);
            millis = 9999;
            enemy.damage(hp);
            assertTrue(enemy.isAlive());
            millis++;
            enemy.damage(hp);
        }
        assertFalse(kenki.isAlive());
        assertTrue(variant.isAlive());
        var shielded = boss(25090101, 234780008, true);
        shielded.onAddAbilityModifier(phase);
        shielded.setModifierInvincible(true);
        shielded.damage(50000);
        millis += 20000;
        shielded.damage(50000);
        assertTrue(shielded.isAlive());
    }

    @Test
    void theLionsIdleInvincibilityIsSeparateFromItsCombatProtection() {
        var lion = boss(26310501, 133705121, false);
        assertTrue(WorldBossSpawnHelper.isUnsupportedBossIntroModifier(lion, "Chimera_Manticore_Free_Invincible"));
        assertFalse(WorldBossSpawnHelper.isUnsupportedBossIntroModifier(lion, "Chimera_Manticore_Shield"));
        lion.setGroupId(133705120);
        assertFalse(WorldBossSpawnHelper.isUnsupportedBossIntroModifier(lion, "Chimera_Manticore_Free_Invincible"));
    }

    @Test
    void knuckleDuckleReservesFiveDifferentDevicesAndFiveImpactsBreakTheWard() {
        var phase = new KnuckleDuckleCombat.Phase();
        assertEquals(3, phase.reserveSlot(3));
        assertEquals(-1, phase.reserveSlot(3));
        for (int slot : new int[] {0, 1, 2, 4}) assertEquals(slot, phase.reserveSlot(-1));
        assertEquals(-1, phase.reserveSlot(-1));
        for (int durability : new int[] {79, 58, 37, 16, 0}) {
            assertEquals(durability, phase.applyDeviceImpact());
        }
    }

    @Test
    void oceanidWaitsForBothNativeSpawnBatchesAndAdvancesOnceAfterTheirMimicsDie() {
        var wave = new OceanidCombat.WaveProgress();
        assertTrue(wave.beginBatch(3, 769005, 5, 8));
        wave.addMimic(11);
        assertFalse(wave.onMimicDeath(3, 11));
        assertFalse(wave.beginBatch(3, 769005, 5, 8));
        assertFalse(wave.beginBatch(3, 769009, 5, 8));
        assertTrue(wave.beginBatch(3, 769008, 5, 8));
        wave.addMimic(12);
        wave.addMimic(13);
        assertFalse(wave.onMimicDeath(3, 12));
        assertTrue(wave.onMimicDeath(3, 13));
        assertFalse(wave.onMimicDeath(3, 13));

        assertTrue(wave.beginBatch(4, 769005, 5, 5));
        wave.addMimic(21);
        assertFalse(wave.onMimicDeath(4, 13));
        assertFalse(wave.beginBatch(4, 769005, 5, 5));
        assertTrue(wave.onMimicDeath(4, 21));
    }

    @Test
    void oceanidCheckerUsesTheFiveAuthoredHpMilestones() {
        int[] checkerStates = {0, 203, 204, 901, 902, 903};
        float[] expected = {1f, 0.875f, 0.75f, 0.5f, 0.25f, 0f};
        for (int i = 0; i < checkerStates.length; i++) {
            assertEquals(expected[i], OceanidCombat.remainingHpRatio(checkerStates[i]));
        }
    }

    @Test
    void textFallbackUsesTheFlowerRatherThanTheFirstGadgetInTheArena() {
        String lua = """
                gadgets = {
                    { config_id = 769001, gadget_id = 70380018, pos = { x = 1809, y = 195, z = 271 } },
                    { config_id = 769054, gadget_id = 70210106, pos = { x = 1787, y = 200, z = 271 },
                      drop_tag = "纯水精灵", boss_chest = {monster_config_id=769026,resin=40,life_time=600,take_num=100} }
                }
                """;
        var flower = WorldBossSpawnHelper.parseBossChestGadget(lua, 769026);

        assertNotNull(flower);
        assertEquals(769054, flower.config_id);
        assertEquals(70210106, flower.gadget_id);
        assertEquals(200f, flower.pos.getY());
        assertEquals(40, flower.boss_chest.resin);
        assertEquals("纯水精灵", flower.drop_tag);
    }
}
