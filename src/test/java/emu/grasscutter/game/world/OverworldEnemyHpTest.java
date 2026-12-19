package emu.grasscutter.game.world;

import static emu.grasscutter.game.props.FightProperty.*;
import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.FeatureTagGroupData;
import emu.grasscutter.data.excels.monster.MonsterCurveData;
import emu.grasscutter.data.excels.monster.MonsterData;
import emu.grasscutter.data.excels.world.WorldLevelData;
import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.props.SceneType;
import emu.grasscutter.scripts.data.SceneGroup;
import emu.grasscutter.scripts.data.SceneMonster;
import emu.grasscutter.utils.JsonUtils;
import java.util.Map;
import org.junit.jupiter.api.Test;

class OverworldEnemyHpTest {
    private final TestWorld world = TestWorld.create(new TestWorld.TestPlayer());
    private final Scene scene = new TestWorld.TestScene(world, 3, SceneType.SCENE_WORLD);

    private static MonsterData monster(String fields) {
        return JsonUtils.decode("{id:21010101,hpBase:40,attackBase:7,defenseBase:9," + fields + "}",
                MonsterData.class);
    }

    private static EntityMonster spawn(Scene scene, MonsterData data) {
        return new EntityMonster(scene, data, new Position(), new Position(), 1);
    }

    @Test
    void regionalAndDomainBonusesApplyOnce() {
        var data = monster("type:MONSTER_ORDINARY");
        for (int city=1; city<=8; city++) {
            var mob = spawn(scene,data);
            assertEquals(1, mob.getEnemyMaterialRolls());
            var tier = emu.grasscutter.game.reward.BlossomTier.forCity(city);
            mob.applyBlossom(tier);
            mob.applyBlossom(tier);
            assertEquals(2 + (city - 1) / 2, mob.getBlossomEnemyRolls());
            assertEquals(3, mob.getEnemyMaterialRolls());
            mob.recalcStats();
            assertEquals(1 + new int[]{15,15,20,20,40,40,60,60}[city-1],mob.getLevel());
            assertEquals(40f * new int[]{10,10,12,12,15,15,15,15}[city-1],
                    mob.getFightProperty(FIGHT_PROP_MAX_HP));
        }
        for (String subtype: java.util.List.of("RELIQUARY","WEAPON","TALENT","NONE")) {
            var arena = new TestWorld.TestScene(world, 33908, SceneType.SCENE_DUNGEON);
            var dungeon = JsonUtils.decode("{id:10001,type:DUNGEON_DAILY_FIGHT,subType:DUNGEON_SUB_"
                    +subtype+"}", emu.grasscutter.data.excels.dungeon.DungeonData.class);
            arena.setDungeonManager(new emu.grasscutter.game.dungeons.DungeonManager(arena,dungeon));
            var mob = spawn(arena, data);
            mob.recalcStats();
            assertEquals(26, mob.getLevel());
            assertEquals(subtype.equals("NONE")?40f:200f,mob.getFightProperty(FIGHT_PROP_MAX_HP));
        }
    }

