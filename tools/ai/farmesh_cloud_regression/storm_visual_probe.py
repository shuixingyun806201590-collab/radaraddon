"""Production cloud morphology / rain curtain / instanced lightning shader fixtures."""
from pathlib import Path
import numpy as np,ctypes as C,json
from gl_harness import GL,read_shader,perspective,depth_for
ROOT=Path(__file__).resolve().parents[3];OUT=ROOT/'build/weather-tests';SH=ROOT/'src/main/resources/assets/radaraddon/shaders/cloud'
OUT.mkdir(parents=True,exist_ok=True)
gl=GL();checks=0
def ok(v,why):
 global checks
 checks+=1
 if not v:raise AssertionError(why)
source=read_shader(SH/'depth.glsl')+'\n'+read_shader(SH/'volume.glsl')
p=gl.program(read_shader(SH/'cumulus.vert'),'#version 330 core\nin vec2 uv;out vec4 result;uniform float Height,Distance;uniform vec4 WeatherFixed;\n'+source+'\nvoid main(){vec3 p=vec3(uv.x*24000.0,Height,uv.y*24000.0);result=vec4(density(p,WeatherFixed,WeatherFixed.w,true),rainExtinction(p,WeatherFixed,regionalRain(WeatherFixed.xy),Distance),0,1);}','morphology + rain')
shape=np.frombuffer((ROOT/'src/main/resources/assets/radaraddon/clouds/shape128.rgba8').read_bytes(),np.uint8).reshape(128,128,128,4).astype(np.float32)/255
noise=np.full((32,32,32,4),.6,np.float32);textures={'Shape':gl.texture3d(shape),'Noise':gl.texture3d(noise)}
results={}
for name,height,weather in [('stratus',430,[.2,.9,0,.1]),('cirrus',3120,[.45,.9,0,.5]),('anvil',2550,[.9,.9,1,.5]),('mist',70,[.3,.9,0,.5])]:
 image=gl.draw(p,128,64,textures=textures,uniforms={'Height':float(height),'Distance':1000.,'WeatherFixed':weather,'RainEnabled':1,'SeaLevel':63.,'ImpulseCount':0,'StormCount':0})
 density=image[:,:,0];ok(np.isfinite(image).all(),name+' finite');ok(float(density.max())>.002,name+' has density');ok(float(density.min())>=0 and float(density.max())<=1,name+' bounded');results[name]={'max':float(density.max()),'occupied':int(np.count_nonzero(density>.002)),'stddev':float(density.std())}
ok(200<results['cirrus']['occupied']<7800,'cirrus remains broken, not a solid slab');ok(results['stratus']['stddev']>.01,'stratus retains structure');ok(results['anvil']['stddev']>.01,'anvil retains structure')
for distance,weather,expected in [(20.,[.8,.8,1,.5],False),(1000.,[.8,.8,1,.5],True),(1000.,[.2,.8,0,.5],False)]:
 image=gl.draw(p,8,8,textures=textures,uniforms={'Height':100.,'Distance':distance,'WeatherFixed':weather,'RainEnabled':1,'SeaLevel':63.,'ImpulseCount':0,'StormCount':0})
 ok(bool(np.any(image[:,:,1]>0))==expected,'rain curtain range/region gate')
# Actual instanced branched bolts and scene depth.
gl.glDrawArraysInstanced=C.CFUNCTYPE(None,C.c_uint,C.c_int,C.c_int,C.c_int)(gl.egl.eglGetProcAddress(b'glDrawArraysInstanced'))
gl.glDrawArrays=lambda mode,first,count:gl.glDrawArraysInstanced(mode,first,6,24)
q=gl.program(read_shader(SH/'lightning.vert'),read_shader(SH/'lightning.frag'),'production lightning')
projection=perspective(near=.05,far=30000,aspect=2);inverse=np.linalg.inv(projection)
uniforms={'StormCount':1,'StormOrigin[0]':[0.,1000.,-1500.,1.],'StormShape[0]':[600.,12345.],'CameraHeight':1000.,'ViewProjection':projection,'InverseView':np.eye(4,dtype=np.float32),'Viewport':[512.,256.],'InverseProjection':inverse,'CloudPrefixReady':0,'HasFar':0,'HasDh':0}
counts={}
for name,depth in [('visible',1.),('terrain',float(depth_for(500,.05,30000)))]:
 image=gl.draw(q,512,256,textures={'SceneDepth':np.full((256,512,1),depth,np.float32)},uniforms=uniforms);ok(np.isfinite(image).all(),name+' bolt finite');counts[name]=int(np.count_nonzero(image[:,:,3]>.001))
ok(counts['visible']>50,'branched lightning visible');ok(counts['terrain']==0,'near terrain occludes lightning')
# Match the short projection used by an ordinary 13-chunk client. The previous
# 30km fixture alone masked vanilla far-plane clipping before fragment occlusion.
short=perspective(near=.05,far=256,aspect=2)
uniforms.update(ViewProjection=short,InverseProjection=np.linalg.inv(short))
for name,depth in [('short_far_visible',1.),('short_far_terrain',float(depth_for(100,.05,256)))]:
 image=gl.draw(q,512,256,textures={'SceneDepth':np.full((256,512,1),depth,np.float32)},uniforms=uniforms)
 ok(np.isfinite(image).all(),name+' finite');counts[name]=int(np.count_nonzero(image[:,:,3]>.001))
ok(counts['short_far_visible']>50,'1500m lightning survives ordinary 256m projection far plane')
ok(counts['short_far_terrain']==0,'short-far lightning still respects actual foreground terrain')
old_vertex=read_shader(SH/'lightning.vert').replace('clip.z=min(clip.z,clip.w);','')
old_program=gl.program(old_vertex,read_shader(SH/'lightning.frag'),'counterexample without far clamp')
old_image=gl.draw(old_program,512,256,textures={'SceneDepth':np.ones((256,512,1),np.float32)},uniforms=uniforms)
counts['old_short_far_visible']=int(np.count_nonzero(old_image[:,:,3]>.001))
ok(counts['old_short_far_visible']==0,'old path reproduces loss of the 1500m bolt at normal far distance')
report={'checks':checks,'failed':0,'morphology':results,'lightning_pixels':counts,'renderer':gl.renderer,'scope':'actual shipped shape texture and production GLSL; density/occlusion fixtures, not artistic approval or Minecraft performance'}
(OUT/'storm-visual-gpu.json').write_text(json.dumps(report,indent=2));print(json.dumps(report))
