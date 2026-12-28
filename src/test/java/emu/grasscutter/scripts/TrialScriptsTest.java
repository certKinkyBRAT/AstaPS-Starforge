package emu.grasscutter.scripts;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class TrialScriptsTest {
    @Test
    void repairsCopiedGroupReferencesWithoutRenamingSharedQuestKeys() {
        var source = "group_id = 133103571\n\"1331035711\" \"1331035712\"";
        assertEquals("group_id = 133103579\n\"1331035711\" \"1331035712\"",
                TrialScripts.prepare("scene3_group133103579.lua", source));
        assertEquals(source, TrialScripts.prepare("scene3_group133103571.lua", source));
    }

    @Test
    void exportsOnlyConfigurationForAffectedModules() {
        var source = "local defs = {}\nlocal index = 2\n    local stage = 1";
        assertEquals("defs = {}\nlocal index = 2\n    local stage = 1",
                TrialScripts.prepare("scene9_group199001001.lua", "\uFEFF" + source));
        assertEquals(source, TrialScripts.prepare("scene9_group199001002.lua", source));
    }
}
