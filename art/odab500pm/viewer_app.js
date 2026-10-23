import * as THREE from './viewer/three.module.js';
import {OrbitControls} from './viewer/OrbitControls.js';
import {GLTFLoader} from './viewer/GLTFLoader.js';
import {FuelAirEffect,loadResources} from './fx/effect.js';
import {EffectCompositor} from './fx/post.js';
import {sample,clamp,smooth,stageTime} from './fx/timeline.js';
const $=s=>document.querySelector(s),params=new URLSearchParams(location.search);if(params.has('record'))document.body.classList.add('recording');
const stage=$('#stage'),renderer=new THREE.WebGLRenderer({antialias:true,preserveDrawingBuffer:true,alpha:true,powerPreference:'high-performance'});renderer.setPixelRatio(1);renderer.outputColorSpace=THREE.LinearSRGBColorSpace;renderer.toneMapping=THREE.NoToneMapping;stage.prepend(renderer.domElement);
const scene=new THREE.Scene();scene.background=new THREE.Color(0x303c43);scene.fog=new THREE.Fog(0x303c43,80,230);
const camera=new THREE.PerspectiveCamera(46,1,.1,320);const controls=new OrbitControls(camera,renderer.domElement);controls.enableDamping=false;controls.maxDistance=160;controls.minDistance=2;
scene.add(new THREE.HemisphereLight(0xb5ced5,0x31362c,2.7));const sun=new THREE.DirectionalLight(0xffe0b8,2.1);sun.position.set(-35,50,25);scene.add(sun);
function box(x,y,z,w,h,d,color){const m=new THREE.Mesh(new THREE.BoxGeometry(w,h,d),new THREE.MeshStandardMaterial({color,roughness:.95}));m.position.set(x,y+h/2,z);scene.add(m);return m;}
const ground=new THREE.Mesh(new THREE.PlaneGeometry(350,350),new THREE.MeshStandardMaterial({color:0x434a3d,roughness:1}));ground.rotation.x=-Math.PI/2;scene.add(ground);
box(0,.005,0,180,.02,8,0x41474a);box(-14,.008,0,7,.02,180,0x41474a);
for(let z=-70;z<=70;z+=9)box(-14,.03,z,.16,.01,3,0xaaa893);
for(let x=-70;x<=70;x+=9)box(x,.03,0,3,.01,.15,0xaaa893);
// Quiet town silhouettes give scale and catch the transient light.
for(let i=0;i<28;i++){
 const a=i*2.399963,r=27+(i%5)*8,x=Math.cos(a)*r,z=Math.sin(a)*r,w=5+(i%3),h=3.2+(i%4)*1.4,d=5+(i%4);
 const b=box(x,0,z,w,h,d,[0x68716b,0x5d6867,0x77786d,0x525c5d][i%4]);box(x,h,z,w+.2,.25,d+.2,0x363d3c);
 for(let k=0;k<3;k++)box(x-w*.31+k*w*.31,1.1,z+d/2+.02,.72,1.1,.035,0x252e30);
}
for(let i=0;i<18;i++){let a=i*2.7,r=34+(i%7)*6,x=Math.cos(a)*r,z=Math.sin(a)*r;box(x,0,z,.28,3,.28,0x3b3c31);const tree=new THREE.Mesh(new THREE.ConeGeometry(1.9,6,7),new THREE.MeshStandardMaterial({color:0x344337,roughness:1}));tree.position.set(x,5,z);scene.add(tree);}
// Fixed one-block and person-height scale markers beside the yard.
for(let i=0;i<4;i++)box(16+i*1.1,0,7,1,1,1,0x6f786d);
box(14,0,7,.45,1.4,.28,0x66705e);const head=new THREE.Mesh(new THREE.SphereGeometry(.16,10,8),new THREE.MeshStandardMaterial({color:0x929584}));head.position.set(14,1.58,7);scene.add(head);
const initial=await fetch('./fx/preset.json').then(r=>r.json());let config=structuredClone(initial);const resources=await loadResources();const effect=new FuelAirEffect(config,resources);scene.add(effect.scene);const compositor=new EffectCompositor(renderer);
const loader=new GLTFLoader();const [rigAsset,bodyAsset,animAsset]=await Promise.all(['odab500pm_rig.glb','odab500pm.glb','parachute_deploy.glb'].map(f=>loader.loadAsync(f)));const rig=rigAsset.scene,body=bodyAsset.scene;scene.add(rig,body);const rigRoot=rig.getObjectByName('DROP_RIG');let time=0,playing=false,mode='full',auto=true;
const stages=['mist','fire','smoke','shockwave','dust','embers'],names=['气雾','火球','烟柱','冲击环','扬尘','火星'];
for(let i=0;i<stages.length;i++){const label=document.createElement('label');label.innerHTML=`<input type="checkbox" checked data-layer="${stages[i]}">${names[i]}`;$('#layers').append(label);label.querySelector('input').onchange=e=>{effect.visibility[stages[i]]=e.target.checked;draw()};}
function setMorph(u){rig.traverse(o=>{if(o.morphTargetInfluences){const k=o.morphTargetDictionary?.deploy;if(k!==undefined)o.morphTargetInfluences[k]=u;}});}
function resize(){let w=stage.clientWidth,h=stage.clientHeight;renderer.setSize(w,h);camera.aspect=w/h;camera.updateProjectionMatrix();compositor.resize(w,h);}
window.addEventListener('resize',resize);resize();
function viewCamera(s){
 if(!auto)return;
 if(mode==='model'){camera.position.set(-3.1,1.6,3.2);controls.target.set(0,0,0);}
 else if(mode==='parachute'){camera.position.set(8,4,10);controls.target.set(0,1.8,0);}
 else if(mode==='full'||mode==='drop'){
  const widen=smooth((time-(config.stages.mist.start-1.4))/2.2),y=s.position[1];camera.position.set(9+34*widen,y+3+(25-y-3)*widen,13+35*widen);controls.target.set(0,y+1+(9-y-1)*widen,0);
 }else {camera.position.set(45,24,49);controls.target.set(0,mode==='smoke'?14:6,0);}
 controls.update();
 if(mode==='full'&&s.shake){camera.position.x+=Math.sin(time*97)*s.shake;camera.position.y+=Math.sin(time*113)*s.shake;camera.lookAt(controls.target);}
}
function draw(){
 effect.mode=['model','parachute','drop'].includes(mode)?'none':mode;const s=effect.setTime(time);rig.visible=((mode==='full'||mode==='drop')&&s.bombVisible)||mode==='parachute';body.visible=mode==='model';body.rotation.set(0,0,Math.PI/2);rigRoot.rotation.set(...s.rotation);rigRoot.position.fromArray(mode==='parachute'?[0,0,0]:s.position);setMorph(mode==='parachute'?smooth((time-config.stages.parachute.start)/(config.stages.parachute.duration*.264)):s.deploy);
 if(mode==='model'||mode==='parachute'){ground.visible=false;scene.fog=null;scene.children.forEach(o=>{if(o.userData.environment)o.visible=false})}else{ground.visible=true;scene.fog=new THREE.Fog(0x303c43,80,230)}
 // Environment meshes are hidden only for isolated model inspection.
 for(const o of scene.children)if(o!==rig&&o!==body&&o!==ground&&o!==effect.scene&&o.type==='Mesh')o.visible=!['model','parachute'].includes(mode);
 viewCamera(s);compositor.render(scene,camera,effect);$('#scrub').value=time;$('#clock').textContent=time.toFixed(2)+' s';$('#phase').textContent=mode==='model'?'ODAB-500PM':mode==='parachute'?'降落伞展开':s.stage;$('#sub').textContent=mode==='full'?'先伞降 · 再气雾 · 最后引燃':mode==='model'?'独立弹体 / 可编辑网格':mode==='parachute'?'独立伞面与伞绳 / 同步连接点':'单层预览 / 可调阶段参数';return s;
}
function setMode(m){mode=m;$('#mode').value=m;auto=true;$('#autoCamera').checked=true;if(m==='full'||m==='model')time=0;else time=stageTime(m,m==='parachute'?.3:.45,config);draw();}
$('#mode').onchange=e=>setMode(e.target.value);$('#autoCamera').onchange=e=>{auto=e.target.checked;draw()};controls.addEventListener('start',()=>{auto=false;$('#autoCamera').checked=false});controls.addEventListener('change',()=>{if(!auto)draw()});
$('#wide').onclick=()=>{auto=false;$('#autoCamera').checked=false;camera.position.set(55,32,60);controls.target.set(0,10,0);controls.update();draw()};$('#close').onclick=()=>{auto=false;$('#autoCamera').checked=false;camera.position.set(22,15,26);controls.target.set(0,7,0);controls.update();draw()};
$('#play').onclick=()=>{playing=!playing;$('#play').textContent=playing?'暂停':'播放'};$('#restart').onclick=()=>{time=mode==='full'?0:mode==='model'?0:config.stages[mode].start;playing=true;$('#play').textContent='暂停';draw()};$('#scrub').oninput=e=>{time=+e.target.value;playing=false;$('#play').textContent='播放';draw()};
function duration(){return Math.max(22,...Object.values(config.stages).map(s=>s.start+s.duration+(s.hold||0)))}
function controlsForStage(){const name=$('#editStage').value,s=config.stages[name];$('#parameters').innerHTML='';const labels={start:'开始时间',duration:'持续时间',hold:'扩散后停留',radius:'视觉尺寸',density:'体积密度',intensity:'火光强度',opacity:'透明度'};
 for(const [key,value] of Object.entries(s)){const l=document.createElement('label');l.textContent=labels[key]||key;const input=document.createElement('input');input.type='number';input.min=key==='start'?'0':'0.05';input.max=key==='radius'?'45':key==='start'||key==='duration'?'60':'10';input.step='.05';input.value=value;l.append(input);$('#parameters').append(l);input.onchange=()=>{
  const v=+input.value;if(!Number.isFinite(v)||v<+input.min)return;const previousFire=config.stages.fire.start,previousEnd=s.start+s.duration;s[key]=Math.min(+input.max,v);
  if(['drop','parachute'].includes(name)&&['start','duration'].includes(key)){const delta=s.start+s.duration-previousEnd;for(const n of (name==='drop'?['parachute','mist','fire','smoke','shockwave','dust']:['mist','fire','smoke','shockwave','dust']))config.stages[n].start+=delta;}
  if(name==='mist'&&['start','duration','hold'].includes(key)){const newFire=s.start+s.duration+s.hold,delta=newFire-previousFire;for(const n of ['fire','smoke','shockwave','dust'])config.stages[n].start+=delta;}
  $('#scrub').max=duration();draw();};}
}
$('#editStage').onchange=controlsForStage;controlsForStage();
for(const key of ['bloom','heat','shake'])$('#'+key).value=config.post[key];
for(const key of ['bloom','heat','shake'])$('#'+key).oninput=e=>{config.post[key]=+e.target.value;draw()};
$('#quality').onchange=e=>{config.budget.volumeSteps={low:32,medium:56,high:72}[e.target.value];draw()};
function saveJSON(){const a=document.createElement('a');a.href=URL.createObjectURL(new Blob([JSON.stringify(config,null,2)],{type:'application/json'}));a.download='fuel_air_preset.json';a.click();setTimeout(()=>URL.revokeObjectURL(a.href),1000)}$('#save').onclick=saveJSON;
function applyConfig(c){
 for(const name of Object.keys(initial.stages)){
  const s=c.stages?.[name];if(!s)throw Error('缺少阶段 '+name);
  for(const [k,v] of Object.entries(s))if(!Number.isFinite(v)||v<0||(['duration','radius','density'].includes(k)&&v<=0))throw Error('阶段参数无效 '+name+'/'+k);
 }
 if(!c.post||!c.budget||!Array.isArray(c.anchor)||c.anchor.length!==3||!c.anchor.every(Number.isFinite))throw Error('参数结构不完整');
 if(!Object.values(c.post).every(v=>Number.isFinite(v)&&v>=0)||!Number.isFinite(c.budget.volumeSteps)||c.budget.volumeSteps<16||c.budget.volumeSteps>80)throw Error('渲染参数无效');
 config=c;effect.config=config;$('#scrub').max=duration();controlsForStage();for(const key of ['bloom','heat','shake'])$('#'+key).value=config.post[key];draw();}
