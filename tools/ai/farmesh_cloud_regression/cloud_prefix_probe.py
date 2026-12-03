'''Actual compute integration / consumer shader tests. No game-performance claim.'''
from pathlib import Path
import ctypes as C,json,re
import numpy as np
from gl_harness import GL,read_shader,function,perspective,depth_for
ROOT=Path(__file__).resolve().parents[3];SH=ROOT/'src/main/resources/assets/radaraddon/shaders';OUT=ROOT/'build/weather-tests';OUT.mkdir(exist_ok=True)
gl=GL()
for n,result,args in [
 ('glBindImageTexture',None,[C.c_uint,C.c_uint,C.c_int,C.c_ubyte,C.c_int,C.c_uint,C.c_uint]),
 ('glDispatchCompute',None,[C.c_uint,C.c_uint,C.c_uint]),('glMemoryBarrier',None,[C.c_uint]),
 ('glGetTexImage',None,[C.c_uint,C.c_int,C.c_uint,C.c_uint,C.c_void_p])]:
 setattr(gl,n,C.CFUNCTYPE(result,*args)(gl.egl.eglGetProcAddress(n.encode())))
checks=0
def ok(v,why):
 global checks
 checks+=1
 if not v:raise AssertionError(why)
def compute(source,label):
 shader=gl.shader(source,0x91B9,label);p=gl.glCreateProgram();gl.glAttachShader(p,shader);gl.glLinkProgram(p)
 status=C.c_int();gl.glGetProgramiv(p,0x8B82,C.byref(status));ok(status.value==1,'compute link '+label);return p
source=read_shader(SH/'cloud/prefix.comp');compute(source,'production prefix')
vertex=read_shader(SH/'cloud/cumulus.vert')
for name in ['cumulus.frag','resolve.frag','composite.frag']:gl.program(vertex,read_shader(SH/'cloud'/name),name);checks+=1
particle=(SH/'core/far_fx_particle.fsh').read_text()
particle=re.sub(r'#moj_import <radaraddon:([^>]+)>',lambda m:(SH/'include'/m[1]).read_text(),particle)
gl.program((SH/'core/far_fx_particle.vsh').read_text(),particle,'production particle');checks+=1
width,height,slices=8,4,64
proj=perspective(near=.05,far=30000,aspect=2);inverse=np.linalg.inv(proj)
distances=16*(np.exp(np.arange(slices)/63*np.log(1+14000/16))-1)
old_bounds=function(source,'weatherHeightBounds');old_segment=function(source,'weatherAlongSegment');old_density=function(source,'density');old_light=function(source,'cloudLighting');old_rain=function(source,'rainExtinction')
programs={
 'clear':'return 0.0;',
 'uniform':'return 0.006;',
 'uniform32':'return 0.006;',
 'uniform256':'return 0.006;',
 'uniform4000':'return 0.006;',
 'slab':'float d=length(p-Camera);return d>=1000.0&&d<=2000.0?0.006:0.0;',
 'far':'float d=length(p-Camera);return d>=12500.0&&d<=13500.0?0.5:0.0;'}
