#!/usr/bin/env python3
"""FM2-1b truth morph: module test (TruthTest) on the working tree, then each mutation must make it fail.

Usage: python3 tools/ai/farmesh/modbench/truth_mut.py   (needs javac/java; no game jars: the bench's stand-ins)
"""
import os, re, shutil, subprocess, sys, tempfile

HERE = os.path.dirname(os.path.abspath(__file__))
REPO = os.path.abspath(os.path.join(HERE, '..', '..', '..', '..'))
DH = os.path.join(REPO, 'src', 'main', 'java', 'com', 'yourname', 'radaraddon', 'dhground')
SRC = ['DhGroundTile.java', 'DhGroundColours.java', 'DhGroundMeshMath.java', 'DhGroundRings.java', 'DhGroundCover.java', 'DhGroundSurfaceRule.java', 'DhGroundTruthApply.java',
       'client/DhGroundAtlasSlots.java', 'client/DhGroundMeshTemplates.java', 'client/DhGroundMeshColours.java', 'client/DhGroundPalette.java', 'client/DhGroundLook.java', 'client/DhGroundMeshBuild.java', 'client/DhGroundMeshBand.java',
       'client/DhGroundMeshScratch.java', 'client/DhGroundL1.java', 'client/DhGroundMeshMorph.java', 'client/DhGroundMeshWait.java', 'client/DhGroundMeshBlend.java',
       'client/DhGroundMeshTruthLay.java', 'client/DhGroundMeshLaid.java', 'DhGroundFine.java', 'DhGroundSplit.java', 'client/DhGroundMeshSplit.java']
HARNESS = ['Bench', 'TruthTest', 'SplitTest']

# (file, old, new, what it breaks)
MUTATIONS = [
    ('client/DhGroundMeshBuild.java', 'fanOld = oldCell && DhGroundMeshMath.fan(morph.was(), i, j)', 'fanOld = false', 'a cell fanned only before the correction drawn plain while it morphs (C: the start is not the old surface)'),
    ('client/DhGroundMeshBuild.java', 'z0 + (double) j * c, was.h[k] - h[k]);', 'z0 + (double) j * c, h[k] - was.h[k]);', 'dh the wrong way (C)'),
    ('client/DhGroundMeshBuild.java', 'return (h[a] + h[e]) / 2;', 'return (h[a] + h[b] + h[d] + h[e]) / 4;', 'a plain cell\'s middle off its diagonal (C)'),
    ('client/DhGroundMeshBuild.java', '!(hw != null && (hw[a] < face', '!(false && (hw[a] < face', 'water only where the new drawing has it (F)'),
    ('client/DhGroundMeshBuild.java', 'if (oldCell && s < 1) {', 'if (false) {', 'lights not stepped (E)'),
    ('client/DhGroundMeshBuild.java', 'fadeArrival = was == null ? arrival : morph.arrival();', 'fadeArrival = arrival;', 'a morph timed by the first arrival (G)'),
    ('client/DhGroundMeshTruthLay.java', '				if (st[1]) continue;\n', '', 'a column laid into the tiles not busy only (B: two values for one place)'),
    ('client/DhGroundMeshTruthLay.java', 'if (i < -1 || i > n + 1) continue;', 'if (i < -1 || i > n) continue;', 'tiles() without the ring (A)'),
    ('client/DhGroundMeshBlend.java', 'return Math.max(MIN, Math.min(MAX, (most + 7) / 8));', 'return MIN;', 'blends always 8 steps (H: steps over 8/255)'),
    ('client/DhGroundMeshMorph.java', 'return s == UNSET ? DhGroundMeshBuild.FADE_NEW : s;', 'return s;', 'no FADE_NEW before the live time (G)'),
    ('client/DhGroundMeshMorph.java', 'return dh > 0 && x >= x0', 'return dh > 1e9 && x >= x0', 'lowerings morph in the loaded area too (J: the mesh over the world\'s blocks)'),
    ('client/DhGroundMeshBuild.java', 'if (was != null) dm = morph.dh(', 'if (false) dm = morph.dh(', 'a cell middle not held in the loaded area (J)'),
]


