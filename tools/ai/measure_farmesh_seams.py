#!/usr/bin/env python3
"""Compare frozen, pixel-aligned FAR-MESH screenshots. Requires numpy and Pillow.

Use debug 1 (ownership), debug 2 (pack water candidate), and debug 16
(pack opaque-land candidate), all at the same camera/resolution as A/B.
These are geometric candidates, not material ground truth. Scores are RGB
8-bit code-value differences, not physical radiance or perceptual Delta E.
"""
import argparse
import json
from pathlib import Path
import numpy as np
from PIL import Image


def rgb(path):
    with Image.open(path) as im:
        return np.asarray(im.convert('RGB'), dtype=np.float32)


def match(im, colour, tolerance):
    return np.max(np.abs(im - 255 * np.asarray(colour)), axis=2) <= tolerance


def masks(own, water=None, land=None, tolerance=4):
    # 0 unknown, 1 mesh water, 2 pack water candidate, 3 mesh land,
    # 4 pack land candidate, 5 protected sky/near, 6 other pack.
    out = np.zeros(own.shape[:2], dtype=np.uint8)
    out[match(own, (.06, .06, .06), tolerance)] = 5
    out[match(own, (.1, .6, 1.), tolerance)] = 1
    out[match(own, (.6, .4, .1), tolerance)] = 3
    pack = match(own, (.7, .25, .7), tolerance)
    out[pack] = 6
    w = pack & match(water, (.1, .9, .3), tolerance) if water is not None else np.zeros_like(pack)
    # Debug16 is mix(rejected purple, accepted green, evidence). Require
    # evidence >= 0.6 and agreement with all three channels of that ramp.
    if land is not None:
        lo = 255 * np.array([.7, .15, .6])
        v = 255 * np.array([-.5, .65, -.3])
        t = np.sum((land - lo) * v, axis=2) / np.dot(v, v)
        l = pack & (t >= .6) & (t <= 1. + tolerance / 100) & (np.max(np.abs(land - (lo + t[..., None] * v)), axis=2) <= tolerance)
    else:
        l = np.zeros_like(pack)
    out[w & ~l] = 2
    out[l & ~w] = 4
    return out, int(np.count_nonzero(w & l))


def dist(v):
    return np.sqrt(np.mean(v * v, axis=-1))


def stats(v):
    v = np.asarray(v)
    if not v.size:
        return {'n': 0, 'median': None, 'p90': None, 'p95': None, 'max': None}
    q = np.percentile(v, [50, 90, 95, 100])
    return dict(zip(('n', 'median', 'p90', 'p95', 'max'), [int(v.size), *[round(float(x), 4) for x in q]]))


def seam(a, b, m, left, right):
    """Same pairs for A/B. Require two within-owner steps on both sides.
    For a smooth local RGB ramp the across-seam step should match the
    average of the four flanking steps. Report residual AND raw gradient.
    Both screen axes are counted; thin objects/corners may lack support.
    """
    raw_a, raw_b, res_a, res_b = [], [], [], []
    total = 0
    for axis in (0, 1):
        aa, bb, mm = (np.swapaxes(a, 0, axis), np.swapaxes(b, 0, axis), np.swapaxes(m, 0, axis))
        f, g = mm[:-1], mm[1:]
        total += int(np.count_nonzero(((f == left) & (g == right)) | ((f == right) & (g == left))))
        if mm.shape[0] < 6:
            continue
        x, y = mm[2:-3], mm[3:-2]
        ok = (((x == left) & (y == right)) | ((x == right) & (y == left)))
        ok &= (mm[:-5] == x) & (mm[1:-4] == x) & (mm[4:-1] == y) & (mm[5:] == y)
        for img, raw, res in ((aa, raw_a, res_a), (bb, raw_b, res_b)):
            jump = img[3:-2] - img[2:-3]
            flank = ((img[2:-3] - img[:-5]) + (img[5:] - img[3:-2])) / 4
            raw.append(dist(jump[ok]))
            res.append(dist((jump - flank)[ok]))
    cat = lambda x: np.concatenate(x) if x else np.empty(0)
    ra, rb, ea, eb = map(cat, (raw_a, raw_b, res_a, res_b))
    return {'all_candidate_axis_crossings': total, 'supported_crossings': int(ea.size),
            'coverage': round(ea.size / total, 4) if total else None,
            'raw_A': stats(ra), 'raw_B': stats(rb), 'excess_A': stats(ea), 'excess_B': stats(eb),
            'paired_excess_B_minus_A': stats(eb - ea),
            'fraction_improved': round(float(np.mean(eb < ea - .5)), 4) if ea.size else None}


