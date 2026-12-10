"""Actual instanced rain/snow shader, masking and integer layout; not Minecraft/performance acceptance."""
from pathlib import Path
import numpy as np,ctypes as C,json
from gl_harness import GL,read_shader,perspective,depth_for
ROOT=Path(__file__).resolve().parents[3];OUT=ROOT/'build/weather-tests';SH=ROOT/'src/main/resources/assets/radaraddon/shaders/cloud'
gl=GL();gl.glDrawArraysInstanced=C.CFUNCTYPE(None,C.c_uint,C.c_int,C.c_int,C.c_int)(gl.egl.eglGetProcAddress(b'glDrawArraysInstanced'))
vertex=read_shader(SH/'precipitation.vert');fragment=read_shader(SH/'precipitation.frag');p=gl.program(vertex,fragment,'production regional rain')
# Use the production buffer texture, and keep the former 2D texture shader as a pixel oracle.
for name,result,args in [('glGenBuffers',None,[C.c_int,C.POINTER(C.c_uint)]),('glBindBuffer',None,[C.c_uint,C.c_uint]),('glBufferData',None,[C.c_uint,C.c_ssize_t,C.c_void_p,C.c_uint]),('glTexBuffer',None,[C.c_uint,C.c_uint,C.c_uint])]:
 setattr(gl,name,C.CFUNCTYPE(result,*args)(gl.egl.eglGetProcAddress(name.encode())))
def buffer_surface(data):
 data=np.ascontiguousarray(data,dtype=np.float32);buffer=C.c_uint();texture=C.c_uint();gl.glGenBuffers(1,C.byref(buffer));gl.glBindBuffer(0x8892,buffer.value);gl.glBufferData(0x8892,data.nbytes,data.ctypes.data,0x88E0);gl.glGenTextures(1,C.byref(texture));gl.glBindTexture(0x8C2A,texture.value);gl.glTexBuffer(0x8C2A,0x8814,buffer.value);return (0x8C2A,texture.value)
reference=vertex.replace('uniform samplerBuffer Surface;','uniform sampler2D Surface;').replace('texelFetch(Surface,(cell.x&15)+((cell.y&15)<<4))','texelFetch(Surface,cell&ivec2(15),0)')
reference=reference.replace('texelFetch(Surface,256+event*2)','texelFetch(Surface,ivec2((256+event*2)&15,(256+event*2)>>4),0)').replace('texelFetch(Surface,257+event*2)','texelFetch(Surface,ivec2((257+event*2)&15,(257+event*2)>>4),0)')
reference_program=gl.program(reference,fragment,'previous texture column reference')
checks=0
def ok(v,why):
 global checks
 checks+=1
 if not v:raise AssertionError(why)
projection=perspective(near=.05,far=30000,aspect=2);inverse=np.linalg.inv(projection)
uniforms={'GridOrigin':(-8,-8),'GridRelative':[-32.,-32.],'CameraHeight':100.,'FallPhase':[.2,.4],'ViewProjection':projection,'InverseView':np.eye(4,dtype=np.float32),'Viewport':[512.,256.],'Daylight':.85,'InverseProjection':inverse,'HasFar':0,'HasDh':0,'CloudPrefixReady':0,'FarDepth':0,'DhDepth':0,'CloudPrefix':0,'CloudSceneDepth':0}
surface=np.zeros((16,16,4),np.float32);surface[:,:,0]=0;surface[:,:,1]=1;surface[:,:,2]=300;surface[:,:,3]=.6
original_draw=gl.glDrawArrays;gl.glDrawArrays=lambda mode,first,count:gl.glDrawArraysInstanced(mode,first,6,2048)
results={};pictures={}
for name,amount,roof,occluder in [('drizzle',.15,0,1),('moderate',.5,0,1),('rain',1,0,1),('dry',0,0,1),('roof',1,300,1),('snow',-1,0,1),('terrain',1,0,float(depth_for(3,.05,30000)))]:
 data=surface.copy();data[:,:,0]=roof;data[:,:,1]=amount
 image=gl.draw(p,512,256,textures={'SceneDepth':np.full((256,512,1),occluder,np.float32),'Surface':buffer_surface(data)},uniforms=uniforms)
 reference_image=gl.draw(reference_program,512,256,textures={'SceneDepth':np.full((256,512,1),occluder,np.float32),'Surface':data},uniforms=uniforms)
 ok(float(np.max(np.abs(image-reference_image)))<.000001,name+' identical to prior texture fetch')
 ok(np.isfinite(image).all(),name+' finite');n=int(np.count_nonzero(image[:,:,3]>.001));results[name]=n;pictures[name]=image
