"""Game exterior art: original bomb meshes plus separate stylized folding kit."""
from pathlib import Path
import sys, json, copy, math, shutil
import numpy as np
from PIL import Image
ROOT=Path(__file__).resolve().parent
SOURCE=ROOT.parent/'heavy_bombs'
sys.path.insert(0,str(SOURCE))
from build import Builder
from exporter import export

def load_body(name):
 p=SOURCE/'models'/name
 doc=json.loads((p/'model.gltf').read_text());blob=(p/'model.bin').read_bytes()
 def read(i):
  a=doc['accessors'][i];v=doc['bufferViews'][a['bufferView']];n={'VEC2':2,'VEC3':3}[a['type']]
  return np.frombuffer(blob,dtype='<f4',count=a['count']*n,offset=v.get('byteOffset',0)+a.get('byteOffset',0)).reshape(-1,n).astype(float)
 parts=[]
 for group in doc['nodes']:
  if 'mesh' in group:continue
  for child in group.get('children',[]):
   node=doc['nodes'][child]
   if 'mesh' not in node:continue
   for prim in doc['meshes'][node['mesh']]['primitives']:
    a=prim['attributes'];v=read(a['POSITION'])+group.get('translation',[0,0,0]);f=np.arange(len(v)).reshape(-1,3)
    parts.append(dict(group=group['name'],tile=0,vertices=v,faces=f,uv=read(a['TEXCOORD_0']).reshape(-1,3,2)*512,normals=read(a['NORMAL']),original=1))
 return parts,Image.open(p/'palette.png').convert('RGBA')

