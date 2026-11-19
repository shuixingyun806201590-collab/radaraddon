"""ROT-2b: the game's placement rules (GiantRules.java) must say exactly what the art script's check_build says.

Builds the art examples (A/B/C, B standalone / TAOV, the invalid examples) plus seeded random mutations of them (a block
removed, moved, swapped for another kind, world blocks added), runs both rule sets on the same cells and compares the
errors and warnings as sorted lists (message order follows map order, which differs).  Java side: javac of GiantCell /
GiantRuleResult / GiantRules (no Minecraft types) + a small harness, so it runs without Gradle.

Usage: python3 -I -X utf8 tools/ai/rotary/giant_rules_check.py [--cases 400]
"""
import sys, random, subprocess, tempfile, shutil
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
sys.path.insert(0, str(ROOT / 'art/cbc_rotary_cannon_20261117'))
import build_giant_kit as K          # noqa: E402

SRC = ROOT / 'src/main/java/com/yourname/radaraddon/cannon/giant'
HARNESS = r'''
import com.yourname.radaraddon.cannon.giant.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

public class RulesHarness {
    public static void main(String[] a) throws Exception {
        BufferedReader in = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
        PrintStream out = new PrintStream(System.out, true, "UTF-8");
        Map<GiantCell, String> at = GiantRules.map(), w = GiantRules.map();
        for (String line; (line = in.readLine()) != null; ) {
            if (line.equals("END")) {
                GiantRuleResult r = GiantRules.check(at, w);
                for (String e : r.errors()) out.println("E\t" + e);
                for (String e : r.warnings()) out.println("W\t" + e);
                out.println("END");
                at = GiantRules.map(); w = GiantRules.map();
                continue;
            }
            String[] p = line.split(" ");
            GiantCell c = new GiantCell(Integer.parseInt(p[2]), Integer.parseInt(p[3]), Integer.parseInt(p[4]));
            (p[0].equals("B") ? at : w).put(c, p[1]);
        }
    }
}
'''


def cases(n, seed=1117):
    B = K.BUILDS[1]
    base = list(K.BUILDS) + [
        dict(B, blocks=[x for x in B['blocks'] if x[0] != 'mount_adapter'], world=[('shaft', cx, cy, K.RL) for cx, cy in K.CORNERS]),
        dict(B, world=B['world'] + [('taov_companion', -1, K.MOUNT_CY, 2)])]
    out = [(b['blocks'], b['world']) for b in base]
    bad = K.build('X', 'x', [(1, 0), (0, -1), (1, 1)], 2, 'barrel_wide', motors=(), feeder=(-2, 1, 2))
    bad['blocks'] = ([x for x in bad['blocks'] if x[:4] not in (('receiver_casing', 0, 1, 3), ('receiver_casing', 0, 1, 1))]
                     + [('power_input', 0, 1, 1), ('barrel_wide', 2, 0, -1), ('barrel_thin', 0, -1, -2), ('feeder', 0, 2, 1),
                        ('magazine', 1, 1, -3), ('mount_adapter', 1, K.ADAPTER_CY, 2)])
    side = [(2, 0, 2), (2, 0, 3), (2, 0, 4)] + [(x, y, z) for x in (-1, 0, 1) for y in (-1, 0) for z in (K.RL, K.RL + 1)]
    sb = K.build('S', 's', list(K.SLOTS), 2, 'barrel_wide', motors=((1, 1), (-1, 1)), feeder=(2, 0, 1), magazine=side)       # side feeder, magazine behind
    sm = K.build('M', 'm', list(K.SLOTS), 2, 'barrel_wide', motors=K.CORNERS, feeder=(-2, 0, 1),
                 magazine=[(-2, 0, 2), (-2, 0, 3), (-2, 0, 4), (-1, 0, 4), (-1, 1, 4), (0, 1, 4), (1, 1, 4)], adapter=2, use='mount')
    out += [(sb['blocks'], sb['world']), (sm['blocks'], sm['world']),
            (sb['blocks'] + [('magazine', 1, 1, K.RL)], sb['world'][1:]),                       # a box where a shaft should go
            (sb['blocks'] + [('magazine', 0, 0, K.RL + 3)], sb['world']),                       # a box behind, not connected
            (sb['blocks'] + [('magazine', 0, 1, -1)], sb['world'])]                             # in front: still in the 3x3
    out += [(bad['blocks'], [('shaft', 0, 0, K.RL)]), (K.BUILDS[0]['blocks'], []),
            (B['blocks'], [('cbc_mount', 0, K.MOUNT_CY + 1, 2), ('taov_companion', 2, K.MOUNT_CY, 2), ('shaft', 1, 1, K.RL)])]
    kinds = ['receiver_casing', 'power_input', 'spine', 'clamp_spine', 'barrel_thin', 'barrel_wide', 'barrel_large', 'feeder',
             'magazine', 'mount_adapter']
    rnd = random.Random(seed)
    while len(out) < n:
        blocks, world = (list(x) for x in rnd.choice(out[:11]))
        for _ in range(rnd.randint(1, 4)):
            op = rnd.random()
            if op < .3 and blocks:
                blocks.pop(rnd.randrange(len(blocks)))
            elif op < .55 and blocks:
                i = rnd.randrange(len(blocks))
                t, cx, cy, z = blocks[i]
                blocks[i] = (rnd.choice(kinds), cx, cy, z)
            elif op < .8:
                cell = (rnd.randint(-3, 3), rnd.randint(-5, 4), rnd.randint(-7, 5))
                blocks = [x for x in blocks if x[1:] != cell] + [(rnd.choice(kinds), *cell)]
            else:
                cell = (rnd.randint(-2, 2), rnd.randint(-5, 2), rnd.randint(-1, 5))
                world = [x for x in world if x[1:] != cell] + [(rnd.choice(['shaft', 'cbc_mount', 'taov_companion']), *cell)]
        cells = {}
        for x in blocks:                                    # one block per cell (later wins, like the world)
            cells[x[1:]] = x
        wc = {x[1:]: x for x in world if x[1:] not in cells}
        out.append((list(cells.values()), list(wc.values())))
    return out


