'use strict';
// All copy is local. Schedule data and player clocks are rendered as text only.
const $ = id => document.getElementById(id);
const questNotes = [
 ['book','Quest Adventure EXP','Reach AR60 by the end of Nod-Krai',[
  ['Archon and Story Quests','give 6.55242× Adventure EXP, rounded to the nearest whole point per reward. World and Event Quests give 15×.'],
  ['Starting at AR1,','complete every Archon Quest and permanent character story through Nod-Krai, including interludes and Tribal Chronicles. Together they give 1,880,201 Adventure EXP. AR60 takes 1,880,200.'],
  ['Clear the ascension trials','at AR25, 35, 45 and 50. The AR58 trial unlocks World Level 9 and is optional for AR60.'],
  ['Daily commissions,','Katheryne’s completion bonus and other sources still give their usual Adventure EXP. Extra EXP can get you to AR60 sooner.']
 ]],
 ['wish','Intertwined Fates','50 per regional finale · 10 per other act',[
  ['Archon Quests','give 10 Intertwined Fates at the end of each act or interlude. A main regional finale gives 50 in total, enough for a guaranteed five-star on Chronicled Wish.'],
  ['Character stories','give 10 once per character, on the last available act. For Zhongli, Raiden Shogun, Yoimiya, Nahida and Cyno, finish Act II. Each complete Natlan Tribal Chronicle also counts once.'],
  ['Through Nod-Krai,','seven regional finales give 350, other Archon acts give 390 and 59 character stories give 590. That’s 1,330 Intertwined Fates in total.'],
  ['Snezhnaya','adds 120 for a total of 1,450 in Version 7.3. Its last available act counts as the regional finale. Previously rewarded quests do not pay again.']
 ]],
];
const entries = [
 ['mora','Mora costs & Ley Lines','Standard prices restored · 80% less Mora from Wealth',[
  ['Upgrades, crafting and forging','now cost the Mora shown in the game. Weapon refinement costs depend on the weapon and its current rank.'],
  ['Mystic Enhancement Ore','costs 50 Mora per standard craft or 100 Mora for the six-ore Resin recipe. Cancelling an older order refunds the rate you paid.'],
  ['Shops','no longer charge five times the base price. Mondstadt General Goods uses standard prices for 68 ingredients. The other 10 have no standard shop price and keep their existing prices.'],
  ['Blossoms of Wealth','give one fifth of the previous Mora at every World Level. At World Level 9, each roll gives 56,250 Mora on Easy, 78,750 on Medium, 112,500 on Hard or 157,500 on Very Hard.'],
  ['Primogem chances and amounts','stay the same. Choose your region, World Level and payment below to see the total for your claim.']
 ]],
 ...questNotes,
 ['swirl','Spiral Abyss','18 stars for 4–6 Acquaint Fates',[
  ['Start at Floor 11.','Floors 9 and 10 are credited without loot. Finish every chamber on Floor 11 with at least six stars in total to open Floor 12.'],
  ['Each floor','pays 250, 250 and 500 Primogems at three, six and nine stars. Ordinary chamber loot and star chest Mora are tripled.'],
  ['A perfect round','pays 2,000 Primogems across both floors. Earn all 18 stars and settle chamber rewards for 4, 5 or 6 Acquaint Fates at reset, all equally likely.'],
  ['Your clock runs for 24 hours.','Claim partial rewards before it expires. A timeout advances one lineup, even after several days away. A chamber already in progress can finish.'],
  ['Enemies','reach levels 105 / 108 / 110 on Floor 11 and 112 / 115 / 118 on Floor 12. Their HP multipliers are 20× and 25× respectively.']
 ]],
 ['gem','Daily commissions','3,000 Primogems for a complete day',[
  ['Four commissions','pay 500 Primogems each. Visit Katheryne after all four for another 1,000.'],
  ['Adventure Rank','rewards pay triple the base quantities except Acquaint Fates. Ranks 2–60 include 19 Acquaint Fates in total. Previously claimed ranks stay claimed.']
 ]],
 ['bloom','Resin & Ley Lines','Choose a region and payment in Rewards',[
  ['Original Resin','refills at one point per second up to 2,000. Spend 20 for one roll or 40 for two. Fragile Resin, Condensed Resin or a direct Primogem payment gives three rolls.'],
  ['Wealth','guarantees Mora. Each roll has a 75% chance of 25 Primogems on Easy, 50 on Medium or 51–65 on Hard. Very Hard gives an 85% chance of 60–75.'],
  ['Revelation','rolls Crystal Chunks and each available EXP book independently. Both blossoms give 600 Adventure EXP per roll.'],
  ['Camp enemies','give three material rolls for common enemies and one for elites. Higher difficulties increase enemy levels and Mora rolls.']
 ]],
 ['wish','Chronicled Wish','150 five-star choices · A five-star by wish 50',[
  ['Chart a course','for a character or weapon. Your first five-star has a 30% chance to be the chosen item. A miss gives a standard item of the same type and one Fate Point, guaranteeing your next five-star on that course.'],
  ['Wish odds','are 0.1% for a five-star on each of pulls 1–49. Pull 50 guarantees a five-star if you have not drawn one earlier.'],
  ['Version 7.3','adds Anastasya, Danica, Silverdawn and Torrents of Spring to the selection.']
 ]],
 ['feather','Artifacts & domains','6–10 five-star artifacts per top-tier roll',[
  ['Farming domains','add 25 enemy levels and multiply HP by five. Weapon and talent material quantities are tripled per roll. Trounce enemies also gain 25 levels.'],
  ['Level 90 artifact domains','give 6–10 five-star pieces per roll. Eligible five-star drops start with four maximum-value substats. CRIT stats have higher selection weights.'],
  ['Strongboxes','exchange three artifacts for one. Neither Strongboxes nor artifact domains give Dust of Enlightenment or Sanctifying Elixir.']
 ]],
 ['book','Exploration & treasure','4,000 Primogems per new waypoint',[
  ['First activations','grant 4,000 Primogems for regular waypoints and 8,000 for Statues of The Seven or eligible domain entrances. Each gives 50 Adventure EXP. The tutorial waypoint is excluded.'],
  ['Statue upgrades','award 480 Primogems plus 240 for every Oculus required by that level. Partial offerings count toward the completed level. See Rewards for your region.'],
  ['Ordinary treasure chests','give 30 Adventure EXP. Common chests pay 100 Primogems, Exquisite 200, Precious 400 and Luxurious 1,000. Luxurious chests also give two Dust and two Elixirs.'],
  ['Travel','without spending stamina. Adventure Rank ascensions take place at ranks 25, 35, 45, 50 and 58.']
 ]],
 ['sword','Combat & characters','Local Legends can drop up to 3 Acquaint Fates',[
  ['Regular and elite enemies','in the open world have 5× HP. World bosses have 5× HP up to World Level 6, 10× at 7 and 25× at 8 and 9.'],
  ['Local Legends','have one Fate roll per eligible defeat. The chances are 15% for one, 5% for two and 1% for three.'],
  ['Enemy drops','go straight to inventory on land and underwater. Check Rewards for bonus Mora and material chances.'],
  ['Character stats','depend on the character and ascension rank. Look up the bonuses in Character stats.']
 ]],
 ['book','Battle Pass','Free Gnostic Hymn • 2,000 Primogems per level',[
  ['Repeatable quests','reset when you claim their BP EXP. Each level takes 1,000 BP EXP.'],
  ['Rewards','include Fates, Primogems, Fragile Resin and upgrade materials.'],
  ['Gnostic Hymn','is free every pass. Claim rewards from both rows.'],
  ['Buying levels','costs 2,000 Primogems per level, even if the game shows 150.']
 ]],
 ['gem','Shops','5 Intertwined Fates for 15 Acquaint Fates',[
  ['Gift Shop','has six Acquaint Fate offers. Check their unit prices and total costs in Rewards.'],
  ['Starglitter Exchange','sells Fragile Resin for 25 Masterless Starglitter each. Five-star character duplicates beyond C6 have a 30% chance to give one Masterless Stella Fortuna.'],
  ['In Mondstadt,','General Goods stocks 78 unlimited ingredients. Sara offers three dishes and ten recipes. Wagner offers 27 weapon refinement materials.']
 ]]
];
function el(type,text,cls){
 const node=document.createElement(type);
 if(text!=null) node.textContent=text;
 if(cls)node.className=cls;
 return node;
}
function button(label,action,cls){
 const node=el('button',label,cls);
 node.type='button';node.onclick=action;return node;
}
const tabs = [...document.querySelectorAll('[data-tab]')];
function tab(selected){
 for(const button of tabs){
  const active=button.dataset.tab===selected;
  $(button.dataset.tab).hidden=!active;
  button.setAttribute('aria-pressed',active);
 }
 const guide=selected==='stats'||selected==='rewards';
 $('clock').hidden=guide;
 if(guide)$('pair').hidden=true;
 if(selected==='abyss')reveal();
 const hash=selected==='rewards'?rewardHash():'#'+selected;
 if(location.hash!==hash && (selected!=='notes'||location.hash))history.replaceState(null,'',hash);
}
tabs.forEach(n=>n.onclick=()=>tab(n.dataset.tab));
const panels=entries.map(([icon,title,subtitle,items])=>{
 const panel=el('details'),summary=el('summary'),badge=el('span',null,'icon'),label=el('span'),info=el('div',null,'info');
 badge.innerHTML='<svg aria-hidden="true"><use href="#'+icon+'"/></svg>';
 label.append(el('b',title),el('span',subtitle));summary.append(badge,label);
 for(const [lead,copy] of items){
  const p=el('p');p.append(el('strong',lead),' '+copy);info.append(p);
 }
 if(title==='Combat & characters')info.append(
  button('Find a character  →',()=>{tab('stats');$('stats').scrollIntoView()},'plain'),
  button('Enemy drops  →',()=>{openEnemies();$('rewards').scrollIntoView()},'plain'));
 const shortcut={'Mora costs & Ley Lines':'Ley Lines','Quest Adventure EXP':'Quest rewards','Intertwined Fates':'Quest rewards','Daily commissions':'Daily commissions','Resin & Ley Lines':'Ley Lines','Exploration & treasure':'Statue upgrades','Shops':'Gift Shop','Battle Pass':'Battle Pass','Artifacts & domains':'Artifact domains'}[title];
 if(shortcut)info.append(button(shortcut+'  →',()=>{
  tab('rewards');showSource(sources.findIndex(source=>source[0]===shortcut));$('source').scrollIntoView();
 },'plain'));
 if(title==='Spiral Abyss')info.append(button('Explore all 28 lineups  →',()=>{tab('abyss');$('abyss').scrollIntoView()},'plain'));
 panel.append(summary,info);$('entries').append(panel);
 panel.ontoggle=()=>$('all').textContent=panels.every(p=>p.open)?'Collapse all':'Expand all';
 return panel;
});
$('all').onclick=()=>{const expand=panels.some(p=>!p.open);panels.forEach(p=>p.open=expand)};
let rows=[],current,live,until=0,filter='',key='',pending=false;
const official=(r,full=false)=>new Date(r.date+'T00:00:00Z').toLocaleDateString('en-GB',{day:full?'numeric':undefined,month:full?'long':'short',year:'numeric',timeZone:'UTC'});
const visible=()=>rows.filter(r=>!filter||r.version===filter);
function reveal(){
 const n=$('choices').querySelector('[aria-pressed=true]');
 if(!n)return;
 const box=$('choices');
 box.scrollTop+=n.getBoundingClientRect().top-box.getBoundingClientRect().top-(box.clientHeight-n.offsetHeight)/2;
 box.scrollLeft+=n.getBoundingClientRect().left-box.getBoundingClientRect().left-(box.clientWidth-n.offsetWidth)/2;
}
// Names are the stable keys in rotations.json. Group IDs reuse Enemy Bonus Drops
// portraits. Other variants use their own chamber preview art in a 16 × 12 sheet.
const abyssArt = {
 "Abyss Herald: Frost Fall":{"tile":0},
 "Abyss Lector: Fathomless Flames":{"tile":1},
 "Abyss Lector: Violet Lightning":{"tile":2},
 "Aeonblight Drake":{"tile":3},
 "Algorithm of Semi-Intransient Matrix of Overseer Network":{"tile":4},
 "Anemo Specter":{"group":34},
 "Arithmetic Enhancer Mek - Ousia":{"tile":5},
 "Arithmetic Enhancer Mek - Pneuma":{"tile":5},
 "Assault Specialist Mek - Ousia":{"group":54},
 "Assault Specialist Mek - Pneuma":{"group":54},
 "Battle-Hardened Chimeric Burrowbeast":{"tile":6},
 "Battle-Hardened Chimeric Volkodlak Archer":{"tile":7},
 "Battle-Hardened Domovoy Sculptor":{"tile":8},
 "Battle-Hardened Elite Treasure Hoarder":{"tile":9},
 "Battle-Hardened Fireblade Shock Trooper":{"tile":10},
 "Battle-Hardened Glacial Wolf":{"tile":11},
 "Battle-Hardened Grounded Geoshroom":{"tile":12},
 "Battle-Hardened Lightkeeper":{"tile":13},
 "Battle-Hardened Pipilpan Idol":{"tile":14},
 "Battle-Hardened Precursor's Secret Source Matrix of Overseer Network":{"tile":15},
 "Battle-Hardened Primordial Bathysmal Vishap":{"group":38},
 "Battle-Hardened Prism Slime":{"tile":16},
 "Battle-Hardened Tent Tortoise":{"tile":17},
 "Battle-Hardened Waveshuttler":{"tile":18},
 "Battle-Scarred Rock Crab":{"tile":19},
 "Biting-Cold Wayob Manifestation":{"tile":20},
 "Black Serpent Knight: Windcutter":{"tile":21},
 "Blazing Axe Mitachurl":{"group":4},
 "Bubbler Seahorse":{"tile":22},
 "Burning-Aflame Wayob Manifestation":{"tile":23},
 "Cherubic Sea Hare":{"tile":24},
 "Chimeric Armored Beast":{"group":100},
 "Chimeric Burrowbeast":{"tile":25},
 "Chimeric Crocohoof":{"tile":26},
 "Chimeric Horned Bear":{"tile":27},
 "Chimeric Skorp":{"tile":28},
 "Chimeric Winged Elephant":{"tile":29},
 "Chimeric Winged Lion":{"tile":30},
 "Close Combat Scout Landcruiser":{"tile":31},
 "Close Combat Storm Landcruiser":{"group":85},
 "Consecrated Fanged Beast":{"tile":32},
 "Consecrated Horned Crocodile":{"tile":33},
 "Consecrated Red Vulture":{"group":51},
 "Consecrated Scorpion":{"tile":34},
 "Construction Specialist Mek - Ousia":{"tile":35},
 "Construction Specialist Mek - Pneuma":{"tile":35},
 "Crackling Axe Mitachurl":{"group":4},
 "Cryo Abyss Mage":{"tile":36},
 "Cryo Slime":{"tile":37},
 "Cryo Specter":{"tile":38},
 "Cutting Edge All-Purpose Scout Landcruiser":{"tile":39},
 "Cutting Edge All-Purpose Storm Landcruiser":{"tile":40},
 "Cutting Edge Fire Support Ground Effect Landcruiser":{"tile":41},
 "Domain Keeper":{"group":95},
 "Electro Abyss Mage":{"tile":42},
 "Electro Specter":{"tile":43},
 "Emperor of Fire and Iron":{"tile":44},
 "Eremite Axe Vanguard":{"tile":45},
 "Eremite Crossbow":{"tile":46},
 "Eremite Daythunder":{"tile":47},
 "Eremite Desert Clearwater":{"tile":48},
 "Eremite Floral Ring-Dancer":{"tile":49},
 "Eremite Galehunter":{"tile":50},
 "Eremite Linebreaker":{"tile":51},
 "Eremite Ravenbeak Halberdier":{"tile":52},
 "Eremite Scorching Loremaster":{"tile":53},
 "Eremite Stone Enchanter":{"tile":54},
 "Eremite Sunfrost":{"group":44},
 "Eremite Sword-Dancer":{"tile":55},
 "Eroding Avatar of Lava":{"tile":56},
 "Experimental Field Generator":{"tile":57},
 "Fanged Zealot":{"tile":58},
 "Fatui Cryo Cicin Mage":{"tile":59},
 "Fatui Electro Cicin Mage":{"group":1},
 "Fatui Pyro Agent":{"group":10},
 "Fatui Skirmisher - Cryogunner Legionnaire":{"tile":60},
 "Ferocious Warrior: Grappler":{"tile":61},
 "Ferocious Warrior: Human Ram":{"tile":62},
 "Ferocious Warrior: Wrestler":{"tile":63},
 "Fisher of Hidden Depths":{"group":91},
 "Flow-Inverted Wayob Manifestation":{"tile":64},
 "Flowing Blade Grease-Saw":{"tile":65},
 "Flowing Blade Harpoon-Thrower":{"tile":66},
 "Flowing Blade Skirmisher":{"tile":67},
 "Fluid Avatar of Lava":{"group":73},
 "Foliar-Swift Wayob Manifestation":{"tile":68},
 "Force Recon Ground Effect Landcruiser":{"tile":69},
 "Force Recon Scout Landcruiser":{"tile":70},
 "Forged Sand Interrogator":{"tile":71},
 "Forged Sand Javelineer":{"tile":72},
 "Forged Sand Shieldbreaker":{"tile":73},
 "Frostarm Lawachurl":{"tile":74},
 "Frostnight Herra":{"tile":75},
 "Furnace Shell Mountain Weasel":{"group":80},
 "Geo Specter":{"tile":76},
 "Geological Survey Mek - Pneuma":{"tile":77},
 "Geovishap":{"group":24},
 "Glacial Warden":{"tile":78},
 "Glaciomancer":{"tile":79},
 "Gleaming Charge: Frostnight Scion":{"group":82},
 "Gluttonous Yumkasaur Mountain King":{"tile":80},
 "Golden Wolflord":{"tile":81},
 "Goldflame Qucusaur Tyrant":{"tile":82},
 "Grounded Geoshroom":{"tile":83},
 "Grounded Hydroshroom":{"tile":84},
 "Guardian Blade of Drifting Snow":{"tile":85},
 "Hexadecatonic Battle-Hardened Mandragora":{"tile":86},
 "Hilichurl Berserker":{"tile":87},
 "Hilichurl Fighter":{"group":18},
 "Hydro Hilichurl Rogue":{"tile":88},
 "Hydro Mimic Boar":{"tile":89},
 "Hydro Slime":{"tile":90},
 "Hydro Specter":{"tile":91},
 "Hydro Tulpa":{"tile":92},
 "Ice Shield Hilichurl Guard":{"group":18},
 "Ice Shieldwall Mitachurl":{"group":4},
 "Icebound Reflection":{"group":105},
 "Icewind Suite: Nemesis of Coppelius":{"tile":93},
 "Iktomisaurus":{"tile":94},
 "Iktomisaurus Warrior: Icy Tidebearer":{"tile":95},
 "Immortal Construct":{"tile":96},
 "Iniquitous Baptist - Caller of Flood, Flame, and Fulmination":{"tile":97},
 "Iniquitous Baptist - Invoker of Fire, Frost, and Fulmination":{"tile":97},
 "Jadeplume Terrorshroom":{"tile":98},
 "Juvenile Tree Segment":{"tile":99},
 "Kairagi: Dancing Thunder":{"tile":100},
 "Kairagi: Fiery Might":{"group":29},
 "Knuckle Duckle":{"tile":101},
 "Koholasaurus":{"tile":102},
 "Koholasaurus Warrior: Reefsplitter":{"tile":103},
 "Koholasaurus Warrior: Waveshuttler":{"tile":18},
 "Large Cryo Slime":{"tile":104},
 "Large Electro Slime":{"tile":105},
 "Large Hydro Slime":{"group":20},
 "Large Pyro Slime":{"tile":106},
 "Large Shatterstone Breacher Primus":{"group":57},
 "Lava Dragon Statue":{"tile":107},
 "Legatus Golem":{"tile":108},
 "Lord of the Hidden Depths: Whisperer of Nightmares":{"tile":109},
 "Maguu Kenki":{"tile":110},
 "Maguu Kenki: Galloping Frost":{"tile":111},
 "Maguu Kenki: Lone Gale":{"tile":112},
 "Maguu Kenki: Mask of Terror":{"tile":113},
 "Millennial Pearl Seahorse":{"tile":114},
 "Mirror Maiden":{"group":30},
 "Mutant Electro Slime":{"tile":115},
 "Nimble Harvester Mek - Pneuma":{"tile":116},
 "Nobushi: Hitsukeban":{"tile":117},
 "Nobushi: Jintouban":{"tile":118},
 "Nobushi: Kikouban":{"tile":119},
 "Oprichniki Fireblade Shock Trooper":{"tile":10},
 "Oprichniki Grenadier":{"tile":120},
 "Oprichniki Hailstorm Cannoneer":{"tile":121},
 "Oprichniki Line Trooper":{"group":84},
 "Oprichniki Medic":{"group":84},
 "Oprichniki Support Trooper":{"tile":122},
 "Oprichniki Thunderblitz Gvardiya":{"tile":123},
 "Oprichniki Vanguard":{"group":84},
 "Perpetual Mechanical Array":{"tile":124},
 "Praetorian Golem":{"group":67},
 "Precursor's Secret Source Matrix of Overseer Network":{"group":96},
 "Primal Construct: Prospector":{"group":48},
 "Primal Construct: Reshaper":{"group":48},
 "Primo Geovishap":{"tile":125},
 "Primordial Bathysmal Vishap":{"group":38},
 "Primordial Bathysmal Vishap Hatchling":{"group":38},
 "Pyro Slime":{"tile":126},
 "Qucusaurus":{"tile":127},
 "Qucusaurus Warrior: Blazing Sky":{"tile":128},
 "Qucusaurus Warrior: Heartstar Hammer":{"tile":129},
 "Radiant Antelope":{"group":86},
 "Radiant Bladehorn":{"tile":130},
 "Radiant Glacial Wolf":{"tile":131},
 "Radiant Lunapod":{"tile":132},
 "Radiant Moonfly":{"tile":133},
 "Radiant Moongecko":{"tile":134},
 "Recon Log Mek - Ousia":{"tile":135},
 "Recon Log Mek - Pneuma":{"tile":135},
 "Rock-Cavernous Wayob Manifestation":{"group":72},
 "Rockfond Rifthound":{"group":35},
 "Rugged Elder Leshy":{"group":102},
 "Ruin Cruiser":{"tile":136},
 "Ruin Defender":{"group":31},
 "Ruin Destroyer":{"tile":137},
 "Ruin Drake: Earthguard":{"group":43},
 "Ruin Drake: Skywatch":{"group":43},
 "Ruin Grader":{"tile":138},
 "Ruin Guard":{"group":3},
 "Ruin Scout":{"tile":139},
 "Secret Source Automaton: Configuration Device":{"tile":140},
 "Secret Source Automaton: Hunter-Seeker":{"group":74},
 "Secret Source Automaton: Overseer Device":{"tile":141},
 "Shadowy Husk: Defender":{"tile":142},
 "Shadowy Husk: Line Breaker":{"tile":143},
 "Shadowy Husk: Standard Bearer":{"group":40},
 "Solitary Suanni":{"tile":144},
 "Spiritspeaker Warrior: Contemplator":{"tile":145},
 "Spiritspeaker Warrior: Determinator":{"tile":146},
 "Spiritspeaker Warrior: Psychokinetic":{"tile":147},
 "Sternshield Crab":{"tile":148},
 "Stonehide Lawachurl":{"group":22},
 "Super-Heavy Landrover: Mechanized Fortress":{"tile":149},
 "Suppression Specialist Mek - Ousia":{"tile":150},
 "Suppression Specialist Mek - Pneuma":{"tile":150},
 "Swiftstep Armed Courier":{"tile":151},
 "Swiftstep Seeker":{"tile":152},
 "Swiftstep Storm Scout":{"tile":153},
 "Tainted Water-Splitting Phantasm":{"group":56},
 "Tainted Water-Spouting Phantasm":{"tile":154},
 "Tatankasaurus Warrior: Skybreaker":{"tile":155},
 "Tatankasaurus Warrior: Spiritlight Chaser":{"tile":156},
 "Tenebrous Mimesis - Anemo Hilichurl Rogue":{"group":75},
 "Tenebrous Mimesis - Crackling Axe Mitachurl":{"group":75},
 "Tenebrous Mimesis - Ruin Guard":{"group":75},
 "Tenebrous Mimesis - Secret Source Automaton: Hunter-Seeker":{"group":75},
 "Tenebrous Mimesis - Tepetlisaurus Warrior: Shard Striker":{"group":75},
 "Tenebrous Papilla: Type I":{"tile":157},
 "Tenebrous Papilla: Type II":{"tile":157},
 "Tenebrous Papilla: Type III":{"tile":157},
 "Tepetlisaurus":{"group":70},
 "Tepetlisaurus Warrior: Rockbreaker Blade":{"tile":158},
 "Tepetlisaurus Warrior: Shard Striker":{"group":71},
 "Thundercraven Rifthound":{"tile":159},
 "Thunderhelm Lawachurl":{"tile":160},
 "Thundering Wayob Manifestation":{"tile":161},
 "Treasure Hoarders: Crusher":{"tile":162},
 "Treasure Hoarders: Pugilist":{"tile":163},
 "Treasure Hoarders: Scout":{"group":21},
 "Veteran Arithmetic Enhancer Mek":{"tile":5},
 "Veteran Fatui Skirmisher - Cryogunner Legionnaire":{"tile":60},
 "Veteran Fatui Skirmisher - Electrohammer Vanguard":{"tile":164},
 "Veteran Fatui Skirmisher - Pyroslinger Bracer":{"group":5},
 "Veteran Frost Operative":{"group":60},
 "Veteran Tainted Water-Splitting Phantasm":{"group":56},
 "Veteran Tainted Water-Spouting Phantasm":{"tile":154},
 "Veteran Wind Operative":{"tile":165},
 "Volkodlak Lobber":{"group":101},
 "Volkodlak Sharpshooter":{"tile":166},
 "Voywolf Hunter":{"tile":167},
 "Watcher: Fallen Vigil":{"tile":168},
 "Wavebinder":{"tile":169},
 "Wayward Hermetic Spiritspeaker":{"tile":170},
 "Wilderness Exile":{"group":83},
 "Wilderness Hunter":{"tile":171},
 "Wind Operative":{"tile":165},
 "Winged Cryoshroom":{"tile":172},
 "Winged Dendroshroom":{"tile":173},
 "Winged Warrior: Feathershedder":{"tile":174},
 "Winged Warrior: Skymaster":{"tile":175},
 "Winged Warrior: Skysoarer":{"tile":176},
 "Xuanwen Beast":{"group":65},
 "Yumkasaurus":{"tile":177},
 "Yumkasaurus Warrior: Flowing Skyfire":{"tile":178},
 "Yumkasaurus Warrior: Whirling Leaves":{"tile":179}
};
function abyssEnemy(label){
 const [name,count]=label.split(' ×');
 const row=el('li',null,'abyss-enemy'),art=abyssArt[name];
 if(art?.group){
  row.append(enemyPortrait(art.group));
 }else if(art){
  const face=el('i',null,'portrait abyss-face');
  face.setAttribute('aria-hidden','true');
  face.style.backgroundPosition=(art.tile%16)*100/15+'% '+Math.floor(art.tile/16)*100/11+'%';
  row.append(face);
 }
 row.append(el('span',name));
 if(count)row.append(el('span',' ×'+count,'quantity'));
 return row;
}
function show(r,scroll=true){
 if(!r)return;current=r;
 $('number').textContent=(live===r?'My rotation · ':'')+'Round '+(rows.indexOf(r)+1)+' / 28 · Schedule '+r.id;
 $('season').textContent='Version '+r.version;
 $('date').textContent='Official lineup · '+official(r,true);
 const top=$('choices').scrollTop,left=$('choices').scrollLeft;
 $('choices').textContent='';
 for(const item of visible()){
  const b=button('',()=>show(item,false));
  b.append(el('span',(item===live?'★ ':'')+official(item)),el('b','v'+item.version));
  b.setAttribute('aria-pressed',item===r);b.title='Schedule '+item.id;
  $('choices').append(b);
 }
 if(scroll)reveal();else{$('choices').scrollTop=top;$('choices').scrollLeft=left}
 $('rooms').textContent='';
 for(const [i,room] of r.chambers.entries()){
  if(i%3===0)$('rooms').append(el('h4','Floor '+(11+i/3),'floor'));
  const line=el('div',null,'chamber'),title=el('div');
  title.append(el('b','Chamber '+(i%3+1)),el('em','Lv. '+room.level+(room.guard?' · Defense':'')));line.append(title);
  room.halves.forEach((half,j)=>{
   const col=el('div',null,'lineup'),list=el('ul');
   col.append(el('small',j?'Second half':'First half'),list);
   for(const enemy of half)list.append(abyssEnemy(enemy));
   line.append(col);
  });
  $('rooms').append(line);
 }
 $('prev').disabled=$('forward').disabled=visible().length<2;
}
function step(n){const set=visible();show(set[(set.indexOf(current)+n+set.length)%set.length])}
$('filter').onchange=()=>{filter=$('filter').value;show(visible()[0])};
$('prev').onclick=()=>step(-1);$('forward').onclick=()=>step(1);
function jump(){filter=$('filter').value='';tab('abyss');show(live)}
$('mine').onclick=jump;
function tick(){
 if(!live)return;
 const seconds=Math.max(0,Math.ceil((until-Date.now())/1000));
 const clock=[Math.floor(seconds/3600),Math.floor(seconds/60)%60,seconds%60].map(n=>String(n).padStart(2,'0')).join(':');
 const upcoming=rows[(rows.indexOf(live)+1)%rows.length];
 $('now').textContent='Version '+live.version+' · '+official(live);
 $('next').textContent=(seconds?clock+' left':'Waiting for the next round')+'  ·  Next up  '+upcoming.version+' · '+official(upcoming);
}
function clear(){
 key='';live=null;$('mine').hidden=true;$('sync').textContent='Track my rotation';
 $('scope').textContent='Spiral Abyss';$('now').textContent='28 rotations · Versions 5.0 – 7.3';
 $('next').textContent='Start on Floor 11. Advance at full stars or after 24 hours.';
 try{sessionStorage.removeItem('astaClock')}catch{}
 show(current);
}
$('sync').onclick=()=>{
 if(key){clear();$('notice').textContent='';return}
 $('pair').hidden=!$('pair').hidden;
 if(!$('pair').hidden)$('key').focus();
};
function error(msg){$('pair').hidden=false;$('notice').textContent=msg}
async function read(code,move=false){
 if(!rows.length||pending||!code)return;
 pending=true;
 try{
  const res=await fetch('/highlights/rotation',{headers:{'X-Asta-Rotation':code},cache:'no-store',credentials:'omit',redirect:'error'});
  if(res.status===401){clear();error('That code is invalid or expired. Use /abyss in game for a fresh code.');return}
  if(!res.ok)throw Error();
  const data=await res.json(),r=rows.find(r=>r.id===data.scheduleId);
  if(!r||!Number.isFinite(data.endsAt)||!Number.isFinite(data.now))throw Error();
  const follow=move||!live||current===live,changed=r!==live;
  key=code;live=r;until=Date.now()+data.endsAt-data.now;
  try{sessionStorage.setItem('astaClock',code)}catch{}
  $('scope').textContent='My rotation · Schedule '+r.id;
  $('mine').hidden=false;$('sync').textContent='Disconnect';$('key').value='';
  $('pair').hidden=true;$('notice').textContent='';tick();
  if(move)jump();else if(changed){if(follow)filter=$('filter').value='';show(follow?r:current)}
 }catch{if(live)$('scope').textContent='Last known rotation · Reconnecting';else error('Could not reach the game server. Please try again.')}
 finally{pending=false}
}
$('link').onsubmit=e=>{
 e.preventDefault();const code=$('key').value.toUpperCase().replace(/[ -]/g,'');
 if(!/^[A-Z2-9]{10}$/.test(code)){error('Enter the 10 characters from /abyss.');return}
 read(code,true);
};
async function load(){
 try{
  const res=await fetch('/highlights/rotations.json');if(!res.ok)throw Error();
  rows=await res.json();
  for(const version of new Set(rows.map(r=>r.version)))$('filter').add(new Option('Version '+version,version));
  show(rows[0]);
  try{const code=sessionStorage.getItem('astaClock');if(code)read(code)}catch{}
 }catch{$('season').textContent='Schedule unavailable. Reload to try again.'}
}
setInterval(tick,1000);
setInterval(()=>{if(!document.hidden&&key)read(key)},15000);
document.addEventListener('visibilitychange',()=>{if(!document.hidden&&key)read(key)});
// AvatarData.getBonusScaling and getCharacterBonusMultiplier, grouped by display name.
const roster = {
 ATK: ["Aloy","Alyosha","Amber","Anastasya","Arlecchino","Beidou","Bennett","Charlotte","Chasca","Chongyun","Clorinde","Collei","Danica","Diluc","Durin","Emilie","Escoffier","Eula","Faruzan","Fischl","Flins","Freminet","Gaming","Ganyu","Iansan","Ineffa","Jahoda","Jean","Kaeya","Kamisato Ayaka","Kamisato Ayato","Keqing","Kinich","Klee","Kujou Sara","Lan Yan","Lisa","Lohen","Lynette","Lyney","Mavuika","Mona","Navia","Nicole","Ningguang","Ororon","Prune","Qiqi","Raiden Shogun","Razor","Rosaria","Sandrone","Shenhe","Shikanoin Heizou","Skirk","Tartaglia","Traveler (Aether)","Traveler (Lumine)","Valeriy","Varesa","Varka","Venti","Wanderer","Wriothesley","Xiangling","Xianyun","Xiao","Xingqiu","Yanfei"],
 HP: ["Baizhu","Barbara","Candace","Chevreuse","Dahlia","Dehya","Diona","Dori","Furina","Hu Tao","Kirara","Kuki Shinobu","Layla","Mika","Mualani","Neuvillette","Nilou","Sangonomiya Kokomi","Sigewinne","Thoma","Vodyanitsa","Yaoyao","Yelan","Zhongli"],
 DEF: ["Albedo","Arataki Itto","Chiori","Gorou","Kachina","Linnea","Noelle","Xilonen","Xinyan","Yun Jin","Zibai"],
 EM: ["Aino","Alhaitham","Citlali","Cyno","Ifa","Illuga","Kaedehara Kazuha","Kaveh","Mitya","Nahida","Sayu","Sethos","Sucrose","Tighnari","Yae Miko","Yumemizuki Mizuki"],
 Yoimiya: ["Yoimiya"],
 NONE: ["Columbina","Lauma","Nefer","Odette","Vesna"],
};
const halfBonus = new Set(["Ineffa","Flins","Aino","Jahoda","Zibai","Illuga","Linnea","Sandrone","Mitya","Valeriy","Vodyanitsa","Danica","Alyosha","Anastasya"]);
const characters = Object.entries(roster).flatMap(([type,names])=>names.map(name=>({name,type})))
 .sort((a,b)=>a.name.localeCompare(b.name));
