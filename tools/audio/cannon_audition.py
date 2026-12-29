"""Build the self-contained cannon listening page, using only the game's cannon SFX.

Run python -B tools/audio/cannon_audition.py from a checkout with the new mixes.
No third-party Python modules or external web assets are required.
"""
import base64
import json
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
ASSETS = ROOT / 'src/main/resources/assets/radaraddon'
PAGE = ROOT / 'build/cannon-listen/航炮试听.html'
VIEWS = ('cab', 'near', 'mid', 'far')
CALIBERS = (20, 30, 40, 57, 75)
LOOPS = {
    'h127': None,
    'r20': 'aircraft_cannon_rotary_20mm_fire_loop',
    'r30': 'heavy_rotary_cannon_30mm_fire_loop',
    't30': 'twin_autocannon_30mm_fire_loop',
}


def clips():
    """Map short keys to game sound paths. Do not walk the archives or the asset tree."""
    events = json.loads((ASSETS / 'sounds.json').read_text(encoding='utf-8'))

    def original(event, count):
        variants = events[event]['sounds']
        if len(variants) != count:
            raise ValueError(f'Unexpected variant count for {event}')
        for item in variants:
            name = item if isinstance(item, str) else item['name']
            if not name.startswith('radaraddon:aircraft_cannon_') or '..' in name:
                raise ValueError(f'Unexpected cannon asset {name}')
            yield name.split(':')[1]

    for mm in CALIBERS:
        for kind, n in [('fire', 3), ('bolt', 2)]:
            event = f'aircraft_cannon_{mm}mm_{kind}'
            for i, source in enumerate(original(event, n), 1):
                key = f's{mm}/{i}' if kind == 'fire' else f'load/{mm}_{i}'
                yield 'old/' + key, source
                if kind == 'bolt':
                    yield key, 'cannon_mix/' + key
        for view in VIEWS:
            for i in range(1, 4):
                key = f's{mm}/{view}_{i}'
                yield key, 'cannon_mix/' + key
    for gun, event in LOOPS.items():
        if event:
            yield 'old/' + gun, next(original(event, 1))
        for view in VIEWS:
            for part in ('start', 'loop', 'end'):
                key = f'{gun}/{view}_{part}'
                yield key, 'cannon_mix/' + key
        if gun.startswith('r'):
            for part in ('spin', 'coast'):
                key = f'{gun}/{part}'
                yield key, 'cannon_mix/' + key


def generate():
    encoded = {}
    for key, source in clips():
        path = ASSETS / 'sounds' / (source + '.ogg')
        data = path.read_bytes()
        if not data.startswith(b'OggS') or b'\x01vorbis' not in data[:128]:
            raise ValueError(f'Expected Ogg Vorbis at {path}')
        encoded[key] = base64.b64encode(data).decode('ascii')
    if len(encoded) != 150:
        raise ValueError('Expected 122 new and 28 original clips')
    return HTML.replace('__AUDIO__', json.dumps(encoded, separators=(',', ':')))


