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
def reference(source):
 # The rain field and the individual drops must agree about the same
 # texture layout. Change only the storage and fetch in both shader stages.
 source=source.replace('texelFetch(Surface,','column2D(')
 return source.replace('uniform samplerBuffer Surface;', '''uniform sampler2D Surface;
vec4 column2D(int slot){return texelFetch(Surface,ivec2(slot&15,slot>>4),0);}''')
reference_program=gl.program(reference(vertex),reference(fragment),'previous texture column reference')
checks=0
def ok(v,why):
 global checks
 checks+=1
 if not v:raise AssertionError(why)
projection=perspective(near=.05,far=30000,aspect=2);inverse=np.linalg.inv(projection)
uniforms={'RainBands':(16,4),'FarOrigin':(-8,-8),'FarRelative':[-96.,-96.],'RainSlant':[.14,.05],'GridOrigin':(-8,-8),'GridRelative':[-32.,-32.],'CameraHeight':100.,'FallPhase':[.2,.4],'ViewProjection':projection,'InverseView':np.eye(4,dtype=np.float32),'Viewport':[512.,256.],'Daylight':.85,'InverseProjection':inverse,'HasFar':0,'HasDh':0,'CloudPrefixReady':0,'FarDepth':0,'DhDepth':0,'CloudPrefix':0,'CloudSceneDepth':0}
surface=np.zeros((32,16,4),np.float32);surface[:,:,0]=0;surface[:,:,1]=1;surface[:,:,2]=300;surface[:,:,3]=.6
original_draw=gl.glDrawArrays;gl.glDrawArrays=lambda mode,first,count:gl.glDrawArraysInstanced(mode,first,6,5120)
# The supplemental layer is transparent over dry cells and snow. Accumulate
# premultiplied RGB just as in the renderer, with an extra alpha coverage
# channel for this offscreen probe. An unblended draw would erase near drops.
C.CFUNCTYPE(None,C.c_uint)(gl.egl.eglGetProcAddress(b'glEnable'))(0x0BE2)
C.CFUNCTYPE(None,C.c_uint,C.c_uint)(gl.egl.eglGetProcAddress(b'glBlendFunc'))(1,0x0303)
results={};pictures={}
for name,amount,roof,occluder in [('drizzle',.15,0,1),('moderate',.5,0,1),('rain',1,0,1),('dry',0,0,1),('roof',1,300,1),('snow',-1,0,1),('terrain',1,0,float(depth_for(3,.05,30000)))]:
 data=surface.copy();data[:,:,0]=roof;data[:,:,1]=amount
 image=gl.draw(p,512,256,textures={'SceneDepth':np.full((256,512,1),occluder,np.float32),'Surface':buffer_surface(data)},uniforms=uniforms)
 reference_image=gl.draw(reference_program,512,256,textures={'SceneDepth':np.full((256,512,1),occluder,np.float32),'Surface':data},uniforms=uniforms)
 ok(float(np.max(np.abs(image-reference_image)))<.000001,name+' identical to prior texture fetch')
 ok(np.isfinite(image).all(),name+' finite');n=int(np.count_nonzero(image[:,:,3]>.001));results[name]=n;pictures[name]=image
ok(results['rain']>20,'rain visible');ok(results['dry']==0,'clear weather has no rain');ok(results['roof']==0,'roof prevents under-ceiling drops');ok(results['snow']>5,'snow visible');ok(results['terrain']<results['rain'],'opaque nearby terrain hides farther rain');ok(not np.array_equal(pictures['rain'],pictures['snow']),'snow and rain shapes differ')
ok(results['drizzle']>0,'drizzle visible');ok(results['drizzle']<results['moderate']<results['rain'],'rain coverage rises continuously with intensity')
# Real outer samples only. Beyond 44 m drizzle is gone, and beyond 64 m
# only the violent front remains. No extra rain in unverified dry columns.
for lo,hi,amount,visible in [(47,58,.15,False),(47,58,.52,True),(67,77,.52,False),(67,77,1,True)]:
 data=surface.copy();data[:,:,1]=0
 for z in range(-8,8):
  for x in range(-8,8):
   h=(x*1973+z*9277+89173)&0xffffffff;h=((h^(h>>16))*0x85ebca6b)&0xffffffff;h^=h>>13
   px=x*12+int(.5+(h&1023)*11/1024)+.5;pz=z*12+int(.5+((h>>10)&1023)*11/1024)+.5
   if lo<=np.hypot(px,pz)<=hi:data[16+(z&15),x&15,1]=amount
 img=gl.draw(p,512,256,textures={'SceneDepth':np.ones((256,512,1),np.float32),'Surface':buffer_surface(data)},uniforms=uniforms)
 hits=int(np.count_nonzero(img[:,:,3]>.001));results[f'ring{lo}_{amount}']=hits
 ok((hits>0)==visible,f'outer ring {lo}..{hi} amount={amount}: {hits}')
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
diagnostic=diagnostic.replace('vec2 base=', 'sampleXZ=(distant?FarRelative:GridRelative)+vec2(local)*stepSize+sampled;sampleHash=hash;gl_Position=vec4((float(gl_InstanceID)+.5)/1024.0-1.0,0,0,1);gl_PointSize=1.0;return;vec2 base=')
q=gl.program(diagnostic,'#version 330 core\nin vec2 sampleXZ;flat in uint sampleHash;out vec4 result;void main(){result=vec4(sampleXZ,float(sampleHash&65535u),float(sampleHash>>16u));}','GPU column layout')
gl.glDisable(0x0BE2)
gl.glDrawArrays=lambda mode,first,count:gl.glDrawArraysInstanced(0x0000,0,1,2048)
rows=np.loadtxt(OUT/'precipitation-layout-oracle.csv',delimiter=',',skiprows=1);error=0.
for origin in np.unique(rows[:,:2],axis=0):
 group=rows[np.all(rows[:,:2]==origin,axis=1)];u=dict(uniforms);u['RainBands']=(8,0);u['GridOrigin']=tuple(map(int,origin))
 image=gl.draw(q,2048,1,textures={'Surface':buffer_surface(surface)},uniforms=u)[0,::8,:]
 delta=float(np.max(np.abs(image-group[:,3:7])));error=max(error,delta);ok(delta<.00001,'production CPU/GPU cell origins/hash match '+str(origin))
report={'checks':checks,'failed':0,'pixels':results,'layout_max_error':error,'renderer':gl.renderer,'scope':'production instanced shaders, clear/rain/snow/roof/terrain fixtures and 1024 CPU/GPU cell layouts; not real-game visual or performance acceptance'}
(OUT/'precipitation-gpu.json').write_text(json.dumps(report,indent=2));print(json.dumps(report))
