// Browser adapter of the project's CURRENT ConventionalShockwaveMesh / shockwave_refraction.
// Source: feat/conventional-shockwave@299cfd14 (identical shader/mesh in the task baseline).
// Original shaders + mesh source and their blob hashes are included in mod_resources/new_shockwave.
import * as THREE from '../viewer/three.module.js';
import {clamp,smooth} from './timeline.js';
export class ShockwaveV4{
 constructor(){
  this.scene=new THREE.Scene();const count=48*12*6;this.geometry=new THREE.BufferGeometry();
  for(const [name,size] of [['position',3],['aBend',2],['aWave',4]])this.geometry.setAttribute(name,new THREE.BufferAttribute(new Float32Array(count*size),size).setUsage(THREE.DynamicDrawUsage));
  this.material=new THREE.ShaderMaterial({transparent:true,depthWrite:false,depthTest:false,side:THREE.DoubleSide,uniforms:{Sampler0:{value:null},SceneDepth:{value:null},Viewport:{value:new THREE.Vector4(0,0,1,1)},CopyScale:{value:new THREE.Vector2(1,1)}},vertexShader:`attribute vec2 aBend;attribute vec4 aWave;varying vec2 bend;varying vec4 wave;void main(){gl_Position=projectionMatrix*modelViewMatrix*vec4(position,1.);bend=aBend;wave=aWave;}`,fragmentShader:`uniform sampler2D Sampler0,SceneDepth;uniform vec4 Viewport;uniform vec2 CopyScale;varying vec2 bend;varying vec4 wave;
void main(){if(wave.a<.003)discard;vec2 uv=(gl_FragCoord.xy-Viewport.xy)/Viewport.zw;if(gl_FragCoord.z>texture2D(SceneDepth,uv).r+.00002)discard;
// Original V4: screen-space blocks on the pressure front, not a painted ring.
vec2 cell=floor(gl_FragCoord.xy/4.);float grain=fract(sin(dot(cell,vec2(12.9898,78.233)))*43758.5453);vec2 offset=bend*(.8+.35*grain)*Viewport.w/1080./Viewport.zw;vec2 edge=.5/(CopyScale*2048.);vec3 scene=texture2D(Sampler0,clamp(uv+offset,edge,1.-edge)*CopyScale).rgb;gl_FragColor=vec4(mix(scene,wave.rgb,.035),wave.a);}`});
  this.mesh=new THREE.Mesh(this.geometry,this.material);this.mesh.frustumCulled=false;this.scene.add(this.mesh);
 }
 update(effect,camera,sceneColor,depth,w,h){
  const state=effect.state,s=state.shockwave,c=effect.config;this.mesh.visible=s.visible&&effect.allowed('shockwave');if(!this.mesh.visible)return;
  const age=state.t-c.stages.shockwave.start,envelope=smooth(age/.04)*Math.pow(1-s.u,.8),radius=s.radius,vertical=1,center=new THREE.Vector3(...c.anchor),relative=center.clone().sub(camera.position);
  const distance=relative.length(),pixels=(14+90*(c.stages.shockwave.intensity??.65))*Math.min(1.5,Math.max(.15,70/Math.max(1,distance)));
  const right=new THREE.Vector3().setFromMatrixColumn(camera.matrixWorld,0),up=new THREE.Vector3().setFromMatrixColumn(camera.matrixWorld,1),pos=this.geometry.attributes.position,bend=this.geometry.attributes.aBend,wave=this.geometry.attributes.aWave;let v=0;
  const vertex=(a,p)=>{
   const nx=Math.cos(a)*Math.cos(p),ny=Math.sin(p)/vertical,nz=Math.sin(a)*Math.cos(p),inv=1/Math.hypot(nx,ny,nz);
   const x=relative.x+nx*radius,y=relative.y+Math.sin(p)*radius*vertical,z=relative.z+nz*radius,facing=(nx*x+ny*y+nz*z)*inv/Math.max(1e-6,Math.hypot(x,y,z));
   const rim=facing>0?0:Math.pow(1-Math.abs(facing),3.4),irregular=.7+.18*Math.sin(a*7+p*11)+.12*Math.sin(a*17-p*9),amp=pixels*irregular*envelope;
   pos.setXYZ(v,center.x+nx*radius,center.y+Math.sin(p)*radius*vertical,center.z+nz*radius);
   bend.setXY(v,(nx*right.x+ny*right.y+nz*right.z)*inv*amp,(nx*up.x+ny*up.y+nz*up.z)*inv*amp);wave.setXYZW(v,.85,.9,.93,envelope*rim*.92*(c.stages.shockwave.opacity??1));v++;
  };
  for(let y=0;y<12;y++)for(let i=0;i<48;i++){
   const p0=-Math.PI/2+Math.PI*y/12,p1=-Math.PI/2+Math.PI*(y+1)/12,a=Math.PI*2*i/48,b=Math.PI*2*(i+1)/48;
   vertex(a,p0);vertex(b,p0);vertex(b,p1);vertex(a,p0);vertex(b,p1);vertex(a,p1);
  }
  pos.needsUpdate=bend.needsUpdate=wave.needsUpdate=true;
  const u=this.material.uniforms;u.Sampler0.value=sceneColor;u.SceneDepth.value=depth;u.Viewport.value.set(0,0,w,h);u.CopyScale.value.set(1,1);
 }
 dispose(){this.geometry.dispose();this.material.dispose();}
}