def multiscale(a, b, m, left, right, scales=(4, 16, 48)):
    # Axis crossing, not Euclidean normal distance. Require continuous
    # ownership on both sides. Each band is the outer half of its radius.
    # Outer bands at twice the radius estimate a local background slope.
    result = {}
    for d in scales:
        width = max(1, d // 2)
        raw_a, raw_b, ex_a, ex_b = [], [], [], []
        total = 0
        for axis in (0, 1):
            aa, bb, mm = (np.swapaxes(v, 0, axis) for v in (a, b, m))
            u, v = mm[:-1], mm[1:]
            x, y = np.nonzero(((u == left) & (v == right)) | ((u == right) & (v == left)))
            total += x.size
            def supported(radius):
                keep = (x >= radius - 1) & (x + radius < mm.shape[0])
                xx, yy = x[keep], y[keep]
                good = np.ones(xx.size, dtype=bool)
                l, r = mm[xx, yy], mm[xx+1, yy]
                for k in range(1, radius):
                    good &= (mm[xx-k, yy] == l) & (mm[xx+1+k, yy] == r)
                return xx[good], yy[good]
            def bands(im, xx, yy, radius):
                lo = np.zeros((xx.size, 3), dtype=np.float64)
                hi = np.zeros_like(lo)
                for k in range(radius-width, radius):
                    lo += im[xx-k, yy]
                    hi += im[xx+1+k, yy]
                return lo/width, hi/width
            xx, yy = supported(d)
            xo, yo = supported(2*d)
            for im, raw, excess in ((aa, raw_a, ex_a), (bb, raw_b, ex_b)):
                l, r = bands(im, xx, yy, d)
                raw.append(dist(r-l))
                l, r = bands(im, xo, yo, d)
                lo, ro = bands(im, xo, yo, 2*d)
                slope = ((l-lo)+(ro-r))/(2*d)
                excess.append(dist((r-l)-slope*(2*d-width)))
        ra, rb, ea, eb = [np.concatenate(v) for v in (raw_a, raw_b, ex_a, ex_b)]
        result[str(d)] = {
            'axis_crossings': int(total), 'band_supported': int(ra.size),
            'detrended_supported': int(ea.size),
            'band_coverage': round(ra.size/total, 4) if total else None,
            'detrended_coverage': round(ea.size/total, 4) if total else None,
            'band_A': stats(ra), 'band_B': stats(rb), 'band_B_minus_A': stats(rb-ra),
            'detrended_A': stats(ea), 'detrended_B': stats(eb),
            'detrended_B_minus_A': stats(eb-ea)}
    return result


def changes(a, b, mask):
    v = np.max(np.abs(a - b), axis=-1)[mask]
    result = stats(v)
    for t in (0, 1, 3, 8):
        result['fraction_gt_' + str(t)] = round(float(np.mean(v > t)), 6) if v.size else None
    return result


def region(a, b, m):
    return {'water_seam': seam(a, b, m, 1, 2), 'land_seam': seam(a, b, m, 3, 4),
            'water_multiscale': multiscale(a,b,m,1,2), 'land_multiscale': multiscale(a,b,m,3,4),
            'AB_max_channel_change': {k: changes(a, b, sel) for k, sel in {
                'mesh_water': m == 1, 'pack_water_candidate': m == 2, 'mesh_land': m == 3,
                'pack_land_candidate': m == 4, 'protected_sky_near': m == 5,
                'other_pack': m == 6, 'all_pack': np.isin(m, [2, 4, 6])}.items()}}


def self_test():
    m = np.ones((12, 16), dtype=np.uint8); m[:, 8:] = 2
    # Natural linear brightness gradient: raw step 7, artificial seam 0.
    ramp = np.broadcast_to(np.arange(16, dtype=np.float32)[None, :, None] * 7 + 20, (12, 16, 3)).copy()
    hard = ramp.copy(); hard[:, 8:] += 25
    r = seam(hard, ramp, m, 1, 2)
    assert r['supported_crossings'] == 12 and r['coverage'] == 1
    assert r['raw_A']['median'] == 32 and r['raw_B']['median'] == 7
    assert r['excess_A']['median'] == 25 and r['excess_B']['median'] == 0
    assert r['fraction_improved'] == 1
    r = seam(hard.transpose(1, 0, 2), ramp.transpose(1, 0, 2), m.T, 1, 2)
    assert r['excess_A']['p95'] == 25 and r['supported_crossings'] == 12
    r = seam(hard, ramp, m, 3, 4); assert r['excess_A']['p95'] is None
    r = seam(hard[:, 6:10], ramp[:, 6:10], m[:, 6:10], 1, 2)
    assert r['all_candidate_axis_crossings'] == 12 and r['supported_crossings'] == 0
    assert changes(ramp, ramp, m == 2)['fraction_gt_0'] == 0
    assert changes(hard, ramp, m == 2)['fraction_gt_8'] == 1
    own = 255 * np.array([[[.1,.6,1],[.6,.4,.1],[.7,.25,.7],[.7,.25,.7],[.06,.06,.06],[0,0,0],[.7,.25,.7]]])
    d2 = np.zeros_like(own); d2[0,2] = 255 * np.array([.1,.9,.3]); d2[0,6] = d2[0,2]
    d16 = np.zeros_like(own); d16[0,3] = 255 * np.array([.2,.8,.3]); d16[0,6] = d16[0,3]
    got, conflicts = masks(own, d2, d16)
    assert got.tolist() == [[1,3,2,4,5,0,6]] and conflicts == 1
    got, _ = masks(own); assert got.tolist() == [[1,3,6,6,5,0,6]]
    # Wide transition, no single hard edge: 40 code change across 32 pixels.
    x = np.arange(256, dtype=np.float32)
    natural = np.broadcast_to((30 + .4*x)[None,:,None],(12,256,3)).copy()
    wide = natural + 40*np.clip((x-112)/32,0,1)[None,:,None]
    mm = np.ones((12,256),np.uint8); mm[:,128:] = 2
    q = multiscale(wide,natural,mm,1,2)
    assert q['48']['detrended_A']['median'] > 39.9 and q['48']['detrended_B']['median'] < .0001
    assert q['4']['detrended_A']['median'] < 0.001
    assert q['48']['band_supported'] == q['48']['detrended_supported'] == 12
    assert q['48']['band_B']['median'] > 0
    qt = multiscale(wide.transpose(1,0,2),natural.transpose(1,0,2),mm.T,1,2)
    assert qt == q
    broken = mm.copy(); broken[:,95] = 0
    q = multiscale(wide,natural,broken,1,2)
    assert q['48']['band_supported'] == 0 and q['48']['band_A']['median'] is None
    assert q['4']['band_supported'] == 12
    print('PASS wide band, detrended ramp, rotated axis and missing support')
    print('PASS synthetic ramps, artificial seam, both axes, sparse masks, protection and debug decoding')


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('--a'); p.add_argument('--b'); p.add_argument('--owner')
    p.add_argument('--owner-b', help='optional second debug1; exclude owner changes and report count')
    p.add_argument('--water', help='debug2'); p.add_argument('--land', help='debug16')
    p.add_argument('--regions', help='JSON object of named [x0,y0,x1,y1] rectangles, half-open pixels')
    p.add_argument('--tolerance', type=float, default=4)
    p.add_argument('--out', help='JSON output path'); p.add_argument('--self-test', action='store_true')
    args = p.parse_args()
    if args.self_test:
        self_test(); return
    if not all([args.a, args.b, args.owner]): p.error('--a --b --owner required')
    if not 0 <= args.tolerance <= 16: p.error('tolerance must be 0..16 RGB codes')
    a, b, own = map(rgb, (args.a, args.b, args.owner))
    extra = {k: rgb(v) if v else None for k,v in [('water',args.water),('land',args.land),('owner_b',args.owner_b)]}
    if any(x.shape != a.shape for x in [b,own,*[x for x in extra.values() if x is not None]]): p.error('all images must have identical dimensions; no resizing')
    m, conflicts = masks(own, extra['water'], extra['land'], args.tolerance)
    mismatch = None
    if extra['owner_b'] is not None:
        other, _ = masks(extra['owner_b'], tolerance=args.tolerance)
        simple = m.copy(); simple[np.isin(m,[2,4,6])] = 6
        bad = simple != other; mismatch = int(bad.sum()); m[bad] = 0
    h,w = m.shape
    report = {'resolution': [w,h], 'label_counts': {str(i): int((m == i).sum()) for i in range(7)},
              'conflicting_pack_candidates': conflicts, 'owner_B_mismatch_pixels': mismatch,
              'warnings': ['Frozen aligned lossless captures required; dimensions/ownership alone do not prove alignment.',
                           'Pack material labels are candidates, not ground truth. Missing labels yield no seam score.',
                           'Excess gradient rejects local linear ramps, not all natural nonlinear shading; inspect images.',
                           'Multiscale band distances are screen-axis pixels; outer slope needs twice the radius of continuous ownership. Empty support is not a pass.',
                           'AB changes are not causally attributed; compare noLand vs default with identical settings.'],
              'regions': {'full': region(a,b,m)}}
    if mismatch: report['warnings'].append('Ownership changed; excluded these pixels. Verify camera and capture timing before interpreting scores.')
    if args.regions:
        for name, box in json.loads(Path(args.regions).read_text()).items():
            if name == 'full' or len(box) != 4 or not all(type(v) is int for v in box): p.error('invalid region '+name)
            x0,y0,x1,y1 = box
            if not (0 <= x0 < x1 <= w and 0 <= y0 < y1 <= h): p.error('out-of-bounds region '+name)
            report['regions'][name] = region(a[y0:y1,x0:x1], b[y0:y1,x0:x1], m[y0:y1,x0:x1])
    text = json.dumps(report, indent=2, allow_nan=False)
    if args.out: Path(args.out).write_text(text+'\n', encoding='utf-8')
    else: print(text)


if __name__ == '__main__':
    main()