let selected=characters[0];
function choose(list,choice){
 for(const option of list.children)option.setAttribute('aria-pressed',option===choice);
}
// 7.3 ProudSkill groups 4931, 4932 and 4939. Each row contains the bonus
// in percentage points per rank and the unmodified percentages at levels 1–15.
const yoimiyaTalents=[
 ['Normal hit 2',25,[68.376,73.038,77.7,83.916,88.578,94.017,101.01,108.003,114.996,121.989,128.982,135.975,142.968,149.961,156.954]],
 ['Normal hit 3',25,[88.889,94.949,101.01,109.091,115.151,122.222,131.313,140.404,149.495,158.586,167.677,176.768,185.858,194.949,204.04]],
 ['Normal hit 5',25,[105.864,113.082,120.3,129.924,137.142,145.563,156.39,167.217,178.044,188.871,199.698,210.525,221.352,232.179,243.006]],
 ['Blazing Arrow',50,[137.909,140.179,142.449,145.4,147.67,149.94,152.891,155.842,158.793,161.744,164.695,167.646,170.597,173.548,176.499]],
 ['Burst hit',75,[127.2,136.74,146.28,159,168.54,178.08,190.8,203.52,216.24,228.96,241.68,254.4,270.3,286.2,302.1]],
 ['Aurous Blaze',75,[122,131.15,140.3,152.5,161.65,170.8,183,195.2,207.4,219.6,231.8,244,259.25,274.5,289.75]]
];
function drawTalents(){
 const level=Number($('talent-level').value);
 const body=$('multipliers');
 body.textContent='';
 for(const [name,bonus,values] of yoimiyaTalents){
  const base=values[level-1], row=body.insertRow();
  const label=el('th',name);
  label.scope='row';
  row.append(label);
  row.insertCell().textContent=base+'%';
  row.insertCell().textContent=Number((base+bonus*level).toFixed(3))+'%';
 }
}
function characterSection(active){
 const choices=$('character-sections');
 choose(choices,active);
 for(const option of choices.children)$(option.getAttribute('aria-controls')).hidden=option!==active;
 $('rank').parentElement.hidden=selected.type==='NONE'||$('bonuses').hidden;
 $('talent-level').parentElement.hidden=$('talents').hidden;
 if(!$('talents').hidden)drawTalents();
}
for(const choice of $('character-sections').children)choice.onclick=()=>characterSection(choice);
for(let i=1;i<=15;i++)$('talent-level').add(new Option(i,i));
$('talent-level').value=10;
$('talent-level').onchange=drawTalents;
function drawStats(){
 const {name,type}=selected;
 const special=type==='Yoimiya', half=halfBonus.has(name);
 const rank=Number($('rank').value), factor=half?0.5:1;
 $('character').textContent=name;
 $('portrait').dataset.name=name;
 const choices=$('character-sections');
 if(!special || choices.hidden)characterSection(choices.firstElementChild);
 choices.hidden=!special;
 $('scale').textContent=special?'Custom bonuses':type==='NONE'?'Shared stats only':type+' · '+(half?'Half':'Full')+' bonus';
 const out=$('bonuses');
 out.textContent='';
 function section(title,values){
  const grid=el('dl',null,'stat-grid');
  for(const [label,value] of Object.entries(values)){
   const cell=el('div');
   cell.append(el('dt',label),el('dd',value));grid.append(cell);
  }
  out.append(el('h4',title),grid);
 }
 section('Starting stats',{'CRIT Rate':'25%','Elemental Mastery':special?200:125,'Energy Recharge':'220%',
  ...(special?{'CRIT DMG':'100%','Lv. 1 base ATK':'43.99'}:{})});
 if(type==='NONE'){
  out.append(el('p','Only the shared starting stats change. Native ascension bonuses still apply.','help'));
  return;
 }
 const fmt=n=>'+'+(n*factor).toLocaleString('en-US');
 if(!special){
  const base={'Base ATK':fmt(type==='ATK'?300:100),'CRIT Rate':fmt(20)+'%','CRIT DMG':fmt(80)+'%',
   'Elemental Mastery':fmt(type==='EM'?300:50)};
  if(type==='DEF')base['Base DEF']=fmt(500);
  if(type==='HP')base['Base HP']=fmt(25000);
  section('Extra starting bonuses',base);
 }
 const gains={'Flat ATK':type==='ATK'||special?100:25,'CRIT DMG':special?40:25,
  'Elemental Mastery':special?75:type==='EM'?100:25};
 if(type==='DEF')gains['Flat DEF']=150;
 if(type==='HP')gains['Flat HP']=5000;
 if(special)Object.assign(gains,{'CRIT Rate':5,'Pyro DMG':30});
 for(const key of Object.keys(gains))gains[key]=fmt(gains[key]*rank)+(/CRIT|Pyro/.test(key)?'%':'');
 section('Added through ascension '+rank,gains);
 out.append(el('p','Add these bonuses to the starting stats. Native ascension stats and equipment apply separately.','help'));
}
function searchRoster(){
 const term=$('lookup').value.trim().toLowerCase();
 const matches=characters.filter(c=>c.name.toLowerCase().includes(term));
 const list=$('roster');
 list.textContent='';
 if(!matches.length){
  list.append(el('p','No matches. Try a shorter name.','help'));
  $('bonuses').parentElement.hidden=true;
  return;
 }
 $('bonuses').parentElement.hidden=false;
 if(!matches.includes(selected))selected=matches[0];
 for(const c of matches){
  const option=button(c.name,()=>{selected=c;choose(list,option);drawStats()});
  const face=el('i',null,'portrait');
  face.dataset.name=c.name;
  face.setAttribute('aria-hidden','true');
  option.prepend(face);
  option.setAttribute('aria-pressed',c===selected);
  list.append(option);
 }
 const active=list.querySelector('[aria-pressed=true]');
 list.scrollTop=active.offsetTop-list.firstElementChild.offsetTop;
 drawStats();
}
for(let i=0;i<=6;i++)$('rank').add(new Option(i,i));
$('rank').value=6;
$('rank').onchange=drawStats;
$('lookup').oninput=searchRoster;
searchRoster();

