#!/usr/bin/env python3
"""Measure softer rain using actual production GLSL and production premultiplied blending.

Synthetic loaded-column and scene-depth fixtures isolate visibility from world generation.
This is a visual regression measurement, not Minecraft, BSL or hardware FPS acceptance.
The frozen shader blobs are from integrate-20261014@d9bae296 (WX-RAIN-2).
The renderer fixture is reused from weather_rain2/rain/visibility_gpu.py; its old
assertions remain untouched and are run separately. This suite implements the
user's subsequent request for softer strokes without losing the wider rain field.
"""
from pathlib import Path
import argparse
import ctypes as C
import hashlib
import json
import subprocess
import sys

import numpy as np

ROOT = Path(__file__).resolve().parents[4]
sys.path.insert(0, str(ROOT / 'tools/ai/farmesh_cloud_regression'))
from gl_harness import GL, read_shader, perspective, depth_for

BASE_VERTEX = '736507da3f29fc708100260f12857754b881f587'
BASE_FRAGMENT = '3535d0a82c0f4f136281ebc233cbd5897cbc99e8'
SH = ROOT / 'src/main/resources/assets/radaraddon/shaders/cloud'
WIDTH, HEIGHT = 640, 360


def blob(sha):
    return subprocess.check_output(['git', 'cat-file', 'blob', sha], cwd=ROOT, text=True)


def expand_fragment(source):
    for include, path in [('depth.glsl', SH / 'depth.glsl'),
                          ('shared/cloud_prefix.glsl', SH.parent / 'include/cloud_prefix.glsl')]:
        source = source.replace('#include "' + include + '"', read_shader(path))
    return source


