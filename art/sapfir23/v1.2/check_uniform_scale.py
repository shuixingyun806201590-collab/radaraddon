"""Verify the approved V1.1 asset changed only by a uniform spatial scale."""
from pathlib import Path
import json,struct,tempfile,subprocess,hashlib
import numpy as np
P=Path(__file__).resolve().parent;B=P/'baseline-v1.1'
report=json.loads((P/'validation.json').read_text());factor=report['uniform_scale']['factor']
a=json.loads((B/'model-data.json').read_text());b=json.loads((P/'model-data.json').read_text())
assert (B/'sapfir23-atlas.png').read_bytes()==(P/'sapfir23-atlas.png').read_bytes()
assert a['atlas']==b['atlas'] and a['groups']==b['groups'] and len(a['meshes'])==len(b['meshes'])==91
for x,y in zip(a['meshes'],b['meshes']):
 assert x['n']==y['n'] and x['g']==y['g'] and x['f']==y['f']
 assert np.allclose(np.array(x['v'])*factor,y['v'],rtol=0,atol=1e-12)
ba=json.loads((B/'Sapfir-23.bbmodel').read_text(encoding='utf-8'));bb=json.loads((P/'Sapfir-23.bbmodel').read_text(encoding='utf-8'))
assert ba['textures']==bb['textures']
for x,y in zip(ba['elements'],bb['elements']):
 assert x['faces']==y['faces'] and x['uuid']==y['uuid'] and x['name']==y['name']
 assert np.allclose(np.array(x['origin'])*factor,y['origin'],rtol=0,atol=1e-12)
 for k in x['vertices']:assert np.allclose(np.array(x['vertices'][k])*factor,y['vertices'][k],rtol=0,atol=1e-12)
for x,y in zip(ba['outliner'],bb['outliner']):
 assert x['children']==y['children'] and x['uuid']==y['uuid'] and x['rotation']==y['rotation']
 assert np.allclose(np.array(x['origin'])*factor,y['origin'],rtol=0,atol=1e-12)
def glb(path):
 v=path.read_bytes();ln=struct.unpack_from('<I',v,12)[0];g=json.loads(v[20:20+ln]);return g,v[28+ln:]
def attribute(g,buffer,i):
 a=g['accessors'][i];v=g['bufferViews'][a['bufferView']];off=v.get('byteOffset',0)+a.get('byteOffset',0)
 return np.frombuffer(buffer,dtype='<f4',count=a['count']*(3 if a['type']=='VEC3' else 2),offset=off)
ga,xa=glb(B/'Sapfir-23.glb');gb,xb=glb(P/'Sapfir-23.glb')
assert ga['nodes']==gb['nodes'] and ga['materials']==gb['materials']
for ma,mb in zip(ga['meshes'],gb['meshes']):
 for pa,pb in zip(ma['primitives'],mb['primitives']):
  for key,ia in pa['attributes'].items():
   av=attribute(ga,xa,ia);bv=attribute(gb,xb,pb['attributes'][key])
   if key=='POSITION':assert np.allclose(av*factor,bv,rtol=0,atol=1e-7)
   else:assert av.tobytes()==bv.tobytes()
assert abs(report['block_dimensions'][2]-1.5)<1e-9
ref=json.loads((P/'scale-scene.json').read_text());cube=np.array(ref['reference'][0]['v'])
assert np.allclose(cube.max(axis=0)-cube.min(axis=0),16)
assert abs(cube[:,1].min()-report['bounds_model_units'][0][1])<1e-9
with tempfile.TemporaryDirectory(prefix='sapfir-resize-check-') as t:
 for name in ['蓝宝石23模型预览.html','蓝宝石23方块尺度参照.html']:
  js=(P/name).read_text(encoding='utf-8').split('<script>')[1].split('</script>')[0]
  file=Path(t)/'preview.js';file.write_text(js,encoding='utf-8');subprocess.run(['node','--check',str(file)],check=True,capture_output=True)
result={'factor':factor,'block_dimensions_width_height_length':report['block_dimensions'],'all_vertices_uniformly_scaled':True,'topology_uv_texture_preserved':True,'bbmodel_pivots_scaled':True,'glb_position_scaled_normals_uv_preserved':True,'reference_cube_still_one_block':True,'same_floor':True,'preview_js_syntax':True,'texture_sha256':hashlib.sha256((P/'sapfir23-atlas.png').read_bytes()).hexdigest(),'in_game':False}
(P/'uniform-scale-validation.json').write_text(json.dumps(result,ensure_ascii=False,indent=2),encoding='utf-8')
print(json.dumps(result,ensure_ascii=False))
