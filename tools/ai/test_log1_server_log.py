"""LOG-1 (server logs 10-30): VS "Collision box is too big", client classes on the dedicated server, industry ticket strip.

Card: docs/ai/tasks/2026-10-30-log1-server-log-errors.md

1. Compiles the real vs2/VsEntityQueryBox.java with javac --release 17 and runs the boxes from the logs through it (mixed shipyard/world
   corners, 2800-3400 block world boxes, the 800-block tiles VS2ReflectionHelper cuts big boxes into). Three source mutants must fail.
2. Source contracts: VS2ReflectionHelper delegates to VsEntityQueryBox; campaign hands TAOV only players with a world position;
   IndustryOps reads the distance manager from ChunkMap and the SRG names the rest of the mod uses; server-loaded classes (outside client
   folders, client mixins, Dist.CLIENT classes and a short reviewed list) never name Minecraft / PoseStack / RenderType; the server preload
   list holds no client-only class. Each contract is also run against a broken copy and must fail.

Usage: python tools/ai/test_log1_server_log.py
"""
import json
import os
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / 'src/main/java/com/yourname/radaraddon'
BOX = SRC / 'vs2/VsEntityQueryBox.java'

FAILS = []


def check(cond, msg):
    if not cond:
        FAILS.append(msg)
        print('FAIL', msg)
    return cond


def tool(name):
    env = os.environ.get('RADAR_JAVAC')
    suffix = '.exe' if os.name == 'nt' else ''
    if env:
        p = Path(env)
        return str(p if name == 'javac' else p.with_name(name + suffix))
    home = os.environ.get('JAVA_HOME')
    if home and (Path(home) / 'bin' / (name + suffix)).is_file():
        return str(Path(home) / 'bin' / (name + suffix))
    found = shutil.which(name)
    if not found:
        raise SystemExit('no ' + name + ' on PATH; set JAVA_HOME or RADAR_JAVAC')
    return found


def tile_size():
    text = (SRC / 'vs2/VS2ReflectionHelper.java').read_text(encoding='utf-8')
    m = re.search(r'VS_GET_ENTITIES_TILE\s*=\s*([0-9.]+)', text)
    return float(m.group(1))


HARNESS = r'''
package harness;
import com.yourname.radaraddon.vs2.VsEntityQueryBox;
public class TestQueryBox {
  static int fails;
  static void is(boolean want, boolean got, String msg) {
    if (want != got) { fails++; System.out.println("FAIL " + msg + " want=" + want + " got=" + got); }
  }
  static boolean mixed(double[] b) { return VsEntityQueryBox.mixesShipyardAndWorld(b[0], b[2], b[3], b[5]); }
  static boolean big(double[] b) { return VsEntityQueryBox.tooBig(b[0], b[1], b[2], b[3], b[4], b[5]); }
  public static void main(String[] a) {
    double tile = Double.parseDouble(a[0]);
    // Class A from the logs: X corner in the shipyard, Z corner in the shipyard, the other corner the hull's world point.
    double[] logA = {-2.6761204625E7, 78.364, -4501.80, 1049.548, 105.175, 1.2290052625E7};
    is(true, mixed(logA), "log A mixed");
    is(true, big(logA), "log A too big");
    double[] xOnly = {-2.79E7, 70, 300, 1200, 110, 900};          // x corner in the yard, z in the world
    is(true, mixed(xOnly), "x-only yard corner mixed");
    double[] zOnly = {100, 16, -50, 300, 400, 1.2290050E7};   // only the max corner's z in the yard
    is(true, mixed(zOnly), "z-only yard corner mixed");
    // The same seat expressed in one frame: harmless small boxes.
    double[] yard = {-2.6761204625E7, 103.3, 1.229005E7, -2.6761203E7, 105.2, 1.2290052E7};
    is(false, mixed(yard), "all-shipyard box not mixed");
    is(false, big(yard), "small shipyard box fine");
    double[] yardNearX0 = {-20, 60, 1.2290E7, 30, 90, 1.22901E7};  // a claim at x index 0: small x, shipyard z
    is(false, mixed(yardNearX0), "shipyard box near x=0 not mixed");
    double[] world = {1040, 70, -4510, 1060, 90, -4490};
    is(false, mixed(world), "world box not mixed");
    is(false, big(world), "small world box fine");
    // Class B: y 0..300, 2800-3400 a side.
    double[][] logB = {{4236, 0, -6072, 7036, 300, -3272}, {-6965, 0, -2090, -3565, 300, 1310}, {-1327, 0, -1929, 2067, 300, 1465}};
    for (double[] b : logB) {
      is(false, mixed(b), "log B not mixed");
      is(true, big(b), "log B too big");
      // VS2ReflectionHelper.forEachVsSafeTile cuts it into tile-sized pieces: every piece must pass VS.
      int n = 0;
      for (double x = b[0]; x < b[3]; x += tile) for (double z = b[2]; z < b[5]; z += tile) {
        double[] t = {x, b[1], z, Math.min(x + tile, b[3]), b[4], Math.min(z + tile, b[5])};
        n++;
        if (big(t)) { fails++; System.out.println("FAIL tile too big " + java.util.Arrays.toString(t)); }
      }
      if (n < 9) { fails++; System.out.println("FAIL tile count " + n); }
    }
    // Edges.
    is(false, big(new double[]{0, 0, 0, 900, 900, 900}), "900 a side passes");
    is(true, big(new double[]{0, 0, 0, 900.5, 10, 10}), "x over 900");
    is(true, big(new double[]{0, -500, 0, 10, 401, 10}), "y over 900");
    is(true, big(new double[]{0, 0, 0, 10, 10, 901}), "z over 900");
    is(true, mixed(new double[]{Double.NaN, 0, 0, 1, 1, 1}), "NaN bound");
    is(true, VsEntityQueryBox.shipyardPoint(-2.7E7, 5), "yard point");
    is(true, VsEntityQueryBox.shipyardPoint(150000, 0), "past the yard edge");
    is(false, VsEntityQueryBox.shipyardPoint(99999, -99999), "world point");
    if (!(tile < VsEntityQueryBox.MAX_SPAN)) { fails++; System.out.println("FAIL tile " + tile + " not under MAX_SPAN"); }
    if (fails != 0) { System.out.println("FAIL count=" + fails); System.exit(1); }
    System.out.println("PASS query box");
  }
}
'''


