"""Original pixel-style supply pallet, authored from simple game-art geometry."""
from pathlib import Path
import sys, json, copy
import numpy as np
from PIL import Image, ImageDraw
ROOT=Path(__file__).resolve().parent
sys.path.insert(0,str(ROOT.parent/'wrecks'))
from exporter import export
parts=[]
def mesh(group,tile,v,f):
    parts.append(dict(group=group,tile=tile,vertices=np.array(v,float),faces=np.array(f,int),original=0))
def box(g,t,c,s):
    v=np.array([[-1,-1,-1],[1,-1,-1],[1,1,-1],[-1,1,-1],[-1,-1,1],[1,-1,1],[1,1,1],[-1,1,1]])*np.array(s)/2+np.array(c)
    mesh(g,t,v,[[0,2,1],[0,3,2],[4,5,6],[4,6,7],[0,1,5],[0,5,4],[3,7,6],[3,6,2],[0,4,7],[0,7,3],[1,2,6],[1,6,5]])
def beam(g,t,a,b,w,h):
    a=np.array(a,float);b=np.array(b,float);axis=b-a;axis/=np.linalg.norm(axis)
    side=np.cross(axis,[0,1,0]);side/=max(np.linalg.norm(side),.001);up=np.cross(side,axis)
    v=[p+side*x*w/2+up*y*h/2 for p in (a,b) for x,y in [(-1,-1),(1,-1),(1,1),(-1,1)]]
    mesh(g,t,v,[[0,2,1],[0,3,2],[4,5,6],[4,6,7],[0,1,5],[0,5,4],[3,7,6],[3,6,2],[0,4,7],[0,7,3],[1,2,6],[1,6,5]])
def label(g,x,y,z,w=.33):
    box(g,6,[x,y,z],[w,.17,.012])
    for i in range(3):box(g,2,[x-w*.28,y+.045-i*.038,z+.009],[w*(.49 if i!=1 else .68),.014,.006])
    for i in range(5):box(g,2,[x+w*.2+i*.012,y-.047,z+.01],[.005,.035,.006])
def crate(g,c,size,paint=3):
    x,y,z=c;w,h,d=size
    box(g,2,c,[w-.035,h-.025,d-.035])
    # Plank seams and individual edge boards, not a solid featureless box.
    for i in range(4):
        yy=y-h/2+(i+.5)*h/4
        for zz in (-1,1):box(g,paint if i%2 else 4,[x,yy,z+zz*d/2],[w-.04,h/4-.014,.035])
        for xx in (-1,1):box(g,paint,[x+xx*w/2,yy,z],[.035,h/4-.014,d-.04])
    for i in range(5):box(g,paint,[x-w/2+(i+.5)*w/5,y+h/2,z],[w/5-.012,.035,d])
    for xx in (-1,1):
        for zz in (-1,1):
            box(g,5,[x+xx*(w/2-.045),y,z+zz*(d/2+.026)],[.07,h+.04,.025])
            for yy in (-.34,.34):box(g,8,[x+xx*(w/2-.045),y+yy*h,z+zz*(d/2+.044)],[.025,.025,.012])
    for zz in (-1,1):
        box(g,5,[x,y+h/2+.025,z+zz*(d/2-.055)],[w,.04,.07])
        box(g,2,[x,y+.02,z+zz*(d/2+.035)],[.23,.07,.018])
        box(g,8,[x,y+.005,z+zz*(d/2+.061)],[.19,.025,.024])
    label(g,x+w*.20,y-h*.20,z+d/2+.04)

# 120 x 100 style shipping pallet interpreted at 2.4 x 2 game units.
for x in (-.94,0,.94):
    box('chassis',0,[x,.04,0],[.23,.08,2])
    for z in (-.79,0,.79):box('chassis',1,[x,.16,z],[.25,.16,.28])
for z in (-.8,0,.8):box('chassis',1,[0,.255,z],[2.4,.07,.16])
for i in range(7):
    x=-1.04+i*.347
    box('chassis',0 if i%3 else 1,[x,.32,0],[.315,.09,2])
    for z in (-.79,.79):
        for dx in (-.09,.09):box('chassis',5,[x+dx,.368,z],[.018,.008,.018])