    @Test
    void scriptedWavesAndPositionedSpawnsScaleAfterWorldLevelSelection() {
        var data = monster("type:MONSTER_ORDINARY,propGrowCurves:["
                + "{type:FIGHT_PROP_BASE_HP,growCurve:GROW_CURVE_HP}]");
        var group = SceneGroup.of(133001123);
        var entry = new SceneMonster();
        entry.config_id = 123001;
        entry.monster_id = data.getId();
        entry.level = 1;
        entry.pos = new Position();
        entry.rot = new Position();
        group.monsters = Map.of(entry.config_id, entry);
        var curve = JsonUtils.decode("{level:100,curveInfos:[{type:GROW_CURVE_HP,value:12.5}]}",
                MonsterCurveData.class);
        curve.onLoad();
        var levels = GameData.getWorldLevelDataMap();
        var curves = GameData.getMonsterCurveDataMap();
        var monsters = GameData.getMonsterDataMap();
        var oldLevel = levels.put(9, JsonUtils.decode("{level:9,monsterLevel:100}", WorldLevelData.class));
        var oldCurve = curves.put(100, curve);
        var oldData = monsters.put(data.getId(), data);
        try {
            var scripts = scene.getScriptManager();
            var low = scripts.createMonster(group.id, 3001, entry);
            assertEquals(1, low.getLevel());
            assertEquals(200f, low.getFightProperty(FIGHT_PROP_MAX_HP));
            world.setWorldLevel(9);
            var high = scripts.createMonsterByConfigIdByPos(group, entry.config_id, entry.pos, entry.rot);
            assertEquals(100, high.getLevel());
            assertEquals(2500f, high.getFightProperty(FIGHT_PROP_CUR_HP));
            high.setFightProperty(FIGHT_PROP_CUR_HP, 625f);
            high.recalcStats();
            assertEquals(2500f, high.getFightProperty(FIGHT_PROP_BASE_HP));
            assertEquals(2500f, high.getFightProperty(FIGHT_PROP_MAX_HP));
            assertEquals(625f, high.getFightProperty(FIGHT_PROP_CUR_HP));
            assertEquals(7f, high.getFightProperty(FIGHT_PROP_BASE_ATTACK));
            assertEquals(9f, high.getFightProperty(FIGHT_PROP_BASE_DEFENSE));
            assertEquals(40f, data.getBaseHp());
        } finally {
            levels.compute(9, (k, v) -> oldLevel);
            curves.compute(100, (k, v) -> oldCurve);
            monsters.compute(data.getId(), (k, v) -> oldData);
        }
    }

    @Test
    void regularEnemiesScaleAtEveryWorldLevelWhileBossesKeepTheirOwnTiers() {
        var subregion = new TestWorld.TestScene(world, 5, SceneType.SCENE_WORLD);
        for (int wl = 0; wl <= 9; wl++) {
            world.setWorldLevel(wl);
            assertEquals(200f, spawn(scene, monster("type:MONSTER_ORDINARY")).getFightProperty(FIGHT_PROP_MAX_HP));
            assertEquals(200f, spawn(subregion, monster("type:MONSTER_LITTLE_MONSTER")).getFightProperty(FIGHT_PROP_MAX_HP));
            assertEquals(40f * WorldBossSpawnHelper.bossHpMultiplier(wl),
                    spawn(scene, monster("type:MONSTER_BOSS")).getFightProperty(FIGHT_PROP_MAX_HP));
        }
    }

    @Test
    void legendsNonEnemiesAndInstancedContentDoNotReceiveTheRegularMultiplier() {
        for (String fields : new String[] {"type:MONSTER_ORDINARY,affix:[2101]", "type:MONSTER_ENV_ANIMAL",
                "type:MONSTER_FISH", "type:MONSTER_NONE", "type:MONSTER_PARTNER"}) {
            assertEquals(40f, spawn(scene, monster(fields)).getFightProperty(FIGHT_PROP_MAX_HP));
        }
        for (var type : new SceneType[] {SceneType.SCENE_DUNGEON, SceneType.SCENE_ACTIVITY, SceneType.SCENE_HOME_WORLD}) {
            var other = new TestWorld.TestScene(world, 33908, type);
            assertEquals(40f, spawn(other, monster("type:MONSTER_ORDINARY")).getFightProperty(FIGHT_PROP_MAX_HP));
        }
    }

    @Test
    void passiveWildlifeSharesItsTypeWithEnemiesButKeepsItsOriginalHp() {
        var tags = GameData.getFeatureTagGroupDataMap();
        var previous = tags.put(28030101, JsonUtils.decode("{groupID:28030101,tagIDs:[9001,9002]}",
                FeatureTagGroupData.class));
        try {
            var animal = "type:MONSTER_ORDINARY,featureTagGroupID:28030101";
            var small = ",propGrowCurves:[{type:FIGHT_PROP_BASE_HP,growCurve:GROW_CURVE_HP_LITTLEMONSTER}]";
            assertEquals(40f, spawn(scene, monster(animal + small)).getFightProperty(FIGHT_PROP_MAX_HP));
            assertEquals(200f, spawn(scene, monster(animal)).getFightProperty(FIGHT_PROP_MAX_HP));
            assertEquals(200f, spawn(scene, monster("type:MONSTER_ORDINARY" + small)).getFightProperty(FIGHT_PROP_MAX_HP));
        } finally {
            tags.compute(28030101, (k, v) -> previous);
        }
    }
}