def main():
    n = int(sys.argv[sys.argv.index('--cases') + 1]) if '--cases' in sys.argv else 400
    todo = cases(n)
    tmp = Path(tempfile.mkdtemp(prefix='giant_rules_'))
    try:
        (tmp / 'RulesHarness.java').write_text(HARNESS)
        srcs = [str(SRC / f) for f in ('GiantCell.java', 'GiantRuleResult.java', 'GiantRules.java')] + [str(tmp / 'RulesHarness.java')]
        subprocess.run(['javac', '-encoding', 'UTF-8', '-d', str(tmp / 'out')] + srcs, check=True)
        feed = ''.join(''.join(f'B {t} {cx} {cy} {z}\n' for t, cx, cy, z in b) + ''.join(f'W {t} {cx} {cy} {z}\n' for t, cx, cy, z in w)
                       + 'END\n' for b, w in todo)
        res = subprocess.run(['java', '-cp', str(tmp / 'out'), 'RulesHarness'], input=feed.encode('utf-8'), capture_output=True, check=True)
        java = [blk for blk in res.stdout.decode('utf-8').split('END\n')][:len(todo)]
    finally:
        shutil.rmtree(tmp, ignore_errors=True)
    bad = 0
    for i, ((b, w), jt) in enumerate(zip(todo, java)):
        pe, pw = K.check_build(b, w)
        je = [l[2:] for l in jt.splitlines() if l.startswith('E\t')]
        jw = [l[2:] for l in jt.splitlines() if l.startswith('W\t')]
        if sorted(pe) != sorted(je) or sorted(pw) != sorted(jw):
            bad += 1
            if bad <= 5:
                print(f'case {i}: python errors {sorted(pe)} warnings {sorted(pw)}\n        java   errors {sorted(je)} warnings {sorted(jw)}')
    ok_cases = sum(1 for b, w in todo if not K.check_build(b, w)[0])
    print(f'giant rules: {len(todo)} cases ({ok_cases} valid builds), {bad} differ')
    sys.exit(1 if bad else 0)


if __name__ == '__main__':
    main()
