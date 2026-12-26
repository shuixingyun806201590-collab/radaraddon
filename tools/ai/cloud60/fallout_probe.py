"""After test_weather_disturbance.py. Needs numpy, moderngl and GL 4.3. Not a game screenshot."""
from pathlib import Path
import re
import moderngl
import numpy as np

ROOT = Path(__file__).resolve().parents[3]
ASSET = ROOT/'src/main/resources/assets/radaraddon'
SHADERS = ASSET/'shaders/cloud'
ctx = moderngl.create_standalone_context(require=430)


def source(file):
    return re.sub(r'^\s*#include "([^"]+)"\s*$', lambda m: source(m[1])+'\n',
                  (SHADERS/file).read_text(encoding='utf8'), flags=re.M)


def make(fragment):
    shader = ctx.program(vertex_shader=source('cumulus.vert'), fragment_shader=fragment)
    return shader, ctx.vertex_array(shader, [])


def draw(probe, frame, **uniforms):
    program, array = probe
    for name, value in uniforms.items():
        if name in program:
            program[name].value = value
    frame.use()
    array.render(vertices=3)
    data = np.frombuffer(frame.read(components=4, dtype='f4'), dtype='f4').reshape(*frame.size[::-1],4)
    assert np.isfinite(data).all() and ctx.error == 'GL_NO_ERROR'
    return data


for stage in ('cumulus.frag','composite.frag','ground_shadow.frag','prefix.comp'):
    program = ctx.compute_shader(source(stage)) if stage.endswith('comp') else make(source(stage))[0]
    assert program['FalloutCells'].array_length == 32 and 'ImpulseCount' in program, stage
    program.release()

# Same source pressure field as Java. Test the additional column separately.
pressure = make('#version 330 core\n' + source('disturbance.glsl') + """
    uniform vec3 Point;
    out vec4 result;
    void main() {
        vec2 column;
        vec2 original = impulseAt(Point,column);
        result=vec4(original,column);
    }
""")
one = ctx.simple_framebuffer((1,1), components=4, dtype='f4')
pressure[0]['ImpulseRadiusStrength'].value = [(1800,1.)]*8


def impulse(age, x, y, z=0, count=1):
    centers = [(i*40,63,-25*i,age) for i in range(8)]
    return draw(pressure,one,Point=(x,y,z),ImpulseCenterAge=centers,ImpulseCount=count)[0,0]


rows = np.loadtxt(ROOT/'build/weather-tests/disturbance-oracle.csv', delimiter=',', skiprows=1)
error = max(np.abs(impulse(age,x,y,z,int(count))[:2]-[density,flash]).max()
            for age,x,y,z,count,density,flash in rows)
assert error < 2e-5, error
assert impulse(5,0,180)[2] > .96 and impulse(5,0,850)[2] == 0  # rises
assert impulse(8,250,220)[2] < .1 and impulse(29,250,220)[2] > .9  # expands
assert impulse(33,436,220)[3] > .02 and impulse(33,0,220)[3] == 0  # lip
assert impulse(121,0,220)[0] == 1 and impulse(121,0,220)[2] > .80  # no pressure extension
assert 0 < impulse(230,0,220)[2] < impulse(180,0,220)[2] < impulse(120,0,220)[2]
assert np.array_equal(impulse(240,0,220), [1,0,0,0])

# Cross section in still, dry air. Take two views of the same physical XZ.
volume = make('#version 330 core\n'+source('depth.glsl')+source('volume.glsl')+"""
    uniform float Origin;
    uniform int Light;
    out vec4 result;
    void main() {
        vec3 point = vec3(Origin + gl_FragCoord.x*8.0-1024.0, gl_FragCoord.y*8.0, 0.0);
        float d=cloudMedium(point,vec4(0),vec2(0),true);
        vec3 beam=cloudRadiance(point.y,0.0,d,.62,90.*d);
        vec3 sky=SkyLight;
        falloutScattering(point,d,90.*d,beam,sky);
        result=Light==1 ? vec4(beam,d) : vec4(d,falloutWeight(point),sky.r,1.0);
    }
""")
shape = ctx.texture3d((128,128,128),4,(ASSET/'clouds/shape128.rgba8').read_bytes())
shape.use(location=1)
noise = ctx.texture3d((1,1,1),4,bytes(4))
noise.use(location=2)
image = ctx.simple_framebuffer((256,128), components=4, dtype='f4')
sky = dict(Shape=1,Noise=2,SeaLevel=63.,CloudLight=(1,1,1),SkyLight=(.66,.79,.91),Sun=(0,1,0))


def disc(offset=0, count=1, decay=1):
    return dict(FalloutCells=[(offset,0,600,decay)]*32,FalloutCount=count,
                FalloutBounds=(offset-600,-600,offset+600,600))


blank = draw(volume,image,**sky,**disc(count=0))
active = draw(volume,image,**disc())
overlap = draw(volume,image,**disc(count=32))
residual = draw(volume,image,**disc(decay=.1))
distant = draw(volume,image,**disc(1800),Origin=1800,BodyPhase=(1-1800/8000,0),DetailPhase=(0,0))
alive = active[:,:,0]
assert np.array_equal(overlap,active)
assert np.max(np.abs(distant-active))<.001
assert blank[:,:,0].max()==0 and np.max(residual[:,:,0])<.1*np.max(alive)
assert alive[40,128]>.04 and alive[13].max()==0 and alive[100:].max()==0
assert alive[:,:53].max()==0 and alive[:,203:].max()==0
assert np.sum(alive[:,128]>.002)>45 and alive[:,128].std()>.05
day = draw(volume,image,Light=1)
night = draw(volume,image,Light=1,CloudLight=(.03,.03,.03),SkyLight=(0,0,0),Sun=(0,-1,0))
core = active[:,:,1]>.6
assert day[core,:3].std()>.02 and day[core,:3].mean()<.33
assert (night[core,:3].min(axis=0)>[.05,.045,.04]).all()
edge = core & (alive<.08)
assert (day[edge,0]-day[edge,2]).mean()>.03

# Run the real terrain shadow shader with the production layer spacing.
atlas = make(source('ground_shadow.frag'))
ground = ctx.simple_framebuffer((64,64),components=4,dtype='f4')
plain = draw(atlas,ground,**sky,**disc(count=0),ShadowLayout=(64,8),ShadowSamples=16,ShadowExtent=8192)
covered = draw(atlas,ground,**disc())
assert plain[:,:,0].min()==1 and covered[0,0,0]==1 and covered[31:33,31:33,0].max()<.32
print(f"PASS {ctx.info['GL_RENDERER']} 4 shader links, {len(rows)} pressure samples max error={error:.3g}, "
      f"240 s Wilson, cloud core day={day[core,:3].mean():.3f}, night={night[core,:3].mean():.3f}, "
      f"ground transmission={covered[31:33,31:33,0].mean():.3f}")
