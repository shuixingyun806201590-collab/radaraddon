"""Verba-inspired exterior game art, in arbitrary model pixels. No internals."""
import math
import numpy as np

class Shapes:
 def __init__(self,m,prefix,parent):self.m=m;self.prefix=prefix;self.parent=parent
 def box(self,n,a,b,mat='stock'):return self.m.box(self.prefix+n,a,b,mat,self.parent,2)
 def solid(self,n,vs,faces,mat):
  center=np.mean(vs,axis=0);fs=[]
  for f in faces:
   p=np.array([vs[i] for i in f]);normal=np.cross(p[1]-p[0],p[2]-p[0])
   if np.dot(normal,p.mean(0)-center)<0:f=list(reversed(f))
   fs.append(f)
  return self.m.mesh(self.prefix+n,vs,fs,mat,self.parent,2)
 def profile(self,n,points,width,mat='stock',x=0):
  k=len(points);vs=[[x+side*width/2,y,z] for side in [-1,1] for z,y in points];fs=[[i,(i+1)%k,(i+1)%k+k,i+k] for i in range(k)]
  for off in [0,k]:
   if k==4:fs.append([off+i for i in range(k)])
   else:fs.extend([[off,off+i,off+i+1] for i in range(1,k-1)])
  return self.solid(n,vs,fs,mat)
 def tube(self,n,z0,z1,r,y=0,x=0,mat='stock',r1=None):
  vs=[]
  for z,rad in [(z0,r),(z1,r if r1 is None else r1)]:vs.extend([[x+rad*math.cos(math.pi/8+i*math.pi/4),y+rad*math.sin(math.pi/8+i*math.pi/4),z] for i in range(8)])
  fs=[[i,(i+1)%8,(i+1)%8+8,i+8] for i in range(8)]
  for off in [0,8]:fs.extend([[off,off+i,off+i+1] for i in range(1,7)])
  return self.solid(n,vs,fs,mat)
 def ring(self,n,z0,z1,r,inner,y,mat='stock'):
  vs=[]
  for z in [z0,z1]:
   for radius in [r,inner]:vs.extend([[radius*math.cos(math.pi/8+i*math.pi/4),y+radius*math.sin(math.pi/8+i*math.pi/4),z] for i in range(8)])
  fs=[]
  for i in range(8):
   j=(i+1)%8
   fs.extend([[i,j,16+j,16+i],[8+j,8+i,24+i,24+j],[j,i,8+i,8+j],[16+i,16+j,24+j,24+i]])
  # Outer ring order has outward normals; explicit hole winding is opposite.
  return self.m.mesh(self.prefix+n,vs,fs,mat,self.parent,2)

