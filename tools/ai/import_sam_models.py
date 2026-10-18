"""Compile authored BBModel art to cached runtime meshes and shared launch geometry.

Run with --source D:/5/docs/ai/assets to refresh the originals; otherwise rebuild
from the versioned sam-source files. No Minecraft process or automated test run.
"""
import argparse, json, math, re, shutil
from pathlib import Path
import numpy as np

ROOT = Path(__file__).resolve().parents[2]
SOURCE = ROOT / 'docs/ai/assets/sam-source'
RES = ROOT / 'src/main/resources/assets/radaraddon'
JAVA = ROOT / 'src/main/java/com/yourname/radaraddon/fleet'
ROUNDS = {
 'S400_40N6': ('s400_missile_40n6', 7.8, 1.4),
 'S400_48N6': ('s400_missile_48n6', 7.3, 1.4),
 'S400_9M96E2': ('s400_missile_9m96e2', 5.3, .9),
 'PAC2': ('patriot_missile_pac2', 5.3, .9),
 'PAC3_MSE': ('patriot_missile_pac3_mse', 5.0, .68),
}
LAUNCHERS = {
 'S400_QUAD_40N6': ('s400_quad_40n6', 'S400_40N6', 4, 38),
 'S400_QUAD_48N6': ('s400_quad_48n6', 'S400_48N6', 4, 38),
 'S400_SINGLE_40N6': ('s400_single_40n6', 'S400_40N6', 1, 38),
 'S400_SINGLE_48N6': ('s400_single_48n6', 'S400_48N6', 1, 38),
 'S400_SINGLE_9M96E2': ('s400_single_9m96e2', 'S400_9M96E2', 1, 38),
 'PATRIOT_PAC2': ('patriot_launcher_pac2', 'PAC2', 4, 29),
 'PATRIOT_PAC3_MSE': ('patriot_launcher_pac3_mse', 'PAC3_MSE', 12, 29),
 'PATRIOT_SINGLE_PAC2': ('patriot_single_pac2', 'PAC2', 1, 29),
 'PATRIOT_SINGLE_PAC3_MSE': ('patriot_single_pac3_mse', 'PAC3_MSE', 1, 29),
}
DISPLAY = ['s400_launcher_rack', 's400_empty_canister_large', 's400_empty_canister_small',
           'patriot_launcher_rack', 'patriot_empty_canister_pac2', 'patriot_empty_canister_pac3_mse']

def rotation(a):
 x,y,z=np.radians(a);cx,sx=math.cos(x),math.sin(x);cy,sy=math.cos(y),math.sin(y);cz,sz=math.cos(z),math.sin(z)
 return np.array([[cz,-sz,0],[sz,cz,0],[0,0,1]]) @ np.array([[cy,0,sy],[0,1,0],[-sy,0,cy]]) @ np.array([[1,0,0],[0,cx,-sx],[0,sx,cx]])

def keys(anim,uid,channel):
 out=[]
 for k in anim.get('animators',{}).get(uid,{}).get('keyframes',[]):
  if k['channel']!=channel:continue
  v=[float(k['data_points'][0].get(a,0)) for a in 'xyz']
  if channel in ('position','rotation'):v[0]*=-1
  if channel=='rotation':v[1]*=-1
  if channel=='position':v=[x/16 for x in v]
  out.append([k['time'],*v])
 return sorted(out)

def sample(ks,t,default):
 if not ks:return np.array(default,dtype=float)
 if t<=ks[0][0]:return np.array(ks[0][1:])
 for a,b in zip(ks,ks[1:]):
  if t<=b[0]:return np.array(a[1:])+(np.array(b[1:])-a[1:])*(t-a[0])/(b[0]-a[0])
 return np.array(ks[-1][1:])

def matrix(n,t=0,launch=False):
 p=np.array(n['p']);a=n['launch'] if launch else n['ready']
 r=rotation(np.array(n['r'])+sample(a['r'],t,[0,0,0])) @ np.diag(sample(a['s'],t,[1,1,1]))
 m=np.eye(4);m[:3,:3]=r;m[:3,3]=p-r@p+sample(a['p'],t,[0,0,0]);return m