def stage(root, mutate=None, test='TruthTest'):
    out = os.path.join(root, 'out')
    os.makedirs(out)
    files = []
    for d in ('stub', 'old', 'h'):
        for dp, _, fs in os.walk(os.path.join(HERE, d)):
            for f in fs:
                if not f.endswith('.java.txt'):
                    continue
                if d == 'h' and f[:-9] not in HARNESS:
                    continue
                rel = os.path.relpath(os.path.join(dp, f), HERE)[:-4]
                dst = os.path.join(root, rel)
                os.makedirs(os.path.dirname(dst), exist_ok=True)
                shutil.copy(os.path.join(dp, f), dst)
                files.append(dst)
    for s in SRC:
        dst = os.path.join(root, 'src', s)
        os.makedirs(os.path.dirname(dst), exist_ok=True)
        text = open(os.path.join(DH, s), encoding='utf-8').read()
        if mutate and mutate[0] == s:
            if text.count(mutate[1]) != 1:
                raise SystemExit('mutation does not apply once: ' + mutate[3])
            text = text.replace(mutate[1], mutate[2])
        open(dst, 'w', encoding='utf-8').write(text)
        files.append(dst)
    r = subprocess.run(['javac', '-nowarn', '-d', out] + files, capture_output=True, text=True)
    if r.returncode != 0:
        return None, r.stderr
    r = subprocess.run(['java', '-cp', out, 'com.yourname.radaraddon.dhground.client.' + test], capture_output=True, text=True)
    return r.returncode, r.stdout


SPLIT_MUTATIONS = [
    ('client/DhGroundMeshSplit.java', 'if (tiles != null) {', 'if (false) {', "a neighbour's own flag not taken for a ring cell (B/E: the shared edge differs)"),
    ('client/DhGroundMeshSplit.java', 'return SAMPLE;\n\t}', 'return DIAGONAL;\n\t}', 'every place on a diagonal (A: not at its sample)'),
    ('client/DhGroundMeshSplit.java', 'return split || fan ? SAMPLE : DIAGONAL;', 'return SAMPLE;', "a non-split cell's fan centre at its middle sample (A/C: its v7 surface moved)"),
    ('client/DhGroundMeshBuild.java', 'int mask = DhGroundMeshSplit.mask(packed), subNew', 'int mask = 0, subNew', 'the edge middles left out of the template (B: a T-vertex)'),
    ('client/DhGroundMeshBuild.java', 'int subs = subNew | subOld;', 'int subs = subNew & subOld;', 'sub-cells fanned on one side only not fanned while morphing (F)'),
    ('DhGroundFine.java', 'return split(i, j) || split(i, j - 1);', 'return split(i, j);', 'an edge middle only on its own cell (H: the two sides disagree)'),
]


def main():
    for test in ('TruthTest', 'SplitTest'):
        with tempfile.TemporaryDirectory() as t:
            code, out = stage(os.path.join(t, 'base'), None, test)
            print(out.strip())
            if code != 0:
                print('MUT: the unmutated sources fail (%s)' % test)
                return 1
    caught = 0
    for m in MUTATIONS + [(a, b, c, d) for a, b, c, d in SPLIT_MUTATIONS]:
        test = 'SplitTest' if m in SPLIT_MUTATIONS else 'TruthTest'
        with tempfile.TemporaryDirectory() as t:
            code, out = stage(os.path.join(t, 'm'), m, test)
            ok = code is not None and code != 0
            caught += ok
            fails = [l for l in (out or '').splitlines() if l.startswith('FAIL')]
            print(('caught   ' if ok else 'MISSED   ') + m[3] + ('' if code is not None else ' (did not compile)') + (': ' + fails[0][5:60] if fails else ''))
    total = len(MUTATIONS) + len(SPLIT_MUTATIONS)
    print('MUT %d of %d mutations caught' % (caught, total))
    return 0 if caught == total else 1


if __name__ == '__main__':
    sys.exit(main())
