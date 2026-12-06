"""Compare real authored weather against a frozen pre-optimization jar. No game FPS claim."""
from pathlib import Path
import sys,re,zipfile,json,ctypes as C
import numpy as np
from gl_harness import GL,read_shader,perspective
ROOT=Path(__file__).resolve().parents[3];SH=ROOT/'src/main/resources/assets/radaraddon/shaders/cloud';OUT=ROOT/'build/weather-tests'
jar=zipfile.ZipFile(sys.argv[1]);base='assets/radaraddon/shaders/cloud/'
def old(file):
 s=jar.read(base+file).decode()
 return re.sub(r'^\s*#include\s+"([^"]+)"\s*$',lambda m:old(m[1]),s,flags=re.M)
gl=GL();checks=0
for name,result,args in [('glBindImageTexture',None,[C.c_uint,C.c_uint,C.c_int,C.c_ubyte,C.c_int,C.c_uint,C.c_uint]),('glDispatchCompute',None,[C.c_uint,C.c_uint,C.c_uint]),('glMemoryBarrier',None,[C.c_uint]),('glGetTexImage',None,[C.c_uint,C.c_int,C.c_uint,C.c_uint,C.c_void_p])]:
 setattr(gl,name,C.CFUNCTYPE(result,*args)(gl.egl.eglGetProcAddress(name.encode())))
def ok(v,why):
 global checks
 checks+=1
 if not v:raise AssertionError(why)
def program(source,label):
 sh=gl.shader(source,0x91B9,label);p=gl.glCreateProgram();gl.glAttachShader(p,sh);gl.glLinkProgram(p);n=C.c_int();gl.glGetProgramiv(p,0x8B82,C.byref(n));ok(n.value==1,label+' linked');return p
raw=(ROOT/'src/main/resources/assets/radaraddon/clouds/shape128.rgba8').read_bytes();ok(raw==jar.read('assets/radaraddon/clouds/shape128.rgba8'),'shape unchanged')
shape=np.frombuffer(raw,np.uint8).reshape(128,128,128,4).astype(np.float32)/255
storm_noise=gl.texture3d(np.full((32,32,32,4),[.82,.9,.5,1],np.float32))
rain_noise=gl.texture3d(np.full((32,32,32,4),[.60,.9,.5,1],np.float32))
textures={'Shape':gl.texture3d(shape),'Noise':storm_noise}
old_source=old('prefix.comp');new_source=read_shader(SH/'prefix.comp');programs=[program(x,n) for x,n in [(old_source,'frozen prefix'),(new_source,'optimized prefix')]]
work_programs=[program(x.replace('vec4(sum,trans)','vec4(float(work),0,0,trans)'),n) for x,n in [(old_source,'frozen work witness'),(new_source,'optimized work witness')]]
w,h,slices=8,4,64;target=C.c_uint();gl.glGenTextures(1,C.byref(target));gl.glBindTexture(0x0DE1,target.value);gl.glTexImage2D(0x0DE1,0,0x881A,w,h*slices,0,0x1908,0x1406,None)
scene=gl.texture(np.ones((h,w,1),np.float32));inv=np.linalg.inv(perspective(near=.05,far=30000,aspect=2))
def dispatch(p,height,reach,sea=63):
 gl.glUseProgram(p)
 for unit,(name,tex) in enumerate([('SceneDepth',scene),*textures.items()]):
  gl.glActiveTexture(0x84C0+unit);gl.glBindTexture(0x0DE1 if unit==0 else 0x806F,tex if unit==0 else tex[1]);gl.uniform(p,name,unit)
 for name,value in {'HasFar':0,'HasDh':0,'PrefixSize':(w,h),'PrefixReach':float(reach),'InverseProjection':inv,'InverseView':np.eye(4,dtype=np.float32),'Camera':[0.,float(height),0.],'SeaLevel':float(sea),'Sun':[0.,1.,0.],'SunSamples':5,'RainEnabled':1,'CloudLight':[1.,.9,.8],'SkyLight':[.2,.4,.7],'ImpulseCount':0,'StormCount':0}.items():gl.uniform(p,name,value)
 gl.glBindImageTexture(0,target.value,0,0,0,0x88B9,0x881A);gl.glDispatchCompute(1,1,1);gl.glMemoryBarrier(0x20|0x08);gl.glFinish()
 data=np.empty((slices,h,w,4),np.float32);gl.glBindTexture(0x0DE1,target.value);gl.glGetTexImage(0x0DE1,0,0x1908,0x1406,data.ctypes.data);ok(gl.glGetError()==0,'dispatch no GL error');return data
