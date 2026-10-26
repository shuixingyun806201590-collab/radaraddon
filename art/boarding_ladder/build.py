"""Original game prop. Metres = blocks; movable telescopic ladder, no runtime code."""
from pathlib import Path
import math,json,copy
import numpy as np
from geometry import Builder
from exporter import export

ROOT=Path(__file__).resolve().parent
b=Builder('boarding_ladder','战斗机登机梯')
pivots={'cart':np.zeros(3)};parents={'cart':None}
def group(name,p=(0,0,0),parent='cart'):
 pivots[name]=np.array(p,float);parents[name]=parent;return name
def box(c,s,style='green:body',g='cart'):b.box(c,s,style,g)
def beam(a,z,w=.065,d=.065,style='green',g='cart'):
 a=np.array(a,float);z=np.array(z,float);v=z-a;v/=np.linalg.norm(v)
 ref=np.array([0,0,1]) if abs(v[2])<.9 else np.array([1,0,0]);u=np.cross(v,ref);u/=np.linalg.norm(u);n=np.cross(v,u)
 pts=[p+su*u*w/2+sn*n*d/2 for p in [a,z] for su,sn in [(-1,-1),(1,-1),(1,1),(-1,1)]]
 for f in [[0,3,2,1],[4,5,6,7],[0,1,5,4],[1,2,6,5],[2,3,7,6],[3,0,4,7]]:b.face(np.array(pts)[f],style,g)
def wheel(c,r,w,g,style):
 pts=[np.array(c)+[r*math.sin(i*math.tau/12),r*math.cos(i*math.tau/12),z] for z in [-w/2,w/2] for i in range(12)]
 b.face(pts[:12],style,g);b.face(pts[12:][::-1],style,g)
 for i in range(12):j=(i+1)%12;b.face([pts[i],pts[i+12],pts[j+12],pts[j]],style,g)

# Low rectangular rolling chassis, attached forks, four tyres and brake pedals.
for z in [-.56,.56]:box([0,.36,z],[2.35,.16,.12])
for x in [-1.10,.15,1.10]:box([x,.36,0],[.13,.16,1.24])
box([.55,.47,0],[.78,.09,.86],'green:body')
box([.55,.53,0],[.55,.045,.58],'dark')
wheel_groups=[]
for i,(x,z) in enumerate([(x,z) for x in [-1,1] for z in [-.60,.60]]):
 g=group('wheel_'+str(i),(x,.15,z));wheel_groups.append(g)
 wheel([x,.15,z],.15,.10,g,'dark');wheel([x,.15,z],.078,.108,g,'metal')
 for side in [-1,1]:box([x,.26,z+side*.079],[.075,.23,.045],'metal')
 box([x,.37,z],[.18,.045,.21],'metal');box([x-.10,.23,z],[.13,.035,.10],'yellow')
# Push handle and rear ballast; no detached supports.
for x in [-.98,-.38]:beam([x,.41,.56],[x,.96,.64],.065,.065,'green')
beam([-.98,.96,.64],[-.38,.96,.64],.075,.075,'dark')
# Four stabilizing legs: slide vertically up during rolling.
for i,(x,z) in enumerate([(x,z) for x in [-.84,.84] for z in [-.74,.74]]):
 group('foot_'+str(i));box([x,.35,z*.88],[.15,.18,.34],'green')
 box([x,.19,z],[.075,.27,.075],'metal','foot_'+str(i))
 box([x,.045,z],[.26,.09,.25],'dark','foot_'+str(i))
 box([x,.40,z],[.22,.04,.045],'yellow')

# Ten nested ladder sleeves. Each successive sleeve is narrower; no scale animation.
# Bottom and top of every sleeve retain overlap even at full 3-block extension.
rise0=.48/10;run_ratio=.46;origin_x=-.78
for i in range(1,11):
 g=group('stage_'+str(i));y=.52+i*rise0;x=origin_x+(y-.52)*run_ratio
 w=.91-i*.022;size=.092-i*.004
 for z in [-w/2,w/2]:
  beam([x-.29*run_ratio,y-.29,z],[x,y,z],size,size,'metal:body',g)
  box([x-.018,y-.022,z],[.12,.07,size+.028],'green',g)
 if i<10:
  box([x-.08,y-.014,0],[.23,.028,w],'gray',g)
  box([x-.155,y+.003,0],[.065,.008,w-.08],'dark',g)
  box([x-.194,y-.013,0],[.018,.035,w],'yellow',g)