def identity(path):
    data = path.read_bytes()
    return {'path': str(path.relative_to(ROOT)), 'sha256': hashlib.sha256(data).hexdigest(),
            'git_blob': hashlib.sha1(b'blob ' + str(len(data)).encode() + b'\0' + data).hexdigest()}


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--candidate', choices=('current', 'baseline'), default='current')
    parser.add_argument('--output', type=Path, required=True)
    args = parser.parse_args()
    args.output.mkdir(parents=True, exist_ok=True)
    gl = GL()
    for name, result, arguments in [
        ('glDrawArraysInstanced', None, [C.c_uint, C.c_int, C.c_int, C.c_int]),
        ('glGenBuffers', None, [C.c_int, C.POINTER(C.c_uint)]),
        ('glBindBuffer', None, [C.c_uint, C.c_uint]),
        ('glBufferData', None, [C.c_uint, C.c_ssize_t, C.c_void_p, C.c_uint]),
        ('glGetBufferSubData', None, [C.c_uint, C.c_ssize_t, C.c_ssize_t, C.c_void_p]),
        ('glBindBufferBase', None, [C.c_uint, C.c_uint, C.c_uint]),
        ('glTransformFeedbackVaryings', None, [C.c_uint, C.c_int, C.POINTER(C.c_char_p), C.c_uint]),
        ('glBeginTransformFeedback', None, [C.c_uint]),
        ('glEndTransformFeedback', None, []),
        ('glTexBuffer', None, [C.c_uint, C.c_uint, C.c_uint]),
        ('glEnable', None, [C.c_uint]),
        ('glBlendFuncSeparate', None, [C.c_uint, C.c_uint, C.c_uint, C.c_uint]),
    ]:
        setattr(gl, name, C.CFUNCTYPE(result, *arguments)(gl.egl.eglGetProcAddress(name.encode())))
    base_vertex, base_fragment = blob(BASE_VERTEX), expand_fragment(blob(BASE_FRAGMENT))
    current_vertex, current_fragment = read_shader(SH / 'precipitation.vert'), read_shader(SH / 'precipitation.frag')
    def feedback_program(vertex, fragment, label):
        vs, fs = gl.shader(vertex, 0x8B31, label + ' vertex'), gl.shader(fragment, 0x8B30, label + ' fragment')
        program = gl.glCreateProgram()
        gl.glAttachShader(program, vs)
        gl.glAttachShader(program, fs)
        varyings = (C.c_char_p * 2)(b'relativePoint', b'strength')
        gl.glTransformFeedbackVaryings(program, 2, varyings, 0x8C8C)
        gl.glLinkProgram(program)
        status = C.c_int()
        gl.glGetProgramiv(program, 0x8B82, C.byref(status))
        if not status.value:
            log = C.create_string_buffer(65536)
            gl.glGetProgramInfoLog(program, len(log), None, log)
            raise AssertionError(log.value.decode())
        gl.glDeleteShader(vs)
        gl.glDeleteShader(fs)
        return program

    original = feedback_program(base_vertex, base_fragment, 'frozen production rain')
    candidate = feedback_program(base_vertex if args.candidate == 'baseline' else current_vertex,
                                base_fragment if args.candidate == 'baseline' else current_fragment,
                                'candidate production rain')

    # Persistent FBO, source depth and TBO: repeated cases do not leak a framebuffer per frame.
    target = gl.texture(np.zeros((HEIGHT, WIDTH, 4), np.float32))
    fbo = C.c_uint()
    gl.glGenFramebuffers(1, C.byref(fbo))
    gl.glBindFramebuffer(0x8D40, fbo.value)
    gl.glFramebufferTexture2D(0x8D40, 0x8CE0, 0x0DE1, target, 0)
    gl.glDrawBuffers(1, (C.c_uint * 1)(0x8CE0))
    if gl.glCheckFramebufferStatus(0x8D40) != 0x8CD5:
        raise AssertionError('incomplete persistent framebuffer')
    clear_depth = gl.texture(np.ones((HEIGHT, WIDTH, 1), np.float32))
    near_depth = gl.texture(np.full((HEIGHT, WIDTH, 1), depth_for(3, .05, 30000), np.float32))
    buffer, texture = C.c_uint(), C.c_uint()
    gl.glGenBuffers(1, C.byref(buffer))
    gl.glGenTextures(1, C.byref(texture))
    feedback_buffer = C.c_uint()
    gl.glGenBuffers(1, C.byref(feedback_buffer))
    projection = perspective(.05, 30000, WIDTH / HEIGHT, 70)
    gl.glViewport(0, 0, WIDTH, HEIGHT)
    gl.glEnable(0x0BE2)
    # Same RGB/alpha factors as RegionalPrecipitationRenderer.draw.
    gl.glBlendFuncSeparate(1, 0x0303, 0, 1)

    def draw(program, amount, tick=0, daylight=.85, background=(.16, .21, .11),
             camera=(0., 100., 0.), pitch=0, yaw=0, roof=0, top=300, terrain=False,
             impact=0, age=4, storm=0, feedback=False):
        x, y, z = camera
        ox, oz = int(np.floor(x / 4)) - 8, int(np.floor(z / 4)) - 8
        data = np.zeros((512, 4), np.float32)
        data[:256] = (roof, amount, top, storm)
        if impact:
            data[256] = (32, y - 1.10, 30, impact)
            data[257] = (100, 1, .23, 8 if impact == 2 else 16)
        theta, phi = np.deg2rad(pitch), np.deg2rad(yaw)
        rx = np.array([[1, 0, 0, 0], [0, np.cos(theta), -np.sin(theta), 0],
                       [0, np.sin(theta), np.cos(theta), 0], [0, 0, 0, 1]])
        ry = np.array([[np.cos(phi), 0, np.sin(phi), 0], [0, 1, 0, 0],
                       [-np.sin(phi), 0, np.cos(phi), 0], [0, 0, 0, 1]])
        view = rx @ ry
        u = {'GridOrigin': (ox, oz), 'GridRelative': [ox * 4 - x, oz * 4 - z],
             'CameraHeight': float(y), 'FallPhase': [((tick % 128) * 3 / 128) % 1,
                                                     ((tick % 1600) * 3 / 1600) % 1],
             'FallCycle': (tick // 128 * 3 + int((tick % 128) * 3 // 128),
                           tick // 1600 * 3 + int((tick % 1600) * 3 // 1600)),
             'ViewProjection': projection @ view, 'InverseView': np.linalg.inv(view),
             'InverseProjection': np.linalg.inv(projection), 'Viewport': [float(WIDTH), float(HEIGHT)],
             'Daylight': daylight, 'HasFar': 0, 'HasDh': 0, 'CloudPrefixReady': 0,
             'FarDepth': 0, 'DhDepth': 0, 'CloudPrefix': 0, 'CloudSceneDepth': 0,
             'ImpactTime': float(100 + age)}
        gl.glUseProgram(program)
        gl.glActiveTexture(0x84C0)
        gl.glBindTexture(0x0DE1, near_depth if terrain else clear_depth)
        gl.uniform(program, 'SceneDepth', 0)
        gl.glActiveTexture(0x84C2)
        gl.glBindBuffer(0x8892, buffer.value)
        gl.glBufferData(0x8892, data.nbytes, data.ctypes.data, 0x88E0)
        gl.glBindTexture(0x8C2A, texture.value)
        gl.glTexBuffer(0x8C2A, 0x8814, buffer.value)
        gl.uniform(program, 'Surface', 2)
        for key, value in u.items():
            gl.uniform(program, key, value)
        if feedback:
            vertices = np.empty((2176, 6, 4), np.float32)
            gl.glBindBuffer(0x8C8E, feedback_buffer.value)
            gl.glBufferData(0x8C8E, vertices.nbytes, None, 0x88E1)
            gl.glBindBufferBase(0x8C8E, 0, feedback_buffer.value)
            gl.glEnable(0x8C89)
            gl.glBeginTransformFeedback(0x0004)
            gl.glDrawArraysInstanced(0x0004, 0, 6, 2176)
            gl.glEndTransformFeedback()
            gl.glDisable(0x8C89)
            gl.glGetBufferSubData(0x8C8E, 0, vertices.nbytes, vertices.ctypes.data)
            error = gl.glGetError()
            if error:
                raise AssertionError(f'production transform feedback error {error:x}')
            return vertices
        gl.glClearColor(*background, 1.)
        gl.glClear(0x4000)
        gl.glDrawArraysInstanced(0x0004, 0, 6, 2176)
        gl.glFinish()
        pixels = np.empty((HEIGHT, WIDTH, 4), np.float32)
        gl.glReadBuffer(0x8CE0)
        gl.glReadPixels(0, 0, WIDTH, HEIGHT, 0x1908, 0x1406, pixels.ctypes.data)
        error = gl.glGetError()
        if error:
            raise AssertionError(f'actual production draw GL error {error:x}')
        return pixels

    checks, failed = [], []

    def check(condition, label):
        checks.append(label)
        if not bool(condition):
            failed.append(label)

    def metrics(image, background):
        delta = np.max(np.abs(image[:, :, :3] - np.array(background)), axis=2)
        return {'contrast_pixels': int(np.count_nonzero(delta >= .025)),
                'faint_pixels': int(np.count_nonzero(delta >= .0125)),
                'contrast_energy': float(delta.sum()), 'peak_contrast': float(delta.max())}

    scenes = [('day_ground', .85, (.16, .21, .11)),
              ('day_sky', .85, (.72, .78, .83)),
              ('night', .18, (.018, .027, .045))]
    times = (0, 3, 7, 11, 19, 30, 43, 63)
    states = [('light', .15), ('moderate', .5), ('heavy', 1.)]
    results, comparison_images = {}, {}
    for scene, daylight, background in scenes:
        levels = {}
        for name, amount in states:
            before, after = [], []
            for tick in times:
                old = draw(original, amount, tick, daylight, background)
                new = draw(candidate, amount, tick, daylight, background)
                check(np.isfinite(new).all(), f'{scene}/{name}/{tick}: finite production output')
                check(np.all(new[:, :, 3] == 1), f'{scene}/{name}/{tick}: preserve target alpha')
                before.append(metrics(old, background))
                after.append(metrics(new, background))
                if scene in ('day_ground', 'night') and tick == 19:
                    comparison_images[(scene, name)] = (old, new)
            mean_old = {key: float(np.mean([m[key] for m in before])) for key in before[0]}
            mean_new = {key: float(np.mean([m[key] for m in after])) for key in after[0]}
            ratio = mean_new['contrast_energy'] / max(1.e-9, mean_old['contrast_energy'])
            levels[name] = {'amount': amount, 'old_mean': mean_old, 'new_mean': mean_new,
                            'energy_ratio': ratio, 'old_frames': before, 'new_frames': after}
            check(.65 <= ratio <= .85,
                  f'{scene}/{name}: mean contrast energy is 15-35 percent softer than WX-RAIN-2')
            peak_ratio = mean_new['peak_contrast'] / max(1.e-9, mean_old['peak_contrast'])
            levels[name]['peak_ratio'] = peak_ratio
            check(.65 <= peak_ratio <= .85,
                  f'{scene}/{name}: mean peak stroke contrast is 15-35 percent softer than WX-RAIN-2')
            if name == 'light':
                check(mean_new['contrast_pixels'] >= 150,
                      f'{scene}: soft light rain averages at least 150 clear pixels across eight frames')
                check(min(m['contrast_pixels'] for m in after) >= 50,
                      f'{scene}: soft light rain retains at least 50 clear pixels in every sampled frame')
                check(min(m['faint_pixels'] for m in after) >= 100,
                      f'{scene}: soft light rain retains at least 100 discernible pixels in every sampled frame')
        for i, tick in enumerate(times):
            energy = [levels[n]['new_frames'][i]['contrast_energy'] for n, _ in states]
            check(energy[0] < energy[1] < energy[2], f'{scene}/{tick}: light < moderate < heavy')
        results[scene] = levels

    # More camera directions and negative world origins must retain a visible light rain field.
    for camera in [(0., 100., 0.), (-12345.25, 100., -21023.75), (29999840., 100., -29999840.)]:
        for pitch, yaw in [(25, 45), (-25, -65), (0, 180)]:
            new = draw(candidate, .15, 19, camera=camera, pitch=pitch, yaw=yaw)
            check(np.isfinite(new).all(), f'{camera}/{pitch}/{yaw}: finite rotated rain')
            check(metrics(new, (.16, .21, .11))['contrast_pixels'] >= 50,
                  f'{camera}/{pitch}/{yaw}: light rain visible when turning or at negative coordinates')

    # No fixed visible floor may survive at the weather edge, under a roof or above rain tops.
    edge = []
    for amount in (0, .005, .01, .0101, .011, .012, .02, .04, .08, .09999, .10001, .15):
        image = draw(candidate, amount, 19)
        edge.append({'amount': amount, **metrics(image, (.16, .21, .11))})
        if amount <= .01:
            check(edge[-1]['contrast_energy'] < .02, f'{amount}: clear/edge rain remains fully transparent')
    energies = [row['contrast_energy'] for row in edge]
    check(all(b + .001 >= a for a, b in zip(energies, energies[1:])), 'onset fades monotonically from zero')
    a, b = draw(candidate, .09999, 19), draw(candidate, .10001, 19)
    check(np.max(np.abs(a - b)) < .003, 'no pop where the drizzle visibility floor is reached')
    for label, kwargs in [('roof', {'roof': 300}), ('above_top', {'top': 40})]:
        image = draw(candidate, 1, 19, **kwargs)
        check(metrics(image, (.16, .21, .11))['contrast_energy'] < .02, label + ': no leaked rain')
    near, far = draw(candidate, 1, 19, terrain=True), draw(candidate, 1, 19)
    check(metrics(near, (.16, .21, .11))['contrast_energy'] < metrics(far, (.16, .21, .11))['contrast_energy'],
          'opaque scene depth still hides farther rain')

    # Larger rain geometry must be included in the roof clearance, not just its centre.
    # Read emitted production vertices; no duplicate CPU model of the shader's dimensions.
    roof_vertex_cases = []
    for pitch, yaw in [(0, 0), (25, 45), (-80, 130)]:
        for roof in (96.25, 98.75, 100.25, 102.75):
            vertices = draw(candidate, 1, 19, roof=roof, pitch=pitch, yaw=yaw, storm=1, feedback=True)
            visible = vertices[:2048, 0, 3] > .005
            check(np.count_nonzero(visible) > 30, 'roof extent fixture emits real heavy-rain instances')
            bottom = float(np.min(vertices[:2048][visible, :, 1] + 100))
            check(bottom >= roof - .00002, f'roof={roof}, pitch={pitch}, yaw={yaw}: no live vertex below roof')
            xz = vertices[:2048][visible, :, :3][:, :, [0, 2]]
            check(np.all(np.floor(xz) == np.floor(xz.mean(axis=1))[:, None, :]),
                  f'roof={roof}, pitch={pitch}, yaw={yaw}: wider quads stay in the sampled block')
            roof_vertex_cases.append({'pitch': pitch, 'yaw': yaw, 'roof': roof, 'lowest_emitted_vertex': bottom,
                                      'live_instances': int(np.count_nonzero(visible))})

    # Rain-only tuning must leave snow and all shared water/ground impact instances unchanged.
    for amount in (-.05, -.15, -.5, -1.):
        for daylight in (.18, .85):
            a = draw(original, amount, 19, daylight)
            b = draw(candidate, amount, 19, daylight)
            check(np.max(np.abs(a - b)) < .00001, f'snow {amount}/{daylight}: pixel equivalent')
    for kind in (1, 2):
        for age in (2, 4, 8, 16):
            a = draw(original, 0, 19, camera=(0., 65., 0.), pitch=30, impact=kind, age=age)
            b = draw(candidate, 0, 19, camera=(0., 65., 0.), pitch=30, impact=kind, age=age)
            check(np.max(np.abs(a - b)) < .00001, f'impact kind={kind}, age={age}: pixel equivalent')

    # These are fixture pictures, explicitly not screenshots of Minecraft or BSL.
    from PIL import Image, ImageDraw
    for scene in ('day_ground', 'night'):
        canvas = Image.new('RGB', (WIDTH * 2, (HEIGHT + 32) * 3 + 36), '#101820')
        pen = ImageDraw.Draw(canvas)
        pen.text((12, 8), scene + ' | production GLSL fixtures - NOT Minecraft screenshots', fill='white')
        for row, (name, _) in enumerate(states):
            old, new = comparison_images[(scene, name)]
            y = 36 + row * (HEIGHT + 32)
            for col, image in enumerate((old, new)):
                pen.text((col * WIDTH + 12, y + 8), f'{name} - ' + ('WX-RAIN-2' if col == 0 else args.candidate), fill='white')
                canvas.paste(Image.fromarray(np.uint8(np.clip(image[::-1, :, :3], 0, 1) * 255)), (col * WIDTH, y + 32))
        canvas.save(args.output / ('rain-fixture-comparison.png' if scene == 'day_ground' else 'night-fixture-comparison.png'))
    report = {'result': 'FAIL' if failed else 'PASS', 'candidate': args.candidate,
              'checks': len(checks), 'failed': failed, 'renderer': gl.renderer, 'gl_version': gl.version,
              'baseline': {'commit': 'd9bae296ad9dbe427f21bc34760e2275e1f64f1d',
                           'vertex_blob': BASE_VERTEX, 'fragment_blob': BASE_FRAGMENT},
              'production_sources': [identity(SH / name) for name in ('precipitation.vert', 'precipitation.frag')],
              'evaluated_candidate': {'vertex_blob': BASE_VERTEX if args.candidate == 'baseline' else identity(SH / 'precipitation.vert')['git_blob'],
                                      'fragment_blob': BASE_FRAGMENT if args.candidate == 'baseline' else identity(SH / 'precipitation.frag')['git_blob']},
              'test_source': identity(Path(__file__).resolve()),
              'resolution': [WIDTH, HEIGHT], 'times_ticks': times, 'scenes': results, 'weather_edge': edge,
              'roof_vertex_cases': roof_vertex_cases,
              'draw_instances': 2176, 'stream_bytes': 8192, 'live_game': False, 'BSL': False,
              'scope': 'Actual production GLSL, depth and renderer blend factors; synthetic columns/backgrounds. '
                       'Contrast energy and pixel thresholds are regression targets, not a perceptual or FPS guarantee.'}
    (args.output / 'results.json').write_text(json.dumps(report, indent=2) + '\n')
    (args.output / 'checks.json').write_text(json.dumps(checks, indent=2) + '\n')
    print(json.dumps({'result': report['result'], 'checks': len(checks), 'failed': failed,
                      'ratios': {scene: {name: values['energy_ratio'] for name, values in levels.items()}
                                 for scene, levels in results.items()}}, indent=2))
    raise SystemExit(1 if failed else 0)


if __name__ == '__main__':
    main()
