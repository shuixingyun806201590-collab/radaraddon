"""Actual production GLSL transform feedback and pixels; not game or FPS acceptance.

The movement test captures the vertex outputs from the linked production shader.
--baseline checks the rain shaders from git HEAD and skips the new layer assertions.
"""
from pathlib import Path
import argparse
import ctypes as C
import json
import subprocess
import sys
import numpy as np

ROOT = Path(__file__).resolve().parents[4]
sys.path.insert(0, str(ROOT / 'tools/ai/farmesh_cloud_regression'))
from gl_harness import GL, read_shader, perspective, depth_for

PARSER = argparse.ArgumentParser()
PARSER.add_argument('--baseline', action='store_true')
PARSER.add_argument('--output', type=Path, required=True)
ARGS = PARSER.parse_args()
ARGS.output.mkdir(parents=True, exist_ok=True)
SH = ROOT / 'src/main/resources/assets/radaraddon/shaders/cloud'
vertex = read_shader(SH / 'precipitation.vert')
fragment = read_shader(SH / 'precipitation.frag')
if ARGS.baseline:
    vertex = subprocess.check_output(['git', 'show', 'HEAD:src/main/resources/assets/radaraddon/shaders/cloud/precipitation.vert'], cwd=ROOT, text=True)
    old = subprocess.check_output(['git', 'show', 'HEAD:src/main/resources/assets/radaraddon/shaders/cloud/precipitation.frag'], cwd=ROOT, text=True)
    for include in ('depth.glsl', 'shared/cloud_prefix.glsl', 'rain_veil.glsl'):
        if '#include "' + include + '"' in old:
            source = SH / include if include != 'shared/cloud_prefix.glsl' else SH.parent / 'include/cloud_prefix.glsl'
            text = subprocess.check_output(['git', 'show', 'HEAD:' + source.relative_to(ROOT).as_posix()],
                                           cwd=ROOT, text=True, encoding='utf-8')
            old = old.replace('#include "' + include + '"', text)
    fragment = old

gl = GL()
for name, result, arguments in [
    ('glDrawArraysInstanced', None, [C.c_uint, C.c_int, C.c_int, C.c_int]),
    ('glGenBuffers', None, [C.c_int, C.POINTER(C.c_uint)]),
    ('glBindBuffer', None, [C.c_uint, C.c_uint]),
    ('glBufferData', None, [C.c_uint, C.c_ssize_t, C.c_void_p, C.c_uint]),
    ('glGetBufferSubData', None, [C.c_uint, C.c_ssize_t, C.c_ssize_t, C.c_void_p]),
    ('glBindBufferBase', None, [C.c_uint, C.c_uint, C.c_uint]),
    ('glTexBuffer', None, [C.c_uint, C.c_uint, C.c_uint]),
    ('glTransformFeedbackVaryings', None, [C.c_uint, C.c_int, C.POINTER(C.c_char_p), C.c_uint]),
    ('glBeginTransformFeedback', None, [C.c_uint]),
    ('glEndTransformFeedback', None, []),
    ('glEnable', None, [C.c_uint]),
    ('glBlendFunc', None, [C.c_uint, C.c_uint]),
]:
    setattr(gl, name, C.CFUNCTYPE(result, *arguments)(gl.egl.eglGetProcAddress(name.encode())))

def program_feedback():
    vs = gl.shader(vertex, 0x8B31, 'actual rain vertex')
    fs = gl.shader(fragment, 0x8B30, 'actual rain fragment')
    p = gl.glCreateProgram()
    gl.glAttachShader(p, vs)
    gl.glAttachShader(p, fs)
    names = (C.c_char_p * 3)(b'relativePoint', b'strength', b'tex')
    gl.glTransformFeedbackVaryings(p, 3, names, 0x8C8C)
    gl.glLinkProgram(p)
    status = C.c_int()
    gl.glGetProgramiv(p, 0x8B82, C.byref(status))
    if not status.value:
        log = C.create_string_buffer(65536)
        gl.glGetProgramInfoLog(p, len(log), None, log)
        raise AssertionError(log.value.decode())
    return p

program = program_feedback()

def buffer_surface(data):
    data = np.ascontiguousarray(data, dtype=np.float32)
    buffer, texture = C.c_uint(), C.c_uint()
    gl.glGenBuffers(1, C.byref(buffer))
    gl.glBindBuffer(0x8892, buffer.value)
    gl.glBufferData(0x8892, data.nbytes, data.ctypes.data, 0x88E0)
    gl.glGenTextures(1, C.byref(texture))
    gl.glBindTexture(0x8C2A, texture.value)
    gl.glTexBuffer(0x8C2A, 0x8814, buffer.value)
    return (0x8C2A, texture.value)

