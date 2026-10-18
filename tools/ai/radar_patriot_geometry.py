"""Patriot revision: tall equipment cabin, forward aperture, mesh deck and braced outriggers.
The articulated lift/turntable is a game animation rig, not a reconstruction of internal machinery.
"""
import math
import numpy as np

PIVOT=(0,1.15,-2.5)

def build(m):
 base=m.group('base')
 m.box('chassis_deck',(-1.42,1.04,-2.7),(1.42,1.20,3.30),'frame',base)
 for x in [-1.20,1.03]:m.box('chassis_rail'+str(x),(x,.80,-2.8),(x+.17,1.04,3.6),'frame',base)
 for z in [-2.5,-1.4,0,1.3,2.8]:m.box('crossmember'+str(z),(-1.35,.88,z),(1.35,1.05,z+.12),'green',base)
 # Tall, recognisable electronics cabin, with separate service doors and a layered roof.
 m.box('equipment_cabin',(-1.28,1.20,-1.05),(1.28,3.32,3.08),'green',base)
 m.box('roof_seal',(-1.31,3.32,-1.08),(1.31,3.37,3.11),'dark',base)
 m.box('roof_plate',(-1.34,3.37,-1.11),(1.34,3.45,3.14),'panel',base)
 for x in [-1.31,1.23]:m.box('roof_rim'+str(x),(x,3.45,-1.08),(x+.08,3.50,3.10),'green',base)
 for z in [-1.08,3.02]:m.box('roof_end'+str(z),(-1.23,3.45,z),(1.23,3.50,z+.08),'green',base)
 for side in [-1,1]:
  x=side*1.295
  for j,(z,w) in enumerate([(-.98,.72),(-.20,.80),(.66,1.15),(1.87,1.10)]):
   m.box(f'door_{side}_{j}',(x-.018,1.31,z),(x+.018,3.21,z+w),'panel',base)
   for yy in [1.35,3.15]:m.box(f'door_trim_{side}_{j}_{yy}',(x-.026,yy,z+.03),(x+.026,yy+.035,z+w-.03),'frame',base)
   for zz in [z+.025,z+w-.055]:m.box(f'door_vertical_{side}_{j}_{zz}',(x-.027,1.38,zz),(x+.027,3.15,zz+.03),'frame',base)
   for yy in [1.58,2.83]:m.box(f'hinge_{side}_{j}_{yy}',(x-.044,yy,z+.06),(x+.044,yy+.16,z+.105),'metal',base)
   for yy in [1.66,2.77]:m.box(f'latch_{side}_{j}_{yy}',(x-.048,yy,z+w-.17),(x+.048,yy+.13,z+w-.12),'dark',base)
   m.box(f'door_split_{side}_{j}',(x-.028,2.15,z+.04),(x+.028,2.18,z+w-.04),'frame',base)
   m.box(f'lower_access_{side}_{j}',(x-.032,1.43,z+.20),(x+.032,1.74,z+.43),'green',base)
  m.box(f'warning_{side}',(x-.04,1.92,1.10),(x+.04,2.09,1.54),'yellow',base)
  for j in range(3):m.box(f'warning_ink_{side}_{j}',(x-.045,1.95+j*.035,1.14),(x+.045,1.963+j*.035,1.49),'ink',base)
  for j in range(16):m.box(f'side_rivet_{side}_{j}',(x-.036,3.24,-.95+j*.25),(x+.036,3.27,-.925+j*.25),'metal',base)
 # Roof hatch, cooling exhaust and four lifting ears.
 m.box('roof_hatch',(-.98,3.50,-.72),(.98,3.54,.66),'green',base)
 m.box('roof_hatch_handle',(-.23,3.54,-.22),(.23,3.60,-.16),'frame',base)
 for i in range(6):
  t=i/6;m.box('exhaust_slope'+str(i),(-.62+t*.12,3.50+i*.075,1.0+t*.12),(.62-t*.12,3.575+i*.075,2.05-t*.12),'frame',base)
 m.box('exhaust_dark_mouth',(-.45,3.72,.995),(.45,3.91,1.01),'dark',base)
 for x in [-1.1,1.1]:
  for z in [-.80,2.85]:
   for dx in [-.07,.05]:m.box('lift_leg'+str((x,z,dx)),(x+dx,3.50,z-.02),(x+dx+.02,3.65,z+.02),'metal',base)
   m.box('lift_bridge'+str((x,z)),(x-.07,3.63,z-.02),(x+.07,3.66,z+.02),'metal',base)
 # Dual axles with visible tread blocks, wheel rims and bolts, in the project's cuboid vocabulary.
 for z in [.65,2.18]:
  m.box('axle'+str(z),(-1.52,.55,z-.085),(1.52,.70,z+.085),'dark',base)
  for x in [-1.43,1.43]:
   g=m.group('wheel'+str((x,z)),base,(x,.58,z),(0,0,90))
   m.solid('tyre'+str((x,z)),.58-.21,.58+.21,.64,'rubber',g,x,z)
   m.solid('rim'+str((x,z)),.58-.225,.58+.225,.36,'green',g,x,z)
   m.solid('recess'+str((x,z)),.58-.23,.58+.23,.26,'dark',g,x,z)
   m.solid('hub'+str((x,z)),.58-.24,.58+.24,.17,'metal',g,x,z)
   for j in range(16):
    a=math.radians(j*22.5);y=.58+.64*math.cos(a);zz=z+.64*math.sin(a)
    m.box('tread'+str((x,z,j)),(x-.20,y-.022,zz-.075),(x+.20,y+.022,zz+.075),'dark',base,(j*22.5,0,0),(x,y,zz))
   for j in range(8):
    a=math.radians(j*45);y=.58+.21*math.cos(a);zz=z+.21*math.sin(a)
    m.box('wheel_bolt'+str((x,z,j)),(x-.247,y-.024,zz-.024),(x+.247,y+.024,zz+.024),'metal',base)
  for side in [-1,1]:
   x=side*1.43;m.box('mudguard'+str((z,side)),(x-.25,1.25,z-.72),(x+.25,1.32,z+.72),'frame',base)
 # Wide forward work platform: central deck, fine grille wings, chamfered corners and raised border.
 m.box('forward_plate',(-1.24,1.02,-4.45),(1.24,1.10,-2.65),'panel',base)
 for side in [-1,1]:
  x0,x1=sorted([side*1.24,side*1.92])
  for j in range(13):
   z=-4.4+j*.14;width=1.92-max(0,-z-4.02)*1.0;lo,hi=sorted([side*1.24,side*width])
   m.box('mesh_transverse'+str((side,j)),(lo,1.055,z),(hi,1.075,z+.022),'metal',base)
  for j in range(6):
   x=side*(1.26+j*.12);front=-4.45+max(0,abs(x)-1.5)
   m.box('mesh_longitudinal'+str((side,j)),(x-.009,1.055,front),(x+.009,1.075,-2.66),'metal',base)
  m.box('platform_side'+str(side),(side*1.92-.025,1.02,-4.02),(side*1.92+.025,1.17,-2.64),'frame',base)
  m.box('platform_front'+str(side),(min(side*1.24,side*1.50),1.02,-4.48),(max(side*1.24,side*1.50),1.15,-4.43),'frame',base)
  # Chamfered edge: rotated rectangle, exact supported 45-degree mesh.
  cx=side*1.71;cz=-4.23
  m.box('platform_chamfer'+str(side),(cx-.31,1.02,cz-.025),(cx+.31,1.17,cz+.025),'frame',base,(0,-side*45,0),(cx,0,cz))
 m.box('platform_front_edge',(-1.24,1.02,-4.48),(1.24,1.14,-4.43),'frame',base)
 # Rear tow rail and mounting hardware.
 m.box('rear_tow_deck',(-.73,1.03,3.30),(.73,1.19,3.95),'green',base)
 for x in [-.7,.58]:m.box('rear_tow_rail'+str(x),(x,.88,3.28),(x+.12,1.04,4.05),'frame',base)
 m.box('tow_coupler',(-.18,.94,3.95),(.18,1.12,4.22),'metal',base)
 legs=m.group('legs')
 for side in [-1,1]:
  for z in [-2.40,3.02]:
   g=m.group('outrigger'+str((side,z)),legs)
   # Triangulated hollow arm: top rail, diagonal lower brace, a pivot and an external jack.
   lo,hi=sorted([side*1.15,side*2.30]);m.box('arm_top'+str((side,z)),(lo,.88,z-.11),(hi,1.02,z+.11),'frame',g)
   cx=side*1.76
   m.box('arm_diagonal'+str((side,z)),(cx-.61,.61,z-.055),(cx+.61,.71,z+.055),'green',g,(0,0,-side*22.5),(cx,.66,z))
   m.box('arm_end'+str((side,z)),(side*2.30-.075,.38,z-.10),(side*2.30+.075,1.02,z+.10),'frame',g)
   m.box('jack'+str((side,z)),(side*2.30-.045,.02,z-.045),(side*2.30+.045,.70,z+.045),'metal',g)
   m.solid('foot'+str((side,z)),-.06,.02,.37,'green',g,side*2.30,z)
   m.box('jack_cap'+str((side,z)),(side*2.30-.10,.70,z-.13),(side*2.30+.10,.78,z+.13),'metal',g)
 # Visible guide rails on the cabin front; a separate animated carriage carries the turntable.
 for x in [-1.08,.96]:m.box('guide_rail'+str(x),(x,1.18,-1.22),(x+.12,3.45,-1.07),'frame',base)
 carriage=m.group('carriage',origin=PIVOT)
 for x in [-1.05,.93]:m.box('carriage_arm'+str(x),(x,1.09,-2.5),(x+.12,1.21,-1.15),'green',carriage)
 m.box('carriage_bridge',(-1.10,1.05,-2.67),(1.10,1.15,-2.33),'frame',carriage)
 turn=m.group('turntable',carriage,origin=PIVOT)
 m.solid('bearing',1.15,1.22,.47,'metal',turn,0,-2.5)
 m.box('turntable_beam',(-1.47,1.17,-2.65),(1.47,1.24,-2.35),'frame',turn)
 for x in [-1.47,1.39]:m.box('trunnion'+str(x),(x,1.16,-2.64),(x+.08,1.40,-2.36),'metal',turn)
 face=m.group('face',turn,origin=PIVOT,rotation=(15,0,0))
 def box(n,lo,hi,mat):m.box('head_'+n,tuple(np.array(lo)+PIVOT),tuple(np.array(hi)+PIVOT),mat,face)
 box('housing',(-1.38,0,-.02),(1.38,3.45,.20),'green')
 box('rear_cover',(-1.22,.22,.20),(1.22,3.25,.32),'frame')
 for x in [-1.37,1.31]:box('border'+str(x),(x,0,-.04),(x+.06,3.45,.22),'metal')
 for y in [0,3.39]:box('end_border'+str(y),(-1.31,y,-.04),(1.31,y+.06,.22),'metal')
 # Preserve circular silhouette while keeping each strip's texture at a uniform spatial scale.
 for j in range(48):
  y=.96+j*2.44/48;mid=y+2.44/96;half=math.sqrt(max(0,1.22**2-(mid-2.18)**2))
  box('main_array'+str(j),(-half,y,-.065),(half,y+2.44/48,-.024),'array')
  uv=m.tiles['array'];e=m.elements[-1]
  uw=uv[2]-uv[0];uh=uv[3]-uv[1]
  for f in ['north','south']:e['faces'][f]['uv']=[uv[0]+(1.22-half)/2.44*uw,uv[1]+(3.40-y-2.44/48)/2.44*uh,uv[0]+(1.22+half)/2.44*uw,uv[1]+(3.40-y)/2.44*uh]
 box('iff_strip',(-1.30,.72,-.085),(1.30,.96,-.021),'antenna')
 for i in range(17):box('iff_seam'+str(i),(-1.29+i*.158,.72,-.09),(-1.277+i*.158,.96,-.085),'frame')
 for x in [-.31,.07,.45,.83]:
  box('aux_panel'+str(x),(x,.25,-.06),(x+.32,.66,-.02),'panel')
  box('aux_latch'+str(x),(x+.04,.35,-.075),(x+.065,.53,-.06),'metal')
 for cx,cy,r in [(-.91,.45,.24),(.38,.13,.085),(-.11,.13,.085),(-.60,.13,.085)]:
  for j in range(8):
   y=cy-r+j*r/4;mid=y+r/8;half=math.sqrt(max(0,r*r-(mid-cy)**2))
   box('aux'+str((cx,j)),(cx-half,y,-.065),(cx+half,y+r/4,-.025),'array')
 for x in [-1.28,1.05]:box('corner_panel'+str(x),(x,3.15,-.055),(x+.23,3.37,-.02),'frame')
 for x in [-1.34,1.34]:
  for j in range(18):box('fastener'+str((x,j)),(x-.012,.08+j*.19,-.055),(x+.012,.104+j*.19,-.035),'metal')
 box('lower_label',(.71,.065,-.06),(1.19,.19,-.02),'dark')
 return base,face,legs
