package emu.grasscutter.scripts;

import javax.script.*;

/** Repairs confined to the affected resource versions and group environments. */
public final class TrialScripts {
    private TrialScripts() {}

    static String prepare(String path, String source) {
        if (source.startsWith("\uFEFF")) source = source.substring(1);
        if (path.endsWith("_group133103579.lua")) {
            // The ten-tablet version was copied from the twelve-tablet course.
            // Keep the shared quest progress strings 1331035711 and 1331035712 intact.
            source = source.replaceAll("\\b133103571\\b", "133103579");
            source = source.replaceFirst(
                    "(?s)(function action_EVENT_CHALLENGE_FAIL_579080\\(.*?RefreshGroup\\(.*?suite =) 1 ",
                    "$1 2 ");
        }
        if (path.endsWith("_group133314102.lua") || path.endsWith("_group111102066.lua")
                || path.endsWith("_group133001080.lua")
                || path.endsWith("_group199001001.lua") || path.endsWith("_group199001091.lua")
                || path.endsWith("_group199003126.lua") || path.endsWith("_group166001582.lua")) {
            // Fast require evaluates common modules as separate chunks in this group's environment.
            // Export only top-level data declarations. Function locals must remain private.
            source = source.replaceAll("(?m)^local (base_info|defs|pool_object_gadget_id|monster_suite_chain"
                    + "|elite_drop|point_id_array|fuel|energy|part|score|raft|checkpoint|stage"
                    + "|mechanism_ball_level_variable)\\s*=", "$1 =");
        }
        return source;
    }

    public static void install(int id, Bindings bindings) throws ScriptException {
        String patch = switch (id) {
            case 111102066, 133001080 -> PARKOUR;
            case 133103571 -> monuments(571084, 9);
            case 133103579 -> monuments(579081, 3);
            case 133003534 -> BALLOON;
            case 133008492 -> defense(492015, 492018, 492001);
            case 133008514 -> defense(514014, 514017, 514001);
            case 133220185 -> TEMARI;
            case 133217135 -> KONBUMARU;
            case 111101148, 111101164, 111101184 -> cooking(id);
            case 166001582 -> LUMEN;
            case 133314102 -> DODGE;
            case 199001001, 199001091, 199003126 -> SOCIAL;
            default -> null;
        };
        if (patch != null) ScriptLoader.evalSource("Trial" + id, patch, bindings);
    }

    private static String monuments(int trigger, int first) {
        return """
                local start = action_EVENT_QUEST_FINISH_%1$d
                function action_EVENT_QUEST_FINISH_%1$d(context,evt)
                    if start(context,evt) ~= 0 then return -1 end
                    if ScriptLib.IsChallengeStartedByChallengeId(context,210) then
                        return ScriptLib.AddExtraGroupSuite(context, %2$d, %3$d)
                    end
                    return -1
                end
                """.formatted(trigger, 133103000 + trigger / 1000, first);
    }

    private static final String PARKOUR = """
            -- Use the course's own duration, stage transitions and destination without
            -- depending on the retired gallery service to send its stop event.
            function condition_select_option(context,evt)
                return evt.param1 == defs.starter_gadget and evt.param2 == 175
                    and not ScriptLib.CheckIsInMpMode(context)
            end
            function action_select_option(context,evt)
                local total = 0
                for _,g in pairs(gadgets) do if g.gadget_id == 70220121 then total = total + 1 end end
                if ScriptLib.CreateFatherChallenge(context,1,2010050,defs.challenge_time,{}) ~= 0 then return -1 end
                ScriptLib.AttachChildChallenge(context,1,101,2010051,{4,666,1,1},{},{})
                ScriptLib.AttachChildChallenge(context,1,102,2010052,{3,888,total},{},{})
                if ScriptLib.StartFatherChallenge(context,1) ~= 0 then return -1 end
                ScriptLib.DelWorktopOptionByGroupId(context,base_info.group_id,defs.starter_gadget,175)
                ScriptLib.SetGadgetStateByConfigId(context,defs.starter_gadget,GadgetState.GearStart)
                for _,suite in ipairs(defs.load_on_start) do
                    ScriptLib.AddExtraGroupSuite(context,base_info.group_id,suite)
                end
                return 0
            end
            local function reset(context,evt)
                for n=2,#suites do ScriptLib.RemoveExtraGroupSuite(context,base_info.group_id,n) end
                ScriptLib.SetGroupVariableValue(context,"coin_counter",0)
                ScriptLib.SetGadgetStateByConfigId(context,defs.starter_gadget,GadgetState.Default)
                return ScriptLib.SetWorktopOptionsByGroupId(context,base_info.group_id,defs.starter_gadget,{175})
            end
            action_challenge_success = reset
            action_challenge_fail = reset
            """;

