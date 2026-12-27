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
    uniform vec4 Weather;
    out vec4 result;
    void main() {
        vec3 point = vec3(Origin + gl_FragCoord.x*8.0-1024.0, gl_FragCoord.y*8.0, 0.0);
        vec2 ash;
        float d=cloudMedium(point,Weather,vec2(0),true,ash);
        vec3 beam=cloudRadiance(point.y,0.0,d,.62,90.*d);
        vec3 sky=SkyLight;
        falloutScattering(ash,d,90.*d,beam,sky);
        result=Light==1 ? vec4(beam,d) : vec4(d,ash.y,ash.x,sky.r);
    }
""")
shape = ctx.texture3d((128,128,128),4,(ASSET/'clouds/shape128.rgba8').read_bytes())
shape.use(location=1)
noise = ctx.texture3d((1,1,1),4,bytes(4))
noise.use(location=2)
image = ctx.simple_framebuffer((256,128), components=4, dtype='f4')
sky = dict(Shape=1,Noise=2,SeaLevel=63.,CloudLight=(1,1,1),SkyLight=(.66,.79,.91),Sun=(0,1,0),FalloutHaze=(0.,1.,5.,40.))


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
# A sea-level section must fill in below the former suspended lobe. In dry
# air the broader deck influence alone must not create a dense upper blob.
assert blank[:,:,0].max()==0 and residual[:,:,0].max() < .1*alive.max()
assert alive[:7].max()==0 and 2.2 < alive[8,128]/.088 < 2.8 and alive[13,128]>.13
# Allow only translucent streaks through the gap. Never restore the high lobe.
assert .002 < alive[27,128] < .014 and alive[27:].max() < .016
assert alive[43:].max()==0 and alive[:,:53].max()==0 and alive[:,203:].max()==0
assert np.max(np.diff(alive[9:26,128]))<=0 and np.max(-np.diff(alive[9:26,128]))<.020
assert np.all(np.diff(alive[8,128:])<=0) and alive[8,172]>.003
# r = 600 and 900 still affect the broad deck even beyond the ground radius.
assert .48<active[40,203,1]<.51 and .14<active[40,240,1]<.17
assert np.max(abs(np.diff(active[40,:,1])))<.011
terrain = draw(volume,image,**disc(),Origin=0,BodyPhase=(0,0),TerrainCycle=(1,0),TerrainShift=(3,3,3,3),
               TerrainGrid=[(155,0,0,1)]*128)
assert terrain[23,128,0]>.035 and terrain[40,128,0]<.016
day = draw(volume,image,Light=1,TerrainCycle=(0,0))
night = draw(volume,image,Light=1,CloudLight=(.03,.03,.03),SkyLight=(0,0,0),Sun=(0,-1,0),
             FalloutHaze=(0.,0.,5.,40.))
core = (active[:,:,2]>.95) & (alive>.02)
assert (night[core,:3].min(axis=0)>[.05,.045,.04]).all()
rgb = day[core,:3].mean(axis=0)
assert .35<rgb.mean()<.61 and abs(rgb[0]-rgb[1])<.02 and .02<rgb[1]-rgb[2]<.09
# Exercise the existing cloud profile with strong cover as well as clear air.
deck = draw(volume,image,**sky,**disc(),Light=0,Weather=(.53,.61,0,.47))
clean = draw(volume,image,**disc(count=0))
assert np.max(clean[30:,:,0])>.03 and np.max(abs(deck[30:,:,0]-clean[30:,:,0]))>.01

# Run the real terrain shadow shader with the production layer spacing.
atlas = make(source('ground_shadow.frag'))
ground = ctx.simple_framebuffer((64,64),components=4,dtype='f4')
plain = draw(atlas,ground,**sky,**disc(count=0),ShadowLayout=(64,8),ShadowSamples=16,ShadowExtent=8192)
covered = draw(atlas,ground,**disc())
# An empty sky should now show only a shallow dust column. Compare that
# column to a covered day rather than demanding thunderhead absorption in both.
central = np.s_[31:33,31:33,0]
assert plain[:,:,0].min()==1 and covered[0,0,0]==1
assert .68 < covered[central].min() <= covered[central].max() < .82
noise.write(bytes((130,100,118,0)))
moderate = draw(atlas,ground,**disc())
assert moderate[central].max()<covered[central].min() and moderate[0,0,0]==1
noise.write(bytes((180,100,118,0)))
overcast = draw(atlas,ground,**disc())
outside = draw(atlas,ground,**disc(count=0))
assert overcast[central].max()<.32 and overcast[0,0,0]==outside[0,0,0]
# Drifting 3D noise must break up the skirt in world space, not camera space.
rng = np.random.default_rng(7)
turbulent = ctx.texture3d((32,32,32),4,rng.integers(0,256,(32,32,32,4),dtype=np.uint8).tobytes())
turbulent.use(location=2)
field = draw(volume,image,**sky,**disc(),Weather=(0,0,0,0),Origin=0,BodyPhase=(0,0))
shift = draw(volume,image,**disc(1800),Origin=1800,BodyPhase=(1-1800/8000,0))
assert np.max(abs(field[:20]-shift[:20]))<.001
assert np.max(abs(field[8,:,0]-field[8,::-1,0]))>.005
# Measure the entire view ray and its near field together. Test real scene
# endpoints, 24 jitter seeds, and three noise values spanning the density range.
near = make('#version 330 core\n'+source('depth.glsl')+source('volume.glsl')+"""
    out vec4 result;
    void main() {
        float distance = gl_FragCoord.x+.5;
        vec3 ray = vec3(0.,0.,-1.);
        float moment;
        vec4 cloud = traceCloudPrepared(ray,distance,gl_FragCoord.xy,gl_FragCoord.y,moment);
        result = cloudOverLitSurface(cloud,ray,distance,true);
    }
""")
street = ctx.simple_framebuffer((96,24),components=4,dtype='f4')
params = dict(sky,Camera=(0,68,0),InverseView=tuple(np.eye(4).ravel()),
              FalloutHaze=(1.,1.,5.,40.),GroundShadowReady=0)
noise.use(location=2)
for value in (0,127,255):
    # Keep atmospheric humidity unbiased. The blue component drives fine dust.
    noise.write(bytes((value,96,value,0)))
    result = draw(near,street,**params,**disc())
    alpha = result[:,:,3]
    print('core',value,'opacity at 4/12/15/35/70',np.round(alpha[:,[3,11,14,34,69]].mean(axis=0),4))
    assert alpha[:,:4].max() < .001 and alpha[:,11].max() < .14
    assert .14 <= alpha[:,14].min() <= alpha[:,14].max() <= .20
    assert .42 <= alpha[:,34].min() <= alpha[:,34].max() <= .55
    assert alpha[:,69].min() >= .72
print(f"PASS {ctx.info['GL_RENDERER']} 4 shader links, {len(rows)} pressure samples max error={error:.3g}, "
      f"240 s Wilson, dust day={day[core,:3].mean():.3f}, night={night[core,:3].mean():.3f}, "
      f"dry/overcast transmission={covered[central].mean():.3f}/{overcast[central].mean():.3f}")
