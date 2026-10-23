import * as THREE from '../viewer/three.module.js';
import {sample,clamp,smooth} from './timeline.js';
export async function loadResources(){
 const [vertex,fragment]=await Promise.all(['volume.vert','volume.frag'].map(f=>fetch('./fx/'+f).then(r=>{if(!r.ok)throw Error(f);return r.text()})));
 // Fixed seeded smooth 3D noise; texture repeats, with no image dependency.
 let seed=500;const rand=()=>((seed=Math.imul(seed,1664525)+1013904223>>>0)/4294967296);
 const N=64,K=12,grid=Float32Array.from({length:K*K*K},rand),data=new Uint8Array(N*N*N);
 const at=(x,y,z)=>grid[((z+K)%K*K+(y+K)%K)*K+(x+K)%K];
 for(let z=0;z<N;z++)for(let y=0;y<N;y++)for(let x=0;x<N;x++){
  let p=[x,y,z].map(v=>v/N*K),q=p.map(Math.floor),f=p.map((v,i)=>smooth(v-q[i])),v=0;
  for(let k=0;k<2;k++)for(let j=0;j<2;j++)for(let i=0;i<2;i++)v+=at(q[0]+i,q[1]+j,q[2]+k)*(i?f[0]:1-f[0])*(j?f[1]:1-f[1])*(k?f[2]:1-f[2]);
  data[(z*N+y)*N+x]=Math.round(v*255);
 }
 const noise=new THREE.Data3DTexture(data,N,N,N);noise.format=THREE.RedFormat;noise.type=THREE.UnsignedByteType;noise.minFilter=noise.magFilter=THREE.LinearFilter;noise.wrapS=noise.wrapT=noise.wrapR=THREE.RepeatWrapping;noise.unpackAlignment=1;noise.needsUpdate=true;
 const mod={};
 for(const [key,file,cols,rows] of [['fire','explosionlarge_atlas.png',123,1],['smoke','new_smoke1.png',1,67],['mist','gassmoke1.png',1,35],['dust','dust.png',1,12]]){
  const tex=await new THREE.TextureLoader().loadAsync('./mod_resources/'+file);tex.colorSpace=THREE.SRGBColorSpace;tex.minFilter=THREE.LinearFilter;tex.magFilter=THREE.NearestFilter;tex.generateMipmaps=false;mod[key]={tex,cols,rows,file};
 }
 return {vertex,fragment,noise,mod};
}
function spriteTexture(){
 const size=128,c=document.createElement('canvas');c.width=c.height=size;const ctx=c.getContext('2d'),im=ctx.createImageData(size,size);
 for(let y=0;y<size;y++)for(let x=0;x<size;x++){
  let u=(x+.5)/size*2-1,v=(y+.5)/size*2-1,r=Math.hypot(u,v),noise=(Math.sin(u*16+Math.sin(v*8))+Math.sin(v*22+u*11))*.07;
  let alpha=smooth((1-r+noise)*2.3)*smooth((1-r)*3.4);let j=(y*size+x)*4;
  im.data[j]=im.data[j+1]=im.data[j+2]=Math.round(185+45*(1-r));im.data[j+3]=Math.round(alpha*210);
 }ctx.putImageData(im,0,0);const tex=new THREE.CanvasTexture(c);return tex;
}
export class FuelAirEffect{
 constructor(config,res){
  this.config=config;this.scene=new THREE.Scene();this.volumeScene=new THREE.Scene();this.volumes={};this.visibility={mist:true,fire:true,smoke:true,shockwave:true,dust:true,embers:true};this.mode='full';this.resources=res;
  for(const [name,mode] of [['mist',0],['fire',1],['smoke',2]]){
   const uniforms={uArt:{value:res.mod[name].tex},uAtlasDims:{value:new THREE.Vector2(res.mod[name].cols,res.mod[name].rows)},uFrame:{value:0},uNoise:{value:res.noise},uDepth:{value:null},uInvModel:{value:new THREE.Matrix4()},uWorld:{value:new THREE.Matrix4()},uInvViewProj:{value:new THREE.Matrix4()},uResolution:{value:new THREE.Vector2(1,1)},uTime:{value:0},uAge:{value:0},uOpacity:{value:0},uDensity:{value:1},uIntensity:{value:1},uMode:{value:mode},uSteps:{value:56},uBake:{value:false}};
   const material=new THREE.ShaderMaterial({glslVersion:THREE.GLSL3,uniforms,vertexShader:res.vertex,fragmentShader:res.fragment,side:THREE.BackSide,transparent:true,depthWrite:false,depthTest:false});
   const mesh=new THREE.Mesh(new THREE.BoxGeometry(1,1,1),material);mesh.frustumCulled=false;mesh.renderOrder=mode;this.volumeScene.add(mesh);this.volumes[name]=mesh;
  }
  const tex=spriteTexture();this.spriteTexture=tex;this.dust=[];this.embers=[];
  for(let i=0;i<config.budget.dustParticles;i++){
   const map=res.mod.dust.tex.clone();map.needsUpdate=true;map.repeat.set(1,1/12);const mat=new THREE.SpriteMaterial({map,color:0xa29a87,transparent:true,opacity:0,depthWrite:false});const s=new THREE.Sprite(mat);this.scene.add(s);this.dust.push(s);
  }
  for(let i=0;i<config.budget.embers;i++){
   const s=new THREE.Sprite(new THREE.SpriteMaterial({map:tex,color:0xff862d,transparent:true,opacity:0,depthWrite:false,blending:THREE.AdditiveBlending}));this.scene.add(s);this.embers.push(s);
  }
  this.puffs=[];
  for(const [name,count] of [['mist',18],['fire',14],['smoke',18]])for(let i=0;i<count;i++){
   const a=res.mod[name],map=a.tex.clone();map.needsUpdate=true;map.repeat.set(1/a.cols,1/a.rows);
   // Gas source is green: use its alpha as a mask, preserving bytes, with a neutral white color.
   const mat=name==='mist'?new THREE.SpriteMaterial({alphaMap:map,color:0xcad0cc,transparent:true,opacity:0,depthWrite:false}):new THREE.SpriteMaterial({map,color:name==='fire'?0xffffff:0x25292a,transparent:true,opacity:0,depthWrite:false,blending:name==='fire'?THREE.AdditiveBlending:THREE.NormalBlending});
   if(name==='mist'){mat.alphaMap=null;mat.map=map;mat.color.set(0xffffff);mat.onBeforeCompile=shader=>{shader.fragmentShader=shader.fragmentShader.replace('#include <map_fragment>', '#include <map_fragment>\n diffuseColor.rgb = vec3(0.65,0.69,0.67);');};}
   const p=new THREE.Sprite(mat);p.userData={name,index:i,map};this.puffs.push(p);this.scene.add(p);
  }
  this.light=new THREE.PointLight(0xffb34e,0,85,1.1);this.light.position.fromArray(config.anchor);this.scene.add(this.light);
 }
 allowed(name){return this.visibility[name]&&(this.mode==='full'||this.mode===name||(name==='embers'&&this.mode==='shockwave'));}
 setTime(t){
  const c=this.config,s=sample(t,c);this.state=s;const anchor=new THREE.Vector3(...c.anchor);
  for(const name of ['mist','fire','smoke']){
   const m=this.volumes[name],a=s[name],p=c.stages[name],u=m.material.uniforms;m.visible=a.visible&&this.allowed(name);m.position.copy(anchor);
   if(name==='mist')m.scale.set(a.radius*2,a.radius*1.30,a.radius*1.75);
   if(name==='fire')m.scale.setScalar(a.radius*2);
   if(name==='smoke'){m.scale.set(a.radius*2,18+24*a.u,a.radius*1.85);m.position.y=10+13*a.u;m.position.x=3*a.u;}
   m.updateMatrixWorld(true);u.uInvModel.value.copy(m.matrixWorld).invert();u.uWorld.value.copy(m.matrixWorld);u.uTime.value=t;u.uAge.value=a.u;u.uFrame.value=Math.min(this.resources.mod[name].cols*this.resources.mod[name].rows-1,Math.floor(a.u*(this.resources.mod[name].cols*this.resources.mod[name].rows-1)));u.uOpacity.value=a.opacity;u.uDensity.value=p.density??1.4;u.uIntensity.value=p.intensity??1;u.uSteps.value=c.budget.volumeSteps;
  }
  for(let i=0;i<this.dust.length;i++){
   const p=this.dust[i],a=i*2.399963,rr=s.dust.radius*(.7+.3*((i*17%31)/31)),sz=2+4*s.dust.u+1.5*Math.sin(i*13.4)**2;
   p.visible=s.dust.visible&&this.allowed('dust');p.position.set(Math.cos(a)*rr,.5+Math.sin(i*4.7)**2*(1.2+3*s.dust.u),Math.sin(a)*rr);p.scale.set(sz*1.7,sz,1);p.material.map.offset.y=1-(Math.min(11,Math.floor(s.dust.u*11+i%3))+1)/12;p.material.rotation=.25*Math.sin(i+t*.2);p.material.opacity=s.dust.opacity*(.35+.65*Math.sin(i*2.1)**2);
  }
  for(let i=0;i<this.embers.length;i++){
   const p=this.embers[i],age=t-c.stages.fire.start-i*.004,life=1.2+(i%9)*.12,a=i*2.399963,r=Math.max(0,age)*(7+(i%17)*.45);
   p.visible=age>0&&age<life&&this.allowed('embers');p.position.set(Math.cos(a)*r,6+(7+i%5)*age-5*age*age,Math.sin(a)*r);p.scale.setScalar(.045+.08*(1-clamp(age/life)));p.material.opacity=1-clamp(age/life);
  }
  for(const p of this.puffs){const {name,index:i,map}=p.userData,a=s[name],meta=this.resources.mod[name],theta=i*2.399963,rr=a.radius*(.55+.2*Math.sin(i*13.7)**2),frame=Math.min(meta.cols*meta.rows-1,Math.floor(clamp(a.u*.85+(i%4)*.035)*(meta.cols*meta.rows-1)));
   p.visible=a.visible&&this.allowed(name);p.position.set(Math.cos(theta)*rr,c.anchor[1]+Math.sin(i*4.1)*(name==='mist'?2:rr*.65)+(name==='smoke'?5+16*a.u:0),Math.sin(theta)*rr);
   const sz=name==='mist'?3+3*a.u:name==='fire'?3+3*a.u:4+5*a.u;p.scale.set(sz,sz,1);p.material.opacity=a.opacity*(name==='mist'?.16:name==='fire'?.18:.30);map.offset.set((frame%meta.cols)/meta.cols,1-(Math.floor(frame/meta.cols)+1)/meta.rows);
  }
  this.light.intensity=this.allowed('fire')?s.light*45:0;
  return s;
 }
 prepare(camera,depth,width,height,bake=false){
  camera.updateMatrixWorld();const inv=new THREE.Matrix4().multiplyMatrices(camera.matrixWorld,camera.projectionMatrixInverse);
  for(const m of Object.values(this.volumes)){const u=m.material.uniforms;u.uDepth.value=depth;u.uInvViewProj.value.copy(inv);u.uResolution.value.set(width,height);u.uBake.value=bake;}
 }
 dispose(){for(const m of Object.values(this.volumes)){m.geometry.dispose();m.material.dispose()}for(const p of [...this.dust,...this.embers,...this.puffs]){if(p.material.map&&p.material.map!==this.spriteTexture)p.material.map.dispose();p.material.dispose();}this.spriteTexture.dispose();}
}