# Housing captures the fixed lower sleeves, attached directly to chassis crossmember.
for z in [-.46,.46]:
 beam([-.90,.33,z],[-.62,.94,z],.13,.13,'green:body')
box([-.72,.47,0],[.30,.07,.97],'gray')

# Top landing follows stage 10. Approach is from -X; +X edge faces aircraft.
xt=origin_x+.48*run_ratio
box([xt+.16,.955,0],[.62,.09,.86],'green','stage_10')
box([xt+.16,1.003,0],[.57,.012,.78],'gray','stage_10')
box([xt+.46,1.005,0],[.045,.028,.86],'dark','stage_10')
for z in [-.42,.42]:
 for x in [xt-.12,xt+.40]:beam([x,1.0,z],[x,1.78,z],.06,.06,'green','stage_10')
 beam([xt-.12,1.78,z],[xt+.40,1.78,z],.06,.06,'yellow','stage_10')
 beam([xt-.12,1.39,z],[xt+.40,1.39,z],.045,.045,'green','stage_10')
 beam([xt-.12,1.78,z],[xt-.42,1.30,z],.06,.06,'green','stage_10')
# Twin telescopic rear stays carry the raised platform down to the front chassis.
for side in [-1,1]:
 z=side*.37;a=np.array([.96,.44,z]);end0=np.array([xt+.35,.91,z]);end1=end0+np.array([.92,2,0])
 group('stay_'+str(side),a)
 beam(a,a+[0,.94,0],.095,.095,'green:body','stay_'+str(side))
 group('stay_mid_'+str(side),a,parent='stay_'+str(side))
 beam(a,a+[0,.94,0],.074,.074,'metal','stay_mid_'+str(side))
 group('stay_inner_'+str(side),a,parent='stay_'+str(side))
 beam(a,a+[0,.94,0],.054,.054,'metal','stay_inner_'+str(side))

def pose(h):
 out={}
 for i in range(1,11):out[('stage_'+str(i),'translation')]=np.array([(h-1)*run_ratio*i/10,(h-1)*i/10,0])
 for side in [-1,1]:
  a=np.array([.96,.44,side*.37]);end=np.array([xt+.35+(h-1)*run_ratio,h-.09,side*.37]);v=end-a;length=np.linalg.norm(v)
  out[('stay_'+str(side),'rotation')]=np.array([0,0,-math.atan2(v[0],v[1])])
  out[('stay_mid_'+str(side),'translation')]=np.array([0,(length-.94)/2,0])
  out[('stay_inner_'+str(side),'translation')]=np.array([0,length-.94,0])
 return out
times=np.linspace(0,4,65);poses=[pose(1+2*(t/4)**2*(3-2*t/4)) for t in times]
tracks=[(g,p,times.tolist(),[s[(g,p)].tolist() for s in poses]) for g,p in poses[0]]
retract=[(g,p,t,[*reversed(v)]) for g,p,t,v in tracks]
move_times=np.linspace(0,6,121);move=[]
move.append(('cart','translation',move_times.tolist(),[[.75*math.sin(t*math.tau/6),0,0] for t in move_times]))
for g in wheel_groups:move.append((g,'rotation',move_times.tolist(),[[0,0,-.75*math.sin(t*math.tau/6)/.15] for t in move_times]))
for i in range(4):move.append(('foot_'+str(i),'translation',[0,6],[[0,.16,0],[0,.16,0]]))
for (g,p),v in pose(1).items():move.append((g,p,[0,6],[v.tolist(),v.tolist()]))
report=export(ROOT/'models','boarding_ladder',copy.deepcopy(b.parts),pivots,parents,[('extend',4,tracks),('retract',4,retract),('rolling',6,move)],b.image)
report.update({'platform_height_blocks':[1,3],'style':'original olive / gray / yellow, 16 texels per block','runtime':'NOT_IMPLEMENTED','axis':'X approach / Y up / Z width','collision':'NOT_IMPLEMENTED','notes':'Continuous 1-3 block landing height; ten telescopic stages; moving demo uses retracted ladder with support feet raised.'})
(ROOT/'manifest.json').write_text(json.dumps(report,ensure_ascii=False,indent=2),encoding='utf8')
print(json.dumps(report,ensure_ascii=False,indent=2))
