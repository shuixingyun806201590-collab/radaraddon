#!/usr/bin/env python3
"""11-09 (user: every ground AI - /radar_gv3 spawn and TAOV's own /cai spawn - stood still). A static hold (VsPhysics.setStatic(ship,
true): campaign shells, aces, heli pilots, the arena, activities) is keyed by ship id, and while it is held neither the force path nor
QoS clears static (ShipQosManager.mayClearStatic). TAOV hands a pooled hull's id to the next AI it spawns, so a hull pooled under a hold
froze that next vehicle. VsPhysics.releaseHoldOnPool lets the hold go when AIPool.discard returns (MixinAIPoolArenaKeep).

Runs the real VsPhysics.setStatic / isStaticHeld / releaseHoldOnPool and ShipQosManager.mayClearStatic (method text from the source)
against stubs; checks the mixin's discard RETURN hook calls releaseHoldOnPool. Mutants must fail. Needs only a JDK.
"""
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
J = ROOT / 'src/main/java/com/yourname/radaraddon'
VSP = J / 'vs2/VsPhysics.java'
QOS = J / 'vs2/ShipQosManager.java'
MIX = J / 'mixin/taov/MixinAIPoolArenaKeep.java'


def method(src, sig):
    i = src.find(sig)
    if i < 0:
        sys.exit('method not found: ' + sig)
    k = src.find('{', i)
    depth = 0
    for n in range(k, len(src)):
        if src[n] == '{':
            depth += 1
        elif src[n] == '}':
            depth -= 1
            if depth == 0:
                return src[i:n + 1]


STUBS = {
    'com/yourname/radaraddon/RadarAddonMod.java': '''package com.yourname.radaraddon;
public class RadarAddonMod { public static final Log LOGGER = new Log(); public static class Log { public final java.util.List<String> lines = new java.util.ArrayList<>(); public void info(String f, Object... a) { lines.add(f); } } }''',
    'com/yourname/radaraddon/vs2/Ship.java': 'package com.yourname.radaraddon.vs2; public class Ship { public final long id; public boolean isStatic; public Ship(long id) { this.id = id; } }',
}

HARNESS = r'''package com.yourname.radaraddon.vs2;
public class PoolHoldHarness {
  static int checks; static void check(boolean ok, String w) { checks++; if (!ok) throw new AssertionError(w); }
  public static void main(String[] a) {
    Ship hull = new Ship(8);
    VsPhysics.setStatic(hull, true);   // a campaign shell / ace / heli hold
    check(VsPhysics.isStaticHeld(8) && !ShipQosManager.mayClearStatic(8), "held: nothing may clear its static");
    // TAOV pools the hull and spawns the next AI on id 8: before 11-09 the hold stayed and the new vehicle never moved
    check(VsPhysics.releaseHoldOnPool(8), "the pool return lets the hold go");
    check(!VsPhysics.isStaticHeld(8) && ShipQosManager.mayClearStatic(8), "the next AI on id 8 may be woken by its own forces");
    check(hull.isStatic, "the ship's own static flag is left to TAOV / VS");
    check(!VsPhysics.releaseHoldOnPool(8) && !VsPhysics.releaseHoldOnPool(0) && !VsPhysics.releaseHoldOnPool(-3), "no hold: nothing done");
    check(com.yourname.radaraddon.RadarAddonMod.LOGGER.lines.size() == 1, "logged once, for the hull that was held");
    Ship other = new Ship(9); VsPhysics.setStatic(other, true); VsPhysics.releaseHoldOnPool(8);
    check(VsPhysics.isStaticHeld(9), "another ship's hold is untouched");
    VsPhysics.setStatic(other, false); check(!VsPhysics.isStaticHeld(9), "an owner still lets go as before");
    System.out.println("pool static hold checks=" + checks + " PASS");
  }
}
'''


