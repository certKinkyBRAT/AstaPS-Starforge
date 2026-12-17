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
  ['Playable characters','start with 25% CRIT Rate, 125 Elemental Mastery and 220% Energy Recharge before equipment. Yoimiya has 200 Elemental Mastery, 100% CRIT DMG and custom attack and talent scaling.'],
  ['Character bonuses','depend on how a character scales. Ineffa, Flins, Aino, Jahoda, Zibai, Illuga, Linnea, Sandrone, Mitya, Valeriy, Vodyanitsa and Alyosha receive half of their extra stat bonus.']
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
function tab(selected){
 $('notes').hidden=selected!=='notes';$('abyss').hidden=selected!=='abyss';
 document.querySelectorAll('[data-tab]').forEach(n=>n.setAttribute('aria-pressed',n.dataset.tab===selected));
 if(selected==='abyss') reveal();
}
document.querySelectorAll('[data-tab]').forEach(n=>n.onclick=()=>tab(n.dataset.tab));
const panels=entries.map(([icon,title,subtitle,items],i)=>{
 const panel=el('details'),summary=el('summary'),badge=el('span',null,'icon'),label=el('span'),info=el('div',null,'info');
 badge.innerHTML='<svg aria-hidden="true"><use href="#'+icon+'"/></svg>';
 label.append(el('b',title),el('span',subtitle));summary.append(badge,label);
 for(const [lead,copy] of items){
  const p=el('p');p.append(el('strong',lead),' '+copy);info.append(p);
 }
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
  show(rows[0]);if(location.hash==='#abyss')tab('abyss');
  try{const code=sessionStorage.getItem('astaClock');if(code)read(code)}catch{}
 }catch{$('season').textContent='Schedule unavailable. Reload to try again.'}
}
setInterval(tick,1000);
setInterval(()=>{if(!document.hidden&&key)read(key)},15000);
document.addEventListener('visibilitychange',()=>{if(!document.hidden&&key)read(key)});
load();
