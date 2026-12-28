// node tools/audit-natlan.cjs <7.3 resource root> [report.json]
// Structural checks only. A valid reference does not establish that a client emits the event.
const fs = require("node:fs");
const path = require("node:path");
const root = process.argv[2] || "resources";
const read = file => JSON.parse(fs.readFileSync(path.join(root, file + ".json"), "utf8"));
const excel = name => read("ExcelBinOutput/" + name + "ExcelConfigData");
const index = (rows, key) => new Map(rows.map(r => [r[key], r]));
const chapters = new Set(excel("Chapter").filter(c => c.cityId === 6).map(c => c.id));
const parents = excel("MainQuest").filter(q =>
    (chapters.has(q.chapterId) && q.type !== "EQ") ||
    (q.id >= 75000 && q.id < 76000 && q.type === "WQ"));
const rewards = index(excel("Reward"), "rewardId");
const monsters = index(excel("Monster"), "id");
const items = new Set(["Material", "Weapon", "Reliquary", "HomeWorldFurniture"].flatMap(k => excel(k).map(i => i.id)));
const rows = index(excel("Quest"), "subId");
const dungeons = index(excel("Dungeon"), "id");
const points = read("BinOutput/Scene/Point/scene3_point").points;
const server = path.join(__dirname, "../src/main/java/emu/grasscutter/game/quest");
const source = name => fs.readFileSync(path.join(server, name + ".java"), "utf8");
const supported = new Set(source("enums/QuestContent").match(/QUEST_CONTENT_\w+/g));
const errors = [];
const absentGroups = new Set();
const report = [];
let rewardReferences = 0, steps = 0, entries = 0;
for (const parent of parents) {
    const bin = read("BinOutput/Quest/" + parent.id);
    const ids = bin.rewardIdList || [];
    if (JSON.stringify(ids) !== JSON.stringify(parent.rewardIdList || []))
        errors.push([parent.id, "BinOutput and Excel rewards differ"]);
    for (const id of ids.filter(Boolean)) {
        rewardReferences++;
        const list = rewards.get(id)?.rewardItemList?.filter(i => i.itemId) || [];
        if (!list.length || list.some(i => !items.has(i.itemId) || !(i.itemCount > 0)))
            errors.push([parent.id, "missing or malformed reward", id]);
    }
    const children = [...(bin.subQuests || [])].sort((a, b) => a.order - b.order);
    const info = {parent: parent.id, chapter: parent.chapterId, rewards: ids,
        opening: children[0]?.subId, endings: children.filter(q => q.finishParent).map(q => q.subId),
        placeholderGates: [], missingConditions: [], missingContentTypes: [], lua: [], missingGroups: []};
    for (const child of children) {
        steps++;
        const q = rows.get(child.subId);
        if (!q || q.mainId !== parent.id) {
            errors.push([parent.id, "missing step", child.subId]);
            continue;
        }
        if (q.acceptCond.some(c => c.type === "QUEST_COND_STATE_EQUAL" && c.param[0] === 0))
            info.placeholderGates.push(q.subId);
        if (!q.finishCond.some(c => c.type)) info.missingConditions.push(q.subId);
        for (const c of q.finishCond) {
            if (c.type && !supported.has(c.type)) info.missingContentTypes.push([q.subId, c.type]);
            if (c.type === "QUEST_CONTENT_LUA_NOTIFY") info.lua.push([q.subId, c.param_str]);
            if (c.type === "QUEST_CONTENT_ENTER_DUNGEON") {
                entries++;
                const [dungeon, point] = c.param;
                // Some rows put the destination in param_str. Test the overworld point first.
                const scene = points[point]?.dungeonIds?.includes(dungeon) ? 3 : Number(c.param_str || 3);
                const table = scene === 3 ? points : read("BinOutput/Scene/Point/scene" + scene + "_point").points;
                if (!dungeons.has(dungeon) || !table?.[point]?.dungeonIds?.includes(dungeon))
                    errors.push([q.subId, "check dungeon entrance", scene, point, dungeon]);
            }
        }
        for (const key of ["beginExec", "finishExec", "failExec"]) {
            const valid = q[key].filter(a => a.type);
            for (const action of valid.length ? valid : child[key] || []) {
                if (!/^QUEST_EXEC_(REFRESH_GROUP_SUITE|NOTIFY_GROUP_LUA|REGISTER_DYNAMIC_GROUP)$/.test(action.type))
                    continue;
                const [scene, specs] = action.param;
                for (const spec of specs.split(";").filter(Boolean)) {
                    const group = spec.split(",")[0];
                    const file = path.join(root, "Scripts/Scene", scene, "scene" + scene + "_group" + group + ".lua");
                    if (!fs.existsSync(file)) {
                        info.missingGroups.push([q.subId, scene, group]);
                        absentGroups.add(group);
                    }
                }
            }
        }
    }
    report.push(info);
}
// Check each fallback against the actual scene, event key, count and spawn definitions.
const fallback = source("NatlanEncounters");
const definitions = [...fallback.matchAll(/step\((\d+), (\d+), ([\d.-]+)f, ([\d.-]+)f, ([\d.-]+)f, \d+, "([^"]+)", (\d+)([\d,\s]*)\)/g)];
if (!definitions.length) errors.push("no encounter definitions found");
for (const [, id, scene, x, y, z, key, group, enemies] of definitions) {
    const q = rows.get(+id);
    const c = q?.finishCond[0];
    // Stadium return 500109 has no guide. Its failure condition specifies the scene.
    const location = q?.guide?.guideScene || q?.failCond.find(f => f.type === "QUEST_CONTENT_LEAVE_SCENE")?.param[0];
    const checkpoint = [7517901, 7517904].includes(+id) && key === "natlan_path_" + id && !q.finishCond.length;
    if (location !== +scene || (!checkpoint && (q.finishCond.length !== 1 ||
        c?.type !== "QUEST_CONTENT_LUA_NOTIFY" || c.param_str !== key || Math.max(1, c.count) !== 1)))
        errors.push([id, "quest event mismatch"]);
    const pos = q?.guide?.param?.[0]?.match(/:([\d.-]+),([\d.-]+),([\d.-]+)/);
    if (pos && [x, y, z].some((v, i) => +v !== +pos[i + 1])) errors.push([id, "guide position mismatch"]);
    for (const monster of enemies.split(",").map(Number).filter(Boolean))
        if (!monsters.get(monster)?.hpBase) errors.push([id, "missing monster", monster]);
}
const summary = {parents: parents.length, steps, rewardReferences, entries,
    fallbackSteps: definitions.length, missingGroupFiles: absentGroups.size,
    unknownContent: report.flatMap(r => r.missingContentTypes).length,
    emptyConditions: report.flatMap(r => r.missingConditions).length, errors};
console.log(JSON.stringify(summary, null, 2));
if (process.argv[3]) fs.writeFileSync(process.argv[3], JSON.stringify({summary, report}, null, 2));
if (errors.length) process.exitCode = 1;
