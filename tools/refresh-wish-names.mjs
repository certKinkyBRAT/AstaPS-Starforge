// Run with Node.js and pass the server's data/gacha/mappings.js and a new output path.
// The server keeps this file across upgrades and reads it on each /gacha/mappings request.
import { readFileSync, writeFileSync } from "node:fs";

const [, , input, output] = process.argv;
if (!input || !output) {
    throw new Error("Usage: node tools/refresh-wish-names.mjs mappings.js updated.js");
}

function readDefaults(path) {
    const file = new URL("../src/main/resources/defaults/data/" + path, import.meta.url);
    return JSON.parse(readFileSync(file, "utf8"));
}

const mappings = JSON.parse(readFileSync(input, "utf8")
    .replace(/^\s*mappings\s*=\s*/, "").replace(/;\s*$/, ""));
const characters = readDefaults("gacha/character-names.json");
const weapons = readDefaults("gacha/weapon-names.json");
const banner = readDefaults("Banners.json").find(b => b.bannerType === "CHRONICLE");
const fiveStars = new Set(banner.rateUpItems5);
const fourStars = new Set([...banner.fallbackItems4Pool1, ...banner.fallbackItems4Pool2]);
for (const path of readDefaults("GachaEpitomizedPrefabMap.json")) {
    for (const id of path.displayItemIds) fourStars.add(id);
}

// Use the same English names as Details. Leave usable translations and unrelated IDs alone.
for (const [locale, entries] of Object.entries(mappings)) {
    for (const [id, name] of Object.entries({...characters, ...weapons})) {
        const label = entries[id]?.[0];
        if (!locale.startsWith("en") && label && label !== id && !label.includes("[N/A]")) {
            continue;
        }
        const color = fiveStars.has(+id) ? "yellow" : fourStars.has(+id) ? "purple" : "blue";
        entries[id] = [name, color];
    }
}
writeFileSync(output, "mappings = " + JSON.stringify(mappings) + ";\n", {flag: "wx"});
