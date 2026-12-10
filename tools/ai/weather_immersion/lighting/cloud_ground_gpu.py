#!/usr/bin/env python3
"""Execute the actual cache/compositor GLSL on Mesa EGL, including full added work.

Controlled depth and 3D textures expose ownership and coordinate errors. This is
software offscreen evidence, not Minecraft/BSL imagery or a player GPU benchmark.
"""
from __future__ import annotations

import argparse
import ctypes as C
import hashlib
import json
from pathlib import Path
import sys
import time

import numpy as np

ROOT = Path(__file__).resolve().parents[4]
sys.path.insert(0, str(ROOT / 'tools/ai/farmesh_cloud_regression'))
from gl_harness import GL, depth_for, perspective, read_shader
from cloud_composite_probe import half_colour

SHADERS = Path('src/main/resources/assets/radaraddon/shaders/cloud')
SIZE, LAYERS, SAMPLES = 64, 8, 16


def framebuffer(gl, width, height, internal=0x881A, components=0x1908):
    gl.glActiveTexture(0x84C0)
    target = C.c_uint()
    gl.glGenTextures(1, C.byref(target))
    gl.glBindTexture(0x0DE1, target.value)
    gl.glTexImage2D(0x0DE1, 0, internal, width, height, 0, components, 0x1406, None)
    for parameter in (0x2801, 0x2800):
        gl.glTexParameteri(0x0DE1, parameter, 0x2601)
    for parameter in (0x2802, 0x2803):
        gl.glTexParameteri(0x0DE1, parameter, 0x812F)
    fbo = C.c_uint()
    gl.glGenFramebuffers(1, C.byref(fbo))
    gl.glBindFramebuffer(0x8D40, fbo.value)
    gl.glFramebufferTexture2D(0x8D40, 0x8CE0, 0x0DE1, target.value, 0)
    gl.glDrawBuffers(1, (C.c_uint * 1)(0x8CE0))
    assert gl.glCheckFramebufferStatus(0x8D40) == 0x8CD5
    return fbo.value, target.value


def bind(gl, program, textures, uniforms):
    gl.glUseProgram(program)
    for unit, (name, texture) in enumerate(textures.items()):
        gl.glActiveTexture(0x84C0 + unit)
        target, handle = texture if isinstance(texture, tuple) else (0x0DE1, texture)
        gl.glBindTexture(target, handle)
        gl.uniform(program, name, unit)
    for name, value in uniforms.items():
        gl.uniform(program, name, value)


def read(gl, width, height):
    result = np.empty((height, width, 4), np.float32)
    gl.glReadBuffer(0x8CE0)
    gl.glReadPixels(0, 0, width, height, 0x1908, 0x1406, result.ctypes.data)
    assert gl.glGetError() == 0
    return result


