import * as T from 'three';

// Presentation only. Same asset pixels as current radaraddon; density and timing
// adapted for one long line event. No damage, terrain mutation or entity spawning.
const UNUSED_BLAST={start:18, sweep:.55, min:25, max:200, samples:45, end:28, visual:'native-aspect-10'};
const rand=n=>{const x=Math.sin(n*91.713+17.41)*43758.5453;return x-Math.floor(x)};
const ease=(a,b,x)=>T.MathUtils.smoothstep(x,a,b);
const textureLoader=new T.TextureLoader();
const WHITE=[1,1,1];
const corners=[[-.5,-.5],[.5,-.5],[.5,.5],[-.5,.5]];
class Batch {
  constructor(scene,file,capacity,frames=1) {
    this.capacity=capacity;this.frames=frames;this.count=0;
    this.geometry=new T.BufferGeometry();this.p=new Float32Array(capacity*12);
    this.uv=new Float32Array(capacity*8);this.shape=new Float32Array(capacity*16);
    this.colors=new Float32Array(capacity*12);
    for(const [name,array,size] of [['position',this.p,3],['uv',this.uv,2],['shape',this.shape,4],['tint',this.colors,3]])
      this.geometry.setAttribute(name,new T.BufferAttribute(array,size).setUsage(T.DynamicDrawUsage));
    const indices=[];for(let i=0;i<capacity;i++){const v=i*4;indices.push(v,v+1,v+2,v,v+2,v+3)}
    this.geometry.setIndex(indices);
    this.map=textureLoader.load('./fx/'+file);this.map.magFilter=T.NearestFilter;
    this.map.minFilter=T.NearestFilter;this.map.generateMipmaps=false;
    this.map.colorSpace=T.SRGBColorSpace;
    this.material=new T.ShaderMaterial({transparent:true,depthWrite:false,depthTest:true,
      uniforms:{map:{value:this.map}},
      vertexShader:`attribute vec2 corner; attribute vec4 shape; attribute vec3 tint;
        varying vec2 texUv; varying float opacity; varying vec3 color;
        void main(){vec2 p=uv; float co=cos(shape.z),si=sin(shape.z);
          vec2 local=corner;
          vec4 v=modelViewMatrix*vec4(position,1.0);
          v.xy+=mat2(co,si,-si,co)*local*shape.xy;
          gl_Position=projectionMatrix*v;texUv=p;opacity=shape.w;color=tint;}`,
      fragmentShader:`uniform sampler2D map;varying vec2 texUv;varying float opacity;varying vec3 color;
        void main(){vec4 c=texture2D(map,texUv);c.rgb*=color;c.a*=opacity;
          if(c.a<.008)discard;gl_FragColor=c;
          #include <tonemapping_fragment>
          #include <colorspace_fragment>
        }`
    });
    // Explicit corner attribute avoids any WebGL2-only gl_VertexID dependency.
    const corner=new Float32Array(capacity*8);
    for(let i=0;i<capacity*4;i++){corner[i*2]=corners[i%4][0];corner[i*2+1]=corners[i%4][1]}
    this.geometry.setAttribute('corner',new T.BufferAttribute(corner,2));
    this.mesh=new T.Mesh(this.geometry,this.material);this.mesh.frustumCulled=false;
    this.mesh.name='catfae_fx_'+file;scene.add(this.mesh);this.flush();
  }
  begin(){this.count=0}
  add(x,y,z,w,h,frame,alpha,rotation=0,tint=WHITE) {
    if(this.count>=this.capacity)throw new Error('FX capacity exceeded');
    const n=this.count++, f=Math.min(this.frames-1,Math.max(0,Math.floor(frame)));
    for(let k=0;k<4;k++){
      const j=n*4+k;this.p[j*3]=x;this.p[j*3+1]=y;this.p[j*3+2]=z;
      this.shape[j*4]=w;this.shape[j*4+1]=h;this.shape[j*4+2]=rotation;this.shape[j*4+3]=alpha;this.colors.set(tint,j*3);
      // Inset half a texel: prevent sampling neighbouring animation frames.
      this.uv[j*2]=(f+(corners[k][0]+.5)*15/16+.5/16)/this.frames;
      this.uv[j*2+1]=(corners[k][1]+.5)*15/16+.5/16;
    }
  }
  flush(){for(const name of ['position','uv','shape','tint'])this.geometry.attributes[name].needsUpdate=true;
    this.geometry.setDrawRange(0,this.count*6);this.mesh.visible=this.count>0}
  dispose(){this.mesh.removeFromParent();this.geometry.dispose();this.material.dispose();this.map.dispose()}
}