const loot={
 primo:['Primogems'],fate:['Acquaint Fates','wish'],dust:['Dust of Enlightenment'],elixir:['Sanctifying Elixir'],crown:['Crown of Insight'],
 mora:['Mora'],ore:['Mystic Enhancement Ore'],wit:['Hero’s Wit','manual'],experience:['Adventurer’s Experience','manual'],
 advice:['Wanderer’s Advice','manual'],adventure:['Adventure EXP','xp'],friendship:['Companionship EXP','xp']
};
function claim(title,items){
 const row=el('div',null,'loot');
 for(const [key,amount] of Object.entries(items)){
  if(!amount)continue;
  const [label,icon=key]=loot[key],item=el('div',null,key),caption=el('div');
  const art=el('span');
  art.innerHTML='<svg aria-hidden="true"><use href="#'+icon+'"/></svg>';
  caption.append(el('b',amount.toLocaleString('en-US')),el('span',label));
  item.append(art,caption);row.append(item);
 }
 $('payout').append(el('h4',title),row);
}
function note(copy){$('payout').append(el('p',copy,'help'))}
const regions=['Mondstadt','Liyue','Inazuma','Sumeru','Fontaine','Natlan','Nod-Krai','Snezhnaya'];
const oculusCosts=[
 [1,2,4,6,7,8,10,12,15],[2,4,8,12,14,16,20,24,30],
 [10,12,15,18,20,22,25,28,30],[20,22,25,28,30,32,35,38,40]
];
function rewardTable(head,rows,target=$('payout')){
 const wrap=el('div',null,'reward-table'),table=el('table'),tr=table.createTHead().insertRow();
 for(const label of head){const th=el('th',label);th.scope='col';tr.append(th)}
 if(head.length>3)wrap.classList.add("compact");
 const body=table.createTBody();
 for(const row of rows){
  const cells=body.insertRow();
  row.forEach((x,i)=>{
   const cell=cells.insertCell();
   cell.dataset.label=head[i];
   cell.textContent=typeof x==='number'?x.toLocaleString('en-US',{maximumFractionDigits:3}):x;
  });
 }
 wrap.append(table);target.append(wrap);
}
function statueUpgrades(){
 const i=$('statue-region').selectedIndex,costs=oculusCosts[Math.min(i,3)];
 const total=costs.reduce((sum,x)=>sum+x,0);
 claim(regions[i]+' · levels 2–10',{primo:480*costs.length+240*total});
 note('Offer '+total+' Oculi in total. Each completed level gives 480 Primogems plus 240 per required Oculus, even when you make several deposits. First activation pays separately.');
 rewardTable(['Level','Oculi','Primogems'],costs.map((n,j)=>[j+2,n,480+240*n]));
}
// The payout range is conditional on a hit. Expected totals include misses.
function blossoms(){
 const wl=Number($('world').value),tier=$('area').selectedIndex,n=Number($('rolls').value);
 const scale=[1.25,1.75,2.5,3.5][tier],chance=[50,60,75,85][tier];
 const scaled=x=>Math.floor(x*scale);
 const base=[3,5,10,13][wl]||6;
 const perClaim=(label,p,a,b)=>[label,p+'%',a===b?a:a+'–'+b,
  +(100*(1-(1-p/100)**n)).toFixed(2)+'%',+(n*p*(a+b)/200).toFixed(2)];
 const line=(label,a,b,p=chance)=>perClaim(label,p,scaled(a),scaled(b));
 const primo=perClaim('Primogems',tier===3?85:75,[25,50,51,60][tier],[25,50,65,75][tier]);
 const bookRows=[line('Crystal Chunks',8,12),line('Adventurer’s Experience',base,base+1)];
 if(wl<2)bookRows.push(line('Wanderer’s Advice',wl?10:7,wl?12:8,30+tier*5));
 if(wl>=4)bookRows.push(line('Hero’s Wit',wl-2,wl-1));
 const headers=['Reward','Per roll','Per hit','Any hit','Mean'];
 claim('Either blossom · '+n+' roll'+(n===1?'':'s'),{adventure:600*n,friendship:(wl===0?10:wl<5?15:20)*n});
 claim('Wealth · guaranteed',{mora:n*scaled(wl?5000*wl:2400)});
 rewardTable(headers,[primo]);
 $('payout').append(el('h4','Revelation · independent drops'));
 rewardTable(headers,bookRows);
 note('Any hit is the chance of at least one drop across your claim. The mean includes misses. Successful rolls stack.');
 note('Camp enemies gain +'+[15,20,40,60][tier]+' levels and have '+[10,12,15,15][tier]+'× HP. Each eligible kill gives '+(tier+2)+' Mora rolls. Common enemies roll materials three times and elites once.');
}
// Enemy rewards use the installed InvestigationMonster and RewardPreview tables.
// Labels and icon names from the English Yatta catalog. Rates come only from server data.
const materialNames=[
 "Slime Condensate",
 "Slime Secretions",
 "Slime Concentrate",
 "Damaged Mask",
 "Stained Mask",
 "Ominous Mask",
 "Divining Scroll",
 "Sealed Scroll",
 "Forbidden Curse Scroll",
 "Firm Arrowhead",
 "Sharp Arrowhead",
 "Weathered Arrowhead",
 "Heavy Horn",
 "Black Bronze Horn",
 "Black Crystal Horn",
 "Gloomy Statuette",
 "Dark Statuette",
 "Deathly Statuette",
 "Dead Ley Line Branch",
 "Dead Ley Line Leaves",
 "Ley Line Sprout",
 "Chaos Device",
 "Chaos Circuit",
 "Chaos Core",
 "Mist Grass Pollen",
 "Mist Grass",
 "Mist Grass Wick",
 "Hunter's Sacrificial Knife",
 "Agent's Sacrificial Knife",
 "Inspector's Sacrificial Knife",
 "Recruit's Insignia",
 "Sergeant's Insignia",
 "Lieutenant's Insignia",
 "Treasure Hoarder Insignia",
 "Silver Raven Insignia",
 "Golden Raven Insignia",
 "Whopperflower Nectar",
 "Shimmering Nectar",
 "Energy Nectar",
 "Fragile Bone Shard",
 "Sturdy Bone Shard",
 "Fossilized Bone Shard",
 "Old Handguard",
 "Kageuchi Handguard",
 "Famed Handguard",
 "Chaos Gear",
 "Chaos Axis",
 "Chaos Oculus",
 "Dismal Prism",
 "Crystal Prism",
 "Polarizing Prism",
 "Spectral Husk",
 "Spectral Heart",
 "Spectral Nucleus",
 "Concealed Claw",
 "Concealed Unguis",
 "Concealed Talon",
 "Fungal Spores",
 "Luminescent Pollen",
 "Crystalline Cyst Dust",
 "Inactivated Fungal Nucleus",
 "Dormant Fungal Nucleus",
 "Robust Fungal Nucleus",
 "Faded Red Satin",
 "Trimmed Red Silk",
 "Rich Red Brocade",
 "Chaos Storage",
 "Chaos Module",
 "Chaos Bolt",
 "Damaged Prism",
 "Turbid Prism",
 "Radiant Prism",
 "Desiccated Shell",
 "Sturdy Shell",
 "Marked Shell",
 "A Flower Yet to Bloom",
 "Treasured Flower",
 "Wanderer's Blooming Flower",
 "Transoceanic Pearl",
 "Transoceanic Chunk",
 "Xenochromatic Crystal",
 "Meshing Gear",
 "Mechanical Spur Gear",
 "Artificed Dynamic Gear",
 "Drop of Tainted Water",
 "Scoop of Tainted Water",
 "Newborn Tainted Hydro Phantasm",
 "Rift Core",
 "Foreign Synapse",
 "Alien Life Core",
 "Old Operative's Pocket Watch",
 "Operative's Standard Pocket Watch",
 "Operative's Constancy",
 "Feathery Fin",
 "Lunar Fin",
 "Chasmlight Fin",
 "Ruined Hilt",
 "Splintered Hilt",
 "Still-Smoldering Hilt",
 "Juvenile Fang",
 "Seasoned Fang",
 "Tyrant's Fang",
 "Sentry's Wooden Whistle",
 "Warrior's Metal Whistle",
 "Saurian-Crowned Warrior's Golden Whistle",
 "Shard of a Shattered Will",
 "Locus of a Clear Will",
 "Sigil of a Striding Will",
 "Ignited Stone",
 "Ignited Seed of Life",
 "Ignited Seeing Eye",
 "Axis of the Secret Source",
 "Sheath of the Secret Source",
 "Heart of the Secret Source",
 "Refractive Bud",
 "Bewildering Broadleaf",
 "Illusory Leafcoil",
 "Cold-Cracked Shellshard",
 "Warm Back-Shell",
 "Blazing Prismshell",
 "Broken Drive Shaft",
 "Reinforced Drive Shaft",
 "Precision Drive Shaft",
 "Tattered Warrant",
 "Immaculate Warrant",
 "Frost-Etched Warrant",
 "Frostnight's Glimmer",
 "Frostnight's Glow",
 "Frostnight's Glory",
 "Lightless Bone",
 "Glowing Remains",
 "Radiant Exoskeleton",
 "Mistshroud Manifestation",
 "Mistshroud Plate",
 "Mistshroud Helmet",
 "Fractured Eye of the Deep Shadow",
 "Aberrant Core of the Deep Shadow",
 "Hooked Beak of the Deep Shadow",
 "Faded Flaming Hilt",
 "Fractured Flaming Hilt",
 "Jeweled Flaming Hilt",
 "Fractured Lunar Iron",
 "Depleted Lunar Iron",
 "Unblemished Lunar Iron",
 "Ethereal Glimmershard",
 "Ethereal Crystal",
 "Ethereal Crystalscale Stone",
 "Chimeric Core",
 "Symbiotic Chimeric Nucleus",
 "Prime Chimeric Nexus",
 "Accreted Fragment",
 "Accreted Mass",
 "Accreted Growth",
 "Hollow Root of Life",
 "Sprout Node of Life",
 "Coiled Core of Life",
 "Snowborn Heartshard",
 "Snowborn Mirrorheart",
 "Snowborn Heart of Ignorance",
];
// [Investigation ID, enemy family, [[material ID, expected count], …]]
const enemyGroups={
 Common:[
  [100,"Aberrant Chimeric Monsters",[[112149,1.26],[112150,0.336],[112151,0.084]]],
  [54,"Clockwork Meka",[[112083,1.26],[112084,0.336],[112085,0.084]]],
  [99,"Fae of Crystalline Flesh",[[112146,1.26],[112147,0.336],[112148,0.084]]],
  [84,"Fatui Oprichnik",[[112125,1.26],[112126,0.336],[112127,0.084]]],
  [5,"Fatui Skirmisher",[[112032,4.2],[112033,1.12],[112034,0.28]]],
  [55,"Fontemer Aberrant",[[112080,0.84],[112081,0.224],[112082,0.056]]],
  [45,"Fungus",[[112059,0.21],[112060,0.056],[112061,0.014],[112062,1.05],[112063,0.28],[112064,0.07]]],
  [18,"Hilichurl",[[112005,0.42],[112006,0.112],[112007,0.028]]],
  [17,"Hilichurl Shooter",[[112005,0.168],[112006,0.045],[112007,0.011],[112011,0.84],[112012,0.224],[112013,0.056]]],
  [85,"Landcruiser",[[112122,1.68],[112123,0.448],[112124,0.112]]],
  [70,"Natlan's Saurians",[[112101,0.924],[112102,0.246],[112103,0.062]]],
  [29,"Nobushi",[[112044,1.68],[112045,0.448],[112046,0.112]]],
  [19,"Samachurl",[[112005,0.168],[112006,0.045],[112007,0.011],[112008,2.52],[112009,0.672],[112010,0.168]]],
  [71,"Sauroform Tribal Warriors",[[112104,1.26],[112105,0.336],[112106,0.084]]],
  [20,"Slime",[[112002,0.672],[112003,0.179],[112004,0.045]]],
  [34,"Specter",[[112053,2.1],[112054,0.56],[112055,0.14]]],
  [44,"The Eremites",[[112065,1.05],[112066,0.28],[112067,0.07]]],
  [21,"Treasure Hoarder",[[112035,1.26],[112036,0.336],[112037,0.084]]],
  [12,"Whopperflower",[[112038,4.2],[112039,1.12],[112040,0.28]]],
 ],
 Elite:[
  [2,"Abyss Mage",[[112020,2.626],[112021,0.7],[112022,0.175]]],
  [73,"Avatars of Lava",[[112110,5.252],[112111,1.4],[112112,0.35]]],
  [38,"Bathysmal Vishap",[[112041,5.252],[112042,1.4],[112043,0.35]]],
  [57,"Breacher Primus",[[112089,6.565],[112090,1.75],[112091,0.438]]],
  [51,"Consecrated Beast",[[112074,6.565],[112075,1.75],[112076,0.438]]],
  [95,"Domain Keeper",[[112140,3.939],[112141,1.05],[112142,0.262]]],
  [10,"Fatui Agent",[[112029,5.252],[112030,1.4],[112031,0.35],[112032,0.525],[112033,0.14],[112034,0.035]]],
  [1,"Fatui Cicin Mage",[[112026,5.252],[112027,1.4],[112028,0.35],[112032,0.525],[112033,0.14],[112034,0.035]]],
  [60,"Fatui Operative",[[112092,5.252],[112093,1.4],[112094,0.35]]],
  [30,"Fatui: Snezhnayan Maiden",[[112050,5.252],[112051,1.4],[112052,0.35]]],
  [91,"Fisher of Hidden Depths",[[112137,2.626],[112138,0.7],[112139,0.175]]],
  [82,"Frostnight Scion",[[112128,6.565],[112129,1.75],[112130,0.438]]],
  [80,"Furnace Shell Mountain Weasel",[[112119,6.565],[112120,1.75],[112121,0.438]]],
  [24,"Geovishap",[[112041,5.252],[112042,1.4],[112043,0.35]]],
  [16,"Geovishap Hatchling",[[112041,5.252],[112042,1.4],[112043,0.35]]],
  [22,"Hilichurl Chieftain",[[112005,0.525],[112006,0.14],[112007,0.035],[112014,5.252],[112015,1.4],[112016,0.35]]],
  [52,"Hilichurl Rogue",[[112077,5.252],[112078,1.4],[112079,0.35]]],
  [105,"Icebound Reflection",[[112158,5.252],[112159,1.4],[112160,0.35]]],
  [4,"Mitachurl",[[112005,0.525],[112006,0.14],[112007,0.035],[112014,1.576],[112015,0.42],[112016,0.105]]],
  [67,"Praetorian Golem",[[112098,5.252],[112099,1.4],[112100,0.35]]],
  [96,"Precursor's Secret Source Matrix of Overseer Network",[[112143,3.939],[112144,1.05],[112145,0.262]]],
  [48,"Primal Construct",[[112071,2.626],[112072,0.7],[112073,0.175]]],
  [86,"Radiant Beast",[[112131,6.565],[112132,1.75],[112133,0.438]]],
  [43,"Ruin Drake",[[112068,3.939],[112069,1.05],[112070,0.262]]],
  [3,"Ruin Guard",[[112023,3.939],[112024,1.05],[112025,0.262]]],
  [11,"Ruin Hunter",[[112023,3.939],[112024,1.05],[112025,0.262]]],
  [31,"Ruin Sentinels",[[112047,2.626],[112048,0.7],[112049,0.175]]],
  [74,"Secret Source Automaton: Hunter-Seeker",[[112113,4.595],[112114,1.225],[112115,0.306]]],
  [56,"Tainted Hydro Phantasm",[[112086,5.252],[112087,1.4],[112088,0.35]]],
  [75,"Tenebrous Mimiflora",[[112116,3.939],[112117,1.05],[112118,0.262]]],
  [40,"The Black Serpents",[[112017,6.565],[112018,1.75],[112019,0.438]]],
  [101,"Volkodlak Brute",[[112146,0.525],[112147,0.14],[112148,0.035],[112152,1.97],[112153,0.525],[112154,0.131]]],
  [83,"Wasteland Wild Hunt",[[112134,2.626],[112135,0.7],[112136,0.175]]],
  [72,"Wayob Manifestations",[[112107,6.565],[112108,1.75],[112109,0.438]]],
  [102,"Wildwood Leshy",[[112146,0.525],[112147,0.14],[112148,0.035],[112155,5.252],[112156,1.4],[112157,0.35]]],
  [35,"Wolves of the Rift",[[112056,5.252],[112057,1.4],[112058,0.35]]],
  [65,"Xuanwen Beast",[[112095,3.939],[112096,1.05],[112097,0.262]]],
 ],
};
const moraBands=[['1–19','14–21'],['20–39','20–31'],['40–59','26–39'],['60–79','30–45'],['80+','32–49']];
const enemies=Object.entries(enemyGroups).flatMap(([type,entries])=>
 entries.map(([id,name,drops])=>({id,name,drops,type}))).sort((a,b)=>a.name.localeCompare(b.name));
