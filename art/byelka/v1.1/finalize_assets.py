"""Cross-format checks, deterministic file manifest, and a clean delivery ZIP."""
from pathlib import Path
import json,struct,hashlib,subprocess,tempfile,zipfile,base64
import numpy as np
P=Path(__file__).resolve().parent
d=json.loads((P/'model-data.json').read_text(encoding='utf-8'))
bb=json.loads((P/'N036-Byelka.bbmodel').read_text(encoding='utf-8'))
for m,e in zip(d['meshes'],bb['elements']):
 assert m['n']==e['name']
 assert np.allclose(m['v'],list(e['vertices'].values()))
 for f,q in zip(m['f'],e['faces'].values()):
  assert f['v']==list(map(int,q['vertices']))
  assert np.allclose(f['uv'],[q['uv'][str(i)] for i in f['v']])

gb=(P/'N036-Byelka.glb').read_bytes();ln=struct.unpack_from('<I',gb,12)[0]
g=json.loads(gb[20:20+ln]);binary=gb[28+ln:]
def arr(idx):
 a=g['accessors'][idx];v=g['bufferViews'][a['bufferView']];n=3 if a['type']=='VEC3' else 2
 return np.frombuffer(binary[v['byteOffset']:v['byteOffset']+v['byteLength']],dtype='<f4').reshape(-1,n)
for mesh in g['meshes']:
 pos=[];uv=[]
 for m in d['meshes']:
  if m['g']!=mesh['name']:continue
  for f in m['f']:
   for j in range(1,len(f['v'])-1):
    for k in [0,j,j+1]:pos.append(np.array(m['v'][f['v'][k]])/16);uv.append(np.array(f['uv'][k])/256)
 a=mesh['primitives'][0]['attributes']
 assert np.allclose(pos,arr(a['POSITION']),atol=1e-7)
 assert np.allclose(uv,arr(a['TEXCOORD_0']),atol=1e-7)
 assert np.allclose(np.linalg.norm(arr(a['NORMAL']),axis=1),1,atol=1e-6)

scale=json.loads((P/'scale-scene.json').read_text(encoding='utf-8'))
assert d['meshes']==scale['meshes']
cube=next(m for m in scale['reference'] if m['g']=='reference')
assert np.allclose(np.ptp(np.array(cube['v']),axis=0),[16,16,16])
assert min(p[1] for p in cube['v'])==min(p[1] for m in d['meshes'] for p in m['v'])
with tempfile.TemporaryDirectory(prefix='byelka-syntax-') as t:
 for name,scene in [('N036-Byelka模型预览.html',d),('N036-Byelka方块尺度参照.html',scale)]:
  s=(P/name).read_text(encoding='utf-8');js=s.split('<script>')[1].split('</script>')[0]
  embedded=json.loads(js.split('const D=',1)[1].split(';\nconst $=',1)[0])
  assert embedded==scene
  f=Path(t)/'viewer.js';f.write_text(js,encoding='utf-8');subprocess.run(['node','--check',str(f)],capture_output=True,check=True)
report=json.loads((P/'validation.json').read_text(encoding='utf-8'))
report['offline_checks'].update(bbmodel_vertices_uv_match_source=True,glb_vertices_uv_match_source=True,both_viewers_embed_correct_data=True,both_viewer_js_syntax=True,reference_cube_is_one_block=True)
report['pending']=list(dict.fromkeys(report['pending']))
(P/'validation.json').write_text(json.dumps(report,ensure_ascii=False,indent=2),encoding='utf-8')

names=['N036-Byelka.bbmodel','N036-Byelka.glb','byelka-atlas.png','model-data.json','viewer-template.html','N036-Byelka模型预览.html','N036-Byelka方块尺度参照.html','N036-Byelka-views.png','material-swatches.png','scale-preview-atlas.png','scale-scene.json','scale-preview-validation.json','validation.json','base-material-edit.json','README.md','build_model.py','export_model.py','render_model.py','build_scale_preview.py','check_model.py','finalize_assets.py','preview_fonts.py','baseline-model-v1.0.json','revision-validation.json','height-comparison.png','render_comparison.py']
names.append('approval.json')
names += [p.name for p in sorted(P.glob('preview-*.png'))]
names += [p.name for p in sorted(P.glob('scale-reference*.png'))]
files={n:hashlib.sha256((P/n).read_bytes()).hexdigest() for n in names}
approval=json.loads((P/'approval.json').read_text(encoding='utf-8'))
assert all(files[n]==h for n,h in approval['accepted_asset_hashes'].items())
(P/'asset-manifest.json').write_text(json.dumps({'name':'先进有源相控阵雷达 N036 Byelka 松鼠','revision':'V1.1','status':'user approved','approved_date':'2026-12-03','size_blocks_width_height_length':report['block_dimensions'],'files_sha256':files},ensure_ascii=False,indent=2),encoding='utf-8')
with zipfile.ZipFile(P/'N036-Byelka-model-v1.1.zip','w',zipfile.ZIP_DEFLATED) as z:
 for n in names+['asset-manifest.json']:z.write(P/n,'N036-Byelka-v1.1/'+n)
with zipfile.ZipFile(P/'N036-Byelka-model-v1.1.zip') as z:
 assert z.testzip() is None
 for n,h in files.items():assert hashlib.sha256(z.read('N036-Byelka-v1.1/'+n)).hexdigest()==h
print(json.dumps({'files':len(names)+1,'zip_bytes':(P/'N036-Byelka-model-v1.1.zip').stat().st_size,'zip_sha256':hashlib.sha256((P/'N036-Byelka-model-v1.1.zip').read_bytes()).hexdigest(),'cross_format_and_preview_data':'passed'},ensure_ascii=False))
