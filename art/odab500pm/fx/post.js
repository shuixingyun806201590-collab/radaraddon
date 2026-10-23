import * as THREE from '../viewer/three.module.js';
import {ShockwaveV4} from './shockwave_v4.js';
const vertex=`varying vec2 vUv;void main(){vUv=uv;gl_Position=vec4(position.xy,0.,1.);}`;
const combine=`uniform sampler2D sceneMap,fxMap,bloomMap;uniform vec2 texel,center;uniform float heat,time,bloom,exposure,flash,ringRadius,ringStrength,aspect;varying vec2 vUv;
vec3 getColor(vec2 uv){vec4 f=texture2D(fxMap,uv);return texture2D(sceneMap,uv).rgb*(1.-f.a)+f.rgb;}
void main(){vec2 q=vUv-center;q.x*=aspect;float r=length(q);float band=exp(-pow((r-ringRadius)*80.,2.))*ringStrength;float cloud=texture2D(fxMap,vUv).a;
vec2 warp=vec2(sin(vUv.y*83.+vUv.x*47.+time*7.)+sin(vUv.y*147.-vUv.x*67.-time*3.),cos(vUv.x*79.+vUv.y*93.+time*6.))*heat*cloud*.5;
vec2 uv=clamp(vUv+warp,vec2(.001),vec2(.999));
vec3 color=getColor(uv)+texture2D(bloomMap,vUv).rgb*bloom;
color+=vec3(1.,.84,.58)*flash*.20*exp(-r*r*7.);color=vec3(1.)-exp(-color*exposure);color=pow(max(color,vec3(0.)),vec3(1./2.2));
float vignette=1.-.18*dot(vUv-.5,vUv-.5);gl_FragColor=vec4(color*vignette,1.);}`;
const bright=`uniform sampler2D sceneMap,fxMap;varying vec2 vUv;void main(){vec4 f=texture2D(fxMap,vUv);vec3 c=texture2D(sceneMap,vUv).rgb*(1.-f.a)+f.rgb;gl_FragColor=vec4(max(c-vec3(.9),vec3(0.)),1.);}`;
const blur=`uniform sampler2D inputMap;uniform vec2 direction;varying vec2 vUv;void main(){vec3 c=texture2D(inputMap,vUv).rgb*.227027;c+=texture2D(inputMap,vUv+direction*1.384615).rgb*.316216;c+=texture2D(inputMap,vUv-direction*1.384615).rgb*.316216;c+=texture2D(inputMap,vUv+direction*3.230769).rgb*.070270;c+=texture2D(inputMap,vUv-direction*3.230769).rgb*.070270;gl_FragColor=vec4(c,1.);}`;
function target(w,h,depth=false){const t=new THREE.WebGLRenderTarget(w,h,{type:THREE.HalfFloatType,format:THREE.RGBAFormat,depthBuffer:depth,minFilter:THREE.LinearFilter,magFilter:THREE.LinearFilter});if(depth)t.depthTexture=new THREE.DepthTexture(w,h,THREE.UnsignedIntType);return t;}
export class EffectCompositor{
 constructor(renderer){this.renderer=renderer;this.scene=new THREE.Scene();this.camera=new THREE.Camera();this.quad=new THREE.Mesh(new THREE.PlaneGeometry(2,2));this.scene.add(this.quad);
 this.shockwave=new ShockwaveV4();this.composite=target(1,1);this.copy=new THREE.ShaderMaterial({vertexShader:vertex,fragmentShader:`uniform sampler2D map;varying vec2 vUv;void main(){gl_FragColor=texture2D(map,vUv);}`,uniforms:{map:{value:this.composite.texture}}});this.main=target(1,1,true);this.fx=target(1,1);this.a=target(1,1);this.b=target(1,1);
 this.bright=new THREE.ShaderMaterial({vertexShader:vertex,fragmentShader:bright,uniforms:{sceneMap:{value:this.main.texture},fxMap:{value:this.fx.texture}}});
 this.blur=new THREE.ShaderMaterial({vertexShader:vertex,fragmentShader:blur,uniforms:{inputMap:{value:null},direction:{value:new THREE.Vector2()}}});
 this.combine=new THREE.ShaderMaterial({vertexShader:vertex,fragmentShader:combine,uniforms:{sceneMap:{value:this.main.texture},fxMap:{value:this.fx.texture},bloomMap:{value:this.a.texture},texel:{value:new THREE.Vector2()},center:{value:new THREE.Vector2(.5,.5)},heat:{value:0},time:{value:0},bloom:{value:.9},exposure:{value:1},flash:{value:0},ringRadius:{value:0},ringStrength:{value:0},aspect:{value:1}}});}
 resize(w,h){this.width=w;this.height=h;this.composite.setSize(w,h);this.main.setSize(w,h);this.fx.setSize(w,h);this.a.setSize(Math.max(1,w>>2),Math.max(1,h>>2));this.b.setSize(Math.max(1,w>>2),Math.max(1,h>>2));}
 pass(material,target){this.quad.material=material;this.renderer.setRenderTarget(target);this.renderer.clear();this.renderer.render(this.scene,this.camera);}
 render(scene,camera,effect){const r=this.renderer,s=effect.state,c=effect.config;r.autoClear=true;r.setRenderTarget(this.main);r.setClearColor(0x303c43,1);r.clear();r.render(scene,camera);
 effect.prepare(camera,this.main.depthTexture,this.width,this.height);r.setRenderTarget(this.fx);r.setClearColor(0x000000,0);r.clear();r.render(effect.volumeScene,camera);
 this.pass(this.bright,this.a);this.blur.uniforms.inputMap.value=this.a.texture;this.blur.uniforms.direction.value.set(3/this.a.width,0);this.pass(this.blur,this.b);this.blur.uniforms.inputMap.value=this.b.texture;this.blur.uniforms.direction.value.set(0,3/this.b.height);this.pass(this.blur,this.a);
 const u=this.combine.uniforms,center=new THREE.Vector3(...c.anchor).project(camera),edge=new THREE.Vector3(s.shockwave.radius,c.anchor[1],0).project(camera);
 u.center.value.set(center.x*.5+.5,center.y*.5+.5);u.aspect.value=this.width/this.height;u.ringRadius.value=Math.abs(edge.x-center.x)*.5*this.width/this.height;u.ringStrength.value=0;
 u.heat.value=effect.allowed('fire')&&s.fire.visible?c.post.heat*s.fire.opacity:0;u.time.value=s.t;u.flash.value=effect.allowed('fire')?s.fire.flash:0;u.bloom.value=c.post.bloom;u.exposure.value=c.post.exposure;this.pass(this.combine,this.composite);this.pass(this.copy,null);
 this.shockwave.update(effect,camera,this.composite.texture,this.main.depthTexture,this.width,this.height);
 if(this.shockwave.mesh.visible){r.autoClear=false;r.render(this.shockwave.scene,camera);r.autoClear=true;}}
}
