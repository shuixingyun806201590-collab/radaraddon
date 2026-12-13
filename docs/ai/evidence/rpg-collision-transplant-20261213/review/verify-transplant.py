#!/usr/bin/env python3
"""Independent byte-preservation and evidence checks for the PR17 transplant.
Run from any directory; reads ../work and verified source snapshots, changes only review outputs.
"""
from pathlib import Path
import hashlib, importlib.util, json, re, subprocess, sys, tempfile

HERE = Path(__file__).resolve().parent
ROOT = HERE.parent
WORK = ROOT / 'work'
BASE = '1222aca39f392bb4bce5bbfebe25afe11b652b33'
PATCHES = json.loads((ROOT / 'patches.json').read_text())
PATHS = [v['filename'] for v in PATCHES['files']]
assert len(PATHS) == 11 and all(p.startswith('src/main/java/') for p in PATHS)

def sha(b): return hashlib.sha256(b).hexdigest()
def blob(b): return hashlib.sha1(f'blob {len(b)}\0'.encode() + b).hexdigest()
def git(*args): return subprocess.check_output(['git', *args], cwd=WORK)
def norm_eof(b): return b.rstrip(b'\r\n')

result = {'current_upstream': 'ed9a201e6e3e0a3ff41f6fea7c6690ade97a9681',
          'original_pr17_head': 'a5286d78ca18ff6fd84f62cb51499e2355fc1c63',
          'local_candidate': git('rev-parse', 'HEAD').decode().strip(), 'local_baseline': BASE}
manifest = json.loads((ROOT / 'work-baseline-manifest.json').read_text())
for item in manifest:
    assert blob(git('show', f'{BASE}:{item["path"]}')) == item['sha'], item['path']
result['verified_baseline_blobs'] = len(manifest)

# Recreate the independently prepared three-way patch in a fresh isolated repository.
# A fresh repository prevents git apply from silently treating our nested path as a prefix.
with tempfile.TemporaryDirectory(prefix='pr17-review-') as tmp:
    tmp = Path(tmp)
    subprocess.run(['git', 'init', '--quiet', str(tmp)], check=True, capture_output=True)
    for p in PATHS:
        current = ROOT / 'current' / p
        if current.exists():
            dest = tmp / p; dest.parent.mkdir(parents=True, exist_ok=True); dest.write_bytes(current.read_bytes())
    subprocess.run(['git', 'apply', '--whitespace=nowarn', str(HERE / 'pr17-safe-transplant.patch')], cwd=tmp, check=True)
    for p in PATHS:
        assert norm_eof((tmp / p).read_bytes()) == norm_eof((WORK / p).read_bytes()), p
result['exact_independent_safe_patch_after_eof_normalization'] = 11
result['original_pr17_bytes_after_eof_normalization'] = [p for p in PATHS if norm_eof((WORK / p).read_bytes()) == norm_eof((ROOT / 'proposed' / p).read_bytes())]
assert len(result['original_pr17_bytes_after_eof_normalization']) == 9

harness = WORK / 'tools/ai/rpg_collision_regression'
sys.path.insert(0, str(harness))
sys.dont_write_bytecode = True
spec = importlib.util.spec_from_file_location('rpg_collision_review_runner', harness / 'run.py')
module = importlib.util.module_from_spec(spec); spec.loader.exec_module(module)
result['unchanged_assertions_and_runner'] = {}
for name in ['RpgCollisionTest.java.txt', 'BaselineProbe.java.txt', 'run.py']:
    b = (harness / name).read_bytes()
    assert b == (ROOT / 'proposed/tools/ai/rpg_collision_regression' / name).read_bytes(), name
    result['unchanged_assertions_and_runner'][name] = sha(b)
result['stubs_sha256'] = sha((harness / 'stubs.py').read_bytes())

# Check complete current dependency bytes, including PR52 terminal and both procedures.
result['unchanged_current_dependencies'] = []
for item in manifest:
    p = item['path']
    if item['source'] == 'current-ed9a' and p not in PATHS:
        b = (WORK / p).read_bytes(); assert blob(b) == item['sha'], p
        result['unchanged_current_dependencies'].append({'path': p, 'blob': blob(b), 'sha256': sha(b)})
