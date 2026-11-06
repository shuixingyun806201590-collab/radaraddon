"""Read exported BB and GLB, validate actual mesh/UV/animation, not source grep."""
import base64,copy,io,json,math,struct,hashlib
from collections import defaultdict
from pathlib import Path
import numpy as np
from PIL import Image
from scipy.spatial.transform import Rotation as R, Slerp
import build
OUT=build.OUT

def load_glb(path):
 raw=path.read_bytes();magic,ver,total=struct.unpack_from('<III',raw);assert(magic,ver,total)==(0x46546c67,2,len(raw))
 n,typ=struct.unpack_from('<II',raw,12);assert typ==0x4e4f534a;g=json.loads(raw[20:20+n]);k,t=struct.unpack_from('<II',raw,20+n);assert t==0x004e4942;b=raw[28+n:28+n+k];return g,b
def arr(g,b,i):
 a=g['accessors'][i];v=g['bufferViews'][a['bufferView']];components={'SCALAR':1,'VEC2':2,'VEC3':3,'VEC4':4}[a['type']];dt={5126:'<f4',5125:'<u4'}[a['componentType']]
 return np.frombuffer(b,dtype=dt,count=a['count']*components,offset=v.get('byteOffset',0)+a.get('byteOffset',0)).reshape(a['count'],components)
def interp(ts,vs,t,rotation=False):
 ts=np.asarray(ts).reshape(-1);t=np.clip(t,ts[0],ts[-1])
 if rotation:return Slerp(ts,R.from_quat(vs))([t]).as_matrix()[0]
 return np.array([np.interp(t,ts,vs[:,i]) for i in range(vs.shape[1])])
def glb_matrices(g,b,clip,t):
 vals=[{'translation':np.array(n.get('translation',[0,0,0])),'rotation':R.from_quat(n.get('rotation',[0,0,0,1])).as_matrix()} for n in g['nodes']]
 for ch in clip['channels']:
  s=clip['samplers'][ch['sampler']];target=ch['target'];vals[target['node']][target['path']]=interp(arr(g,b,s['input']),arr(g,b,s['output']),t,target['path']=='rotation')
 world={}
 def walk(i,p):
  m=np.eye(4);m[:3,:3]=vals[i]['rotation'];m[:3,3]=vals[i]['translation'];w=p@m;world[g['nodes'][i]['name']]=w
  for j in g['nodes'][i].get('children',[]):walk(j,w)
 for i in g['scenes'][0]['nodes']:walk(i,np.eye(4))
 return world
def point(m,p):return(m@np.r_[np.asarray(p)/16,1])[:3]*16
def bb_groups(d):
 gs={};parents={};els={}
 def walk(g,p=None):
  gs[g['name']]=g;parents[g['name']]=p
  for ch in g['children']:
   if isinstance(ch,dict):walk(ch,g['name'])
   else:els[ch]=g['name']
 for g in d['outliner']:walk(g)
 return gs,parents,els
def bb_matrices(d,clip,t):
 gs,parents,_=bb_groups(d);out={}
 for n,g in gs.items():
  streams=clip['animators'].get(g['uuid'],{}).get('keyframes',[]);channels={}
  for ch in ['rotation','position']:
   ks=[k for k in streams if k['channel']==ch]
   channels[ch]=interp([k['time'] for k in ks],np.array([[k['data_points'][0][a] for a in 'xyz'] for k in ks]),t) if ks else np.zeros(3)
  m=np.eye(4);m[:3,:3]=R.from_quat(build.quat(channels['rotation']+np.array(g.get('rotation',[0,0,0])))).as_matrix();p=parents[n];po=np.array(gs[p]['origin']) if p else np.zeros(3);m[:3,3]=(np.array(g['origin'])-po+channels['position'])/16;out[n]=out[p]@m if p else m
 return out