def execute(root, before, before_composite=False, timing=True):
    folder = root / SHADERS
    gl = GL()
    vertex = read_shader(folder / 'cumulus.vert')
    cache_program = gl.program(vertex, read_shader(folder / 'ground_shadow.frag'), 'production shadow cache')
    old_program = gl.program(vertex, read_shader(before / 'composite.frag'), 'frozen old composite')
    new_program = gl.program(vertex, read_shader(folder / 'composite.frag'), 'production composite')
    selected = old_program if before_composite else new_program
    tests = []

    def check(name, passed, **details):
        tests.append({'name': name, 'passed': bool(passed), **details})

    noise = gl.texture3d(np.full((4, 4, 4, 4), [.58, .30, .5, 0.], np.float32))
    clear_shape = gl.texture3d(np.zeros((32, 32, 32, 4), np.float32))
    bright_shape = gl.texture3d(np.full((32, 32, 32, 4), [1., 0., 0., 0.], np.float32))
    shape_data = np.zeros((32, 32, 32, 4), np.float32)
    shape_data[:, :, 14:18, 0] = 1.
    shape = gl.texture3d(shape_data)
    common = {'Camera': [0., 100., 0.], 'InverseView': np.eye(4), 'SeaLevel': 63.,
              'Sun': [0., 1., 0.], 'CloudLight': [.95, .98, 1.], 'SkyLight': [.6, .65, .7],
              'SunSamples': 5, 'RainEnabled': 0, 'ImpulseCount': 0, 'StormCount': 0,
              'BodyPhase': [.5, 0.], 'ShadowOrigin': [0., 0.], 'ShadowLayout': [float(SIZE), float(LAYERS)],
              'ShadowExtent': 4096., 'ShadowSamples': SAMPLES}
    cache_target, cache_texture = framebuffer(gl, SIZE, SIZE * LAYERS, 0x822D, 0x1903)

    def cache(shape_texture, sun=(0., 1., 0.), samples=SAMPLES):
        gl.glBindFramebuffer(0x8D40, cache_target)
        bind(gl, cache_program, {'Noise': noise, 'Shape': shape_texture}, {**common, 'Sun': sun, 'ShadowSamples': samples})
        for layer in range(LAYERS):
            gl.uniform(cache_program, 'ShadowLayer', layer)
            gl.glViewport(0, layer * SIZE, SIZE, SIZE)
            gl.glDrawArrays(0x0004, 0, 3)
        gl.glFinish()
        return read(gl, SIZE, SIZE * LAYERS)[..., 0].reshape(LAYERS, SIZE, SIZE)

    empty = cache(clear_shape)
    check('same_production_density_empty_field_transmits_all_layers', np.max(abs(empty - 1.)) < 1e-6)
    solid = cache(bright_shape)
    check('actual_volume_cloud_attenuates_ground_but_not_above_slab', solid[0].max() < .01
          and np.max(abs(solid[-1] - 1.)) < 1e-6, ground_max=float(solid[0].max()))
    maps = [cache(shape, sun) for sun in ((0., 1., 0.), (.6, .8, 0.), (-.6, .8, 0.))]
    x = (np.arange(SIZE) + .5) / SIZE * 8192. - 4096.
    centers = []
    for value in maps:
        weights = (1. - value[0]).sum(axis=0)
        centers.append(float((weights * x).sum() / weights.sum()))
    check('shadow_moves_opposite_horizontal_sun_for_actual_density', centers[1] < centers[0] - 150.
          and centers[2] > centers[0] + 150., centroids=centers)
    check('cache_preserves_spatially_clear_and_cloudy_regions', maps[0][0].min() < .1
          and maps[0][0].max() > .99 and float(maps[0][0].std()) > .1)
    reference = cache(shape, samples=128)
    ground_error = abs(maps[0][0] - reference[0])
    missed = (reference[0] < .25) & (maps[0][0] > .9)
    check('bounded_samples_retain_reference_cloud_footprint', ground_error.mean() < .08
          and missed.mean() < .02, mean_error=float(ground_error.mean()), maximum_error=float(ground_error.max()),
          missed_opaque_fraction=float(missed.mean()), reference_samples=128)

    width, height = 64, 32
    projection = perspective(aspect=width / height)
    yy, xx = np.mgrid[:height, :width]
    ndc = np.stack([(xx + .5) / width * 2 - 1, (yy + .5) / height * 2 - 1,
                    np.zeros_like(xx), np.ones_like(xx)], axis=-1)
    rays = ndc @ np.linalg.inv(projection).T
    rays = rays[..., :3] / rays[..., 3:4]
    rays /= np.linalg.norm(rays, axis=-1, keepdims=True)
    distance = 512. / -rays[..., 2]
    meta = np.zeros((height, width, 4), np.float32)
    meta[..., 1] = distance; meta[..., 3] = 2.
    clear = np.ones((height, width), np.float32)
    zeros = np.zeros((height, width, 4), np.float32)
    colour, _ = half_colour(gl, zeros)
    near = gl.texture(np.full_like(clear, depth_for(512., .05, 1024.)))
    sky = gl.texture(clear)
    metadata = gl.texture(meta)
    atlas = np.ones((SIZE * LAYERS, SIZE), np.float32)
    atlas[:, :SIZE // 2] = 0.
    atlas_texture = gl.texture(atlas, linear=True)
    uniforms = {**common, 'InverseProjection': np.linalg.inv(projection),
                'Resolution': [float(width), float(height)], 'HasFar': 0, 'HasDh': 0,
                'FarPlanes': [1., 80000.], 'DhPlanes': [7.5, 12000.],
                'GroundShadowReady': 1, 'GroundShadowLayout': [float(SIZE), float(LAYERS)],
                'GroundShadowHeights': [51., 3340.], 'GroundShadowBounds': [0., 0., 8192., 1.],
                'RepairWaterOnly': 0}
    textures = {'Cloud': colour, 'Metadata': metadata, 'Noise': noise, 'Shape': clear_shape,
                'SceneDepth': near, 'FarDepth': sky, 'DhDepth': sky,
                'GroundShadowMap': atlas_texture, 'WaterCoverage': sky}

    def draw(program=selected, changes=None, texture_changes=None):
        return gl.draw(program, width, height, {**textures, **(texture_changes or {})},
                       {**uniforms, **(changes or {})})

    rendered = draw()
    alpha = rendered[..., 3]
    check('actual_composite_distinguishes_cloudy_and_sunny_surface', alpha[:, :16].mean() > .29
          and alpha[:, -16:].max() < .001,
          cloudy_alpha=float(alpha[:, :16].mean()), sunny_alpha=float(alpha[:, -16:].max()))
    old = draw(old_program)
    check('old_composite_has_no_ground_contrast', np.max(abs(old)) < 1e-6)
    disabled = draw(changes={'GroundShadowReady': 0})
    check('disabled_cache_preserves_original_composite', np.max(abs(disabled - old)) < 1e-6)
    night = draw(changes={'Sun': [0., -.8, .6]})
    above = draw(changes={'Camera': [0., 4000., 0.]})
    check('night_and_above_cloud_slab_do_not_darken_surface', np.max(abs(night - old)) < 1e-6
          and np.max(abs(above - old)) < 1e-6)
    sky_meta = meta.copy(); sky_meta[..., 1] = 14000.
    sky_result = draw(texture_changes={'SceneDepth': sky, 'Metadata': gl.texture(sky_meta)})
    check('sky_is_not_a_shadow_receiver', np.max(abs(sky_result)) < 1e-6)
    shifted = draw(changes={'GroundShadowBounds': [512., 0., 8192., 1.]})
    check('world_position_not_screen_half_controls_shadow', shifted[..., 3].mean() < alpha.mean() - .08,
          original_mean=float(alpha.mean()), shifted_mean=float(shifted[..., 3].mean()))
    rotate = np.eye(4); rotate[0, 0] = rotate[2, 2] = -1.
    rotated = draw(changes={'InverseView': rotate})
    check('camera_rotation_preserves_world_attached_shadow', np.max(abs(rotated[..., 3] - alpha[:, ::-1])) < 5e-5)
    dh = gl.texture(np.full_like(clear, depth_for(512., 7.5, 12000.)))
    far = gl.texture(np.full_like(clear, depth_for(512., 1., 80000.)))
    dh_result = draw(changes={'HasDh': 1}, texture_changes={'SceneDepth': sky, 'DhDepth': dh})
    far_result = draw(changes={'HasFar': 1}, texture_changes={'SceneDepth': sky, 'FarDepth': far})
    check('native_and_dh_and_legacy_depth_planes_agree', np.max(abs(dh_result - rendered)) < 5e-4
          and np.max(abs(far_result - rendered)) < 5e-4,
          dh_error=float(np.max(abs(dh_result - rendered))), far_error=float(np.max(abs(far_result - rendered))))
    cloud = np.full_like(zeros, [.08, .12, .16, .4]); cloud_tex, _ = half_colour(gl, cloud)
    cloudy_meta = meta.copy(); cloudy_meta[..., 3] = 1.
    with_cloud = draw(texture_changes={'Cloud': cloud_tex, 'Metadata': gl.texture(cloudy_meta)})
    original_cloud = draw(old_program, texture_changes={'Cloud': cloud_tex, 'Metadata': gl.texture(cloudy_meta)})
    check('cloud_scattering_rgb_is_preserved_over_shadow', np.max(abs(with_cloud[..., :3] - original_cloud[..., :3])) < 1e-6
          and with_cloud[:, :16, 3].mean() > original_cloud[:, :16, 3].mean() + .17)
    opaque, _ = half_colour(gl, np.full_like(zeros, [.2, .3, .4, 1.]))
    opaque_new = draw(texture_changes={'Cloud': opaque, 'Metadata': gl.texture(cloudy_meta)})
    opaque_old = draw(old_program, texture_changes={'Cloud': opaque, 'Metadata': gl.texture(cloudy_meta)})
    check('opaque_cloud_is_never_double_darkened', np.max(abs(opaque_new - opaque_old)) < 1e-6)
    boundary = draw(changes={'GroundShadowBounds': [20000., 0., 8192., 1.]})
    check('outside_cached_footprint_fails_open', np.max(abs(boundary - old)) < 1e-6)
    coverage = np.zeros_like(clear); coverage[:, ::2] = 1.
    repaired = draw(changes={'RepairWaterOnly': 1}, texture_changes={'WaterCoverage': gl.texture(coverage)})
    check('water_repair_only_changes_pixels_owned_by_water', np.max(abs(repaired[:, 1::2])) < 1e-6
          and np.max(abs(repaired[:, ::2] - rendered[:, ::2])) < 1e-6)

    # Exercise the real cache output through the actual compositor as a final chain.
    cache(shape)
    combined = draw(texture_changes={'GroundShadowMap': cache_texture},
                    changes={'GroundShadowBounds': [0., 0., 4096., 1.]})
    check('production_density_cache_to_composite_chain_has_spatial_light',
          combined[..., 3].max() > .10 and float(combined[..., 3].std()) > .01,
          alpha_max=float(combined[..., 3].max()), alpha_std=float(combined[..., 3].std()))

    timings = []
    if timing and not before_composite:
        # Reuse textures/FBOs. Finish only outside the measured multi-frame batch;
        # include every cache-layer draw plus the compositor, not a detached tail pass.
        perf_width, perf_height = 1280, 720
        history_width, history_height = 640, 360
        out_fbo, _ = framebuffer(gl, perf_width, perf_height)
        perf_projection = perspective(aspect=perf_width / perf_height)
        py, px = np.mgrid[:history_height, :history_width]
        pn = np.stack([(px + .5) / history_width * 2 - 1, (py + .5) / history_height * 2 - 1,
                       np.zeros_like(px), np.ones_like(px)], axis=-1)
        pr = pn @ np.linalg.inv(perf_projection).T
        pr = pr[..., :3] / pr[..., 3:4]
        pr /= np.linalg.norm(pr, axis=-1, keepdims=True)
        perf_meta = np.zeros((history_height, history_width, 4), np.float32)
        perf_meta[..., 1] = 512. / -pr[..., 2]
        perf_meta[..., 3] = 1.
        perf_colour, _ = half_colour(gl, np.full_like(perf_meta, [.08, .12, .16, .4]))
        perf_textures = {**textures, 'Cloud': perf_colour, 'Metadata': gl.texture(perf_meta)}
        perf_uniforms = {**uniforms, 'Resolution': [float(history_width), float(history_height)],
                         'InverseProjection': np.linalg.inv(perf_projection)}
        cache_textures = {'Noise': noise, 'Shape': shape}
        def batch(candidate, frames=12):
            gl.glFinish(); begin = time.perf_counter()
            for frame in range(frames):
                # 60 FPS, 5 Hz generations: eight layer frames then four idle frames.
                if candidate and frame % 12 < LAYERS:
                    gl.glBindFramebuffer(0x8D40, cache_target)
                    bind(gl, cache_program, cache_textures, common)
                    gl.uniform(cache_program, 'ShadowLayer', frame % 12)
                    gl.glViewport(0, (frame % 12) * SIZE, SIZE, SIZE)
                    gl.glDrawArrays(0x0004, 0, 3)
                gl.glBindFramebuffer(0x8D40, out_fbo)
                bind(gl, new_program if candidate else old_program, perf_textures, perf_uniforms)
                gl.glViewport(0, 0, perf_width, perf_height)
                gl.glDrawArrays(0x0004, 0, 3)
            gl.glFinish()
            return (time.perf_counter() - begin) * 1000. / frames
        batch(False); batch(True)
        for order in (('old', 'new'), ('new', 'old'), ('old', 'new')):
            result = {name: batch(name == 'new') for name in order}
            timings.append({'order': list(order), 'old_composite_ms_per_frame': result['old'],
                            'cache_plus_new_composite_ms_per_frame': result['new'],
                            'ratio': result['new'] / result['old']})
    return {'scope': 'Actual production GLSL on software EGL; controlled textures/depth. No Forge, BSL framebuffer or hardware FPS claim.',
            'renderer': gl.renderer, 'version': gl.version, 'old_composite_selected': before_composite,
            'checks': len(tests), 'failed': sum(not t['passed'] for t in tests), 'tests': tests,
            'cache_caps': {'size': SIZE, 'layers': LAYERS, 'samples': SAMPLES, 'draws_per_frame': 1,
                           'density_candidates_per_refresh_frame': SIZE * SIZE * SAMPLES,
                           'two_r16f_atlases_bytes': SIZE * SIZE * LAYERS * 2 * 2},
            'timing_scope': '1280x720 compositor with 640x360 RGBA16F/linear cloud history plus complete added R16F cache-layer work at 60fps/5Hz schedule; Mesa llvmpipe paired batches with external glFinish. Not total game time or a GPU speedup.',
            'paired_timings': timings,
            'source_sha256': {str(p.relative_to(root)): hashlib.sha256(p.read_bytes()).hexdigest()
                              for p in folder.iterdir() if p.is_file()}}


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--root', type=Path, default=ROOT)
    parser.add_argument('--before', type=Path, required=True)
    parser.add_argument('--before-composite', action='store_true')
    parser.add_argument('--no-timing', action='store_true')
    parser.add_argument('--report', type=Path, required=True)
    args = parser.parse_args()
    result = execute(args.root, args.before, args.before_composite, not args.no_timing)
    args.report.parent.mkdir(parents=True, exist_ok=True)
    args.report.write_text(json.dumps(result, indent=2) + '\n')
    print(json.dumps({'checks': result['checks'], 'failed': result['failed'],
                      'failures': [x for x in result['tests'] if not x['passed']],
                      'timings': result['paired_timings']}, indent=2))
    raise SystemExit(bool(result['failed']))
