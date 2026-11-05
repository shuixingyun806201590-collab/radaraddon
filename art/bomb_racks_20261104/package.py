"""Package this asset set and its generation dependencies without unrelated code."""
from pathlib import Path
import json,hashlib,zipfile
ROOT=Path(__file__).resolve().parents[2]
OUT=ROOT/'docs/ai/assets/bomb_racks_20261104'
files=[]
for directory in [ROOT/'art/bomb_racks_20261104',OUT]:
    files += [p for p in directory.iterdir() if p.is_file() and p.suffix!='.zip' and p.name!='manifest.json'
              and not p.name.startswith('stack_') and p.name!='build_stack.py']
for name in ['build.py','model_class.py.inc','rig_support.py','render_support.py','texture_paint.py','structure_parts.py']:
    files.append(ROOT/'art/phalanx_20261104'/name)
for name in ['mk82.bbmodel','mk82.png','README_CN.md']:
    files.append(ROOT/'docs/ai/assets/mk82_study_20261104'/name)
files.append(ROOT/'art/mk82_20261104/label.json')
def digest(data):return hashlib.sha256(data).hexdigest()
manifest={p.relative_to(ROOT).as_posix():{'bytes':p.stat().st_size,'sha256':digest(p.read_bytes())} for p in sorted(files)}
(OUT/'manifest.json').write_text(json.dumps(manifest,indent=2),encoding='utf-8')
files.append(OUT/'manifest.json')
target=OUT/'bomb_racks_20261104.zip'
with zipfile.ZipFile(target,'w',zipfile.ZIP_DEFLATED,compresslevel=9) as z:
    for p in sorted(files):z.write(p,p.relative_to(ROOT).as_posix())
with zipfile.ZipFile(target) as z:
    assert z.testzip() is None
    for path,meta in manifest.items():assert digest(z.read(path))==meta['sha256']
print(json.dumps({'archive':str(target),'files':len(files),'bytes':target.stat().st_size,'sha256':digest(target.read_bytes())}))
