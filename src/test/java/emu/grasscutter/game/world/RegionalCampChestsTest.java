package emu.grasscutter.game.world;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import emu.grasscutter.scripts.data.SceneGroup;
import java.util.Set;
import org.junit.jupiter.api.Test;

class RegionalCampChestsTest {
    @Test
    void aRespawnedGuardMustBeDefeatedAgainBeforeTheFirstUnlock() {
        var group = SceneGroup.of(133509187);
        group.campChestGuards = Set.of(187990, 187991, 187992);
        var host = new Gson().fromJson("{}", SceneGroupInstance.class);
        host.setLuaGroup(group);
        assertTrue(host.defeatChestGuard(187990));
        assertTrue(host.reviveChestGuard(187990));
        assertTrue(host.defeatChestGuard(187991));
        assertTrue(host.defeatChestGuard(187992));
        assertFalse(host.isCampChestsUnlocked());
        assertTrue(host.defeatChestGuard(187990));
        assertTrue(host.isCampChestsUnlocked());
        assertFalse(host.reviveChestGuard(187990));
    }

    @Test
    void onlyDistinctGuardDeathsInTheHostsCampUnlockItsChestAcrossReloads() {
        var group = SceneGroup.of(133403196);
        group.campChestGuards = Set.of(196001, 196004, 196005);
        var gson = new Gson();
        var host = gson.fromJson("{}", SceneGroupInstance.class);
        host.setLuaGroup(group);
        var otherHost = gson.fromJson("{}", SceneGroupInstance.class);
        otherHost.setLuaGroup(group);

        assertFalse(host.defeatChestGuard(1234));
        assertTrue(host.defeatChestGuard(196001));
        assertFalse(host.defeatChestGuard(196001));
        assertTrue(host.defeatChestGuard(196005));
        assertFalse(host.isCampChestsUnlocked());

        var reloaded = gson.fromJson(gson.toJson(host), SceneGroupInstance.class);
        reloaded.setLuaGroup(group);
        assertTrue(reloaded.isDefeatedChestGuard(196001));
        assertFalse(reloaded.isDefeatedChestGuard(196004));
        assertTrue(reloaded.defeatChestGuard(196004));
        assertTrue(reloaded.isCampChestsUnlocked());
        assertFalse(reloaded.defeatChestGuard(196004));
        assertTrue(gson.fromJson(gson.toJson(reloaded), SceneGroupInstance.class).isCampChestsUnlocked());
        assertFalse(otherHost.isCampChestsUnlocked());
    }
}
