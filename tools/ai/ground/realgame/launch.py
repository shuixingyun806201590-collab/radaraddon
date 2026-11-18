"""GV-RG: prints the offline launch command of the Forge 1.20.1 client in this directory (as a launcher would), straight into a
single-player save. Usage (from $RG/client): python3 launch.py <save name> [-Dkey=value ...]  -- run in the client directory.
Java: $GV_JAVA (default the system java; the user's pack runs Java 21)."""
import json, os, sys, shlex
ROOT = os.path.dirname(os.path.abspath(__file__))
LIB = os.path.join(ROOT, 'libraries')
NAME = '1.20.1-forge-47.2.0'
f = json.load(open(os.path.join(ROOT, 'versions', NAME, NAME + '.json')))
v = json.load(open(os.path.join(ROOT, 'versions/1.20.1/1.20.1.json')))
save = sys.argv[1] if len(sys.argv) > 1 else 'gvreal'
props = sys.argv[2:]


def allowed(lib):
    rules = lib.get('rules')
    if not rules:
        return True
    ok = False
    for r in rules:
        osn = r.get('os', {}).get('name')
        if osn is None or osn == 'linux':
            ok = r['action'] == 'allow'
    return ok


cp = []
for lib in f['libraries'] + v['libraries']:
    if not allowed(lib):
        continue
    a = lib.get('downloads', {}).get('artifact')
    if a:
        p = os.path.join(LIB, a['path'])
        if p not in cp:
            cp.append(p)
cp.append(os.path.join(ROOT, 'versions', NAME, NAME + '.jar'))
sub = {'${library_directory}': LIB, '${classpath_separator}': ':', '${version_name}': NAME}


def s(x):
    for k, val in sub.items():
        x = x.replace(k, val)
    return x


game = os.path.join(ROOT, 'game')
java = os.environ.get('GV_JAVA', 'java')
args = [java, '-Xmx4G', '-Dgvreal=true'] + props + [s(a) for a in f['arguments']['jvm']] + ['-cp', ':'.join(cp), f['mainClass'],
    '--username', 'Tester', '--version', NAME, '--gameDir', game, '--assetsDir', os.path.join(ROOT, 'assets'), '--assetIndex', v['assetIndex']['id'],
    '--uuid', '00000000000000000000000000000001', '--accessToken', '0', '--userType', 'legacy', '--versionType', 'release',
    '--width', '1280', '--height', '720', '--quickPlaySingleplayer', save] + f['arguments']['game']
print(' '.join(shlex.quote(a) for a in args))