cases={}
for name,height,reach,sea in [('above',5000,1000,63),('below',0,32,63),('rain_near',100,100,63),('rain_lower_boundary',51,100,63),('cloud_crossing',3200,14000,63),('fog_high_sea',4050,100,4000)]:
 # Only the ray crossing the actual cloud body sees intentionally changed geometry.
 textures['Noise']=rain_noise if name=='cloud_crossing' else storm_noise
 a,b=[dispatch(p,height,reach,sea) for p in programs];error=float(np.max(np.abs(a-b)));ok(error<=.00001,name+' authored output unchanged '+str(error));ok(np.isfinite(b).all(),name+' finite')
 before,after=[float(dispatch(p,height,reach,sea)[-1,:,:,0].sum()) for p in work_programs];ok(after<=before,name+' never adds work')
 if name in ('above','below'):ok(before>0 and after==0,name+' all empty marching removed')
 if name=='cloud_crossing':ok(float(b[-1,:,:,3].min())<.99,'crossing fixture includes real cloud opacity')
 cases[name]={'maxRGBAError':error,'oldRaySteps':before,'newRaySteps':after}
# In the enlarged storm the pre-optimization jar no longer gives the expected image.
# Compare the actual prefix against the same storm with both altitude skips removed.
textures['Noise']=storm_noise
ungated=new_source.replace("while(possible && t<end","while(t<end").replace(
    "if(point.y>=heightBounds.x && point.y<=heightBounds.y){","{")
ok("while(possible && t<end" in new_source and "if(point.y>=heightBounds.x && point.y<=heightBounds.y){" in new_source
   and "while(possible &&" not in ungated and "if(point.y>=heightBounds.x" not in ungated,'both altitude skips bypassed in the reference compute')
storm_reference=dispatch(program(ungated,'storm prefix without altitude skips'),3200,14000)
storm_actual=dispatch(programs[1],3200,14000)
storm_error=float(np.max(np.abs(storm_actual-storm_reference)))
ok(storm_error<=.00001 and float(storm_actual[-1,:,:,3].min())<.99,'enlarged storm crossing unchanged by empty-space skips')
cases['enlarged_storm_crossing']={'maxRGBAError':storm_error,'reference':'same storm without altitude skips'}
# Exercise the actual rain extinction function with a fully wet sample. The gate must
# remove the far curtain without altering the enabled function or any near-rain shape.
probe='#version 330 core\nout vec4 result;\n'+read_shader(SH/'depth.glsl')+read_shader(SH/'volume.glsl')+'\nvoid main(){result=vec4(rainExtinction(vec3(0,100,0),vec4(1,1,1,.5),1.0,500.)*1000.0);}'
gate=gl.program(read_shader(SH/'cumulus.vert'),probe,'far rain ownership gate')
gate_values=[]
for enabled in (1,0,1):
 value=gl.draw(gate,1,1,uniforms={'RainEnabled':enabled,'SeaLevel':63.,'ImpulseCount':0})[0,0,0]
 gate_values.append(float(value))
ok(gate_values[0]>0.1,'enabled far curtain has positive extinction')
ok(gate_values[1]==0,'disabled far curtain absent')
ok(gate_values[2]==gate_values[0],'reenabling restores identical curtain')
report={'checks':checks,'failed':0,'cases':cases,'rain_gate':gate_values,'renderer':gl.renderer,'scope':'frozen R3 unchanged weather and same-footprint ungated storm versus production compute, real authored shape/lighting, same steps on surviving rays; work counts are GPU witness, not Minecraft performance'}
(OUT/'weather-empty-gpu.json').write_text(json.dumps(report,indent=2));print(json.dumps(report))
