package emu.grasscutter.scripts.data;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.game.player.WeeklyBossClaimState;
import emu.grasscutter.game.world.Position;
import emu.grasscutter.scripts.ScriptLoader;
import emu.grasscutter.game.managers.blossom.ImportedBlossomEncounter;
import java.io.*;
import java.util.*;
import java.util.stream.Collectors;
import javax.script.*;
import lombok.*;
import org.luaj.vm2.*;

@ToString
@Setter
public final class SceneGroup {
    private static final Set<Integer> KENKI_LOWER_HALF_GROUPS =
            Set.of(234720005, 234726005, 234734005, 234742005, 234746005);
    private static final Set<Integer> KENKI_TYPES = Set.of(25090101, 25090201, 25090301, 25090401);
    public transient int
            block_id; // Not an actual variable in the scripts but we will keep it here for
                      // reference

    public int id;
    public int refresh_id;
    public Position pos;

    public Map<Integer, SceneMonster> monsters; // <ConfigId, Monster>
    public Map<Integer, SceneNPC> npcs; // <ConfigId, Npc>
    public Map<Integer, SceneGadget> gadgets; // <ConfigId, Gadgets>
    public Map<String, SceneTrigger> triggers;
    public Map<Integer, SceneRegion> regions;
    public List<SceneSuite> suites;
    public List<SceneVar> variables;

    public transient boolean timeTrial;
    public transient boolean natlan;
    public transient boolean snezhnaya;
    public transient boolean nodKrai;
    public transient boolean windrest;
    public transient Map<Integer, Integer> nodControls = new HashMap<>();
    public transient Set<Integer> nodTargets = new HashSet<>();
    public transient String inazuma;
    public transient Set<Integer> campChestGuards = Set.of();
    public transient Set<Integer> campChests = Set.of();

    public SceneBusiness business;
    public SceneGarbage garbages;
    public SceneInitConfig init_config;
    @Getter public boolean dynamic_load = false;
    public volatile boolean dontUnload = false;

    public SceneReplaceable is_replaceable;

    /* These are not script variables. */
    private transient boolean loaded;
    private transient CompiledScript script;
    private transient Bindings bindings;
    public String overrideScriptPath;

    public static SceneGroup of(int groupId) {
        var group = new SceneGroup();
        group.id = groupId;
        return group;
    }

    public boolean isLoaded() {
        return this.loaded;
    }

    public void setLoaded(boolean loaded) {
        this.loaded = loaded;
    }

    public int getBusinessType() {
        return this.business == null ? 0 : this.business.type;
    }

    public List<SceneGadget> getGarbageGadgets() {
        return this.garbages == null ? null : this.garbages.gadgets;
    }

    public CompiledScript getScript() {
        return this.script;
    }

    public SceneSuite getSuiteByIndex(int index) {
        if (this.suites == null || index < 1 || index > suites.size()) {
            return null;
        }
        return this.suites.get(index - 1);
    }

    public Bindings getBindings() {
        return this.bindings;
    }

    private void repairWeeklyBossBlossom(int sceneId) {
        if (sceneId == 20236 && id == 220236004) {
            // The Lord of Eroded Primal Fire's Lua spawns a blossom without claim metadata.
            var flower = gadgets.get(4017);
            if (flower == null || flower.gadget_id != 70210106 || flower.boss_chest != null) return;
            var chest = new SceneBossChest();
            chest.monster_config_id = 4001;
            chest.resin = WeeklyBossClaimState.ORIGINAL_RESIN_COST;
            chest.life_time = 1800;
            chest.take_num = 1;
            flower.boss_chest = chest;
        } else if (sceneId == 20258 && id == 220258004) {
            // The Chess Game blossom points at a nonexistent config instead of the final king.
            var flower = gadgets.get(4060);
            if (flower != null && flower.boss_chest != null
                    && flower.boss_chest.monster_config_id == 1002 && monsters.containsKey(4063)) {
                flower.boss_chest.monster_config_id = 4063;
            }
        }
    }

