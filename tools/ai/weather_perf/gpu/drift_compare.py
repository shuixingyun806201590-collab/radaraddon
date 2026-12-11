#!/usr/bin/env python3
"""One targeted drift check: final atlas baseline/cache-only, ABBA then BAAB.

Real source textures, real double-buffer generations and actual front consumers.
Every mini-batch has 24 frames (two complete generations at 60fps/5Hz). All
mini-batches are retained. Total and unchanged-composite controls interleave by
round. This is software GL stage wall time, not Minecraft or hardware FPS.
"""
from __future__ import annotations
import argparse
import hashlib
import json
import os
from pathlib import Path
import statistics
import time

import numpy as np

from shadow_compare import GL, Variant, common, real_textures, scene


def hashes(folder):
    return {p.name: hashlib.sha256(p.read_bytes()).hexdigest()
            for p in folder.iterdir() if p.is_file()}


def execute(args):
    assert os.environ.get('LP_NUM_THREADS') == '4', 'Run under fixed LP_NUM_THREADS=4 and the shared flock'
    source_hashes = {'baseline': hashes(args.baseline), 'cache_only': hashes(args.candidate)}
    quality = json.loads(args.quality_evidence.read_text())
    assert quality['failed'] == 0
    assert all(quality['sources'][name] == value for name, value in source_hashes.items()), 'Frozen quality/source identity changed'
    assert {k: v for k, v in source_hashes['baseline'].items() if k != 'ground_shadow.frag'} == {
        k: v for k, v in source_hashes['cache_only'].items() if k != 'ground_shadow.frag'}, 'Composite control code must be identical'
    gl = GL()
    variants = {name: Variant(gl, name, folder) for name, folder in
                [('baseline', args.baseline), ('cache_only', args.candidate)]}
    assert all(not variant.volume for variant in variants.values()), 'Final comparison must use atlas in both variants'
    inputs = real_textures(gl, args.noise_rgba32f, args.shape_rgba8)
    input_hashes = {'noise': hashlib.sha256(args.noise_rgba32f.read_bytes()).hexdigest(),
                    'shape': hashlib.sha256(args.shape_rgba8.read_bytes()).hexdigest()}
    assert all(quality['inputs']['actual_resources'][key]['sha256'] == value for key, value in input_hashes.items())
    receiver = scene(gl, width=1280, height=720)
    receiver['textures']['Noise'], receiver['textures']['Shape'] = inputs
    frames = 24
    result = {'baseline_commit': quality['baseline_commit'], 'scope': __doc__,
              'renderer': gl.renderer, 'version': gl.version, 'lp_num_threads': os.environ['LP_NUM_THREADS'],
              'mini_batch_frames': frames, 'rounds_per_sun_and_stage': 6,
              'schedule': '60fps / 5Hz, eight layer frames and four idle frames; two full generations per total mini-batch',
              'warmup': '48 total frames per variant for each sun before measured rounds',
              'measurement': 'Wall clock with glFinish at mini-batch boundaries, never inside the frame loop; excludes unmeasured initial front generation',
              'production_readbacks_added': False, 'unchanged_composite_code_asserted': True,
              'source_hashes': source_hashes, 'actual_input_sha256': input_hashes,
              'quality_evidence': str(args.quality_evidence), 'quality_evidence_sha256': hashlib.sha256(args.quality_evidence.read_bytes()).hexdigest(),
              'harness_sha256': {p.name: hashlib.sha256(p.read_bytes()).hexdigest()
                                 for p in [Path(__file__), Path(__file__).with_name('shadow_compare.py')]},
              'rounds': [], 'field_observations': [], 'completed': False}

    def save():
        args.report.parent.mkdir(parents=True, exist_ok=True)
        args.report.write_text(json.dumps(result, indent=2)+'\n')

    def prime(v, uniforms):
        for layer in range(8):
            v.draw_layer(layer, uniforms, *inputs)
        gl.glFinish()

    def batch(v, stage, uniforms, count):
        prime(v, uniforms)
        before_front, before_publications = v.field.front, v.field.publications
        start = time.perf_counter()
        for frame in range(count):
            if stage == 'total' and frame % 12 < 8:
                v.draw_layer(frame % 12, uniforms, *inputs)
            v.draw_composite(receiver, uniforms)
        gl.glFinish()
        elapsed = (time.perf_counter()-start)*1000/count
        assert gl.glGetError() == 0
        publications = v.field.publications-before_publications
        expected = count//12 if stage == 'total' else 0
        assert publications == expected and v.field.front == (before_front ^ (expected % 2))
        return {'variant': v.name, 'ms_per_frame': elapsed, 'start_front': before_front,
                'end_front': v.field.front, 'complete_publications': publications}

    save()
    for sun_label, sun in [('high', [0., 1., 0.]), ('low', [.994987, .1, 0.])]:
        uniforms = common(sun)
        for v in variants.values():
            batch(v, 'total', uniforms, 48)
            front = v.field.read_front()
            result['field_observations'].append({'sun': sun_label, 'variant': v.name,
                'ground_min': float(front[0].min()), 'ground_max': float(front[0].max()),
                'ground_std': float(front[0].std()), 'top_max_error': float(abs(front[-1]-1).max()),
                'front_data_sha256': hashlib.sha256(np.ascontiguousarray(front).tobytes()).hexdigest()})
        for round_index in range(6):
            order = ['baseline', 'cache_only', 'cache_only', 'baseline'] if round_index % 2 == 0 else [
                     'cache_only', 'baseline', 'baseline', 'cache_only']
            stages = ['total', 'unchanged_composite'] if round_index % 2 == 0 else ['unchanged_composite', 'total']
            for stage in stages:
                batches = [batch(variants[name], stage, uniforms, frames) for name in order]
                means = {name: statistics.mean(item['ms_per_frame'] for item in batches if item['variant'] == name)
                         for name in variants}
                item = {'sun': sun_label, 'sun_vector': sun, 'stage': stage, 'round': round_index,
                        'order': order, 'mini_batches': batches, 'paired_mean_ms': means,
                        'cache_only_over_baseline': means['cache_only']/means['baseline'],
                        'cache_only_minus_baseline_ms': means['cache_only']-means['baseline']}
                result['rounds'].append(item)
                save()
                print(json.dumps(item), flush=True)
    summaries = []
    for sun in ('high', 'low'):
        for stage in ('total', 'unchanged_composite'):
            group = [row for row in result['rounds'] if row['sun'] == sun and row['stage'] == stage]
            ratios = [row['cache_only_over_baseline'] for row in group]
            deltas = [row['cache_only_minus_baseline_ms'] for row in group]
            summaries.append({'sun': sun, 'stage': stage, 'all_paired_ratios': ratios, 'all_paired_deltas_ms': deltas,
                              'paired_median_ratio': statistics.median(ratios), 'paired_mean_ratio': statistics.mean(ratios),
                              'faster_rounds': sum(ratio < 1 for ratio in ratios), 'rounds': len(group)})
    result['summaries'], result['completed'] = summaries, True
    save()
    print(json.dumps({'summaries': summaries}), flush=True)
    return 0


if __name__ == '__main__':
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument('--baseline',type=Path,required=True);p.add_argument('--candidate',type=Path,required=True)
    p.add_argument('--quality-evidence',type=Path,required=True);p.add_argument('--report',type=Path,required=True)
    p.add_argument('--noise-rgba32f',type=Path,required=True);p.add_argument('--shape-rgba8',type=Path,required=True)
    raise SystemExit(execute(p.parse_args()))