def clean(v):
 if isinstance(v,(float,np.floating)):return round(float(v),7)
 if isinstance(v,np.ndarray):return clean(v.tolist())
 if isinstance(v,list):return [clean(x) for x in v]
 if isinstance(v,dict):return {k:clean(x) for k,x in v.items()}
 return v

def compile_model(d):
 elems={e['uuid']:e for e in d['elements']};clips={a['name']:a for a in d.get('animations',[])}
 faces={'north':[1,0,3,2],'south':[4,5,6,7],'west':[0,4,7,3],'east':[5,1,2,6],'up':[3,7,6,2],'down':[0,1,5,4]}
 def element(e):
  x,y,z=np.array(e['from'])/16;X,Y,Z=np.array(e['to'])/16
  pts=np.array([[x,y,z],[X,y,z],[X,Y,z],[x,Y,z],[x,y,Z],[X,y,Z],[X,Y,Z],[x,Y,Z]])
  p=np.array(e.get('origin',[0,0,0]))/16;pts=(pts-p)@rotation(e.get('rotation',[0,0,0])).T+p
  quads=[]
  for name,indices in faces.items():
   f=e.get('faces',{}).get(name)
   if not f or f.get('texture') is None:continue
   q=pts[indices];n=np.cross(q[1]-q[0],q[2]-q[0]);length=np.linalg.norm(n)
   if length<1e-10:continue
   n/=length;u,v,U,V=np.array(f['uv'])/d['resolution']['width']
   uv=[[U,V],[u,V],[u,v],[U,v]];turn=int(f.get('rotation',0)//90)%4;uv=uv[turn:]+uv[:turn]
   quads.append([float(w) for pt,tex in zip(q,uv) for w in [*pt,*tex,*n]])
  return quads
 def node(g,cell=-1):
  match=re.search(r'(?:missile|tube|cap|cover|rear_cover|flame)_(\d+)',g['name'])
  if match:cell=int(match[1])-1
  launch=clips.get(f'launch_{cell+1:02}',{})
  n={'name':g['name'],'cell':cell,'p':(np.array(g.get('origin',[0,0,0]))/16).tolist(),'r':g.get('rotation',[0,0,0]),'q':[],'children':[]}
  for key,a in [('ready',clips.get('ready',{})),('launch',launch)]:
   n[key]={c:keys(a,g['uuid'],channel) for c,channel in [('p','position'),('r','rotation'),('s','scale')]}
  for child in g.get('children',[]):
   if isinstance(child,dict):n['children'].append(node(child,cell))
   else:n['q']+=element(elems[child])
  return n
 roots=[]
 for g in d['outliner']:
  if isinstance(g,dict):roots.append(node(g))
  else:roots.append({'name':'loose','cell':-1,'p':[0,0,0],'r':[0,0,0],'q':element(elems[g]),'children':[],'ready':{'p':[],'r':[],'s':[]},'launch':{'p':[],'r':[],'s':[]}})
 return roots

def walk(nodes,t=0,launch=False,parent=None):
 parent=np.eye(4) if parent is None else parent
 for n in nodes:
  m=parent@matrix(n,t,launch);yield n,m
  yield from walk(n['children'],t,launch,m)

def geometry(nodes, launcher=False):
 # Per-cell clipped hulls: conservatively enclose art inside each occupied voxel,
 # but leave gaps outside the tubes/trailer walkable. No full rectangular solid.
 boxes={};allpts=[]
 for n,m in walk(nodes):
  if launcher and n['name'].startswith(('missile','flame','cover_','cap_','rear_cover')):continue
  for q in n['q']:
   pts=np.array(q).reshape(4,8)[:,:3]@m[:3,:3].T+m[:3,3]
   pts*=np.array([-1,1,-1]);pts+=np.array([.5,0,.5]);allpts.extend(pts)
   lo=pts.min(0);hi=pts.max(0)
   # Thin panels still provide a pick/collision surface.
   hi=np.maximum(hi,lo+.015)
   for x in range(math.floor(lo[0]),math.floor(hi[0]-1e-6)+1):
    for y in range(math.floor(lo[1]),math.floor(hi[1]-1e-6)+1):
     for z in range(math.floor(lo[2]),math.floor(hi[2]-1e-6)+1):
      cell=(x,y,z);a=np.maximum(lo,cell)-cell;b=np.minimum(hi,np.array(cell)+1)-cell
      if cell in boxes:a=np.minimum(a,boxes[cell][0]);b=np.maximum(b,boxes[cell][1])
      boxes[cell]=(a,b)
 pts=np.array(allpts);lo=pts.min(0);hi=pts.max(0)
 return {'bounds':[*lo,*hi],'collision':[[*cell,*a,*b] for cell,(a,b) in boxes.items()]}

def write_json(p,d):
 p.parent.mkdir(parents=True,exist_ok=True);p.write_text(json.dumps(clean(d),separators=(',',':'))+'\n',encoding='utf8')

def main():
 parser=argparse.ArgumentParser();parser.add_argument('--source',type=Path);args=parser.parse_args()
 ids=[v[0] for v in ROUNDS.values()]+[v[0] for v in LAUNCHERS.values()]+DISPLAY
 specs={};manifest={}
 for stem in ids:
  if args.source:
   family='patriot' if stem.startswith('patriot') else 's400';src=args.source/family/stem;SOURCE.mkdir(parents=True,exist_ok=True)
   for ext in ('.bbmodel','.png'):shutil.copyfile(src/(stem+ext),SOURCE/(stem+ext))
  d=json.loads((SOURCE/(stem+'.bbmodel')).read_text(encoding='utf8'));nodes=compile_model(d)
  write_json(RES/'sam_models'/(stem+'.json'),{'nodes':nodes})
  texture=RES/'textures/sam'/(stem+'.png');texture.parent.mkdir(parents=True,exist_ok=True);shutil.copyfile(SOURCE/(stem+'.png'),texture)
  spec=geometry(nodes,stem in [v[0] for v in LAUNCHERS.values()]);specs[stem]=spec
  for enum,(model,round,cells,ticks) in LAUNCHERS.items():
   if model!=stem:continue
   ends=[];nozzles=[]
   for i in range(cells):
    name=f'missile_{i+1:02}';n,m=next((n,m) for n,m in walk(nodes,ticks/20,True) if n['name']==name)
    tail=m[:3,:3]@np.array(n['p'])+m[:3,3];axis=m[:3,:3]@np.array([0.,1.,0.]);axis/=np.linalg.norm(axis)
    center=tail+axis*ROUNDS[round][1]/2
    _,prev=next((n,m) for n,m in walk(nodes,(ticks-1)/20,True) if n['name']==name)
    old=prev[:3,:3]@np.array(n['p'])+prev[:3,3]
    ends.append([*center*np.array([-1,1,-1]),*axis*np.array([-1,1,-1]),float(np.linalg.norm(tail-old))])
    frames=[]
    for tick in range(ticks+1):
     _,mat=next((n,m) for n,m in walk(nodes,tick/20,True) if n['name']==name)
     v=mat[:3,:3]@np.array(n['p'])+mat[:3,3]
     frames.append((v*np.array([-1,1,-1])).tolist())
    nozzles.append(frames)
   spec.update(handoff=ends,nozzles=nozzles,ticks=ticks,round=round,cells=cells)
  manifest[stem]={'elements':len(d['elements']),'runtime':f'sam_models/{stem}.json'}
 write_json(RES/'sam_models/catalog.json',specs)
 write_json(SOURCE/'manifest.json',manifest)
 print('Compiled',len(ids),'SAM models and shared launcher geometry.')
 for k,v in LAUNCHERS.items():print(k,'handoff',clean(specs[v[0]]['handoff'][0]),'bounds',clean(specs[v[0]]['bounds']))

if __name__=='__main__':main()