projection = perspective(.05, 30000, 2)
surface = np.zeros((1024, 4), np.float32)
surface[:512, 1] = 1
surface[:512, 2] = 300
surface[:512, 3] = .6
texture = buffer_surface(surface)

def uniforms(tick=0, partial=0, camera=(0, 100, 0)):
    x, y, z = camera
    ox, oz = int(np.floor(x / 4)) - 8, int(np.floor(z / 4)) - 8
    fx, fz = int(np.floor(x / 12)) - 8, int(np.floor(z / 12)) - 8
    return {'RainBands': (8, 0), 'FarOrigin': (fx, fz), 'FarRelative': [fx * 12 - x, fz * 12 - z], 'GridOrigin': (ox, oz), 'GridRelative': [ox * 4 - x, oz * 4 - z],
            'CameraHeight': float(y), 'FallPhase': [((tick % 128) * 3 / 128 + partial * 3 / 128) % 1,
                                                    ((tick % 1600) * 3 / 1600 + partial * 3 / 1600) % 1],
            'FallCycle': (tick // 128 * 3 + int(np.floor(((tick % 128) * 3 + partial * 3) / 128)),
                          tick // 1600 * 3 + int(np.floor(((tick % 1600) * 3 + partial * 3) / 1600))),
            'ViewProjection': projection, 'InverseView': np.eye(4), 'InverseProjection': np.linalg.inv(projection),
            'Viewport': [512., 256.], 'Daylight': .85, 'HasFar': 0, 'HasDh': 0,
            'CloudPrefixReady': 0, 'FarDepth': 0, 'DhDepth': 0, 'CloudPrefix': 0,
            'CloudSceneDepth': 0, 'ImpactTime': float(tick % 4096) + partial}

def capture(u, instances=2048, material=texture):
    result = np.empty((instances, 6, 6), dtype=np.float32)
    output = C.c_uint()
    gl.glGenBuffers(1, C.byref(output))
    gl.glBindBuffer(0x8C8E, output.value)
    gl.glBufferData(0x8C8E, result.nbytes, None, 0x88E1)
    gl.glBindBufferBase(0x8C8E, 0, output.value)
    gl.glUseProgram(program)
    gl.glActiveTexture(0x84C2)
    gl.glBindTexture(material[0], material[1])
    gl.uniform(program, 'Surface', 2)
    for name, value in u.items():
        gl.uniform(program, name, value)
    gl.glEnable(0x8C89)
    gl.glBeginTransformFeedback(0x0004)
    gl.glDrawArraysInstanced(0x0004, 0, 6, instances)
    gl.glEndTransformFeedback()
    gl.glDisable(0x8C89)
    gl.glGetBufferSubData(0x8C8E, 0, result.nbytes, result.ctypes.data)
    error = gl.glGetError()
    if error:
        raise AssertionError(f'transform feedback GL error {error:x}')
    return result

checks = 0
def ok(value, reason):
    global checks
    checks += 1
    if not value:
        raise AssertionError(reason)

def fog_ownership():
    # Real depth selection and final premultiplied composite, without a game window.
    src = ('#version 330 core\nin vec2 uv;out vec4 result;uniform mat4 InverseView;'
           'uniform vec3 Sun,Camera;\n' + read_shader(SH/'depth.glsl') +
           '\n' + read_shader(SH/'ground_shadow.glsl') +
           '\nvoid main(){vec3 ray=cloudEyeRay(uv);bool nativeNearest;'
           'float d=cloudSceneDistance(uv,ray,nativeNearest);'
           'result=cloudOverLitSurface(vec4(0),ray,d,nativeNearest);}')
    probe = gl.program(read_shader(SH/'cumulus.vert'),src,'rain veil')
    planes = (.05,1024.)
    params = dict(InverseProjection=np.linalg.inv(perspective(*planes)),InverseView=np.eye(4),
                  HasDh=1,HasFar=1,DhPlanes=planes,FarPlanes=planes,
                  RainGrade=(14.,32.,.28,.44),RainFog=(.2,.3,.4,1.))
    for world,far,dh,alpha in [(23,80,90,0),(80,23,90,.5),(80,90,23,.5),
                               (6,9,10,0),(80,6,90,0),(None,None,None,1)]:
        textures = {key: np.full((1,1,1),1. if d is None else depth_for(d,*planes),np.float32)
                    for key,d in zip(('SceneDepth','FarDepth','DhDepth'),(world,far,dh))}
        rgba = gl.draw(probe,1,1,textures=textures,uniforms=params)[0,0]
        ok(np.allclose(rgba,np.array([.2,.3,.4,1])*alpha,atol=1e-4),'near terrain and LOD fog ownership')

if not ARGS.baseline:
    fog_ownership()

a = capture(uniforms())
b = capture(uniforms(partial=.5))
ca, cb = a[:, :, :3].mean(axis=1), b[:, :, :3].mean(axis=1)
movement = cb - ca
long_axis = a[:, 2, :3] - a[:, 1, :3]
live = (a[:, 0, 3] > .1) & (b[:, 0, 3] > .1) & (movement[:, 1] < -.1)
alignment = np.abs(np.sum(movement[live] * long_axis[live], axis=1)) / (np.linalg.norm(movement[live], axis=1) * np.linalg.norm(long_axis[live], axis=1))
report = {'baseline': ARGS.baseline, 'renderer': gl.renderer, 'actual_glsl': True,
          'visible_trajectories': int(live.sum()), 'minimum_velocity_axis_alignment': float(alignment.min()),
          'scope': 'Actual GLSL feedback/pixels; not Minecraft, BSL or FPS acceptance'}
(ARGS.output / 'trajectory.json').write_text(json.dumps(report, indent=2) + '\n')
ok(live.sum() > 100, 'actual visible rain trajectories available')
ok(np.all(alignment > .9995), 'rain long axis must match its actual position delta')
ok(np.allclose(movement[live, 1], -1.125, atol=.0002), 'actual rain descent is 45 blocks/s')
ok(np.allclose(movement[live][:, [0, 2]], 0, atol=.00002), 'same surviving rain particle has no fake horizontal movement')
# A fully faded column takes a GPU early-out without materialising its trajectory.
active = np.flatnonzero(np.any(a[:,0,3].reshape(256,8) > 0, axis=1))
ok(len(active) > 125, 'adequate inner coverage')
for column in active:
    points = ca[column * 8:column * 8 + 8][:, [0, 2]]
    ok(len(np.unique(points, axis=0)) >= 7, 'layers have independent landing positions')
c = capture(uniforms(tick=128))[:, :, :3].mean(axis=1)
ok(np.count_nonzero(np.linalg.norm(c[:, [0, 2]] - ca[:, [0, 2]], axis=1) > .01) > 7*len(active), 'new drop cycles change landings')

# A phase wrap keeps each surviving physical drop; it must not re-roll the whole rain field.
u0, u1 = uniforms(42, 2 / 3 - .00001), uniforms(42, 2 / 3 + .00001)
p0 = capture(u0)[:, :, :3].mean(axis=1)
p1 = capture(u1)[:, :, :3].mean(axis=1)
ok(float(np.max(np.abs((p1 - p0).reshape(256,8,3)[active]))) < .001, 'cycle carry preserves existing particles')

shifted_camera = (5., 102., -5.)
d = capture(uniforms(camera=shifted_camera))[:, :, :3].mean(axis=1)
for wx, wz in [(0, 0), (-1, -1), (1, -2)]:
    old = ((wz + 8) * 16 + wx + 8) * 8
    ox, oz = uniforms(camera=shifted_camera)['GridOrigin']
    new = ((wz - oz) * 16 + wx - ox) * 8
    old_world = ca[old:old + 8] + np.array([0, 100, 0])
    new_world = d[new:new + 8] + np.array(shifted_camera)
    inside = np.abs(old_world[:, 1] - 101) < 14
    ok(np.allclose(old_world[inside], new_world[inside], atol=.0001), 'camera translation does not drag the world rain field')

# Oracle coordinates come from the real production PrecipitationLayout in the retained Java suite.
# All moving layers must stay inside that sampled block, including +/-30M world coordinates.
oracle = ROOT / 'build/weather-tests/precipitation-layout-oracle.csv'
if not oracle.is_file():
    raise AssertionError('Run tools/ai/test_regional_precipitation.py first to create the production Java anchor oracle')
rows = np.loadtxt(oracle, delimiter=',', skiprows=1)
for origin in np.unique(rows[:, :2], axis=0):
    expected = rows[np.all(rows[:, :2] == origin, axis=1)]
    camera = (origin[0] * 4 + 32, 100, origin[1] * 4 + 32)
    actual = capture(uniforms(camera=camera))[:, :, :3].mean(axis=1).reshape(256, 8, 3)
    visible = np.flatnonzero(np.any(capture(uniforms(camera=camera))[:,0,3].reshape(256,8)>0,axis=1))
    ok(len(visible)>125,'world-border coverage')
    for column in visible:
        ok(np.all(np.floor(actual[column][:, [0, 2]]) == np.floor(expected[column, 3:5])),
           'every layer remains in the CPU-sampled block at positive/negative world-border origin')

# Place the eye directly below the same live drop. Horizontal distance alone would hide it even overhead.
index = (8*16+8)*8
index += int(np.argmin(np.abs(ca[index:index+8,1])))
x,y,z = ca[index]
for distance, expected in ((1.,0.),(2.,.5),(3.,1.)):
    strength = capture(uniforms(camera=(x,100+y-distance,z)))[index,0,3]
    ok(abs(strength-expected)<.001, 'near-camera rain fades with actual 3D distance')

# Inspect all four corners under full wind, including the outer 12-block cells.
wind = uniforms()
wind.update(RainBands=(16,4),RainSlant=[.16,.03])
storm = capture(wind, 5120)
for start,end in ((0,4096),(4096,5120)):
    drops = storm[start:end]
    flying = drops[drops[:,0,3]>.002,:,:3]
    ok(len(flying)>100, 'actual rain in both reaches')
    corners = np.floor(flying[:,:,[0,2]])
    ok(np.all(corners == corners[:,:1,:]), 'all near and far drops remain inside surveyed block')
    axis = flying[:,2]-flying[:,1]
    ok(np.linalg.norm(axis,axis=1).max()<1.521,'no near or far storm sheets')
    tilt = np.linalg.norm(axis[:,[0,2]],axis=1)/np.maximum(.0001,np.abs(axis[:,1]))
    ok(.32 < tilt.max() < .341,'storm wind tilt')
# Impacts, including cold water spray, share the rain draw.
if not ARGS.baseline:
    # Look vertically up. Only previously culled far-ring slots may
    # contribute the windward cap. Verify the whole 12 m cell separation.
    up = np.array([[1,0,0,0],[0,0,1,0],[0,-1,0,0],[0,0,0,1]], dtype=float)
    looking_up = dict(wind, ViewProjection=projection@up, InverseView=up.T)
    outer = capture(looking_up, 5120)[4096:]
    columns = np.arange(1024)//4
    gap = np.maximum(0, np.abs(np.stack((columns%16,columns//16),axis=1)-8)-1)
    safe = np.linalg.norm(gap,axis=1)*12>80
    cap = safe & (outer[:,0,3]>.01)
    ok(np.count_nonzero(cap)>90 and not (storm[4096:][safe,0,3]>.002).any(), 'cap reuses only idle slots')
    centre = outer[cap,:,:3].mean(axis=1)
    ok(np.count_nonzero(np.linalg.norm(centre[:,[0,2]],axis=1)<centre[:,1]*.33)>8, 'droplets fill the zenith')
    for roof, rain in [(150,1), (0,0), (0,-1)]:
        sheltered = surface.copy()
        sheltered[:256,0], sheltered[:256,1] = roof, rain
        blocked = capture(looking_up, 5120, buffer_surface(sheltered))[4096:]
        ok(not (blocked[safe,0,3]>.002).any(), 'no upper volume under roofs, in dry columns or in snow')
theta = np.deg2rad(30)
view = np.array([[1, 0, 0, 0], [0, np.cos(theta), -np.sin(theta), 0], [0, np.sin(theta), np.cos(theta), 0], [0, 0, 0, 1]])
u = uniforms(104, camera=(0, 65, 0))
u['ViewProjection'], u['InverseView'] = projection @ view, np.linalg.inv(view)
gl.glDrawArrays = lambda mode, first, count: gl.glDrawArraysInstanced(mode, first, 6, 2560)
images = {}
for kind, age in [('water', 4), ('water_later', 8), ('ground', 2), ('drizzle_water',4), ('drizzle_ground',2), ('expired', 16), ('missing', 0), ('occluded', 4)]:
    data = np.zeros((1024, 4), np.float32)
    if kind != 'missing':
        data[512] = (32, 63.90, 30, 2 if kind.endswith('ground') else 1)
        data[513] = (100, .02 if kind.startswith('drizzle') else 1, .23, 8 if kind.endswith('ground') else 16)
    u['ImpactTime'] = float(100 + age)
    depth = float(depth_for(1, .05, 30000)) if kind == 'occluded' else 1.
    images[kind] = gl.draw(program, 512, 256, textures={'SceneDepth': np.full((256, 512, 1), depth, np.float32),
                            'Surface': buffer_surface(data)}, uniforms=u)
    ok(np.isfinite(images[kind]).all(), kind + ' finite')
pixels = {k: int(np.count_nonzero(v[:, :, 3] > .002)) for k, v in images.items()}
ok(pixels['water'] > 5, 'water impact visibly renders a ring')
ok(pixels['ground'] > 5, 'ground impact visibly renders droplets')
for name in ('drizzle_water','drizzle_ground'):
    ok(pixels[name]>5 and images[name][:,:,3].max()>.04,'visible light rain impact on '+name)
ok(pixels['water_later'] > pixels['water'], 'water ring expands')
ok(not np.array_equal(images['water'], images['ground']), 'ground and water feedback differ')
ok(pixels['expired'] == pixels['missing'] == pixels['occluded'] == 0, 'expired, absent and hidden impacts do not render')
# Read back physical edges and premultiplied rain over a light-grey sky and a dim night.
visibility = {}
for amount, layers, daylight in [(.02,8,1.), (1.,16,.18)]:
    data=surface.copy()
    data[:512,1]=amount
    material=buffer_surface(data)
    u=uniforms(7,camera=(0,65,0))
    u.update(RainBands=(layers,4),RainSlant=[.16,.03],Viewport=[1024.,512.],Daylight=daylight,RainFallout=0.)
    count=256*(layers+4)
    near=capture(u,count,material)[:256*layers].reshape(256,layers,6,6)
    live=near[near[:,:,0,3]>.002]
    lengths=np.linalg.norm(live[:,2,:3]-live[:,1,:3],axis=-1)
    widths=np.linalg.norm(live[:,1,:3]-live[:,0,:3],axis=-1)
    ok(len(live)>1000 and lengths.min()>.53 and lengths.max()<1.521,'short dense rain')
    ok(widths.max()<.04,'no oversized near white rods')
    textures={'SceneDepth':np.ones((512,1024,1),np.float32),'Surface':material}
    for degrees in (0,-75):
        th=np.deg2rad(degrees)
        view=np.array([[1,0,0,0],[0,np.cos(th),-np.sin(th),0],[0,np.sin(th),np.cos(th),0],[0,0,0,1]])
        u.update(ViewProjection=projection@view,InverseView=np.linalg.inv(view))
        # Keep the raw peak bound for individual drops, independently of
        # overlap. Then evaluate combined contrast with production RGB blend
        # factors and an accumulated alpha channel for the light-grey sky.
        gl.glDrawArrays=lambda mode,first,n:gl.glDrawArraysInstanced(mode,first,6,256*layers)
        drops=gl.draw(program,1024,512,textures=textures,uniforms=u)
        peak=float(drops[:,:,3].max())
        gl.glDrawArrays=lambda mode,first,n:gl.glDrawArraysInstanced(mode,first,6,count)
        gl.glEnable(0x0BE2)
        gl.glBlendFunc(1,0x0303)
        image=gl.draw(program,1024,512,textures=textures,uniforms=u)
        ash=gl.draw(program,1024,512,textures=textures,uniforms=dict(u,RainFallout=1.))
        gl.glDisable(0x0BE2)
        ok(np.array_equal(ash[:,:,3],image[:,:,3]) and ash[:,:,2].sum()<image[:,:,2].sum(),
           'fallout warms rain without altering geometry or coverage')
        rgba=image[image[:,:,3]>.002]
        luma=rgba[:,:3]@np.array([.2126,.7152,.0722])
        if amount<1:
            contrast=int(np.count_nonzero(np.abs(luma-.94*rgba[:,3])>.03))
            # TK-017 at 540p showed broken, almost invisible dashes without pixel coverage.
            ok(.34<peak<.42 and contrast>(1800 if degrees==0 else 600),'drizzle readable against bright overcast')
            visibility[f'drizzle_{degrees}_contrast_gt_3pct']=contrast
        else:
            ok(.27<peak<.38 and luma.max()<.06,'no glowing storm rods at night')
            visibility[f'storm_{degrees}_peak_luma']=float(luma.max())
if not ARGS.baseline:
    from rain_layers import check_impacts, check_veil
    report['impacts'] = check_impacts(gl, program, uniforms, buffer_surface, ok)
    report['veil'] = check_veil(gl, program, uniforms, buffer_surface, ok)
report.update(checks=checks, pixels=pixels, visibility=visibility, max_instances_per_draw=5632, stream_bytes=16384, result='PASS')
(ARGS.output / 'gpu-results.json').write_text(json.dumps(report, indent=2) + '\n')
print(json.dumps(report))
