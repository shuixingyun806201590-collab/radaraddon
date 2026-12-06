'''Read back actual production weather GLSL against Java-generated samples.'''
from pathlib import Path
import ctypes as C,json,os
import numpy as np
from gl_harness import GL,read_shader
ROOT=Path(__file__).resolve().parents[3]
SHADERS=ROOT/'src/main/resources/assets/radaraddon/shaders/cloud'
OUT=ROOT/'build/weather-tests'
gl=GL();vertex=(SHADERS/'cumulus.vert').read_text()
for name in ['cumulus.frag','resolve.frag','composite.frag']:gl.program(vertex,read_shader(SHADERS/name),name)
fragment=read_shader(SHADERS/'cumulus.frag').rsplit('void main()',1)[0]+'''
uniform vec2 TestOffset;
void main() {
    vec2 stormExtras;
    vec4 weather = weatherAt(vec3(TestOffset.x, 0.0, TestOffset.y), stormExtras);
    cloud = gl_FragCoord.x < 1.0 ? weather : vec4(stormExtras, 0.0, 0.0);
}
'''
program=gl.program(vertex,fragment,'weather field')
texture=C.c_uint();gl.glGenTextures(1,C.byref(texture));gl.glBindTexture(0x806F,texture.value)
legacy=bool(os.environ.get('WEATHER_LEGACY'))
noise=np.frombuffer((OUT/('weather-noise.rgba8' if legacy else 'weather-noise.f32')).read_bytes(),dtype=np.uint8 if legacy else np.float32)
gl.glTexImage3D(0x806F,0,0x8058 if legacy else 0x881A,32,32,32,0,0x1908,0x1401 if legacy else 0x1406,noise.ctypes.data)
for p in (0x2801,0x2800):gl.glTexParameteri(0x806F,p,0x2601)
for p in (0x2802,0x2803,0x8072):gl.glTexParameteri(0x806F,p,0x2901)
rows=np.genfromtxt(OUT/'weather-oracle.csv',delimiter=',',skip_header=1);errors=[]; worst=None
for row in rows:
    x,z,storm_x,storm_z,offset_x,offset_z,evolve,r,g,b,storm,variation,rain=row
    uniforms={'WeatherPhase':[x,z],'StormWeatherPhase':[storm_x,storm_z],
              'TestOffset':[offset_x,offset_z],'WeatherEvolution':evolve}
    actual=gl.draw(program,2,1,textures={'Noise':(0x806F,texture.value)},uniforms=uniforms)[0]
    error=np.max(np.abs(actual-np.array([[r,g,storm,b],[variation,rain,0,0]])))
    if not errors or error>max(errors): worst={"row":row.tolist(),"actual":actual.tolist()}
    errors.append(error)
report={'cases':len(rows),'worst':worst,'format':'RGBA8' if legacy else 'RGBA16F','maximum_error':float(max(errors)),'tolerance':0.00005,'compiled_cloud_programs':3,'renderer':gl.glGetString(0x1F01).decode(),'scope':'GL_RGBA16F interpolation and production GLSL field vs Java; not Minecraft visual/performance acceptance'}
(OUT/'gpu-field.json').write_text(json.dumps(report,indent=2));print(json.dumps(report));assert max(errors)<0.00005