assert len(result['unchanged_current_dependencies']) == 9

vs = 'src/main/java/com/yourname/radaraddon/vs2/VsPhysics.java'
current = (ROOT / 'current' / vs).read_text(); new = (WORK / vs).read_text()
added = '''   /** Exact VS riding association, without the position/AABB fallbacks used by entityShip. */
   @Nullable
   public static Object mountedShip(net.minecraft.world.entity.Entity entity) {
      if (entity == null || !isLiveLevel(entity.level())) return null;
      Object ship = VsMountedShip.of(entity);
      return ship != null && shipId(ship) > 0 && !knownElsewhere(entity.level(), ship) ? ship : null;
   }

'''
assert new.count(added) == 1 and new.replace(added, '') == current
result['vsphysics_all_prior_bytes_unchanged'] = True

ray = 'src/main/java/com/yourname/radaraddon/vs2/WorldShipRayClip.java'
current = (ROOT / 'current' / ray).read_text(); new = (WORK / ray).read_text()
result['ray_unchanged_methods'] = {}
# Every pre-existing named method except the deliberately delegated wrapper is identical.
names = re.findall(r'(?m)^\s*(?:public|private|protected)\s+static\s+[^;{}\n]*?\b(\w+)\s*\(', current)
assert len(names) == len(set(names))
for name in names:
    if name == 'clipOneShipVoxels': continue
    a = module.method(current, name); b = module.method(new, name)
    assert a == b, name
    result['ray_unchanged_methods'][name] = sha(b.encode())
assert 'loadedChunk' in result['ray_unchanged_methods']

# The independent execution must refer to these same complete sources and selected exact methods.
for evidence in ['candidate.json', 'baseline.json']:
    d = json.loads((HERE / evidence).read_text())
    for entry in d['production_sources']:
        b = (WORK / entry['source']).read_bytes() if evidence == 'candidate.json' else git('show', f'{BASE}:{entry["source"]}')
        assert sha(b) == entry['sha256'], (evidence, entry['source'])
    for entry in d['extracted_production_methods']:
        p = entry['source']
        use_base = evidence == 'baseline.json' and p.endswith('/BreadMissileVsSafety.java')
        source = git('show', f'{BASE}:{p}').decode() if use_base else (WORK / p).read_text()
        assert sha(module.method(source, entry['method']).encode()) == entry['sha256'], (evidence, p, entry['method'])
    if evidence == 'candidate.json':
        assert (d['pass'], d['fail']) == (123, 0)
    else:
        assert (d['expected_regressions_reproduced'], d['expected'], d['fail']) == (3, 3, 0)
result['independent_execution'] = {'candidate_pass': 123, 'candidate_fail': 0, 'old_defects_reproduced': 3,
                                   'complete_classes': 15, 'extracted_methods': 15}
subprocess.run(['git', 'diff', '--check', BASE, 'HEAD'], cwd=WORK, check=True)
assert not git('diff', '--name-only', 'HEAD', '--', 'src/main/java').strip()
result['diff_check_clean'] = True
result['production_worktree_clean'] = True
result['concurrent_document_paths'] = git('status', '--porcelain').decode().splitlines()
(HERE / 'source-preservation.json').write_text(json.dumps(result, indent=2, ensure_ascii=False) + '\n')
(HERE / 'reviewed-source-sha256.json').write_text(json.dumps({p: sha((WORK / p).read_bytes()) for p in PATHS}, indent=2) + '\n')
print(json.dumps({'production_paths': len(PATHS), 'independent_safe_patch_matches': 11,
                  'unchanged_current_dependencies': 9, 'unchanged_ray_methods': len(result['ray_unchanged_methods']),
                  'baseline_blobs': len(manifest), 'candidate_assertions': 123, 'baseline_reproductions': 3,
                  'result': 'PASS'}, ensure_ascii=False))
