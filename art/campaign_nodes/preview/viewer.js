import {ciwsModel,oniksModel} from './java_models.js';
import * as T from 'three';import{mergeGeometries}from'../../fab_glide_kit/preview/vendor/BufferGeometryUtils.js';import{OrbitControls}from'../../fab_glide_kit/preview/vendor/OrbitControls.js';
const scene=new T.Scene();scene.background=new T.Color('#bcc4c3');scene.fog=new T.Fog('#bcc4c3',170,360);
const renderer=new T.WebGLRenderer({antialias:true,preserveDrawingBuffer:true});renderer.setSize(innerWidth,innerHeight);renderer.setPixelRatio(Math.min(devicePixelRatio,1.5));renderer.outputColorSpace=T.SRGBColorSpace;renderer.shadowMap.enabled=true;renderer.shadowMap.type=T.PCFSoftShadowMap;renderer.shadowMap.autoUpdate=false;renderer.toneMapping=T.ACESFilmicToneMapping;renderer.toneMappingExposure=1.12;document.body.appendChild(renderer.domElement);
const camera=new T.PerspectiveCamera(35,innerWidth/innerHeight,.1,500),controls=new OrbitControls(camera,renderer.domElement);controls.enableDamping=true;controls.minDistance=12;controls.maxDistance=240;controls.maxPolarAngle=Math.PI*.49;
scene.add(new T.HemisphereLight(0xe7f0f4,0x737b70,2.2));const sun=new T.DirectionalLight(0xffedcf,2.6);sun.position.set(-55,90,-40);sun.castShadow=true;sun.shadow.mapSize.set(2048,2048);Object.assign(sun.shadow.camera,{left:-100,right:100,top:100,bottom:-100,near:1,far:300});sun.shadow.bias=-.0004;scene.add(sun);
const root=new T.Group();scene.add(root);let current='DEPOT_0',turn=false,angle=0,dirty=true;controls.addEventListener('change',()=>dirty=true);const layoutDocument=await(await fetch('layouts.json')).json(),layouts=layoutDocument.plans;
const source='../../../src/main/resources/data/radaraddon/campaign_structures/',assets={},roadDocuments=new Map(),sceneMetrics=new Map();
async function loadAsset(id){if(!assets[id]){const response=await fetch(source+id+'.json');if(!response.ok)throw Error('Missing production structure '+id);assets[id]=await response.json()}return assets[id]}
for(const plan of Object.values(layouts)){for(const[id]of plan.pieces)await loadAsset(id);for(const u of plan.battery?.units||[])if(u.fortification)await loadAsset(u.fortification);if(plan.roads?.file&&!roadDocuments.has(plan.roads.file))roadDocuments.set(plan.roads.file,await(await fetch(plan.roads.file)).json())}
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
// Production sample inputs define every road and component position. Terrain uses that sample's exact first-air formula.
function roadData(plan=layouts[current]) {
  if(!plan.roads||!plan.battery)throw Error('Waiting for production battery/road export');
  const data=roadDocuments.get(plan.roads.file),scenario=data?.scenarios.find(s=>s.name===plan.roads.scenario);
  if(!scenario)throw Error('Missing production RoadPlanner scenario');return {data,scenario,base:plan.roads.heightBase};
}
function surface(x,z,plan=layouts[current]) {
  const formula=roadData(plan).scenario.surface;
  if(formula==='65')return 65;
  if(formula==='65+floor((x+z)/28)')return 65+Math.floor((x+z)/28);
  throw Error('Unsupported exported terrain formula: '+formula);
}
function ground(x,z,plan=layouts[current]){return surface(x,z,plan)-1-roadData(plan).base}
function modulePoses(plan=layouts[current]) {
  return plan.pieces.map(([id,cx,cz,q,floorY,group])=>{const d=assets[id];if(floorY===undefined)throw Error('Missing actual Java module floor: '+id);return {id,cx,cz,q,d,group,floor:floorY-roadData(plan).base,front:rotate(0,-1,q),right:rotate(1,0,q)}});
}
function compoundPose(plan=layouts[current]) {
  const modules=modulePoses(plan),corners=modules.flatMap(p=>{const hx=Math.floor((p.q%2?p.d.size[2]:p.d.size[0])/2),hz=Math.floor((p.q%2?p.d.size[0]:p.d.size[2])/2);return [[p.cx-hx,p.cz-hz],[p.cx+hx+1,p.cz+hz+1]]});
  const minX=Math.min(...corners.map(p=>p[0])),maxX=Math.max(...corners.map(p=>p[0])),minZ=Math.min(...corners.map(p=>p[1])),maxZ=Math.max(...corners.map(p=>p[1]));
  const q=plan.cluster.quarter,frontQ=modules.find(p=>p.group===0)?.q??q,floor=Math.min(...modules.map(p=>p.floor));
  return {id:'clusters/'+plan.cluster.key,cx:(minX+maxX)/2,cz:(minZ+maxZ)/2,q,floor,front:rotate(0,-1,frontQ),right:rotate(1,0,frontQ),modules,minX,maxX,minZ,maxZ,d:{size:[maxX-minX,Math.max(...modules.map(p=>p.floor+p.d.size[1]))-floor,maxZ-minZ],buildings:modules}};
}
function sceneBounds(plan) {
  const p=compoundPose(plan),units=plan.battery.units;
  return {minX:Math.floor(Math.min(-62,p.minX-15,...units.map(u=>u.root[0]-u.extent-23))),maxX:Math.ceil(Math.max(62,p.maxX+15,...units.map(u=>u.root[0]+u.extent+23))),minZ:Math.floor(Math.min(-62,p.minZ-15,...units.map(u=>u.root[2]-u.extent-23))),maxZ:Math.ceil(Math.max(62,p.maxZ+15,...units.map(u=>u.root[2]+u.extent+23)))};
}
function within(x,z,b){return x>=b.minX&&x<=b.maxX&&z>=b.minZ&&z<=b.maxZ}
function roadColumns(plan,bounds) {
  const {data,scenario,base}=roadData(plan),columns=new Map();
  const put=(x,z,lateral,y,kind)=>{if(!within(x,z,bounds))return;const key=x+','+z,old=columns.get(key);if(!old||lateral<old.lateral||lateral===old.lateral&&y>old.y)columns.set(key,{x,z,lateral,y,kind})};
  // RoadCenterline's same +/-2-sample tangent; RoadSection's cross-section and corner shoulder closure.
  for(const edge of scenario.edges)for(let i=0;i<edge.points.length;i++) {
    const[x,y,z,kind]=edge.points[i];if(kind===6||kind===7)continue;
    const a=edge.points[Math.max(0,i-2)],b=edge.points[Math.min(edge.points.length-1,i+2)];let dx=b[0]-a[0],dz=b[2]-a[2],length=Math.hypot(dx,dz);if(length<1e-9){dx=1;dz=0;length=1}
    const nx=-Math.fround(dz/length),nz=Math.fround(dx/length),hard=data.half_width+data.shoulders;
    for(let lateral=-hard;lateral<=hard;lateral++)put(Math.round(x+nx*lateral),Math.round(z+nz*lateral),Math.abs(lateral),y-1-base,kind);
  }
  for(const c of [...columns.values()])if(c.lateral<=data.half_width)for(const[dx,dz]of [[1,0],[-1,0],[0,1],[0,-1]])put(c.x+dx,c.z+dz,c.lateral+1,c.y,c.kind);
  return columns;
}
function displayTerrain(plan,bounds,roads,pose) {
  const protectedColumns=new Set(),mark=(x,z)=>protectedColumns.add(x+','+z);
  const rectangle=(x0,z0,x1,z1)=>{for(let x=Math.floor(x0);x<=Math.ceil(x1);x++)for(let z=Math.floor(z0);z<=Math.ceil(z1);z++)mark(x,z)};
  // Preserve fixture heights through every construction/clearance footprint; only the outer scenery may vary.
  const roadClear=layoutDocument.roadParams.sceneryClear;
  for(const c of roads.values())rectangle(c.x-roadClear,c.z-roadClear,c.x+roadClear,c.z+roadClear);
  for(const u of plan.battery.units)rectangle(u.root[0]-14,u.root[2]-14,u.root[0]+14,u.root[2]+14);
  for(const p of pose.modules){const hx=Math.floor((p.q%2?p.d.size[2]:p.d.size[0])/2),hz=Math.floor((p.q%2?p.d.size[0]:p.d.size[2])/2);rectangle(p.cx-hx-4,p.cz-hz-4,p.cx+hx+4,p.cz+hz+4)}
  for(const[x,,z]of plan.pathBlocks)rectangle(x-4,z-4,x+4,z+4);
  const distance=new Map(),queue=[];
  for(const key of protectedColumns){const[x,z]=key.split(',').map(Number);distance.set(key,0);queue.push([x,z,0])}
  for(let i=0;i<queue.length;i++){const[x,z,n]=queue[i];if(n>=10)continue;for(let dx=-1;dx<=1;dx++)for(let dz=-1;dz<=1;dz++){if(!dx&&!dz)continue;const ax=x+dx,az=z+dz,key=ax+','+az;if(ax<bounds.minX-1||ax>bounds.maxX+1||az<bounds.minZ-1||az>bounds.maxZ+1||distance.has(key))continue;distance.set(key,n+1);queue.push([ax,az,n+1])}}
  return {protectedColumns,height:(x,z)=>{
    const n=distance.get(x+','+z)??10;if(n===0)return ground(x,z,plan);
    const a=Math.min(1,n/10),blend=a*a*(3-2*a),noise=.65*Math.sin(x*.071+z*.025)+.5*Math.cos(z*.081-x*.019)+.3*Math.sin((x-z)*.039);
    const base=roadData(plan).scenario.surface==='65'?0:(x+z)/28;
    return Math.floor(base+noise*blend);
  }};
}
function addScene(plan) {
  const blocks=[],pose=compoundPose(plan),{cx,cz,q,d,floor}=pose,bounds=sceneBounds(plan),roads=roadColumns(plan,bounds),base=roadData(plan).base;
  const metrics={roads:roads.size,units:plan.battery.units.length,groups:plan.cluster.groups,branchBlocks:plan.pathBlocks.length,fortifications:0,fortificationBlocks:0,skippedFortColumns:0,terrainChangedColumns:0,terrainProtectionMismatches:0};
  const terrain=displayTerrain(plan,bounds,roads,pose);
  const mx=(bounds.minX+bounds.maxX)/2,mz=(bounds.minZ+bounds.maxZ)/2,rx=(bounds.maxX-bounds.minX)/2,rz=(bounds.maxZ-bounds.minZ)/2;
  for(let x=bounds.minX;x<=bounds.maxX;x++)for(let z=bounds.minZ;z<=bounds.maxZ;z++) {
    if(((x-mx)/rx)**12+((z-mz)/rz)**12>1)continue;
    const y=terrain.height(x,z);blocks.push([x,y,z,'grass_block']);if(y!==ground(x,z,plan)){metrics.terrainChangedColumns++;if(terrain.protectedColumns.has(x+','+z))metrics.terrainProtectionMismatches++;}
    const low=Math.min(terrain.height(x+1,z),terrain.height(x-1,z),terrain.height(x,z+1),terrain.height(x,z-1),y-2);
    for(let yy=low;yy<y;yy++)blocks.push([x,yy,z,yy>=y-2?'dirt':'stone']);
  }
  for(const c of roads.values()) {
    const y=c.y,gy=ground(c.x,c.z,plan),top=c.lateral<=roadData(plan).data.half_width?'andesite':'gravel';
    for(let h=Math.min(gy,y);h<=y;h++)blocks.push([c.x,h,c.z,h===y?top:'cobblestone']);
    for(let h=y+1;h<=gy;h++)blocks.push([c.x,h,c.z,'air']);
  }
  // Each independent template uses the exact center, floor and rotation accepted by real CampaignVillages.tick.
  const compoundColumns=new Set();
  for(const p of pose.modules)for(const[x,y,z,i]of p.d.blocks) {
    const[dx,dz]=rotate(x-Math.floor(p.d.size[0]/2),z-Math.floor(p.d.size[2]/2),p.q),wx=p.cx+dx,wz=p.cz+dz;
    compoundColumns.add(wx+','+wz);blocks.push([wx,p.floor+y,wz,p.d.palette[i],p.q]);
  }
  for(const[x,y,z,state]of plan.foundationBlocks)blocks.push([x,y-base,z,state]);
  // Existing CampaignBases natural ground clearing and 7x7 support, not a made-up gravel pad.
  for(const unit of plan.battery.units) {
    const[ux,wy,uz]=unit.root,uy=wy-base;
    for(let x=ux-unit.padRadius;x<=ux+unit.padRadius;x++)for(let z=uz-unit.padRadius;z<=uz+unit.padRadius;z++)for(let h=uy;h<=ground(x,z,plan);h++)blocks.push([x,h,z,'air']);
    for(let x=ux-3;x<=ux+3;x++)for(let z=uz-3;z<=uz+3;z++)for(let h=ground(x,z,plan)+1;h<uy;h++)blocks.push([x,h,z,'stone_bricks']);
  }
  const roadExclusion=new Set();
  // CampaignFortifications.safeColumn: paved road mask plus 1+verge+max(cutWiden+batter,treeReach)=8.
  const roadClear=layoutDocument.roadParams.sceneryClear;
  for(const c of roads.values())if(c.lateral<=roadData(plan).data.half_width)for(let dx=-roadClear;dx<=roadClear;dx++)for(let dz=-roadClear;dz<=roadClear;dz++)roadExclusion.add((c.x+dx)+','+(c.z+dz));
  for(const unit of plan.battery.units)if(unit.fortification) {
    metrics.fortifications++;const t=assets[unit.fortification],[ax,,az]=t.anchor,[ux,wy,uz]=unit.root,weaponFloor=wy-1-base,skipped=new Set();
    for(const[x,y,z,i]of t.blocks) {
      const[dx,dz]=rotate(x-ax,z-az,unit.quarter),wx=ux+dx,wz=uz+dz,key=wx+','+wz,fy=ground(wx,wz,plan);
      const protectedByUnit=plan.battery.units.some(u=>Math.abs(u.root[0]-wx)<=u.extent+3&&Math.abs(u.root[2]-wz)<=u.extent+3);
      if(fy>weaponFloor||fy<weaponFloor-3||roadExclusion.has(key)||compoundColumns.has(key)||protectedByUnit){skipped.add(key);continue}
      blocks.push([wx,fy+y,wz,t.palette[i],unit.quarter]);metrics.fortificationBlocks++;
    }
    metrics.skippedFortColumns+=skipped.size;
  }
  // These are the production journal's successful path writes, including real stair facings. No browser route synthesis.
  for(const[x,y,z,state]of plan.pathBlocks)blocks.push([x,y-base,z,state]);
  sceneMetrics.set(plan.type+'_'+plan.variant,metrics);return blocks;
}
async function weapon(id){try{const d=await(await fetch('../../../src/main/resources/assets/radaraddon/sam_models/'+id+'.json')).json(),texture=await new T.TextureLoader().loadAsync('../../../src/main/resources/assets/radaraddon/textures/sam/'+id+'.png');texture.flipY=false;texture.magFilter=T.NearestFilter;texture.colorSpace=T.SRGBColorSpace;const mat=new T.MeshStandardMaterial({map:texture,side:T.DoubleSide,roughness:1});function walk(n,parent){const node=new T.Group();parent.add(node);const p=n.p,r=n.r,track=n.ready;const move=track.p.length?track.p[0].slice(1):[0,0,0],scale=track.s.length?track.s[0].slice(1):[1,1,1];node.position.set(p[0]+move[0],p[1]+move[1],p[2]+move[2]);node.scale.set(...scale);let rot=track.r.length?track.r[0].slice(1):[0,0,0];node.rotation.set((r[0]+rot[0])*Math.PI/180,(r[1]+rot[1])*Math.PI/180,(r[2]+rot[2])*Math.PI/180,'ZYX');const contents=new T.Group();contents.position.set(-p[0],-p[1],-p[2]);node.add(contents);if(n.q.length){let v=[],u=[],normal=[];for(const q of n.q)for(const i of [0,8,16,0,16,24]){v.push(...q.slice(i,i+3));u.push(...q.slice(i+3,i+5));normal.push(...q.slice(i+5,i+8));}const g=new T.BufferGeometry();g.setAttribute('position',new T.Float32BufferAttribute(v,3));g.setAttribute('uv',new T.Float32BufferAttribute(u,2));g.setAttribute('normal',new T.Float32BufferAttribute(normal,3));const mesh=new T.Mesh(g,mat);mesh.castShadow=true;mesh.receiveShadow=true;contents.add(mesh);}n.children.forEach(c=>walk(c,contents))}const g=new T.Group();d.nodes.forEach(n=>walk(n,g));g.updateMatrixWorld(true);const parts=[];g.traverse(n=>{if(n.isMesh)parts.push(n.geometry.clone().applyMatrix4(n.matrixWorld))});const merged=new T.Mesh(mergeGeometries(parts),mat);merged.castShadow=true;merged.receiveShadow=true;return merged}catch(e){console.warn(e);return new T.Group()}}
async function radar(){const g=new T.Group();g.position.set(0,.06,0);for(const name of ['patriot_base','patriot_legs','patriot_carriage','patriot_turntable','patriot_face']){const part=await compile([[0,0,0,'radaraddon:custom/fixed_array/'+name]]);part.position.set(-2,-2,-2);part.scale.setScalar(4);const transform=new T.Group();transform.add(part);if(!['patriot_base','patriot_legs'].includes(name)){transform.position.set(0,1.15,-2.5);if(name==='patriot_face')transform.rotation.x=15*Math.PI/180;}g.add(transform)}return g}
async function unitVisual(unit,plan) {
  const group=new T.Group();group.position.set(unit.root[0]+.5,unit.root[1]-roadData(plan).base,unit.root[2]+.5);
  const role=unit.role;let mesh;
  if(role==='PAC2'||role==='PAC3')mesh=await weapon(role==='PAC2'?'patriot_launcher_pac2':'patriot_launcher_pac3_mse');
  else if(role==='RADAR')mesh=await radar();
  else if(role==='CIWS')mesh=await ciwsModel();
  else if(role==='ASM')mesh=await oniksModel();
  else {const block={COMMAND:'lodestone',SUPPLY:'iron_block',ENGINEER:'smithing_table'}[role];if(!block)throw Error('Unmapped production unit '+role);mesh=await compile([[-.5,0,-.5,block]])}
  mesh.rotation.y=Number.isFinite(unit.modelYawDegrees)?unit.modelYawDegrees*Math.PI/180:(role==='CIWS'||role==='ASM'?-unit.quarter*Math.PI/2:0);group.add(mesh);return group;
}
const cached=new Map();
async function select(id) {
  document.querySelector('#load').style.display='grid';current=id;window.ready=false;const plan=layouts[id];roadData(plan);
  if(!cached.has(id)){const group=await compile(addScene(plan));for(const u of plan.battery.units)group.add(await unitVisual(u,plan));cached.set(id,group)}
  root.clear();root.add(cached.get(id));
  const {cx,cz}=compoundPose(plan);sun.position.set(cx*.5-65,120,cz*.5-70);sun.target.position.set(cx*.5,0,cz*.5);scene.add(sun.target);
  renderer.shadowMap.needsUpdate=true;dirty=true;
  document.querySelector('#title').textContent=plan.name;document.querySelector('#sub').textContent='组合 '+String.fromCharCode(65+plan.variant)+' · '+plan.pieces.length+' 栋 / '+plan.cluster.groups+' 组';
  document.querySelectorAll('[data-id]').forEach(b=>b.classList.toggle('active',b.dataset.id===plan.type));
  view();document.querySelector('#load').style.display='none';window.ready=true;
}
function frameBuildings(position,forward,right,elevation=0.78,padding=1.15,minDistance=0) {
  const {cx,cz,floor,modules}=position,target=new T.Vector3(cx,floor+3,cz),direction=new T.Vector3(forward[0]+right[0]*.95,elevation,forward[1]+right[1]*.95).normalize();
  const cameraRight=new T.Vector3().crossVectors(direction,new T.Vector3(0,1,0)).normalize(),cameraUp=new T.Vector3().crossVectors(cameraRight,direction).normalize();
  const vtan=Math.tan(camera.fov*Math.PI/360),htan=vtan*camera.aspect;let distance=Math.max(20,minDistance);
  for(const p of modules)for(const x of [-p.d.size[0]/2,p.d.size[0]/2])for(const z of [-p.d.size[2]/2,p.d.size[2]/2])for(const y of [0,p.d.size[1]]){
    const[dx,dz]=rotate(x,z,p.q),v=new T.Vector3(p.cx+dx,p.floor+y,p.cz+dz).sub(target),depth=v.dot(direction);
    distance=Math.max(distance,depth+Math.abs(v.dot(cameraRight))/htan*padding,depth+Math.abs(v.dot(cameraUp))/vtan*padding);
  }
  camera.position.copy(target).addScaledVector(direction,distance);controls.target.copy(target);return distance;
}
function laneFrame(plan) {
  const p=compoundPose(plan),axis=rotate(1,0,p.q),cross=rotate(0,-1,p.q),anchor=plan.cluster.anchor,along=(p.cx-anchor[0])*axis[0]+(p.cz-anchor[1])*axis[1];
  return {pose:{...p,cx:anchor[0]+axis[0]*along,cz:anchor[1]+axis[1]*along},forward:axis.map(n=>-n),right:cross.map(n=>n*-.40)};
}
function heroDistance(plan) {
  // A/B/C of the same node type use one camera distance and local viewing angle.
  return Math.max(...Object.values(layouts).filter(p=>p.type===plan.type).map(p=>{const f=laneFrame(p);return frameBuildings(f.pose,f.forward,f.right,.75,1.12)}));
}
function view(which='hero') {
  turn=false;camera.fov=which==='hero'?45:which==='street'?50:35;camera.updateProjectionMatrix();const p=compoundPose(),{cx,cz,floor,front,right}=p,plan=layouts[current];
  if(which==='street') {
    const group=plan.cluster.detailGroup??(plan.type==='DEPOT'&&plan.variant===1?2:0),modules=p.modules.filter(m=>m.group===group),focus=(modules.length?modules:p.modules).slice(0,2);
    const x=focus.reduce((n,m)=>n+m.cx,0)/focus.length,z=focus.reduce((n,m)=>n+m.cz,0)/focus.length,y=Math.min(...focus.map(m=>m.floor)),f=focus[0].front,r=focus[0].right;
    const depth=Math.max(...focus.map(m=>m.d.size[2]))/2+11,side=24;
    camera.position.set(x+f[0]*depth+r[0]*side,y+11,z+f[1]*depth+r[1]*side);controls.target.set(x,y+3,z);
  }else if(which==='site') {const b=sceneBounds(plan),x=(b.minX+b.maxX)/2,z=(b.minZ+b.maxZ)/2;camera.position.set(x+135,120,z-145);controls.target.set(x,2,z)}
  else if(which==='fortification') {
    const u=plan.battery.units.find(u=>u.role==='PAC2')||plan.battery.units.find(u=>u.fortification);
    if(!u){view();return}const f=rotate(0,-1,u.quarter),r=rotate(1,0,u.quarter),[x,wy,z]=u.root,y=wy-roadData(plan).base;
    camera.position.set(x+f[0]*34+r[0]*27,y+26,z+f[1]*34+r[1]*27);controls.target.set(x,y+2.5,z);
  }else {
    const distance=heroDistance(plan),f=laneFrame(plan);frameBuildings(f.pose,f.forward,f.right,.75,1.12,distance);
  }
  controls.update();dirty=true;
}
for(const t of ['PAC','DEPOT','STRIKE','RADAR','COASTAL']) {const button=document.createElement('button');button.textContent=layouts[t+'_0'].name;button.dataset.id=t;button.onclick=()=>select(t+'_0');document.querySelector('#nav').append(button)}
const variant=document.createElement('button');variant.textContent='比较另一组合';variant.onclick=()=>select(layouts[current].type+'_'+((layouts[current].variant+1)%3));document.querySelector('#nav').append(variant);
document.querySelector('#hero').onclick=()=>view();document.querySelector('#street').onclick=()=>view('street');document.querySelector('#site').onclick=()=>view('site');document.querySelector('#fort').onclick=()=>view('fortification');
document.querySelector('#spin').onclick=()=>{turn=!turn;const p=compoundPose();angle=Math.atan2(camera.position.x-p.cx,camera.position.z-p.cz)};
Object.assign(window,{select,view,scene,camera,controls,renderer,layouts});
function nonFiniteTransforms(){root.updateMatrixWorld(true);let count=0;root.traverse(n=>{if(n.matrixWorld.elements.some(v=>!Number.isFinite(v)))count++});return count}
window.stats=()=>({plan:current,nonFiniteTransforms:nonFiniteTransforms(),resource:compoundPose().id,clusterSize:compoundPose().d.size,buildingCount:modulePoses().length,buildingIds:modulePoses().map(p=>p.id),combinationKey:layouts[current].cluster.key,layoutSeed:layouts[current].cluster.layoutSeed,verifiedTemplateCells:layouts[current].cluster.verifiedTemplateCells,...sceneMetrics.get(current),roadPlannerVersion:roadData().data.planner_version,textureFallback,triangles:renderer.info.render.triangles,calls:renderer.info.render.calls});
window.orbit=a=>{camera.fov=45;camera.updateProjectionMatrix();const plan=layouts[current],distance=heroDistance(plan),f=laneFrame(plan);frameBuildings(f.pose,[Math.sin(a),Math.cos(a)],[0,0],.75,1.12,distance);controls.update()};
window.orbitOffset=a=>{const f=laneFrame(layouts[current]),base=Math.atan2(f.forward[0]+f.right[0]*.95,f.forward[1]+f.right[1]*.95);window.orbit(base+a)};
addEventListener('resize',()=>{camera.aspect=innerWidth/innerHeight;camera.updateProjectionMatrix();renderer.setSize(innerWidth,innerHeight);dirty=true});
function frame(){requestAnimationFrame(frame);if(turn){angle+=.0018;window.orbit(angle)}controls.update();if(dirty){renderer.render(scene,camera);dirty=false}}
await select(current);frame();
