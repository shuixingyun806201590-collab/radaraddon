import * as T from 'three';import{mergeGeometries}from'../../fab_glide_kit/preview/vendor/BufferGeometryUtils.js';import{OrbitControls}from'../../fab_glide_kit/preview/vendor/OrbitControls.js';
const scene=new T.Scene();scene.background=new T.Color('#bcc4c3');scene.fog=new T.Fog('#bcc4c3',170,360);
const renderer=new T.WebGLRenderer({antialias:true,preserveDrawingBuffer:true});renderer.setSize(innerWidth,innerHeight);renderer.setPixelRatio(Math.min(devicePixelRatio,1.5));renderer.outputColorSpace=T.SRGBColorSpace;renderer.shadowMap.enabled=true;renderer.shadowMap.type=T.PCFSoftShadowMap;renderer.shadowMap.autoUpdate=false;renderer.toneMapping=T.ACESFilmicToneMapping;renderer.toneMappingExposure=1.12;document.body.appendChild(renderer.domElement);
const camera=new T.PerspectiveCamera(35,innerWidth/innerHeight,.1,500),controls=new OrbitControls(camera,renderer.domElement);controls.enableDamping=true;controls.minDistance=12;controls.maxDistance=240;controls.maxPolarAngle=Math.PI*.49;
scene.add(new T.HemisphereLight(0xe7f0f4,0x737b70,2.2));const sun=new T.DirectionalLight(0xffedcf,2.6);sun.position.set(-55,90,-40);sun.castShadow=true;sun.shadow.mapSize.set(2048,2048);Object.assign(sun.shadow.camera,{left:-100,right:100,top:100,bottom:-100,near:1,far:300});sun.shadow.bias=-.0004;scene.add(sun);
const root=new T.Group();scene.add(root);let current='PAC_0',turn=false,angle=0,dirty=true;controls.addEventListener('change',()=>dirty=true);const layouts=(await(await fetch('layouts.json')).json()).plans;
const source='../../../src/main/resources/data/radaraddon/campaign_structures/',assets={};for(const p of Object.values(layouts))for(const[b]of p.pieces)if(!assets[b])assets[b]=await(await fetch(source+b+'.json')).json();
const jsons=new Map(),models=new Map(),texs=new Map(),states=new Map();let textureFallback=false;
async function json(path){if(!jsons.has(path))jsons.set(path,fetch('_minecraft/'+path+'.json').then(r=>{if(!r.ok)throw Error(path);return r.json()}).catch(()=>null));return jsons.get(path)}
async function model(id){id=id.replace('minecraft:','');if(models.has(id))return models.get(id);let j=id.startsWith('radaraddon:')?await(await fetch('../../../src/main/resources/assets/radaraddon/models/'+id.split(':')[1]+'.json')).json():await json('models/'+id);if(!j)return null;let parent=j.parent?await model(j.parent):{};let out={...parent,...j,textures:{...(parent?.textures||{}),...(j.textures||{})}};models.set(id,out);return out;}
function parse(s){const [name,props]=s.replace('minecraft:','').split('[');return{name,p:Object.fromEntries((props||'').replace(']','').split(',').filter(Boolean).map(v=>v.split('=')))};}
function matches(when,p){if(!when)return true;if(when.OR)return when.OR.some(x=>matches(x,p));if(when.AND)return when.AND.every(x=>matches(x,p));return Object.entries(when).every(([k,v])=>String(v).split('|').includes(p[k]??({half:'bottom',shape:'straight',open:'false',powered:'false',waterlogged:'false',up:'true',type:'bottom',axis:'y',hanging:'false',north:'false',east:'false',south:'false',west:'false'}[k]||'north')))}
async function stateModels(s){if(states.has(s))return states.get(s);if(s.startsWith('radaraddon:')){const out=[{m:await model(s)}];states.set(s,out);return out;}const{name,p}=parse(s);let j=await json('blockstates/'+name),out=[];if(j?.variants){const keys=Object.keys(j.variants);let key=keys.find(k=>matches(Object.fromEntries(k.split(',').filter(Boolean).map(v=>v.split('='))),p));let v=j.variants[key??keys[0]];out.push(Array.isArray(v)?v[0]:v)}if(j?.multipart)for(let part of j.multipart)if(matches(part.when,p))out.push(Array.isArray(part.apply)?part.apply[0]:part.apply);if(!out.length)out=[{model:'block/'+name}];out=await Promise.all(out.map(async a=>({...a,m:await model(a.model)})));states.set(s,out);return out}
function textureName(s,m){let i=0;while(s?.startsWith('#')&&i++<12)s=m.textures?.[s.slice(1)];return s?.replace('minecraft:','')||'block/stone'}
async function material(name){if(texs.has(name))return texs.get(name);let mat=new T.MeshStandardMaterial({roughness:1,side:T.DoubleSide,alphaTest:.5});texs.set(name,mat);try{const tex=await new T.TextureLoader().loadAsync(name.startsWith('radaraddon:')?'../../../src/main/resources/assets/radaraddon/textures/'+name.split(':')[1]+'.png':'_minecraft/textures/'+name+'.png');tex.magFilter=T.NearestFilter;tex.minFilter=T.NearestMipmapNearestFilter;tex.colorSpace=T.SRGBColorSpace;mat.map=tex;if(name.includes('leaves')||name.includes('glass')||name.includes('lantern')||name.includes('door')||name.includes('chain')||name.includes('iron_bars')){mat.alphaTest=.5;mat.transparent=false;}mat.needsUpdate=true}catch(e){textureFallback=true;mat.color.set(name.includes('planks')?'#8c6945':name.includes('terracotta')?'#c3ab91':name.includes('grass')?'#7a9754':name.includes('leaves')?'#526f3b':'#999d8a')}return mat}
const faceCorners={east:[[1,1,1],[1,1,0],[1,0,0],[1,0,1]],west:[[0,1,0],[0,1,1],[0,0,1],[0,0,0]],up:[[0,1,1],[1,1,1],[1,1,0],[0,1,0]],down:[[0,0,0],[1,0,0],[1,0,1],[0,0,1]],south:[[0,1,1],[1,1,1],[1,0,1],[0,0,1]],north:[[1,1,0],[0,1,0],[0,0,0],[1,0,0]]};
function defaultUV(face,f,t){return face==='up'||face==='down'?[f[0],f[2],t[0],t[2]]:face==='east'||face==='west'?[f[2],16-t[1],t[2],16-f[1]]:[f[0],16-t[1],t[0],16-f[1]]}
const color=new T.Color();function tintFor(name,face){return name.includes('leaves')?'#8fb36d':name==='grass_block'&&face==='up'?'#8fa866':'#ffffff'}
function solid(s){return !/air|stairs|slab|fence|wall|pane|glass|lantern|chain|bars|door|carpet|ladder|pressure_plate|stonecutter|anvil/.test(s||'air')}
async function compile(raw){const unique=new Map();for(const b of raw)unique.set(b.slice(0,3).join(','),b);const blocks=[...unique.values()];const batches=new Map();for(const b of blocks){const[x,y,z,s,quarter=0]=b;if(s==='air'||s==='minecraft:air')continue;const{name}=parse(s);for(const def of await stateModels(s)){let m=def.m;if(!m?.elements){m={textures:{all:'block/'+name},elements:[{from:[0,0,0],to:[16,16,16],faces:Object.fromEntries(Object.keys(faceCorners).map(k=>[k,{texture:'#all'}]))}]};}for(const el of m.elements){const from=el.from,to=el.to;for(const[face,desc]of Object.entries(el.faces||{})){if(solid(s)&&from.every(v=>v===0)&&to.every(v=>v===16)){const dir={east:[1,0,0],west:[-1,0,0],up:[0,1,0],down:[0,-1,0],south:[0,0,1],north:[0,0,-1]}[face],v=new T.Vector3(...dir);if(def.x)v.applyAxisAngle(new T.Vector3(1,0,0),-def.x*Math.PI/180);if(def.y)v.applyAxisAngle(new T.Vector3(0,1,0),-def.y*Math.PI/180);v.applyAxisAngle(new T.Vector3(0,1,0),-quarter*Math.PI/2);const other=unique.get([x+Math.round(v.x),y+Math.round(v.y),z+Math.round(v.z)].join(','));if(other&&solid(other[3]))continue;}const tn=textureName(desc.texture,m);if(!batches.has(tn))batches.set(tn,{p:[],u:[],c:[]});const buf=batches.get(tn),uv=desc.uv||defaultUV(face,from,to);let uvs=[[uv[0]/16,1-uv[1]/16],[uv[2]/16,1-uv[1]/16],[uv[2]/16,1-uv[3]/16],[uv[0]/16,1-uv[3]/16]];const n=(desc.rotation||0)/90;uvs=uvs.map((_,i)=>uvs[(i+n)%4]);const pts=faceCorners[face].map(a=>new T.Vector3(...a.map((v,i)=>(v?to[i]:from[i])/16)));for(const v of pts){if(el.rotation){const o=new T.Vector3(...el.rotation.origin).multiplyScalar(1/16);v.sub(o).applyAxisAngle(new T.Vector3(el.rotation.axis==='x'?1:0,el.rotation.axis==='y'?1:0,el.rotation.axis==='z'?1:0),el.rotation.angle*Math.PI/180).add(o);}v.subScalar(.5);if(def.x)v.applyAxisAngle(new T.Vector3(1,0,0),-def.x*Math.PI/180);if(def.y)v.applyAxisAngle(new T.Vector3(0,1,0),-def.y*Math.PI/180);v.applyAxisAngle(new T.Vector3(0,1,0),-quarter*Math.PI/2).addScalar(.5);v.add(new T.Vector3(x,y,z));}color.set(name==='grass_block'&&desc.tintindex!==undefined?'#8fa866':tintFor(name,face));for(const i of [0,1,2,0,2,3]){buf.p.push(...pts[i].toArray());buf.u.push(...uvs[i]);buf.c.push(color.r,color.g,color.b);}}}}}const group=new T.Group();for(const[tn,b]of batches){const g=new T.BufferGeometry();g.setAttribute('position',new T.Float32BufferAttribute(b.p,3));g.setAttribute('uv',new T.Float32BufferAttribute(b.u,2));g.setAttribute('color',new T.Float32BufferAttribute(b.c,3));g.computeVertexNormals();const mat=await material(tn);mat.vertexColors=true;const mesh=new T.Mesh(g,mat);mesh.castShadow=true;mesh.receiveShadow=true;group.add(mesh)}return group}
function rotate(x,z,q){return q===1?[-z,x]:q===2?[-x,-z]:q===3?[z,-x]:[x,z]}
// Terrain is a reproducible scene, separate from the exact compound block resource.
// A natural stepped ridge provides an already level site; no decorative trees or village props.
function ground(x,z,plan=layouts[current]) {
  const [,cx,cz]=plan.pieces[0];
  const edge=Math.max(Math.abs(x-cx)-24,Math.abs(z-cz)-23,0);
  const ridge=Math.max(0,8-Math.floor(edge/3));
  return Math.max(ridge,Math.floor(.45*Math.sin(x*.11)+.45*Math.cos(z*.13)));
}
function isRoad(x,z){return Math.abs(Math.hypot(x,z)-32)<3.5||(Math.abs(x)<4&&z<-29)}
function compoundPose(plan=layouts[current]) {
  const [id,cx,cz,q]=plan.pieces[0],d=assets[id],floor=ground(cx,cz,plan);
  return {id,cx,cz,q,d,floor,front:rotate(0,-1,q),right:rotate(1,0,q)};
}
function addCompound(plan) {
  const blocks=[],{id,cx,cz,q,d,floor}=compoundPose(plan);
  const minX=Math.min(-53,cx-36),maxX=Math.max(53,cx+36),minZ=Math.min(-53,cz-36),maxZ=Math.max(53,cz+36);
  for(let x=minX;x<=maxX;x++)for(let z=minZ;z<=maxZ;z++) {
    // A rounded-edge block terrain slab, with exposed stone strata on the ridge.
    if(Math.hypot(x,z)>54&&Math.hypot(x-cx,z-cz)>49&&Math.abs(x-cx*.5)+Math.abs(z-cz*.5)>68)continue;
    const y=ground(x,z,plan),road=isRoad(x,z),r=Math.hypot(x,z);
    const top=road?(Math.abs(r-32)>2.6?'gravel':'coarse_dirt'):'grass_block';
    blocks.push([x,y,z,top]);
    const low=Math.min(ground(x+1,z,plan),ground(x-1,z,plan),ground(x,z+1,plan),ground(x,z-1,plan),y-2);
    for(let yy=low;yy<y;yy++)blocks.push([x,yy,z,yy>=y-2?'dirt':'stone']);
  }
  // Exact compound JSON, including its shared apron, markings, wall, gate and interiors.
  for(const[x,y,z,i]of d.blocks) {
    const[dx,dz]=rotate(x-Math.floor(d.size[0]/2),z-Math.floor(d.size[2]/2),q);
    const wx=cx+dx,wz=cz+dz;
    blocks.push([wx,floor+y,wz,d.palette[i],q]);
    if(y===0)for(let yy=ground(wx,wz,plan)+1;yy<floor;yy++)blocks.push([wx,yy,wz,'cobblestone']);
  }
  // Five-block vehicle access: the production cardinal path and stair facing, on scene terrain.
  const[ex,ez]=rotate(d.entrance[0]-Math.floor(d.size[0]/2),d.entrance[2]-Math.floor(d.size[2]/2),q);
  let x=cx+ex,z=cz+ez,y=floor;
  const radius=Math.hypot(x,z),tx=Math.round(x/radius*32),tz=Math.round(z/radius*32),forward=rotate(0,-1,q);
  for(let step=1;step<128;step++) {
    const ox=x,oz=z;
    if(step<=2){x+=forward[0];z+=forward[1]}else if(x!==tx)x+=Math.sign(tx-x);else if(z!==tz)z+=Math.sign(tz-z);else break;
    if(isRoad(x,z))break;
    const dx=x-ox,dz=z-oz,next=Math.max(ground(x,z,plan),y-1),faceX=next>y?dx:-dx,faceZ=next>y?dz:-dz;
    const facing=faceX>0?'east':faceX<0?'west':faceZ>0?'south':'north';
    const top=next===y?'cobblestone':`cobblestone_stairs[facing=${facing},half=bottom,shape=straight]`;
    for(let width=-2;width<=2;width++) {
      const px=x+(dx===0?width:0),pz=z+(dx===0?0:width);if(isRoad(px,pz))continue;
      for(let h=ground(px,pz,plan);h<=next;h++)blocks.push([px,h,pz,h===next?top:'cobblestone']);
    }
    y=next;
  }
  // Existing combat components remain outside the support compound, at their production root offsets.
  if(['PAC','RADAR','COASTAL'].includes(plan.type))for(const[px,pz]of(plan.type==='PAC'?[[0,0],[-14,16],[14,16]]:[[0,0]])) {
    const h=ground(px,pz,plan);
    for(let x=px-5;x<=px+5;x++)for(let z=pz-6;z<=pz+6;z++) {
      for(let y=ground(x,z,plan);y<=h;y++)blocks.push([x,y,z,y===h?'gravel':'dirt']);
      for(let y=h+1;y<=ground(x,z,plan);y++)blocks.push([x,y,z,'air']);
    }
  }
  return blocks;
}
async function weapon(id='patriot_launcher_pac3_mse',px=14,pz=16){try{const d=await(await fetch('../../../src/main/resources/assets/radaraddon/sam_models/'+id+'.json')).json(),texture=await new T.TextureLoader().loadAsync('../../../src/main/resources/assets/radaraddon/textures/sam/'+id+'.png');texture.flipY=false;texture.magFilter=T.NearestFilter;texture.colorSpace=T.SRGBColorSpace;const mat=new T.MeshStandardMaterial({map:texture,side:T.DoubleSide,roughness:1});function walk(n,parent){const node=new T.Group();parent.add(node);const p=n.p,r=n.r,track=n.ready;const move=track.p.length?track.p[0].slice(1):[0,0,0],scale=track.s.length?track.s[0].slice(1):[1,1,1];node.position.set(p[0]+move[0],p[1]+move[1],p[2]+move[2]);node.scale.set(...scale);let rot=track.r.length?track.r[0].slice(1):[0,0,0];node.rotation.set((r[0]+rot[0])*Math.PI/180,(r[1]+rot[1])*Math.PI/180,(r[2]+rot[2])*Math.PI/180,'ZYX');const contents=new T.Group();contents.position.set(-p[0],-p[1],-p[2]);node.add(contents);if(n.q.length){let v=[],u=[],normal=[];for(const q of n.q)for(const i of [0,8,16,0,16,24]){v.push(...q.slice(i,i+3));u.push(...q.slice(i+3,i+5));normal.push(...q.slice(i+5,i+8));}const g=new T.BufferGeometry();g.setAttribute('position',new T.Float32BufferAttribute(v,3));g.setAttribute('uv',new T.Float32BufferAttribute(u,2));g.setAttribute('normal',new T.Float32BufferAttribute(normal,3));const mesh=new T.Mesh(g,mat);mesh.castShadow=true;mesh.receiveShadow=true;contents.add(mesh);}n.children.forEach(c=>walk(c,contents))}const g=new T.Group();d.nodes.forEach(n=>walk(n,g));g.updateMatrixWorld(true);const parts=[];g.traverse(n=>{if(n.isMesh)parts.push(n.geometry.clone().applyMatrix4(n.matrixWorld))});const merged=new T.Mesh(mergeGeometries(parts),mat);merged.castShadow=true;merged.receiveShadow=true;merged.position.set(px,ground(px,pz)+1,pz);merged.rotation.y=.3;return merged}catch(e){console.warn(e);return new T.Group()}}
async function radar(){const g=new T.Group();g.position.set(.5,ground(0,0)+1.06,.5);for(const name of ['patriot_base','patriot_legs','patriot_carriage','patriot_turntable','patriot_face']){const part=await compile([[0,0,0,'radaraddon:custom/fixed_array/'+name]]);part.position.set(-2,-2,-2);part.scale.setScalar(4);const transform=new T.Group();transform.add(part);if(!['patriot_base','patriot_legs'].includes(name)){transform.position.set(0,1.15,-2.5);if(name==='patriot_face')transform.rotation.x=15*Math.PI/180;}g.add(transform)}return g}
const cached=new Map();
async function select(id) {
  document.querySelector('#load').style.display='grid';current=id;window.ready=false;
  const plan=layouts[id];
  if(!cached.has(id)) {
    const g=await compile(addCompound(plan));
    if(plan.type==='PAC') {
      g.add(await weapon('patriot_launcher_pac2',-14,16));
      g.add(await weapon('patriot_launcher_pac3_mse',14,16));g.add(await radar());
    }else if(plan.type==='RADAR'||plan.type==='COASTAL')g.add(await radar());
    cached.set(id,g);
  }
  root.clear();root.add(cached.get(id));
  const {cx,cz}=compoundPose(plan);sun.position.set(cx*.5-65,120,cz*.5-70);sun.target.position.set(cx*.5,0,cz*.5);scene.add(sun.target);
  renderer.shadowMap.needsUpdate=true;dirty=true;
  document.querySelector('#title').textContent=plan.name;
  document.querySelector('#sub').textContent='紧凑军事院区 · 平顶营房与共享场坪 · 布局 '+(plan.variant+1);
  document.querySelectorAll('[data-id]').forEach(b=>b.classList.toggle('active',b.dataset.id===plan.type));
  view();document.querySelector('#load').style.display='none';window.ready=true;
}
function view(which='hero') {
  turn=false;const p=compoundPose(),{cx,cz,floor,front,right}=p;
  if(which==='street') {
    camera.position.set(cx+front[0]*43+right[0]*12,floor+12,cz+front[1]*43+right[1]*12);
    controls.target.set(cx+front[0]*5,floor+3,cz+front[1]*5);
  }else if(which==='site') {
    camera.position.set(cx*.35+front[0]*130+right[0]*125,112,cz*.35+front[1]*130+right[1]*125);
    controls.target.set(cx*.45,4,cz*.45);
  }else {
    camera.position.set(cx+front[0]*48+right[0]*44,floor+43,cz+front[1]*48+right[1]*44);
    controls.target.set(cx,floor+3,cz);
  }
  controls.update();dirty=true;
}
for(const t of ['PAC','DEPOT','STRIKE','RADAR','COASTAL']) {
  const b=document.createElement('button');b.textContent=layouts[t+'_0'].name;b.dataset.id=t;
  b.onclick=()=>select(t+'_0');document.querySelector('#nav').append(b);
}
const variant=document.createElement('button');variant.textContent='换一组布局';
variant.onclick=()=>select(layouts[current].type+'_'+((layouts[current].variant+1)%3));document.querySelector('#nav').append(variant);
document.querySelector('#hero').onclick=()=>view();document.querySelector('#street').onclick=()=>view('street');document.querySelector('#site').onclick=()=>view('site');
document.querySelector('#spin').onclick=()=>{turn=!turn;const p=compoundPose();angle=Math.atan2(camera.position.x-p.cx,camera.position.z-p.cz)};
Object.assign(window,{select,view,scene,camera,controls,renderer,layouts});
window.stats=()=>({plan:current,resource:compoundPose().id,compoundSize:compoundPose().d.size,buildingCount:compoundPose().d.buildings?.length,textureFallback,triangles:renderer.info.render.triangles,calls:renderer.info.render.calls});
window.orbit=a=>{const p=compoundPose();camera.position.set(p.cx+Math.sin(a)*66,p.floor+43,p.cz+Math.cos(a)*66);controls.target.set(p.cx,p.floor+3,p.cz);controls.update()};
window.orbitOffset=a=>{const p=compoundPose(),base=Math.atan2(p.front[0]+p.right[0],p.front[1]+p.right[1]);window.orbit(base+a)};
addEventListener('resize',()=>{camera.aspect=innerWidth/innerHeight;camera.updateProjectionMatrix();renderer.setSize(innerWidth,innerHeight);dirty=true});
function frame(){requestAnimationFrame(frame);if(turn){angle+=.0018;window.orbit(angle)}controls.update();if(dirty){renderer.render(scene,camera);dirty=false}}
await select(current);frame();
