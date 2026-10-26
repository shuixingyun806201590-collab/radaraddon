import * as T from 'three';

// Game-art prototype. One mesh for stored line, fairlead and deployed line.
// Fixed-step motion is cached for deterministic scrubbing; this is NOT server physics.
const STEP = 1 / 30, END = 28, RADIUS = .028, FLOOR = .041;
const RELEASE = 2.6, EMPTY = 13, RINGS = 512;
const V = (x,y,z) => new T.Vector3(x,y,z);
const X_AXIS=V(1,0,0),Y_AXIS=V(0,1,0),CORNERS=[[-1,-1],[1,-1],[1,1],[-1,1]];
const clamp = T.MathUtils.clamp;
const smooth = (a,b,x) => T.MathUtils.smoothstep(x,a,b);
const distance = (a,b) => a.distanceTo(b);

function lengths(points) {
  const out = [0];
  for(let i=1;i<points.length;i++) out.push(out.at(-1)+distance(points[i-1],points[i]));
  return out;
}
function resample(points, count) {
  const arc=lengths(points), total=arc.at(-1), result=[]; let j=1;
  for(let i=0;i<count;i++) {
    const d=total*i/(count-1);
    while(j<points.length-1 && arc[j]<d) j++;
    result.push(points[j-1].clone().lerp(points[j],(d-arc[j-1])/Math.max(1e-8,arc[j]-arc[j-1])));
  }
  return result;
}
function prefix(points, arc, end) {
  const result=[points[0].clone()];
  for(let i=1;i<points.length;i++) {
    if(arc[i]>=end) {
      result.push(points[i-1].clone().lerp(points[i],(end-arc[i-1])/Math.max(1e-8,arc[i]-arc[i-1])));
      break;
    }
    result.push(points[i].clone());
  }
  return result;
}
function rounded(points, radius=.06) {
  const result=[points[0].clone()];
  for(let i=1;i<points.length-1;i++) {
    const p=points[i], a=points[i-1], b=points[i+1];
    const r=Math.min(radius,distance(a,p)*.42,distance(b,p)*.42);
    const before=p.clone().lerp(a,r/Math.max(1e-8,distance(a,p)));
    const after=p.clone().lerp(b,r/Math.max(1e-8,distance(b,p)));
    result.push(before);
    for(let k=1;k<=5;k++) {
      const u=k/5;
      result.push(before.clone().multiplyScalar((1-u)**2).addScaledVector(p,2*u*(1-u)).addScaledVector(after,u*u));
    }
  }
  result.push(points.at(-1).clone()); return result;
}
function stockPath() {
  // Two layers in the cavity. Large folds, no tiny loops or separate cable meshes.
  const raw=[];
  for(let layer=0;layer<2;layer++) {
    for(let row=0;row<8;row++) {
      const z=layer===0 ? -.66+row*(1.32/7) : .66-row*(1.32/7);
      const sign=row%2===0 ? -1:1;
      raw.push(V(sign*.33,.285+layer*.14,z),V(-sign*.33,.285+layer*.14,z));
    }
  }
  return rounded(raw,.07);
}
function outlet(t) {
  // Rise inside the notch first, then move outside its front edge.
  return V(0,.66+.075*smooth(.35,.85,t),-.875-.20*smooth(.8,1.4,t));
}
function bridge(cut, exit) {
  return rounded([cut,V(cut.x,.59,cut.z),V(0,.65,-.83),exit],.075);
}