    private static final String BALLOON = """
            -- The second fork originally started the completed approach route before switching.
            local turn = action_EVENT_SELECT_OPTION_534019
            function action_EVENT_SELECT_OPTION_534019(context,evt)
                if ScriptLib.SetPlatformRouteId(context,534004,300300307) ~= 0 then return -1 end
                return turn(context,evt)
            end
            """;

    private static String defense(int select, int spawn, int enemy) {
        return """
                -- The first live event can arrive after a kill. Register the guard immediately.
                local select = action_EVENT_SELECT_OPTION_%1$d
                function action_EVENT_SELECT_OPTION_%1$d(context,evt)
                    if select(context,evt) ~= 0 then return -1 end
                    return action_EVENT_ANY_MONSTER_LIVE_%2$d(context,evt)
                end
                function condition_EVENT_ANY_MONSTER_LIVE_%2$d(context,evt)
                    return evt.param1 == %3$d and not ScriptLib.IsChallengeStartedByChallengeId(context,14)
                end
                """.formatted(select, spawn, enemy);
    }

    private static final String TEMARI = """
            table.insert(triggers,{name="TemariTaken",event=EventType.EVENT_ANY_GADGET_DIE,
                source="",condition="temari_taken",action="",tag="235",trigger_count=0})
            table.insert(suites[2].triggers,"TemariTaken")
            function temari_taken(context,evt) return evt.param1 == 185001 end
            """;

    private static final String KONBUMARU = """
            -- A pre-quest interaction must not consume the one-shot search trigger.
            for _,t in pairs(triggers) do
                if t.event == EventType.EVENT_SELECT_OPTION then
                    t.trigger_count = 0
                    local check = _G[t.condition]
                    _G[t.condition] = function(context,evt)
                        return ScriptLib.IsChallengeStartedByChallengeId(context,2001005) and check(context,evt)
                    end
                end
            end
            """;

    private static String cooking(int id) {
        int base = (id % 1000) * 1000;
        int operator = base + (id == 111101148 ? 49 : 7);
        return """
                -- The shipped groups mix repeating time axes with a second set of oven timers.
                -- A single scene-clock model owns the three thermometers and the deadline.
                local group,control = %d,%d
                local function add(name,event,fn,source)
                    table.insert(triggers,{name=name,event=event,source=source or "",
                        condition="",action=fn,trigger_count=0})
                    table.insert(suites[1].triggers,name)
                end
                suites[1].triggers = {}
                add("PotReady",EventType.EVENT_GADGET_CREATE,"pot_ready")
                add("PotStart",EventType.EVENT_SELECT_OPTION,"pot_start")
                add("PotEnd",EventType.EVENT_CHALLENGE_SUCCESS,"pot_reset","888")
                add("PotFail",EventType.EVENT_CHALLENGE_FAIL,"pot_reset","888")
                function pot_ready(context,evt)
                    if evt.param1 ~= control then return 0 end
                    return ScriptLib.SetWorktopOptionsByGroupId(context,group,control,{175})
                end
                function pot_start(context,evt)
                    if evt.param1 ~= control or evt.param2 ~= 175 then return 0 end
                    if ScriptLib.ActiveChallenge(context,888,245,150,15,666,1) ~= 0 then return -1 end
                    ScriptLib.DelWorktopOptionByGroupId(context,group,control,175)
                    return ScriptLib.SetGadgetStateByConfigId(context,control,GadgetState.GearStart)
                end
                function pot_reset(context,evt)
                    ScriptLib.SetGadgetStateByConfigId(context,control,GadgetState.Default)
                    return ScriptLib.SetWorktopOptionsByGroupId(context,group,control,{175})
                end
                """.formatted(id, operator);
    }