reports=[]
for name,L,r in [('fab3000',3.3,.41),('fab9000',5.05,.69)]:
 body,atlas=load_body(name);kit=Builder(name,'kit');wing_y=r+.20;hinge_x=-L*.13;hinge_z=r*.65
 # Use unchanged existing atlas swatches. No noise, extra decals or repainting.
 pixels=np.array(atlas);opaque=pixels[pixels[:,:,3]==255];colors,counts=np.unique(opaque,axis=0,return_counts=True)
 colors=colors[np.argsort(counts)[::-1]];paint=colors[0];dark=colors[1];edge=colors[2]
 def tile(style,w,h):
  c={'green':paint,'metal':dark,'pale':edge}.get(style,paint)
  y,x=np.argwhere(np.all(pixels==c,axis=2))[0]
  return float(x)+.25,float(y)+.25,.5,.5
 kit.tile=tile
 # Flight-space kit is above; mounting eyes must be on the opposite side.
 # Rigidly reposition the original eye group, preserving its shape and UVs.
 for part in body:
  if part['group']=='fittings':
   part['vertices'][:,1:]*=-1;part['normals'][:,1:]*=-1
 # Two mounting bands and a shallow dorsal fairing.
 for x in [-L*.19,L*.10]:
  kit.ring(x-.045,x+.045,r+.03,.035,'metal','kit_bands',sides=12)
  kit.box([x,r+.07,0],[.16,.14,hinge_z*2+.10],'metal','kit_saddles')
 kit.box([-.035*L,r+.085,0],[L*.55,.10,r*.76],'green','kit_spine')
 kit.box([L*.18,r+.09,0],[L*.10,.10,r*.85],'pale','kit_rear_cover')
 kit.box([hinge_x,wing_y-.055,0],[L*.11,.11,hinge_z*2+.14],'metal','kit_crossbar')
 pivots={p['group']:np.zeros(3) for p in body};tracks=[]
 for side,s in [('left',1),('right',-1)]:
  g='kit_wing_'+side;root=np.array([hinge_x,wing_y,s*hinge_z]);pivots[g]=root
  start=len(kit.parts)
  # Local planform in X/Z: broad blocky panels; proportions are visual design only.
  poly=[(-L*.06,0),(-L*.02,L*.51),(L*.035,L*.51),(L*.075,L*.32),(L*.075,0)]
  kit.fin(poly,math.pi/2,.055 if name=='fab3000' else .075,'green',g)
  for p in kit.parts[start:]:
   p['vertices'][:,2]*=s;p['vertices']+=root;p['normals'][:,2]*=s
   if s<0:p['faces']=p['faces'][:,::-1];p['uv']=p['uv'][:,::-1]
  kit.box(root,[L*.105,.11,.14],'metal','kit_hinges')
  tracks.append((g,'rotation',[0,.5,1.8,2.4],[[0,s*math.pi/2,0],[0,s*math.pi/2,0],[0,0,0],[0,0,0]]))
 parts=body+kit.parts
 for p in parts:pivots.setdefault(p['group'],np.zeros(3))
 parent={g:'bomb_roll' for g in pivots}
 pivots['bomb_roll']=np.zeros(3);parent['bomb_roll']='release_motion'
 pivots['release_motion']=np.zeros(3);parent['release_motion']=None
 clearance=3*r+.7
 tracks.extend([
  ('bomb_roll','rotation',[0,.65,1.0,1.4,1.8,2.4],[[math.pi,0,0],[math.pi,0,0],[math.pi*.8,0,0],[math.pi*.3,0,0],[0,0,0],[0,0,0]]),
  ('release_motion','translation',[0,.2,.65,1.8,2.4],[[0,0,0],[0,0,0],[0,-clearance,0],[0,-clearance-.3,0],[0,-clearance-.5,0]])
 ])
 # Rack stays stationary and is not parented to the rolling bomb.
 rack_out=ROOT/'models'/f'{name}_rack';rack_out.mkdir(parents=True,exist_ok=True)
 shutil.copy2(SOURCE/'models'/f'{name}_rack'/'model.glb',rack_out/'model.glb')
 for state in ['animated','open','folded']:
  mesh=copy.deepcopy(parts);state_pivots=copy.deepcopy(pivots)
  if state=='folded':
   for g,path,t,v in tracks:
    if not g.startswith('kit_wing_'):continue
    angle=v[0][1];c=math.cos(angle);s=math.sin(angle);rot=np.array([[c,0,s],[0,1,0],[-s,0,c]])
    for p in mesh:
     if p['group']==g:p['vertices']=(p['vertices']-pivots[g])@rot.T+pivots[g];p['normals']=p['normals']@rot.T
   # Mounted asset is the whole bomb inverted, with the kit below.
   for part in mesh:part['vertices'][:,1:]*=-1;part['normals'][:,1:]*=-1
   for pivot in state_pivots.values():pivot[1:]*=-1
  report=export(ROOT/'models',name+'_'+state,mesh,state_pivots,parent,[('release_and_roll',2.4,tracks)] if state=='animated' else [],atlas)
  # Exact source geometry/UV/normal identity, before folding kit-only parts.
  for a,b in zip(body,parts):
   for k in ['vertices','faces','uv','normals']:assert np.array_equal(a[k],b[k])
  report.update(body_source=name,state=state,original_body_shape_unchanged=True,mounting_eyes='rigidly placed opposite kit',mounted_kit='below',flight_kit='above',scope='stylized game exterior; no flight behavior or real engineering specification')
  reports.append(report)
(ROOT/'release_sequence.json').write_text(json.dumps({'duration':2.4,'axes':'art: nose -X, up +Y; roll about X','stages':[{'time':0,'state':'mounted, folded, kit below, eyes above'},{'time':.2,'state':'release begins; rack remains fixed'},{'time':.5,'state':'wings start opening after separation'},{'time':.65,'state':'whole bomb begins longitudinal half-roll'},{'time':1.8,'state':'wings open, kit above, half-roll complete'},{'time':2.4,'state':'end'}],'scope':'presentation animation only; translation and timing are not flight simulation'},indent=2))
(ROOT/'manifest.json').write_text(json.dumps(reports,indent=2))
print(json.dumps(reports,indent=2))