def build(tmp, vsp, qos):
    src = Path(tmp) / 'src'
    if src.exists():
        shutil.rmtree(src)
    for rel, body in STUBS.items():
        p = src / rel
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(body, encoding='utf-8')
    d = src / 'com/yourname/radaraddon/vs2'
    vbody = '\n'.join(method(vsp, s) for s in ('public static boolean setStatic(', 'public static boolean isStaticHeld(long shipId)', 'public static boolean releaseHoldOnPool(long shipId)'))
    vbody = vbody.replace('@Nullable ', '')
    (d / 'VsPhysics.java').write_text('package com.yourname.radaraddon.vs2;\nimport java.util.*; import java.util.concurrent.ConcurrentHashMap;\npublic final class VsPhysics {\n'
        '  private static final Set<Long> STATIC_HOLDS = ConcurrentHashMap.newKeySet();\n'
        '  static long shipId(Object s) { return s instanceof Ship sh ? sh.id : 0L; }\n'
        '  static boolean applyStatic(Object s, boolean v) { ((Ship) s).isStatic = v; return true; }\n' + vbody + '\n}\n', encoding='utf-8')
    qbody = method(qos, 'public static boolean mayClearStatic(long shipId)')
    (d / 'ShipQosManager.java').write_text('package com.yourname.radaraddon.vs2;\nimport java.util.*;\npublic final class ShipQosManager {\n'
        '  public enum FreezeReason { IDLE, MANUAL, INVALID }\n  static final Set<Long> INVALID = new HashSet<>(); static final Map<Long, FreezeReason> REASONS = new HashMap<>();\n' + qbody + '\n}\n', encoding='utf-8')
    (d / 'PoolHoldHarness.java').write_text(HARNESS, encoding='utf-8')
    out = Path(tmp) / 'out'
    if out.exists():
        shutil.rmtree(out)
    r = subprocess.run(['javac', '-Xmaxerrs', '100000', '-encoding', 'UTF-8', '-d', str(out)] + [str(f) for f in src.rglob('*.java')], capture_output=True, text=True)
    if r.returncode:
        return 'COMPILE ' + '\n'.join(x for x in (r.stdout + r.stderr).splitlines() if not x.startswith('Picked up'))[:2000]
    r = subprocess.run(['java', '-cp', str(out), 'com.yourname.radaraddon.vs2.PoolHoldHarness'], capture_output=True, text=True)
    return None if r.returncode == 0 else 'FAIL ' + ' | '.join(x for x in (r.stdout + r.stderr).splitlines() if x.strip() and not x.startswith('Picked up'))[:500]


def hook_ok(mix):
    m = re.search(r'@Inject\(method = "discard", at = @At\("RETURN"\), remap = false\)\s*private void ([\w$]+)\(long id, CallbackInfo ci\) \{', mix)
    if not m:
        return 'no discard RETURN hook'
    body = method(mix, 'private void ' + m.group(1) + '(long id, CallbackInfo ci)')
    if '"com.yourname.radaraddon.vs2.VsPhysics"' not in body or 'getMethod("releaseHoldOnPool", long.class)' not in body or 'radarStatic$pooled.invoke(null, id);' not in body:
        return 'the discard RETURN hook does not release the static hold'
    return None


def main():
    vsp, qos, mix = VSP.read_text(encoding='utf-8'), QOS.read_text(encoding='utf-8'), MIX.read_text(encoding='utf-8')
    with tempfile.TemporaryDirectory() as tmp:
        bad = build(tmp, vsp, qos) or hook_ok(mix)
        if bad:
            print(bad)
            sys.exit(1)
        print('real sources: PASS')
        survived = []
        mutants = {
            'release-does-nothing': ('vsp', 'if (shipId <= 0L || !STATIC_HOLDS.remove(shipId)) return false;', 'if (true) return false;'),
            'release-clears-all': ('vsp', 'if (shipId <= 0L || !STATIC_HOLDS.remove(shipId)) return false;', 'if (shipId <= 0L || STATIC_HOLDS.isEmpty()) return false; STATIC_HOLDS.clear();'),
            'hook-not-wired': ('mix', 'radarStatic$pooled.invoke(null, id);', ''),
        }
        for name, (which, old, new) in mutants.items():
            text = {'vsp': vsp, 'mix': mix}[which]
            if old not in text:
                survived.append(name + ' (anchor missing)')
                continue
            m = text.replace(old, new, 1)
            res = build(tmp, m, qos) if which == 'vsp' else hook_ok(m)
            if res is None or res.startswith('COMPILE'):
                survived.append(name)
            else:
                print('mutant', name, 'killed')
        if survived:
            print('SURVIVED', survived)
            sys.exit(1)
        print('all mutants killed')


if __name__ == '__main__':
    main()
