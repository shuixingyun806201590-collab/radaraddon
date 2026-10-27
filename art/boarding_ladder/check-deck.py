"""Check the overlapping entrance tread against the restored reference asset."""
import json, subprocess
from pathlib import Path
import numpy as np

ROOT=Path(__file__).resolve().parent
PREFIX='art/boarding_ladder/models/boarding_ladder/'
def read(old,name):
 return subprocess.check_output(['git','show','4bc4081e:'+PREFIX+name],cwd=ROOT) if old else (ROOT/'models/boarding_ladder'/name).read_bytes()
def hits(old,x,z):
 doc=json.loads(read(old,'model.gltf'));blob=read(old,'model.bin');found=0
 for node in doc['nodes']:
  if not node['name'].startswith('cart_surface_'):continue
  for prim in doc['meshes'][node['mesh']]['primitives']:
   acc=doc['accessors'][prim['attributes']['POSITION']];bv=doc['bufferViews'][acc['bufferView']]
   v=np.frombuffer(blob,dtype='<f4',count=acc['count']*3,offset=bv.get('byteOffset',0)+acc.get('byteOffset',0)).reshape(-1,3,3)
   for tri in v:
    if not np.allclose(tri[:,1],.5,atol=1e-6):continue
    a,b,c=tri[:,[0,2]];mat=np.column_stack((b-a,c-a))
    if abs(np.linalg.det(mat))<1e-8:continue
    u,w=np.linalg.solve(mat,np.array([x,z])-a)
    if u>1e-6 and w>1e-6 and u+w<1-1e-6:found+=1
 return found
probes=[(-1.02,-.23),(-.91,.12),(-.83,.32)]
for x,z in probes:
 old,new=hits(True,x,z),hits(False,x,z)
 assert (old,new)==(2,1),(x,z,old,new)
 print(f'tread {x},{z}: reference={old} current={new}')
print('PASS: duplicate surface reproduced in reference, removed at all probes')
