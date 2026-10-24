"""UR-77-inspired compact compartment game art; animation is a presentation, not a real operating model."""
from pathlib import Path
import math, json, copy
import numpy as np
from geometry import parts,mesh,box,beam,lathe,F
from pixel_atlas import atlas,cube
from exporter import export
ROOT=Path(__file__).resolve().parent
def rx(a):
 c,s=math.cos(a),math.sin(a);return np.array([[1,0,0],[0,c,-s],[0,s,c]])
def prism(g,t,poly,lo,hi,axis=0):
 axes=[a for a in range(3)if a!=axis];v=[]
 for depth in (lo,hi):
  for p in poly:
   q=[0.,0.,0.];q[axis]=depth;q[axes[0]],q[axes[1]]=p;v.append(q)
 n=len(poly);f=[]
 for j in range(1,n-1):f.extend([[0,j+1,j],[n,n+j,n+j+1]])
 for j in range(n):k=(j+1)%n;f.extend([[j,k,n+k],[j,n+k,n+j]])
 mesh(g,t,v,f)
def disc(g,t,c,r,thick,axis=0,n=12):
 axes=[a for a in range(3)if a!=axis]
 poly=[(c[axes[0]]+math.cos(a*math.tau/n)*r,c[axes[1]]+math.sin(a*math.tau/n)*r)for a in range(n)]
 prism(g,t,poly,c[axis]-thick/2,c[axis]+thick/2,axis)
def tube(g,t,points,r=.035,n=6):
 for a,b in zip(points[:-1],points[1:]):
  a=np.array(a);b=np.array(b);d=b-a;d/=np.linalg.norm(d)
  side=np.cross(d,[0,1,0]if abs(d[1])<.95 else[1,0,0]);side/=np.linalg.norm(side);up=np.cross(side,d)
  v=[p+r*(math.cos(k*math.tau/n)*side+math.sin(k*math.tau/n)*up)for p in(a,b)for k in range(n)]
  f=[]
  for k in range(n):j=(k+1)%n;f.extend([[k,j,n+j],[k,n+j,n+k]])
  mesh(g,t,v,f)
def handle(g,c,w=.18,h=.09):
 x,y,z=c;beam(g,4,[x-w/2,y,z],[x-w/2,y+h,z],.022);beam(g,4,[x+w/2,y,z],[x+w/2,y+h,z],.022);beam(g,4,[x-w/2,y+h,z],[x+w/2,y+h,z],.022)

from compartment import build_compartment,FLAP,SUPPORT_BASE,SUPPORT_TOP,TAIL
pivot,centers=build_compartment(disc,prism,tube)

groups=list(dict.fromkeys(p['group']for p in parts))
piv={g:np.zeros(3)for g in groups};piv['launch_cover']=pivot.copy()
piv['front_flap']=FLAP.copy()
piv.update({g:c.copy()for g,c in centers.items()});piv['flash_exhaust']=centers['rocket']+[0,0,TAIL];piv['flash_core']=piv['flash_exhaust'].copy()
parent={g:'chassis'for g in groups};parent['chassis']=None
parent['front_flap']='launch_cover'
parent['flash_exhaust']='rocket';parent['flash_core']='rocket'
def smooth(x):x=np.clip(x,0,1);return x*x*(3-2*x)
def pose(t):
 angle=.70*smooth(t/2.2);c=centers['rocket']
 if t<=2.6:return pivot+rx(angle)@(c-pivot),angle
 u=min(1,(t-2.6)/10.4);initial=pivot+rx(.70)@(c-pivot)
 # Game presentation only: a cubic curve with a level final tangent.
 # The tail socket, rather than the rocket centre, comes to rest at Z=-200.
 end=np.array([0.,.070,-200.75]);a=initial+rx(.70)@np.array([0.,0.,-66.])
 b=np.array([0.,.070,-155.])
 pos=(1-u)**3*initial+3*(1-u)**2*u*a+3*(1-u)*u*u*b+u**3*end
 tangent=3*(1-u)**2*(a-initial)+6*(1-u)*u*(b-a)+3*u*u*(end-b)
 return pos,math.atan2(tangent[1],-tangent[2])
times=np.unique(np.r_[np.linspace(0,28,281),2.2,2.6,13,15,18,18.55]);tracks=[]
tracks.append(('launch_cover','rotation',times,[[.70*smooth(t/2.2),0,0]for t in times]))
tracks.append(('front_flap','rotation',times,[[2.1*smooth((t-.2)/1.1),0,0]for t in times]))
tracks.append(('rocket','translation',times,[pose(t)[0]-centers['rocket']for t in times]))
tracks.append(('rocket','rotation',times,[[pose(t)[1],0,0]for t in times]))
for g in ('flash_exhaust','flash_core'):
 tracks.append((g,'scale',times,[[v,v,v]for t in times for v in [float(smooth((t-2.45)/.15)*(1-smooth((t-4.4)/.5)))]]))
