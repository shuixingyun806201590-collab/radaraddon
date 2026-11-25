"""Fetches what a 1.20.1 client needs besides what the Forge installer left: the game's libraries (with the Linux natives) and its assets."""
import json, os, sys, hashlib, urllib.request, concurrent.futures as cf
ROOT = os.path.dirname(os.path.abspath(__file__))
v = json.load(open(os.path.join(ROOT, 'versions/1.20.1/1.20.1.json')))
jobs = []
def allowed(lib):
    rules = lib.get('rules')
    if not rules: return True
    ok = False
    for r in rules:
        osn = r.get('os', {}).get('name')
        if osn is None or osn == 'linux': ok = r['action'] == 'allow'
    return ok
for lib in v['libraries']:
    if not allowed(lib): continue
    a = lib.get('downloads', {}).get('artifact')
    if a: jobs.append((a['url'], os.path.join(ROOT, 'libraries', a['path']), a.get('size')))
ai = v['assetIndex']
idx = os.path.join(ROOT, 'assets/indexes', ai['id'] + '.json')
os.makedirs(os.path.dirname(idx), exist_ok=True)
if not os.path.exists(idx): urllib.request.urlretrieve(ai['url'], idx)
objs = json.load(open(idx))['objects']
for name, o in objs.items():
    h = o['hash']
    jobs.append(('https://resources.download.minecraft.net/%s/%s' % (h[:2], h), os.path.join(ROOT, 'assets/objects', h[:2], h), o['size']))
def get(job):
    url, path, size = job
    if os.path.exists(path) and (size is None or os.path.getsize(path) == size): return 0
    os.makedirs(os.path.dirname(path), exist_ok=True)
    for attempt in range(4):
        try:
            urllib.request.urlretrieve(url, path + '.part'); os.replace(path + '.part', path); return 1
        except Exception as e:
            err = e
    print('FAILED', url, err); return -1
with cf.ThreadPoolExecutor(24) as ex:
    res = list(ex.map(get, jobs))
print('files', len(jobs), 'fetched', res.count(1), 'failed', res.count(-1), 'asset index', ai['id'])