export class CatfaeFx {
 constructor(scene,markers) {
  this.data=markers;this.fire=new Batch(scene,'explosionsmall_atlas.png',120,123);
  this.ring=new Batch(scene,'warium_shock_ring_1.png',24);this.frag=new Batch(scene,'warium_frag.png',210);
  this.batches=[this.fire,this.ring,this.frag];this.stats={};this.events=[];
  this.audio=new Audio('./fx/jdam_explode_near.ogg');this.audio.volume=.32;this.soundEnabled=false;this.previous=0;
 }
 update(t,camera,single=false) {
  this.batches.forEach(b=>b.begin());this.events=[];
  const count=single?1:21;
  for(let i=0;i<count;i++) {
   const release=1+(single?0:i*.24),launchAge=t-release;
   const m=this.data.muzzles[i];
   if(launchAge>=0&&launchAge<.42){const size=.32+launchAge*1.5;this.fire.add(m[0],m[1]+launchAge,m[2],size,size,launchAge*90,1-ease(.12,.42,launchAge))}
   const time=release+4.2,age=t-time;
   const x=((i%3)-1)*4+1.2*Math.sin(i*4),z=-38-2.2*i;
   this.events.push({time,x,z});if(age<0||age>6)continue;
   for(let j=0;j<3;j++){
    const r=rand(i*47+j*9),q=rand(i*31+j*7+9),a=age-j*(.06+r*.06),life=2.7+q;
    if(a<0||a>life)continue;
    const size=(4.4+r*2.2)*(.4+.6*ease(0,.16,a));
    this.fire.add(x+(r-.5)*3,size*.25+a*.5,z+(q-.5)*3,size,size,Math.min(122,a/life*122),ease(0,.025,a)*(1-ease(life-.9,life,a)),(r-.5)*1.6);
   }
   if(age<.9){const size=1+age*19;this.ring.add(x,.5,z,size,size,0,ease(0,.025,age)*(1-ease(.1,.9,age))*.25,rand(i)*6.28)}
   for(let j=0;j<8;j++) {
    const r=rand(i*61+j),q=rand(i*49+j+75),vy=2+r*5;
    const impact=(vy+Math.sqrt(vy*vy+2*9.8*.3))/9.8;
    const a=Math.min(age,impact),after=Math.max(0,age-impact),bounce=Math.min(after,vy*.18/4.9);
    const h=age<impact?.3+vy*a-4.9*a*a:.025+Math.max(0,vy*.18*bounce-4.9*bounce*bounce);
    const travel=a+bounce*.22,size=.09+r*.06;
    this.frag.add(x+(r-.5)*11*travel,h,z+(q-.5)*11*travel,size,size,0,ease(0,.015,age)*(1-ease(4,6,age)),r*6.28,[2,1.15,.55]);
   }
  }
  this.batches.forEach(b=>b.flush());this.stats={fire:this.fire.count,rings:this.ring.count,fragments:this.frag.count,batches:this.batches.filter(b=>b.count>0).length};
 }
 sound(t,playing){if(this.soundEnabled&&playing&&t>this.previous&&t-this.previous<.3&&this.events.some(e=>e.time>this.previous&&e.time<=t)&&this.audio.paused){this.audio.currentTime=0;this.audio.play().catch(()=>{})}this.previous=t}
 stop(){this.audio.pause();this.audio.currentTime=0}
}