for side in (-1,1):
 for prefix,start,end in [('support_',0,.65),('rod_',.45,1)]:
  ps=[];rs=[];ss=[]
  for t in times:
   a=SUPPORT_BASE*np.array([side,1,1]);b=pivot+rx(.70*smooth(t/2.2))@(SUPPORT_TOP*np.array([side,1,1])-pivot)
   d=b-a;aa=a+d*start;bb=a+d*end;v=(bb-aa)/np.linalg.norm(bb-aa)
   ps.append((aa+bb)/2);rs.append([math.atan2(v[2],v[1]),0,-math.asin(np.clip(v[0],-1,1))]);ss.append([1,np.linalg.norm(bb-aa),1])
  tracks.extend([(prefix+str(side),'translation',times,ps),(prefix+str(side),'rotation',times,rs),(prefix+str(side),'scale',times,ss)])
raise_tracks=[(g,p,ts[ts<=2.2],[v for t,v in zip(ts,vs)if t<=2.2])for g,p,ts,vs in tracks if g in ('launch_cover','front_flap','rocket') or g.startswith(('support_','rod_'))]
clips=[('deploy_line',28,tracks),('raise_launcher',2.2,raise_tracks)]
im=atlas.finish(parts)
closed=np.vstack([p['vertices']for p in parts if p['group']in ('chassis','coil','launch_cover','front_flap','rocket')])
assert np.all(closed.min(axis=0)>=np.array([-.5,0,-1])-1e-7)
assert np.all(closed.max(axis=0)<=np.array([.5,1,1])+1e-7)
assert set(centers)=={'rocket'}, 'Compartment must contain exactly one rocket'
report=export(ROOT/'models','ur77',copy.deepcopy(parts),copy.deepcopy(piv),parent,clips,im)
out=ROOT/'models/ur77';bb=json.loads((out/'model.bbmodel').read_text());bb['name']='UR-77-inspired line-charge compartment - length2-width1-height1 single round';(out/'model.bbmodel').write_text(json.dumps(bb,separators=(',',':')),encoding='utf8')
(out/'animation_markers.json').write_text(json.dumps({'scope':'stylized game-art presentation, not real operating data','deploy_line':{'raise_end':2.2,'release':2.6,'stock_empty':13,'rocket_ground_contact':13,'settled':15,'detonation_start':18,'detonation_end':18.55,'end':28},'rope':'procedural attachment; not baked in GLB/Blockbench','range_m':200,'charged_range_m':[25,200],'forward':'-Z','not_implemented':['gameplay','damage','terrain collision','track movement']},indent=2))
report['closed_bounds']={'min':closed.min(axis=0).tolist(),'max':closed.max(axis=0).tolist(),'envelope':[1,1,2]}
report['style']={'atlas':list(im.size),'primary_texels_per_block':16,'single_round':True,'static_structure_triangles':sum(len(p['faces'])for p in parts if p['group']in ('chassis','launch_cover','front_flap')),'original_textures':True,'source':'original geometry and face-painted atlas; Bread 2.6.0 visual-language study only'}
report['rope']={'type':'separate procedural continuous mesh','prototype':'preview/rope-renderer.js','baked_segment_bones':False,'game_integration':'NOT_IMPLEMENTED','texture':'models/ur77/rope.png','pixels_per_world_unit':16}
report['presentation']={'version':'native-aspect-10','range_m':200,'range_origin':'launcher centre; rocket tail socket lands at Z=-200','charged_range_m':[25,200],'uncharged_lead_m':[0,25],'duration_s':28,'detonation_s':[18,18.55],'blast_samples':45,'damage':'NOT_IMPLEMENTED; visual sample spacing is not damage spacing','fx_sources':'preview/fx/sources.json','storage':'visible coil represents packing, not a physically conserved 200m coil','terrain':'flat preview only'}
from PIL import Image
rope=Image.new('RGBA',(4,32))
for y in range(32):
 for x in range(4):
  colors=['#b5ae92','#bdb69b','#b8b196','#aca68c']
  color=colors[((x//2)+(y//2))%4]
  if y in (1,2):color=['#555e50','#6b745e','#606953','#4a5346'][x]
  rope.putpixel((x,y),tuple(bytes.fromhex(color[1:]))+(255,))
rope.save(out/'rope.png')
(out/'uv-regions.json').write_text(json.dumps([{'style':s,'size':[w,h],'rect':list(rect)}for (s,w,h),rect in atlas.regions.items()],indent=2))
(ROOT/'manifest.json').write_text(json.dumps(report,indent=2));print(json.dumps(report))
(out/'manifest.json').write_text(json.dumps(report,indent=2))
