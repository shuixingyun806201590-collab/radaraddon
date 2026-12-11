#!/usr/bin/env python3
"""Same-process production GLSL A/B with two R16F fields and real front consumption.

No game or hardware FPS claim. The controller explicitly models the production
one-layer/frame, eight-layer publication, 60fps/5Hz schedule. Test-only readbacks
and glFinish stay outside measured batches. Invoke under the shared GPU flock.
"""
from __future__ import annotations
import argparse
import ctypes as C
import hashlib
import itertools
import json
import math
import os
from pathlib import Path
import sys
import time

import numpy as np

ROOT = Path(__file__).resolve().parents[4]
sys.path.insert(0, str(ROOT / 'tools/ai/farmesh_cloud_regression'))
from gl_harness import GL, depth_for, perspective, read_shader
from cloud_composite_probe import half_colour

SIZE, LAYERS, SAMPLES = 64, 8, 16
T2, T3, FBO, ATT = 0x0DE1, 0x806F, 0x8D40, 0x8CE0
BASELINE = '013489afba8ce2a3cdba4e2b4b80539472e3eecc'


def add_layer_api(gl):
    if not hasattr(gl, 'glFramebufferTextureLayer'):
        ptr = gl.egl.eglGetProcAddress(b'glFramebufferTextureLayer')
        if not ptr:
            raise RuntimeError('Missing core framebuffer layer operation')
        gl.glFramebufferTextureLayer = C.CFUNCTYPE(None, C.c_uint, C.c_uint, C.c_uint,
                                                 C.c_int, C.c_int)(ptr)


def bind_texture(gl, program, unit, name, texture):
    target, handle = texture if isinstance(texture, tuple) else (T2, texture)
    gl.glActiveTexture(0x84C0 + unit)
    gl.glBindTexture(target, handle)
    gl.uniform(program, name, unit)


def upload_field(gl, data, volume):
    data = np.ascontiguousarray(data, np.float32).reshape(LAYERS, SIZE, SIZE)
    handle = C.c_uint()
    gl.glGenTextures(1, C.byref(handle))
    target = T3 if volume else T2
    gl.glActiveTexture(0x84C0)
    gl.glBindTexture(target, handle.value)
    if volume:
        gl.glTexImage3D(target, 0, 0x822D, SIZE, SIZE, LAYERS, 0, 0x1903, 0x1406, data.ctypes.data)
    else:
        gl.glTexImage2D(target, 0, 0x822D, SIZE, SIZE * LAYERS, 0, 0x1903, 0x1406, data.ctypes.data)
    for key in (0x2801, 0x2800):
        gl.glTexParameteri(target, key, 0x2601)
    for key in ((0x2802, 0x2803, 0x8072) if volume else (0x2802, 0x2803)):
        gl.glTexParameteri(target, key, 0x812F)
    return target, handle.value


def output_target(gl, width, height):
    gl.glActiveTexture(0x84C0)
    texture = gl.texture(np.zeros((height, width, 4), np.float32))
    fbo = C.c_uint()
    gl.glGenFramebuffers(1, C.byref(fbo))
    gl.glBindFramebuffer(FBO, fbo.value)
    gl.glFramebufferTexture2D(FBO, ATT, T2, texture, 0)
    gl.glDrawBuffers(1, (C.c_uint * 1)(ATT))
    assert gl.glCheckFramebufferStatus(FBO) == 0x8CD5
    return fbo.value


def read_output(gl, width, height):
    data = np.empty((height, width, 4), np.float32)
    gl.glReadBuffer(ATT)
    gl.glReadPixels(0, 0, width, height, 0x1908, 0x1406, data.ctypes.data)
    assert gl.glGetError() == 0
    return data