    public synchronized SceneGroup load(int sceneId) {
        if (this.loaded) {
            return this;
        }
        // Set flag here so if there is no script, we don't call this function over and over again.
        this.setLoaded(true);
        // Create the bindings.
        this.bindings = ScriptLoader.getEngine().createBindings();

        CompiledScript cs;
        if (overrideScriptPath != null && !overrideScriptPath.equals("")) {
            cs = ScriptLoader.getScript(overrideScriptPath, true);
        } else {
            cs =
                    ScriptLoader.getScript(
                            "Scene/%s/scene%s_group%s.lua".formatted(sceneId, sceneId, this.id));
        }

        boolean treasury = cs == null && sceneId == 3
                && id == emu.grasscutter.game.world.WindrestTreasury.GROUP;
        if (cs == null && !treasury && !ImportedBlossomEncounter.hasStandaloneCamp(sceneId, id)) {
            return this;
        }

        this.script = cs;

        // Eval script
        try {
            if (treasury) ScriptLoader.evalSource("WindrestTreasury",
                    emu.grasscutter.game.world.WindrestTreasury.SCRIPT, bindings);
            if (cs != null) {
                ScriptLoader.eval(cs, this.bindings);
                emu.grasscutter.scripts.TrialScripts.install(id, this.bindings);
                if (sceneId == 3) emu.grasscutter.scripts.InazumaScripts.install(this);
            }
            if (sceneId == 3 && id == 133401005 && bindings.containsKey("suite_disk")
                    && !bindings.containsKey("suites")) {
                // The lift's four worktops are spawned in pairs by GROUP_LOAD and PLATFORM_ARRIVAL.
                ScriptLoader.evalSource("FontaineLift", """
                        local disk = suite_disk[1]
                        local ids = {}
                        for _, g in ipairs(disk.gadgets) do table.insert(ids, g.config_id) end
                        suites = {{gadgets=ids, monsters={}, triggers=disk.triggers, regions={}, npcs={}}}
                        """, bindings);
            }
            if (sceneId == 20128 && id == 220128004 && !bindings.containsKey("LF_Clear")) {
                // The four post-combat actions call this before restoring controls and beams.
                ScriptLoader.evalSource("RuneRoomClear", """
                        function LF_Clear(context)
                            ScriptLib.KillExtraGroupSuite(context, 220128004, 19)
                            ScriptLib.SetGroupVariableValue(context, "canTurn", 1)
                        end
                        """, bindings);
            }
            if (sceneId == 3 && id == emu.grasscutter.game.world.PuzzleDomains.DREAMS
                    && bindings.containsKey("suite_disk") && !bindings.containsKey("suites")) {
                // Fragment of Childhood Dreams adds the second target to the first
                // suite, then replaces both with the authored reward suite. Flatten
                // the additive step so the ordinary suite loader can resume it.
                ScriptLoader.evalSource("FragmentOfChildhoodDreams", """
                        FlowSuiteOperatePolicy = { COMPLETE = 1 }
                        suites = {}
                        for index, disk in ipairs(suite_disk) do
                            local ids = {}
                            if index == 2 then
                                for _, id in ipairs(suites[1].gadgets) do table.insert(ids, id) end
                            end
                            for _, item in ipairs(disk.gadgets) do table.insert(ids, item.config_id) end
                            suites[index] = { gadgets = ids, triggers = disk.triggers }
                        end
                        for _, item in ipairs(gadgets) do
                            if item.config_id == 187002 then item.persistent = true end
                        end
                        """, bindings);
            }
            if (sceneId == 3 && id == 133303123 && bindings.containsKey("suite_disk")
                    && !bindings.containsKey("suites")) {
                // Slumbering Roots uses flow suites. The playable valves and their
                // initial rotations only exist in disk 2. Keep the real solution triggers.
                ScriptLoader.evalSource("VarunaStone", """
                        suites = {}
                        for i, disk in ipairs(suite_disk) do
                            local ids = {}
                            for _, item in ipairs(disk.gadgets) do
                                table.insert(ids, item.config_id)
                                if i == 2 then
                                    for _, gadget in pairs(gadgets) do
                                        if gadget.config_id == item.config_id then gadget.state = item.state end
                                    end
                                end
                            end
                            suites[i] = { gadgets = ids, triggers = disk.triggers, regions = disk.regions }
                        end
                        variables = suite_disk[2].variables
                        """, bindings);
            }
            // Drusus's third and fourth riddle chests also use gadget-only flow suites.
            if ((emu.grasscutter.game.world.TimeTrial.flowTrial(id)
                            || (sceneId == 1073 && id == 201073002) || (sceneId == 3 && (id == 133302266 || id == 133301508)))
                    && bindings.containsKey("suite_disk") && !bindings.containsKey("suites")) {
                ScriptLoader.evalSource("TimeTrialSuites", """
                        FlowSuiteOperatePolicy = { DEFAULT = 0, COMPLETE = 1 }
                        suites = {}
                        for i, disk in ipairs(suite_disk) do
                            local ids = {}
                            for _, item in ipairs(disk.gadgets) do table.insert(ids, item.config_id) end
                            suites[i] = { gadgets = ids, triggers = disk.triggers, regions = disk.regions }
                        end
                        variables = suite_disk[1].variables
                        """, bindings);
            }
            if (id == 133316095) {
                // The second quest leg lacks the tagged finish region used by its sibling.
                ScriptLoader.evalSource("TrialDestination", """
                        if #suites[3].regions == 0 then
                            for _, item in pairs(gadgets) do
                                if item.config_id == 95007 then
                                    table.insert(regions, {config_id=95020, shape=RegionShape.SPHERE,
                                        radius=2, pos=item.pos})
                                    table.insert(triggers, {name="ENTER_REGION_95020", event=EventType.EVENT_ENTER_REGION,
                                        source="1", condition="", action="", tag="101"})
                                    table.insert(suites[3].regions, 95020)
                                    table.insert(suites[3].triggers, "ENTER_REGION_95020")
                                    break
                                end
                            end
                        end
                        """, bindings);
            }
            // CameraLook is optional in trimmed packs. Missing it must not abort a wave or reward.
            if ((id == 133309612 || id == 133309662 || id == 133310046)
                    && !bindings.containsKey("LF_PointLook")) {
                ScriptLoader.evalSource("TrialLook", "function LF_PointLook(context) end", bindings);
            }
            if (id == 199004216 && !bindings.containsKey("KeepRotType")) {
                ScriptLoader.evalSource("IslandTrialCamera", "KeepRotType = { KEEP_ROT_X = 0 }", bindings);
            }
            if (id == 133107081) {
                // Two reinforcement suites leave their parent triggers registered. Limit each
                // request to the deaths of the parent wave so it cannot spawn itself again.
                ScriptLoader.evalSource("CheckpointWaves", """
                        local first = condition_EVENT_ANY_MONSTER_DIE_81033
                        local last = condition_EVENT_ANY_MONSTER_DIE_81052
                        function condition_EVENT_ANY_MONSTER_DIE_81033(context, evt)
                            return (evt.param1 == 81005 or evt.param1 == 81006 or evt.param1 == 81032)
                                and first(context,evt)
                        end
                        function condition_EVENT_ANY_MONSTER_DIE_81052(context, evt)
                            return (evt.param1 == 81048 or evt.param1 == 81049 or evt.param1 == 81050)
                                and last(context,evt)
                        end
                        """, bindings);
            }
            if (id == 111101038) {
                // All three course variants use region 38015. defs.region points to another group.
                ScriptLoader.evalSource("FlightFinishRegion", """
                        function condition_EVENT_ENTER_REGION_38015(context,evt)
                            return evt.param1 == 38015
                        end
                        """, bindings);
            }
            if (id == 144002094) {
                // This island course has a chest, wind path and event functions, but no
                // starter or suite members. The block position is just before the first ring.
                ScriptLoader.evalSource("IslandChestRoute", """
                        if #suites[1].gadgets == 0 and #suites[2].gadgets == 0 then
                            local pos = {x=186.695, y=209.184, z=265.302}
                            local rot = {x=0, y=179, z=0}
                            for _,g in pairs(gadgets) do
                                if g.config_id == 94001 or g.gadget_id == 70690001 then
                                    table.insert(suites[2].gadgets,g.config_id)
                                end
                            end
                            table.insert(gadgets, {config_id=94002,gadget_id=70350083,pos=pos,
                                rot=rot,level=1,persistent=true,area_id=102})
                            table.insert(gadgets, {config_id=94003,gadget_id=70360001,
                                pos={x=pos.x,y=pos.y+0.8,z=pos.z},rot=rot,level=1,area_id=102})
                            suites[1].gadgets = {94002,94003}
                            suites[3].gadgets = {94002}
                            for _,t in pairs(triggers) do
                                table.insert(suites[1].triggers,t.name)
                                if t.name == "GADGET_CREATE_94009" then
                                    t.action = "island_chest_option"
                                end
                            end
                            function island_chest_option(context,evt)
                                return ScriptLib.SetWorktopOptionsByGroupId(context,144002094,94003,{177})
                            end
                        end
                        """, bindings);
            }
            if (id == 133108198) {
                // The event manager stubs leave a gap between spawning the four elites
                // and the first monster tick. Start in the same action as the spawn.
                ScriptLoader.evalSource("LanternEliteTrial", """
                        for i,name in ipairs(suites[2].triggers) do
                            if name == "ANY_MONSTER_LIVE_198020" then
                                table.remove(suites[2].triggers,i)
                                break
                            end
                        end
                        local spawn = action_EVENT_GADGET_STATE_CHANGE_198006
                        function action_EVENT_GADGET_STATE_CHANGE_198006(context,evt)
                            if spawn(context,evt) ~= 0 then return -1 end
                            return action_EVENT_ANY_MONSTER_LIVE_198020(context,evt)
                        end
                        local function reset(action)
                            return function(context,evt)
                                ScriptLib.KillMonsterTide(context,133108198,1)
                                local result = action(context,evt)
                                ScriptLib.SetGadgetStateByConfigId(context,198005,GadgetState.Default)
                                return result
                            end
                        end
                        action_EVENT_CHALLENGE_FAIL_198026 = reset(action_EVENT_CHALLENGE_FAIL_198026)
                        action_EVENT_CHALLENGE_SUCCESS_198027 = reset(action_EVENT_CHALLENGE_SUCCESS_198027)
                        """, bindings);
            }
            if (id == 133217283) {
                // Multiple explosions can be queued before the first death callback runs.
                ScriptLoader.evalSource("BarrelWaves", """
                        for _, trigger in pairs(triggers) do
                            if trigger.name == "ANY_GADGET_DIE_283045" then trigger.trigger_count = 1 end
                        end
                        function condition_EVENT_ANY_GADGET_DIE_283045(context, evt)
                            return ScriptLib.CheckRemainGadgetCountByGroupId(context, {group_id=133217283}) <= 6
                        end
                        """, bindings);
            }
            if (id == 133212166) {
                ScriptLoader.evalSource("TideRetry", """
                        local reset = action_EVENT_CHALLENGE_FAIL_166008
                        function action_EVENT_CHALLENGE_FAIL_166008(context, evt)
                            ScriptLib.SetGadgetStateByConfigId(context, 166004, GadgetState.Default)
                            ScriptLib.SetGadgetStateByConfigId(context, 166022, GadgetState.Default)
                            return reset(context, evt)
                        end
                        """, bindings);
            }
            if (id == 133307416 || id == 133314105 || id == 133314133 || id == 133314311) {
                // The common controller depends on an unavailable cross-group sandworm service.
                // Use scene ticks for its aimed strikes. Keep the local start, rock and reward events.
                ScriptLoader.evalSource("SandwormTrial", """
                        function LF_Summon_Direct_Sandworm_By_Avatar(context, uid, count) return 0 end
                        for i = #suites[1].triggers, 1, -1 do
                            if string.find(suites[1].triggers[i], "_challenge_sandworm$") then
                                table.remove(suites[1].triggers, i)
                            end
                        end
                        """, bindings);
            }
            if (id == 133314327) {
                // The six-kill trial ships two Eremites in an unused suite and an empty
                // combat suite. Reuse the authored pair for three waves, including retries.
                ScriptLoader.evalSource("EremiteTimeTrial", """
                        if #suites[2].monsters == 0 and #suites[3].monsters == 2 then
                            suites[2].monsters = suites[3].monsters
                            table.insert(suites[2].triggers, "TrialPair")
                            table.insert(triggers, {name="TrialPair", event=EventType.EVENT_ANY_MONSTER_DIE,
                                source="", condition="", action="next_trial_pair", trigger_count=0})
                            function next_trial_pair(context, evt)
                                if ScriptLib.IsChallengeStartedByChallengeId(context, 180)
                                    and ScriptLib.GetGroupMonsterCount(context) == 0 then
                                    ScriptLib.AddExtraGroupSuite(context, 133314327, 2)
                                end
                                return 0
                            end
                        end
                        """, bindings);
            }
            ImportedBlossomEncounter.complete(sceneId, id, this.bindings);

            // Set
            this.monsters =
                    ScriptLoader.getSerializer()
                            .toList(SceneMonster.class, this.bindings.get("monsters"))
                            .stream()
                            .collect(Collectors.toMap(x -> x.config_id, y -> y, (a, b) -> a));
            this.monsters.values().forEach(m -> m.group = this);
            // These Floor 12 Chamber 2 lower-half scripts count kills by config ID.
            if (KENKI_LOWER_HALF_GROUPS.contains(id)) {
                for (var monster : monsters.values()) {
                    if (KENKI_TYPES.contains(monster.monster_id)) {
                        monster.monster_id = 24010101; // Ruin Guard
                        monster.pose_id = 0;
                        monster.affix = List.of();
                    }
                }
            }

            this.npcs =
                    ScriptLoader.getSerializer()
                            .toList(SceneNPC.class, this.bindings.get("npcs"))
                            .stream()
                            .collect(Collectors.toMap(x -> x.config_id, y -> y, (a, b) -> a));
            this.npcs.values().forEach(m -> m.group = this);

            this.gadgets =
                    ScriptLoader.getSerializer()
                            .toList(SceneGadget.class, this.bindings.get("gadgets"))
                            .stream()
                            .collect(Collectors.toMap(x -> x.config_id, y -> y, (a, b) -> a));
            this.gadgets.values().forEach(m -> m.group = this);
            if (sceneId == 3) emu.grasscutter.scripts.SumeruScripts.readGadgetValues(this);
            repairWeeklyBossBlossom(sceneId);

            this.triggers =
                    ScriptLoader.getSerializer()
                            .toList(SceneTrigger.class, this.bindings.get("triggers"))
                            .stream()
                            .collect(Collectors.toMap(SceneTrigger::getName, y -> y, (a, b) -> a));
            this.triggers.values().forEach(t -> t.currentGroup = this);

            this.suites =
                    ScriptLoader.getSerializer()
                            .toList(SceneSuite.class, this.bindings.get("suites"));
            this.regions =
                    ScriptLoader.getSerializer()
                            .toList(SceneRegion.class, this.bindings.get("regions"))
                            .stream()
                            .collect(Collectors.toMap(x -> x.config_id, y -> y, (a, b) -> a));
            this.regions.values().forEach(m -> m.group = this);

            this.init_config =
                    ScriptLoader.getSerializer()
                            .toObject(SceneInitConfig.class, this.bindings.get("init_config"));

            // Garbages // TODO: fix properly later
            Object garbagesValue = this.bindings.get("garbages");
            if (garbagesValue instanceof LuaValue garbagesTable) {
                this.garbages = new SceneGarbage();
                if (garbagesTable.checktable().get("gadgets") != LuaValue.NIL) {
                    this.garbages.gadgets =
                            ScriptLoader.getSerializer()
                                    .toList(
                                            SceneGadget.class,
                                            garbagesTable.checktable().get("gadgets").checktable());
                    this.garbages.gadgets.forEach(m -> m.group = this);
                }
            }

            // Add variables to suite
            this.variables =
                    ScriptLoader.getSerializer()
                            .toList(SceneVar.class, this.bindings.get("variables"));

            // Add monsters and gadgets to suite
            this.suites.forEach(i -> i.init(this));
            // Trial props must return after a partial timeout. Only the tablet and chest
            // in this group should retain the authored one-time flag.
            if (id == 111101056) {
                this.gadgets.values().stream().filter(g -> g.gadget_id == 70220005)
                        .forEach(g -> g.isOneoff = false);
            }
            this.timeTrial = sceneId > 0 && sceneId < 10
                    && emu.grasscutter.game.world.TimeTrial.isTrial(this);
            emu.grasscutter.game.world.FontaineExploration.prepare(sceneId, this);
            emu.grasscutter.game.world.RegionalCampChests.prepare(sceneId, this);
            emu.grasscutter.game.world.WindrestPeak.prepare(sceneId, this);
            emu.grasscutter.game.world.NodKraiExploration.prepare(sceneId, this);
            emu.grasscutter.game.world.SnezhnayaExploration.prepare(sceneId, this);
            emu.grasscutter.game.world.NatlanExploration.prepare(sceneId, this);
        } catch (ScriptException e) {
            Grasscutter.getLogger()
                    .error(
                            "An error occurred while loading group "
                                    + this.id
                                    + " in scene "
                                    + sceneId
                                    + ".",
                            e);
        } catch (LuaError luaError) {
            Grasscutter.getLogger()
                    .error(
                            "An error occurred while loading group %s in scene %s."
                                    .formatted(this.id, sceneId),
                            luaError);
        }

        Grasscutter.getLogger()
                .trace("Successfully loaded group {} in scene {}.", this.id, sceneId);
        return this;
    }

    public int findInitSuiteIndex(int exclude_index) { // TODO: Investigate end index
        if (init_config == null) return 1;
        if (init_config.io_type == 1) return init_config.suite; // IO TYPE FLOW
        if (init_config.rand_suite) {
            if (suites.size() == 1) {
                return init_config.suite;
            } else {
                List<Integer> randSuiteList = new ArrayList<>();
                for (int i = 0; i < suites.size(); i++) {
                    if (i == exclude_index) continue;

                    var suite = suites.get(i);
                    for (int j = 0; j < suite.rand_weight; j++) randSuiteList.add(i);
                }

                return randSuiteList.get(new Random().nextInt(randSuiteList.size()));
            }
        }
        return init_config.suite;
    }

    public Optional<SceneBossChest> searchBossChestInGroup() {
        if (this.gadgets == null) {
            return Optional.empty();
        }
        return this.gadgets.values().stream()
                .filter(g -> g.boss_chest != null && g.boss_chest.monster_config_id > 0)
                .map(g -> g.boss_chest)
                .findFirst();
    }
}