let selectedEnemy=enemies.find(enemy=>enemy.id===18);
function enemyPortrait(id){
 const icon=el('i',null,'portrait enemy-face');
 icon.dataset.enemy=String(id);
 icon.setAttribute('aria-hidden','true');
 return icon;
}
moraBands.forEach(([label],index)=>$('enemy-level').add(new Option(label,index)));
$('enemy-level').value=4;
function enemyDrops(){
 const list=$('enemy'),term=$('enemy-search').value.trim().toLowerCase(),type=$('enemy-type').value;
 const matches=enemies.filter(enemy=>(!type||enemy.type===type)&&enemy.name.toLowerCase().includes(term));
 list.textContent='';
 if(!matches.length){
  $('enemy-loot').textContent='';
  list.append(el('p','No matches. Try a shorter name or choose All types.','help'));
  return;
 }
 if(!matches.includes(selectedEnemy))selectedEnemy=matches[0];
 for(const enemy of matches){
  const option=button(enemy.name,()=>{
   selectedEnemy=enemy;
   choose(list,option);
   drawEnemyLoot();
  });
  option.prepend(enemyPortrait(enemy.id));
  option.setAttribute('aria-pressed',enemy===selectedEnemy);
  list.append(option);
 }
 const active=list.querySelector('[aria-pressed=true]');
 list.scrollTop=active.offsetTop-list.firstElementChild.offsetTop;
 drawEnemyLoot();
}
function drawEnemyLoot(){
 const {id,name,type,drops}=selectedEnemy;
 const out=$('enemy-loot');
 out.textContent='';
 const summary=el('div',null,'enemy-summary');
 const profile=el('div',null,'profile'),label=el('div');
 label.append(el('small',type),el('strong',name));
 profile.append(enemyPortrait(id),label);
 const coin=el('span');
 coin.innerHTML='<svg aria-hidden="true"><use href="#mora"/></svg>';
 coin.append(el('b',moraBands[$('enemy-level').value][1]+' Mora'));
 summary.append(profile,coin);
 out.append(summary);
 const list=el('ul',null,'materials');
 for(const [id,expected] of drops){
  // InvestigationMonsterDropHelper rolls the fractional part for one extra item.
  const guaranteed=Math.floor(expected), chance=Math.round((expected-guaranteed)*1000)/10;
  const row=el('li'),icon=el('i',null,'drop-icon'),text=el('div');
  icon.setAttribute('aria-hidden','true');
  const tile=id-112002;
  icon.style.backgroundPosition=(tile%16)*100/15+'% '+Math.floor(tile/16)*100/9+'%';
  text.append(el('b',materialNames[tile]));
  const odds=guaranteed ? guaranteed+' guaranteed'+(chance?' · '+chance+'% for one more':'') : chance+'% chance of 1';
  text.append(el('span',odds));
  row.append(icon,text);
  list.append(row);
 }
 out.append(list);
}
$('enemy-search').oninput=$('enemy-type').onchange=enemyDrops;
$('enemy-level').onchange=()=>{if($('enemy').querySelector('button'))drawEnemyLoot()};
function questRewards(){
 const payout=$('payout'),types={AQ:'Archon',LQ:'Story',WQ:'World',EQ:'Event'};
 const quests=questData(),size=8;
 note('Archon and Story Quests give 6.55242× Adventure EXP. World and Event Quests give 15×. Daily commissions and other EXP sources are unchanged.');
 const rules=el('details',null,'quest-rules');
 rules.append(el('summary','How to reach AR60 and earn Intertwined Fates'));
 for(const [,heading,,items] of questNotes){
  rules.append(el('h4',heading));
  for(const [lead,copy] of items.slice(heading==='Quest Adventure EXP'?1:0)){
   const p=el('p');p.append(el('strong',lead),' '+copy);rules.append(p);
  }
 }
 payout.append(rules);
 note('The quest menu may still show base EXP and omit bonus Fates. Check the amounts below for each completion. Quests without an English title are listed by ID.');
 const controls=el('div',null,'quest-search'),search=el('input'),kind=el('select');
 search.type='search';search.placeholder='Quest, character, region or ID';
 search.setAttribute('aria-label','Search by quest, character, region or ID');
 kind.setAttribute('aria-label','Filter quest rewards');
 for(const [value,label] of Object.entries({all:'All quests',fates:'With Fates',finale:'Regional finales',...types}))kind.add(new Option(label,value));
 controls.append(search,kind);
 const results=el('div',null,'quest-results'),pager=el('div',null,'quest-pages'),count=el('span');
 let start=0;
 const prev=button('Previous',()=>turn(-1),'plain'),next=button('Next',()=>turn(1),'plain');
 pager.append(prev,count,next);payout.append(controls,pager,results);
 function turn(step){start+=step*size;render()}
 const normalize=s=>s.toLowerCase().replace(/[-’'\s]/g,'');
 function render(){
  const query=normalize(search.value),filter=kind.value;
  const matches=quests.filter(([id,type,base,exp,fates,title,context])=>{
   if(filter!=='all'&&filter!==type&&!(filter==='fates'&&fates)&&!(filter==='finale'&&fates===50))return false;
   if(/^#?\d+$/.test(query))return id===Number(query.replace('#',''));
   return normalize([title,context,types[type]].join(' ')).includes(query);
  });
  const rows=matches.slice(start,start+size);
  results.replaceChildren();pager.hidden=!rows.length;
  if(!rows.length){results.append(el('p','No matching quests. Try another name, ID or filter.','help'));return}
  count.textContent=(start+1)+'–'+(start+rows.length)+' of '+matches.length.toLocaleString('en-US');
  prev.disabled=start===0;next.disabled=start+size>=matches.length;
  rewardTable(['Quest','Base EXP','Adventure EXP','Intertwined Fates'],rows.map(([id,,base,exp,fates,title])=>[
   title||'Quest #'+id,base,exp,fates||'—'
  ]),results);
  results.querySelectorAll('tbody tr').forEach((tr,i)=>{
   const [id,type,,,fates,title,context]=rows[i];
   const detail=[types[type],context,fates===50?'Finale':'',title?'#'+id:''].filter(Boolean);
   tr.cells[0].append(el('small',detail.join(' · ')));
  });
 }
 search.oninput=kind.onchange=()=>{start=0;render()};render();
}
function battlePassRewards(){
 const heading=text=>$('payout').append(el('h4',text));
 heading('Repeatable quests');
 note('Claim the BP EXP to repeat a quest right away. Each level takes 1,000 BP EXP.');
 rewardTable(['Quest','BP EXP'],[
  ['Defeat 10 bosses',450],['Clear 10 Domains',450],['Complete 15 Ley Line challenges',450],
  ['Complete 3 Trounce Domain or Dominator of Wolves challenges',1350],
  ['Earn 12 Spiral Abyss stars',2250],['Finish Act 8 of Imaginarium Theater and finalize the performance',2250]
 ]);
 heading('Rewards');
 note('Across both rows, you can earn 5 Acquaint Fates, 4 Intertwined Fates, 680 Primogems and 10 Fragile Resin by level 50. You also get materials based on your reward choices.');
 heading('Gnostic Hymn');
 note('Everyone gets Gnostic Hymn for free every pass. Claim both rows through level 50 to start a new pass early.');
 heading('Buying levels');
 note('Each level costs 2,000 Primogems, even if the game shows 150. Buying 3 levels costs 6,000 Primogems.');
}
const sources=[
 ['Daily commissions','gem',()=>{
  claim('Complete day · including Katheryne',{primo:3000});
  claim('Each of four commissions',{primo:500});
  claim('Katheryne · after all four',{primo:1000});
 }],
 ['Battle Pass','book',battlePassRewards],
 ['Quest rewards','book',questRewards],
 ['Ley Lines','bloom',blossoms],
 ['Statue upgrades','book',statueUpgrades],
 ['Gift Shop','wish',()=>{
  note('Prices are in Acquaint Fates. Each purchase gives 5 Intertwined Fates or 1 of the other items.');
  const offers=[['Intertwined Fate ×5',15],['Dream Solvent',5],['Dust of Enlightenment',10],['Sanctifying Elixir',15],['Crown of Insight',25],['Masterless Stella Fortuna',100]];
  const controls=el('div',null,'gift-quantity'),slider=el('input'),amount=el('input');
  slider.type='range';amount.type='number';amount.id='gift-count';
  const label=el('label','Purchases');label.htmlFor=amount.id;
  slider.setAttribute('aria-label','Number of purchases');
  for(const input of [slider,amount]){input.min=1;input.max=9999;input.step=1;input.value=1}
  controls.append(label,slider,amount);$('payout').append(controls);
  rewardTable(['Item','Price','Total'],offers.map(([name,price])=>[name,price,price]));
  const rows=$('payout').querySelectorAll('tbody tr');
  function calculate(n){
   slider.max=Math.max(100,n);slider.value=n;amount.value=n;
   rows.forEach((row,i)=>row.cells[2].textContent=(n*offers[i][1]).toLocaleString('en-US'));
  }
  slider.oninput=()=>calculate(+slider.value);
  amount.oninput=()=>{if(amount.value&&amount.validity.valid)calculate(+amount.value)};
  amount.onchange=()=>calculate(Math.max(1,Math.min(9999,Math.floor(+amount.value))));
  calculate(1);
  note('Earn Acquaint Fates from perfect Abyss rounds, Local Legends, Adventure Rank, the free Battle Pass and selected offerings. Fragile Resin costs 25 Masterless Starglitter in Starglitter Exchange.');
 }],
 ['First activations','book',()=>{
  claim('Regular waypoints',{primo:4000,adventure:50});
  claim('Statues & eligible domain entrances',{primo:8000,adventure:50});
  note('Once per location. The tutorial waypoint grants 10 Adventure EXP only. Special event waypoints can have separate rewards.');
 }],
 ['Spiral Abyss','swirl',()=>{
  claim('Perfect round · Floors 11 and 12',{primo:2000,fate:'4–6'});
  claim('3 and 6 stars · each tier per floor',{primo:250});
  claim('9 stars · per floor',{primo:500});
  note('Earn 9 stars on each floor and settle all chambers. The reset awards 4, 5 or 6 Acquaint Fates with equal odds. Floors 9 and 10 give no loot.');
 }],
 ['Enemy bonus drops','satchel',enemyDrops],
 ['Bosses & Legends','sword',()=>{
  $('payout').append(el('h4','World boss materials · 25% per claim'));
  rewardTable(['World Level','On success'],[['0–2','1'],['3–5','1–2'],['6–7','2'],['8–9','2–3']]);
  note('Eligible Trounce claims at advertised level 70 or higher have a 75% chance of 1–2 talent materials. The first three weekly claims cost 30 Resin each, then 60.');
  note('Both boss types roll a separate 30% gem check. Gem stacks are halved with random rounding, so you can still receive zero. Dream Solvent is available in the Gift Shop.');
  $('payout').append(el('h4','Local Legends · one roll per eligible defeat'));
  rewardTable(['Acquaint Fates','Chance'],[[0,'79%'],[1,'15%'],[2,'5%'],[3,'1%']]);
 }],
 ['Artifact domains','feather',()=>{
  $('payout').append(el('h4','Advertised level 90 · five-star artifacts'));
  rewardTable(['Pieces per roll','Chance'],[[6,'10%'],[7,'20%'],[8,'30%'],[9,'25%'],[10,'15%']]);
  note('20 Original Resin gives one roll. 40 gives two. Fragile Resin, Condensed Resin and Primogem payments each give three. Three rolls average 24.45 five-star pieces.');
  note('Strongboxes trade three artifacts for one. Neither source drops Dust of Enlightenment or Sanctifying Elixir.');
 }],
 ['Treasure chests','star',()=>{
  claim('All ordinary chests',{adventure:30});
  claim('Common',{primo:100});
  claim('Exquisite',{primo:200});
  claim('Precious',{primo:400});
  claim('Luxurious',{primo:1000,dust:2,elixir:2});
 }],
 ['Rank & crafting','book',()=>{
  claim('Adventure Rank 2–60 · all claims combined',{primo:3300,mora:4710000,fate:19,wit:1215,ore:1713});
  note('Rewards also include 237 Fragile Resin. Unclaimed ranks pay triple the original quantities except Acquaint Fates. Check inventory for the final amounts.');
  note('Enemy drops, talent books and weapon ascension materials upgrade at 3 to 1. Mora fees follow game data. Weapon refinement fees vary by weapon and rank.');
  note('Standard Mystic Enhancement Ore orders allow up to 100 crafts. Each craft costs 4 matching inputs, 50 Mora and 5 seconds. The output is 2, 3, 4 or 5 ores at 20%, 40%, 30% and 10% respectively.');
 }]
];
for(let i=0;i<=9;i++)$('world').add(new Option(i,i));
$('world').value=9;
function rewardHash(){
 if($('source').textContent==='Battle Pass')return '#battle-pass';
 if(!$('enemy-drops').hidden)return '#enemy-drops';
 return $('payout').querySelector('.quest-search')?'#quests':'#rewards';
}
function showSource(index){
 const [title,,render]=sources[index];
 choose($('sources'),$('sources').children[index]);
 $('source').textContent=title;
 $('level').hidden=$('ley-settings').hidden=render!==blossoms;
 $('statue-settings').hidden=render!==statueUpgrades;
 $('enemy-drops').hidden=render!==enemyDrops;
 $('payout').hidden=render===enemyDrops;
 $('payout').textContent='';
 render();
 if(!$('rewards').hidden)history.replaceState(null,'',rewardHash());
}
sources.forEach(([title,icon],index)=>{
 const option=button(title,()=>showSource(index));
 const art=el('span');
 art.innerHTML='<svg aria-hidden="true"><use href="#'+icon+'"/></svg>';
 option.prepend(art);
 $('sources').append(option);
});
for(const name of regions)$('statue-region').add(new Option(name,name));
$('statue-region').onchange=()=>{$('payout').textContent='';statueUpgrades()};
$('area').onchange=$('rolls').onchange=$('world').onchange=()=>{$('payout').textContent='';blossoms()};
showSource(0);
function openEnemies(){
 tab('rewards');
 showSource(sources.findIndex(source=>source[2]===enemyDrops));
}
function openSection(){
 const hash=location.hash.slice(1);
 if(hash==='battle-pass'){showSource(sources.findIndex(source=>source[2]===battlePassRewards));tab('rewards');return}
 if(hash==='enemy-drops'){openEnemies();return}
 if(hash==='quests'){showSource(sources.findIndex(source=>source[2]===questRewards));tab('rewards');return}
 if(hash==='rewards'&&rewardHash()!=='#rewards')showSource(0);
 tab(tabs.some(n=>n.dataset.tab===hash)?hash:'notes');
}
window.addEventListener('hashchange',openSection);
openSection();
load();

// Quest rewards for 7.3 by parent quest ID, type, base EXP, paid EXP, bonus Fates, title and chapter label.
function questData(){return [
 [396,"AQ",375,2457,50,"Ending Note","Mondstadt"],
 [1025,"AQ",750,4914,50,"The Fond Farewell","Liyue"],
 [2021,"AQ",450,2949,50,"Wishes","Inazuma"],
 [3026,"AQ",850,5570,50,"A Toast to Victory","Sumeru"],
 [4025,"AQ",1000,6552,50,"Finale","Fontaine"],
 [5029,"AQ",1225,8027,50,"When All Becomes a Monument","Natlan"],
 [6038,"AQ",875,5733,50,"Your Past Is Like a Garden","Nod-Krai"],
 [7037,"AQ",0,0,50,"","Snezhnaya"],
 [311,"AQ",0,0,10,"First Stage Ended","Mondstadt"],
 [384,"AQ",325,2130,10,"Reunion With the Dragon","Mondstadt"],
 [454,"LQ",400,2621,10,"Fate's Chosen Lupical","Razor · Act I"],
 [463,"LQ",300,1966,10,"Kaeya's Gain","Kaeya · Act I"],
 [466,"LQ",300,1966,10,"Darknight Hero's Alibi","Diluc · Act I"],
 [485,"LQ",275,1802,10,"Outrider Style","Amber · Act I"],
 [490,"LQ",550,3604,10,"","Jean · Act I"],
 [602,"AQ",875,5733,10,"The Gardener","Mondstadt"],
 [1016,"AQ",575,3768,10,"Zhongli's Treat","Liyue"],
 [1018,"AQ",300,1966,10,"Dust to Dust","Liyue"],
 [1031,"AQ",875,5733,10,"At Tunnel's End, Light","The Chasm · Interlude"],
 [2002,"AQ",700,4587,10,"Follow the Wind","Inazuma"],
 [2007,"AQ",1025,6716,10,"A Flower Blooms in a Prison","Inazuma"],
 [2009,"AQ",1125,7371,10,"In the Name of the Resistance","Inazuma"],
 [3006,"AQ",575,3768,10,"Ever So Close","Sumeru"],
 [3012,"AQ",725,4751,10,"The End of the Sabzeruz Festival","Sumeru"],
 [3018,"AQ",775,5078,10,"The Four at Loggerheads","Sumeru"],
 [3021,"AQ",1000,6552,10,"Secret of the Scorching Desert","Sumeru"],
 [3032,"AQ",500,3276,10,"As Though Morning Dew","Sumeru"],
 [3036,"AQ",875,5733,10,"Ancient Shadows Re-Emerge","Nod-Krai"],
 [4002,"AQ",1325,8682,10,"When All Return to the Waters","Fontaine"],
 [4006,"AQ",1425,9337,10,"Lies Cast Shadows Under Gathered Lights","Fontaine"],
 [4018,"AQ",875,5733,10,"Lost in Deep Seas","Fontaine"],
 [4019,"AQ",775,5078,10,"A Moment's Respite","Fontaine"],
 [5002,"AQ",1000,6552,10,"Home of the Hot Springs","Natlan"],
 [5007,"AQ",925,6061,10,"Past and Future","Natlan"],
 [5014,"AQ",700,4587,10,"A Fuel Named \"Fate\"","Natlan"],
 [5017,"AQ",1225,8027,10,"The Flickering Light Splits in Twain","Natlan"],
 [5026,"AQ",1225,8027,10,"For the Same Land","Natlan"],
 [5034,"LQ",525,3440,10,"Hearken, Ye Who Have Returned","Mavuika · Act I"],
 [6002,"AQ",1550,10156,10,"In the Shadows of Night","Nod-Krai"],
 [6006,"AQ",1000,6552,10,"Searing","Nod-Krai"],
 [6011,"AQ",875,5733,10,"Rest Beyond Reach","Nod-Krai"],
 [6014,"AQ",1875,12286,10,"Everlasting As the Moon","Nod-Krai"],
 [6017,"AQ",875,5733,10,"Welkin Moon's Homecoming","Nod-Krai"],
 [6020,"AQ",1000,6552,10,"Echoes of Fate","Nod-Krai"],
 [6023,"AQ",1325,8682,10,"Tracing the Footsteps of the Past","Nod-Krai"],
 [6026,"AQ",1425,9337,10,"Ripples That Will Never Reach","Nod-Krai"],
 [6028,"AQ",875,5733,10,"Return to the Moon","Nod-Krai"],
 [7009,"AQ",0,0,10,"Mistilteinn","Snezhnaya"],
 [7014,"AQ",0,0,10,"Silence Alone is Disfavored","Snezhnaya"],
 [7017,"AQ",0,0,10,"One Move Left to Make","Snezhnaya"],
 [7020,"AQ",0,0,10,"Black Feathers Scattered at Parting","Snezhnaya"],
 [7028,"AQ",0,0,10,"","Snezhnaya"],
 [7031,"AQ",0,0,10,"","Snezhnaya"],
 [7034,"AQ",0,0,10,"","Snezhnaya"],
 [8003,"AQ",650,4259,10,"A Soul Set Apart","Traveler"],
 [8007,"AQ",700,4587,10,"The Black Serpent Knights' Glory","Traveler"],
 [8012,"AQ",775,5078,10,"Portended Fate","Traveler"],
 [8018,"AQ",1125,7371,10,"A Space and Time Without You","Traveler"],
 [8021,"AQ",1125,7371,10,"World-Order Narration","Traveler"],
 [10013,"LQ",650,4259,10,"A Knight's Resolve","Lohen · Act I"],
 [10101,"LQ",425,2785,10,"Lost Book","Lisa · Act I"],
 [10113,"LQ",500,3276,10,"","Venti · Act I"],
 [10122,"LQ",725,4751,10,"","Eula · Act I"],
 [10202,"LQ",400,2621,10,"","Klee · Act I"],
 [10502,"LQ",525,3440,10,"","Mona · Act I"],
 [11005,"LQ",225,1474,10,"Cooking Showdown","Xiangling · Act I"],
 [11012,"LQ",725,4751,10,"","Tartaglia · Act I"],
 [11015,"AQ",650,4259,10,"Where the Heart Finds Rest","Liyue · Interlude"],
 [11026,"LQ",750,4914,10,"","Yelan · Act I"],
 [11029,"LQ",675,4423,10,"The Formula for a Miracle","Baizhu · Act I"],
 [11032,"LQ",425,2785,10,"","Ganyu · Act I"],
 [11035,"LQ",575,3768,10,"","Xianyun · Act I"],
 [11045,"LQ",475,3112,10,"","Albedo · Act I"],
 [11103,"LQ",550,3604,10,"","Xiao · Act I"],
 [11113,"LQ",600,3931,10,"","Hu Tao · Act I"],
 [11123,"LQ",625,4095,10,"","Zhongli · Act II"],
 [12003,"LQ",350,2293,10,"Justice Is Its Own Reward","Xingqiu · Act I"],
 [12008,"LQ",500,3276,10,"With You","Kamisato Ayaka · Act I"],
 [12024,"LQ",450,2949,10,"","Sangonomiya Kokomi · Act I"],
 [12026,"LQ",700,4587,10,"","Arataki Itto · Act I"],
 [12031,"LQ",525,3440,10,"","Yae Miko · Act I"],
 [12035,"LQ",550,3604,10,"The Wind Settles","Kamisato Ayato · Act I"],
 [12039,"LQ",575,3768,10,"","Kaedehara Kazuha · Act I"],
 [12042,"LQ",600,3931,10,"","Raiden Shogun · Act II"],
 [12048,"LQ",275,1802,10,"Afterword","Yumemizuki Mizuki · Act I"],
 [13003,"LQ",225,1474,10,"","Tighnari · Act I"],
 [13008,"LQ",625,4095,10,"The Reason We Are Gathered Here","Nilou · Act I"],
 [13022,"LQ",775,5078,10,"Pride and Prejudice","Alhaitham · Act I"],
 [13026,"LQ",700,4587,10,"","Dehya · Act I"],
 [13027,"LQ",875,5733,10,"","Nahida · Act II"],
 [13032,"LQ",625,4095,10,"A Flower that Blooms Across the Sky","Yoimiya · Act II"],
 [13039,"LQ",400,2621,10,"The Dead Past is the Living Present","Cyno · Act II"],
 [14003,"LQ",175,1147,10,"","Lyney · Act I"],
 [14006,"LQ",700,4587,10,"It's What He Deserves","Wriothesley · Act I"],
 [14009,"LQ",550,3604,10,"In a New Light","Neuvillette · Act I"],
 [14012,"LQ",675,4423,10,"This Life, Just Like a Light Trickle of Song","Furina · Act I"],
 [14017,"LQ",650,4259,10,"","Navia · Act I"],
 [14022,"LQ",675,4423,10,"","Chiori · Act I"],
 [14026,"LQ",550,3604,10,"Into the Sunlight","Arlecchino · Act I"],
 [14030,"LQ",325,2130,10,"The Truth of What Was","Sigewinne · Act I"],
 [14034,"LQ",325,2130,10,"Vanquishing Phantoms","Clorinde · Act I"],
 [14039,"LQ",650,4259,10,"Base Note: Auguste","Emilie · Act I"],
 [14046,"LQ",650,4259,10,"Ice-Frosted Endgame","Escoffier · Act I"],
 [15004,"LQ",500,3276,10,"The Last Turnfire Night","Kinich · Natlan Tribal Chronicle · Act III"],
 [15010,"LQ",450,2949,10,"The Mysterious Island's Truth","Mualani · Natlan Tribal Chronicle · Act III"],
 [15016,"LQ",200,1310,10,"Serenity's Reprise","Xilonen · Natlan Tribal Chronicle · Act III"],
 [15023,"LQ",475,3112,10,"Time for the Showdown","Chasca · Natlan Tribal Chronicle · Act III"],
 [15029,"LQ",275,1802,10,"The Color of Memory","Citlali · Natlan Tribal Chronicle · Act III"],
 [15032,"LQ",575,3768,10,"Smokeless War","Varesa · Natlan Tribal Chronicle · Act III"],
 [15038,"LQ",425,2785,10,"Unbounded","Skirk · Act I"],
 [16004,"LQ",600,3931,10,"The Solution of Fate","Durin · Act I"],
 [16011,"LQ",550,3604,10,"Lonely Warrior","Varka · Act I"],
 [16020,"LQ",600,3931,10,"Tread the Right Path","Linnea · Act I"],
 [306,"AQ",275,1802,0,"","Mondstadt"],
 [307,"AQ",275,1802,0,"","Mondstadt"],
 [308,"AQ",275,1802,0,"","Mondstadt"],
 [351,"AQ",225,1474,0,"","Mondstadt"],
 [352,"AQ",225,1474,0,"","Mondstadt"],
 [353,"AQ",250,1638,0,"","Mondstadt"],
 [354,"AQ",275,1802,0,"","Mondstadt"],
 [355,"AQ",250,1638,0,"","Mondstadt"],
 [356,"AQ",250,1638,0,"","Mondstadt"],
 [357,"AQ",275,1802,0,"","Mondstadt"],
 [358,"AQ",225,1474,0,"","Mondstadt"],
 [360,"AQ",275,1802,0,"","Mondstadt"],
 [370,"AQ",225,1474,0,"Shadow Over Mondstadt","Mondstadt"],
 [371,"AQ",275,1802,0,"Unexpected Encounter","Mondstadt"],
 [372,"AQ",250,1638,0,"That Green Fellow","Mondstadt"],
 [373,"AQ",250,1638,0,"Let the Wind Lead","Mondstadt"],
 [374,"AQ",275,1802,0,"Venti's Plan","Mondstadt"],
 [375,"AQ",250,1638,0,"Venti's New Plan","Mondstadt"],
 [376,"AQ",250,1638,0,"Wild Escape","Mondstadt"],
 [377,"AQ",175,1147,0,"Behind the Scenes","Mondstadt"],
 [379,"AQ",250,1638,0,"State of the Holy Lyre der Himmel","Mondstadt"],
 [380,"AQ",250,1638,0,"Fallen Tears","Mondstadt"],
 [381,"AQ",250,1638,0,"Hidden Tears","Mondstadt"],
 [382,"AQ",250,1638,0,"Stolen Tears","Mondstadt"],
 [383,"AQ",250,1638,0,"Crystal Tears","Mondstadt"],
 [388,"AQ",350,2293,0,"Hurdle","Mondstadt"],
 [389,"AQ",300,1966,0,"Empty Abode","Mondstadt"],
 [390,"AQ",375,2457,0,"Light Guiding Ceremony","Mondstadt"],
 [393,"AQ",275,1802,0,"Calm Before the Storm","Mondstadt"],
 [394,"AQ",425,2785,0,"A Long Shot","Mondstadt"],
 [397,"AQ",350,2293,0,"Abyss Mage","Mondstadt"],
 [398,"AQ",275,1802,0,"When the Wind Dies Down","Mondstadt"],
 [399,"AQ",350,2293,0,"","Mondstadt"],
 [427,"LQ",225,1474,0,"Mondstadt Glider","Amber · Act I"],
 [451,"LQ",275,1802,0,"Wolves' Territory","Razor · Act I"],
 [452,"LQ",275,1802,0,"Another Day as an Outrider!","Razor · Act I"],
 [453,"LQ",275,1802,0,"Ravaged by Wolves","Razor · Act I"],
 [461,"LQ",250,1638,0,"Kaeya's Troubles","Kaeya · Act I"],
 [462,"LQ",250,1638,0,"Mystery of the Arcadian Ruins","Kaeya · Act I"],
 [464,"LQ",300,1966,0,"Legend of the Darknight Hero","Diluc · Act I"],
 [465,"LQ",300,1966,0,"Darknight Hero's Crisis","Diluc · Act I"],
 [467,"WQ",125,1875,0,"",""],
 [470,"WQ",125,1875,0,"",""],
 [480,"LQ",175,1147,0,"License to Glide","Amber · Act I"],
 [481,"LQ",125,819,0,"Glide With the Wind","Amber · Act I"],
 [484,"LQ",275,1802,0,"They Call Him Raptor","Amber · Act I"],
 [486,"LQ",425,2785,0,"","Jean · Act I"],
 [487,"LQ",300,1966,0,"","Jean · Act I"],
 [488,"LQ",375,2457,0,"","Jean · Act I"],
 [489,"LQ",300,1966,0,"","Jean · Act I"],
 [600,"AQ",875,5733,0,"Crimes One and Two","Mondstadt"],
 [601,"AQ",1000,6552,0,"The Hunger of Many","Mondstadt"],
 [800,"WQ",875,13125,0,"",""],
 [1000,"AQ",375,2457,0,"Rite of Descension","Liyue"],
 [1002,"AQ",550,3604,0,"An Impromptu Change of Plan","Liyue"],
 [1003,"AQ",475,3112,0,"Wangshu","Liyue"],
 [1008,"AQ",400,2621,0,"Moulder of Mountains","Liyue"],
 [1009,"AQ",400,2621,0,"Custodian of Clouds","Liyue"],
 [1010,"AQ",500,3276,0,"An Organization Known as Wangsheng","Liyue"],
 [1011,"AQ",625,4095,0,"Moonfinger","Liyue"],
 [1012,"AQ",525,3440,0,"Three Poignant Perfumes","Liyue"],
 [1013,"AQ",575,3768,0,"Downtown","Liyue"],
 [1014,"AQ",575,3768,0,"The Realm Within","Liyue"],
 [1015,"AQ",700,4587,0,"Guizhong","Liyue"],
 [1019,"AQ",500,3276,0,"The Unexpected Guest","The Chasm · Interlude"],
 [1020,"AQ",675,4423,0,"The Floating Palace","Liyue"],
 [1021,"AQ",725,4751,0,"Equilibrium","Liyue"],
 [1022,"AQ",675,4423,0,"Solitary Fragrance","Liyue"],
 [1023,"AQ",800,5242,0,"Heart of Glaze","Liyue"],
 [1024,"AQ",800,5242,0,"Turning Point","Liyue"],
 [1028,"AQ",700,4587,0,"Chasmic Maze","The Chasm · Interlude"],
 [1029,"AQ",1125,7371,0,"Danger All Around","The Chasm · Interlude"],
 [1030,"AQ",1325,8682,0,"End of the Line","The Chasm · Interlude"],
 [2000,"AQ",700,4587,0,"A Path Through the Storm","Inazuma"],
 [2001,"AQ",750,4914,0,"The Crux Clash","Inazuma"],
 [2003,"AQ",650,4259,0,"Three Wishes","Inazuma"],
 [2004,"AQ",800,5242,0,"The Meaning of Meaningless Waiting","Inazuma"],
 [2005,"AQ",800,5242,0,"To Treat the Well-Meaning Well","Inazuma"],
 [2006,"AQ",800,5242,0,"A Swordmaster's Path Is Paved With Broken Blades","Inazuma"],
 [2008,"AQ",925,6061,0,"Amidst Stormy Judgment","Inazuma"],
 [2010,"AQ",650,4259,0,"Sword, Fish, Resistance","Inazuma"],
 [2011,"AQ",650,4259,0,"Setting Sail","Inazuma"],
 [2012,"AQ",800,5242,0,"Confessions of an Outlander","Inazuma"],
 [2013,"AQ",800,5242,0,"Ritou Escape Plan","Inazuma"],
 [2014,"AQ",450,2949,0,"Those Who Yearn for the Gods' Gaze","Inazuma"],
 [2015,"AQ",450,2949,0,"Delusion","Inazuma"],
 [2016,"AQ",450,2949,0,"The Servant's Path","Inazuma"],
 [2017,"AQ",650,4259,0,"Proof of Guilt","Inazuma"],
 [2018,"AQ",650,4259,0,"Blind Loyalty, Reckless Courage","Inazuma"],
 [2019,"AQ",925,6061,0,"Duel Before the Throne","Inazuma"],
 [2020,"AQ",925,6061,0,"The Omnipresent God","Inazuma"],
 [3000,"AQ",625,4095,0,"A Forest of Change","Sumeru"],
 [3001,"AQ",575,3768,0,"Further Observation","Sumeru"],
 [3002,"AQ",575,3768,0,"Chronic Illness","Sumeru"],
 [3003,"AQ",625,4095,0,"Silent Seeker of Knowledge","Sumeru"],
 [3004,"AQ",700,4587,0,"The Trail of the God of Wisdom","Sumeru"],
 [3005,"AQ",625,4095,0,"Lost in Prosperity","Sumeru"],
 [3007,"AQ",775,5078,0,"The Coming of the Sabzeruz Festival","Sumeru"],
 [3008,"AQ",575,3768,0,"The Arrival of the Sabzeruz Festival","Sumeru"],
 [3009,"AQ",625,4095,0,"The Continuation of the Sabzeruz Festival","Sumeru"],
 [3010,"AQ",450,2949,0,"The Samsara of the Sabzeruz Festival","Sumeru"],
 [3011,"AQ",450,2949,0,"The Causality of the Sabzeruz Festival","Sumeru"],
 [3013,"AQ",400,2621,0,"Dawn","Sumeru"],
 [3014,"AQ",625,4095,0,"The Empty Illusions of the Sabzeruz Festival","Sumeru"],
 [3016,"AQ",900,5897,0,"Like a Triumphant Hero","Sumeru"],
 [3017,"AQ",775,5078,0,"The Gaze From a Certain God","Sumeru"],
 [3019,"AQ",900,5897,0,"The Missing Village Keepers","Sumeru"],
 [3020,"AQ",775,5078,0,"Cry From the Eleazar Hospital","Sumeru"],
 [3022,"AQ",1200,7863,0,"Jnagarbha Day","Sumeru"],
 [3024,"AQ",775,5078,0,"Through the Predawn Night","Sumeru"],
 [3025,"AQ",975,6389,0,"As by a God's Side","Sumeru"],
 [3028,"AQ",1150,7535,0,"Where the Boat of Consciousness Lies","Sumeru"],
 [3029,"AQ",1000,6552,0,"The Night-Bird Falls at the Curtain's Call","Sumeru"],
 [3030,"AQ",500,3276,0,"A Dance of Destruction","Sumeru"],
 [3031,"AQ",1125,7371,0,"The Kabukimono's Finale","Sumeru"],
 [3034,"AQ",1000,6552,0,"Where Flowers Awaken","Nod-Krai"],
 [3035,"AQ",1425,9337,0,"A Divergence Leading to Oneself","Nod-Krai"],
 [4000,"AQ",950,6225,0,"Like the Faint Moonlight of Yesteryear","Fontaine"],
 [4001,"AQ",1050,6880,0,"The Truth, Lost With the Rain","Fontaine"],
 [4004,"AQ",1000,6552,0,"Soloist's Prologue","Fontaine"],
 [4005,"AQ",1125,7371,0,"The City of Rains and Remembrance","Fontaine"],
 [4007,"AQ",775,5078,0,"Into the Deepwater Murk","Fontaine"],
 [4008,"AQ",1275,8354,0,"The Truth Shrouded in Shadow","Fontaine"],
 [4009,"AQ",850,5570,0,"Secret Keepers and Forbidden Zones","Fontaine"],
 [4010,"AQ",950,6225,0,"Calamitous Tread","Fontaine"],
 [4011,"AQ",850,5570,0,"A Tea Party Most Thorny","Fontaine"],
 [4012,"AQ",875,5733,0,"Fortress of Meropide","Fontaine"],
 [4015,"AQ",1425,9337,0,"The Proscribed, Hidden in Plain Sight","Fontaine"],
 [4020,"AQ",1225,8027,0,"Meeting Is Also Parting","Fontaine"],
 [4021,"AQ",1000,6552,0,"Hunters, Prophets","Fontaine"],
 [4022,"AQ",1000,6552,0,"Apocalypse","Fontaine"],
 [4023,"AQ",875,5733,0,"Deluge of Wrathful Waters","Fontaine"],
 [4024,"AQ",1425,9337,0,"The Opera of Noirceur and Blancheur","Fontaine"],
 [5000,"AQ",1000,6552,0,"Natlan! A New Adventure","Natlan"],
 [5001,"AQ",1225,8027,0,"Pilgrimage of the Return of the Sacred Flame","Natlan"],
 [5003,"AQ",700,4587,0,"A Decision","Natlan"],
 [5004,"AQ",1000,6552,0,"To Reclaim an Ancient Name","Natlan"],
 [5005,"AQ",1000,6552,0,"Echoes of Life","Natlan"],
 [5006,"AQ",1225,8027,0,"Into Eternal Night","Natlan"],
 [5009,"AQ",875,5733,0,"Beneath the Secret Source","Natlan"],
 [5010,"AQ",625,4095,0,"As One We Watch the Setting Sun","Natlan"],
 [5011,"AQ",1125,7371,0,"The Surging Darkness","Natlan"],
 [5012,"AQ",1225,8027,0,"Despair Engulfs the Heavens","Natlan"],
 [5013,"AQ",775,5078,0,"No One Fights Alone","Natlan"],
 [5015,"AQ",600,3931,0,"All Names Are Noble","Natlan"],
 [5016,"AQ",1000,6552,0,"To Whence the Smoke Drifts","Natlan"],
 [5022,"AQ",700,4587,0,"Subterranean Ruins","Natlan"],
 [5023,"AQ",1425,9337,0,"As the Sun Rises and Sets","Natlan"],
 [5024,"AQ",1425,9337,0,"Journey of Stars and Flames","Natlan"],
 [5028,"AQ",1000,6552,0,"Where All Hopes Lie","Natlan"],
 [5032,"LQ",525,3440,0,"After the Peace","Mavuika · Act I"],
 [5033,"LQ",675,4423,0,"A New Pilgrimage","Mavuika · Act I"],
 [6000,"AQ",1225,8027,0,"Where the Moon Rises","Nod-Krai"],
 [6001,"AQ",1650,10811,0,"Reunion Beneath the Moonlight","Nod-Krai"],
 [6003,"AQ",875,5733,0,"Moonless Night","Nod-Krai"],
 [6004,"AQ",1000,6552,0,"Flamelets","Nod-Krai"],
 [6005,"AQ",1000,6552,0,"Smoldering","Nod-Krai"],
 [6007,"AQ",1500,9829,0,"Fulminations and Undercurrents","Nod-Krai"],
 [6008,"AQ",875,5733,0,"The Dark Side of Memory","Nod-Krai"],
 [6009,"AQ",1225,8027,0,"One There Was, Who Hunted the Moon","Nod-Krai"],
 [6010,"AQ",1225,8027,0,"The Ashen-White Order Burns","Nod-Krai"],
 [6012,"AQ",1500,9829,0,"Hidden in the Shadows","Nod-Krai"],
 [6013,"AQ",1725,11303,0,"Special Operation","Nod-Krai"],
 [6015,"AQ",1225,8027,0,"The First Sliver of Moonlight","Nod-Krai"],
 [6016,"AQ",1000,6552,0,"Descending Moon","Nod-Krai"],
 [6018,"AQ",1325,8682,0,"All Is Foretold","Nod-Krai"],
 [6019,"AQ",875,5733,0,"Dance of Death: Serpent and Scorpion","Nod-Krai"],
 [6022,"AQ",1425,9337,0,"Where Our Space and Time Intersect","Nod-Krai"],
 [6024,"AQ",1225,8027,0,"Where Does Her Name Rest?","Nod-Krai"],
 [6025,"AQ",1225,8027,0,"In the Shifting Light of the Moon","Nod-Krai"],
 [6027,"AQ",1500,9829,0,"The Night the Moon Returns Home","Nod-Krai"],
 [6034,"AQ",1225,8027,0,"Darkness Looming","Nod-Krai"],
 [6035,"AQ",1225,8027,0,"A Tower Unto Wisdom and Folly","Nod-Krai"],
 [6036,"AQ",1500,9829,0,"Truth Amongst the Pages of Purana","Nod-Krai"],
 [7011,"AQ",1125,7371,0,"Into the Wind, Into the Frigid North","Snezhnaya"],
 [7025,"AQ",700,4587,0,"","Snezhnaya"],
 [7026,"AQ",875,5733,0,"","Snezhnaya"],
 [7027,"AQ",700,4587,0,"","Snezhnaya"],
 [7029,"AQ",700,4587,0,"","Snezhnaya"],
 [8000,"AQ",650,4259,0,"Involuntary Sacrifice","Traveler"],
 [8001,"AQ",650,4259,0,"A Herald Without Adherents","Traveler"],
 [8002,"AQ",800,5242,0,"Dishonorable Trial","Traveler"],
 [8004,"AQ",300,1966,0,"In the Depths, an Unexpected Reunion","Traveler"],
 [8005,"AQ",725,4751,0,"The Grave of the Guarded","Traveler"],
 [8006,"AQ",575,3768,0,"Memories of Inteyvat","Traveler"],
 [8009,"AQ",625,4095,0,"Destined Encounter","Traveler"],
 [8010,"AQ",775,5078,0,"Fortune-Mocking Pedigree","Traveler"],
 [8011,"AQ",625,4095,0,"A Lamenter at Fate's End","Traveler"],
 [8016,"AQ",875,5733,0,"The Key That Unlocks Fate","Traveler"],
 [8017,"AQ",1125,7371,0,"\"Savior\"","Traveler"],
 [8019,"AQ",875,5733,0,"Cold Case Commission","Traveler"],
 [8020,"AQ",1000,6552,0,"Memories That Should Not Exist","Traveler"],
 [10011,"LQ",650,4259,0,"A Knight's Merit","Lohen · Act I"],
 [10012,"LQ",425,2785,0,"A Knight's Pursuit","Lohen · Act I"],
 [10100,"LQ",425,2785,0,"Troublesome Work","Lisa · Act I"],
 [10110,"LQ",350,2293,0,"","Venti · Act I"],
 [10111,"LQ",500,3276,0,"","Venti · Act I"],
 [10112,"LQ",500,3276,0,"","Venti · Act I"],
 [10120,"LQ",375,2457,0,"","Eula · Act I"],
 [10121,"LQ",625,4095,0,"","Eula · Act I"],
 [10200,"LQ",400,2621,0,"","Klee · Act I"],
 [10201,"LQ",675,4423,0,"","Klee · Act I"],
 [10500,"LQ",525,3440,0,"","Mona · Act I"],
 [10501,"LQ",625,4095,0,"","Mona · Act I"],
 [11000,"LQ",175,1147,0,"Little Chef on a Hunt","Xiangling · Act I"],
 [11001,"LQ",125,819,0,"Cooking Appointment","Xiangling · Act I"],
 [11002,"LQ",175,1147,0,"Secret Ingredient","Xiangling · Act I"],
 [11003,"LQ",125,819,0,"Lucky Find","Xiangling · Act I"],
 [11004,"LQ",225,1474,0,"Present From the Past","Xiangling · Act I"],
 [11009,"AQ",425,2785,0,"Jade Chamber Rising","Liyue · Interlude"],
 [11010,"LQ",375,2457,0,"","Tartaglia · Act I"],
 [11011,"LQ",625,4095,0,"","Tartaglia · Act I"],
 [11013,"AQ",750,4914,0,"Seagaze Sunset","Liyue · Interlude"],
 [11014,"AQ",625,4095,0,"Bygones Times Like Dust Passing","Liyue · Interlude"],
 [11018,"LQ",400,2621,0,"","Yelan · Act I"],
 [11019,"LQ",575,3768,0,"","Yelan · Act I"],
 [11020,"LQ",350,2293,0,"","Zhongli · Act I"],
 [11021,"LQ",500,3276,0,"","Zhongli · Act I"],
 [11022,"LQ",500,3276,0,"","Zhongli · Act I"],
 [11023,"LQ",575,3768,0,"","Zhongli · Act I"],
 [11024,"LQ",300,1966,0,"","Zhongli · Act I"],
 [11027,"LQ",550,3604,0,"The Search for a Physician","Baizhu · Act I"],
 [11028,"LQ",500,3276,0,"The Quest for a Cure","Baizhu · Act I"],
 [11030,"LQ",625,4095,0,"","Ganyu · Act I"],
 [11031,"LQ",675,4423,0,"","Ganyu · Act I"],
 [11033,"LQ",575,3768,0,"","Xianyun · Act I"],
 [11034,"LQ",575,3768,0,"","Xianyun · Act I"],
 [11040,"LQ",275,1802,0,"","Albedo · Act I"],
 [11041,"LQ",375,2457,0,"","Albedo · Act I"],
 [11042,"LQ",375,2457,0,"","Albedo · Act I"],
 [11043,"LQ",375,2457,0,"","Albedo · Act I"],
 [11044,"LQ",375,2457,0,"","Albedo · Act I"],
 [11100,"LQ",450,2949,0,"","Xiao · Act I"],
 [11101,"LQ",450,2949,0,"","Xiao · Act I"],
 [11102,"LQ",550,3604,0,"","Xiao · Act I"],
 [11110,"LQ",500,3276,0,"","Hu Tao · Act I"],
 [11111,"LQ",400,2621,0,"","Hu Tao · Act I"],
 [11112,"LQ",500,3276,0,"","Hu Tao · Act I"],
 [11120,"LQ",400,2621,0,"","Zhongli · Act II"],
 [11121,"LQ",400,2621,0,"","Zhongli · Act II"],
 [11122,"LQ",625,4095,0,"","Zhongli · Act II"],
 [11200,"LQ",550,3604,0,"","Qiqi"],
 [11201,"LQ",650,4259,0,"","Qiqi"],
 [11202,"LQ",550,3604,0,"","Qiqi"],
 [12000,"LQ",350,2293,0,"Justice, for Books' Sake","Xingqiu · Act I"],
 [12001,"LQ",350,2293,0,"Know Thyself, Know Thy Enemy","Xingqiu · Act I"],
 [12002,"LQ",350,2293,0,"Calm Before the Storm","Xingqiu · Act I"],
 [12004,"LQ",200,1310,0,"A Private Commission","Kamisato Ayaka · Act I"],
 [12005,"LQ",525,3440,0,"Woven Wishes","Kamisato Ayaka · Act I"],
 [12006,"LQ",475,3112,0,"Food From Afar","Kamisato Ayaka · Act I"],
 [12007,"LQ",525,3440,0,"Lasting Promise","Kamisato Ayaka · Act I"],
 [12009,"LQ",450,2949,0,"","Arataki Itto · Act I"],
 [12010,"LQ",400,2621,0,"The Firework Girl's Strange Stories","Yoimiya · Act I"],
 [12011,"LQ",500,3276,0,"Expectations Not to Be Betrayed","Yoimiya · Act I"],
 [12012,"LQ",500,3276,0,"A Sliver of Hope","Yoimiya · Act I"],
 [12013,"LQ",600,3931,0,"Together Under the Fireworks","Yoimiya · Act I"],
 [12015,"LQ",475,3112,0,"","Raiden Shogun · Act I"],
 [12016,"LQ",525,3440,0,"","Raiden Shogun · Act I"],
 [12017,"LQ",425,2785,0,"","Raiden Shogun · Act I"],
 [12018,"LQ",600,3931,0,"","Raiden Shogun · Act I"],
 [12020,"LQ",400,2621,0,"","Sangonomiya Kokomi · Act I"],
 [12021,"LQ",550,3604,0,"","Sangonomiya Kokomi · Act I"],
 [12022,"LQ",375,2457,0,"","Sangonomiya Kokomi · Act I"],
 [12023,"LQ",450,2949,0,"","Sangonomiya Kokomi · Act I"],
 [12025,"LQ",600,3931,0,"","Arataki Itto · Act I"],
 [12028,"LQ",425,2785,0,"","Yae Miko · Act I"],
 [12029,"LQ",525,3440,0,"","Yae Miko · Act I"],
 [12030,"LQ",525,3440,0,"","Yae Miko · Act I"],
 [12033,"LQ",650,4259,0,"New Shoots from Old Branches","Kamisato Ayato · Act I"],
 [12034,"LQ",550,3604,0,"The Truth Is Also a Lie","Kamisato Ayato · Act I"],
 [12037,"LQ",475,3112,0,"","Kaedehara Kazuha · Act I"],
 [12038,"LQ",675,4423,0,"","Kaedehara Kazuha · Act I"],
 [12040,"LQ",525,3440,0,"","Raiden Shogun · Act II"],
 [12041,"LQ",600,3931,0,"","Raiden Shogun · Act II"],
 [12044,"LQ",375,2457,0,"Encounter in the Realm of Dreams","Yumemizuki Mizuki · Act I"],
 [12045,"LQ",550,3604,0,"Crisis at the Aisa Bathhouse","Yumemizuki Mizuki · Act I"],
 [12046,"LQ",375,2457,0,"A Deceit Called Happiness","Yumemizuki Mizuki · Act I"],
 [12047,"LQ",675,4423,0,"Descendant of Nightmares","Yumemizuki Mizuki · Act I"],
 [13000,"LQ",600,3931,0,"","Tighnari · Act I"],
 [13001,"LQ",600,3931,0,"","Tighnari · Act I"],
 [13002,"LQ",600,3931,0,"","Tighnari · Act I"],
 [13006,"LQ",500,3276,0,"The Warm Rhythm of the Streets","Nilou · Act I"],
 [13007,"LQ",625,4095,0,"Show Canceled","Nilou · Act I"],
 [13009,"LQ",525,3440,0,"Suspicious Smuggling Case","Cyno · Act I"],
 [13010,"LQ",600,3931,0,"Chain of Interests","Cyno · Act I"],
 [13011,"LQ",625,4095,0,"All Returns to Silence","Cyno · Act I"],
 [13013,"LQ",575,3768,0,"","Nahida · Act I"],
 [13014,"LQ",750,4914,0,"","Nahida · Act I"],
 [13015,"LQ",425,2785,0,"","Nahida · Act I"],
 [13019,"LQ",875,5733,0,"","Nahida · Act II"],
 [13020,"LQ",400,2621,0,"Fragmented Testimony","Alhaitham · Act I"],
 [13021,"LQ",550,3604,0,"A Thorough Investigation","Alhaitham · Act I"],
 [13024,"LQ",525,3440,0,"","Dehya · Act I"],
 [13025,"LQ",525,3440,0,"","Dehya · Act I"],
 [13030,"LQ",500,3276,0,"The Seeker of a Meteor Shower","Yoimiya · Act II"],
 [13031,"LQ",625,4095,0,"All Things Flawless and Pure","Yoimiya · Act II"],
 [13035,"LQ",400,2621,0,"The Mysterious Letter","Cyno · Act II"],
 [13036,"LQ",400,2621,0,"After Repose","Cyno · Act II"],
 [13037,"LQ",500,3276,0,"Footprints Sunken Beneath the Sands","Cyno · Act II"],
 [13038,"LQ",500,3276,0,"Sage of Sages","Cyno · Act II"],
 [14000,"LQ",525,3440,0,"","Lyney · Act I"],
 [14001,"LQ",750,4914,0,"","Lyney · Act I"],
 [14002,"LQ",575,3768,0,"","Lyney · Act I"],
 [14004,"LQ",500,3276,0,"An Opportunity for Rebirth","Wriothesley · Act I"],
 [14005,"LQ",550,3604,0,"The Proud \"Beret Society\"","Wriothesley · Act I"],
 [14007,"LQ",625,4095,0,"A Familiar Threat","Neuvillette · Act I"],
 [14008,"LQ",550,3604,0,"Ever-Surging Memories","Neuvillette · Act I"],
 [14010,"LQ",525,3440,0,"To Yesterday","Furina · Act I"],
 [14011,"LQ",525,3440,0,"Whither Should the Water Flow?","Furina · Act I"],
 [14015,"LQ",600,3931,0,"","Navia · Act I"],
 [14016,"LQ",475,3112,0,"","Navia · Act I"],
 [14020,"LQ",450,2949,0,"","Chiori · Act I"],
 [14021,"LQ",600,3931,0,"","Chiori · Act I"],
 [14023,"LQ",550,3604,0,"The Child Who Doesn't Exist","Arlecchino · Act I"],
 [14024,"LQ",450,2949,0,"Sea Breeze Rendezvous","Arlecchino · Act I"],
 [14025,"LQ",450,2949,0,"Birds in a Cage","Arlecchino · Act I"],
 [14027,"LQ",500,3276,0,"Beauty Expert","Sigewinne · Act I"],
 [14028,"LQ",550,3604,0,"Switcheroo","Sigewinne · Act I"],
 [14029,"LQ",650,4259,0,"Underground Crime","Sigewinne · Act I"],
 [14031,"LQ",325,2130,0,"\"Judgment Day\"","Clorinde · Act I"],
 [14032,"LQ",725,4751,0,"Hunters' Gathering","Clorinde · Act I"],
 [14033,"LQ",650,4259,0,"Buried Honor","Clorinde · Act I"],
 [14037,"LQ",450,2949,0,"Top Note: Floral Debt","Emilie · Act I"],
 [14038,"LQ",650,4259,0,"Middle Note: Blood Due","Emilie · Act I"],
 [14044,"LQ",650,4259,0,"Shaped by Fame","Escoffier · Act I"],
 [14045,"LQ",450,2949,0,"Roasted by Flames","Escoffier · Act I"],
 [15000,"LQ",350,2293,0,"A Mysterious Visitor From Huitztlan","Kinich · Natlan Tribal Chronicle · Act I"],
 [15001,"LQ",425,2785,0,"A Hero's Rite","Kinich · Natlan Tribal Chronicle · Act II"],
 [15002,"LQ",400,2621,0,"Kinich's Deal","Kinich · Natlan Tribal Chronicle · Act III"],
 [15003,"LQ",575,3768,0,"I, Flame Bearer","Kinich · Natlan Tribal Chronicle · Act III"],
 [15005,"LQ",200,1310,0,"Those Searching for the Mysterious Island","Mualani · Natlan Tribal Chronicle · Act I"],
 [15006,"LQ",325,2130,0,"The Legend of the Mysterious Island","Mualani · Natlan Tribal Chronicle · Act II"],
 [15007,"LQ",400,2621,0,"Someone Trustworthy","Mualani · Natlan Tribal Chronicle · Act III"],
 [15008,"LQ",400,2621,0,"Where the Koholasaurs Gather","Mualani · Natlan Tribal Chronicle · Act III"],
 [15009,"LQ",450,2949,0,"The Riddle of Sea and Sky","Mualani · Natlan Tribal Chronicle · Act III"],
 [15012,"LQ",200,1310,0,"Tepetli Dissonance","Xilonen · Natlan Tribal Chronicle · Act I"],
 [15013,"LQ",450,2949,0,"Threadlike Whispers","Xilonen · Natlan Tribal Chronicle · Act III"],
 [15014,"LQ",500,3276,0,"A Faint Signal Lingers","Xilonen · Natlan Tribal Chronicle · Act III"],
 [15015,"LQ",500,3276,0,"Wailing Cacophony","Xilonen · Natlan Tribal Chronicle · Act III"],
 [15017,"LQ",375,2457,0,"Hoarse Echoes","Xilonen · Natlan Tribal Chronicle · Act II"],
 [15018,"LQ",350,2293,0,"Ardent Land of Plenty","Varesa · Natlan Tribal Chronicle · Act I"],
 [15019,"LQ",450,2949,0,"The Wingless One of Tlalocan","Chasca · Natlan Tribal Chronicle · Act I"],
 [15020,"LQ",475,3112,0,"The Night Before the Trial","Chasca · Natlan Tribal Chronicle · Act II"],
 [15021,"LQ",375,2457,0,"Tracks Through the Wilderness","Chasca · Natlan Tribal Chronicle · Act III"],
 [15022,"LQ",475,3112,0,"Mortal Pursuit","Chasca · Natlan Tribal Chronicle · Act III"],
 [15024,"LQ",275,1802,0,"Calling from the Masters of the Night-Wind","Citlali · Natlan Tribal Chronicle · Act I"],
 [15025,"LQ",375,2457,0,"Legendary \"Color\"","Citlali · Natlan Tribal Chronicle · Act II"],
 [15026,"LQ",350,2293,0,"A Commission Catches You in Natlan","Citlali · Natlan Tribal Chronicle · Act III"],
 [15027,"LQ",425,2785,0,"Please, great shaman!","Citlali · Natlan Tribal Chronicle · Act III"],
 [15028,"LQ",550,3604,0,"Seven-Hued Ruins","Citlali · Natlan Tribal Chronicle · Act III"],
 [15030,"LQ",500,3276,0,"Sage Supreme","Varesa · Natlan Tribal Chronicle · Act III"],
 [15031,"LQ",400,2621,0,"The Meaning of Courage","Varesa · Natlan Tribal Chronicle · Act III"],
 [15033,"LQ",400,2621,0,"Orchard Repose","Varesa · Natlan Tribal Chronicle · Act II"],
 [15034,"LQ",425,2785,0,"Sinister Undercurrent","Skirk · Act I"],
 [15035,"LQ",575,3768,0,"Special Training","Skirk · Act I"],
 [15036,"LQ",425,2785,0,"All Devouring","Skirk · Act I"],
 [15037,"LQ",425,2785,0,"Heart and Mind","Skirk · Act I"],
 [15039,"LQ",200,1310,0,"To a Carefree Vacation!","Easybreeze Holiday Resort"],
 [15040,"LQ",300,1966,0,"To Colorfall Cliffs!","Easybreeze Holiday Resort"],
 [15041,"LQ",350,2293,0,"To Guiztli Ridge!","Easybreeze Holiday Resort"],
 [15042,"LQ",300,1966,0,"To Wavey Bay!","Easybreeze Holiday Resort"],
 [15043,"LQ",350,2293,0,"The World Is Your Canvas!","Easybreeze Holiday Resort"],
 [15044,"LQ",350,2293,0,"The Surprise That Awaits Us All!","Easybreeze Holiday Resort"],
 [15045,"LQ",250,1638,0,"A Curtain Call for a Colorful Summer Night!","Easybreeze Holiday Resort"],
 [15047,"LQ",200,1310,0,"Time to Test the Twilight Cruise!","Easybreeze Holiday Resort"],
 [15048,"LQ",200,1310,0,"Time to Test the Asha Speedrun!","Easybreeze Holiday Resort"],
 [16000,"LQ",475,3112,0,"A Mother's Last Wish","Durin · Act I"],
 [16001,"LQ",350,2293,0,"A Prophecy From the Past","Durin · Act I"],
 [16002,"LQ",475,3112,0,"Fate's Accursed Wiles","Durin · Act I"],
 [16003,"LQ",350,2293,0,"Revelation Beneath the Stars","Durin · Act I"],
 [16009,"LQ",600,3931,0,"Triumphant Warrior","Varka · Act I"],
 [16010,"LQ",600,3931,0,"Fated Warrior","Varka · Act I"],
 [16018,"LQ",425,2785,0,"The Championship Begins","Linnea · Act I"],
 [16019,"LQ",700,4587,0,"Twice Upon a Gaze","Linnea · Act I"],
 [18000,"WQ",800,12000,0,"Bough Keeper: Dainsleif",""],
 [20030,"WQ",100,1500,0,"Welcome to the Adventurers' Guild",""],
 [20031,"WQ",100,1500,0,"",""],
 [20101,"AQ",175,1147,0,"Chasing Shadows","Mondstadt"],
 [20601,"WQ",100,1500,0,"",""],
 [20602,"WQ",100,1500,0,"Not to be Missed",""],
 [20603,"WQ",100,1500,0,"Time Waits For No Man",""],
 [20740,"WQ",100,1500,0,"Flighty Flora... and Flora",""],
 [20741,"WQ",100,1500,0,"",""],
 [20743,"WQ",100,1500,0,"Windrise, Windfall",""],
 [21003,"WQ",150,2250,0,"Overstretched",""],
 [21004,"WQ",400,6000,0,"Treasure Lost, Treasure Found",""],
 [21007,"WQ",400,6000,0,"The Tree who Stands Alone",""],
 [21009,"WQ",150,2250,0,"Old Tastes Die Hard",""],
 [21015,"WQ",100,1500,0,"Book in the Woods",""],
 [21020,"WQ",250,3750,0,"Share Not Your Treasures",""],
 [21021,"WQ",500,7500,0,"The Chi of Yore",""],
 [21022,"WQ",200,3000,0,"Treasure Lost, Treasure Found",""],
 [21023,"WQ",100,1500,0,"A Provisional Arrangement",""],
 [21024,"WQ",250,3750,0,"Big Business",""],
 [21025,"WQ",250,3750,0,"The Yaksha's Wish",""],
 [22016,"WQ",100,1500,0,"The Gourmet Supremos: The Importance of Eating Well",""],
 [22050,"WQ",100,1500,0,"The Narukami Trail",""],
 [22111,"WQ",350,5250,0,"",""],
 [23035,"WQ",150,2250,0,"Next Time, On King of Invokations...",""],
 [40222,"EQ",525,7875,0,"The Realm of Clouds",""],
 [40223,"EQ",450,6750,0,"The Realm of Rocks",""],
 [40224,"EQ",450,6750,0,"The Realm of People",""],
 [40244,"EQ",500,7500,0,"Should We Meet Again",""],
 [40245,"EQ",625,9375,0,"Those We Have Lost",""],
 [40246,"EQ",450,6750,0,"Those We Have Kept",""],
 [40247,"EQ",450,6750,0,"Those We Have Kept",""],
 [40911,"EQ",300,4500,0,"One Giant Step for Alchemy?",""],
 [70050,"WQ",150,2250,0,"Qiaoying, the Village of Many Tales",""],
 [70061,"WQ",200,3000,0,"Forest Boar Pauses for the Bloom",""],
 [70062,"WQ",450,6750,0,"",""],
 [70065,"WQ",300,4500,0,"The Wind Has Ceased",""],
 [70077,"WQ",150,2250,0,"",""],
 [70078,"WQ",300,4500,0,"Winds Beneath the Tower of Silence",""],
 [70104,"WQ",300,4500,0,"The Great Mountain Survey",""],
 [70106,"WQ",300,4500,0,"Ah, Fresh Meat!",""],
 [70107,"WQ",150,2250,0,"Low-Temperature Warning",""],
 [70108,"WQ",300,4500,0,"The Great Mountain Survey II",""],
 [70121,"WQ",400,6000,0,"A Land Entombed",""],
 [70123,"WQ",300,4500,0,"Lost in the Snow",""],
 [70128,"WQ",200,3000,0,"",""],
 [70141,"WQ",500,7500,0,"In the Mountains",""],
 [70681,"WQ",150,2250,0,"The Call of Mystical Martial Arts",""],
 [70801,"WQ",100,1500,0,"Question and Answer",""],
 [70808,"WQ",150,2250,0,"",""],
 [70810,"WQ",100,1500,0,"Equivalent Exchange",""],
 [70812,"WQ",100,1500,0,"Lingering Malady",""],
 [70813,"WQ",100,1500,0,"Thief-Catcher",""],
 [70814,"WQ",100,1500,0,"...What Do Adventurers Do Again?",""],
 [70815,"WQ",100,1500,0,"Will of Stone",""],
 [70816,"WQ",100,1500,0,"Solo Venture",""],
 [70817,"WQ",150,2250,0,"",""],
 [70818,"WQ",150,2250,0,"",""],
 [70819,"WQ",150,2250,0,"",""],
 [70820,"WQ",150,2250,0,"",""],
 [70821,"WQ",100,1500,0,"After the Storm",""],
 [70822,"WQ",100,1500,0,"A Quiet Day in Liyue Harbor",""],
 [70823,"WQ",100,1500,0,"Blackcliff Woes",""],
 [70824,"WQ",100,1500,0,"Cleanup At Dawn",""],
 [70825,"WQ",100,1500,0,"In the Aftermath",""],
 [70826,"WQ",150,2250,0,"",""],
 [70827,"WQ",150,2250,0,"",""],
 [70828,"WQ",150,2250,0,"",""],
 [70833,"WQ",150,2250,0,"",""],
 [71005,"WQ",450,6750,0,"Nine Pillars of Peace",""],
 [71006,"WQ",450,6750,0,"Luhua Landscape",""],
 [71008,"WQ",250,3750,0,"A Little Game",""],
 [71012,"WQ",500,7500,0,"Time and Wind",""],
 [71014,"WQ",100,1500,0,"The Ocean Pearl",""],
 [71016,"WQ",350,5250,0,"",""],
 [71018,"WQ",100,1500,0,"A Lone Ship In Guyun",""],
 [71020,"WQ",100,1500,0,"Pressing Deadlines",""],
 [71022,"WQ",250,3750,0,"No Restoring This Past Land of Beauty",""],
 [71036,"WQ",250,3750,0,"Valor's Afterglow",""],
 [71037,"WQ",200,3000,0,"Chasm Spelunkers",""],
 [71038,"WQ",250,3750,0,"Valor's Afterglow: Return by Sundown",""],
 [71039,"WQ",100,1500,0,"Valor's Afterglow: The Faint Light Remembered",""],
 [71040,"WQ",200,3000,0,"First Miasmic Contact",""],
 [71041,"WQ",200,3000,0,"Meeting New People... and Foiling Some Bandits",""],
 [71042,"WQ",350,5250,0,"The Heavenly Stone's Debris",""],
 [71043,"WQ",450,6750,0,"Perils in the Dark",""],
 [71044,"WQ",400,6000,0,"Surreptitious Seven-Star Seal Sundering",""],
 [71045,"WQ",350,5250,0,"Wherefore Did the Spiritstone Descend?",""],
 [71050,"WQ",150,2250,0,"Mycological Investigation in The Chasm",""],
 [71051,"WQ",250,3750,0,"Hydrological Investigation in The Chasm",""],
 [71052,"WQ",200,3000,0,"Paleontological Investigation in The Chasm",""],
 [71054,"WQ",250,3750,0,"Undetected Infiltration",""],
 [71055,"WQ",250,3750,0,"The Chasm's Bounty",""],
 [71057,"WQ",250,3750,0,"The Missing Miner",""],
 [71058,"WQ",200,3000,0,"Lost in a Foreign Land",""],
 [71059,"WQ",200,3000,0,"Lost in a Foreign Land: Seeking",""],
 [71061,"WQ",300,4500,0,"Dimming Mushroom's Call for Help",""],
 [71062,"WQ",300,4500,0,"A Company Vanishing Into the Deep",""],
 [71063,"WQ",250,3750,0,"A Cliff-Side Hero's Past",""],
 [71064,"WQ",350,5250,0,"The Millennial Mountains",""],
 [71066,"WQ",200,3000,0,"Stolen, by the Rightful Owner",""],
 [71074,"WQ",150,2250,0,"Says He Who Seeks Stone",""],
 [71096,"WQ",150,2250,0,"",""],
 [71097,"WQ",150,2250,0,"",""],
 [71098,"WQ",150,2250,0,"Garcia's Paean",""],
 [71099,"WQ",150,2250,0,"On the Stage, Behind the Stage",""],
 [71100,"WQ",450,6750,0,"",""],
 [71102,"WQ",200,3000,0,"Qiaoying of the Sacred Mountain",""],
 [71103,"WQ",350,5250,0,"",""],
 [71105,"WQ",200,3000,0,"",""],
 [71106,"WQ",300,4500,0,"Threefold Expectations",""],
 [71107,"WQ",200,3000,0,"A Wangshan Walk to Remember",""],
 [71108,"WQ",150,2250,0,"Scrolls and Sword Manuals of Guhua",""],
 [71109,"WQ",200,3000,0,"Shrouded Vale, Hidden Hero",""],
 [71110,"WQ",250,3750,0,"Our Chenyu Vale Trek",""],
 [71111,"WQ",200,3000,0,"Chili Con Cloudy",""],
 [71114,"WQ",150,2250,0,"",""],
 [71115,"WQ",350,5250,0,"Silently the Butterfly Crosses the Valley",""],
 [71116,"WQ",200,3000,0,"The Dealing Sands",""],
 [71127,"WQ",100,1500,0,"",""],
 [71162,"EQ",575,8625,0,"White Horse's Leisurely Journey",""],
 [71555,"WQ",300,4500,0,"And This Treasure Goes To...",""],
 [71800,"WQ",100,1500,0,"",""],
 [71802,"WQ",100,1500,0,"An Adeptal Summons",""],
 [71803,"WQ",200,3000,0,"The Adventurers' Guild's Affairs",""],
 [71804,"WQ",150,2250,0,"Necessary Procedures",""],
 [71805,"WQ",100,1500,0,"Words Worth Their Weight in Mora",""],
 [71807,"WQ",100,1500,0,"Changchang's Little Friend",""],
 [71808,"WQ",150,2250,0,"The Secret of Nantianmen",""],
 [71809,"WQ",150,2250,0,"An Ode to Yonder City",""],
 [71810,"WQ",150,2250,0,"Endless Research",""],
 [71813,"WQ",150,2250,0,"",""],
 [71814,"WQ",100,1500,0,"",""],
 [71829,"WQ",100,1500,0,"A Dish Beyond Mortal Ken",""],
 [71831,"WQ",150,2250,0,"",""],
 [72100,"WQ",500,7500,0,"Cleansing Defilement",""],
 [72106,"WQ",350,5250,0,"A Strange Story in Konda",""],
 [72107,"WQ",350,5250,0,"Sacrificial Offering",""],
 [72108,"WQ",250,3750,0,"Tanuki-Bayashi in the Forest",""],
 [72109,"WQ",500,7500,0,"",""],
 [72114,"WQ",400,6000,0,"Tatara Tales",""],
 [72115,"WQ",150,2250,0,"Tatara Tales: Priority Investigation",""],
 [72116,"WQ",150,2250,0,"Tatara Tales: Purification Device",""],
 [72117,"WQ",150,2250,0,"Tatara Tales: Data Collection",""],
 [72118,"WQ",150,2250,0,"Tatara Tales: Process Is Everything",""],
 [72119,"WQ",150,2250,0,"Tatara Tales: Functional Test",""],
 [72120,"WQ",200,3000,0,"Tatara Tales: Final Preparations",""],
 [72122,"WQ",350,5250,0,"Tatara Tales: The Last Act",""],
 [72123,"WQ",500,7500,0,"Sakura Arborism",""],
 [72124,"WQ",300,4500,0,"Dreams of Sword Art",""],
 [72129,"WQ",300,4500,0,"Orobashi's Legacy: Part I",""],
 [72130,"WQ",300,4500,0,"Orobashi's Legacy: Part II",""],
 [72131,"WQ",300,4500,0,"Orobashi's Legacy: Part III",""],
 [72132,"WQ",450,6750,0,"Orobashi's Legacy: Part V",""],
 [72133,"WQ",100,1500,0,"Orobashi's Legacy: Prologue",""],
 [72134,"WQ",100,1500,0,"Orobashi's Legacy: Part IV",""],
 [72138,"WQ",250,3750,0,"Treatment on the Island",""],
 [72140,"WQ",200,3000,0,"Gazing Three Thousand Miles Away",""],
 [72144,"WQ",200,3000,0,"Hiromi's Watch",""],
 [72145,"WQ",250,3750,0,"\"Eye of Watatsumi\"",""],
 [72146,"WQ",250,3750,0,"\"Fang of Watatsumi\"",""],
 [72147,"WQ",200,3000,0,"\"Fin of Watatsumi\"",""],
 [72148,"WQ",250,3750,0,"\"Tail of Watatsumi\"",""],
 [72149,"WQ",350,5250,0,"\"Heart of Watatsumi\"",""],
 [72150,"WQ",250,3750,0,"Divine Plant of the Depths",""],
 [72151,"WQ",300,4500,0,"Solitary Sea-Beast",""],
 [72153,"WQ",100,1500,0,"In Another Land",""],
 [72154,"WQ",200,3000,0,"\"The Seventh Samurai\"",""],
 [72155,"WQ",300,4500,0,"Seirai Stormchasers: Part I",""],
 [72156,"WQ",250,3750,0,"Seirai Stormchasers: Part II",""],
 [72157,"WQ",300,4500,0,"Seirai Stormchasers: Part III",""],
 [72158,"WQ",350,5250,0,"Seirai Stormchasers: Part IV",""],
 [72161,"WQ",300,4500,0,"Fate of a Fighter",""],
 [72162,"WQ",400,6000,0,"Relics of Seirai",""],
 [72163,"WQ",200,3000,0,"Reminiscence of Seirai",""],
 [72164,"WQ",100,1500,0,"Neko Is a Cat: Shrine Cleanup",""],
 [72166,"WQ",450,6750,0,"Octave of the Maushiro",""],
 [72167,"WQ",450,6750,0,"A Particularly Particular Author",""],
 [72168,"WQ",150,2250,0,"Gourmet Supremos, Assemble!",""],
 [72169,"WQ",150,2250,0,"The Gourmet Supremos: The Seashore Strider",""],
 [72170,"WQ",100,1500,0,"The Gourmet Supremos: The Deep Divers",""],
 [72171,"WQ",100,1500,0,"The Gourmet Supremos: Of Shrines and Sakura",""],
 [72172,"WQ",350,5250,0,"The Sea of Fog and the Rite of the Trees",""],
 [72173,"WQ",350,5250,0,"The Sun-Wheel and Mt. Kanna",""],
 [72175,"WQ",150,2250,0,"The Saga of Mr. Forgetful",""],
 [72176,"WQ",150,2250,0,"Temaria Game",""],
 [72177,"WQ",300,4500,0,"The Subterranean Trials of Drake and Serpent",""],
 [72184,"WQ",100,1500,0,"Pizza From Another Land",""],
 [72185,"WQ",100,1500,0,"Pizza From Another Land",""],
 [72196,"WQ",300,4500,0,"Fate of a Fighter",""],
 [72199,"WQ",500,7500,0,"The Farmer's Treasure",""],
 [72200,"WQ",400,6000,0,"",""],
 [72209,"WQ",100,1500,0,"Neko Is a Cat: Wooden Shelf",""],
 [72210,"WQ",200,3000,0,"Neko Is a Cat: The Children",""],
 [72211,"WQ",150,2250,0,"Neko Is a Cat: Shrine Recipe",""],
 [72212,"WQ",150,2250,0,"Neko Is a Cat: Cat and Stone",""],
 [72213,"WQ",100,1500,0,"Neko Is a Cat: Stone Human's Troubles",""],
 [72214,"WQ",100,1500,0,"Neko Is a Cat: Shrine Canteen",""],
 [72215,"WQ",100,1500,0,"Neko Is a Cat: Ding-a-Ling Metal Ball",""],
 [72216,"WQ",100,1500,0,"Neko Is a Cat: A \"Good Turn\" Comes Late",""],
 [72232,"WQ",200,3000,0,"Clean House",""],
 [72233,"WQ",200,3000,0,"The Still Water's Flow",""],
 [72235,"WQ",150,2250,0,"Collection of Dragons and Snakes",""],
 [72236,"WQ",200,3000,0,"Tricolor File",""],
 [72237,"WQ",300,4500,0,"Antigonus",""],
 [72239,"WQ",200,3000,0,"Lotus Eater",""],
 [72240,"WQ",200,3000,0,"Date's Challenge",""],
 [72241,"WQ",250,3750,0,"Hyperion's Dirge",""],
 [72242,"WQ",200,3000,0,"The Entrance to Tokoyo",""],
 [72244,"WQ",250,3750,0,"The Phaethons' Syrtos",""],
 [72263,"WQ",350,5250,0,"Shuumatsuban Operations",""],
 [72265,"WQ",250,3750,0,"The Replacement's Secret",""],
 [72266,"WQ",400,6000,0,"Where the Dandelions Find Rest",""],
 [72275,"WQ",350,5250,0,"The Three Great Martial Trials",""],
 [72286,"WQ",200,3000,0,"\"Outlander Brigade!\"",""],
 [72287,"WQ",300,4500,0,"Mushounin",""],
 [72800,"WQ",100,1500,0,"The Gourmet Supremos: On the Road",""],
 [72801,"WQ",100,1500,0,"International Travel Log",""],
 [72802,"WQ",100,1500,0,"Home Lies Over the Ocean",""],
 [72803,"WQ",100,1500,0,"O Archon, Have I Done Right?",""],
 [72804,"WQ",100,1500,0,"Battle of Revenge",""],
 [72806,"WQ",100,1500,0,"Yae Publishing House's Invitation",""],
 [72807,"WQ",100,1500,0,"Chisato's Letter",""],
 [72808,"WQ",100,1500,0,"",""],
 [72809,"WQ",100,1500,0,"The Ritou Road",""],
 [72812,"WQ",100,1500,0,"Storytelling Method",""],
 [72813,"WQ",100,1500,0,"Fertilizer... Salesperson?",""],
 [73000,"WQ",200,3000,0,"",""],
 [73001,"WQ",250,3750,0,"",""],
 [73002,"WQ",400,6000,0,"",""],
 [73003,"WQ",400,6000,0,"",""],
 [73013,"WQ",300,4500,0,"",""],
 [73014,"WQ",300,4500,0,"",""],
 [73015,"WQ",300,4500,0,"",""],
 [73016,"WQ",350,5250,0,"",""],
 [73017,"WQ",250,3750,0,"",""],
 [73018,"WQ",400,6000,0,"",""],
 [73019,"WQ",150,2250,0,"",""],
 [73020,"WQ",350,5250,0,"",""],
 [73021,"WQ",200,3000,0,"",""],
 [73022,"WQ",200,3000,0,"",""],
 [73023,"WQ",250,3750,0,"A Short Encounter with a Rare Bird",""],
 [73025,"WQ",400,6000,0,"",""],
 [73026,"WQ",350,5250,0,"",""],
 [73027,"WQ",300,4500,0,"",""],
 [73028,"WQ",250,3750,0,"",""],
 [73029,"WQ",250,3750,0,"",""],
 [73031,"WQ",150,2250,0,"",""],
 [73032,"WQ",250,3750,0,"",""],
 [73033,"WQ",100,1500,0,"",""],
 [73034,"WQ",150,2250,0,"",""],
 [73035,"WQ",350,5250,0,"",""],
 [73036,"WQ",500,7500,0,"",""],
 [73037,"WQ",400,6000,0,"",""],
 [73038,"WQ",100,1500,0,"",""],
 [73039,"WQ",150,2250,0,"",""],
 [73040,"WQ",150,2250,0,"",""],
 [73041,"WQ",150,2250,0,"",""],
 [73042,"WQ",150,2250,0,"",""],
 [73043,"WQ",100,1500,0,"",""],
 [73049,"WQ",400,6000,0,"The Foolish Fatuus",""],
 [73052,"WQ",350,5250,0,"Lost in the Sands",""],
 [73053,"WQ",350,5250,0,"An Introduction to Indoor Archaeology",""],
 [73054,"WQ",500,7500,0,"The Secret of Al-Ahmar",""],
 [73055,"WQ",450,6750,0,"Dreams Beneath the Searing Sand",""],
 [73056,"WQ",250,3750,0,"",""],
 [73057,"WQ",200,3000,0,"",""],
 [73058,"WQ",200,3000,0,"",""],
 [73059,"WQ",100,1500,0,"",""],
 [73061,"WQ",300,4500,0,"",""],
 [73062,"WQ",350,5250,0,"",""],
 [73063,"WQ",300,4500,0,"",""],
 [73066,"WQ",400,6000,0,"",""],
 [73067,"WQ",200,3000,0,"Courage Is in the Heart",""],
 [73069,"WQ",350,5250,0,"",""],
 [73070,"WQ",350,5250,0,"",""],
 [73071,"WQ",100,1500,0,"",""],
 [73073,"WQ",300,4500,0,"",""],
 [73074,"WQ",350,5250,0,"",""],
 [73075,"WQ",100,1500,0,"",""],
 [73076,"WQ",300,4500,0,"",""],
 [73077,"WQ",200,3000,0,"Legends of the Stone Lock",""],
 [73080,"WQ",150,2250,0,"",""],
 [73083,"WQ",500,7500,0,"Dual Evidence",""],
 [73084,"WQ",400,6000,0,"Afratu's Dilemma",""],
 [73103,"WQ",400,6000,0,"Dune-Entombed Fecundity: Part III",""],
 [73104,"WQ",150,2250,0,"Cost-Effective Hook",""],
 [73105,"WQ",150,2250,0,"The Path of Papers",""],
 [73109,"WQ",150,2250,0,"For a Dream I Tarry",""],
 [73110,"WQ",100,1500,0,"Soheil's Wish",""],
 [73185,"WQ",150,2250,0,"Even Beasts Stumble",""],
 [73186,"WQ",450,6750,0,"Dune-Entombed Fecundity: Part I",""],
 [73187,"WQ",450,6750,0,"Dune-Entombed Fecundity: Part II",""],
 [73189,"WQ",300,4500,0,"Invisible Barrier",""],
 [73190,"WQ",350,5250,0,"Hidden Mercenaries",""],
 [73191,"WQ",300,4500,0,"Desert's Remembrance",""],
 [73193,"WQ",200,3000,0,"The Exile: Sprouting",""],
 [73203,"WQ",200,3000,0,"The Exile: Blooming",""],
 [73204,"WQ",350,5250,0,"A Gifted Rose: Prickly as Thorns",""],
 [73205,"WQ",200,3000,0,"A Gifted Rose: Long Day Ahead",""],
 [73206,"WQ",200,3000,0,"A Gifted Rose: Can Stones Bloom",""],
 [73207,"WQ",200,3000,0,"A Gifted Rose: Ballad of Days Gone By",""],
 [73209,"WQ",200,3000,0,"A Gifted Rose: Some People Never Fade Away",""],
 [73212,"WQ",250,3750,0,"Behold, the Sign Comes Like A Thief...",""],
 [73219,"WQ",400,6000,0,"The Temple Where Sand Flows Like Tears",""],
 [73220,"WQ",150,2250,0,"The Eternal Dream, Ever Lush",""],
 [73224,"WQ",200,3000,0,"",""],
 [73225,"WQ",400,6000,0,"For Her Judgment Reaches to the Skies...",""],
 [73229,"WQ",100,1500,0,"",""],
 [73231,"WQ",350,5250,0,"Asipattravana Itihasa",""],
 [73232,"WQ",500,7500,0,"The Hymn of Tir Yazad",""],
 [73233,"WQ",150,2250,0,"Blooming Sands",""],
 [73235,"WQ",400,6000,0,"Awakening's Real Sound",""],
 [73238,"WQ",250,3750,0,"The Splendorous Sky That Day",""],
 [73239,"WQ",100,1500,0,"Sprouting Seedlings",""],
 [73244,"WQ",250,3750,0,"Rejoice With Me, for What Was Lost Is Now Found",""],
 [73251,"WQ",500,7500,0,"As the Khvarena's Light Shows",""],
 [73253,"WQ",100,1500,0,"As the Khvarena's Light Shows: Samudaya",""],
 [73254,"WQ",100,1500,0,"As the Khvarena's Light Shows: Dukkha",""],
 [73256,"WQ",500,7500,0,"As the Khvarena's Light Shows: Nirodha",""],
 [73257,"WQ",350,5250,0,"The Hymn of Tir Yazad",""],
 [73263,"WQ",100,1500,0,"",""],
 [73264,"WQ",300,4500,0,"Make Bright the Arrows, Gather the Shields...",""],
 [73267,"WQ",150,2250,0,"Join the Eremites and Embrace a Wonderful New Life!",""],
 [73272,"WQ",200,3000,0,"",""],
 [73274,"WQ",200,3000,0,"",""],
 [73275,"WQ",100,1500,0,"",""],
 [73279,"WQ",200,3000,0,"Tadhla the Falcon",""],
 [73281,"WQ",350,5250,0,"\"The Falcon's Hunt\"",""],
 [73282,"WQ",250,3750,0,"The Fallen Falcon",""],
 [73285,"WQ",200,3000,0,"Monumental Study",""],
 [73287,"WQ",200,3000,0,"Wisdom Has Built Her House, She Has Hewn Out Her Seven Pillars",""],
 [73294,"WQ",200,3000,0,"An Artist Adrift",""],
 [73295,"WQ",200,3000,0,"An Artist Adrift",""],
 [73296,"WQ",200,3000,0,"An Artist Adrift",""],
 [73305,"WQ",300,4500,0,"Memories of Gurabad",""],
 [73307,"WQ",350,5250,0,"Pale Fire",""],
 [73319,"WQ",200,3000,0,"Lightcall Resonance",""],
 [73322,"WQ",150,2250,0,"",""],
 [73329,"WQ",150,2250,0,"Search for the Lost Monument Fragments",""],
 [73330,"WQ",300,4500,0,"Investigate the Fatui Camps Marked by Sosi",""],
 [73348,"WQ",150,2250,0,"Purbiruni's Commandment",""],
 [73350,"WQ",150,2250,0,"Recollections of a Fontainian",""],
 [73502,"WQ",150,2250,0,"",""],
 [73503,"WQ",100,1500,0,"Treasure of Wisdom: A New Plan",""],
 [73800,"WQ",150,2250,0,"Gourmet Supremos: Within Our Duties",""],
 [73801,"WQ",150,2250,0,"The Price",""],
 [73802,"WQ",100,1500,0,"",""],
 [73803,"WQ",150,2250,0,"Garcia's Paean: A Gift of Compatibility",""],
 [74000,"WQ",200,3000,0,"Upon a Flowery Field of Grass",""],
 [74001,"WQ",450,6750,0,"The Narzissenkreuz Adventure",""],
 [74002,"WQ",450,6750,0,"The Story of \"the Princess\" and \"the Adventure Team\"",""],
 [74003,"WQ",450,6750,0,"Ann's Story",""],
 [74004,"WQ",250,3750,0,"Mary-Ann's Story",""],
 [74005,"WQ",400,6000,0,"The Illusion's Finishings",""],
 [74006,"WQ",500,7500,0,"There Will Come Soft Rains",""],
 [74007,"WQ",450,6750,0,"Limner, Dreamer, and Robotic Dog",""],
 [74008,"WQ",350,5250,0,"Aqueous Tidemarks",""],
 [74009,"WQ",200,3000,0,"A Fontainian Message",""],
 [74010,"WQ",100,1500,0,"",""],
 [74011,"WQ",400,6000,0,"Book of Esoteric Revelations",""],
 [74012,"WQ",300,4500,0,"In Search of Lost Time: West",""],
 [74014,"WQ",250,3750,0,"In Search of Lost Time: South",""],
 [74015,"WQ",150,2250,0,"Good Stuff, but Terrible Taste",""],
 [74018,"WQ",350,5250,0,"Villains",""],
 [74019,"WQ",150,2250,0,"Good Stuff, but Terrible Taste",""],
 [74020,"WQ",150,2250,0,"Good Stuff, but Terrible Taste",""],
 [74021,"WQ",150,2250,0,"Good Stuff, but Terrible Taste",""],
 [74022,"WQ",150,2250,0,"Good Stuff, but Terrible Taste",""],
 [74023,"WQ",150,2250,0,"Good Stuff, but Terrible Taste — Continued",""],
 [74024,"WQ",150,2250,0,"",""],
 [74025,"WQ",300,4500,0,"Game of the Rich",""],
 [74026,"WQ",400,6000,0,"An Eye for an Eye",""],
 [74028,"WQ",150,2250,0,"Hereafter...",""],
 [74029,"WQ",150,2250,0,"",""],
 [74030,"WQ",200,3000,0,"Scenes from Life in Meropide: Dead End",""],
 [74031,"WQ",150,2250,0,"Scenes from Life in Meropide: Fists of Fury",""],
 [74032,"WQ",100,1500,0,"Scenes from Life in Meropide: Treat the Symptoms",""],
 [74033,"WQ",200,3000,0,"Scenes from Life in Meropide: Safe Operation",""],
 [74034,"WQ",150,2250,0,"A Certain Notice",""],
 [74035,"WQ",150,2250,0,"A Certain Trifle",""],
 [74036,"WQ",150,2250,0,"A Certain Stamp",""],
 [74037,"WQ",150,2250,0,"The Fountain Flows Again",""],
 [74038,"WQ",250,3750,0,"Echoes of the Ancient World",""],
 [74039,"WQ",300,4500,0,"\"Hey, This Isn't Pumpkin Soup...\"",""],
 [74040,"WQ",300,4500,0,"The Lone Phantom Sail",""],
 [74041,"WQ",250,3750,0,"In Search of Lost Time",""],
 [74042,"WQ",150,2250,0,"",""],
 [74044,"WQ",100,1500,0,"",""],
 [74049,"WQ",150,2250,0,"Were It So Easy",""],
 [74051,"WQ",150,2250,0,"",""],
 [74053,"WQ",500,7500,0,"Fontaine Research Institute, Stagnating in the Rubble",""],
 [74054,"WQ",250,3750,0,"In Search of Lost Time: North",""],
 [74056,"WQ",200,3000,0,"Unfinished Story",""],
 [74058,"WQ",150,2250,0,"Strange Stone Chronicle",""],
 [74059,"WQ",100,1500,0,"Strange Stone Chronicle",""],
 [74060,"WQ",400,6000,0,"Both Brains and Brawn",""],
 [74061,"WQ",100,1500,0,"Scenes from Life in Meropide: A Raw Deal",""],
 [74062,"WQ",100,1500,0,"Scenes from Life in Meropide: Chit-Chat",""],
 [74063,"WQ",150,2250,0,"Scenes from Life in Meropide: Unfinished Task",""],
 [74064,"WQ",200,3000,0,"Scenes from Life in Meropide: Every Debt has a Creditor",""],
 [74065,"WQ",200,3000,0,"Scenes from Life in Meropide: Visible Hands",""],
 [74066,"WQ",150,2250,0,"Scenes from Life in Meropide: The Art of Negotiation",""],
 [74067,"WQ",200,3000,0,"Scenes from Life in Meropide: Memories",""],
 [74068,"WQ",100,1500,0,"Scenes from Life in Meropide: An Actor's Training",""],
 [74072,"WQ",500,7500,0,"Search in the Algae Sea",""],
 [74076,"WQ",400,6000,0,"Thalia and Melpomene",""],
 [74077,"WQ",450,6750,0,"Savior's Wake",""],
 [74078,"WQ",250,3750,0,"Rowboat's Wake",""],
 [74081,"WQ",300,4500,0,"Treacherous Light of the Depths",""],
 [74082,"WQ",350,5250,0,"Foggy Forest Path",""],
 [74083,"WQ",250,3750,0,"Wilting Weeping Willow",""],
 [74084,"WQ",250,3750,0,"Furious Mouth of the Spring",""],
 [74087,"WQ",150,2250,0,"Go to the Institute Dormitories and retrieve the Anchor",""],
 [74088,"WQ",200,3000,0,"Go to the Institute of Clockwork Applications and retrieve the Anchor",""],
 [74091,"WQ",250,3750,0,"Our Purpose Is in Another Canal",""],
 [74095,"WQ",150,2250,0,"",""],
 [74096,"WQ",150,2250,0,"",""],
 [74104,"WQ",400,6000,0,"Road to the Singularity",""],
 [74113,"WQ",300,4500,0,"Vagrants and Scamps",""],
 [74114,"WQ",150,2250,0,"",""],
 [74115,"WQ",250,3750,0,"The Red and the Black",""],
 [74116,"WQ",400,6000,0,"Questions and Answers",""],
 [74118,"WQ",150,2250,0,"Where His Life Lies",""],
 [74120,"WQ",150,2250,0,"The Final Question",""],
 [74121,"WQ",200,3000,0,"Truly Mouthwatering!",""],
 [74127,"WQ",150,2250,0,"A Letter",""],
 [74131,"WQ",300,4500,0,"An Expected Plan",""],
 [74136,"WQ",300,4500,0,"An Expected Lie",""],
 [74140,"WQ",300,4500,0,"Through the Looking Glass",""],
 [74141,"WQ",250,3750,0,"Pursuit",""],
 [74142,"WQ",250,3750,0,"Pursuit",""],
 [74144,"WQ",300,4500,0,"Free Verse",""],
 [74149,"WQ",150,2250,0,"Leroy: Dying Flash",""],
 [74150,"WQ",150,2250,0,"Leroy: Firing Squad",""],
 [74151,"WQ",150,2250,0,"Leroy: Under Guard",""],
 [74153,"WQ",200,3000,0,"Leroy: High Noon",""],
 [74154,"WQ",150,2250,0,"Leroy: Hangman's Noose",""],
 [74156,"WQ",150,2250,0,"Leroy: Queen of the Night's Aria",""],
 [74157,"WQ",100,1500,0,"Leroy: Beautiful Friends",""],
 [74164,"WQ",200,3000,0,"Wish-Fulfilling Treasure Hunt",""],
 [74165,"WQ",200,3000,0,"Waking from the Great Dream",""],
 [74170,"WQ",150,2250,0,"",""],
 [74178,"WQ",200,3000,0,"Impromptu Poem of the Crimson Dawn",""],
 [74182,"WQ",350,5250,0,"",""],
 [74183,"WQ",250,3750,0,"The Last Day of Remuria",""],
 [74184,"WQ",200,3000,0,"The Shadow Over Petrichor",""],
 [74185,"WQ",100,1500,0,"For Yesterday and Tomorrow",""],
 [74194,"WQ",300,4500,0,"Gradus ad Capitolium",""],
 [74195,"WQ",250,3750,0,"Underwater Nocturne",""],
 [74196,"WQ",350,5250,0,"Fortune Plango Vulnera",""],
 [74216,"WQ",150,2250,0,"Latecoming Homecoming",""],
 [74217,"WQ",150,2250,0,"Daydreams Beyond Space and Time",""],
 [74228,"WQ",200,3000,0,"A Gift From the Sea Spirits",""],
 [74667,"WQ",150,2250,0,"",""],
 [74800,"WQ",150,2250,0,"Danger Lurks Everywhere in Fontaine",""],
 [75000,"WQ",150,2250,0,"",""],
 [75001,"WQ",400,6000,0,"Beneath the Crystal Rock",""],
 [75002,"WQ",450,6750,0,"Revelations from the Past",""],
 [75004,"WQ",350,5250,0,"Peace to the Slumbering",""],
 [75005,"WQ",250,3750,0,"To the Night, What is the Night's",""],
 [75006,"WQ",250,3750,0,"Tracer No Tracing",""],
 [75009,"WQ",200,3000,0,"Treasures and Collectors",""],
 [75010,"WQ",150,2250,0,"Special Friends",""],
 [75011,"WQ",300,4500,0,"Seeker No Finding",""],
 [75014,"WQ",250,3750,0,"Beat the Clock: 24 Hours",""],
 [75015,"WQ",150,2250,0,"Feeling Like Fish Today!",""],
 [75017,"WQ",450,6750,0,"Open Your Heart to Me",""],
 [75018,"WQ",200,3000,0,"Sauro-Vet's Dilemma",""],
 [75019,"WQ",200,3000,0,"Rite of the Bold",""],
 [75020,"WQ",300,4500,0,"Ripe For Trouble",""],
 [75021,"WQ",150,2250,0,"To Wish Upon a Star",""],
 [75022,"WQ",150,2250,0,"Lies and Promises",""],
 [75023,"WQ",150,2250,0,"Lights, Kamera, Action!",""],
 [75024,"WQ",200,3000,0,"A Saurian Lover's Ordinary Days",""],
 [75025,"WQ",150,2250,0,"Tepetlisaurus Hide-and-Seek",""],
 [75028,"WQ",200,3000,0,"Weighty Wings",""],
 [75029,"WQ",200,3000,0,"Charge Forward! Go, Go, Go!",""],
 [75030,"WQ",250,3750,0,"Molting Season",""],
 [75032,"WQ",200,3000,0,"A Saurian Returns to the Nest",""],
 [75033,"WQ",200,3000,0,"Every Aspect of a Warrior",""],
 [75034,"WQ",250,3750,0,"The Case of the Crafting Bench",""],
 [75035,"WQ",150,2250,0,"Gifts and Gifts in Return",""],
 [75036,"WQ",200,3000,0,"Waiting For Seeds to Sprout",""],
 [75048,"WQ",350,5250,0,"Vaulting the Wall of Morning Mist",""],
 [75064,"WQ",200,3000,0,"Dancin' in the Moonlight",""],
 [75069,"WQ",150,2250,0,"Twisted Extension",""],
 [75070,"WQ",200,3000,0,"Come Fly With Me",""],
 [75071,"WQ",300,4500,0,"Stand by Me",""],
 [75076,"WQ",450,6750,0,"The Mystery of Tecoloapan Beach",""],
 [75079,"WQ",200,3000,0,"Incidents Are Ever Sudden",""],
 [75086,"WQ",200,3000,0,"An Air Race and an Alibi",""],
 [75087,"WQ",250,3750,0,"Farewell, Final Saurus Cracker",""],
 [75091,"WQ",100,1500,0,"",""],
 [75094,"WQ",300,4500,0,"The Lone Isle Named Night",""],
 [75104,"WQ",300,4500,0,"Stride on Rainbows, Split the Waves",""],
 [75107,"WQ",250,3750,0,"Stones, Coconuts, and Saurian Traffickers",""],
 [75108,"WQ",200,3000,0,"Friends of Fire and Water",""],
 [75129,"WQ",250,3750,0,"",""],
 [75132,"WQ",450,6750,0,"",""],
 [75133,"WQ",150,2250,0,"Adventure in the Land of Mists",""],
 [75134,"WQ",400,6000,0,"Palace of the Vision Serpent",""],
 [75135,"WQ",150,2250,0,"To the Sky-Road",""],
 [75136,"WQ",400,6000,0,"The Other Side of the Sky",""],
 [75137,"WQ",250,3750,0,"Moment of Awakening",""],
 [75138,"WQ",100,1500,0,"The Chosen One's Promise",""],
 [75146,"WQ",250,3750,0,"A Brief History of Rocks",""],
 [75147,"WQ",250,3750,0,"Investigator of Ancient Ruins",""],
 [75148,"WQ",300,4500,0,"Nahuatzin's Leap",""],
 [75149,"WQ",350,5250,0,"The Frozen, Rekindling Land",""],
 [75150,"WQ",350,5250,0,"In Search of a Hidden Heart",""],
 [75151,"WQ",400,6000,0,"An Omen of Annihilation and the Final Entreaty",""],
 [75156,"WQ",300,4500,0,"",""],
 [75176,"WQ",200,3000,0,"The End of the Road",""],
 [75177,"WQ",150,2250,0,"Someday, We All Must Walk Alone",""],
 [75178,"WQ",200,3000,0,"Is \"Intensity\" Really the Key?",""],
 [75197,"WQ",450,6750,0,"The Festering Fang",""],
 [75212,"WQ",350,5250,0,"Traces of Chroma",""],
 [75230,"WQ",450,6750,0,"The Last Survivor of Tenochtzitoc",""],
 [75232,"WQ",250,3750,0,"Dreamy Paititi",""],
 [75233,"WQ",300,4500,0,"Shine On, Pipilpan Idol!",""],
 [75246,"WQ",150,2250,0,"Encounters Always Happen on a Holiday",""],
 [75247,"WQ",150,2250,0,"All Good Reunions Follow a Search",""],
 [75650,"WQ",150,2250,0,"Toward Red-Hot Adventure!",""],
 [76000,"WQ",300,4500,0,"Priorities First",""],
 [76001,"WQ",250,3750,0,"The Bell of Mourning Echoes",""],
 [76003,"WQ",450,6750,0,"The Shoemaker's Children Go Barefoot",""],
 [76004,"WQ",350,5250,0,"Team Rigor, or Team Intuition?",""],
 [76005,"WQ",300,4500,0,"For a Green Island...",""],
 [76007,"WQ",300,4500,0,"The Stress of Changing Careers",""],
 [76009,"WQ",200,3000,0,"The Tale of the Gate Stone",""],
 [76010,"WQ",200,3000,0,"Gift of the Mirage",""],
 [76011,"WQ",450,6750,0,"Echoes of an Unfinished Past",""],
 [76014,"WQ",350,5250,0,"The Mirrors, the Maze, and the Tsar",""],
 [76016,"WQ",400,6000,0,"The Tale-Telling Heart",""],
 [76018,"WQ",300,4500,0,"Drifting Toward a Promised Sky",""],
 [76020,"WQ",300,4500,0,"Whisper Beneath the Waves",""],
 [76023,"WQ",250,3750,0,"The Power of Research",""],
 [76024,"WQ",300,4500,0,"Friends of Moleyvalley",""],
 [76026,"WQ",250,3750,0,"Blues of the Old World",""],
 [76027,"WQ",250,3750,0,"Crimson Cleansing",""],
 [76028,"WQ",100,1500,0,"Colors Out of Space",""],
 [76033,"WQ",150,2250,0,"The Chef's Tale",""],
 [76042,"WQ",150,2250,0,"The Haunted Pirate Shipwreck",""],
 [76043,"WQ",150,2250,0,"The Disturbance Caused by Theft",""],
 [76044,"WQ",150,2250,0,"The Vanishing Bounty Target",""],
 [76062,"WQ",350,5250,0,"Visitors From the Stars",""],
 [76074,"WQ",350,5250,0,"Echoes of a Forsaken Song",""],
 [76076,"WQ",150,2250,0,"Lightkeepers' Oath",""],
 [76077,"WQ",150,2250,0,"The Man Who Once Lied",""],
 [76090,"WQ",350,5250,0,"To Turn Each Sin Against the Sinner",""],
 [76093,"WQ",250,3750,0,"Wind-Stirred Ripples",""],
 [76095,"WQ",500,7500,0,"A Day the Grand Temple Inscribed with Ages",""],
 [76096,"WQ",400,6000,0,"The Final Judgment",""],
 [76098,"WQ",450,6750,0,"Return to Sender",""],
 [76099,"WQ",350,5250,0,"Tower of Inversion",""],
 [76100,"WQ",450,6750,0,"When War Songs Rise",""],
 [76101,"WQ",350,5250,0,"The Last Night, the First Light",""],
 [76110,"WQ",300,4500,0,"The Raven's Legacy",""],
 [76114,"WQ",150,2250,0,"The Suspicious Hermit",""],
 [76115,"WQ",150,2250,0,"The Dust Settles",""],
 [76117,"WQ",150,2250,0,"They Who Abandoned the Past",""],
 [76127,"WQ",300,4500,0,"Pioneers",""],
 [76131,"WQ",300,4500,0,"Project Moongazer",""],
 [76132,"WQ",300,4500,0,"Pioneers",""],
 [76133,"WQ",400,6000,0,"Visitors From the Stars",""],
 [76142,"WQ",250,3750,0,"Reverberation of Heroic Spirits",""],
 [76143,"WQ",300,4500,0,"Project Moongazer",""],
 [76148,"WQ",400,6000,0,"Lion's Celerity",""],
 [76170,"WQ",150,2250,0,"Flora Investigation Special Lecture",""],
 [76171,"WQ",150,2250,0,"Mineral Investigation Special Lecture",""],
 [76172,"WQ",150,2250,0,"Fauna Investigation Special Lecture",""],
 [76177,"WQ",250,3750,0,"Beneath the Lunar Sea",""],
 [76189,"WQ",150,2250,0,"Animal Research: Chic Badgers",""],
 [76190,"WQ",150,2250,0,"Animal Research: Golden Loaches",""],
 [76191,"WQ",150,2250,0,"Animal Research: Capybaras",""],
 [76192,"WQ",150,2250,0,"Animal Research: Frostfin Whales",""],
 [76193,"WQ",150,2250,0,"Special Research: Melusine?",""],
 [76194,"WQ",150,2250,0,"Mineral Research: Rainbowdrop Crystals",""],
 [76195,"WQ",150,2250,0,"Mineral Research: Pine Amber",""],
 [76196,"WQ",150,2250,0,"Mineral Research: Moonfall Silver",""],
 [76197,"WQ",150,2250,0,"Mineral Research: Icy Pebbles",""],
 [76198,"WQ",150,2250,0,"Plant Research: Winter Icelea",""],
 [76199,"WQ",150,2250,0,"Plant Research: Frostlamp Flowers",""],
 [76200,"WQ",150,2250,0,"Plant Research: Twinleaf Pitcher Plants",""],
 [76201,"WQ",150,2250,0,"Plant Research: Nocturnal Blossoms",""],
 [76210,"WQ",200,3000,0,"Submerged Dragon, Soaring Phoenix",""],
 [76650,"WQ",150,2250,0,"Blessings of the Frost Moon",""],
 [76651,"WQ",150,2250,0,"To the Lighthouse",""],
 [76652,"WQ",150,2250,0,"Problem-Sorting Robot",""],
 [76655,"WQ",150,2250,0,"The Sun Rises Once More",""],
 [76660,"WQ",150,2250,0,"Venture Towards the Moonlight",""],
 [76671,"WQ",150,2250,0,"The Moonlit Watcher",""],
 [76672,"WQ",150,2250,0,"The Moonlit Watcher",""],
 [76673,"WQ",150,2250,0,"Witch's Lodge",""],
 [76674,"WQ",150,2250,0,"Witch's Chatter",""],
 [76675,"WQ",150,2250,0,"On This Intoxicating Night",""],
 [76677,"WQ",150,2250,0,"Like Seeds on the Wind",""],
 [76681,"WQ",350,5250,0,"Origin of the Sequence",""],
 [77000,"WQ",150,2250,0,"Variations on Belyi and Chernyi",""],
 [77105,"WQ",250,3750,0,"The Sun's Gilded Apple",""],
 [77118,"WQ",250,3750,0,"",""],
 [77125,"WQ",250,3750,0,"Small Jack Frost, Big Problems",""],
 [77129,"WQ",250,3750,0,"A Great Heart Fettered by Slender Chains",""],
 [77130,"WQ",150,2250,0,"Like a Labyrinth Imprisons Her Servants",""],
 [77131,"WQ",250,3750,0,"House of the Soulless",""],
 [77132,"WQ",150,2250,0,"The Soft Song She Sang",""],
 [77134,"WQ",200,3000,0,"",""],
 [77137,"WQ",150,2250,0,"Like a Land Where the Tide’s Song Whispers",""],
 [77140,"WQ",250,3750,0,"",""],
 [77141,"WQ",250,3750,0,"",""],
 [77142,"WQ",250,3750,0,"Burn the Storehouses and the Stables",""],
 [77143,"WQ",250,3750,0,"Disputes Without Honor and Humanity",""],
 [77144,"WQ",150,2250,0,"Awaiting the Dawn",""],
 [77163,"WQ",150,2250,0,"The Tides Echo Themselves",""],
 [77165,"WQ",150,2250,0,"",""],
 [77168,"WQ",150,2250,0,"",""],
 [77169,"WQ",150,2250,0,"",""],
 [77187,"WQ",150,2250,0,"Like a Land Where the Tide's Song Surrounds",""],
 [77192,"WQ",250,3750,0,"",""],
 [77194,"WQ",150,2250,0,"",""],
 [77195,"WQ",100,1500,0,"The Shooting Range and the Deep Shadow Realm",""],
 [77202,"WQ",150,2250,0,"For an Ice Mirror Fragment",""],
 [77204,"WQ",150,2250,0,"Atop the Floating Snow",""],
 [77205,"WQ",250,3750,0,"",""],
 [77209,"WQ",250,3750,0,"Ever Beneath the Waves",""],
 [77210,"WQ",200,3000,0,"The Sunken Ship Sailed Past, Ringing No Bells",""],
 [77211,"WQ",100,1500,0,"In the Tranquility of Cycles",""],
 [77226,"WQ",150,2250,0,"",""],
 [77233,"WQ",150,2250,0,"Simple Chores",""],
 [77234,"WQ",150,2250,0,"",""],
 [77241,"WQ",150,2250,0,"",""],
 [77251,"WQ",150,2250,0,"",""],
 [77259,"WQ",150,2250,0,"",""],
 [77260,"WQ",150,2250,0,"",""],
 [77261,"WQ",150,2250,0,"",""],
 [77262,"WQ",150,2250,0,"",""],
 [77263,"WQ",150,2250,0,"",""],
 [77264,"WQ",150,2250,0,"",""],
 [77500,"WQ",150,2250,0,"Childhood Happiness",""],
 [77650,"WQ",150,2250,0,"Hunter on the Snowfields",""],
 [77651,"WQ",150,2250,0,"A Thread of Dawn-Light",""],
 [77652,"WQ",150,2250,0,"Many Hands Make Light Work",""],
 [77653,"WQ",150,2250,0,"Remnants of the Shadow Realm",""],
 [77654,"WQ",150,2250,0,"Remnants of the Shadow Realm",""],
 [77655,"WQ",150,2250,0,"Remnants of the Shadow Realm",""],
 [77656,"WQ",150,2250,0,"Daybreak After the Snow",""],
 [77670,"WQ",150,2250,0,"Newcomers in the Snow",""],
 [77671,"WQ",150,2250,0,"One Yet to Take a Bow",""],
 [77672,"WQ",150,2250,0,"The Unbowed One's Gratitude",""],
 [77676,"WQ",150,2250,0,"Another Horizon of Adventure",""],
 [77677,"WQ",150,2250,0,"",""],
 [77678,"WQ",150,2250,0,"",""],
 [79000,"WQ",350,5250,0,"They Who Hear the Sea",""],
 [79001,"WQ",250,3750,0,"The Winding Homeward Way",""],
 [79002,"WQ",400,6000,0,"Who Wields the Wild Wind?",""],
 [79003,"WQ",300,4500,0,"From Outer Lands",""],
 [79004,"WQ",350,5250,0,"The Other Side of Isle and Sea",""],
 [79005,"WQ",300,4500,0,"A Trip Through Fog and Wind",""],
 [79013,"WQ",400,6000,0,"Thus Was the Work Done in Vain",""],
 [79021,"WQ",250,3750,0,"Treasure Voyage",""],
 [79022,"WQ",250,3750,0,"The Misplaced Photo",""],
 [79023,"WQ",250,3750,0,"The Discarded Insignia",""],
 [79024,"WQ",400,6000,0,"A Misplaced Conch",""],
 [79025,"WQ",350,5250,0,"Bake-Danuki Wanderlust",""],
 [79026,"WQ",300,4500,0,"Drama Phantasmagoria: Tale of the Sword-Wielding Princess!",""],
 [79027,"WQ",200,3000,0,"The Final Treasure",""],
 [79028,"WQ",200,3000,0,"Treasure Clue: Broken Isle",""],
 [79029,"WQ",250,3750,0,"Treasure Clue: Twinning Isle",""],
 [79030,"WQ",200,3000,0,"Treasure Clue: Minacious Isle",""],
 [79031,"WQ",200,3000,0,"Treasure Clue: Pudding Isle",""],
 [79041,"WQ",100,1500,0,"Returning Curios",""],
 [79044,"WQ",150,2250,0,"Daiya's Three-Day Reverie",""],
 [79045,"WQ",300,4500,0,"The Black Nacre and the All-Devouring Kraken",""],
 [79046,"WQ",250,3750,0,"Petrifying Gaze",""],
 [79047,"WQ",200,3000,0,"Skycastle Saviors",""],
 [79050,"WQ",300,4500,0,"Capturing Light and Shadow",""],
 [79060,"WQ",350,5250,0,"Towards the Lighthouse, or Far Away",""],
 [79062,"WQ",450,6750,0,"Narration Footnotes",""],
 [79065,"WQ",200,3000,0,"The Lotus Leaf and the Champion",""],
 [79066,"WQ",250,3750,0,"The Forest and the Princess",""],
 [79067,"WQ",300,4500,0,"The Answer of the Lotus Leaves and Forest",""],
 [79079,"WQ",100,1500,0,"Text's Coda",""]
]}