def run_box(src_text, label):
    work = Path(tempfile.mkdtemp(prefix='log1_'))
    try:
        pkg = work / 'com/yourname/radaraddon/vs2'
        pkg.mkdir(parents=True)
        (pkg / 'VsEntityQueryBox.java').write_text(src_text, encoding='utf-8')
        (work / 'harness').mkdir()
        (work / 'harness/TestQueryBox.java').write_text(HARNESS, encoding='utf-8')
        r = subprocess.run([tool('javac'), '--release', '17', '-encoding', 'UTF-8', '-d', str(work),
                            str(pkg / 'VsEntityQueryBox.java'), str(work / 'harness/TestQueryBox.java')],
                           capture_output=True, text=True)
        if r.returncode != 0:
            return False, 'COMPILE ' + label + '\n' + r.stdout + r.stderr
        p = subprocess.run([tool('java'), '-cp', str(work), 'harness.TestQueryBox', str(tile_size())], capture_output=True, text=True)
        return p.returncode == 0, p.stdout + p.stderr
    finally:
        shutil.rmtree(work, ignore_errors=True)


def strip_comments(text):
    text = re.sub(r'/\*.*?\*/', '', text, flags=re.S)
    return re.sub(r'//[^\n]*', '', text)


# ---- contracts (each takes source text, returns list of problems) ----

def helper_contract(text):
    out = []
    for name, call in (('aabbMixesShipyardAndWorld', 'VsEntityQueryBox.mixesShipyardAndWorld('),
                       ('aabbTooBigForVsGetEntities', 'VsEntityQueryBox.tooBig(')):
        i = text.find('public static boolean ' + name + '(AABB box)')
        body = text[i:text.find('\n    }', i)] if i >= 0 else ''
        if call not in body:
            out.append(name + ' does not delegate to ' + call)
    if 'forEachVsSafeTile' not in text or 'aabbMixesShipyardAndWorld(box)) return;' not in text:
        out.append('forEachVsSafeTile no longer skips mixed boxes')
    return out


def native_targets_contract(text):
    i = text.find('public static java.util.List<Object> nativeTargets(')
    body = text[i:text.find('\n    }', i)] if i >= 0 else ''
    out = []
    if not body:
        return ['nativeTargets missing']
    if 'CampaignIntel.inWorld(p.position())' not in body:
        out.append('focus player handed to TAOV without a world-position check')
    # The helicopter's prey is a person on foot (CampaignIntel.person excludes anyone aboard a VS vehicle): world position already.
    if 'personFocus(l,hunter)' not in body or 'CampaignIntel.person(' not in (SRC / 'campaign/CampaignBodies.java').read_text(encoding='utf-8'):
        out.append('helicopter prey no longer limited to people on foot')
    return out


