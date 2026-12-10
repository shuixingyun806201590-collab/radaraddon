#!/usr/bin/env python3
"""One controlled comparison: 5 Hz versus 2 Hz complete light-field generations.

Quality, atlas dimensions and samples stay fixed. Actual WeatherMotion exports
wind phases; actual cache/compositor GLSL runs on software EGL. Timing includes
the complete layer update schedule plus composite, never just the last pass.
"""
import argparse
import ctypes as C
import hashlib
import json
import math
from pathlib import Path
import subprocess
import tempfile
import time

import numpy as np
from cloud_ground_gpu import GL, ROOT, SHADERS, SIZE, LAYERS, SAMPLES, framebuffer, bind, read, perspective, depth_for, read_shader, half_colour

PERIODS = {'WeatherPhase': 96000, 'StormWeatherPhase': 384000, 'PatchLargePhase': 48000,
           'PatchSmallPhase': 20000, 'StormPatchLargePhase': 192000, 'StormPatchSmallPhase': 80000,
           'BodyPhase': 8000, 'StormBodyPhase': 40000, 'DetailPhase': 900,
           'StormDetailPhase': 7200, 'StratusPhase': 24000}


def motion(root, jdk):
    pairs = ','.join('"' + n + '"' for n in PERIODS)
    periods = ','.join(map(str, PERIODS.values()))
    java = '''import com.yourname.radaraddon.weather.WeatherMotion;
public class ExportShadowMotion{public static void main(String[]args){
 String[]names={NAMES};int[]periods={PERIODS};
 for(int tick=0;tick<=40;tick+=2){StringBuilder b=new StringBuilder("{\\\"tick\\\":").append(tick);
 for(int i=0;i<names.length;i++)b.append(",\\\"").append(names[i]).append("\\\":[").append(WeatherMotion.phaseX(tick,0,4000,periods[i])).append(',').append(WeatherMotion.phaseZ(tick,0,0,periods[i])).append(']');
 b.append(",\\\"CirrusPhase\\\":[").append(WeatherMotion.phaseX(tick,0,4000,28000)).append(',').append(WeatherMotion.phaseZ(tick,0,0,6000)).append(']');
 b.append(",\\\"WeatherEvolution\\\":").append(WeatherMotion.evolution(tick,0)).append('}');System.out.println(b);}}}
'''.replace('NAMES', pairs).replace('PERIODS', periods)
    # Java's quotes need a single escape, not the Python string's transport escape.
    java = java.replace('\\\\"', '\\"')
    with tempfile.TemporaryDirectory(prefix='shadow-motion-') as work:
        work = Path(work); source = work / 'ExportShadowMotion.java'; source.write_text(java)
        compiled = subprocess.run([str(jdk / 'bin/javac'), '--release', '17', '-d', str(work), str(source),
            str(root / 'src/main/java/com/yourname/radaraddon/weather/WeatherMotion.java')], capture_output=True, text=True)
        if compiled.returncode: raise AssertionError(compiled.stderr)
        ran = subprocess.run([str(jdk / 'bin/java'), '-XX:-UsePerfData', '-cp', str(work), 'ExportShadowMotion'], capture_output=True, text=True, check=True)
    return {r['tick']: {k: v for k, v in r.items() if k != 'tick'} for r in map(json.loads, ran.stdout.splitlines())}


