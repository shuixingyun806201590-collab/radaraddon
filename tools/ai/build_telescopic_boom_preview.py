"""Telescopic boom 3D preview (PL-011 C4): one HTML page built from the mod's own block models and textures.
  --offline : three.js inlined (docs/ai/previews/telescopic-boom/telescopic-boom-demo.html, opens without network)
  default   : three.js from jsDelivr (for the claude.ai artifact)
three.js 0.128.0 (MIT) is read from --three DIR (three.min.js + OrbitControls.js).
Run: python tools/ai/build_telescopic_boom_preview.py --three <dir> --out <file> [--offline]
"""
from pathlib import Path
import argparse
import base64
import json

ROOT = Path(__file__).resolve().parents[2]
RES = ROOT / "src/main/resources/assets/radaraddon"
TEXTURES = ("chord", "lattice", "inner_chord", "inner_lattice", "tip", "lug", "hinge_plate", "drum", "steel")

PAGE = r'''<title>伸缩钢臂 3D 演示</title>
<meta name="claude:viewport-fit-sides" content="cover">
<style>
/* Layout: one-screen viewer, 3D stage left, operator placard right; stacks on phones. Single dark look by choice. */
:root{
  --bg:#17161a; --panel:#1f1e22; --line:#35333a; --fg:#dcd8d2; --muted:#958f88;
  --brass:#c09a5a; --stop:#d9603d; --ok:#8fb36f;
  --display:"Barlow Condensed","PingFang SC","Microsoft YaHei",sans-serif;
  --body:"PingFang SC","Microsoft YaHei","Noto Sans SC",system-ui,sans-serif;
  --mono:"JetBrains Mono",ui-monospace,Consolas,monospace;
  color-scheme:dark;
}
html,body{height:100%}
body{background:var(--bg);color:var(--fg);font-family:var(--body);margin:0}
.app{display:grid;grid-template-columns:minmax(0,1fr) 320px;height:100%}
#stage{position:relative;min-width:0;min-height:320px}
#stage canvas{display:block;width:100%;height:100%;outline:none}
.hud{position:absolute;left:max(12px,env(safe-area-inset-left,0px));top:12px;font-family:var(--mono);font-size:12px;color:var(--muted);pointer-events:none;line-height:1.6}
.hud b{color:var(--fg);font-weight:600}
.panel{background:var(--panel);border-left:1px solid var(--line);overflow-y:auto;padding-block:16px;padding-left:16px;padding-right:max(16px,env(safe-area-inset-right,0px));display:flex;flex-direction:column;gap:14px}
h1{font-family:var(--display);font-weight:700;font-size:26px;letter-spacing:.02em;margin:0;text-wrap:balance}
.sub{color:var(--muted);font-size:12.5px;line-height:1.55;margin:0}
.readout{display:grid;grid-template-columns:repeat(3,1fr);gap:1px;background:var(--line);border:1px solid var(--line)}
.readout div{background:var(--bg);padding:8px 8px 6px}
.readout span{display:block;font-size:10.5px;color:var(--muted);letter-spacing:.06em}
.readout b{font-family:var(--mono);font-size:20px;font-variant-numeric:tabular-nums;font-weight:600}
.bar{height:8px;background:var(--bg);border:1px solid var(--line);position:relative}
.bar i{position:absolute;top:0;bottom:0;left:0;width:50%;background:#5a5857}
.bar em{position:absolute;top:0;bottom:0;left:50%;background:var(--brass)}
.state{font-family:var(--mono);font-size:12px;padding:6px 8px;border:1px solid var(--line);color:var(--ok)}
.state.stop{color:var(--stop);border-color:var(--stop)}
fieldset{border:0;margin:0;padding:0;display:flex;flex-direction:column;gap:8px}
legend{font-family:var(--display);font-size:13px;letter-spacing:.12em;color:var(--brass);margin-bottom:6px;padding:0}
.row{display:flex;align-items:center;gap:8px;font-size:12.5px}
.row label{flex:0 0 84px;color:var(--muted)}
.row input[type=range]{flex:1;min-width:0;accent-color:var(--brass)}
.row output{flex:0 0 46px;text-align:right;font-family:var(--mono);font-variant-numeric:tabular-nums}
.seg{display:flex;gap:4px;flex-wrap:wrap}
.seg button,.keys button{font:600 13px var(--mono);background:var(--bg);color:var(--fg);border:1px solid var(--line);padding:6px 10px;cursor:pointer}
.seg button[aria-pressed=true]{border-color:var(--brass);color:var(--brass)}
.keys{display:flex;gap:6px}
.keys button{flex:1;padding:10px 6px;user-select:none;touch-action:none}
.keys button.on{background:var(--brass);color:#17161a;border-color:var(--brass)}
button:focus-visible,input:focus-visible{outline:2px solid var(--brass);outline-offset:2px}
.check{display:flex;align-items:center;gap:8px;font-size:12.5px}
.note{font-size:11.5px;color:var(--muted);line-height:1.5;border-top:1px solid var(--line);padding-top:10px;margin:0}
@media (max-width:760px){.app{grid-template-columns:1fr;grid-template-rows:56vh auto;height:auto}.panel{border-left:0;border-top:1px solid var(--line)}}
</style>

<div class="app">
  <div id="stage" aria-label="三维场景：模块化转台上的伸缩钢臂">
    <div class="hud" id="hud"></div>
  </div>
  <aside class="panel">
    <div>
      <h1>伸缩钢臂</h1>
      <p class="sub">N 节同向连成一根臂：收回 N 格，全伸 2N 格。外节是镂空钢桁架，里面套着一根同材质、只细一点的桁架，伸缩时逐节滑出；臂端前方的方块作为下一级随伸缩平移；臂根装在变幅铰座上，可以上扬下俯；高柱顶放拉索滑轮，臂前端放吊臂头，钢索自动连上；吊臂头正下方放吊钩，吊钩用起升钢索铅垂挂着，可升降；吊钩落到货物上按 M 抓起，再按 M 在当前位置放下。方块模型与贴图直接取自模组资源。</p>
    </div>
    <div class="readout" aria-live="polite">
      <div><span>节数 N</span><b id="rN">4</b></div>
      <div><span>伸出 e（格）</span><b id="rE">0.00</b></div>
      <div><span>臂长 N+e</span><b id="rL">4.00</b></div>
    </div>
    <div class="bar" title="灰：固定外节；黄铜：已伸出"><i></i><em id="barE"></em></div>
    <div class="state" id="state">停止</div>
    <fieldset>
      <legend>臂</legend>
      <div class="seg" id="segN" role="group" aria-label="节数">
        <button type="button" data-n="1">1</button><button type="button" data-n="2">2</button>
        <button type="button" data-n="4" aria-pressed="true">4</button><button type="button" data-n="8">8</button>
        <button type="button" data-n="16">16</button>
      </div>
      <div class="row"><label for="spd">速度 格/秒</label><input id="spd" type="range" min="0.25" max="8" step="0.25" value="2"><output id="spdO">2.00</output></div>
    </fieldset>
    <fieldset>
      <legend>操纵（炮手座）</legend>
      <div class="keys"><button type="button" id="kOut">↑ 伸出</button><button type="button" id="kIn">↓ 收回</button></div>
      <div class="row"><label for="tgt">GUI 目标</label><input id="tgt" type="range" min="0" max="4" step="0.05" value="0"><output id="tgtO">0.00</output></div>
      <div class="keys"><button type="button" id="kUp">→ 变幅上扬</button><button type="button" id="kDown">← 变幅下俯</button></div>
      <div class="keys"><button type="button" id="kHu">R 吊钩起升</button><button type="button" id="kHd">L 吊钩下放</button></div>
      <div class="keys"><button type="button" id="kHk">M 抓起 / 放下</button></div>
      <div class="row"><label>钢索长（格）</label><b id="rH">0.60</b><output id="hookSt"></output></div>
      <div class="row"><label for="luf">变幅角度</label><input id="luf" type="range" min="-20" max="70" step="1" value="0"><output id="lufO">0°</output></div>
      <div class="row"><label for="rs">红石强度</label><input id="rs" type="range" min="0" max="15" step="1" value="0"><output id="rsO">0</output></div>
    </fieldset>
    <fieldset>
      <legend>场景</legend>
      <label class="check"><input type="checkbox" id="obs"> 路径上放一块石头</label>
      <div class="row"><label for="obsD">石头距臂端</label><input id="obsD" type="range" min="2" max="9" step="1" value="5"><output id="obsDO">5</output></div>
      <label class="check"><input type="checkbox" id="spin" checked> 一级转台慢转</label>
      <label class="check"><input type="checkbox" id="sub"> 臂端挂二级转台</label>
    </fieldset>
    <p class="note">规则与模组一致：按住伸缩键目标设到限位端，松开停；红石只在强度变化时改目标（0–15 映射 0–N）；被挡住时停在原地并取消剩余行程。伸出段套筒只渲染、无碰撞。</p>
  </aside>
</div>
__THREE__
<script>
(function(){
const TEX=__TEXJSON__;
const MODELS=__MODELJSON__;
const $=id=>document.getElementById(id);
const stage=$('stage');
const reduce=window.matchMedia&&matchMedia('(prefers-reduced-motion: reduce)').matches;

const renderer=new THREE.WebGLRenderer({antialias:true,preserveDrawingBuffer:true});
renderer.setPixelRatio(Math.min(2,window.devicePixelRatio||1));
renderer.shadowMap.enabled=true;
stage.appendChild(renderer.domElement);
const scene=new THREE.Scene();
scene.background=new THREE.Color(0x8fb4d6);
scene.fog=new THREE.Fog(0x8fb4d6,45,110);
const cam=new THREE.PerspectiveCamera(42,1,0.1,300);
cam.position.set(3.4,6.4,13.6);
const orbit=new THREE.OrbitControls(cam,renderer.domElement);
orbit.target.set(5.6,1.8,0);orbit.enableDamping=true;orbit.maxPolarAngle=Math.PI*0.49;
scene.add(new THREE.HemisphereLight(0xe8eef5,0x4a4234,0.72));
const sun=new THREE.DirectionalLight(0xfff4e0,0.8);
sun.position.set(10,22,14);sun.castShadow=true;sun.shadow.mapSize.set(2048,2048);
Object.assign(sun.shadow.camera,{left:-25,right:25,top:25,bottom:-25});scene.add(sun);

const loader=new THREE.TextureLoader();
const T={};for(const k in TEX){const t=loader.load(TEX[k]);t.magFilter=THREE.NearestFilter;t.minFilter=THREE.NearestFilter;T[k]=t;}
const MAT={};function mat(k){return MAT[k]||(MAT[k]=new THREE.MeshLambertMaterial({map:T[k],alphaTest:0.5,side:THREE.DoubleSide}));}

// Minecraft block model -> mesh (no face rotations used). Auto UVs per Minecraft's FaceBakery convention.
const FACES={
  up:   {axis:1,at:'to',  uv:p=>[p[0],p[2]]},
  down: {axis:1,at:'from',uv:p=>[p[0],16-p[2]]},
  north:{axis:2,at:'from',uv:p=>[16-p[0],16-p[1]]},
  south:{axis:2,at:'to',  uv:p=>[p[0],16-p[1]]},
  west: {axis:0,at:'from',uv:p=>[p[2],16-p[1]]},
  east: {axis:0,at:'to',  uv:p=>[16-p[2],16-p[1]]},
};
function buildModel(json,texmap){
  const g=new THREE.Group();
  for(const el of json.elements){
    for(const dir in el.faces){
      const f=el.faces[dir],F=FACES[dir];
      const tn=json.textures[f.texture.slice(1)]||'';
      const key=tn.includes('telescopic_boom_')?tn.split('telescopic_boom_')[1]:tn.split('block/')[1];
      const ax=F.axis,o=[0,1,2].filter(a=>a!==ax);
      const fixed=el[F.at][ax];
      const pts=[];
      for(const a of [el.from[o[0]],el.to[o[0]]])for(const b of [el.from[o[1]],el.to[o[1]]]){
        const p=[0,0,0];p[ax]=fixed;p[o[0]]=a;p[o[1]]=b;pts.push(p);}
      const au=pts.map(F.uv);
      const us=au.map(x=>x[0]),vs=au.map(x=>x[1]);
      const u0=Math.min(...us),u1=Math.max(...us),v0=Math.min(...vs),v1=Math.max(...vs);
      const pos=[],uv=[];
      for(const i of [0,1,3,0,3,2]){
        const p=pts[i];pos.push(p[0]/16-.5,p[1]/16-.5,p[2]/16-.5);
        const fu=(au[i][0]-u0)/((u1-u0)||1),fv=(au[i][1]-v0)/((v1-v0)||1);
        const U=f.uv[0]+fu*(f.uv[2]-f.uv[0]),V=f.uv[1]+fv*(f.uv[3]-f.uv[1]);
        uv.push(U/16,1-V/16);}
      const geo=new THREE.BufferGeometry();
      geo.setAttribute('position',new THREE.Float32BufferAttribute(pos,3));
      geo.setAttribute('uv',new THREE.Float32BufferAttribute(uv,2));geo.computeVertexNormals();
      const m=new THREE.Mesh(geo,mat(key));m.castShadow=m.receiveShadow=true;g.add(m);
    }
  }
  return g;
}

// ground: grass-ish blocks
const gc=document.createElement('canvas');gc.width=gc.height=16;const cx=gc.getContext('2d');
for(let y=0;y<16;y++)for(let x=0;x<16;x++){const r=Math.random();cx.fillStyle=r<.3?'#5f8a3c':r<.7?'#6a9845':'#77a34d';cx.fillRect(x,y,1,1);}
const gt=new THREE.CanvasTexture(gc);gt.magFilter=THREE.NearestFilter;gt.wrapS=gt.wrapT=THREE.RepeatWrapping;gt.repeat.set(80,80);
const ground=new THREE.Mesh(new THREE.PlaneGeometry(80,80),new THREE.MeshLambertMaterial({map:gt}));
ground.rotation.x=-Math.PI/2;ground.receiveShadow=true;scene.add(ground);
function solid(w,h,d,color){const m=new THREE.Mesh(new THREE.BoxGeometry(w,h,d),new THREE.MeshLambertMaterial({color}));m.castShadow=m.receiveShadow=true;return m;}
function plated(w,h,d){ // deck / cab from the flange plate texture, so the turret matches the boom
  const m=new THREE.Mesh(new THREE.BoxGeometry(w,h,d),mat('chord'));m.castShadow=m.receiveShadow=true;return m;}

const telBlock=solid(1,1,1,0x4f4e4f);telBlock.position.set(0,0.5,0);scene.add(telBlock);
const lvl1=new THREE.Group();lvl1.position.set(0,1,0);scene.add(lvl1);
const deck=solid(3,1,3,0x5a5857);deck.position.set(0,0.5,0);lvl1.add(deck);
const deckTop=solid(3.02,0.12,3.02,0x6b6664);deckTop.position.set(0,0.94,0);lvl1.add(deckTop);
const cab=solid(1,1.4,1,0x6b6664);cab.position.set(-1,1.7,-1);lvl1.add(cab);
const glass=solid(1.02,0.45,0.8,0x9cc3d8);glass.position.set(-1,1.95,-0.95);lvl1.add(glass);
const counter=solid(1,1,1,0x3a393d);counter.position.set(-1,1.5,1);lvl1.add(counter);
// boom luff hinge (变幅铰座), as in the mod: fixed brackets either side, the pin through the hinge centre, and the
// boom's foot section in the middle turning with the boom (the hinge model faces north; turned to face +x here)
const hingeM=buildModel(MODELS.hinge);hingeM.rotation.y=-Math.PI/2;hingeM.position.set(1.0,1.5,0);lvl1.add(hingeM);
const pivot=new THREE.Group();pivot.position.set(1.0,1.5,0);lvl1.add(pivot);
const foot=buildModel(MODELS.body);foot.rotation.z=-Math.PI/2;pivot.add(foot);
const boom=new THREE.Group();boom.position.set(1,0,0);pivot.add(boom);  // section 0 is the block in front of the hinge
// mast: lattice sections stood upright behind the hinge, a cable sheave on top (拉索滑轮)
const MAST_H=4;
for(let k=0;k<MAST_H;k++){const ms=buildModel(MODELS.body);ms.position.set(0,1.5+k,0);lvl1.add(ms);}
// sheaves face along the cable (+x here): the drum's axle lies across it
const mastSheave=buildModel(MODELS.sheave);mastSheave.rotation.y=-Math.PI/2;mastSheave.position.set(0,1.5+MAST_H,0);lvl1.add(mastSheave);
const mastAnchor=new THREE.Object3D();mastAnchor.position.set(0,5/16,0);mastSheave.add(mastAnchor);  // drum top
// boom-front sheave (on top of the tip section) and the cable that links itself to the mast's
const boomSheave=new THREE.Group();
const cableTex=T.cable;cableTex.wrapS=cableTex.wrapT=THREE.RepeatWrapping;
const cableMesh=new THREE.Mesh(new THREE.BoxGeometry(0.09,1,0.09),new THREE.MeshLambertMaterial({map:cableTex}));
cableMesh.castShadow=true;scene.add(cableMesh);
const sockMat=new THREE.MeshLambertMaterial({color:0x3a393d});
const sockA=new THREE.Mesh(new THREE.BoxGeometry(0.15,0.22,0.15),sockMat),sockB=sockA.clone();scene.add(sockA);scene.add(sockB);
const _a=new THREE.Vector3(),_b=new THREE.Vector3(),_up=new THREE.Vector3(0,1,0);
// turning drum skins (CraneCableRenderer.drum): octagonal prism just outside the model's drum, rope grooves scrolled
// by cable length / drum circumference, so the drums turn as the cable pays out while luffing
function drumSkin(half,flat){
  const r=flat/Math.cos(Math.PI/8),pos=[],uv=[];
  for(let k=0;k<8;k++){
    const a0=Math.PI/8+k*Math.PI/4,a1=a0+Math.PI/4;
    const y0=Math.sin(a0)*r,z0=-Math.cos(a0)*r,y1=Math.sin(a1)*r,z1=-Math.cos(a1)*r;
    const P=[[-half,y0,z0],[half,y0,z0],[half,y1,z1],[-half,y1,z1]],V=[k/8,k/8,(k+1)/8,(k+1)/8],U=[0,1,1,0];
    for(const i of [0,1,2,0,2,3]){pos.push(...P[i]);uv.push(U[i],1-V[i]);}
  }
  const geo=new THREE.BufferGeometry();geo.setAttribute('position',new THREE.Float32BufferAttribute(pos,3));
  geo.setAttribute('uv',new THREE.Float32BufferAttribute(uv,2));geo.computeVertexNormals();
  const tex=loader.load(TEX.drum);tex.magFilter=tex.minFilter=THREE.NearestFilter;tex.wrapS=tex.wrapT=THREE.RepeatWrapping;  // own texture per drum (offset differs); a clone of a still-loading texture has no image and draws black
  const mesh=new THREE.Mesh(geo,new THREE.MeshLambertMaterial({map:tex,side:THREE.DoubleSide}));mesh.castShadow=true;
  return {mesh,turn:t=>{tex.offset.y=t-Math.floor(t);}};
}
const DRUM_R=5/16,SKIN=5.75/16;
const mastDrum=drumSkin(4/16,SKIN);mastSheave.add(mastDrum.mesh);   // sheave model faces north: axle along x
function updateCable(){
  mastAnchor.getWorldPosition(_a);boomSheave.getWorldPosition(_b);
  const d=_b.clone().sub(_a),len=d.length();
  cableMesh.position.copy(_a).addScaledVector(d,0.5);
  cableMesh.quaternion.setFromUnitVectors(_up,d.normalize());
  cableMesh.scale.set(1,len,1);cableTex.repeat.set(1,len);
  const u=d.clone();sockA.quaternion.copy(cableMesh.quaternion);sockB.quaternion.copy(cableMesh.quaternion);
  sockA.position.copy(_a).addScaledVector(u,0.11);sockB.position.copy(_b).addScaledVector(u,-0.11);
  const turns=len/(2*Math.PI*DRUM_R);mastDrum.turn(turns);headDrum.turn(-turns);
}
const sections=new THREE.Group(),sleeves=new THREE.Group();boom.add(sections);boom.add(sleeves);

const payload=new THREE.Group();boom.add(payload);
// boom head (吊臂头) is the payload level here: it rides the extension; its drum is the boom's cable anchor
const head=buildModel(MODELS.head);head.rotation.y=-Math.PI/2;payload.add(head);
// boom head drum: axle 1 px up, 6 px forward of the centre (model faces north)
const headDrum=drumSkin(5/16,SKIN);headDrum.mesh.position.set(0,1/16,-6/16);head.add(headDrum.mesh);
window.drumOffsets=()=>[mastDrum.mesh.material.map.offset.y,headDrum.mesh.material.map.offset.y];
// BOOM-3 crane hook: its own level hung plumb under the head's guide sheave (CraneHoistMath: sheave centre 6.5 px below
// the head centre, radius 2 px; hook centre HANG0 = 9.5 px + rope below the sheave centre; rope ends 7 px above it)
const PIVOT_DOWN=6.5/16,HANG0=1-PIVOT_DOWN;
const hang=new THREE.Group();hang.position.set(0,-PIVOT_DOWN,0);payload.add(hang);  // turns by -luff: plumb
const ropeTex=loader.load(TEX.cable);ropeTex.magFilter=ropeTex.minFilter=THREE.NearestFilter;ropeTex.wrapS=ropeTex.wrapT=THREE.RepeatWrapping;
const ropeMesh=new THREE.Mesh(new THREE.BoxGeometry(0.09,1,0.09),new THREE.MeshLambertMaterial({map:ropeTex}));ropeMesh.castShadow=true;hang.add(ropeMesh);
const hook=buildModel(MODELS.hook);hook.rotation.y=-Math.PI/2;hang.add(hook);
const hookSock=new THREE.Mesh(new THREE.BoxGeometry(0.15,0.22,0.15),sockMat);hang.add(hookSock);
window.hookState=()=>{const a=new THREE.Vector3(),b=new THREE.Vector3(),u=new THREE.Vector3(0,1,0);hook.getWorldPosition(a);hang.getWorldPosition(b);
  u.applyQuaternion(hook.getWorldQuaternion(new THREE.Quaternion()));return {hook:a.toArray(),sheave:b.toArray(),up:u.toArray(),rope:S.rope};};
function placeHook(){if(C.held)crate.position.y=-(HANG0+S.rope)-1;const c=-(HANG0+S.rope),top=-2/16,bot=c+7/16,len=Math.max(0.01,top-bot);
  hook.position.set(0,c,0);ropeMesh.position.set(0,(top+bot)/2,0);ropeMesh.scale.set(1,len,1);
  ropeTex.repeat.set(1,len);hookSock.position.set(0,bot+0.11,0);}
const sub=new THREE.Group();sub.position.set(0,0.5,0);payload.add(sub);
const subBase=solid(0.8,0.25,0.8,0x4f4e4f);subBase.position.y=0.15;sub.add(subBase);
const subTop=new THREE.Group();subTop.position.y=0.3;sub.add(subTop);
const turret=solid(0.6,0.4,0.6,0x6b6664);turret.position.y=0.2;subTop.add(turret);
const barrel=solid(0.9,0.12,0.12,0x2f2e33);barrel.position.set(0.55,0.25,0);subTop.add(barrel);
const stone=solid(1,1,1,0x7d7d7d);boom.add(stone);
// C2 cargo: a crate on the ground; M (or the button) grabs it when the hook sits on it, again sets it down where it hangs
const crate=solid(0.98,0.98,0.98,0x9a6b3b);crate.position.set(8,0.49,0);scene.add(crate);
const C={held:false,msg:''};
function hookToggle(){const hp=new THREE.Vector3();hook.getWorldPosition(hp);
  if(!C.held){const cp=crate.position;const bottom=hp.y-7/16;
    if(Math.hypot(hp.x-cp.x,hp.z-cp.z)<0.5&&Math.abs(bottom-(cp.y+0.49))<0.2){
      // keep its world orientation: the hook level only turns about Y with the crane, cancel that heading now
      hang.add(crate);crate.position.set(0,hook.position.y-1,0);crate.rotation.set(0,-S.yaw,0);C.yaw0=S.yaw;C.held=true;C.msg='已挂上货物';}
    else C.msg='吊钩正下方没有可抓的方块';}
  else{const w=new THREE.Vector3();crate.getWorldPosition(w);scene.add(crate);
    crate.position.set(Math.round(w.x),Math.floor(w.y)+0.49,Math.round(w.z));
    crate.rotation.set(0,Math.round((S.yaw-C.yaw0)/(Math.PI/2))*Math.PI/2,0);  // nearest quarter
    C.held=false;C.msg='货物已放下';}}

const S={n:4,e:0,target:0,speed:2,hold:0,blocked:false,lastRs:-1,yaw:-0.35,luff:0,luffT:0,rope:0.6,ropeT:0.6,hookStop:false};
const ROPE_MAX=16,ROPE_SLEW=2;  // CraneHoistMath.DEFAULT_MAX / DEFAULT_SLEW
const LUFF_MIN=-20,LUFF_MAX=70,LUFF_SLEW=15;  // demo range; the mod defaults to +-80 deg at 15 deg/s
function buildSections(){
  sections.clear();
  for(let k=0;k<S.n;k++){
    const m=buildModel(MODELS[k===S.n-1?'tip':'body']);
    m.rotation.z=-Math.PI/2;            // model front (+Y) -> boom direction (+X)
    m.position.set(k,0,0);sections.add(m);
  }
  // the boom's cable anchor is the boom head's drum centre (on the payload level, so it rides the extension)
  // CraneCableRenderer.anchor: the boom head's drum, rear-top (4.5 px up, 2.5 px forward of the block centre)
  boomSheave.position.set(2.5/16,4.5/16,0);payload.add(boomSheave);
  $('tgt').max=S.n;$('rN').textContent=S.n;$('obsD').max=Math.max(2,2*S.n+1);
  if(+$('obsD').value>+$('obsD').max)$('obsD').value=$('obsD').max;
}
function quad(g,key,a,b,c,d,v0){
  // a,b at the cell's inner end (texture v0), c,d at its outer end (v 1); three uv y = 1 - v
  const pos=[...a,...b,...c,...a,...c,...d],uv=[0,1-v0,1,1-v0,1,0,0,1-v0,1,0,0,0];
  const geo=new THREE.BufferGeometry();geo.setAttribute('position',new THREE.Float32BufferAttribute(pos,3));
  geo.setAttribute('uv',new THREE.Float32BufferAttribute(uv,2));geo.computeVertexNormals();
  const m=new THREE.Mesh(geo,mat(key));m.castShadow=true;g.add(m);}
function chordBar(s0,s1,ya,za,v0){ // a 1 px bar along x with the chord texture cut like the panels
  const BAR=1.5/16,h=BAR/2,P=(s,y,z)=>[s,ya+y,za+z];
  quad(sleeves,'inner_chord',P(s0,-h,h),P(s0,h,h),P(s1,h,h),P(s1,-h,h),v0);
  quad(sleeves,'inner_chord',P(s0,-h,-h),P(s0,h,-h),P(s1,h,-h),P(s1,-h,-h),v0);
  quad(sleeves,'inner_chord',P(s0,h,-h),P(s0,h,h),P(s1,h,h),P(s1,h,-h),v0);
  quad(sleeves,'inner_chord',P(s0,-h,-h),P(s0,-h,h),P(s1,-h,h),P(s1,-h,-h),v0);}
// TelescopicBoomMath.sleeves: the inner section = N one-block cells inside the outer sections, sliding out by e
// (cell i spans [e-N+i, e-N+i+1] from the tip face); 14 px, 1.5 px chords + cutout lattice panels
function buildSleeves(){
  sleeves.clear();const n=S.n,e=S.e;
  const face=n-0.5,BAR=1.5/16,h=0.4375;
  for(let i=0;i<n;i++){
    const s0=face+e-n+i,s1=s0+1,v0=0,p=h-BAR/2,q=h-BAR;
    const P=(s,y,z)=>[s,y,z];
    quad(sleeves,'inner_lattice',P(s0,p,-q),P(s0,p,q),P(s1,p,q),P(s1,p,-q),v0);
    quad(sleeves,'inner_lattice',P(s0,-q,p),P(s0,q,p),P(s1,q,p),P(s1,-q,p),v0);
    quad(sleeves,'inner_lattice',P(s0,-p,-q),P(s0,-p,q),P(s1,-p,q),P(s1,-p,-q),v0);
    quad(sleeves,'inner_lattice',P(s0,-q,-p),P(s0,q,-p),P(s1,q,-p),P(s1,-q,-p),v0);
    for(const ya of [-h+BAR/2,h-BAR/2])for(const za of [-h+BAR/2,h-BAR/2])chordBar(s0,s1,ya,za,v0);
  }
}
function obstacleFree(){return $('obs').checked?Math.max(0,+$('obsD').value-1):Infinity;}
function setTarget(v){S.target=Math.max(0,Math.min(S.n,v));S.blocked=false;}

$('segN').addEventListener('click',ev=>{const b=ev.target.closest('button');if(!b)return;
  [...$('segN').children].forEach(x=>x.setAttribute('aria-pressed',x===b));
  S.n=+b.dataset.n;S.e=Math.min(S.e,S.n);S.target=Math.min(S.target,S.n);buildSections();});
$('spd').addEventListener('input',()=>{S.speed=+$('spd').value;$('spdO').textContent=S.speed.toFixed(2);});
$('tgt').addEventListener('input',()=>setTarget(+$('tgt').value));
$('rs').addEventListener('input',()=>{const v=+$('rs').value;$('rsO').textContent=v;if(v!==S.lastRs){S.lastRs=v;setTarget(v/15*S.n);}});
$('obsD').addEventListener('input',()=>$('obsDO').textContent=$('obsD').value);
function press(dir,on){S.hold=on?dir:0;$('kOut').classList.toggle('on',on&&dir>0);$('kIn').classList.toggle('on',on&&dir<0);
  if(on)setTarget(dir>0?S.n:0);else S.target=S.e;}
for(const [id,dir] of [['kOut',1],['kIn',-1]]){const b=$(id);
  b.addEventListener('pointerdown',e=>{try{b.setPointerCapture(e.pointerId);}catch(_){}press(dir,true);});
  b.addEventListener('pointerup',()=>press(dir,false));b.addEventListener('pointercancel',()=>press(dir,false));
  b.addEventListener('keydown',e=>{if(e.key===' '||e.key==='Enter'){e.preventDefault();if(!e.repeat)press(dir,true);}});
  b.addEventListener('keyup',e=>{if(e.key===' '||e.key==='Enter')press(dir,false);});}
addEventListener('keydown',e=>{if(e.target.tagName==='INPUT')return;if(e.key==='ArrowUp'||e.key==='ArrowDown'){e.preventDefault();if(!e.repeat)press(e.key==='ArrowUp'?1:-1,true);}
  if(e.key==='ArrowRight'||e.key==='ArrowLeft'){e.preventDefault();if(!e.repeat)luffKey(e.key==='ArrowRight'?1:-1,true);}});
addEventListener('keyup',e=>{if(e.key==='ArrowUp'||e.key==='ArrowDown')press(0,false);if(e.key==='ArrowRight'||e.key==='ArrowLeft')luffKey(0,false);
  if(e.key==='r'||e.key==='R'||e.key==='l'||e.key==='L')hoistKey(0,false);});
addEventListener('keydown',e=>{if(e.target.tagName==='INPUT'||e.repeat)return;
  if(e.key==='r'||e.key==='R')hoistKey(1,true);if(e.key==='l'||e.key==='L')hoistKey(-1,true);
  if(e.key==='m'||e.key==='M')hookToggle();});
$('kHk').addEventListener('click',hookToggle);
// R hauls the hook in (rope -> 0), L lets it down (rope -> 16); release: stop (OrdinanceTelNestOps.driveHoists)
function hoistKey(dir,on){$('kHu').classList.toggle('on',on&&dir>0);$('kHd').classList.toggle('on',on&&dir<0);
  if(on){S.ropeT=dir>0?0:ROPE_MAX;S.hookStop=false;}else S.ropeT=S.rope;}
for(const [id,dir] of [['kHu',1],['kHd',-1]]){const b=$(id);
  b.addEventListener('pointerdown',e=>{try{b.setPointerCapture(e.pointerId);}catch(_){}hoistKey(dir,true);});
  b.addEventListener('pointerup',()=>hoistKey(dir,false));b.addEventListener('pointercancel',()=>hoistKey(dir,false));}
function luffKey(dir,on){$('kUp').classList.toggle('on',on&&dir>0);$('kDown').classList.toggle('on',on&&dir<0);
  S.luffT=on?(dir>0?LUFF_MAX:LUFF_MIN):S.luff;}
for(const [id,dir] of [['kUp',1],['kDown',-1]]){const b=$(id);
  b.addEventListener('pointerdown',e=>{try{b.setPointerCapture(e.pointerId);}catch(_){}luffKey(dir,true);});
  b.addEventListener('pointerup',()=>luffKey(dir,false));b.addEventListener('pointercancel',()=>luffKey(dir,false));}
$('luf').addEventListener('input',()=>{S.luffT=+$('luf').value;});
// preview automation (screenshots): fixed pose
window.boomView=function(p,t){cam.position.set(...p);orbit.target.set(...t);};
window.boomCam=function(){cam.position.set(5.2,3.4,4.6);orbit.target.set(4.4,2.4,0.6);};
window.boomPose=function(o){if(o.n){S.n=o.n;buildSections();}S.e=S.target=Math.min(S.n,o.e||0);
  S.luff=S.luffT=o.luff||0;if(o.rope!=null)S.rope=S.ropeT=o.rope;
  $('spin').checked=!!o.spin;$('sub').checked=o.sub!==false;S.yaw=o.yaw==null?S.yaw:o.yaw;};

function resize(){const w=stage.clientWidth,h=stage.clientHeight;renderer.setSize(w,h,false);cam.aspect=w/h;cam.updateProjectionMatrix();}
new ResizeObserver(resize).observe(stage);
buildSections();
let last=performance.now(),acc=0;
function tick(){const ls=LUFF_SLEW/20;S.luff+=Math.max(-ls,Math.min(ls,S.luffT-S.luff));
  // hoist: lowering stops when the hook's bottom (or the crate it carries) would go into the ground (y 0) or the crate
  const hs=ROPE_SLEW/20,w=new THREE.Vector3();hang.getWorldPosition(w);
  const over=!C.held&&Math.hypot(w.x-crate.position.x,w.z-crate.position.z)<0.5?crate.position.y+0.49:0;
  const hfree=w.y-HANG0-7/16-over-(C.held?1:0);
  let nr=S.rope+Math.max(-hs,Math.min(hs,S.ropeT-S.rope));
  if(nr>S.rope&&nr>hfree){nr=Math.max(S.rope,hfree);S.ropeT=nr;S.hookStop=true;}
  S.rope=Math.max(0,Math.min(ROPE_MAX,nr));const step=S.speed/20;let next=S.e+Math.max(-step,Math.min(step,S.target-S.e));const free=obstacleFree();
  if(next>S.e&&next>free){next=Math.max(S.e,Math.min(next,free));if(next>=free-1e-6){S.target=next;S.blocked=true;}}
  S.e=Math.max(0,Math.min(S.n,next));}
function frame(now){
  const dt=Math.min(0.1,(now-last)/1000);last=now;acc+=dt;while(acc>=0.05){tick();acc-=0.05;}
  if($('spin').checked&&!reduce)S.yaw+=dt*0.25;
  lvl1.rotation.y=S.yaw;pivot.rotation.z=S.luff*Math.PI/180;hang.rotation.z=-pivot.rotation.z;
  $('lufO').textContent=Math.round(S.luff)+'°';if(document.activeElement!==$('luf'))$('luf').value=Math.round(S.luff);sub.visible=$('sub').checked;subTop.rotation.y=Math.sin(now/1400)*0.9;
  payload.position.set(S.n-0.5+S.e+0.5,0,0);
  stone.visible=$('obs').checked;stone.position.set(S.n-0.5+ +$('obsD').value+0.5,0,0);
  buildSleeves();
  $('rE').textContent=S.e.toFixed(2);$('rL').textContent=(S.n+S.e).toFixed(2);
  $('barE').style.width=(S.e/S.n*50)+'%';$('tgtO').textContent=S.target.toFixed(2);
  const moving=Math.abs(S.target-S.e)>1e-3,st=$('state');st.classList.toggle('stop',S.blocked);
  st.textContent=S.blocked?`被挡住 · 停在 ${S.e.toFixed(2)} 格，剩余行程已取消`:(moving?`${S.target>S.e?'伸出':'收回'}中 · 目标 ${S.target.toFixed(2)} 格`:`停止 · 目标 ${S.target.toFixed(2)} 格`);
  $('hud').innerHTML=`<b>${S.n}</b> 节 · 收回 <b>${S.n}</b> 格 · 全伸 <b>${2*S.n}</b> 格 · 当前 <b>${(S.n+S.e).toFixed(2)}</b> 格<br>拖动旋转视角 · 滚轮缩放 · 键盘 ↑/↓ 伸缩 · ←/→ 变幅 · R/L 吊钩起升/下放 · M 抓放`;
  placeHook();$('rH').textContent=S.rope.toFixed(2);$('hookSt').textContent=C.msg||(S.hookStop?'吊钩落地，已停':'');
  updateCable();orbit.update();renderer.render(scene,cam);requestAnimationFrame(frame);}
resize();requestAnimationFrame(frame);
})();
</script>
'''


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--three", required=True)
    ap.add_argument("--out", required=True)
    ap.add_argument("--offline", action="store_true")
    a = ap.parse_args()
    tex = {k: "data:image/png;base64," + base64.b64encode((RES / f"textures/block/telescopic_boom_{k}.png").read_bytes()).decode()
           for k in TEXTURES}
    tex["cable"] = "data:image/png;base64," + base64.b64encode((RES / "textures/block/crane_cable.png").read_bytes()).decode()
    for k in ("crane_cable", "crane_hook_plate"):
        tex[k] = "data:image/png;base64," + base64.b64encode((RES / f"textures/block/{k}.png").read_bytes()).decode()
    models = {"hinge": json.loads((RES / "models/block/boom_luff_hinge.json").read_text(encoding="utf-8")),
              "sheave": json.loads((RES / "models/block/crane_cable_sheave.json").read_text(encoding="utf-8")),
              "head": json.loads((RES / "models/block/crane_boom_head.json").read_text(encoding="utf-8")),
              "hook": json.loads((RES / "models/block/crane_hook.json").read_text(encoding="utf-8")),
              "body": json.loads((RES / "models/block/telescopic_boom.json").read_text(encoding="utf-8")),
              "tip": json.loads((RES / "models/block/telescopic_boom_tip.json").read_text(encoding="utf-8"))}
    three = Path(a.three)
    if a.offline:
        lib = ("<script>/* three.js r128, MIT, https://threejs.org */\n" + (three / "three.min.js").read_text(encoding="utf-8")
               + "\n</script>\n<script>\n" + (three / "OrbitControls.js").read_text(encoding="utf-8") + "\n</script>")
        head = '<!doctype html>\n<html lang="zh-CN"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">\n'
        page = head + PAGE.replace("__THREE__", lib)
        page = page.replace("<div class=\"app\">", "</head><body>\n<div class=\"app\">", 1) + "</body></html>\n"
    else:
        lib = ('<script src="https://cdn.jsdelivr.net/npm/three@0.128.0/build/three.min.js"></script>\n'
               '<script src="https://cdn.jsdelivr.net/npm/three@0.128.0/examples/js/controls/OrbitControls.js"></script>')
        page = PAGE.replace("__THREE__", lib)
    page = page.replace("__TEXJSON__", json.dumps(tex)).replace("__MODELJSON__", json.dumps(models))
    Path(a.out).write_text(page, encoding="utf-8")
    print("wrote", a.out, len(page))


if __name__ == "__main__":
    main()