crate('lower_left',[-.57,.76,0],[1.04,.76,1.73])
crate('lower_right',[.55,.76,0],[.99,.76,1.73])
crate('upper_left',[-.56,1.49,.07],[1.03,.65,1.47],4)
crate('upper_right',[.55,1.49,.07],[.97,.65,1.47],3)
# Tailored draped canvas across the right box: bevelled top, uneven hanging hem.
xs=[.04,.15,.94,1.08];zs=[-.73,-.56,.58,.85]
for j in range(3):
    for i in range(3):
        verts=[]
        for a,b in [(i,j),(i+1,j),(i+1,j+1),(i,j+1)]:
            edge=a in (0,3) or b in (0,3)
            verts.append([xs[a],1.75 if edge else 1.865+.012*((a+b)%2),zs[b]])
        mesh('canvas',9 if (i+j)%3 else 10,verts,[[0,2,1],[0,3,2]])
for side in (-1,1):
    x=.04 if side<0 else 1.08
    for j in range(3):
        mesh('canvas',9,[[x,1.75,zs[j]],[x,1.75,zs[j+1]],[x+side*.018,1.40+.06*(j%2),zs[j+1]],[x+side*.018,1.43,zs[j]]],[[0,2,1],[0,3,2]])
for z in (-.73,.85):
    mesh('canvas',10,[[.04,1.75,z],[1.08,1.75,z],[1.09,1.42,z+.018*np.sign(z)],[.03,1.47,z+.018*np.sign(z)]],[[0,2,1],[0,3,2]])
    for x in (.23,.84):box('canvas',8,[x,1.50,z+.023*np.sign(z)],[.035,.035,.012])
# Two taut straps cross the load; ratchets sit on the accessible front face.
for x,top in ((-.63,1.85),(.67,1.90)):
    beam('straps',11,[x,.39,-.91],[x,1.14,-.91],.065,.022)
    beam('straps',11,[x,1.14,-.91],[x,top,-.70],.065,.022)
    box('straps',11,[x,top,.07],[.065,.022,1.54])
    beam('straps',11,[x,top,.84],[x,1.14,.91],.065,.022)
    # Vertical runs use boxes to preserve nondegenerate frames.
    box('straps',11,[x,.76,.93],[.065,.77,.025])
    box('straps',5,[x,.90,.958],[.13,.19,.05])
    box('straps',8,[x,.90,.99],[.078,.115,.026])
    box('straps',11,[x,.91,1.008],[.036,.12,.012])
    box('straps',11,[x,.53,.955],[.065,.24,.018])
    for yy in (.87,.94):box('straps',5,[x,yy,1.023],[.11,.018,.015])
# Vertical rear strap segment (the beam helper is for sloped pieces only).
parts=[p for p in parts if not (p['group']=='straps' and np.ptp(p['vertices'][:,0])<.0001)]
for x in (-.63,.67):box('straps',11,[x,.76,-.93],[.065,.77,.025])

colors=['#957147','#755335','#303b31','#5e6950','#74805f','#394641','#d0c6a1','#685744','#8c9382','#616c50','#505b43','#b4a079','#c3ac78','#29362e','#9b8357','#c9c4a5']
im=Image.new('RGBA',(256,256));d=ImageDraw.Draw(im);rng=np.random.default_rng(330)
for i,col in enumerate(colors):
    x=i%4*64;y=i//4*64;d.rectangle([x,y,x+63,y+63],fill=col)
    rgb=np.array([int(col[k:k+2],16)for k in (1,3,5)])
    for j in range(58 if i<2 else 26):
        xx=x+int(rng.integers(1,58));yy=y+int(rng.integers(1,58));delta=int(rng.choice([-14,-8,7,12]))
        d.rectangle([xx,yy,min(x+62,xx+int(rng.integers(5,22)if i<2 else rng.integers(2,7))),min(y+62,yy+(1 if i<2 else int(rng.integers(2,6))))],fill=tuple(np.clip(rgb+delta,0,255)))
groups=['chassis','lower_left','lower_right','upper_left','upper_right','canvas','straps']
piv={g:np.zeros(3)for g in groups};parent={g:None if g=='chassis'else'chassis'for g in groups}
empty=copy.deepcopy([p for p in parts if p['group']=='chassis'])
empty_report=export(ROOT/'models','empty_pallet',empty,{'chassis':np.zeros(3)},{'chassis':None},[],im)
ep=ROOT/'models/empty_pallet/model.bbmodel';ed=json.loads(ep.read_text());ed['name']='Empty wooden pallet';ep.write_text(json.dumps(ed,separators=(',',':')),encoding='utf8')
report=export(ROOT/'models','supply_pallet',parts,piv,parent,[],im)
p=ROOT/'models/supply_pallet/model.bbmodel';data=json.loads(p.read_text());data['name']='Supply pallet - original pixel model';p.write_text(json.dumps(data,separators=(',',':')),encoding='utf8')
(ROOT/'manifest.json').write_text(json.dumps({'loaded':report,'empty':empty_report},indent=2))
print(json.dumps(report))