ok(results['rain']>20,'rain visible');ok(results['dry']==0,'clear weather has no rain');ok(results['roof']==0,'roof prevents under-ceiling drops');ok(results['snow']>5,'snow visible');ok(results['terrain']<results['rain'],'opaque nearby terrain hides farther rain');ok(not np.array_equal(pictures['rain'],pictures['snow']),'snow and rain shapes differ')
ok(results['drizzle']>0,'drizzle visible');ok(results['drizzle']<results['moderate']<results['rain'],'rain coverage rises continuously with intensity')
# No category threshold pops: nearly equal intensity must give nearly equal images.
near=[]
for amount in [.45,.45001]:
 data=surface.copy();data[:,:,1]=amount
 near.append(gl.draw(p,512,256,textures={'SceneDepth':np.ones((256,512,1),np.float32),'Surface':buffer_surface(data)},uniforms=uniforms))
ok(float(np.max(np.abs(near[0]-near[1])))<.01,'continuous intensity without category pop')
# Directly exercise the CPU-sampled anchor and cellHash on the GPU, including distant/negative origin.
# Individual layer/cycle positions now vary inside that same sampled block. Their actual trajectories,
# block containment and world anchoring are checked separately in weather_20261210/rain/gpu_checks.py.
diagnostic=vertex.replace('out vec2 tex;','out vec2 tex;\nout vec2 sampleXZ;flat out uint sampleHash;')
diagnostic=diagnostic.replace('gl_Position=strength>0.0?clip:vec4(2.0,2.0,2.0,1.0);','sampleXZ=GridRelative+vec2(local)*4.0+sampled;sampleHash=hash;gl_Position=vec4((float(gl_InstanceID)+.5)/1024.0-1.0,0,0,1);gl_PointSize=1.0;')
q=gl.program(diagnostic,'#version 330 core\nin vec2 sampleXZ;flat in uint sampleHash;out vec4 result;void main(){result=vec4(sampleXZ,float(sampleHash&65535u),float(sampleHash>>16u));}','GPU column layout')
gl.glDrawArrays=lambda mode,first,count:gl.glDrawArraysInstanced(0x0000,0,1,2048)
rows=np.loadtxt(OUT/'precipitation-layout-oracle.csv',delimiter=',',skiprows=1);error=0.
for origin in np.unique(rows[:,:2],axis=0):
 group=rows[np.all(rows[:,:2]==origin,axis=1)];u=dict(uniforms);u['GridOrigin']=tuple(map(int,origin))
 image=gl.draw(q,2048,1,textures={'Surface':buffer_surface(surface)},uniforms=u)[0,::8,:]
 delta=float(np.max(np.abs(image-group[:,3:7])));error=max(error,delta);ok(delta<.00001,'production CPU/GPU cell origins/hash match '+str(origin))
report={'checks':checks,'failed':0,'pixels':results,'layout_max_error':error,'renderer':gl.renderer,'scope':'production instanced shaders, clear/rain/snow/roof/terrain fixtures and 1024 CPU/GPU cell layouts; not real-game visual or performance acceptance'}
(OUT/'precipitation-gpu.json').write_text(json.dumps(report,indent=2));print(json.dumps(report))