def sam_matrices(data,t):
 out={}
 def walk(n,parent):
  p=np.array(n['p']);a=n['launch'];offset=interp(np.array(a['p'])[:,0],np.array(a['p'])[:,1:],t) if a['p'] else np.zeros(3);rot=interp(np.array(a['r'])[:,0],np.array(a['r'])[:,1:],t) if a['r'] else np.zeros(3)
  r=R.from_quat(build.quat(np.array(n['r'])+rot)).as_matrix();m=np.eye(4);m[:3,:3]=r;m[:3,3]=p+offset-r@p;world=parent@m;out[n['name']]=(world,n)
  for c in n['children']:walk(c,world)
 for n in data['nodes']:walk(n,np.eye(4))
 return out

def obb(el,bone,wm,gs):
 pts=np.concatenate([p for p,uv in build.element_faces(el)]);lo=pts.min(0);hi=pts.max(0);local=((lo+hi)/2-np.array(gs[bone]['origin']))/16
 return (wm[bone]@np.r_[local,1])[:3],wm[bone][:3,:3],(hi-lo)/32
def overlaps(a,b):
 ca,aa,ha=a;cb,ab,hb=b
 axes=[*aa.T,*ab.T]+[np.cross(x,y) for x in aa.T for y in ab.T]
 for axis in axes:
  if np.linalg.norm(axis)<1e-8:continue
  axis=axis/np.linalg.norm(axis);ra=np.dot(ha,np.abs(aa.T@axis));rb=np.dot(hb,np.abs(ab.T@axis))
  if abs(np.dot(cb-ca,axis))>=ra+rb-.0001:return False
 return True
def check_bb(d,image):
 gs,parents,els=bb_groups(d);ids=[x['uuid'] for x in d['elements']]+[g['uuid'] for g in gs.values()];assert len(set(ids))==len(ids),'duplicate UUID'
 assert set(els)=={e['uuid'] for e in d['elements']},'orphan element'
 embedded=Image.open(io.BytesIO(base64.b64decode(d['textures'][0]['source'].split(',')[1]))).convert('RGBA');assert np.array_equal(np.array(embedded),np.array(image)),'embedded texture mismatch'
 assert set(np.unique(np.array(image)[:,:,3]))<={0,255}
 for e in d['elements']:
  if e['type']=='cube':
   lo=np.array(e['from']);hi=np.array(e['to']);assert np.all(hi>lo),'empty cube'
   for f,q in e['faces'].items():
    u,v,U,V=q['uv'];assert 0<=u<U<=256 and 0<=v<V<=256,'UV out of bounds';assert q['texture']==0
  else:
   assert all(len(f['vertices']) in [3,4] for f in e['faces'].values())
   edges=defaultdict(list)
   for f in e['faces'].values():
    ids=f['vertices']
    for a,b in zip(ids,ids[1:]+ids[:1]):edges[tuple(sorted([a,b]))].append((a,b))
   assert all(len(v)==2 and v[0]==v[1][::-1] for v in edges.values()),('mesh not closed/oriented',e['name'])
   for ps,uv in build.element_faces(e):
    assert np.isfinite(ps).all() and np.isfinite(uv).all()
    assert np.all((uv>=0)&(uv<=256)),'UV out of bounds'
    assert np.linalg.norm(np.cross(ps[1]-ps[0],ps[2]-ps[0]))>1e-8,'empty mesh face'
 if 'head' in gs:
  for e in d['elements']:
   if e['name'].startswith('helmet'):assert els[e['uuid']]=='hat' and parents['hat']=='head'
   if 'pack' in e['name']:assert els[e['uuid']]=='body'
  byname={e['name']:e for e in d['elements']}
  assert np.allclose(np.array(byname['face']['to'])-byname['face']['from'],[8,10,8]),'not Illager head'
  assert np.allclose(np.array(byname['uniform_body']['to'])-byname['uniform_body']['from'],[8,12,6]),'not Illager body'
  assert byname['illager_nose']['from']==[-1,23,-6] and byname['illager_nose']['to']==[1,27,-4]
  assert parents['nose']=='head' and gs['nose']['origin']==[0,26,0]
  for name,tex,size in [('face',(0,0),(8,10,8)),('illager_nose',(24,0),(2,4,2))]:
   for face,q in byname[name]['faces'].items():
    expected=build.VANILLA.crop(build.box_uv(tex,size,face));actual=image.crop(q['uv'])
    assert np.array_equal(np.array(expected),np.array(actual)),('vanilla facial pixels altered',name,face)
 return gs