def industry_contract(text, activity, census):
    out = []
    code = strip_comments(text)
    if 'findField(ServerChunkCache.class' in code:
        out.append('looks up distanceManager on ServerChunkCache (field lives on ChunkMap)')
    if 'chunkMap.getDistanceManager()' not in code:
        out.append('distance manager not read from ChunkMap')
    tick = re.search(r'"(f_\d+_)"\s*,\s*"tickets"', code)
    if not tick or tick.group(1) not in activity:
        out.append('tickets SRG name missing or differs from ActivityLiveRestore')
    rem = re.search(r'"(m_\d+_)"\s*,\s*"removeTicket"', code)
    if not rem or ('"' + rem.group(1) + '(JLnet/minecraft/server/level/Ticket;)V"') not in census:
        out.append('removeTicket SRG name missing or differs from MixinDistanceManagerCensus')
    if 'getGenericType()' not in code:
        out.append('no generic-type fallback for the ticket map')
    if 'ticketReflectFailed = true' not in code:
        out.append('failure no longer disables the strip once')
    return out


CLIENT_TYPES = re.compile(r'net\.minecraft\.client\.Minecraft\b|\bMinecraft\.getInstance\b|\bPoseStack\b|\bRenderType\b')
CLASS_CLIENT = re.compile(r'@OnlyIn\(\s*Dist\.CLIENT\s*\)\s*(?:@[\w.]+(?:\([^)]*\))?\s*)*public\s+(?:final\s+|abstract\s+)*(?:class|interface|enum|record)'
                          r'|@Mod\.EventBusSubscriber\([^)]*value\s*=\s*Dist\.CLIENT')
# Reviewed: client-only by use, kept outside a client folder.
REVIEWED = {
    'carrier/CarrierMocapStudio.java': 'mocap studio state, only CarrierMocapStudioRenderer (client) touches it',
    'munitions/big_cannon/NavalShellTrail.java': 'NavalShellTrailGate reflects into it on the client only; not preloaded',
    'wingman/LoyalWingmanEntity.java': 'PoseStack only on an @OnlyIn(Dist.CLIENT) method',
    'crane/rig/CranePartEntity.java': 'PoseStack only on the @OnlyIn(Dist.CLIENT) applyLocalTransforms (RIG-0, as the wingman)',
    'transition/rail/RailCarriageEntity.java': 'PoseStack only on the @OnlyIn(Dist.CLIENT) applyLocalTransforms (CVBG RAIL-1, as the crane part)',
}


def client_mixins():
    d = json.loads((ROOT / 'src/main/resources/mixins.radaraddon.json').read_text(encoding='utf-8'))
    return {'mixin/' + m.replace('.', '/') + '.java' for m in d.get('client', [])}, d


def server_client_refs(files):
    """files: {relpath: text}. Server-loaded files that name a client type."""
    cm, _ = client_mixins()
    bad = []
    for rel, text in files.items():
        parts = rel.split('/')
        if 'client' in parts[:-1] or rel in cm or rel in REVIEWED:
            continue
        name = parts[-1][:-5]
        if name.endswith(('Renderer', 'Render')) or name.endswith('Client'):
            continue
        code = strip_comments(text)
        if not CLIENT_TYPES.search(code):
            continue
        if CLASS_CLIENT.search(code):
            continue
        bad.append(rel)
    return sorted(bad)


def preload_list(mod_text):
    names = []
    for block in re.findall(r'String\[\]\s+\w+\s*=\s*\{(.*?)\};', mod_text, flags=re.S):
        names += re.findall(r'"(com\.yourname\.radaraddon\.[\w.]+)"', strip_comments(block))
    return names


def preload_contract(mod_text, files):
    out = []
    names = preload_list(mod_text)
    if len(names) < 50:
        out.append('preload list not found (%d)' % len(names))
    for n in names:
        rel = n[len('com.yourname.radaraddon.'):].replace('.', '/') + '.java'
        if rel in REVIEWED:
            out.append('client-only class preloaded on the server: ' + n)
            continue
        text = files.get(rel)
        if text is not None and CLIENT_TYPES.search(strip_comments(text)) and not CLASS_CLIENT.search(strip_comments(text)):
            out.append('preloaded class names a client type: ' + n)
    return out