export class LineChargeRope {
  constructor(scene,model,setTime) {
    this.model=model;this.rocket=model.getObjectByName('rocket');
    this.socket=V(0,-.03,.75);this.sampleCount=RINGS;this.radius=RADIUS;
    this.viewDistance=0;this.renderCount=RINGS;this.lastTime=-1;
    this.stock=stockPath(); this.stockArc=lengths(this.stock);this.stockLength=this.stockArc.at(-1);
    this.frames=[];this.stats=[];this.points=Array.from({length:RINGS},()=>new T.Vector3());
    this.renderPoints=Array.from({length:RINGS},()=>new T.Vector3());
    this.sourceArc=new Float64Array(RINGS);this.renderArc=new Float64Array(RINGS);
    this.bake(setTime);
    this.geometry=new T.BufferGeometry();
    this.position=new Float32Array(RINGS*8*3);this.normal=new Float32Array(RINGS*8*3);this.uv=new Float32Array(RINGS*8*2);
    this.geometry.setAttribute('position',new T.BufferAttribute(this.position,3).setUsage(T.DynamicDrawUsage));
    this.geometry.setAttribute('normal',new T.BufferAttribute(this.normal,3).setUsage(T.DynamicDrawUsage));
    this.geometry.setAttribute('uv',new T.BufferAttribute(this.uv,2).setUsage(T.DynamicDrawUsage));
    const indices=[];
    for(let i=0;i<RINGS-1;i++)for(let f=0;f<4;f++) {
      const a=i*8+f*2,b=a+1,c=a+8,d=c+1;indices.push(a,b,c,b,d,c);
    }
    // End caps reuse the ring vertices.
    indices.push(0,2,4,0,4,6);
    const last=(RINGS-1)*8;indices.push(last,last+4,last+2,last,last+6,last+4);
    this.fullIndices=new Uint16Array(indices);
    this.geometry.setIndex(new T.BufferAttribute(this.fullIndices.slice(),1).setUsage(T.DynamicDrawUsage));
    this.geometry.boundingBox=new T.Box3();this.geometry.boundingSphere=new T.Sphere();
    const texture=new T.TextureLoader().load('../models/ur77/rope.png?rev=line-200m-7');
    texture.magFilter=T.NearestFilter;texture.minFilter=T.NearestMipmapNearestFilter;
    texture.colorSpace=T.SRGBColorSpace;texture.wrapS=texture.wrapT=T.RepeatWrapping;
    this.material=new T.MeshLambertMaterial({map:texture,side:T.DoubleSide});
    this.mesh=new T.Mesh(this.geometry,this.material);this.mesh.name='continuous_line';
    this.mesh.castShadow=false;this.mesh.receiveShadow=true;scene.add(this.mesh);
    this.timeUniform={value:0};
    this.material.onBeforeCompile=shader=>{
      shader.uniforms.lineTime=this.timeUniform;
      shader.vertexShader=shader.vertexShader.replace('#include <common>', '#include <common>\nvarying float lineDistance;')
        .replace('#include <begin_vertex>','#include <begin_vertex>\nlineDistance=-position.z;');
      shader.fragmentShader=shader.fragmentShader.replace('#include <common>','#include <common>\nvarying float lineDistance; uniform float lineTime;')
        .replace('#include <alphatest_fragment>',`#include <alphatest_fragment>
          float eventTime=18.0+0.55*clamp((lineDistance-25.0)/175.0,0.0,1.0);
          if(lineDistance>=25.0 && lineTime>eventTime+.17) discard;
          if(lineDistance<25.0) diffuseColor.rgb*=vec3(.81,.85,.86);`);
    };
    this.side=new T.Vector3();this.up=new T.Vector3();this.tangent=new T.Vector3();this.lastSide=new T.Vector3();
    this.head=new T.Vector3();this.update(0);
  }
  getHead() {this.model.updateMatrixWorld(true);return this.rocket.localToWorld(this.socket.clone());}
  setViewDistance(distance) {
    const radius=Math.max(RADIUS,Math.min(.15,distance*.00055));
    const radiusChanged=Math.abs(radius-(this.displayRadius||RADIUS))>.005;
    this.displayRadius=radius;this.viewDistance=distance;
    const count=this.stats[Math.floor(clamp(this.lastTime/STEP,0,this.stats.length-1))].storedLength>.01?RINGS:distance>120?128:distance>40?256:RINGS;
    if(count!==this.renderCount||radiusChanged){this.renderCount=count;this.update(this.lastTime);}
  }
  bake(setTime) {
    // Deterministic presentation control curve, not a 200m PBD simulation.
    // Visible stock is a packing representation; its 12.5m drawn folds do NOT claim
    // to be a physically conserved 200m coil. No per-metre entity or simulation.
    for(let frame=0;frame<=END/STEP;frame++) {
      const t=frame*STEP;setTime(t);const head=this.getHead(), exit=outlet(t);
      const payout=clamp((-head.z-1.075)/(200-1.075),0,1);
      const stock=prefix(this.stock,this.stockArc,this.stockLength*(1-payout));
      const lead=bridge(stock.at(-1),exit), free=[];
      const span=Math.max(0,exit.z-head.z);
      for(let j=0;j<=128;j++) {
        const u=j/128,p=exit.clone().lerp(head,u);
        // Lower older, paid-out sections first; leave the terminal attached to the rocket.
        // A small lateral lay variation remains on the floor after deployment.
        const sag=span*.09*Math.sin(Math.PI*u);
        p.y=Math.max(FLOOR,p.y-sag);
        p.x+=.38*Math.sin(Math.PI*u)*Math.sin(u*31)*smooth(2,20,span);
        free.push(p);
      }
      free[free.length-1].copy(head);
      const packed=[...stock,...lead.slice(1)];
      // Keep sample identities continuous when stock runs out; do not suddenly
      // redistribute the first 192 samples across 200 metres in a single frame.
      const points=[...resample(packed,192),...resample(free,RINGS-191).slice(1)];
      const data=new Float32Array(RINGS*3);
      for(let i=0;i<RINGS;i++)points[i].toArray(data,i*3);
      this.frames.push(data);this.stats.push({t,payout,storedLength:this.stockLength*(1-payout),length:lengths(points).at(-1),released:payout>=.999});
    }
    this.nominalRange=200;setTime(0);
  }
  update(t) {
    this.lastTime=t;this.timeUniform.value=t;
    const f=clamp(t/STEP,0,this.frames.length-1),i=Math.floor(f),mix=f-i;
    const a=this.frames[i],b=this.frames[Math.min(i+1,this.frames.length-1)];
    for(let j=0;j<RINGS;j++)this.points[j].fromArray(a,j*3).lerp(this.head.fromArray(b,j*3),mix);
    // Socket is taken from the actual animated model, never from a parallel rocket approximation.
    this.head.copy(this.getHead());this.points.at(-1).copy(this.head);
    const count=this.stats[i].storedLength>.01?RINGS:this.viewDistance>120?128:this.viewDistance>40?256:RINGS;
    this.renderCount=count;
    this.sourceArc[0]=0;
    for(let j=1;j<RINGS;j++)this.sourceArc[j]=this.sourceArc[j-1]+this.points[j].distanceTo(this.points[j-1]);
    for(let j=0;j<count;j++) {
      const s=j*(RINGS-1)/(count-1),i=Math.floor(s);
      this.renderPoints[j].copy(this.points[i]).lerp(this.points[Math.min(i+1,RINGS-1)],s-i);
      this.renderArc[j]=T.MathUtils.lerp(this.sourceArc[i],this.sourceArc[Math.min(i+1,RINGS-1)],s-i);
    }
    let arc=0;
    for(let j=0;j<count;j++) {
      const p=this.renderPoints[j];if(j)arc+=p.distanceTo(this.renderPoints[j-1]);
      this.tangent.subVectors(this.renderPoints[Math.min(j+1,count-1)],this.renderPoints[Math.max(j-1,0)]).normalize();
      if(j===0) {
        this.side.crossVectors(this.tangent,Math.abs(this.tangent.y)>.95?X_AXIS:Y_AXIS).normalize();
      } else {
        this.side.copy(this.lastSide).addScaledVector(this.tangent,-this.lastSide.dot(this.tangent)).normalize();
        if(this.side.lengthSq()<.1)this.side.crossVectors(this.tangent,Y_AXIS).normalize();
      }
      this.up.crossVectors(this.side,this.tangent).normalize();this.lastSide.copy(this.side);
      for(let face=0;face<4;face++) {
        const c0=CORNERS[face],c1=CORNERS[(face+1)%4];
        const nx=(c0[0]+c1[0])/2,ny=(c0[1]+c1[1])/2;
        for(let edge=0;edge<2;edge++) {
          const c=edge?c1:c0,k=j*8+face*2+edge;
          for(let axis=0;axis<3;axis++) {
            // Far-view readability only: widen horizontally, never push below the floor.
            const radius=axis===1?RADIUS:(this.displayRadius||RADIUS);
            this.position[k*3+axis]=p.getComponent(axis)+radius*(c[0]*this.side.getComponent(axis)+c[1]*this.up.getComponent(axis));
            this.normal[k*3+axis]=nx*this.side.getComponent(axis)+ny*this.up.getComponent(axis);
          }
          this.uv[k*2]=edge;this.uv[k*2+1]=this.renderArc[j]*.5;
        }
      }
    }
    if(this.activeIndices!==count) {
      const a=this.geometry.index.array, end=(count-1)*24, last=(count-1)*8;
      a.set(this.fullIndices);a.set([0,2,4,0,4,6,last,last+4,last+2,last,last+6,last+4],end);
      this.geometry.index.needsUpdate=true;this.geometry.setDrawRange(0,end+12);this.activeIndices=count;
    }
    for(const name of ['position','normal','uv'])this.geometry.attributes[name].needsUpdate=true;
    this.geometry.boundingBox.setFromPoints(this.points).expandByScalar((this.displayRadius||RADIUS)*Math.SQRT2);
    this.geometry.boundingBox.getBoundingSphere(this.geometry.boundingSphere);
    this.current={...this.stats[i],length:this.sourceArc[RINGS-1],renderLength:arc,headGap:this.points.at(-1).distanceTo(this.getHead()),rings:count,mainPassMeshes:1};
  }
  dispose() {
    this.mesh.removeFromParent();this.geometry.dispose();this.material.map.dispose();this.material.dispose();this.frames.length=0;
  }
}
