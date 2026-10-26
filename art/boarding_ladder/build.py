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
 pts=[np.array(c)+[r*math.sin(i*math.tau/8),r*math.cos(i*math.tau/8),z] for z in [-w/2,w/2] for i in range(8)]
 b.face(pts[:8],style,g);b.face(pts[8:][::-1],style,g)
 for i in range(8):j=(i+1)%8;b.face([pts[i],pts[i+8],pts[j+8],pts[j]],style,g)

# Low rectangular rolling chassis, attached forks, four tyres and brake pedals.
box([0,.375,0],[2.25,.25,1.25],'green:panel')
# Inlay the entrance tread into the deck, instead of stacking two top faces at Y=.5.
# Split only the original top plane and preserve its existing UV projection.
deck_top=b.parts.pop(3)
def deck_patch(x0,x1,z0,z1):
 v=np.array([[x0,.5,z0],[x0,.5,z1],[x1,.5,z1],[x1,.5,z0]])
 old=deck_top;v0=old['vertices'][0];eu=old['vertices'][1]-v0;ev=old['vertices'][3]-v0
 u=(v-v0)@eu/(eu@eu);vv=(v-v0)@ev/(ev@ev)
 uv0=old['uv'][0,0];uvu=old['uv'][0,1]-uv0;uvv=old['uv'][1,2]-uv0
 uv=uv0+u[:,None]*uvu+vv[:,None]*uvv;faces=np.array([[0,1,2],[0,2,3]])
 b.parts.append(dict(group='cart',tile=0,vertices=v,faces=faces,uv=uv[faces],normals=np.tile([0.,1.,0.],(4,1)),original=1))
deck_patch(-.75,1.125,-.625,.625)
deck_patch(-1.125,-.75,-.625,-.53125)
deck_patch(-1.125,-.75,.53125,.625)
box([.5,.53125,0],[.75,.0625,1.0],'gray:tread')
for z in [-.65625,.65625]:box([0,.390625,z],[2.375,.09375,.0625],'dark')
wheel_groups=[]
for i,(x,z) in enumerate([(x,z) for x in [-.875,.875] for z in [-.65625,.65625]]):
 g=group('wheel_'+str(i),(x,.1875,z));wheel_groups.append(g)
 wheel([x,.1875,z],.1875,.1875,g,'dark:tire');wheel([x,.1875,z],.09375,.203125,g,'gray')
 box([x,.375,z],[.25,.125,.3125],'green:panel')
# Push handle and rear ballast; no detached supports.
for x in [-.875,-.375]:beam([x,.50,.625],[x,.8125,.6875],.125,.125,'green')
beam([-.875,.875,.6875],[-.375,.875,.6875],.125,.125,'dark')
# Four stabilizing legs: slide vertically up during rolling.
for i,(x,z) in enumerate([(x,z) for x in [-.84,.84] for z in [-.74,.74]]):
 group('foot_'+str(i));box([x,.375,z*.88],[.25,.25,.3125],'green:panel')
 box([x,.21875,z],[.125,.3125,.125],'metal','foot_'+str(i))
 box([x,.0625,z],[.3125,.125,.3125],'dark','foot_'+str(i))

# Eight chunky nested sleeves. Broad treads and readable silhouettes, no scale animation.
# Bottom and top of every sleeve retain overlap even at full 3-block extension.
rise0=.5/8;run_ratio=.5;origin_x=-.875
for i in range(1,9):
 g=group('stage_'+str(i));y=.5+i*rise0;x=origin_x+(y-.5)*run_ratio
 w=1.0625-i*.015625;size=.21875-i*.0078125
 for z in [-w/2,w/2]:
  beam([x-.375*run_ratio,y-.375,z],[x,y,z],size,size,'green:panel',g)
 if i<8:box([x-.0625,y-.03125,0],[.3125,.0625,w],'gray:tread',g)
# Housing captures the fixed lower sleeves, attached directly to chassis crossmember.
for z in [-.53125,.53125]:
 beam([-1,.375,z],[-.75,.875,z],.25,.25,'green:panel')
# Same visible tread extent/texture as before; hidden embedded sides are unnecessary.
b.face([[-1.125,.5,-.53125],[-1.125,.5,.53125],[-.75,.5,.53125],[-.75,.5,-.53125]],'gray:tread','cart')

# Open side handrails: yellow grips, slimmer uprights, one connecting midrail.
xt=origin_x+.5*run_ratio
box([xt+.1875,.90625,0],[.75,.125,1.125],'green:panel','stage_8')
box([xt+.1875,.984375,0],[.6875,.03125,1.0],'gray:tread','stage_8')
box([xt+.578125,.9375,0],[.03125,.125,1.125],'dark','stage_8')
for z in [-.5,.5]:
 for x in [xt-.125,xt+.5]:beam([x,1.0,z],[x,1.71875,z],.09375,.09375,'green:panel','stage_8')
 beam([xt-.1875,1.765625,z],[xt+.5625,1.765625,z],.09375,.09375,'yellow:body','stage_8')
 beam([xt-.078125,1.375,z],[xt+.453125,1.375,z],.0625,.0625,'green','stage_8')
# Twin telescopic rear stays carry the raised platform down to the front chassis.
for side in [-1,1]:
 z=side*.37;a=np.array([.96,.44,z]);end0=np.array([xt+.35,.91,z]);end1=end0+np.array([.92,2,0])
 group('stay_'+str(side),a)
 beam(a,a+[0,.94,0],.21875,.21875,'green:panel','stay_'+str(side))
 group('stay_mid_'+str(side),a,parent='stay_'+str(side))
 beam(a,a+[0,.94,0],.171875,.171875,'metal:body','stay_mid_'+str(side))
 group('stay_inner_'+str(side),a,parent='stay_'+str(side))
 beam(a,a+[0,.94,0],.125,.125,'gray','stay_inner_'+str(side))

def pose(h):
 out={}
 for i in range(1,9):out[('stage_'+str(i),'translation')]=np.array([(h-1)*run_ratio*i/8,(h-1)*i/8,0])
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
for g in wheel_groups:move.append((g,'rotation',move_times.tolist(),[[0,0,-.75*math.sin(t*math.tau/6)/.1875] for t in move_times]))
for i in range(4):move.append(('foot_'+str(i),'translation',[0,6],[[0,.16,0],[0,.16,0]]))
for (g,p),v in pose(1).items():move.append((g,p,[0,6],[v.tolist(),v.tolist()]))
report=export(ROOT/'models','boarding_ladder',copy.deepcopy(b.parts),pivots,parents,[('extend',4,tracks),('retract',4,retract),('rolling',6,move)],b.image)
report.update({'revision':4,'platform_height_blocks':[1,3],'style':'chunky Minecraft olive / gray / muted yellow, 16 texels per block','runtime':'NOT_IMPLEMENTED','axis':'X approach / Y up / Z width','collision':'NOT_IMPLEMENTED','notes':'Continuous 1-3 block landing height; eight chunky telescopic stages; moving demo uses retracted ladder with support feet raised.'})
(ROOT/'manifest.json').write_text(json.dumps(report,ensure_ascii=False,indent=2),encoding='utf8')
print(json.dumps(report,ensure_ascii=False,indent=2))