HTML = r'''<!doctype html>
<html lang="zh-CN">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<meta name="color-scheme" content="dark">
<meta http-equiv="Content-Security-Policy" content="default-src 'none'; style-src 'unsafe-inline'; script-src 'unsafe-inline'">
<title>航炮试听 · RadarAddon</title>
<style>
*{box-sizing:border-box}
:root{--ink:#f2f3ef;--muted:#a2b0b9;--line:#33414a;--coal:#131b21;--accent:#ffbc69;--ghost:#202c34;--mint:#86dfc6;--mono:Consolas,ui-monospace,monospace}
body{margin:0;background:radial-gradient(ellipse at 67% 0%,#1b272f,transparent 68%),#0b1014;color:var(--ink);font:15px/1.5 "Microsoft YaHei UI","PingFang SC",system-ui,sans-serif}
main{max-width:1120px;margin:auto;padding:clamp(18px,4vw,58px) 26px}
header,.row,.title,footer,.track,.transport,.vol{display:flex;align-items:center;gap:12px}
header,footer,.title,.row{justify-content:space-between}
header{padding-bottom:24px}
h1,h2,p{margin:0}
h1{font-size:23px;letter-spacing:.08em;line-height:1.4}
h2{font-size:clamp(21px,2.6vw,30px);line-height:1.3;letter-spacing:.025em}
small,.hint,footer{font-size:13px;color:var(--muted)}
.brand{display:flex;align-items:center;gap:13px}
.brand svg{color:var(--accent);width:39px;height:39px}
.brand small{font:11px var(--mono);letter-spacing:.18em;text-transform:uppercase}
.offline{color:var(--mint);font-size:13px;display:flex;align-items:center;gap:8px}
.offline:before{content:"";width:7px;height:7px;border-radius:50%;background:currentColor}
.console{display:grid;grid-template-columns:228px minmax(0,1fr);border:1px solid var(--line);background:var(--coal);border-radius:16px;overflow:hidden;box-shadow:0 16px 70px #0003}
aside{background:#10171c;border-right:1px solid var(--line);padding:20px 12px}
aside .hint{margin:2px 9px 14px}
button,input{font:inherit;cursor:pointer;color:inherit;accent-color:var(--accent);touch-action:manipulation}
button{background:var(--ghost);border:1px solid transparent;border-radius:8px;padding:11px 14px;font-weight:550;transition:background .12s,border-color .12s}
button:hover{background:#2b3b45}
button:focus-visible,input:focus-visible,canvas:focus-visible{outline:2px solid var(--accent);outline-offset:2px}
button[disabled]{opacity:.55;cursor:default}
button[aria-pressed=true]{color:var(--accent);background:#362e23;border-color:#936938}
button[hidden]{display:none!important}
#rack{display:grid;gap:5px}
#rack button{background:none;padding:12px 10px;display:flex;align-items:center;gap:9px;text-align:left}
#rack button:hover{background:#1a242c}
#rack button[aria-pressed=true]{background:#352e24}
#rack b{font:600 16px var(--mono)}
#rack small{font:12px var(--mono);color:inherit}
#rack span{font-size:14px}
.bore{display:block;color:#94a7b4;width:30px;height:30px;flex:none}
[aria-pressed=true] .bore{color:var(--accent)}
section{padding:clamp(16px,2.5vw,30px);min-width:0}
.title{margin-bottom:19px;flex-wrap:wrap}
#meta{font-size:13px;color:var(--muted);margin-top:6px}
.choices{display:flex;gap:6px;flex-wrap:wrap}
#version button{font-size:14px;padding:9px 14px}
.scope{background:#0b1115;border:1px solid #2a3740;border-radius:10px;padding:10px 14px}
.scope .row{font:13px var(--mono);color:var(--muted);flex-wrap:wrap;gap:5px}
#summary{font:13px "Microsoft YaHei UI",sans-serif;color:var(--mint)}
canvas{display:block;width:100%;height:clamp(90px,15vh,155px);cursor:crosshair;touch-action:pan-y}
#timer{white-space:nowrap}
.transport{margin:15px 0 23px;gap:9px}
.transport button{display:inline-flex;align-items:center;justify-content:center;gap:7px;min-height:44px;padding:9px 14px}
#play{background:var(--accent);color:#271806;font-weight:700;min-width:106px}
#play:hover{background:#ffce91}
#play:before{content:"";width:0;height:0;border:6px solid transparent;border-left:10px solid currentColor;border-right:none}
#stop:before{content:"";width:10px;height:10px;background:currentColor;border-radius:1px}
.vol{margin-left:auto;color:var(--muted);font-size:13px;gap:6px}
.vol input{min-width:40px;width:clamp(58px,10vw,120px)}
output{font:13px var(--mono);width:34px}
.controls{border-top:1px solid var(--line);padding-top:18px;display:grid;grid-template-columns:5.5em auto;row-gap:12px;align-items:center}
.controls .hint{font-size:14px}
.controls button{flex:1;min-height:43px;font-size:14px;white-space:nowrap;padding:10px 6px}
button em{font:12px var(--mono);display:inline-block;margin-left:6px;opacity:.88}
#info{margin-top:16px;min-height:20px}
footer{padding:17px 2px;gap:12px;flex-wrap:wrap;line-height:1.85}
kbd{background:#182129;border:1px solid #38454f;border-radius:4px;font:12px var(--mono);padding:2px 5px;color:#dbe2e6}
@media(max-width:925px){
.console{grid-template-columns:180px minmax(0,1fr)}
#rack button{padding:12px 5px;gap:6px}
.controls{grid-template-columns:4em auto}
#view button em{display:block;margin:4px 0 0}
.vol span{display:none}
.transport button{padding:8px 10px}
}
@media(max-width:785px){
main{padding:18px 14px}
header{padding-bottom:16px}
.console{grid-template-columns:auto}
aside{padding:10px;border-right:0;border-bottom:1px solid var(--line)}
aside .hint, #rack .bore{display:none}
#rack{grid-template-columns:repeat(3,1fr);gap:4px}
#rack button{display:grid;text-align:center;gap:0;padding:6px 0;background:#1b252d}
#rack span{font-size:12px}
#rack b{font-size:14px}
#rack small{font-size:10px}
.title{margin-bottom:12px}
.controls{grid-template-columns:auto;row-gap:7px;padding-top:12px}
.controls .choices{margin-bottom:4px;gap:4px}
#version button{padding:7px 10px}
canvas{height:103px}
.transport{flex-wrap:wrap;margin:12px 0;gap:6px}
#play{min-width:90px}
#info{margin-top:7px}
footer .keys{display:none}
}
@media(max-width:510px){
section{padding:13px}
h2{font-size:20px}
#meta{margin-top:2px;font-size:12px}
.title{gap:8px}
.controls button{font-size:13px}
.scope{padding:8px 10px}
.vol{width:100%;margin-top:4px}
.vol span{display:inline}
.vol input{flex:1}
#wav{margin-left:auto}
.brand svg{width:30px}
.offline{font-size:12px}
}
</style>
</head>
<body>
<main>
<header>
  <div class="brand"><svg viewBox="0 0 40 40" fill="none" stroke="currentColor" stroke-width="3" stroke-linecap="round" aria-hidden="true"><path d="M3 17v6m6-12v18M15 3v34M21 12v16M27 6v28m6-21v14m5-10v6"/></svg>
    <div><h1>航炮试听</h1><small>RadarAddon</small></div></div>
  <span class="offline">本地离线</span>
</header>
<div class="console">
  <aside><p class="hint">选择航炮</p><div id="rack" role="group" aria-label="航炮型号"></div></aside>
  <section aria-label="试听控制台">
    <div class="title">
      <div><h2 id="name"></h2><p id="meta"></p></div>
      <div id="version" class="choices" role="group" aria-label="对比版本">
        <button data-id="new">A　新版</button><button data-id="old">B　原版</button>
      </div>
    </div>
    <div class="scope">
      <div class="row"><span id="summary" role="status">正在读取本地音频…</span><span id="timer">0.00 / — s</span></div>
      <canvas id="wave" role="img" aria-label="当前音频波形，点击跳到指定位置"></canvas>
    </div>
    <div class="transport">
      <button id="play" aria-keyshortcuts="Space">播放</button>
      <button id="stop" aria-keyshortcuts="Escape">停止</button>
      <button id="wav" disabled>导出 WAV</button>
      <label class="vol"><span>音量</span><input type="range" aria-label="试听音量" id="volume" min="0" max="100" value="38"><output id="percent" for="volume">38%</output></label>
    </div>
    <div class="controls">
      <span class="hint">听音位置</span><div id="view" class="choices" role="group" aria-label="听音位置">
        <button data-id="cab">座舱内</button><button data-id="near">机外近<em>12 m</em></button>
        <button data-id="mid">中距离<em>100 m</em></button><button data-id="far">远距离<em>250 m</em></button>
      </div>
      <span class="hint">动作</span><div id="mode" class="choices" role="group" aria-label="试听动作">
        <button data-id="short">短点射</button><button data-id="long">长连射</button>
        <button data-id="load">装填</button><button data-id="spin" id="spin">仅预转</button>
      </div>
      <span class="hint">音量模式</span><div id="levels" class="choices" role="group" aria-label="音量模式">
        <button data-id="match">响度匹配</button><button data-id="game">游戏距离音量</button>
      </div>
    </div>
    <p class="hint" id="info"></p>
  </section>
</div>
<footer>
  <span>按游戏射速离线试听，省略传播延迟和环境声。WAV 使用当前音量。</span>
  <span class="keys"><kbd>空格</kbd> 播放 / 停止　<kbd>1–4</kbd> 位置　<kbd>A</kbd> <kbd>B</kbd> 版本</span>
</footer>
</main>
<script>
'use strict';
const files=__AUDIO__;
const $=id=>document.getElementById(id), RATE=44100;
const guns={
 // Tick intervals from CannonCycle; rapid bursts count powered ticks after spin-up.
 h127:{name:'重机枪',gain:.73,volley:1,ticks:[1],shots:[6,64],supply:20,newOnly:true},
 s20:{name:'单管',gain:.86,ticks:[2],shots:[4,24]},
 r20:{name:'六管',gain:.94,barrels:6,volley:2,spin:.25,ticks:[1],shots:[8,48]},
 s30:{name:'单管',gain:.94,ticks:[3],shots:[3,16]},
 t30:{name:'双管',gain:.94,barrels:2,volley:2,ticks:[1],shots:[8,40]},
 r30:{name:'七管',gain:.94,barrels:7,volley:3,spin:.30,ticks:[1],shots:[8,48]},
 s40:{name:'重型',gain:.98,ticks:[7,7,6],shots:[2,8]},
 s57:{name:'重型',gain:1,ticks:[10],shots:[2,6]},
 s75:{name:'高速重炮',gain:1,ticks:[27,27,26],shots:[1,4]}
};
const meters={cab:3,near:12,mid:100,far:250};
const state={rack:'s20',view:'cab',mode:'short',version:'new',levels:'match'};
const groupIDs=Object.keys(state);
const decoded=new Map(), cache=new Map();
let selected=null, context, active, request=0, playWanted=false, animation;
function bore(n){
 let dots='';
 for(let i=0;i<n;i++){
   const angle=Math.PI*2*i/n, radius=n===1?0:8;
   dots+='<circle cx="'+(16+radius*Math.cos(angle))+'" cy="'+(16+radius*Math.sin(angle))+'" r="'+(n===1?6:n===2?4:2.7)+'" fill="currentColor"/>';
 }
 return '<svg class="bore" viewBox="0 0 32 32" aria-hidden="true"><circle cx="16" cy="16" r="14" fill="none" stroke="currentColor" stroke-width="1.5"/>'+dots+'</svg>';
}
for(const [id,g] of Object.entries(guns)){
 g.mm=id==='h127'?12.7:Number(id.slice(1));
 g.rpm=Math.round(1200*(g.volley||1)*g.ticks.length/g.ticks.reduce((a,b)=>a+b));
 $('rack').insertAdjacentHTML('beforeend','<button data-id="'+id+'">'+bore(g.barrels||1)+'<b>'+g.mm+' <small>mm</small></b><span>'+g.name+'</span></button>');
}
const reader=new OfflineAudioContext(1,1,RATE);
function decode(key){
 if(!decoded.has(key)){
   const binary=atob(files[key]), bytes=new Uint8Array(binary.length);
   for(let i=0;i<binary.length;i++)bytes[i]=binary.charCodeAt(i);
   decoded.set(key,reader.decodeAudioData(bytes.buffer));
 }
 return decoded.get(key);
}
function sequence(s,old){
 const {rack:id,view,mode}=s;
 const g=guns[id], d=meters[view], n=g.shots[mode==='long'?1:0];
 const parts=[];
 if(g.newOnly && old)return parts;
 function add(key,at,volume=1,rate=1,loop=0,attack=.001,release=.01,initial=0){
   parts.push({key,at,volume,rate,loop,attack,release,initial});
 }
 if(mode==='load'){
   for(let i=1;i<=2;i++)add((old?'old/':'')+'load/'+(g.supply||g.mm)+'_'+i,0);
 }else if(g.volley){
   const dry=mode==='spin';
   const start=dry ? .15 : g.spin||0, duration=n*.05, stop=dry?start:start+duration;
   if(!old && g.spin && d<40){
     // Motor gain has its own short reach, independent of the cannon report.
     const ratio=mechanical(s)/gameGain(s,false);
     add(id+'/spin',0,.68*ratio);
     parts[0].cut=start;
     add(id+'/coast',stop,.52*ratio);
   }
   if(!dry){
     if(old){
       // Last report is 1 tick before stop. The old loop expires after 3 idle ticks.
       add('old/'+id,start,.95,1,duration+.1,.003,.012);
     }else{
       const base=id+'/'+view+'_';
       add(base+'start',start,.9);
       add(base+'loop',start,1,1,duration+.09,.1,.09,.22);
       add(base+'end',stop,.82);
     }
   }
 }else{
   let t=0;
   for(let i=0;i<n;i++){
     const key=(old?'old/'+id+'/':id+'/'+view+'_')+(i%3+1);
     const rate=old?(g.mm===20?1:.93)+[0,.035,-.035][i%3]:1;
     add(key,t/20,1,rate);
     t+=g.ticks[i%g.ticks.length];
   }
 }
 return parts;
}
async function mix(s,old){
 const parts=sequence(s,old);
 if(!parts.length)return null;
 await Promise.all(parts.map(async p=>{p.buf=await decode(p.key)}));
 if(s.mode==='load')parts[1].at=parts[0].buf.duration+.32;
 let end=0;
 for(const p of parts){
   p.len=p.loop || Math.min(p.buf.duration/p.rate,p.cut||Infinity);
   end=Math.max(end,p.at+p.len);
 }
 const bus=new OfflineAudioContext(1,Math.ceil(end*RATE)+2,RATE);
 for(const p of parts){
   const node=bus.createBufferSource(), gain=bus.createGain(), env=gain.gain;
   node.buffer=p.buf;node.loop=p.loop>0;node.playbackRate.value=p.rate;
   node.connect(gain).connect(bus.destination);
   const at=p.at, stop=at+p.len;
   env.setValueAtTime(p.initial*p.volume,at);
   env.linearRampToValueAtTime(p.volume,at+Math.min(p.attack,p.len*.4));
   env.setValueAtTime(p.volume,stop-Math.min(p.release,p.len*.4));
   env.linearRampToValueAtTime(0,stop);
   node.start(at);node.stop(stop);
 }
 const buffer=await bus.startRendering();
 const x=buffer.getChannelData(0);
 // Compare RMS of active windows without counting pauses or cutting off decay.
 const energy=[];
 let peak=0, strongest=0;
 for(let i=0;i<x.length;i+=4410){
   let power=0;
   for(let j=i;j<Math.min(i+4410,x.length);j++){
     peak=Math.max(peak,Math.abs(x[j]));power+=x[j]*x[j];
   }
   energy.push(power/4410);strongest=Math.max(strongest,power/4410);
 }
 if(!peak)throw new Error('空音频');
 const loud=energy.filter(e=>e>=strongest*.01);
 return {buffer,peak,rms:Math.sqrt(loud.reduce((a,b)=>a+b)/loud.length)};
}
function mechanical(s){
 return s.view==='cab' ? 1 : Math.max(0,1-meters[s.view]/40);
}
function gameGain(s,isOld){
 const d=meters[s.view], g=guns[s.rack];
 if(s.mode==='load')return .8*(isOld?Math.max(0,1-d/(g.mm===20?16:20)):mechanical(s));
 if(isOld)return Math.max(0,1-d/(s.rack==='s20'?100:128));
 const range=g.mm>=57?640:400;
 return g.gain*(s.view==='cab' ? .78 : .89/(1+d/116)*Math.min(1,(range-d)/90));
}
async function pair(s){
 const key=[s.rack,s.view,s.mode].join('/');
 if(!cache.has(key)){
   if(cache.size>=6)cache.delete(cache.keys().next().value);
   cache.set(key,Promise.all([mix(s,false),mix(s,true)]).then(([a,b])=>{
     const both=[a,b].filter(Boolean);
     const level=Math.min(.11,...both.map(m=>.86*m.rms/m.peak));
     // Apply the same headroom to both versions at this listening position.
     const trim=Math.min(1,...both.map(m=>.86/m.peak));
     return {new:a,old:b,level,trim};
   }));
 }
 return cache.get(key);
}
function paint(){
 const g=guns[state.rack];
 if(g.newOnly)state.version='new';
 $('version').querySelector('[data-id=old]').disabled=!!g.newOnly;
 if(!g.spin&&state.mode==='spin')state.mode='short';
 $('spin').hidden=!g.spin;
 for(const key of groupIDs){
   for(const b of $(key).querySelectorAll('button'))b.setAttribute('aria-pressed',b.dataset.id===state[key]);
 }
 $('name').textContent=g.mm+' mm '+(state.rack==='h127'?'航空重机枪':g.name+(state.rack==='s75'?'':'航炮'));
 const count=g.shots[state.mode==='long'?1:0]*(g.volley||1);
 const action=state.mode==='spin'?'短按 150 ms，未出膛':state.mode==='load'?'两种装填声依次播放':count+' 发';
 $('meta').textContent=g.rpm+' 发 / 分'+(g.spin?'　·　预转 '+g.spin*1000+' ms':'')+'　·　'+action;
}
function choose(group,id){
 if(state[group]===id)return;
 state[group]=id;
 update();
}
async function update(){
 const ticket=++request;
 fadeOut();
 paint();
 selected=null;
 $('summary').textContent='正在混音…';
 $('info').textContent='';
 $('wav').disabled=true;
 $('play').disabled=false;
 draw(0);
 try{
   const result=await pair({...state});
   if(ticket!==request)return;
   const old=state.version==='old', m=result[state.version], match=state.levels==='match';
   const gain=m?(match?result.level/m.rms:gameGain(state,old)*result.trim):0;
   if(!(gain>0)){
     $('summary').textContent='当前设置下无声';
     $('info').textContent=!m?(old?'原版没有独立的预转音。':'预转电机仅在 40 m 内可听。'):'超出该音效的游戏听距。切换到响度匹配可以试听素材。';
     $('play').disabled=true;
     stop();
     return;
   }
   selected={buffer:m.buffer,gain};
   $('wav').disabled=false;
   $('info').textContent=match?'按有效段平均响度匹配 A / B，保留各自的起音和尾声。':'按单炮距离估算衰减，保留新旧音效的音量差异。';
   if(state.mode==='load')$('info').textContent+=' 同口径共用装填声。';
   if(guns[state.rack].newOnly)$('info').textContent=state.mode==='load'?'12.7 mm 与 20 mm 共用装填声。':'新增机型，仅有新版音效。';
   draw(0);
   if(playWanted)start(0);
   else setStatus();
 }catch(error){
   if(ticket!==request)return;
   console.error(error);
   stop();
   $('summary').textContent='本地音频读取失败';
   $('info').textContent='请用新版 Edge 或 Chrome 打开完整的试听文件。';
 }
}
function setStatus(){
 $('play').textContent=active?'重播':'播放';
 if(selected)$('summary').textContent=(active?'播放中':'已就绪')+'　·　'+(state.version==='new'?'新版':'原版')+'　·　'+({cab:'座舱',near:'机外近距',mid:'机外中距',far:'机外远距'})[state.view];
}
function fadeOut(){
 cancelAnimationFrame(animation);
 if(!active)return;
 const {node,env}=active;active=null;
 const now=context.currentTime;
 node.onended=null;
 env.gain.cancelAndHoldAtTime(now);
 env.gain.linearRampToValueAtTime(0,now+.015);
 node.stop(now+.017);
}
function stop(){
 playWanted=false;
 fadeOut();
 setStatus();
 draw(0);
}
const volume=()=>Number($('volume').value)/100;
function start(offset=0){
 if($('play').disabled)return;
 try{
   context??=new AudioContext();
   context.resume().catch(()=>{stop();$('summary').textContent='请允许浏览器播放声音'});
   playWanted=true;
   if(!selected)return;
   fadeOut();
   const node=context.createBufferSource(), env=context.createGain();
   node.buffer=selected.buffer;node.connect(env).connect(context.destination);
   const when=context.currentTime+.02;
   env.gain.setValueAtTime(0,when);
   env.gain.linearRampToValueAtTime(selected.gain*volume(),when+(offset ? .007 : .001));
   node.onended=()=>{if(active?.node===node)stop()};
   node.start(when,offset);
   active={node,env,when,offset};
   setStatus();
   tick();
 }catch(error){
   stop();console.error(error);
   $('summary').textContent='无法打开音频设备';
 }
}
function tick(){
 if(!active)return;
 draw(Math.max(0,context.currentTime-active.when)+active.offset);
 animation=requestAnimationFrame(tick);
}
const canvas=$('wave'), pen=canvas.getContext('2d');
function draw(seconds){
 const duration=selected?.buffer.duration||0;
 const width=canvas.clientWidth, height=canvas.clientHeight, size=window.devicePixelRatio||1;
 $('timer').textContent=seconds.toFixed(2)+' / '+(duration?duration.toFixed(2):'—')+' s';
 if(!width||!height)return;
 if(canvas.width!==Math.round(width*size)||canvas.height!==Math.round(height*size)){
   canvas.width=Math.round(width*size);canvas.height=Math.round(height*size);
 }
 pen.setTransform(size,0,0,size,0,0);
 pen.clearRect(0,0,width,height);
 pen.fillStyle='#1b282f';
 for(let i=0;i<width;i+=width/20)pen.fillRect(Math.round(i),5,1,height-10);
 for(let i=1;i<=3;i++)pen.fillRect(0,Math.round(height*i/4),width,1);
 if(!duration)return;
 const progress=Math.min(1,seconds/duration)*width;
 if(selected.width!==width){
   const samples=selected.buffer.getChannelData(0);
   selected.width=width;
   selected.peaks=[];
   for(let x=0;x<width;x+=2){
     let lo=0,hi=0;
     for(let i=Math.floor(x*samples.length/width);i<Math.floor(Math.min(width,x+2)*samples.length/width);i++){
       lo=Math.min(lo,samples[i]);hi=Math.max(hi,samples[i]);
     }
     selected.peaks.push([lo*selected.gain,hi*selected.gain]);
   }
 }
 let x=0;
 for(const [lo,hi] of selected.peaks){
   pen.fillStyle=x<progress?'#ffbd71':'#84cebf';
   pen.fillRect(x,height*(1-hi)/2,1.55,Math.max(1,height*(hi-lo)/2));
   x+=2;
 }
 if(active){pen.fillStyle='#fff';pen.fillRect(progress,3,1.5,height-6)}
}
// Download the same mono PCM mix heard at the selected monitor volume.
function exportWave(){
 if(!selected)return;
 const data=selected.buffer.getChannelData(0);
 const bytes=new DataView(new ArrayBuffer(44+data.length*2));
 function string(i,s){for(const c of s)bytes.setUint8(i++,c.charCodeAt(0))}
 const u16=(i,v)=>bytes.setUint16(i,v,true),u32=(i,v)=>bytes.setUint32(i,v,true);
 string(0,'RIFF');u32(4,bytes.byteLength-8);string(8,'WAVEfmt ');u32(16,16);
 u16(20,1);u16(22,1);u32(24,RATE);u32(28,RATE*2);u16(32,2);u16(34,16);
 string(36,'data');u32(40,data.length*2);
 const scale=32767*selected.gain*volume();
 for(let i=0;i<data.length;i++)bytes.setInt16(44+i*2,Math.round(data[i]*scale),true);
 const url=URL.createObjectURL(new Blob([bytes.buffer],{type:'audio/wav'}));
 const link=document.createElement('a');
 link.download=['RadarAddon',state.rack,state.version,state.view,state.mode,state.levels,$('volume').value].join('-')+'.wav';
 link.href=url;link.click();setTimeout(()=>URL.revokeObjectURL(url),10000);
}
for(const id of groupIDs)$(id).onclick=e=>{
 const button=e.target.closest('button');
 if(button)choose(id,button.dataset.id);
};
$('play').onclick=()=>start();
$('stop').onclick=stop;
$('volume').oninput=()=>{
 $('percent').value=$('volume').value+'%';
 if(active){
   active.env.gain.cancelAndHoldAtTime(context.currentTime);
   active.env.gain.linearRampToValueAtTime(selected.gain*volume(),context.currentTime+.015);
 }
};
$('wav').onclick=exportWave;
canvas.onclick=e=>{
 if(selected)start(Math.max(0,Math.min(.999,e.offsetX/canvas.clientWidth))*selected.buffer.duration);
};
window.addEventListener('resize',()=>{if(!active)draw(0)});
window.addEventListener('keydown',e=>{
 if(e.altKey||e.ctrlKey||e.metaKey||e.repeat)return;
 if(e.code==='Space'){e.preventDefault();if(playWanted)stop();else start()}
 else if(e.key==='Escape')stop();
 else if(/^[1-4]$/.test(e.key))choose('view',Object.keys(meters)[Number(e.key)-1]);
 else if(/^[ab]$/i.test(e.key))choose('version',e.key.toLowerCase()==='a'?'new':'old');
});
window.addEventListener('pagehide',stop);
update();
</script>
</body>
</html>
'''


if __name__ == '__main__':
    page = generate()
    PAGE.parent.mkdir(parents=True, exist_ok=True)
    PAGE.write_text(page, encoding='utf-8', newline='\n')
    print(f'{PAGE} ({PAGE.stat().st_size / 1048576:.2f} MiB, 150 Ogg clips)')
