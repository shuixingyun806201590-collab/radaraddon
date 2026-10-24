"""Original CATFAE-inspired Minecraft prop. External game art, not a functional design."""
from pathlib import Path
import math, json, copy, hashlib
import numpy as np
from geometry import parts,mesh,box,lathe
from pixel_atlas import atlas,cube
from exporter import export

ROOT=Path(__file__).resolve().parent
def rx(a):
 c,s=math.cos(a),math.sin(a);return np.array([[1,0,0],[0,c,-s],[0,s,c]])
def smooth(t):
 t=np.clip(t,0,1);return t*t*(3-2*t)

# Chunky skid and six complete transverse cradle beams. Dimensions are game blocks.
cube('base',[-22,2,-28],[22,4,28],{'all':'base','up':'floor'})
for x in (-17,17):
 cube('base',[x-3,0,-27],[x+3,2,27],'steel')
for x in (-22,20):
 cube('base',[x,4,-28],[x+2,10,28],{'all':'steel','east':'side','west':'side'})
for z in (-28,26):cube('base',[-20,4,z],[20,9,z+2],{'all':'front','up':'steel'})
for x in (-21,19):
 for z in (-25,23):cube('base',[x,9,z],[x+2,12,z+2],'steel')
for x in (-23,21):
 for z in (-22,20):cube('base',[x,2,z],[x+2,4,z+4],'base')

rows=[4,3,4,3,4,3];centers=[];muzzles=[]
angle=math.radians(-22.5);rot=rx(angle);axis=rot@np.array([0,1,0])
def surface_uv(p,center,style='steel'):
 # Per planar face projection at 16 texels per block, cached by face extent.
 v=p['vertices'];f=p['faces'];uv=np.zeros((len(f),3,2))
 for i,face in enumerate(f):
  q=v[face];normal=np.abs(np.cross(q[1]-q[0],q[2]-q[0]));axes=[a for a in range(3)if a!=np.argmax(normal)]
  lo=q[:,axes].min(axis=0);span=np.ptp(q[:,axes],axis=0)
  x,y,w,h=atlas.region(style,max(1,span[0]*16),max(1,span[1]*16))
  uv[i,:,0]=x+(q[:,axes[0]]-lo[0])/max(span[0],1e-6)*w
  uv[i,:,1]=y+(q[:,axes[1]]-lo[1])/max(span[1],1e-6)*h
 p['uv']=uv

