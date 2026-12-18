'use strict';
// All copy is local. Schedule data and player clocks are rendered as text only.
const $ = id => document.getElementById(id);
const entries = [
 ['swirl','Spiral Abyss','Two floors, 4,000 Primogems and a Crown',[
  ['Start at Floor 11.','The first 18 stars are credited for Floors 9 and 10. They give no loot. Finish every chamber of Floor 11 with at least six stars in total to open Floor 12.'],
  ['Each floor','pays 500, 500 and 1,000 Primogems at three, six and nine stars. Nine stars also give one Sanctifying Elixir and two Dust of Enlightenment. Ordinary chamber loot and star chest Mora are tripled.'],
  ['A perfect round','gives 4,000 Primogems, two Elixirs, four Dust and one Crown of Insight in total. After you leave, the server collects outstanding star chests and starts the next lineup.'],
  ['Your clock runs for 24 hours.','Claim partial rewards before it expires. A timeout advances one lineup, even after several days away. A chamber already in progress can finish.'],
  ['Enemies','reach levels 105 / 108 / 110 on Floor 11 and 112 / 115 / 118 on Floor 12. Their HP multipliers are 20× and 25× respectively.']
 ]],
 ['gem','Daily commissions','15,000 Primogems for a complete day',[
  ['Each commission','gives 3,000 Primogems and one Dust of Enlightenment. Finish all four for 12,000 Primogems and four Dust.'],
  ['Visit Katheryne','after all four to claim another 3,000 Primogems and one Sanctifying Elixir.']
 ]],
 ['bloom','Resin & Ley Lines','2,000 Resin cap · One point every second',[
  ['Original Resin','refills at one point per second up to 2,000, including time away.'],
  ['Both blossoms','grant 600 Adventure EXP per roll. At World Level 9, Wealth includes 75 Primogems and Revelation includes six Mystic Enhancement Ore.'],
  ['Regional routes','include Sumeru, Fontaine, Natlan, Nod-Krai and Snezhnaya. Both blossom types draw on regional camps.']
 ]],
 ['wish','Chronicled Wish','150 five-star choices · A five-star by wish 50',[
  ['Chart a course','for a character or weapon. Your first five-star has a 30% chance to be the chosen item. A miss gives a standard item of the same type and one Fate Point, guaranteeing your next five-star on that course.'],
  ['Wish odds','start at 0.01% for a five-star on pulls 1–49. Pull 50 guarantees a five-star if you have not drawn one earlier.'],
  ['Version 7.3','adds Anastasya, Danica, Silverdawn and Torrents of Spring to the selection.']
 ]],
 ['feather','Artifacts & domains','Bonus Dust and Elixir on artifact runs',[
  ['Each bonus roll','has an independent 10% chance for Dust of Enlightenment and 5% for Sanctifying Elixir. Both can drop together.'],
  ['Condensed Resin','gives two bonus rolls. Fragile Resin gives three. A normal claim gives one.'],
  ['Artifact rolls','favor CRIT stats. Use Dust to redistribute upgrades between the existing substats, or spend Elixir to craft a piece with the stats you want.']
 ]],
 ['book','Exploration & treasure','8,000 Primogems for a new waypoint',[
  ['First activations','of regular waypoints, Statues of The Seven and domain entrances award 8,000 Primogems and 50 Adventure EXP. The tutorial waypoint is excluded.'],
  ['Ordinary treasure chests','give 30 Adventure EXP. Common chests pay 1,000 Primogems, Exquisite 1,250, Precious 2,000 and Luxurious 3,000.'],
  ['Luxurious chests','also contain two Dust of Enlightenment and two Sanctifying Elixirs.'],
  ['Travel','without spending stamina. Adventure Rank ascensions take place at ranks 25, 35, 45, 50 and 58.']
 ]],
 ['sword','Combat & characters','Tougher enemies and custom character stats',[
  ['Regular and elite enemies','in the open world have 5× HP. World and weekly bosses have 5× HP up to World Level 6, 10× at 7 and 25× at 8 and 9.'],
  ['Enemy drops','go straight to inventory on land and underwater. Check Rewards for bonus Mora and material chances.'],
  ['Character stats','depend on the character and ascension rank. Look up the bonuses in Character stats.']
 ]],
 ['gem','Shops & Battle Pass','Gnostic Hymn included each period',[
  ['Battle Pass','includes the Gnostic Hymn reward track each period. Six selected objectives can be repeated after claiming.'],
  ['Paimon’s Gift Shop','offers Fragile Resin for 200 Primogems. Mondstadt General Goods stocks 78 unlimited ingredients, and Sara has 16 listings.'],
  ['Wagner','groups 27 weapon refinement materials in one shop tab for bulk purchases.']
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
 const hash=selected==='rewards'&&!$('enemy-drops').hidden?'#enemy-drops':'#'+selected;
 if(location.hash!==hash && (selected!=='notes'||location.hash))history.replaceState(null,'',hash);
}
tabs.forEach(n=>n.onclick=()=>tab(n.dataset.tab));
const panels=entries.map(([icon,title,subtitle,items],i)=>{
 const panel=el('details'),summary=el('summary'),badge=el('span',null,'icon'),label=el('span'),info=el('div',null,'info');
 badge.innerHTML='<svg aria-hidden="true"><use href="#'+icon+'"/></svg>';
 label.append(el('b',title),el('span',subtitle));summary.append(badge,label);
 for(const [lead,copy] of items){
  const p=el('p');p.append(el('strong',lead),' '+copy);info.append(p);
 }
 if(title==='Combat & characters')info.append(
  button('Find a character  →',()=>{tab('stats');$('stats').scrollIntoView()},'plain'),
  button('Enemy drops  →',()=>{openEnemies();$('rewards').scrollIntoView()},'plain'));
 if(i===0)info.append(button('Explore all 28 lineups  →',()=>{tab('abyss');$('abyss').scrollIntoView()},'plain'));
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
   const col=el('div');col.append(el('small',j?'Second half':'First half'));
   for(const enemy of half)col.append(el('div',enemy));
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
 primo:['Primogems'],dust:['Dust of Enlightenment'],elixir:['Sanctifying Elixir'],crown:['Crown of Insight'],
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
// Per-roll values in rewards/blossoms.lcss, indexed by World Level.
function blossoms(){
 const wl=Number($('world').value);
 claim('Both blossoms · per roll',{adventure:600,friendship:wl===0?10:wl<5?15:20});
 claim('Blossom of Wealth',{mora:wl?25000*wl:12000,primo:[18,37,56][wl]||75});
 claim('Blossom of Revelation',{
  wit:[null,null,null,null,'2–3','3–4','4–5','5–6','6–7','7–8'][wl],
  experience:['3–4','5–6','10–11','13–14'][wl]||'6–7',
  advice:['7–8','10–12'][wl],ore:[1,1,2,2,3,3,5,5,6,6][wl]
 });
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
const sources=[
 ['Daily commissions','gem',()=>{
  claim('Full day · including Katheryne',{primo:15000,dust:4,elixir:1});
  claim('Each of four commissions',{primo:3000,dust:1});
  claim('Claim from Katheryne after all four',{primo:3000,elixir:1});
 }],
 ['Ley Lines','bloom',blossoms],
 ['Spiral Abyss','swirl',()=>{
  claim('Perfect round · Floors 11 and 12 combined',{primo:4000,elixir:2,dust:4,crown:1});
  claim('3 and 6 stars · each tier per floor',{primo:500});
  claim('9 stars · per floor',{primo:1000,elixir:1,dust:2});
  note('Chamber loot and star chest Mora are tripled. The Crown comes from a perfect round. Claim partial rewards before the timer ends. Floors 9 and 10 give no loot.');
 }],
 ['Enemy bonus drops','satchel',enemyDrops],
 ['Artifact domains','feather',()=>{
  claim('Chance per bonus roll',{dust:'10%',elixir:'5%'});
  note('Both items can drop together. Each roll is independent.');
  $('payout').append(el('h4','Bonus rolls per claim'));
  note('Original Resin gives one roll, Condensed Resin gives two and Fragile Resin gives three.');
 }],
 ['Treasure chests','star',()=>{
  claim('All ordinary chests',{adventure:30});
  claim('Common',{primo:1000});
  claim('Exquisite',{primo:1250});
  claim('Precious',{primo:2000});
  claim('Luxurious',{primo:3000,dust:2,elixir:2});
 }],
 ['First activations','book',()=>{
  claim('Waypoints, Statues & domain entrances',{primo:8000,adventure:50});
  note('Claim once per location. The tutorial waypoint is excluded.');
 }]
];
for(let i=0;i<=9;i++)$('world').add(new Option(i,i));
$('world').value=9;
function showSource(index){
 const [title,,render]=sources[index];
 choose($('sources'),$('sources').children[index]);
 $('source').textContent=title;
 $('level').hidden=render!==blossoms;
 $('enemy-drops').hidden=render!==enemyDrops;
 $('payout').hidden=render===enemyDrops;
 $('payout').textContent='';
 render();
 if(!$('rewards').hidden)history.replaceState(null,'',render===enemyDrops?'#enemy-drops':'#rewards');
}
sources.forEach(([title,icon],index)=>{
 const option=button(title,()=>showSource(index));
 const art=el('span');
 art.innerHTML='<svg aria-hidden="true"><use href="#'+icon+'"/></svg>';
 option.prepend(art);
 $('sources').append(option);
});
$('world').onchange=()=>{$('payout').textContent='';blossoms()};
showSource(0);
function openEnemies(){
 tab('rewards');
 showSource(sources.findIndex(source=>source[2]===enemyDrops));
}
function openSection(){
 const hash=location.hash.slice(1);
 if(hash==='enemy-drops'){openEnemies();return}
 if(hash==='rewards'&&!$('enemy-drops').hidden)showSource(0);
 tab(tabs.some(n=>n.dataset.tab===hash)?hash:'notes');
}
window.addEventListener('hashchange',openSection);
openSection();
load();