results={}
for case,density in programs.items():
 reach=float(case.removeprefix("uniform")) if case.startswith("uniform") and case!="uniform" else 14000.
 distances=16*(np.exp(np.arange(slices)/63*np.log(1+reach/16))-1)
 # Analytic media deliberately fill arbitrary heights; separately test the real authored bounds.
 fixture=source.replace(old_bounds,'vec2 weatherHeightBounds(){return vec2(-1e9,1e9);}').replace(old_segment,'bool weatherAlongSegment(vec3 origin,vec3 ray,float distance){return true;}').replace(old_rain,'float rainExtinction(vec3 p,vec4 weather,float distance){return 0.0;}').replace(old_density,'float density(vec3 p,vec4 weather,bool detail){'+density+'}').replace(old_light,'vec3 cloudLighting(vec3 point,vec4 weather,float d,float scatter,float distance){return vec3(.2,.5,.8);}')
 p=compute(fixture,case);target=C.c_uint();gl.glGenTextures(1,C.byref(target));gl.glBindTexture(0x0DE1,target.value)
 gl.glTexImage2D(0x0DE1,0,0x881A,width,height*slices,0,0x1908,0x1406,None)
 for parameter in (0x2801,0x2800):gl.glTexParameteri(0x0DE1,parameter,0x2601)
 for parameter in (0x2802,0x2803):gl.glTexParameteri(0x0DE1,parameter,0x812F)
 scene=gl.texture(np.ones((height,width,1),np.float32));gl.glUseProgram(p);gl.glActiveTexture(0x84C0);gl.glBindTexture(0x0DE1,scene)
 for name,value in {'SceneDepth':0,'HasFar':0,'HasDh':0,'PrefixSize':(width,height),'PrefixReach':reach,'InverseProjection':inverse,'InverseView':np.eye(4,dtype=np.float32),'Camera':[0.,400.,0.],'Sun':[0.,1.,0.]}.items():gl.uniform(p,name,value)
 gl.glBindImageTexture(0,target.value,0,0,0,0x88B9,0x881A);gl.glDispatchCompute(1,1,1);gl.glMemoryBarrier(0x20|0x08);gl.glFinish()
 actual=np.empty((slices,height,width,4),np.float32);gl.glBindTexture(0x0DE1,target.value);gl.glGetTexImage(0x0DE1,0,0x1908,0x1406,actual.ctypes.data)
 ok(gl.glGetError()==0,case+' GL errors');ok(np.isfinite(actual).all(),case+' finite')
 ok(np.max(np.diff(actual[:,:,:,3],axis=0))<=.001,case+' cumulative transmittance must never increase')
 ok(np.max(np.abs(actual[:,:,:,0:3]-(1-actual[:,:,:,3:4])*np.array([.2,.5,.8])))<.002,case+' scattering/transmittance identity')
 if case=='clear':ok(np.max(np.abs(actual-np.array([0,0,0,1])))==0,'vacuum is identity')
 if case.startswith('uniform'):
  mask=distances<9000;expected=np.exp(-.006*.06*distances[mask]);ok(np.max(np.abs(actual[mask,:,:,3]-expected[:,None,None]))<.002,'uniform-medium Beer law')
 if case=='slab':
  expected=np.exp(-.006*.06*np.clip(distances-1000,0,1000));error=float(np.max(np.abs(actual[:,:,:,3]-expected[:,None,None])));ok(error<.02,'cloud slab prefix '+str(error))
  results['slab_max_error']=error;slab_texture=target.value
 if case=='far':ok(float(actual[-1,0,0,3])<.2,'far cloud reached within work budget')
 results[case]={'last_transmittance':float(actual[-1,0,0,3])}
# Use production consumer code at front/inside/behind the same cloud.
consumer=(SH/'include/cloud_prefix.glsl').read_text()
fragment='#version 330 core\nin vec2 uv;out vec4 result;uniform float Axial;uniform vec2 Viewport;\n'+consumer+'\nvoid main(){result=vec4(cloudTransparentColor(vec3(1,0,0),Axial,Viewport),cloudSceneOccluded(Axial,Viewport)?0:1);}'
p=gl.program(vertex,fragment,'transparent prefix consumer');colors=[]
for distance in (500.,1500.,3000.):
 value=gl.draw(p,1,1,textures={'CloudPrefix':slab_texture,'CloudSceneDepth':np.ones((1,1,1),np.float32)},uniforms={'CloudPrefixReady':1,'CloudPrefixRange':14000.,'CloudPrefixSize':[float(width),float(height)],'CloudInverseProjection':inverse,'Viewport':[1.,1.],'Axial':distance})[0,0];colors.append(value.tolist())
ok(abs(colors[0][0]-1)<.001 and abs(colors[0][1])<.001,'front explosion unobscured')
ok(colors[0][0]>colors[1][0]>colors[2][0] and colors[0][1]<colors[1][1]<colors[2][1],'depth-specific front/inside/behind transport')
# A solid terrain surface must still reject a farther effect.
value=gl.draw(p,1,1,textures={'CloudPrefix':slab_texture,'CloudSceneDepth':np.full((1,1,1),depth_for(1000,.05,30000),np.float32)},uniforms={'CloudPrefixReady':1,'CloudPrefixRange':14000.,'CloudPrefixSize':[float(width),float(height)],'CloudInverseProjection':inverse,'Viewport':[1.,1.],'Axial':1500.})[0,0]
ok(value[3]==0,'terrain occludes particle')
report={'checks':checks,'failed':0,'renderer':gl.renderer,'results':results,'front_inside_behind':colors,'scope':'production compute/consumer GLSL with analytical medium fixtures; real volume programs compile; not Minecraft visuals or performance'}
(OUT/'cloud-prefix.json').write_text(json.dumps(report,indent=2));print(json.dumps(report))