class ShadowField:
    def __init__(self, gl, volume):
        self.gl, self.volume = gl, volume
        add_layer_api(gl)
        self.textures = [upload_field(gl, np.ones((LAYERS, SIZE, SIZE)), volume) for _ in range(2)]
        self.fbos = []
        self.front = 0
        self.publications = 0
        for index in range(2):
            fbo = C.c_uint()
            gl.glGenFramebuffers(1, C.byref(fbo))
            self.fbos.append(fbo.value)
            gl.glBindFramebuffer(FBO, fbo.value)
            if volume:
                gl.glFramebufferTextureLayer(FBO, ATT, self.textures[index][1], 0, 0)
            else:
                gl.glFramebufferTexture2D(FBO, ATT, T2, self.textures[index][1], 0)
            gl.glDrawBuffers(1, (C.c_uint * 1)(ATT))
            assert gl.glCheckFramebufferStatus(FBO) == 0x8CD5

    def layer(self, index):
        gl = self.gl
        back = 1 - self.front
        gl.glBindFramebuffer(FBO, self.fbos[back])
        if self.volume:
            gl.glFramebufferTextureLayer(FBO, ATT, self.textures[back][1], 0, index)
        gl.glViewport(0, 0 if self.volume else index * SIZE, SIZE, SIZE)

    def publish(self, layer):
        if layer == LAYERS - 1:
            self.front = 1 - self.front
            self.publications += 1

    def read_front(self):
        gl = self.gl
        gl.glBindFramebuffer(FBO, self.fbos[self.front])
        gl.glReadBuffer(ATT)
        data = np.empty((LAYERS, SIZE, SIZE), np.float32)
        if self.volume:
            for layer in range(LAYERS):
                gl.glFramebufferTextureLayer(FBO, ATT, self.textures[self.front][1], 0, layer)
                gl.glReadPixels(0, 0, SIZE, SIZE, 0x1903, 0x1406, data[layer].ctypes.data)
        else:
            gl.glReadPixels(0, 0, SIZE, SIZE * LAYERS, 0x1903, 0x1406, data.ctypes.data)
        assert gl.glGetError() == 0
        return data


class Variant:
    def __init__(self, gl, name, folder):
        self.gl, self.name, self.folder = gl, name, folder
        self.volume = 'sampler3D GroundShadowMap' in (folder / 'ground_shadow.glsl').read_text()
        vertex = read_shader(folder / 'cumulus.vert')
        self.cache = gl.program(vertex, read_shader(folder / 'ground_shadow.frag'), name + ' actual cache')
        self.composite = gl.program(vertex, read_shader(folder / 'composite.frag'), name + ' actual composite')
        self.field = ShadowField(gl, self.volume)

    def draw_layer(self, layer, common, noise, shape):
        gl = self.gl
        self.field.layer(layer)
        gl.glUseProgram(self.cache)
        for unit, name, texture in ((4, 'Noise', noise), (5, 'Shape', shape)):
            bind_texture(gl, self.cache, unit, name, texture)
        # Production freezes these common generation uniforms on its first layer.
        if layer == 0:
            for key, value in common.items():
                gl.uniform(self.cache, key, value)
        for key, value in {'ShadowOrigin': [0., 0.], 'ShadowExtent': 8192.,
                           'ShadowLayout': [64., 8.], 'ShadowSamples': 16,
                           'ShadowLayer': layer}.items():
            gl.uniform(self.cache, key, value)
        gl.glDrawArrays(0x0004, 0, 3)
        self.field.publish(layer)

    def generation(self, common, noise, shape):
        for layer in range(LAYERS):
            self.draw_layer(layer, common, noise, shape)
        self.gl.glFinish()
        return self.field.read_front()

    def draw_composite(self, scene, common, overrides=None, field_override=None):
        gl = self.gl
        gl.glBindFramebuffer(FBO, scene['fbo'])
        gl.glViewport(0, 0, scene['width'], scene['height'])
        gl.glUseProgram(self.composite)
        for unit, (name, texture) in enumerate(scene['textures'].items()):
            bind_texture(gl, self.composite, unit, name, texture)
        bind_texture(gl, self.composite, 8, 'GroundShadowMap',
                     field_override if field_override is not None else self.field.textures[self.field.front])
        for key, value in {**common, **scene['uniforms'], **(overrides or {})}.items():
            gl.uniform(self.composite, key, value)
        gl.glDrawArrays(0x0004, 0, 3)