def execute(root, before, jdk):
    phases = motion(root, jdk)
    gl = GL(); folder = root / SHADERS; vertex = read_shader(folder / 'cumulus.vert')
    cache_program = gl.program(vertex, read_shader(folder / 'ground_shadow.frag'), 'fixed production cache')
    new_program = gl.program(vertex, read_shader(folder / 'composite.frag'), 'fixed production composite')
    old_program = gl.program(vertex, read_shader(before / 'composite.frag'), 'frozen before composite')
    noise = gl.texture3d(np.full((4, 4, 4, 4), [.58, .30, .5, 0.], np.float32))
    shape_values = np.zeros((32, 32, 32, 4), np.float32); shape_values[:, :, 14:18, 0] = 1.
    shape = gl.texture3d(shape_values); clear_shape = gl.texture3d(np.zeros_like(shape_values))
    common = {'Camera': [0., 100., 0.], 'InverseView': np.eye(4), 'SeaLevel': 63.,
              'Sun': [0., 1., 0.], 'CloudLight': [.95, .98, 1.], 'SkyLight': [.6, .65, .7],
              'SunSamples': 5, 'RainEnabled': 0, 'ImpulseCount': 0, 'StormCount': 0,
              'ShadowOrigin': [0., 0.], 'ShadowLayout': [float(SIZE), float(LAYERS)],
              'ShadowExtent': 4096., 'ShadowSamples': SAMPLES, **phases[0]}
    cache_fbo, cache_texture = framebuffer(gl, SIZE, SIZE * LAYERS, 0x822D, 0x1903)
    cache_textures = {'Noise': noise, 'Shape': shape}

    def sun(angle):
        scale = math.sqrt(1.04)
        return [-math.sin(angle) / scale, math.cos(angle) / scale, .2 / scale]

    def generation(tick, angle):
        gl.glBindFramebuffer(0x8D40, cache_fbo)
        bind(gl, cache_program, cache_textures, {**common, **phases[tick], 'Sun': sun(angle)})
        for layer in range(LAYERS):
            gl.uniform(cache_program, 'ShadowLayer', layer)
            gl.glViewport(0, layer * SIZE, SIZE, SIZE); gl.glDrawArrays(0x0004, 0, 3)
        gl.glFinish(); return read(gl, SIZE, SIZE * LAYERS)[..., 0]

    def inputs(width, height):
        hw, hh = width // 2, height // 2
        projection = perspective(aspect=width / height)
        y, x = np.mgrid[:hh, :hw]
        points = np.stack([(x + .5) / hw * 2 - 1, (y + .5) / hh * 2 - 1,
                           np.zeros_like(x), np.ones_like(x)], axis=-1) @ np.linalg.inv(projection).T
        rays = points[..., :3] / points[..., 3:4]; rays /= np.linalg.norm(rays, axis=-1, keepdims=True)
        metadata = np.zeros((hh, hw, 4), np.float32); metadata[..., 1] = 512. / -rays[..., 2]; metadata[..., 3] = 1.
        colour, _ = half_colour(gl, np.full_like(metadata, [.08, .12, .16, .4]))
        textures = {'Cloud': colour, 'Metadata': gl.texture(metadata), 'Noise': noise, 'Shape': clear_shape,
                    'SceneDepth': gl.texture(np.full((hh, hw), depth_for(512., .05, 1024.), np.float32)),
                    'FarDepth': gl.texture(np.ones((hh, hw), np.float32)),
                    'DhDepth': gl.texture(np.ones((hh, hw), np.float32)), 'GroundShadowMap': cache_texture}
        uniforms = {**common, 'InverseProjection': np.linalg.inv(projection), 'Resolution': [float(hw), float(hh)],
                    'HasFar': 0, 'HasDh': 0, 'GroundShadowReady': 1,
                    'GroundShadowLayout': [float(SIZE), float(LAYERS)], 'GroundShadowHeights': [51., 3340.],
                    'GroundShadowBounds': [0., 0., 4096., 1.], 'RepairWaterOnly': 0}
        return textures, uniforms

    small_textures, small_uniforms = inputs(128, 64)
    frames = {}
    for initial_angle in (0.0, 1.10):
        for tick in range(0, 41, 2):
            angle = initial_angle + tick / 20. * 2. * math.pi / 1200.
            generation(tick, angle)
            frames[(initial_angle, tick)] = gl.draw(new_program, 128, 64, small_textures,
                                                    {**small_uniforms, 'Sun': sun(angle)})[..., 3]
    motion_results = []
    for initial_angle in (0.0, 1.10):
        for interval in (4, 10):
            selected = list(range(0, 41, interval))
            changes = [abs(frames[(initial_angle, b)] - frames[(initial_angle, a)])
                       for a, b in zip(selected, selected[1:])]
            motion_results.append({'sun_angle_start': initial_angle, 'interval_ticks': interval,
                                   'generation_changes': len(changes),
                                   'max_alpha_step': float(max(x.max() for x in changes)),
                                   'max_mean_alpha_step': float(max(x.mean() for x in changes))})

    perf_textures, perf_uniforms = inputs(1280, 720)
    output, _ = framebuffer(gl, 1280, 720)
    def batch(interval, frame_count=120):
        gl.glFinish(); start = time.perf_counter()
        period = interval * 3 if interval else 0
        for frame in range(frame_count):
            if period and frame % period < LAYERS:
                gl.glBindFramebuffer(0x8D40, cache_fbo)
                bind(gl, cache_program, cache_textures, common)
                gl.uniform(cache_program, 'ShadowLayer', frame % period)
                gl.glViewport(0, (frame % period) * SIZE, SIZE, SIZE); gl.glDrawArrays(0x0004, 0, 3)
            gl.glBindFramebuffer(0x8D40, output)
            bind(gl, new_program if interval else old_program, perf_textures, perf_uniforms)
            gl.glViewport(0, 0, 1280, 720); gl.glDrawArrays(0x0004, 0, 3)
        gl.glFinish(); return (time.perf_counter() - start) * 1000. / frame_count
    for interval in (0, 4, 10): batch(interval, 30)
    timings = []
    for order in ((0, 4, 10), (10, 0, 4), (4, 10, 0)):
        values = {str(interval): batch(interval) for interval in order}
        timings.append({'order_intervals': list(order), 'ms_per_frame': values,
                        '2hz_over_5hz': values['10'] / values['4'],
                        '2hz_over_old': values['10'] / values['0']})
    medians = {str(i): float(np.median([r['ms_per_frame'][str(i)] for r in timings])) for i in (0, 4, 10)}
    temporal_pass = all(r['max_alpha_step'] < .02 for r in motion_results if r['interval_ticks'] == 10)
    return {'scope': 'One frequency experiment, fixed 64x64x8 R16F cache/16 samples and unchanged cloud shaders. Software EGL, not in-game FPS.',
            'renderer': gl.renderer, 'weather_motion': 'Actual Java WeatherMotion --release17 exports; same frozen generation values bind production GLSL.',
            'sun_input_scope': 'Controlled daylight trajectories at average 1200-second cycle; test inputs, not a claim that all vanilla time-of-day derivatives are constant.',
            'temporal_scope': 'Actual production composite alpha steps across adjacent complete generations, with phase and sun moving; .02 acceptance bounds pixel change, not human visual approval.',
            'motion_results': motion_results, 'temporal_pass_2hz': temporal_pass, 'timings': timings,
            'median_ms': medians, 'lower_cost_2hz_in_this_probe': medians['10'] < medians['4'],
            'same_quality': True, 'shadow_samples': SAMPLES, 'cache_size_layers': [SIZE, SIZE, LAYERS],
            'source_sha256': {str(p.relative_to(root)): hashlib.sha256(p.read_bytes()).hexdigest()
                              for p in [folder / 'ground_shadow.frag', folder / 'ground_shadow.glsl', folder / 'composite.frag',
                                        folder / 'volume.glsl', root / 'src/main/java/com/yourname/radaraddon/weather/WeatherMotion.java']}}


if __name__ == '__main__':
    p = argparse.ArgumentParser(description=__doc__); p.add_argument('--root', type=Path, default=ROOT)
    p.add_argument('--before', type=Path, required=True); p.add_argument('--jdk', type=Path, required=True)
    p.add_argument('--report', type=Path, required=True); a = p.parse_args()
    result = execute(a.root, a.before, a.jdk); a.report.parent.mkdir(parents=True, exist_ok=True)
    a.report.write_text(json.dumps(result, indent=2) + '\n')
    print(json.dumps({k: result[k] for k in ('motion_results', 'temporal_pass_2hz', 'timings', 'median_ms', 'lower_cost_2hz_in_this_probe')}, indent=2))
