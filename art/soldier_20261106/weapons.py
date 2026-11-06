"""Stylized exterior-only game meshes. Coordinates are art pixels, not plans.

Three recognizable silhouettes; no internal/operating components. All sloped
wood pieces and curved-magazine sections have actual planar mesh surfaces.
"""
import math
import numpy as np

def weapon(m,kind,parent='root'):
 m.group('weapon',(0,0,0),parent);m.group('magazine',(0,0,-1.6),'weapon')
 prefix={'rifle':'ak47','lmg':'pkm','svd':'svd'}[kind]
 def box(n,lo,hi,mat='gunmetal',bone='weapon'):
  return m.box(prefix+'_'+n,lo,hi,mat,bone,2)
 def solid(n,vs,fs,mat='gunmetal',bone='weapon'):
  # Every primitive is convex; orient faces away from its interior.
  center=np.mean(vs,axis=0);out=[]
  for f in fs:
   p=np.array([vs[i] for i in f]);normal=np.cross(p[1]-p[0],p[2]-p[0])
   if np.dot(normal,p.mean(0)-center)<0:f=list(reversed(f))
   out.append(f)
  return m.mesh(prefix+'_'+n,vs,out,mat,bone,2)
 def profile(n,points,width,mat='gunmetal',bone='weapon',x=0):
  vs=[[x+side*width/2,y,z] for side in [-1,1] for z,y in points];k=len(points)
  fs=[[i,(i+1)%k,(i+1)%k+k,i+k] for i in range(k)]
  # Quads for four-point profiles; triangle fan only on convex end caps.
  for off in [0,k]:
   if k==4:fs.append([off+i for i in range(k)])
   else:fs.extend([[off,off+i,off+i+1] for i in range(1,k-1)])
  return solid(n,vs,fs,mat,bone)
 def tube(n,z0,z1,r,y=1.5,x=0,mat='gunmetal',bone='weapon',r1=None):
  vs=[]
  for z,rad in [(z0,r),(z1,r if r1 is None else r1)]:
   vs.extend([[x+rad*math.cos(math.pi/8+i*math.pi/4),y+rad*math.sin(math.pi/8+i*math.pi/4),z] for i in range(8)])
  fs=[[i,(i+1)%8,(i+1)%8+8,i+8] for i in range(8)]
  for off in [0,8]:fs.extend([[off,off+i,off+i+1] for i in range(1,7)])
  return solid(n,vs,fs,mat,bone)
 def ring_profile(n,outer,inner,width,mat):
  # One closed mesh around a real hole. Separate overlapping wood rails
  # produced coplanar faces/black patches in the clay preview.
  k=len(outer);assert len(inner)==k
  vs=[[side*width/2,y,z] for side in [-1,1] for z,y in outer+inner];faces=[]
  def face(ids,direction):
   ps=np.array([vs[j] for j in ids])
   if np.dot(np.cross(ps[1]-ps[0],ps[2]-ps[0]),direction)<0:ids=list(reversed(ids))
   faces.append(ids)
  oc=np.mean([[0,y,z] for z,y in outer],axis=0);ic=np.mean([[0,y,z] for z,y in inner],axis=0)
  for i in range(k):
   j=(i+1)%k
   face([i,j,k+j,k+i],[-1,0,0]);face([2*k+i,2*k+j,3*k+j,3*k+i],[1,0,0])
   ids=[i,j,2*k+j,2*k+i];face(ids,np.mean([vs[a] for a in ids],axis=0)-oc)
   ids=[k+i,k+j,3*k+j,3*k+i];face(ids,ic-np.mean([vs[a] for a in ids],axis=0))
  return m.mesh(prefix+'_'+n,vs,faces,mat,'weapon',2)
 def strip(n,a,b,width,depth,mat='gunmetal',x=0,bone='weapon'):
  a=np.array(a);b=np.array(b);v=b-a;normal=np.array([-v[1],v[0]])/np.linalg.norm(v)*depth/2
  return profile(n,[a-normal,b-normal,b+normal,a+normal],width,mat,bone,x)
 def guard(z=-.85):
  # Open trigger guard: three joined metal strips, no black rectangle.
  box('guard_front',(-.24,-.7,z-1.4),(.24,.55,z-1.15))
  box('guard_bottom',(-.24,-.85,z-1.4),(.24,-.6,z+.35))
  strip('trigger',(z-.15,.45),(z-.4,-.45),.22,.15)
 def mag(sections,width=.95):
  # Adjacent trapezoids share edges, giving a continuous bent silhouette.
  for i,(a,b) in enumerate(zip(sections,sections[1:])):
   y,z,d=a;Y,Z,D=b
   profile('magazine_'+str(i),[(z-d/2,y),(z+d/2,y),(Z+D/2,Y),(Z-D/2,Y)],width,'gunmetal','magazine')
  y,z,d=sections[-1];box('magazine_foot',(-width*.57,y-.15,z-d/2-.12),(width*.57,y+.09,z+d/2+.12),'gunmetal','magazine')
 if kind=='rifle':
  box('receiver',(-.7,.45,-4.5),(.7,2.05,1.8))
  profile('dust_cover',[(1.9,2.04),(-4.5,2.04),(-3.9,2.58),(1.3,2.58)],1.18)
  profile('wood_stock',[(1.65,1.95),(6.75,1.05),(6.75,-1.05),(5.7,-1.15),(1.65,.55)],1.16,'wood')
  profile('buttplate',[(6.65,1.1),(7,1.04),(7,-1.1),(6.65,-1.15)],1.32,'boot')
  profile('wood_grip',[(-.5,.7),(.5,.6),(1.1,-1.65),(-.12,-1.65)],.95,'wood_dark')
  profile('lower_handguard',[(-4.5,1.65),(-8.2,1.65),(-8.1,.5),(-4.8,.3)],1.52,'wood')
  tube('upper_handguard',-7.8,-4.6,.57,2.12,mat='wood')
  box('handguard_band',(-.83,.48,-8.4),(.83,2.6,-8.04))
  tube('barrel',-13.6,-7.9,.28,1.5)
  tube('gas_tube',-10.7,-7.6,.3,2.17)
  profile('gas_block',[(-10.9,1.22),(-10.9,2.45),(-10.5,2.45),(-9.9,1.22)],.72)
  tube('muzzle',-14.25,-13.45,.4,1.5)
  tube('bore',-14.28,-14.25,.2,1.5,mat='boot')
  profile('front_sight_base',[(-13.3,1.35),(-13.15,3.05),(-12.7,3.05),(-12.5,1.35)],.45)
  for x in [-.52,.34]:box('sight_ear_'+str(x),(x,2.65,-13.18),(x+.18,3.2,-12.65))
  box('rear_sight',(-.45,2.48,-4.65),(.45,2.84,-3.55))
  tube('cleaning_rod',-13.5,-8.05,.095,.93)
  strip('selector',(1,1.35),(-2.5,1.85),.14,.18,x=.77)
  box('charging_handle',(.65,1.78,-2.65),(1.22,2.08,-2.1))
  # Shallow milled receiver panel is geometry, not camouflage/noise.
  box('receiver_recess',(-.715,.9,-4),(-.7,1.36,-1.65),'boot')
  guard()
  mag([(.5,-2.9,1.7),(-1.3,-2.85,1.8),(-3,-3.3,1.85),(-4.55,-4.2,1.8)])
 elif kind=='lmg':
  box('receiver',(-.9,.45,-6.3),(.9,2.35,1.8))
  profile('top_cover',[(1.85,2.3),(-6.4,2.3),(-6.15,2.8),(1.3,2.8)],1.85)
  # Open wood stock, with sloped top and bottom rails and rear bridge.
  profile('stock_neck',[(1.6,1.9),(3.05,1.6),(3.3,-.6),(2.85,-.65),(1.6,.45)],1.06,'wood_dark')
  ring_profile('stock',[(2.8,1.6),(6.95,1.15),(6.95,-1.25),(2.9,-.45)],[(3.5,.75),(6.2,.43),(6.2,-.55),(3.5,-.05)],1.18,'wood_dark')
  profile('buttplate',[(6.9,1.2),(7.25,1.16),(7.25,-1.3),(6.9,-1.3)],1.35,'boot')
  profile('grip',[(-.55,.7),(.55,.65),(.82,-1.8),(-.3,-1.8)],1.05,'wood_dark')
  guard(-.8)
  tube('barrel',-19.8,-6.1,.35,1.6)
  tube('barrel_root',-9.3,-6.05,.52,1.6)
  tube('gas_tube',-15.7,-6.15,.28,.52)
  profile('gas_block',[(-16.2,.3),(-16.2,1.9),(-15.5,1.9),(-15.2,.3)],.75)
  tube('muzzle',-21,-19.6,.52,1.6,r1=.36)
  tube('bore',-21.025,-21,.26,1.6,mat='boot')
  box('front_sight',(-.23,1.7,-18.2),(.23,3.1,-17.7))
  for x in [-.46,.28]:box('sight_ear_'+str(x),(x,2.9,-18.3),(x+.18,3.4,-17.7))
  box('rear_sight',(-.4,2.76,-5.3),(.4,3.12,-4.4))
  # Carry handle is attached ahead of receiver, leaving an actual gap below grip.
  strip('carry_handle_stem',(-6.9,1.7),(-8.6,3.7),.42,.38)
  profile('carry_handle_grip',[(-8.45,3.3),(-10.5,3.65),(-10.5,4.2),(-8.15,3.9)],.7,'boot')
  for x in [-.9,.9]:
   strip('bipod_leg_'+str(x),(-16,.6),(-10.4,-.35),.28,.28,x=x)
   box('bipod_foot_'+str(x),(x-.24,-.57,-10.6),(x+.24,-.22,-10.04))
  box('bipod_collar',(-1.1,.1,-16.25),(1.1,.8,-15.7))
  box('feed_port',(-1.05,1.25,-4.5),(-.88,2.15,-2.1))
  box('box_magazine',(-1.35,-3.7,-4.65),(1.35,.55,-1.1),'stock','magazine')
  box('box_lid',(-1.45,.25,-4.8),(1.45,.65,-.95),'stock','magazine')
  for x in [-1.4,1.35]:
   for z in [-4,-2.1]:box('box_rib_'+str(x)+'_'+str(z),(x,-3.3,z),(x+.05,.1,z+.16),'stock','magazine')
  box('box_latch',(-.35,-.2,-4.86),(.35,.48,-4.8),'gunmetal','magazine')
  box('side_handle',(.89,1.2,-2.3),(1.45,1.55,-1.8))
 elif kind=='svd':
  box('receiver',(-.64,.45,-5.1),(.64,2.05,1.75))
  profile('cover',[(1.8,2.05),(-5.1,2.05),(-4.6,2.42),(1.3,2.42)],1.2)
  # Four wood pieces surround a real thumbhole, not a painted cutout.
  ring_profile('stock',[(-.5,.65),(1.6,1.85),(7.35,1.2),(7.35,-1.4),(.2,-1.75)],[(1.1,.2),(2.2,.94),(6.2,.5),(6.45,-.4),(1.1,-.85)],1.2,'wood')
  profile('cheek_pad',[(3.25,1.57),(6.7,1.22),(6.65,1.9),(3.3,2.2)],1.45,'boot')
  box('buttpad',(-.72,-1.5,7.25),(.72,1.4,7.65),'boot')
  guard()
  tube('barrel_root',-12.4,-4.7,.32,1.48)
  # Two vented wooden side shells: slots remain open between ribs.
  for x in [-.64,.64]:
   box('foreend_lower_'+str(x),(x-.21,.45,-11.7),(x+.21,1.2,-5),'wood')
   box('foreend_upper_'+str(x),(x-.21,1.75,-11.6),(x+.21,2.2,-5),'wood')
   for j,z in enumerate([-11.7,-9.8,-7.9,-6]):
    box('foreend_rib_'+str(x)+'_'+str(j),(x-.21,1.2,z),(x+.21,1.75,z+.65),'wood')
  box('foreend_front_band',(-.9,.42,-11.95),(.9,2.22,-11.65))
  box('foreend_rear_band',(-.9,.42,-5.22),(.9,2.22,-4.94))
  tube('gas_tube',-14.25,-11.75,.27,2)
  profile('gas_block',[(-14.65,1.2),(-14.4,2.3),(-13.95,2.3),(-13.8,1.2)],.7)
  tube('barrel',-21.6,-11.8,.25,1.48)
  tube('flash_hider',-23.05,-21.4,.36,1.48)
  tube('bore',-23.08,-23.05,.2,1.48,mat='boot')
  box('front_sight',(-.2,1.7,-21.45),(.2,2.9,-20.95))
  for x in [-.43,.27]:box('sight_ear_'+str(x),(x,2.65,-21.5),(x+.16,3.1,-20.9))
  # Side-mounted PSO-style scope and bracket, visibly offset to the left.
  box('optic_side_rail',(-1.02,.92,-2.7),(-.63,1.48,1.1))
  box('optic_mount',(-1.08,1.15,-2.4),(-.72,3.35,-.5))
  box('optic_bridge',(-.72,3,-2.4),(.15,3.44,-.5))
  tube('optic_tube',-4.6,.25,.36,3.7,x=-.36)
  tube('optic_objective',-6,-4.3,.6,3.7,x=-.36,r1=.38)
  tube('optic_eyecup',.05,1.55,.52,3.7,x=-.36,mat='boot',r1=.68)
  tube('objective_glass',-6.015,-6,.45,3.7,x=-.36,mat='lens')
  box('elevation_turret',(-.71,4,-2),(-.01,4.5,-1.2))
  box('side_turret',(-1.12,3.35,-2),(-.65,4.02,-1.22))
  mag([(.5,-2.85,1.55),(-1.2,-2.85,1.65),(-2.2,-3.15,1.7)],.9)
