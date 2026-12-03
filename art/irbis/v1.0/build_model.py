"""N035 Irbis-inspired exterior prop: faceted array and open mechanical support.
Original game art. Dimensions and mechanical details are artistic simplifications.
"""
from model_helpers import *

pal['mint']=[(66,92,79),(104,135,116),(145,177,151),(183,204,174)]
tile('mint','mint')
tiles['array_face']=(64,64)
for y in range(64):
 for x in range(64):
  # Repeated small cells, no continuous dark bands or photographic noise.
  level=((x//4)+2*(y//4))%3
  c=[(164,150,83),(160,146,80),(168,153,85)][level]
  if y>=48 and x>=28:c=tuple(v-6 for v in c)
  draw.point((64+x,64+y),fill=c)
for row,y in enumerate(range(2,62,4)):
 for x in range(2,61,4):
  xx=x+(row%2)
  draw.rectangle((64+xx,64+y,64+xx+1,64+y+1),fill=(123,117,65))
  draw.point((64+xx,64+y),fill=(207,188,107))
  draw.point((64+xx+2,64+y+1),fill=(181,166,92))

cy=8.3
# The array's front is visually distinct from Bars: gold cells, no projecting T fittings.
drum('gold_array_plate',[(-11.94,7.40),(-11.57,7.40)],'ochre','antenna',cy=cy,n=16,front='array_face')
m=meshes[-1]
for f in m['f']:
 if all(abs(m['v'][q][2]+11.94)<1e-5 for q in f['v']):
  f['uv']=[[96-4*m['v'][q][0],96-4*(m['v'][q][1]-cy)] for q in f['v']]
ring('array_gold_lip',7.26,7.54,-12,-11.56,'ochre','antenna',cy=cy,n=16)
ring('array_mint_shroud',7.11,7.60,-11.54,-9.36,'mint','antenna',cy=cy,n=16)
ring('array_rear_band',6.95,7.58,-9.34,-8.96,
     [c for i in range(16) for c in [(['red'] if i in [0,1,6,7,8,9,14,15] else ['steel'])[0]]*4],
     'antenna',cy=cy,n=16)
drum('array_backplate',[(-9.0,6.96),(-8.51,6.70)],'steel','antenna',cy=cy,n=16)
for i in range(8):
 a=2*math.pi*(i+.5)/8;x=7.15*math.cos(a);y=cy+7.15*math.sin(a)
 beam('rim_fastener_'+str(i),[x,y,-11.57],[x,y,-11.39],.25,'steel','antenna')

# Axis-aligned faceted housings retain hard edges and independent editable pieces.
def axis_drum(name,axis,center,rings,mat,group='frame',n=12):
 drum(name,rings,mat,group,cy=0,n=n)
 for v in meshes[-1]['v']:
  x,y,z=v
  q=[z,x,y] if axis=='x' else [y,z,x] if axis=='y' else [x,y,z]
  v[:]=[round(a+b,6) for a,b in zip(q,center)]

axis_drum('yaw_lower_rotor','y',[0,0,-3.35],[(3.04,3.08),(3.55,3.08),(4.08,2.65)],'steel')
axis_drum('yaw_upper_rotor','y',[0,0,-3.35],[(4.09,2.5),(4.6,2.5)],'dark')
box('fork_lower_bridge',(-5.65,4.62,-5.95),(5.65,5.28,-2.84),'steel','frame')
for side in [-1,1]:
 x=side*5.10
 box('fork_vertical_'+str(side),(x-.47,5.29,-5.70),(x+.47,11.85,-4.48),'steel','frame')
 beam('fork_slant_'+str(side),[x,5.1,-3.0],[x,10.4,-5.0],.62,'mint','frame')
 # Lateral pitch pivots are rotated closed meshes, not flat painted circles.
 axis_drum('pitch_pivot_'+str(side),'x',[x,cy,-5.65],[(-.81,1.53),(.81,1.53)],'steel')
 axis_drum('pitch_cap_'+str(side),'x',[side*6.0,cy,-5.65],[(-.18,1.04),(.18,1.04)],'ochre')
 beam('array_support_'+str(side),[side*4.65,cy,-8.65],[side*4.65,cy,-5.55],.86,'steel','antenna')
 # Visible blue actuator stacks and small warm connectors seen around the plate.
 for j,y in enumerate([5.05,7.25,9.45]):
  box('actuator_blue_'+str(side)+'_'+str(j),(side*4.72-.49,y,-8.45),(side*4.72+.49,y+1.45,-7.30),'blue_panel')
  box('actuator_cap_'+str(side)+'_'+str(j),(side*4.72-.30,y+1.45,-8.28),(side*4.72+.30,y+1.65,-7.45),'ochre')
 cable('actuator_hose_'+str(side),[[side*4.30,5.1,-8.15],[side*3.65,4.55,-7.65],[side*3.65,4.80,-5.20]],.31,'cable')
 box('crown_bracket_'+str(side),(side*2.9-.51,12.15,-8.7),(side*2.9+.51,13.5,-7.48),'ochre')
 box('crown_module_'+str(side),(side*2.9-.83,13.53,-8.91),(side*2.9+.83,14.35,-7.25),'blue_panel')
 box('crown_module_lid_'+str(side),(side*2.9-.74,14.36,-8.79),(side*2.9+.74,14.58,-7.37),'blue')
box('upper_bridge',(-3.7,12.03,-8.60),(3.7,12.50,-7.65),'steel','antenna')

# Rear support has visible openings and room around the mechanical centre.
ring('rear_open_bulkhead',3.15,4.52,7.4,8.14,'steel','frame',cy=7.3,n=12)
ring('centre_open_bulkhead',3.05,4.20,-.25,.55,'steel','frame',cy=7.4,n=12)
for side in [-1,1]:
 x=side*4.5
 box('rack_long_beam_'+str(side),(x-.42,6.93,-.3),(x+.42,7.64,10.65),'steel','frame')
 box('rack_rear_post_'+str(side),(x-.4,2.8,7.0),(x+.4,7.0,8.3),'steel','frame')
 beam('rack_rear_brace_'+str(side),[x,3.0,11.0],[x,6.9,8.0],.58,'mint','frame')
 box('rack_forward_post_'+str(side),(x-.38,2.82,-.42),(x+.38,7.1,.68),'steel','frame')
 # Thin rear equipment rail above an unobstructed centre opening.
 box('rack_upper_rail_'+str(side),(x-.35,10.8,.8),(x+.35,11.42,9.8),'steel','frame')
 for j,z in enumerate([.95,8.8]):
  box('rack_upper_post_'+str(side)+'_'+str(j),(x-.28,7.65,z),(x+.28,10.8,z+.45),'steel','frame')
box('rack_upper_crossmember',(-4.7,11.45,8.8),(4.7,12.0,9.5),'steel','frame')
box('cabinet_left',(-4.65,8.10,2.6),(-1.12,12.70,6.7),'steel_panel')
box('cabinet_left_lid',(-4.78,12.72,2.47),(-.99,13.12,6.83),'steel')
box('cabinet_right',(1.1,3.0,3.15),(4.18,5.85,8.9),'teal_panel')
box('cabinet_right_lid',(.98,5.87,3.03),(4.3,6.2,9.02),'steel')
box('service_rear_plate',(-2.3,4.75,8.15),(2.3,8.75,8.78),'steel_panel')
for i,x in enumerate([-1.3,1.3]):
 box('rear_port_'+str(i),(x-.42,5.60,8.80),(x+.42,6.42,9.15),'dark')
 box('rear_port_inner_'+str(i),(x-.23,5.80,9.16),(x+.23,6.22,9.32),'ochre')
box('service_identity',(-1.40,7.15,8.8),(1.4,7.85,8.93),'blue')
for i in range(3):box('service_identity_pixel_'+str(i),(-1.0+i*.65,7.34,8.95),(-.63+i*.65,7.63,9.0),'canvas')
cable('top_dark_harness',[[-1.1,11.9,3.3],[-.4,13.1,1.3],[1.1,13.1,.3],[1.7,12.25,-2.5],[1.7,11.7,-8.6]],.52,'dark')
cable('left_pale_harness',[[-4.0,8.6,2.6],[-5.15,8.3,1.8],[-5.15,6.0,-.9],[-4.1,5.6,-3.0]],.27,'canvas')
cable('right_pale_harness',[[3.8,5.7,5.0],[5.05,5.9,3.0],[5.05,4.2,.6],[4.0,4.2,-3.4]],.3,'cable')

# Standard low mounting bed: exact 24-unit length and approximately one block cross-section.
for side in [-1,1]:
 x=side*4.92
 box('runner_'+str(side),(x-.65,1.0,-6.9),(x+.65,1.7,12),'teal','frame')
 for i,z in enumerate([-6.65,9.7]):
  box('mount_foot_'+str(side)+'_'+str(i),(x-1.0,.55,z),(x+1.0,1.0,z+2),'dark','frame')
  box('isolation_pad_'+str(side)+'_'+str(i),(x-.57,1.7,z+.25),(x+.57,2.2,z+1.7),'ochre','frame')
for i,z in enumerate([-5.5,.9,10.65]):box('crossmember_'+str(i),(-4.9,1.73,z),(4.9,2.23,z+.7),'steel','frame')
box('equipment_tray',(-5.55,2.27,-6.5),(5.55,2.79,11.4),'steel','frame')
box('drive_mount',(-3.15,2.83,-6.4),(3.15,3.03,-.3),'mint','frame')

atlas.save(ROOT/'irbis-atlas.png')
from shade_base import apply_base_shadows
apply_base_shadows(ROOT,meshes,atlas)
sample=Image.new('RGB',(960,260),(232,235,225));sd=ImageDraw.Draw(sample)
for i,key in enumerate(['array_face','mint','steel_panel','blue_panel','ochre','cable']):
 x,y=tiles[key];size=64 if key=='array_face' else 32
 sample.paste(atlas.crop((x,y,x+size,y+size)).resize((128,128),Image.Resampling.NEAREST),(24+i*156,44))
 sd.text((24+i*156,186),key,fill=(45,61,56))
sample.save(ROOT/'material-swatches.png')
exec(compile((ROOT/'export_model.py').read_text(encoding='utf-8'),'export_model.py','exec'),globals())
