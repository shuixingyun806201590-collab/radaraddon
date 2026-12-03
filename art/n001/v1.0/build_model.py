"""N001-inspired original game prop. External visual geometry only."""
from model_helpers import *

# Quiet broad materials: local two-pixel squares, directional face tones.
# The antenna gets its own low-contrast ceramic/bronze pixel field.
tx,ty=tiles['face']
for y in range(32):
 for x in range(32):
  r=((x-16)**2+(y-16)**2)**.5
  col=(150,141,112)
  if y>21:col=(139,131,104)
  if y<9:col=(160,150,119)
  if r>13.5:col=tuple(c-8 for c in col)
  draw.point((tx+x,ty+y),fill=col)
for x,y,w,h,delta in [(8,9,2,2,9),(21,12,2,2,-7),(6,20,2,2,-6),(18,24,3,2,5),(24,19,2,2,-5)]:
 c=atlas.getpixel((tx+x,ty+y));draw.rectangle((tx+x,ty+y,tx+x+w-1,ty+y+h-1),fill=tuple(c[i]+delta for i in range(3)))

# A real opening in the upper plate, rather than a painted black square.
cy=8.15
outline=[]
for i in range(16):
 a=2*math.pi*(i+.5)/16;x=7.45*math.cos(a);y=cy+7.45*math.sin(a)
 outline.append([x,y])
 if i==3:outline.extend([[x,cy+4.75],[-x,cy+4.75]])

def area2(a,b,c):return (b[0]-a[0])*(c[1]-a[1])-(b[1]-a[1])*(c[0]-a[0])
def triangulate(poly):
 todo=list(range(len(poly)));out=[]
 while len(todo)>3:
  found=False
  for k,j in enumerate(todo):
   i=todo[k-1];l=todo[(k+1)%len(todo)]
   if area2(poly[i],poly[j],poly[l])<=1e-8:continue
   if any(min(area2(poly[i],poly[j],poly[q]),area2(poly[j],poly[l],poly[q]),area2(poly[l],poly[i],poly[q]))>=-1e-8 for q in todo if q not in [i,j,l]):continue
   out.append([i,j,l]);todo.pop(k);found=True;break
  assert found,'Non-simple polygon'
 out.append(todo);return out

vs=[[x,y,z] for z in [-10.96,-10.46] for x,y in outline];nn=len(outline)
tr=triangulate(outline);faces=[t[::-1] for t in tr]+[[q+nn for q in t] for t in tr]
materials=['face']*len(tr)+['canvas']*len(tr)
uv=[]
for f in faces:uv.append([[16-2*vs[q][0],16-2*(vs[q][1]-cy)] for q in f])
for i in range(nn):
 j=(i+1)%nn;faces.append([i,j,j+nn,i+nn]);materials.append('steel')
 w=math.dist(outline[i],outline[j]);uv.append([[1,1],[1+w,1],[1+w,1.5],[1,1.5]])
add('antenna_plate_with_upper_window',vs,faces,materials,'antenna',uv)
ring('antenna_edge_bead',7.27,7.65,-11.04,-10.39,'steel','antenna',cy=cy,n=16)
ring('antenna_back_binding',6.95,7.4,-10.42,-9.98,'canvas','antenna',cy=cy,n=16)

# Off-centre visible head through the opening; no internal RF components.
beam('feed_support',[0,13.63,-10.5],[0,13.63,-4.35],.55,'ochre','antenna')
drum('upper_feed_housing',[(-11.96,.39),(-11.7,.65),(-10.5,.65)],'canvas','antenna',cy=13.63,n=8)
ring('upper_feed_lip',.30,.52,-12,-11.82,'steel','antenna',cy=13.63,n=8)
drum('upper_feed_inset',[(-11.985,.295),(-11.84,.295)],'dark','antenna',cy=13.63,n=8)

# Open front-to-rear support, with a clear gap behind the antenna.
ring('rear_gimbal_outer',5.65,6.7,-4.6,-3.62,'steel','frame',cy=cy,n=12)
ring('rear_gimbal_inner',5.2,5.66,-4.49,-3.7,'teal','frame',cy=cy,n=12)
for side in [-1,1]:
 for level in [-1,1]:
  a=[side*5.3,cy+level*4.5,-10.15];b=[side*4.55,cy+level*3.8,-4.42]
  beam('antenna_stay_'+str(side)+'_'+str(level),a,b,.65,'steel','antenna')
 x=side*5.55
 box('cheek_bearing_'+str(side),(x-.7,6.7,-5.2),(x+.7,9.6,-2.8),'sage','frame')
 box('drive_pin_'+str(side),(x-.82,7.45,-5.34),(x+.82,8.8,-5.18),'ochre','frame')
 beam('drive_link_'+str(side),[side*4.98,cy-4.17,-7.7],[side*5.55,7.4,-4.3],.85,'ochre','frame')