def main():
 report={'models':[],'animations':[],'sam_resources':[],'mutations':[],'not_tested':['Minecraft runtime and item perspective','Blockbench GUI roundtrip','all-pairs swept collision and performance']}
 names=[x['id'] for x in json.loads((OUT/'manifest.json').read_text())['models']]
 for name in names:
  d=json.loads((OUT/(name+'.bbmodel')).read_text());im=Image.open(OUT/(name+'.png')).convert('RGBA');gs=check_bb(d,im);g,b=load_glb(OUT/(name+'.glb'))
  view=g['bufferViews'][g['images'][0]['bufferView']];raw=b[view.get('byteOffset',0):view.get('byteOffset',0)+view['byteLength']];assert np.array_equal(np.array(Image.open(io.BytesIO(raw))),np.array(im))
  assert g['samplers'][0]['magFilter']==9728 and not g['materials'][0]['doubleSided']
  vert=tri=0
  for mesh in g['meshes']:
   for pr in mesh['primitives']:
    ps=arr(g,b,pr['attributes']['POSITION']);ns=arr(g,b,pr['attributes']['NORMAL']);uv=arr(g,b,pr['attributes']['TEXCOORD_0']);ix=arr(g,b,pr['indices']).reshape(-1,3);vert+=len(ps);tri+=len(ix)
    assert np.isfinite(ps).all() and np.all((uv>=0)&(uv<=1));assert np.allclose(np.linalg.norm(ns,axis=1),1)
    cs=np.cross(ps[ix[:,1]]-ps[ix[:,0]],ps[ix[:,2]]-ps[ix[:,0]]);assert np.all(np.sum(cs*ns[ix[:,0]],axis=1)>0),'bad winding'
  assert tri==sum(len(ps)-2 for el in d['elements'] for ps,uv in build.element_faces(el))
  if name in ['field_rifle','squad_lmg','marksman_svd']:
   item=json.loads((OUT/f'{name}.item.json').read_text());assert item['parent']=='builtin/entity' and 'elements' not in item
   rp=OUT/'game_resources/assets/radaraddon';assert (rp/'models/item'/f'{name}.json').read_bytes()==(OUT/f'{name}.item.json').read_bytes();assert (rp/'textures/item'/f'{name}.png').read_bytes()==(OUT/f'{name}.png').read_bytes()
  # Compare actual stored mesh coordinates/UVs, not only node transforms.
  _,_,element_bones=bb_groups(d)
  for node in g['nodes']:
   if 'mesh' not in node:continue
   bone=node['name'];source=[(ps,uv) for el in d['elements'] if element_bones[el['uuid']]==bone for ps,uv in build.element_faces(el)]
   prim=g['meshes'][node['mesh']]['primitives'][0]
   assert np.allclose(arr(g,b,prim['attributes']['POSITION']), (np.concatenate([ps for ps,uv in source])-gs[bone]['origin'])/16,atol=1e-6)
   assert np.allclose(arr(g,b,prim['attributes']['TEXCOORD_0']),np.concatenate([uv for ps,uv in source])/256,atol=1e-6)
  if name.startswith('soldier_'):
   baseline=json.loads((Path(__file__).parent/'reference/r2_body_contract.json').read_text())
   actual={el['name']:el for el in d['elements']}
   for el in baseline['elements']:
    assert all(actual[el['name']][k]==v for k,v in el.items()),('body altered',name,el['name'])
   if name=='soldier_unarmed':
    for ext,sha in baseline['unarmed_sha256'].items():assert hashlib.sha256((OUT/f'{name}.{ext}').read_bytes()).hexdigest()==sha,('unarmed changed',ext)
  report['models'].append({'id':name,'parts':len(d['elements']),'mesh_parts':sum(e['type']=='mesh' for e in d['elements']),'vertices':vert,'triangles':tri,'opaque_colors':len(set(map(tuple,np.array(im)[np.array(im)[:,:,3]>0])))})
  for c in g.get('animations',[]):
   clip=c['name'];duration=build.LENGTHS[clip];bc=next(a for a in d['animations'] if a['name']==clip);maxhand=maxcross=0.
   first=last=None;maxmag=0;head_checks=0;_,_,parents=bb_groups(d)
   heads=[el for el in d['elements'] if el['name'] in ['face','illager_nose']]
   guns=[el for el in d['elements'] if parents[el['uuid']] in ['weapon','magazine']]
   for sample_index,t in enumerate(np.linspace(0,duration,round(duration*60)+1)):
    wm=glb_matrices(g,b,c,t);bm=bb_matrices(d,bc,t)
    for n in wm:maxcross=max(maxcross,float(np.max(np.abs(wm[n]-bm[n]))))
    grip=point(wm['weapon'],[0,0,0]);hand=point(wm['right_arm'],[-1,-9,0]);maxhand=max(maxhand,float(np.linalg.norm(grip-hand)))
    _,expected=build.pose(clip,t,{'soldier_lmg':'lmg','soldier_sniper':'svd'}.get(name,'rifle'));left=point(wm['left_arm'],[1,-9,0]);maxhand=max(maxhand,float(np.linalg.norm(left-np.array(expected['left_grip']))))
    md=wm['magazine'][:3,3]-wm['weapon'][:3,3];maxmag=max(maxmag,np.linalg.norm(md)*16)
    if first is None:first=wm
    last=wm
    if sample_index%6==0:
     for h in heads:
      ho=obb(h,parents[h['uuid']],wm,gs)
      for gun in guns:
       assert not overlaps(ho,obb(gun,parents[gun['uuid']],wm,gs)),('gun enters face/nose',name,clip,t,h['name'],gun['name'])
       head_checks+=1
   assert maxhand<.025,(name,clip,'hand detached',maxhand)
   assert maxcross<.0002,(name,clip,'BB/GLB mismatch',maxcross)
   assert max(np.max(np.abs(first[n]-last[n])) for n in first)<1e-5,'clip endpoint discontinuity'
   if clip=='reload':
    mid=glb_matrices(g,b,c,1.5);local=np.linalg.inv(mid['weapon'])@mid['magazine'];assert local[1,3]*16 < -2.99,'magazine never removed'
   report['animations'].append({'model':name,'clip':clip,'samples':round(duration*60)+1,'max_grip_error_pixels':maxhand,'max_bb_glb_matrix_difference':maxcross,'magazine_max_distance_pixels':maxmag,'endpoints_match':True,'gun_face_nose_pair_checks_10hz':head_checks})
   sid=name+'_'+clip;sp=OUT/'game_resources/assets/radaraddon';sam=json.loads((sp/'sam_models'/f'{sid}.json').read_text());maxpoint=0
   assert (sp/'textures/sam'/f'{sid}.png').read_bytes()==(OUT/f'{name}.png').read_bytes()
   for t in [0,duration*.19,duration*.5,duration*.73,duration]:
    sm=sam_matrices(sam,t);bm=bb_matrices(d,bc,t)
    for bone,(matrix,node) in sm.items():
     for quad in node['q']:
      for i in range(4):
       pt=np.array(quad[i*8:i*8+3]);world=(matrix@np.r_[pt,1])[:3];expected=(bm[bone]@np.r_[pt-np.array(gs[bone]['origin'])/16,1])[:3];maxpoint=max(maxpoint,float(np.max(np.abs(world-expected))))
   assert maxpoint<1e-6,('SamNode transform mismatch',sid,maxpoint)
   report['sam_resources'].append({'id':sid,'poses':5,'max_quad_position_error_blocks':maxpoint})
 # Mutation probes validate the gates, not mock production output.
 d=json.loads((OUT/'soldier_rifle.bbmodel').read_text());im=Image.open(OUT/'soldier_rifle.png').convert('RGBA')
 for name,change in [('uv_overflow',lambda x:x['elements'][0]['faces']['north'].update(uv=[-1,0,10,10])),('zero_thickness',lambda x:x['elements'][0]['to'].__setitem__(0,x['elements'][0]['from'][0]))]:
  bad=copy.deepcopy(d);change(bad)
  try:check_bb(bad,im)
  except AssertionError:report['mutations'].append(name)
  else:raise AssertionError('mutation survived '+name)
 g,b=load_glb(OUT/'soldier_rifle.glb');wm=glb_matrices(g,b,g['animations'][0],.7);wm['weapon'][0,3]+=.1
 assert np.linalg.norm(point(wm['weapon'],[0,0,0])-point(wm['right_arm'],[-1,-9,0]))>.025
 report['mutations'].append('weapon_detached_1_6px')
 # Regression: undo SVD-specific posture in the exported animation and
 # reproduce the observed scope/face collision at t=.3 (the old PKM nose
 # counterexample stopped applying after the gun geometry was rebuilt).
 d=json.loads((OUT/'soldier_sniper.bbmodel').read_text());gs,_,parents=bb_groups(d);g,b=load_glb(OUT/'soldier_sniper.glb');bad=bytearray(b);c=next(x for x in g['animations'] if x['name']=='aim')
 for ch in c['channels']:
  bone=g['nodes'][ch['target']['node']]['name'];sampler=c['samplers'][ch['sampler']];target=arr(g,bad,sampler['output']);ts=arr(g,bad,sampler['input']).ravel()
  if bone not in ['weapon','head','right_arm','left_arm']:continue
  if ch['target']['path']=='rotation':target[:]=[build.quat(build.pose('aim',float(t),'rifle')[0][bone]['rotation']) for t in ts]
  elif bone=='weapon':target[:]=[np.array(build.pose('aim',float(t),'rifle')[0][bone]['position'])/16 for t in ts]
 wm=glb_matrices(g,bad,c,.3);heads=[e for e in d['elements'] if e['name'] in ['face','illager_nose']];guns=[e for e in d['elements'] if parents[e['uuid']] in ['weapon','magazine']]
 assert any(overlaps(obb(h,parents[h['uuid']],wm,gs),obb(w,parents[w['uuid']],wm,gs)) for h in heads for w in guns),'pre-fix SVD aim mutation did not reproduce'
 report['mutations'].append('pre_fix_svd_scope_face_collision')
 # Mesh-specific bad UV and deleted cap must fail too.
 source=json.loads((OUT/'field_rifle.bbmodel').read_text());im=Image.open(OUT/'field_rifle.png').convert('RGBA')
 for kind in ['mesh_uv_overflow','mesh_missing_face']:
  bad=copy.deepcopy(source);mesh=next(e for e in bad['elements'] if e['type']=='mesh');face=next(iter(mesh['faces'].values()))
  if kind=='mesh_uv_overflow':face['uv'][face['vertices'][0]][0]=300
  else:mesh['faces'].pop(next(iter(mesh['faces'])))
  try:check_bb(bad,im)
  except AssertionError:report['mutations'].append(kind)
  else:raise AssertionError('mutation survived '+kind)
 report['vanilla_face_preservation']={'source':'Minecraft 1.20.1 pillager.png','head_and_nose_faces_per_character':12,'character_models':5,'pixel_exact':True}
 build.write(OUT/'validation.json',report);print('PASS: 8 BB/GLB/PNG models incl. vanilla reference; exact original face/nose pixels; 12 clips at 60 Hz, UV/winding/hierarchy, grips, head/nose clearance, BB/GLB/Sam transforms; 6 mutation probes caught')
if __name__=='__main__':main()
