import * as THREE from './viewer/three.module.js';
import {FuelAirEffect} from './fx/effect.js';
import {stageTime} from './fx/timeline.js';
// Bake the same live volume shader into portable RGBA atlases. Not game physics.
export async function createBaker(resources,preset,size=192){
 const renderer=new THREE.WebGLRenderer({alpha:true,premultipliedAlpha:false,preserveDrawingBuffer:true,antialias:false});renderer.setSize(size,size);renderer.setPixelRatio(1);renderer.outputColorSpace=THREE.LinearSRGBColorSpace;renderer.toneMapping=THREE.NoToneMapping;
 const effect=new FuelAirEffect(structuredClone(preset),resources);effect.config.budget.volumeSteps=72;
 const target=new THREE.WebGLRenderTarget(size,size,{type:THREE.HalfFloatType,format:THREE.RGBAFormat,depthBuffer:false});const screen=new THREE.Scene(),screenCam=new THREE.Camera();
 const mat=new THREE.ShaderMaterial({transparent:false,blending:THREE.NoBlending,uniforms:{map:{value:target.texture}},vertexShader:'varying vec2 vUv;void main(){vUv=uv;gl_Position=vec4(position.xy,0.,1.);}',fragmentShader:'uniform sampler2D map;varying vec2 vUv;void main(){vec4 f=texture2D(map,vUv);vec3 c=f.rgb/max(f.a,.001);c=pow(vec3(1.)-exp(-c),vec3(1./2.2));gl_FragColor=vec4(c,f.a);}'});screen.add(new THREE.Mesh(new THREE.PlaneGeometry(2,2),mat));
 const camera=new THREE.OrthographicCamera(-25,25,25,-25,.1,200);camera.position.set(0,8,80);camera.lookAt(0,8,0);
 return {frame(name,u){
  effect.mode=name;const t=stageTime(name,u,effect.config);effect.setTime(t);
  const dim=name==='smoke'?48:name==='fire'?43:39,center=name==='smoke'?16:6.5;
  camera.left=-dim/2;camera.right=dim/2;camera.top=dim/2;camera.bottom=-dim/2;camera.position.set(0,center,80);camera.lookAt(0,center,0);camera.updateProjectionMatrix();camera.updateMatrixWorld();effect.prepare(camera,null,size,size,true);
  renderer.setRenderTarget(target);renderer.setClearColor(0,0);renderer.clear();renderer.render(effect.volumeScene,camera);renderer.setRenderTarget(null);renderer.setClearColor(0,0);renderer.clear();renderer.render(screen,screenCam);return renderer.domElement.toDataURL('image/png');
 },dispose(){effect.dispose();target.dispose();mat.dispose();renderer.dispose()}};
}
