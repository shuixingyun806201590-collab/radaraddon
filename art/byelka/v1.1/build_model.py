"""V1.1: raise only the front array and its casing, keeping every rear mesh and UV fixed."""
from pathlib import Path
import json,math,uuid,base64,struct,hashlib,copy
import numpy as np
ROOT=Path(__file__).resolve().parent;AT=256
baseline_bytes=(ROOT/'baseline-model-v1.0.json').read_bytes()
baseline=json.loads(baseline_bytes)
meshes=copy.deepcopy(baseline['meshes'])
before={m['n']:m for m in baseline['meshes']}
front=before['aesa_front_plate']
pivot_y=(min(p[1] for p in front['v'])+max(p[1] for p in front['v']))/2
changed_names=['aesa_front_plate','gold_perimeter','array_silver_shell']
for m in meshes:
 if m['n'] not in changed_names:continue
 for i,p in enumerate(m['v']):
  weight=1.0
  if m['n']=='array_silver_shell':
   # Four 16-vertex casing rings. The rear mating perimeter and cap stay fixed.
   assert len(m['v'])==66
   weight=[1.0,1.0,.2,0.0][i//16] if i<64 else (1.0 if i==64 else 0.0)
  p[1]=round(pivot_y+(p[1]-pivot_y)*(1+.08*weight),6)
# The casing taper can turn a previously planar quad into two planes.
# Keep the exact existing fan triangulation and its per-vertex UV coordinates.
split_quads=0
for m in meshes:
 if m['n'] not in changed_names:continue
 faces=[]
 for f in m['f']:
  ps=np.array([m['v'][i] for i in f['v']]);n=np.cross(ps[1]-ps[0],ps[2]-ps[0]);n/=np.linalg.norm(n)
  if len(ps)==4 and np.max(np.abs((ps-ps[0])@n))>1e-5:
   for slots in [[0,1,2],[0,2,3]]:faces.append({'v':[f['v'][i] for i in slots],'uv':[f['uv'][i] for i in slots]})
   split_quads+=1
  else:faces.append(f)
 m['f']=faces
atlas_bytes=base64.b64decode(baseline['atlas'].split(',',1)[1])
(ROOT/'byelka-atlas.png').write_bytes(atlas_bytes)
def uid(s):return str(uuid.uuid5(uuid.NAMESPACE_URL,'byelka-art-v1/'+s))
exec(compile((ROOT/'export_model.py').read_text(encoding='utf-8'),'export_model.py','exec'),globals())

# Targeted regression: no rear movement, repacking, recolouring or changed texture data.
after={m['n']:m for m in meshes};unchanged=[]
def triangles_with_uv(m):
 return [([f['v'][k] for k in [0,j,j+1]],[f['uv'][k] for k in [0,j,j+1]]) for f in m['f'] for j in range(1,len(f['v'])-1)]
for n,m in before.items():
 q=after[n]
 assert m['g']==q['g'] and triangles_with_uv(m)==triangles_with_uv(q),n
 assert np.array_equal(np.array(m['v'])[:,[0,2]],np.array(q['v'])[:,[0,2]]),n
 if n not in changed_names:
  assert m==q,n
  unchanged.append(n)
assert before['array_silver_shell']['v'][48:64]==after['array_silver_shell']['v'][48:64]
assert before['array_silver_shell']['v'][65]==after['array_silver_shell']['v'][65]
old_height=np.ptp(np.array(front['v']),axis=0)[1]
new_height=np.ptp(np.array(after['aesa_front_plate']['v']),axis=0)[1]
assert abs(new_height/old_height-1.08)<1e-6
assert (ROOT/'byelka-atlas.png').read_bytes()==atlas_bytes
record={'revision':'V1.1','requested_change':'Increase front array height by 8%; do not change the rear.',
 'baseline_sha256':hashlib.sha256(baseline_bytes).hexdigest(),'array_height_ratio':round(float(new_height/old_height),8),
 'changed_meshes':changed_names,'exactly_unchanged_meshes':unchanged,'all_mesh_uvs_unchanged':True,
 'all_xz_coordinates_unchanged':True,'rear_casing_joint_unchanged':True,'nonplanar_quads_made_explicit_triangles':split_quads,
 'atlas_byte_identical_sha256':hashlib.sha256(atlas_bytes).hexdigest(),
 'note':'Only vertex Y changes. The rear casing rim, rear cover, attachments, support, cables, boxes and base retain exact baseline data. Existing baked texture is preserved.'}
(ROOT/'revision-validation.json').write_text(json.dumps(record,ensure_ascii=False,indent=2),encoding='utf-8')
print(json.dumps({'array_height_ratio':record['array_height_ratio'],'changed_meshes':changed_names,'unchanged_mesh_count':len(unchanged),'texture_and_all_uvs':'byte/data identical to V1.0'},ensure_ascii=False))
