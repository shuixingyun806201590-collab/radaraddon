import * as T from 'three';

// Presentation only. Same asset pixels as current radaraddon; density and timing
// adapted for one long line event. No damage, terrain mutation or entity spawning.
export const BLAST={start:18, sweep:.55, min:25, max:200, samples:45, end:28, visual:'native-aspect-10'};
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
    this.mesh.name='line_fx_'+file;scene.add(this.mesh);this.flush();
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

export class LineBlast {
  constructor(scene) {
    this.large=new Batch(scene,'explosionlarge_atlas.png',90,123);
    this.small=new Batch(scene,'explosionsmall_atlas.png',90,123);
    this.rings=Array.from({length:4},(_,i)=>new Batch(scene,`warium_shock_ring_${i+1}.png`,12));
    this.frags=new Batch(scene,'warium_frag.png',270);
    this.batches=[this.large,this.small,...this.rings,this.frags];
    this.stats={sprites:0,fragments:0,rings:0,batches:0};
    this.lastCamera=new T.Vector3(Infinity,Infinity,Infinity);this.lastTime=-1;this.tint=[1,1,1];
    this.setSeed(3011);
    this.soundEnabled=false;this.audio=[new Audio('./fx/jdam_explode_near.ogg'),new Audio('./fx/jdam_explode_far.ogg')];
    this.audio[0].volume=.6;this.audio[1].volume=.32;this.audio.forEach(a=>a.preload='auto');this.previous=0;
  }
  setSeed(seed) {
    // One seed per event: rewind/network replay agrees, a new shot can look different.
    this.seed=seed>>>0;this.random=n=>rand(n+this.seed*.01389);const r=this.random;
    this.cells=Array.from({length:BLAST.samples},(_,i)=>{
      const d=BLAST.min+(BLAST.max-BLAST.min)*i/(BLAST.samples-1);
      const c={i,d,x:.38*Math.sin(Math.PI*d/200)*Math.sin(d/200*31),z:-d,
        time:BLAST.start+BLAST.sweep*i/(BLAST.samples-1),plumes:[],ring:null};
      // Continuous ground coverage stays independent of the sparse upper plumes.
      const count=r(i*19+3)<.62?(r(i*17+9)>.83?2:1):0;
      for(let j=0;j<count;j++){
        const k=i*91+j*23;
        c.plumes.push({delay:.025+r(k+1)*.28,width:10+r(k+2)*5,
          x:(r(k+4)-.5)*7,z:(r(k+5)-.5)*6,drift:(r(k+6)-.5)*3,
          rise:.4+r(k+7)*1.2,rotation:(r(k+8)-.5)*.95,phase:r(k+9)*5,
          rate:.8+r(k+10)*.6,life:4.6+r(k+11)*1.65,alpha:.76+r(k+12)*.2});
      }
      return c;
    });
    for(let group=0;group<6;group++){
      const i=Math.min(44,Math.floor(group*7.5+r(group+6000)*6.5));
      this.cells[i].ring={life:.8+r(group+6100)*.3,rate:24+r(group+6200)*12,rotation:r(group+6300)*6.28};
    }
    this.ordered=this.cells.slice();this.lastTime=-1;
  }
  update(t,camera) {
    if(t===this.lastTime&&this.lastCamera.distanceToSquared(camera.position)<1e-9)return;
    this.lastTime=t;this.lastCamera.copy(camera.position);
    const rand=this.random;
    this.batches.forEach(b=>b.begin());
    // Back-to-front within each fixed buffer. No sprite objects added per burst.
    const ordered=this.ordered.sort((a,b)=>{
      const da=(a.x-camera.position.x)**2+(a.z-camera.position.z)**2;
      const db=(b.x-camera.position.x)**2+(b.z-camera.position.z)**2;return db-da;
    });
    for(const c of ordered){
      const age=t-c.time;if(age<0||age>8.4)continue;
      const distance=Math.hypot(camera.position.x-c.x,camera.position.z-c.z,camera.position.y);
      const far=distance>135;
      // Upper fire masses: clustered, different delays/ages, lateral drift and lift.
      // No giant sphere at every regularly spaced coverage point.
      for(let plume=0;plume<Math.min(c.plumes.length,far?1:2);plume++) {
        const p=c.plumes[plume];
        const a=age-p.delay;if(a<0||a>p.life)continue;
        const size=p.width*(.38+.62*ease(0,.30/p.rate,a)+.17*ease(.3,3.5,a));
        // Every source frame is square: scale uniformly, never stretch a fireball.
        this.large.add(c.x+p.x+p.drift*ease(0,2,a),size*.27+a*p.rise,c.z+p.z,
          size,size,1+p.phase+a*(20/3)*p.rate,
          ease(0,.06,a)*(1-ease(p.life-1.6,p.life,a))*p.alpha,p.rotation+a*p.drift*.025);
      }
      // Every actual line segment still ignites. Far views retain the basal coverage.
      for(let j=0;j<(far?1:2);j++) {
        const r=rand(c.i*17+j+140),q=rand(c.i*29+j+221),a=age-j*(.025+q*.12),life=1.5+r*.9;if(a<0||a>life)continue;
        const size=(7.5+r*2.5)*(.66+.34*ease(0,.13+q*.2,a));
        this.small.add(c.x+(r-.5)*3+(j?1.8:0),size*.23+a*(.2+q),c.z+(q-.5)*1.2,
          size,size,1+a*20*(.8+q*.4),ease(0,.035,a)*(1-ease(life-.65,life,a)),(r-.5)*1.4);
      }
      if(c.ring&&age<c.ring.life){
        const size=3+age*c.ring.rate,alpha=ease(0,.025,age)*(1-ease(.14,c.ring.life,age))*.30;
        this.rings[Math.min(3,Math.floor(age/c.ring.life*4))].add(c.x,2.2,c.z,size,size,0,alpha,c.ring.rotation);
      }
      // Pooled fragments: ballistic arc, short rebound, then stay and fade on the floor.
      // This is presentation over a known flat test surface, not Minecraft collision.
      if(!far)for(let j=0;j<6;j++) {
        const r=rand(c.i*31+j),q=rand(c.i*41+j+444),life=5.5+q*2.6;
        if(age>life)continue;
        const vx=(r-.5)*25,vz=(q-.5)*24,vy=7+rand(c.i*7+j+888)*12;
        const impact=(vy+Math.sqrt(vy*vy+2*9.8*.65))/9.8;
        const after=Math.max(0,age-impact),flight=Math.min(age,impact);
        const bounce=2*vy*.22/9.8,roll=Math.min(after,bounce);
        const y=age<impact?.65+vy*age-4.9*age*age:.06+Math.max(0,vy*.22*roll-4.9*roll*roll);
        const travel=flight+roll*.28;
        const size=.14+r*.11,hot=Math.max(0,1-age/.5);
        this.tint[0]=1+hot*1.5;this.tint[1]=1+hot*.3;this.tint[2]=1-hot*.65;
        this.frags.add(c.x+vx*travel,y,c.z+vz*travel,size,size,0,
          ease(0,.025,age)*(1-ease(life-1.3,life,age)),r*6+Math.min(age,impact+bounce)*7,
          this.tint);
      }
    }
    this.batches.forEach(b=>b.flush());
    this.stats={sprites:this.large.count+this.small.count,fragments:this.frags.count,
      rings:this.rings.reduce((s,b)=>s+b.count,0),batches:this.batches.filter(b=>b.count).length};
  }
  sound(t,playing,speed=1) {
    if(!playing||t<this.previous||speed!==1)this.stopAudio();
    if(this.soundEnabled&&playing&&speed===1&&t>=BLAST.start&&this.previous<BLAST.start&&t-this.previous<.2) {
      this.audio.forEach(a=>{a.currentTime=0;a.play().catch(()=>{})});
    }
    this.previous=t;
  }
  stopAudio(){this.audio.forEach(a=>a.pause())}
  dispose(){this.stopAudio();this.batches.forEach(b=>b.dispose())}
}