def launcher(m):
 m.group('weapon',(0,0,0),'root');m.group('magazine',(0,0,-1.6),'weapon');s=Shapes(m,'verba_','weapon')
 s.tube('main_tube',-5.7,24.6,.94,3.4,mat='tube_olive')
 s.tube('front_housing',-6.4,-3.0,1.12,3.4,mat='tube_olive')
 s.ring('front_rim',-7.1,-6.35,1.3,.86,3.4,'tube_olive')
 s.tube('front_recess',-6.34,-6.25,.86,3.4,mat='boot')
 s.ring('rear_rim',24.4,25.2,1.16,.7,3.4,'gunmetal')
 s.tube('rear_recess',24.35,24.4,.7,3.4,mat='boot')
 for n,z in enumerate([-3.2,3.6,21.5]):s.tube('clamp_'+str(n),z,z+.28,1.02,3.4,mat='stock')
 s.profile('control_housing',[(-.7,2.65),(4.3,2.6),(4.3,-.65),(1.0,-.65)],1.75,'control_olive')
 s.profile('trigger_grip',[(-.55,.95),(.65,.95),(.85,-1.65),(-.35,-1.65)],1.0,'control_olive')
 s.box('trigger_guard_front',(-.22,-.75,-1.55),(.22,1.0,-1.3),'gunmetal')
 s.box('trigger_guard_bottom',(-.22,-.95,-1.55),(.22,-.7,-.25),'gunmetal')
 s.tube('front_lower_unit',-6.1,-3.3,.72,.55,mat='tube_olive')
 s.tube('front_lower_collar',-4.1,-2.65,.86,.55,mat='boot')
 s.box('front_unit_mount',(-.55,.4,-4),(.55,2.55,-2.9),'control_olive')
 s.profile('shoulder_pad',[(4.7,.35),(7.5,.35),(7.5,2.65),(4.7,2.65)],2.8,'boot')
 s.box('sight_side_rail',(-1.4,2.8,-2.65),(-.85,3.3,1.2),'gunmetal')
 s.profile('sight_mount',[(-2.2,3.1),(-1.3,3.1),(-.6,4.45),(-1.4,4.45)],.38,'gunmetal',-1.3)
 s.tube('sight_body',-3.6,-.65,.43,4.4,x=-1.3,mat='gunmetal')
 s.tube('sight_front',-3.65,-3.58,.31,4.4,x=-1.3,mat='lens')
 s.tube('sight_eyecup',-.75,.15,.54,4.4,x=-1.3,mat='boot')
 s.box('rear_sight_post',(-.19,4.15,1.2),(.19,4.7,1.65),'gunmetal')
 s.box('front_sight_post',(-.18,4.35,-5.9),(.18,4.95,-5.5),'gunmetal')
 s.box('control_panel',(.875,.35,1.4),(.98,1.9,3.3),'stock')
 s.box('control_panel_latch',(.98,.75,2.1),(1.12,1.25,2.55),'gunmetal')
 s.box('carry_lug_front',(.65,3.2,4.1),(1.22,3.7,4.65),'stock')
 s.box('carry_lug_rear',(.65,3.2,20),(1.22,3.7,20.55),'stock')
 # A short fixed handle is attached at both ends; not a floating sling.
 s.box('carry_handle',(.9,3.65,4.25),(1.26,4.02,6.9),'boot')
 s.box('carry_handle_rear_support',(.65,3.2,6.5),(1.26,3.7,6.9),'stock')

def missile(m):
 m.group('weapon',(0,0,0),'root');s=Shapes(m,'verba_missile_','weapon')
 s.tube('body',-11.7,11.2,.56,mat='missile_grey')
 s.tube('forward_section',-14.9,-11.6,.6,mat='missile_grey',r1=.56)
 s.tube('nose_window',-15.45,-14.85,.32,mat='lens',r1=.6)
 s.tube('nose_probe',-16.7,-15.4,.1,mat='gunmetal')
 for i,z in enumerate([-11.1,-8.8,-5.0,9.5]):s.tube('band_'+str(i),z,z+.22,.58,mat='gunmetal' if i==0 else 'missile_light')
 s.tube('tail_collar',10.9,11.55,.65,mat='gunmetal');s.tube('tail_recess',11.55,11.65,.35,mat='boot')
 # Four small front fins and four tail fins, shown in an exterior flight pose.
 for row,z,span,length in [('front',-10.5,1.55,1.25),('tail',9.65,1.75,1.7)]:
  for i in range(4):
   angle=math.pi/4+i*math.pi/2;radial=np.array([math.cos(angle),math.sin(angle),0]);tangent=np.array([-math.sin(angle),math.cos(angle),0]);vs=[]
   profile=[(.47,z),(span,z+.35),(span,z+length),(.47,z+length+.3)]
   for side in [-1,1]:
    for r,zz in profile:vs.append((r*radial+np.array([0,0,zz])+side*.07*tangent).tolist())
   s.solid(row+'_fin_'+str(i),vs,[[0,1,2,3],[4,5,6,7],[0,4,5,1],[1,5,6,2],[2,6,7,3],[3,7,4,0]],'missile_light')