# Short mounting shoes and a modest rectangular equipment rack.
for side in [-1,1]:
 x=side*4.8
 box('runner_'+str(side),(x-.6,1.0,-4.8),(x+.6,1.75,12),'teal','frame')
 for i,z in enumerate([-4.7,9.7]):
  box('mount_foot_'+str(side)+'_'+str(i),(x-1.0,.55,z),(x+1.0,1.0,z+2.0),'dark','frame')
  box('isolation_pad_'+str(side)+'_'+str(i),(x-.65,1.75,z+.35),(x+.65,2.3,z+1.65),'ochre','frame')
for i,z in enumerate([-3.5,4.0,10.7]):
 box('crossmember_'+str(i),(-5.4,1.76,z),(5.4,2.25,z+.75),'steel','frame')
box('equipment_tray',(-5.7,2.3,-3.0),(5.7,2.85,11.5),'steel','frame')
for side in [-1,1]:
 x=side*5.05
 box('rack_upper_rail_'+str(side),(x-.4,12.1,-2.7),(x+.4,12.8,11.65),'steel','frame')
 for i,z in enumerate([-2.9,10.75]):
  box('rack_upright_'+str(side)+'_'+str(i),(x-.43,2.85,z),(x+.43,12.1,z+.75),'steel','frame')
 # One diagonal per side, behind the cabinets.
 beam('rack_diagonal_'+str(side),[x,3.0,-2.1],[x,11.9,10.9],.46,'teal','frame')

# A compact drive housing, two offset boxes, and simple attached cooling ribs.
drum('drive_octagonal_case',[(-3.58,3.45),(-2.6,3.65),(.6,3.65),(1.2,3.2)],'teal','equipment',cy=8.0,n=8)
box('cabinet_main',(-4.55,3.4,1.15),(1.3,11.7,7.1),'steel_panel')
box('cabinet_top_lid',(-4.7,11.7,1.0),(1.45,12.05,7.25),'steel')
box('cabinet_rear',(-3.8,3.45,7.4),(3.6,10.6,10.5),'sage_panel')
box('cabinet_right', (1.7,4.3,1.6),(4.5,10.3,6.1),'canvas')
box('cabinet_right_lid',(1.6,10.3,1.5),(4.6,10.65,6.2),'steel')
box('service_rear',(-2.9,5.0,10.55),(2.8,8.65,11.5),'steel_panel')
for i in range(4):
 z=2.0+i*1.2
 box('cooling_rib_'+str(i),(-4.94,4.6,z),(-4.54,10.6,z+.38),'steel')
for side,x in [('L',-3.1),('R',2.5)]:
 box('socket_base_'+side,(x-.65,10.64,8),(x+.65,11.2,9.3),'dark')
 box('socket_cap_'+side,(x-.48,11.2,8.13),(x+.48,11.65,9.15),'ochre')
 cable('rear_harness_'+side,[(x,11.58,8.6),(x,13.28,7.7),(x,13.28,4.7),(x,12.0,3.6)],.46,'cable')
for i,x in enumerate([-1.8,0,1.8]):
 box('rear_port_'+str(i),(x-.43,6,11.5),(x+.43,6.9,11.82),'dark')
 box('rear_port_insert_'+str(i),(x-.21,6.2,11.82),(x+.21,6.65,11.91),'ochre')
cable('lower_harness',[[-5.5,4.0,-3.8],[-6.0,3.7,-1],[-6.0,3.7,7.0],[-4.8,4.6,9.0]],.55,'cable')
cable('upper_short_harness',[[3.8,9.7,-2.8],[5.25,10.9,-1.5],[5.25,11.4,1.8],[4.2,10.7,3.7]],.48,'cable')

# Small pixel identification tag on the rear, no guessed real maintenance text.
box('identity_tag',(-1.7,9.15,10.51),(1.7,10.05,10.63),'dark')
for i in range(3):box('identity_pixel_'+str(i),(-1.2+i*.8,9.38,10.63),(-.77+i*.8,9.82,10.68),'canvas')

atlas.save(ROOT/'n001-atlas.png')
from shade_base import apply_base_shadows
apply_base_shadows(ROOT,meshes,atlas)
for i,key in enumerate(['face','canvas','teal_panel','steel_panel','vent','cable']):
 x,y=tiles[key];sample.paste(atlas.crop((x,y,x+32,y+32)).resize((128,128),Image.Resampling.NEAREST),(24+i*156,44))
sample.save(ROOT/'material-swatches.png')
exec(compile((ROOT/'export_model.py').read_text(encoding='utf-8'),'export_model.py','exec'),globals())