def tube(c):
 # Eight real sides; open muzzle, dark inner wall and visible bottom.
 rings=[(0,.245),(1.23,.245),(1.23,.200),(.10,.200)]
 v=[[r*math.cos(a),y,r*math.sin(a)] for y,r in rings for a in np.arange(8)*math.tau/8+math.pi/8]
 f=[]
 for k in range(3):
  for j in range(8):
   a=k*8+j;b=k*8+(j+1)%8;d=a+8;e=b+8;f.extend([[a,d,e],[a,e,b]])
 v.append([0,.10,0])
 for j in range(8):f.append([32,24+j,24+(j+1)%8])
 mesh('rack',0,v,f);p=parts[-1];uv=np.zeros((len(f),3,2))
 for i,face in enumerate(p['faces']):
  if i<16:
   x,y,w,h=atlas.region('tube',3,20)
   for j,idx in enumerate(face):uv[i,j]=[x+(0 if idx%8==i//2 else w),y+(1.23-p['vertices'][idx,1])/1.23*h]
  else:uv[i]=atlas.swatches[11 if i<32 else 2]
 p['uv']=uv;p['vertices']=p['vertices']@rot.T+c
 # Two thick squared mounting collars actually intersect each tube.
 for height in (.18,.63):
  center=np.array(c)+axis*height
  cube('rack',(center-np.array([.27,.055,.27]))*16,(center+np.array([.27,.055,.27]))*16,'steel')

for row,n in enumerate(rows):
 z=-1.27+row*.50
 cube('rack',[-19,4,z*16-2.4],[19,6,z*16+2.4],'steel')
 for col in range(n):
  c=np.array([(col-(n-1)/2)*.57,.34,z]);tube(c)
  start=c+axis*.78;centers.append(start);muzzles.append(c+axis*1.23)
  g='round_%02d'%(len(centers)-1)
  # Faceted short canister, broad yellow recognition band, small tail paddles.
  before=len(parts)
  lathe(g,0,[(-.45,.125),(-.38,.18),(.25,.18),(.32,.12),(.34,.06)],n=8)
  p=parts[-1];surface_uv(p,[0,0,0],'round')
  lathe(g,0,[(-.27,.183),(-.19,.183)],n=8);parts[-1]['uv']=np.tile(atlas.swatches[9],(len(parts[-1]['faces']),3,1))
  for a in (0,math.pi/2):
   box(g,0,[0,0,-.40],[.34,.025,.16]);p=parts[-1]
   ca,sa=math.cos(a),math.sin(a);p['vertices']=p['vertices']@np.array([[ca,-sa,0],[sa,ca,0],[0,0,1]]).T
  # Local +Z points along launch axis.
  orient=rx(-math.pi/2+angle)
  for p in parts[before:]:p['vertices']=p['vertices']@orient.T+start

# Connected raised side brace posts and a broad rear panel with painted readouts.
for side in (-1,1):
 x=side*20
 for z in (-18,17):cube('base',[x-1,7,z-1],[x+1,13,z+1],'steel')
 cube('base',[x-1,12,-20],[x+1,14,21],'rail')
cube('base',[-7,4,25],[7,12,28],{'all':'steel','south':'controls'})

groups=list(dict.fromkeys(p['group']for p in parts))
piv={g:np.zeros(3)for g in groups};piv['rack']=np.array([0,.25,0])
parent={g:'base'for g in groups};parent['base']=None
for i,c in enumerate(centers):piv['round_%02d'%i]=c.copy()

DURATION=17.5
def flight(i,t,single=False):
 start=centers[i];release=1.0+(0 if single else i*.24)
 if t<=release:return start.copy(),0.,1.
 u=(t-release)/4.2
 end=np.array([((i%3)-1)*4+1.2*math.sin(i*4),.3,-38-2.2*i])
 a=start+axis*10
 b=end+np.array([0,14,12])
 u=min(1,u)
 p=(1-u)**3*start+3*(1-u)**2*u*a+3*(1-u)*u*u*b+u**3*end
 tangent=3*(1-u)**2*(a-start)+6*(1-u)*u*(b-a)+3*u*u*(end-b)
 # Turn the pre-oriented mesh naturally with the trajectory; no flight solver.
 pitch=math.atan2(tangent[2],tangent[1])-angle
 return p,pitch,1-float(smooth((t-release-4.15)/.06))

def tracks(single=False):
 ts=np.unique(np.r_[np.arange(0,DURATION+.025,.05),[1+i*.24 for i in range(21)]])
 result=[]
 for i in range(1 if single else 21):
  states=[flight(i,t,single)for t in ts];g='round_%02d'%i
  result.extend([(g,'translation',ts,[p-centers[i]for p,r,s in states]),(g,'rotation',ts,[[r,0,0]for p,r,s in states]),(g,'scale',ts,[[s,s,s]for p,r,s in states])])
 return result

im=atlas.finish(parts);vertices=np.vstack([p['vertices']for p in parts]);assert np.isfinite(vertices).all()
report=export(ROOT/'models','catfae',copy.deepcopy(parts),copy.deepcopy(piv),parent,[('salvo',DURATION,tracks()),('single_fire',DURATION,tracks(True)),('idle',1,[])],im)
out=ROOT/'models/catfae'
report.update({'style':'Original Bread-inspired pixel art','scope':'stylized standalone CATFAE-inspired launcher; not a restored AAV installation','rounds':21,'rows':rows,'bounds':{'min':vertices.min(0).tolist(),'max':vertices.max(0).tolist()},'texels_per_block':16,'atlas':list(im.size),'game_integration':'NOT_IMPLEMENTED'})
(out/'manifest.json').write_text(json.dumps(report,indent=2),encoding='utf8')
markers={'duration':DURATION,'centers':[c.tolist()for c in centers],'muzzles':[c.tolist()for c in muzzles],'axis':axis.tolist(),'release':[1+i*.24 for i in range(21)],'flight_duration':4.2,'scope':'timings, distances, support and rack layout are game presentation choices; no real weapon engineering'}
(out/'animation_markers.json').write_text(json.dumps(markers,indent=2),encoding='utf8')
print(json.dumps(report))
