package emu.grasscutter.scripts;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.game.props.SceneType;
import emu.grasscutter.game.world.SceneGroupInstance;
import emu.grasscutter.game.world.TestWorld;
import emu.grasscutter.scripts.data.SceneGroup;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
class TrialRegionTest {
    @Test
    void ringProgressDoesNotCarryOverToNewAttemptsOrAffectOtherGadgets() {
        var saved = new SceneGroupInstance(SceneGroup.of(133004275), new TestWorld.TestPlayer());
        var gadget = new emu.grasscutter.scripts.data.SceneGadget();
        gadget.config_id = 275012;
        gadget.gadget_id = 70360024;
        gadget.persistent = true;
        saved.getCachedGadgetStates().put(gadget.config_id, 201);
        assertEquals(0, saved.getCachedGadgetState(gadget));
        saved.getCachedGadgetStates().clear();
        saved.cacheGadgetState(gadget, 201);
        assertTrue(saved.getCachedGadgetStates().isEmpty());
        gadget.gadget_id = 70211101;
        saved.cacheGadgetState(gadget, 102);
        assertEquals(102, saved.getCachedGadgetState(gadget));
    }

    @Test
    void satelliteReadsItsOwnWitheringCore() {
        var scene = new TestWorld.TestScene(TestWorld.create(new TestWorld.TestPlayer()), 3, SceneType.SCENE_WORLD);
        var manager = scene.getScriptManager();
        var lib = new ScriptLib();
        lib.setSceneScriptManager(manager);
        lib.setCurrentGroup(SceneGroup.of(133310184));
        var core = new SceneGroupInstance(SceneGroup.of(133310150), scene.getHost());
        manager.getCachedGroupInstances().put(133310150, core);
        core.getCachedVariables().put("PlayPhase", 1);
        assertEquals(1, lib.GetDeathZoneStatus(0));
        core.getCachedVariables().put("PlayPhase", 3);
        assertEquals(0, lib.GetDeathZoneStatus(0));
        assertEquals(-1, lib.GetDeathZoneStatus(2));
    }

    @Test
    void regionalRefillIsCappedAndScopedToPlayerAndEnergyType() {
        var scene = new TestWorld.TestScene(TestWorld.create(new TestWorld.TestPlayer()), 7, SceneType.SCENE_WORLD);
        var manager = scene.getScriptManager();
        var lib = new ScriptLib();
        lib.setSceneScriptManager(manager);
        lib.setCurrentGroup(SceneGroup.of(177007002));
        int uid = scene.getHost().getUid();
        String key = "MichiaeMatsuriCrystalEnergy_" + uid;
        assertEquals(0, lib.AddRegionalPlayVarValue(uid, 2501, 65));
        assertEquals(65, manager.getGroupTempValue(177007001, key));
        assertEquals(0, lib.AddRegionalPlayVarValue(uid, 2501, 100));
        assertEquals(100, manager.getGroupTempValue(177007001, key));
        assertEquals(-1, lib.AddRegionalPlayVarValue(uid, 2502, -40));
        assertEquals(-1, lib.AddRegionalPlayVarValue(uid + 123, 2501, -40));
    }
}
