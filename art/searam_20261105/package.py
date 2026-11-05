"""Package the inspected model and portable sources; excludes caches and large redundant PNG renders."""
from pathlib import Path
import hashlib,json,re,zipfile
from PIL import Image
ROOT=Path(__file__).resolve().parent
OUT=ROOT/'output'
for name in ['searam_hero','searam_front','searam_side','searam_rear','searam_elevated','searam_ports','source_ciws']:
    p=OUT/'previews'/(name+'.png')
    Image.open(p).convert('RGB').save(p.with_suffix('.jpg'),quality=92,optimize=True)
files=[ROOT/'README.md',ROOT/'package.py']
for folder in ['output','source','audit']:
    for p in (ROOT/folder).rglob('*'):
        if not p.is_file() or '__pycache__' in p.parts or p.suffix in ('.blend1','.pyc'):continue
        if folder=='source' and 'scripts' in p.parts:continue
        if folder=='output' and p.parent.name=='previews' and p.suffix=='.png' and p.with_suffix('.jpg').exists():continue
        if p.name in ('checksums.sha256','package_manifest.json'):continue
        files.append(p)
files += [ROOT/'reference/sources.json',ROOT/'reference/visual_notes.txt']
files=sorted(set(files))
required=['searam.bbmodel','searam.blend','searam.glb','searam_aim_demo.glb','searam.obj','searam.mtl','bread_ciws.png','bread_ciws_glow.png',
 'searam_module.png','browser_validation.json','blockbench_validation.json','model_validation.json']
assert all((OUT/n).exists() for n in required)
model=json.loads((OUT/'model_validation.json').read_text());assert all(model['checks'].values())
geometry=json.loads((ROOT/'audit/geometry_report.json').read_text());assert geometry['failed']==0
for line in (OUT/'searam.mtl').read_text().splitlines():
    if line.startswith(('map_Kd ','map_Ke ','map_d ')):assert (OUT/line.split(' ',1)[1]).is_file()
for url in re.findall(r'(?:href|src)="([^"#]+)"',(OUT/'preview.html').read_text()):
    if not url.startswith(('http:','https:','data:')):assert (OUT/url).exists(),url
entries=[]
for p in files:
    b=p.read_bytes();entries.append({'path':str(p.relative_to(ROOT)),'bytes':len(b),'sha256':hashlib.sha256(b).hexdigest()})
manifest={'baseline':'c627a413d9cfd6f131aa152122e7c6ce6e1e7385','scope':'independent_art_asset','files':entries}
(ROOT/'package_manifest.json').write_text(json.dumps(manifest,ensure_ascii=False,indent=2)+'\n')
(ROOT/'checksums.sha256').write_text(''.join(f"{e['sha256']}  {e['path']}\n" for e in entries))
files += [ROOT/'package_manifest.json',ROOT/'checksums.sha256']
zip_path=ROOT/'deliverables/searam-bread-ciws-model.zip'
with zipfile.ZipFile(zip_path,'w',zipfile.ZIP_DEFLATED,compresslevel=9) as z:
    for p in files:z.write(p,p.relative_to(ROOT))
with zipfile.ZipFile(zip_path) as z:
    assert z.testzip() is None
    for e in entries:assert hashlib.sha256(z.read(e['path'])).hexdigest()==e['sha256']
publish=[]
for p in files+[zip_path]:
    b=p.read_bytes();publish.append({'local':str(p),'path':'art/searam_20261105/'+str(p.relative_to(ROOT)),
     'size':len(b),'sha':hashlib.sha1(f'blob {len(b)}\0'.encode()+b).hexdigest()})
card=ROOT/'task/2026-11-05-searam-bread-ciws-model.md';b=card.read_bytes()
publish.append({'local':str(card),'path':'docs/ai/tasks/'+card.name,'size':len(b),'sha':hashlib.sha1(f'blob {len(b)}\0'.encode()+b).hexdigest()})
(ROOT/'publish_manifest.json').write_text(json.dumps(publish,ensure_ascii=False,indent=2)+'\n')
print(json.dumps({'files_in_zip':len(files),'zip_bytes':zip_path.stat().st_size,'zip_sha256':hashlib.sha256(zip_path.read_bytes()).hexdigest(),
 'publish_files':len(publish),'publish_bytes':sum(x['size'] for x in publish),'zip_integrity':'PASS','texture_references':'PASS','preview_links':'PASS'}))