    private static final String SOCIAL = """
            -- These optional gallery services are absent on local servers. Keep stage setup
            -- and teardown independent of revive point, telemetry and exhibition callbacks.
            local start,stop = action_gallery_start,action_gallery_stop
            function action_gallery_start(context,evt)
                if evt.param1 ~= 0 and evt.param1 ~= defs.gallery_id then return 0 end
                local ret = start(context,evt)
                if ret == 0 then ScriptLib.SetGroupTempValue(context,"active_gallery",defs.gallery_id,{}) end
                return ret
            end
            function action_gallery_stop(context,evt)
                if evt.param1 ~= 0 and evt.param1 ~= defs.gallery_id then return 0 end
                ScriptLib.SetGroupTempValue(context,"active_gallery",0,{})
                return stop(context,evt)
            end
            -- Scene visibility already covers these zones. Only switch if we can also restore it.
            if not ScriptLib.ForbidPlayerRegionVision or not ScriptLib.RevertPlayerRegionVision then
                function LF_Start_Optimization() end
                function LF_Stop_Optimization() end
                function LF_Stop_Optimization_All() end
            end
            if not ScriptLib.SetGalleryRevivePoint then
                function LF_Set_Revive_Point(context,point)
                    if point then ScriptLib.SetGroupTempValue(context,"revive_point",point,{}) end
                end
            end
            if not ScriptLib.MarkGroupLuaAction then function LF_Mark_Lua_Action() end end
            if not ScriptLib.GetGalleryUidList or not ScriptLib.AddExhibitionReplaceableData then
                function LF_Update_Exhibition() end
            end
            """;

    private static final String DODGE = """
            -- The scene ticks the aimed attacks. Avoid a second, Lua time-axis based attack loop.
            function action_select_option_challenge_sandworm(context,evt) return 0 end
            function action_select_option_dodge_challenge(context,evt)
                if evt.param1 ~= defs.worktop_id or evt.param2 ~= 177 then return 0 end
                if ScriptLib.GetGroupVariableValue(context,"is_success") == 1 then return 0 end
                if ScriptLib.ActiveChallenge(context,666,2012004,defs.challenge_time,defs.max_hit_times,0,0) ~= 0
                    or not ScriptLib.IsChallengeStartedByChallengeId(context,2012004) then return -1 end
                ScriptLib.SetGadgetStateByConfigId(context,defs.worktop_id,GadgetState.GearStart)
                LF_Start_Play(context)
                return 0
            end
            local success = action_challenge_success_dodge_challenge
            local failure = action_challenge_fail_dodge_challenge
            function action_challenge_success_dodge_challenge(context,evt)
                return success(context,{param1=2012003})
            end
            function action_challenge_fail_dodge_challenge(context,evt)
                return failure(context,{param1=2012002})
            end
            """;

    private static final String LUMEN = """
            -- The gallery settlement API is unavailable. The local route owns the obstacle
            -- suites and the authored finish state.
            -- Clearing the last wave before arrival already fired the restart event.
            local atLastGate = condition_EVENT_PLATFORM_REACH_POINT_582239
            function condition_EVENT_PLATFORM_REACH_POINT_582239(context,evt)
                return atLastGate(context,evt)
                    and ScriptLib.GetGroupVariableValue(context,"IsObstacle9Available") > 0
            end
            local function clear(context)
                for i=2,10 do ScriptLib.RemoveExtraGroupSuite(context,166001582,i) end
            end
            function action_challenge_success(context,evt)
                clear(context)
                return ScriptLib.GoToGroupSuite(context,166001582,11)
            end
            function action_challenge_fail(context,evt)
                clear(context)
                return ScriptLib.RefreshGroup(context,{group_id=166001582,suite=1})
            end
            """;
}