def scene(gl, width=96, height=48, near_source='near', camera_height=100., cloud_alpha=.4):
    hw, hh = max(2, width // 2), max(2, height // 2)
    projection = perspective(aspect=width / height)
    yy, xx = np.mgrid[:hh, :hw]
    points = np.stack([(xx + .5) / hw * 2 - 1, (yy + .5) / hh * 2 - 1,
                       np.zeros_like(xx), np.ones_like(xx)], axis=-1) @ np.linalg.inv(projection).T
    rays = points[..., :3] / points[..., 3:4]
    rays /= np.linalg.norm(rays, axis=-1, keepdims=True)
    meta = np.zeros((hh, hw, 4), np.float32)
    meta[..., 1] = 512. / -rays[..., 2] if near_source != 'sky' else 14000.
    meta[..., 3] = 1. if cloud_alpha else 2.
    colour, _ = half_colour(gl, np.full_like(meta, [.08, .12, .16, cloud_alpha]) if cloud_alpha else np.zeros_like(meta))
    depth = lambda n, f: gl.texture(np.full((hh, hw), depth_for(512., n, f), np.float32))
    sky = gl.texture(np.ones((hh, hw), np.float32))
    noise = gl.texture3d(np.full((4, 4, 4, 4), [.58, .3, .5, 0.], np.float32))
    shape = gl.texture3d(np.zeros((32, 32, 32, 4), np.float32))
    textures = {'Cloud': colour, 'Metadata': gl.texture(meta),
                'SceneDepth': depth(.05, 1024.) if near_source == 'near' else sky,
                'FarDepth': depth(1., 80000.) if near_source == 'far' else sky,
                'Noise': noise, 'Shape': shape,
                'DhDepth': depth(7.5, 12000.) if near_source == 'dh' else sky,
                'WaterCoverage': sky}
    return {'width': width, 'height': height, 'fbo': output_target(gl, width, height), 'textures': textures,
            'uniforms': {'Camera': [0., camera_height, 0.], 'InverseView': np.eye(4),
                         'InverseProjection': np.linalg.inv(projection), 'Resolution': [float(hw), float(hh)],
                         'HasFar': int(near_source == 'far'), 'HasDh': int(near_source == 'dh'),
                         'FarPlanes': [1., 80000.], 'DhPlanes': [7.5, 12000.],
                         'GroundShadowReady': 1, 'GroundShadowLayout': [64., 8.],
                         'GroundShadowHeights': [51., 3340.], 'GroundShadowBounds': [0., 0., 8192., 1.],
                         'RepairWaterOnly': 0}}


def common(sun=(0., 1., 0.)):
    return {'Camera': [0., 100., 0.], 'InverseView': np.eye(4), 'SeaLevel': 63., 'Sun': list(sun),
            'CloudLight': [.95, .98, 1.], 'SkyLight': [.6, .65, .7], 'SunSamples': 5,
            'RainEnabled': 0, 'ImpulseCount': 0, 'StormCount': 0, 'BodyPhase': [.5, 0.],
            'StormBodyPhase': [.16, .31], 'WeatherEvolution': .17}


def fixtures(gl):
    values = np.zeros((32, 32, 32, 4), np.float32)
    values[:, :, 14:18, 0] = 1.
    return {
        'clear': (gl.texture3d(np.full((4, 4, 4, 4), [.2, .2, .5, 0.], np.float32)),
                  gl.texture3d(np.zeros_like(values))),
        'ordinary': (gl.texture3d(np.full((4, 4, 4, 4), [.58, .3, .5, 0.], np.float32)),
                     gl.texture3d(values)),
        'storm': (gl.texture3d(np.full((4, 4, 4, 4), [.94, .9, .65, 0.], np.float32)),
                  gl.texture3d(np.full_like(values, [1., 0., 0., 0.])))
    }


def real_textures(gl, noise_path, shape_path):
    """The production createNoise formats, filters and wrap modes, without GL workarounds."""
    noise = np.fromfile(noise_path, dtype='<f4')
    shape = np.fromfile(shape_path, dtype=np.uint8)
    assert noise.size == 32**3*4, 'Expected exact WeatherNoise.upload float32 buffer'
    assert shape.size == 128**3*4, 'Expected exact shape128.rgba8 resource'
    assert np.isfinite(noise).all(), 'WeatherNoise export contains nonfinite data'
    def upload(data, size, internal, kind, mipmaps):
        handle = C.c_uint()
        gl.glGenTextures(1, C.byref(handle))
        gl.glActiveTexture(0x84C0)
        gl.glBindTexture(T3, handle.value)
        gl.glTexImage3D(T3, 0, internal, size, size, size, 0, 0x1908, kind, data.ctypes.data)
        gl.glTexParameteri(T3, 0x2801, 0x2703 if mipmaps else 0x2601)
        gl.glTexParameteri(T3, 0x2800, 0x2601)
        for key in (0x2802, 0x2803, 0x8072):
            gl.glTexParameteri(T3, key, 0x2901)
        if mipmaps:
            pointer = gl.egl.eglGetProcAddress(b'glGenerateMipmap')
            assert pointer, 'Missing core mipmap operation'
            C.CFUNCTYPE(None, C.c_uint)(pointer)(T3)
        assert gl.glGetError() == 0
        return T3, handle.value
    return (upload(noise, 32, 0x881A, 0x1406, False),
            upload(shape, 128, 0x8058, 0x1401, True))


def quality(gl, variants, fields, extended=True):
    tests = []
    def check(name, passed, **details):
        tests.append({'name': name, 'passed': bool(passed), **details})
    receiver = scene(gl)
    for label, (noise, shape) in fields.items():
        receiver['textures']['Noise'], receiver['textures']['Shape'] = noise, shape
        for sun_name, sun in [('high', (0., 1., 0.)), ('slanted', (.6, .8, 0.)),
                              ('low', (.994987, .1, 0.))]:
            uniforms = common(sun)
            maps = {v.name: v.generation(uniforms, noise, shape) for v in variants}
            outputs = {}
            for v in variants:
                v.draw_composite(receiver, uniforms)
                gl.glFinish()
                outputs[v.name] = read_output(gl, receiver['width'], receiver['height'])
            for v in variants:
                cache_error = float(np.max(abs(maps[v.name] - maps['baseline'])))
                rgba = abs(outputs[v.name] - outputs['baseline'])
                check(label + '_' + sun_name + '_' + v.name, cache_error <= 3e-6
                      and float(rgba[..., 3].max()) <= 2e-6 and float(rgba[..., :3].max()) == 0.,
                      cache_max_error=cache_error, alpha_max_error=float(rgba[..., 3].max()),
                      cloud_rgb_max_error=float(rgba[..., :3].max()),
                      cache_top_max_error=float(np.max(abs(maps[v.name][-1] - 1.))),
                      cache_ground_range=[float(maps[v.name][0].min()), float(maps[v.name][0].max())],
                      cache_ground_std=float(maps[v.name][0].std()),
                      cache_dark_fraction=float(np.mean(maps[v.name] < .01)))
                check(label + '_' + sun_name + '_' + v.name + '_top', np.max(abs(maps[v.name][-1] - 1.)) == 0.)

    if not extended:
        return tests

    # Strongly differing adjacent layers and x/z patterns exercise actual height
    # interpolation independently of any particular cloud/weather fixture.
    rng = np.random.default_rng(12010)
    data = rng.uniform(0., 1., (LAYERS, SIZE, SIZE)).astype(np.float16).astype(np.float32)
    synthetic = {v.name: upload_field(gl, data, v.volume) for v in variants}
    for depth in ('near', 'dh', 'far', 'sky'):
        receiver = scene(gl, near_source=depth)
        for height in (-64., 51., 63., 285.9285714, 520.8571429, 1695.5, 3339.99, 4000.):
            for bounds in ([0., 0., 8192., 1.], [7600., -7000., 8192., 1.], [20000., 0., 8192., 1.]):
                outputs = {}
                for v in variants:
                    v.draw_composite(receiver, common(), {'Camera': [0., height, 0.], 'GroundShadowBounds': bounds}, synthetic[v.name])
                    gl.glFinish()
                    outputs[v.name] = read_output(gl, receiver['width'], receiver['height'])
                for v in variants[1:]:
                    error = abs(outputs[v.name] - outputs['baseline'])
                    check('sample_'+depth+'_'+str(height)+'_'+str(bounds[0])+'_'+v.name,
                          float(error[..., 3].max()) <= 2e-6 and float(error[..., :3].max()) == 0.,
                          alpha_max_error=float(error[..., 3].max()), cloud_rgb_max_error=float(error[..., :3].max()))
        for mode, overrides in [('disabled', {'GroundShadowReady': 0}), ('night', {'Sun': [0., -1., 0.]}),
                                 ('fade_zero', {'GroundShadowBounds': [0., 0., 8192., 0.]})]:
            results = []
            for v in variants:
                v.draw_composite(receiver, common(), overrides, synthetic[v.name])
                gl.glFinish()
                results.append(read_output(gl, receiver['width'], receiver['height']))
            check(depth+'_'+mode+'_unchanged', all(np.array_equal(r, results[0]) for r in results[1:]))

    # Actual front data cannot change while seven back layers are overwritten.
    for v in variants:
        v.generation(common(), *fields['clear'])
        original = v.field.read_front()
        old_front = v.field.front
        for layer in range(7):
            v.draw_layer(layer, common(), *fields['storm'])
            gl.glFinish()
            check(v.name+'_partial_'+str(layer), v.field.front == old_front and np.array_equal(v.field.read_front(), original))
        v.draw_layer(7, common(), *fields['storm'])
        gl.glFinish()
        check(v.name+'_complete_swap', v.field.front != old_front and np.max(abs(v.field.read_front()-original)) > .01)
    return tests


def timing(gl, variants, fields, frames, sun):
    receiver = scene(gl, width=1280, height=720)
    records = []
    def batch(v, kind, inputs, count):
        uniforms = common(sun)
        receiver['textures']['Noise'], receiver['textures']['Shape'] = inputs
        # Ensure a complete steady-state front before every measured batch.
        v.generation(uniforms, *inputs)
        gl.glFinish()
        start = time.perf_counter()
        for frame in range(count):
            if kind != 'composite' and frame % 12 < 8:
                v.draw_layer(frame % 12, uniforms, *inputs)
            if kind != 'cache':
                v.draw_composite(receiver, uniforms)
        gl.glFinish()
        elapsed = (time.perf_counter() - start) * 1000. / count
        assert gl.glGetError() == 0
        return elapsed
    for v in variants:
        batch(v, 'total', next(iter(fields.values())), 24)
    lookup = {v.name: v for v in variants}
    names = [v.name for v in variants]
    # All six permutations: each variant is first/middle/last twice, and every
    # pair runs in each relative order three times. No favourable-order discard.
    orders = [list(order) for order in itertools.permutations(names)]
    for label, inputs in fields.items():
        for kind in ('cache', 'composite', 'total'):
            for round_index, order in enumerate(orders):
                values = {name: batch(lookup[name], kind, inputs, frames) for name in order}
                item = {'scene': label, 'stage': kind, 'round': round_index, 'order': order, 'ms_per_frame': values}
                records.append(item)
                print(json.dumps(item), flush=True)
    summaries = []
    for label in fields:
        for kind in ('cache', 'composite', 'total'):
            group = [x for x in records if x['scene'] == label and x['stage'] == kind]
            med = {name: float(np.median([x['ms_per_frame'][name] for x in group])) for name in names}
            summaries.append({'scene': label, 'stage': kind, 'median_ms': med,
                              'candidate_over_baseline': {name: med[name] / med['baseline'] for name in names[1:]}})
    return {'batches': records, 'summaries': summaries, 'frames_per_batch': frames, 'sun': list(sun),
            'schedule': '60fps / 5Hz, 8 consecutive layer draws then 4 idle frames; real two-buffer publication',
            'measurement': 'Wall-clock stage time with external glFinish. Includes Python/driver submission and actual software GL work, not game frame time.',
            'production_readbacks_added': False, 'lp_num_threads': os.environ.get('LP_NUM_THREADS')}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--baseline', type=Path, required=True)
    parser.add_argument('--cache-only', type=Path, required=True)
    parser.add_argument('--candidate', type=Path, required=True)
    parser.add_argument('--report', type=Path, required=True)
    parser.add_argument('--timing', action='store_true')
    parser.add_argument('--quality-report', type=Path,
                        help='Reuse a passing quality run only when every production shader hash matches')
    parser.add_argument('--frames', type=int, default=48)
    parser.add_argument('--timing-sun', nargs=3, type=float, default=[0., 1., 0.], metavar=('X', 'Y', 'Z'))
    parser.add_argument('--noise-rgba32f', type=Path)
    parser.add_argument('--shape-rgba8', type=Path)
    parser.add_argument('--real-only', action='store_true',
                        help='Cross-check only real input generation/composition; retain prior full fixture evidence separately')
    args = parser.parse_args()
    gl = GL()
    paths = [('baseline', args.baseline), ('cache_only', args.cache_only), ('candidate', args.candidate)]
    variants = [Variant(gl, name, path) for name, path in paths]
    if bool(args.noise_rgba32f) != bool(args.shape_rgba8) or (args.real_only and not args.noise_rgba32f):
        parser.error('Actual resource inputs must be supplied together; --real-only requires both')
    fields = {} if args.real_only else fixtures(gl)
    inputs = {'controlled_fixtures': not args.real_only}
    if args.noise_rgba32f:
        fields['real_resources'] = real_textures(gl, args.noise_rgba32f, args.shape_rgba8)
        inputs['actual_resources'] = {
            'noise': {'path': str(args.noise_rgba32f), 'sha256': hashlib.sha256(args.noise_rgba32f.read_bytes()).hexdigest(),
                      'shape': [32, 32, 32, 4], 'source_format': '<f4', 'gl_format': 'RGBA16F', 'filter': 'LINEAR', 'wrap': 'REPEAT'},
            'shape': {'path': str(args.shape_rgba8), 'sha256': hashlib.sha256(args.shape_rgba8.read_bytes()).hexdigest(),
                      'shape': [128, 128, 128, 4], 'source_format': 'uint8', 'gl_format': 'RGBA8',
                      'min_filter': 'LINEAR_MIPMAP_LINEAR', 'mag_filter': 'LINEAR', 'wrap': 'REPEAT', 'generated_mipmaps': True}}
    hashes = {name: {str(p.name): hashlib.sha256(p.read_bytes()).hexdigest()
                     for p in folder.iterdir() if p.is_file()} for name, folder in paths}
    if args.quality_report:
        prior = json.loads(args.quality_report.read_text())
        assert prior['failed'] == 0 and prior['sources'] == hashes, 'Quality identity changed'
        assert prior.get('inputs', {'controlled_fixtures': True}) == inputs, 'Quality input identity changed'
        tests = prior['tests']
    else:
        tests = quality(gl, variants, fields, extended=not args.real_only)
    result = {'baseline_commit': BASELINE, 'renderer': gl.renderer, 'version': gl.version,
              'scope': 'Actual production GLSL; explicit texture inputs, controlled cloud/depth data and two-buffer controller, not Forge or game FPS.',
              'quality_thresholds': {'r16f_cache_max': 3e-6, 'rgba32_alpha_max': 2e-6, 'cloud_rgb_max': 0.},
              'checks': len(tests), 'failed': sum(not x['passed'] for x in tests), 'tests': tests,
              'sources': hashes, 'inputs': inputs,
              'harness_sha256': hashlib.sha256(Path(__file__).read_bytes()).hexdigest(),
              'quality_evidence_reused_from': str(args.quality_report) if args.quality_report else None}
    args.report.parent.mkdir(parents=True, exist_ok=True)
    args.report.write_text(json.dumps(result, indent=2)+'\n')
    print(json.dumps({'checks': len(tests), 'failures': [x for x in tests if not x['passed']]}), flush=True)
    if args.timing and not result['failed']:
        result['timing'] = timing(gl, variants, fields, args.frames, args.timing_sun)
        args.report.write_text(json.dumps(result, indent=2)+'\n')
    return int(bool(result['failed']))


if __name__ == '__main__':
    raise SystemExit(main())