$('#reset').onclick=()=>applyConfig(structuredClone(initial));$('#loadPreset').onchange=async e=>{try{applyConfig(JSON.parse(await e.target.files[0].text()));$('#error').textContent=''}catch(err){$('#error').textContent=err.message}};
let prev=performance.now();function animate(now){const dt=Math.min(.1,(now-prev)/1000);prev=now;if(playing){time+=dt;if(time>duration()){time=duration();playing=false;$('#play').textContent='播放'}draw()}requestAnimationFrame(animate)}
window.reviewSetTime=(t,m=mode)=>{mode=m;$('#mode').value=m;time=t;playing=false;auto=true;return draw()};
window.reviewState=()=>({time,mode,state:effect.state,visible:Object.fromEntries(Object.entries(effect.volumes).map(([k,m])=>[k,m.visible])),clips:animAsset.animations.map(a=>({name:a.name,duration:a.duration,tracks:a.tracks.length})),meshes:rigAsset.scene.children.length,rendererInfo:renderer.info.render,glError:renderer.getContext().getError()});
window.reviewConfig=()=>structuredClone(config);window.reviewApplyConfig=applyConfig;window.reviewVisibility=(name,on)=>{effect.visibility[name]=on;draw()};
window.reviewConnections=()=>{
 rig.updateMatrixWorld(true);const attach=rig.getObjectByName('PARACHUTE_ATTACHMENT').getWorldPosition(new THREE.Vector3()),ch=rig.getObjectByName('PARACHUTE').getWorldPosition(new THREE.Vector3());
 const canopy=rig.getObjectByName('Canopy_24_gores');let max=0;
 const cap=[];for(let j=0;j<canopy.geometry.attributes.position.count;j++)cap.push(canopy.getVertexPosition(j,new THREE.Vector3()));
 for(let i=0;i<24;i++){
  const line=rig.getObjectByName('Suspension_line_'+String(i).padStart(2,'0')),vs=[];
  for(let j=0;j<line.geometry.attributes.position.count;j++)vs.push(line.getVertexPosition(j,new THREE.Vector3()));
  const ymax=Math.max(...vs.map(v=>v.y)),unique=new Map();for(const v of vs)if(v.y>ymax*.7)unique.set(v.toArray().map(x=>x.toFixed(6)).join(),v);
  const end=[...unique.values()].reduce((a,v)=>a.add(v),new THREE.Vector3()).multiplyScalar(1/unique.size);
  max=Math.max(max,Math.min(...cap.map(v=>end.distanceTo(v))));
 }
 return {knotError:attach.distanceTo(ch),canopyEndpointError:max,morph:canopy.morphTargetInfluences[0]};};
window.odab={renderer,scene,camera,effect,compositor,config,rig,body,animAsset,resources,draw};window.odabReady=true;draw();requestAnimationFrame(animate);
