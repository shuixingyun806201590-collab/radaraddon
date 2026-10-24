"""Original Bread-style cuboid launcher, 16 x 16 x 32 model units, one round."""
import math
import numpy as np
from geometry import parts,lathe
from pixel_atlas import cube,rocket_uv

PIVOT=np.array([0,12,14])/16
ROCKET=np.array([0,13.25,-.5])/16
FLAP=np.array([0,15,-15.5])/16
SUPPORT_BASE=np.array([5.75,6,9])/16
SUPPORT_TOP=np.array([5.75,14.5,-8])/16
TAIL=.75

def build_compartment(disc,prism,tube):
 # Shell fittings are pixel-painted rather than separate miniature meshes.
 cube('chassis',[-8,0,-16],[8,2,16],{'all':'base','down':'inner','up':'floor'})
 cube('chassis',[-7,2,-15],[7,3,15],{'all':'inner','up':'floor'})
 for side in (-1,1):
  x0,x1=(-8,-7)if side<0 else(7,8)
  cube('chassis',[x0,2,-16],[x1,12,16],{'all':'steel','west':'side'if side<0 else'inner','east':'side'if side>0 else'inner'})
 # A square two-pixel fairlead leaves room for the runtime rope at the front lip.
 for x0,x1 in [(-7,-1.25),(1.25,7)]:
  cube('chassis',[x0,2,-16],[x1,12,-15],{'all':'inner','north':'front','up':'steel'})
 cube('chassis',[-1.25,2,-16],[1.25,10,-15],{'all':'inner','north':'front','up':'steel'})
 for x0,x1 in [(-1.5,-1.25),(1.25,1.5)]:
  cube('chassis',[x0,10,-16],[x1,12,-14.75],'steel')
 cube('chassis',[-7,2,15],[7,12,16],{'all':'inner','south':'rear','up':'steel'})

 # Square lid, with a clear cavity for the single rocket.
 cube('launch_cover',[-8,15,-16],[8,16,16],{'all':'lip','up':'lid','down':'inner'})
 for side in (-1,1):
  x0,x1=(-8,-7)if side<0 else(7,8)
  cube('launch_cover',[x0,12,-16],[x1,15,16],{'all':'lip','east':'inner'if side<0 else'lip','west':'inner'if side>0 else'lip'})
 cube('launch_cover',[-7,12,15],[7,15,16],{'all':'inner','south':'lip'})
 cube('front_flap',[-7,12,-16],[7,15,-15],{'all':'lip','south':'inner'})

 # Readable square hinges and telescopic supports, no miniature round hardware.
 for side in (-1,1):
  x=side*5
  cube('chassis',[x-1,10,13],[x+1,12.5,15],'steel')
  cube('launch_cover',[x-1,12,13],[x+1,15,15],'steel')
  x=side*6
  cube('chassis',[x-1.25,5,8],[x+1.25,7,10],'steel')
  cube('launch_cover',[side*5.75-1,14,-9],[side*5.75+1,15,-7],'steel')
  cube('support_'+str(side),[-.5,-8,-.5],[.5,8,.5],'steel')
  cube('rod_'+str(side),[-.25,-8,-.25],[.25,8,.25],'rail')

 # One guide, with two connected saddles.
 cube('launch_cover',[-.5,11,-13],[.5,11.5,12],'rail')
 for z in (-9,5):
  cube('launch_cover',[-2,11,z-.5],[2,11.5,z+.5],'steel')
  for side in (-1,1):
   x=side*1.75
   cube('launch_cover',[x-.25,11.5,z-.5],[x+.25,15,z+.5],'steel')
   cube('launch_cover',[min(side*.5,side*1.5),12.5,z-.5],[max(side*.5,side*1.5),13,z+.5],'steel')

 # Stock and deployed line share one procedural mesh; no compressed coil or bone segments.

 c=ROCKET
 lathe('rocket',8,[(-12/16,.25/16),(-10/16,.75/16),(10/16,.75/16),(12/16,.5/16)],c,n=8)
 rocket_uv(parts[-1])
 for a in range(4):
  start=len(parts);ang=a*math.pi/2
  prism('rocket',4,[(.5/16,7/16),(1.375/16,9/16),(1.375/16,11/16),(.5/16,11/16)],-.125/16,.125/16,axis=1)
  co,si=math.cos(ang),math.sin(ang);r=np.array([[co,-si,0],[si,co,0],[0,0,1]])
  for p in parts[start:]:p['vertices']=p['vertices']@r.T+c
 lathe('flash_exhaust',14,[(0,.035),(.16,.05),(.40,0)],c+[0,0,TAIL],n=4)
 lathe('flash_core',15,[(0,.022),(.25,0)],c+[0,0,TAIL],n=4)
 return PIVOT.copy(),{'rocket':ROCKET.copy()}
