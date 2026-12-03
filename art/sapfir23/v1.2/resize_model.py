"""Uniformly resize the actual BBMODEL, GLB and preview data; preserve UV/paint.

Called after the original native generator. The independent scale-reference block
is never part of these assets and stays exactly one Minecraft block.
"""
from pathlib import Path
import json,struct,hashlib
import numpy as np

def resize_assets(root,target_length=1.5):
 root=Path(root);data=json.loads((root/'model-data.json').read_text(encoding='utf-8'))
 xyz=np.array([v for m in data['meshes'] for v in m['v']],float)
 old_size=(xyz.max(axis=0)-xyz.min(axis=0))/16
 factor=target_length/old_size[2]
 assert 0<factor<=1
 texture_hash=hashlib.sha256((root/'sapfir23-atlas.png').read_bytes()).hexdigest()
 for m in data['meshes']:m['v']=[[float(c*factor) for c in v] for v in m['v']]
 (root/'model-data.json').write_text(json.dumps(data,separators=(',',':')),encoding='utf-8')

 bb=json.loads((root/'Sapfir-23.bbmodel').read_text(encoding='utf-8'))
 def scale_origin(n):
  if 'origin' in n:n['origin']=[float(c*factor) for c in n['origin']]
  for c in n.get('children',[]):
   if isinstance(c,dict):scale_origin(c)
 for e in bb['elements']:
  e['vertices']={k:[float(c*factor) for c in v] for k,v in e['vertices'].items()};scale_origin(e)
 for group in bb['outliner']:scale_origin(group)
 bb['name']='Sapfir-23 / 蓝宝石-23 · V1.2 · 长1.5格'
 (root/'Sapfir-23.bbmodel').write_text(json.dumps(bb,ensure_ascii=False,indent=2),encoding='utf-8')

 source=(root/'Sapfir-23.glb').read_bytes();jn,jtype=struct.unpack_from('<II',source,12)
 gltf=json.loads(source[20:20+jn]);bn,btype=struct.unpack_from('<II',source,20+jn);binary=bytearray(source[28+jn:])
 assert jtype==0x4e4f534a and btype==0x004e4942 and len(binary)==bn
 done=set()
 for mesh in gltf['meshes']:
  for primitive in mesh['primitives']:
   index=primitive['attributes']['POSITION']
   if index in done:continue
   done.add(index);acc=gltf['accessors'][index];view=gltf['bufferViews'][acc['bufferView']]
   assert acc['componentType']==5126 and acc['type']=='VEC3' and 'byteStride' not in view
   offset=view.get('byteOffset',0)+acc.get('byteOffset',0);count=acc['count']*3
   a=np.frombuffer(binary,dtype='<f4',count=count,offset=offset).reshape(-1,3)
   a[:]=a*factor;acc['min']=a.min(axis=0).tolist();acc['max']=a.max(axis=0).tolist()
 gltf['asset']['extras']={'model_length_blocks':target_length,'revision':'V1.2'}
 jb=json.dumps(gltf,separators=(',',':')).encode();jb+=b' '*((-len(jb))%4)
 (root/'Sapfir-23.glb').write_bytes(struct.pack('<III',0x46546c67,2,28+len(jb)+len(binary))+struct.pack('<II',len(jb),0x4e4f534a)+jb+struct.pack('<II',len(binary),0x004e4942)+binary)

 xyz=np.array([v for m in data['meshes'] for v in m['v']],float);size=(xyz.max(axis=0)-xyz.min(axis=0))/16
 report=json.loads((root/'validation.json').read_text(encoding='utf-8'))
 report['bounds_model_units']=[xyz.min(axis=0).tolist(),xyz.max(axis=0).tolist()]
 report['block_dimensions']=size.round(6).tolist();report['revision']='V1.2'
 report['uniform_scale']={'factor':factor,'previous_block_dimensions':old_size.tolist(),'target_length_blocks':target_length,'texture_sha256':texture_hash,'uv_changed':False,'topology_changed':False}
 (root/'validation.json').write_text(json.dumps(report,ensure_ascii=False,indent=2),encoding='utf-8')
 template=(root/'viewer-template.html').read_text(encoding='utf-8')
 (root/'蓝宝石23模型预览.html').write_text(template.replace('__MODEL_DATA__',json.dumps(data,separators=(',',':'))),encoding='utf-8')
 return report

if __name__=='__main__':print(json.dumps(resize_assets(Path(__file__).resolve().parent)['uniform_scale']))