def main():
    # 1. javac harness + mutants
    box = BOX.read_text(encoding='utf-8')
    ok, log = run_box(box, 'real')
    print(log.strip())
    check(ok, 'VsEntityQueryBox harness')
    mutants = {
        'mixed uses ==': box.replace('shipyardPoint(minX, minZ) != shipyardPoint(maxX, maxZ)', 'shipyardPoint(minX, minZ) == shipyardPoint(maxX, maxZ)'),
        'no y span': box.replace(' || maxY - minY > MAX_SPAN', ''),
        'edge 1e8': box.replace('SHIPYARD_EDGE = 100_000.0', 'SHIPYARD_EDGE = 100_000_000.0'),
        'corners only': box.replace('        return Math.abs(maxX - minX) >= SHIPYARD_EDGE || Math.abs(maxZ - minZ) >= SHIPYARD_EDGE;', '        return false;'),
    }
    for label, text in mutants.items():
        check(text != box, 'mutant applies: ' + label)
        mok, _ = run_box(text, label)
        check(not mok, 'mutant caught: ' + label)

    # 2. contracts
    helper = (SRC / 'vs2/VS2ReflectionHelper.java').read_text(encoding='utf-8')
    probs = helper_contract(helper)
    check(not probs, 'VS2ReflectionHelper: ' + '; '.join(probs))
    check(helper_contract(helper.replace('VsEntityQueryBox.tooBig(', 'Math.max(')), 'mutant: helper not delegating is caught')

    bodies = (SRC / 'campaign/CampaignBodies.java').read_text(encoding='utf-8')
    probs = native_targets_contract(bodies)
    check(not probs, 'CampaignBodies.nativeTargets: ' + '; '.join(probs))
    check(native_targets_contract(bodies.replace('||!CampaignIntel.inWorld(p.position())', '')), 'mutant: seated player handed to TAOV is caught')
    intel = (SRC / 'campaign/CampaignIntel.java').read_text(encoding='utf-8')
    check('SHIPYARD_EDGE=27_000_000' in intel and 'static boolean inWorld(Vec3 v)' in intel, 'CampaignIntel.inWorld still the shipyard test')

    ind = (SRC / 'industry/IndustryOps.java').read_text(encoding='utf-8')
    act = (SRC / 'activity/ActivityLiveRestore.java').read_text(encoding='utf-8')
    cen = (SRC / 'mixin/perf/MixinDistanceManagerCensus.java').read_text(encoding='utf-8')
    probs = industry_contract(ind, act, cen)
    check(not probs, 'IndustryOps: ' + '; '.join(probs))
    old = ind.replace('level.getChunkSource().chunkMap.getDistanceManager()',
                      '(DistanceManager) ObfuscationReflectionHelper.findField(ServerChunkCache.class, "distanceManager").get(level.getChunkSource())')
    check(industry_contract(old, act, cen), 'mutant: old ServerChunkCache lookup is caught')
    check(industry_contract(ind.replace('"f_140773_"', '"f_999999_"'), act, cen), 'mutant: wrong tickets SRG is caught')

    files = {str(p.relative_to(SRC)).replace(os.sep, '/'): p.read_text(encoding='utf-8') for p in SRC.rglob('*.java')}
    bad = server_client_refs(files)
    check(not bad, 'server-loaded classes naming Minecraft/PoseStack/RenderType: ' + ', '.join(bad))
    for rel in REVIEWED:
        check(rel in files and CLIENT_TYPES.search(strip_comments(files[rel])), 'reviewed entry still needed: ' + rel)
    mutated = dict(files)
    mutated['aam/RackVisualShift.java'] += '\nclass X { void f() { net.minecraft.client.Minecraft.getInstance(); } }\n'
    mutated['network/DroneStationSyncPacket.java'] = 'import net.minecraft.client.Minecraft;\n' + files['network/DroneStationSyncPacket.java']
    check(server_client_refs(mutated) == ['aam/RackVisualShift.java', 'network/DroneStationSyncPacket.java'], 'mutant: client refs in common classes are caught')
    cm, d = client_mixins()
    for m in d.get('mixins', []):
        rel = 'mixin/' + m.replace('.', '/') + '.java'
        check(rel in files and not CLIENT_TYPES.search(strip_comments(files[rel])), 'common mixin names a client type: ' + m)

    mod = (SRC / 'RadarAddonMod.java').read_text(encoding='utf-8')
    probs = preload_contract(mod, files)
    check(not probs, 'preload: ' + '; '.join(probs))
    check(preload_contract(mod.replace('"com.yourname.radaraddon.munitions.big_cannon.NavalShellTrailGate",',
                                       '"com.yourname.radaraddon.munitions.big_cannon.NavalShellTrailGate",\n "com.yourname.radaraddon.munitions.big_cannon.NavalShellTrail",'), files),
          'mutant: NavalShellTrail back in the preload list is caught')
    for proc in ('AntiairmissilelauncherreloadProcedure', 'Mixed_bomb_rack_reloadProcedure'):
        check('isCreative()' in files['bread/procedures/' + proc + '.java'], proc + ' uses Player.isCreative()')

    if FAILS:
        print('FAILED %d' % len(FAILS))
        sys.exit(1)
    print('PASS test_log1_server_log')


if __name__ == '__main__':
    main()
