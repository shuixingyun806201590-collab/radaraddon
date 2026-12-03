"""Original Zhuk-ME slotted flat-array game prop; no real radar internals."""
from model_helpers import *

# Original 64 px focal texture. Short slots are texture details, not deep holes.
tiles['array_face']=(64,64)
for y in range(64):
 for x in range(64):
  c=(185,147,69)
  if x<16 and y<40:c=(194,158,79)
  if y>44 and x>20:c=(175,136,61)
  if (x//8,y//8) in [(2,1),(5,5),(1,6)]:c=tuple(v-4 for v in c)
  draw.point((64+x,64+y),fill=c)
for row,y in enumerate(range(5,61,4)):
 for x in range(4+(row%2),60,5):
  draw.rectangle((64+x,64+y,64+x+2,64+y),fill=(99,83,50))
  draw.rectangle((64+x,64+y+1,64+x+2,64+y+1),fill=(202,168,90))

def area2(a,b,c):return (b[0]-a[0])*(c[1]-a[1])-(b[1]-a[1])*(c[0]-a[0])
def earclip(poly):
 todo=list(range(len(poly)));out=[]
 while len(todo)>3:
  for k,j in enumerate(todo):
   i=todo[k-1];l=todo[(k+1)%len(todo)]
   if area2(poly[i],poly[j],poly[l])<=1e-8:continue
   if any(min(area2(poly[i],poly[j],poly[q]),area2(poly[j],poly[l],poly[q]),area2(poly[l],poly[i],poly[q]))>=-1e-8 for q in todo if q not in [i,j,l]):continue
   out.append([i,j,l]);todo.pop(k);break
  else:raise ValueError('Invalid outline')
 out.append(todo);return out

cy=8.35
# Stepped edge visible on the reference plate, simplified into a few broad cuts.
quarter=[[3.0,7.25],[3.0,6.6],[4.4,6.6],[4.4,5.7],[5.5,5.7],[5.5,4.6],[6.5,4.6],[6.5,3.1],[7.15,3.1],[7.15,1.6],[7.4,1.6]]
outline=quarter+[[x,-y] for x,y in reversed(quarter)]+[[-x,-y] for x,y in quarter]+[[-x,y] for x,y in reversed(quarter)]
if sum(outline[i][0]*outline[(i+1)%len(outline)][1]-outline[(i+1)%len(outline)][0]*outline[i][1] for i in range(len(outline)))<0:outline.reverse()
nn=len(outline);vs=[[x,y+cy,z] for z in [-10.12,-9.57] for x,y in outline]
tr=earclip(outline);faces=[f[::-1] for f in tr]+[[q+nn for q in f] for f in tr]
mats=['array_face']*len(tr)+['ochre']*len(tr);uv=[]
for k,f in enumerate(faces):
 density=4 if k<len(tr) else 1
 center=32 if k<len(tr) else 16
 uv.append([[center-density*vs[q][0],center-density*(vs[q][1]-cy)] for q in f])
for i in range(nn):
 j=(i+1)%nn;faces.append([i,j,j+nn,i+nn]);mats.append('ochre')
 w=math.dist(outline[i],outline[j]);uv.append([[1,1],[1+w,1],[1+w,1.55],[1,1.55]])
add('stepped_slotted_flat_plate',vs,faces,mats,'antenna',uv)

# Two rows of the conspicuous pale fittings; simplified exterior only.
for row,y in enumerate([cy-1.9,cy+1.9]):
 for col,x in enumerate([-5.2,-1.74,1.74,5.2]):
  tag=f'{row}_{col}'
  box('face_mount_'+tag,(x-.48,y-.47,-10.38),(x+.48,y+.47,-10.10),'dark','antenna')
  drum('face_pale_fitting_'+tag,[(-11.22,.37),(-10.35,.37)],'canvas','antenna',cx=x,cy=y,n=8)
  drum('face_fitting_cap_'+tag,[(-11.34,.26),(-11.21,.32)],'steel','antenna',cx=x,cy=y,n=8)
 # Three separated light bridge sections, following the external photograph.
 for i,(a,b) in enumerate([(-5.2,-1.74),(-1.74,1.74),(1.74,5.2)]):
  beam('face_bridge_'+str(row)+'_'+str(i),[a,y,-10.75],[b,y,-10.75],.14,'canvas','antenna')
 cable('face_return_'+str(row),[[5.2,y,-10.75],[6.7,y,-10.75],[7.15,y,-10.0],[6.6,y,-8.5]],.21,'ochre')
# Small lower exterior bracket follows the stepped plate edge.
box('lower_front_tab',(-.65,1.15,-10.43),(.65,2.1,-9.56),'ochre','antenna')
box('lower_tab_bolt',(-.27,1.4,-10.65),(.27,1.92,-10.42),'steel','antenna')

# Thick rear rim and a readable mechanical cradle.
ring('housing_outer_rim',5.8,7.7,-7.25,-5.85,'steel','frame',cy=cy,n=12)
ring('housing_inner_bead',5.3,5.84,-7.12,-5.95,'teal','frame',cy=cy,n=12)
drum('drive_backplate',[(-9.61,3.8),(-8.8,4.05),(-6.3,4.05),(-5.8,3.65)],'teal','equipment',cy=cy,n=12)
for side in [-1,1]:
 for level in [-1,1]:
  beam('antenna_back_stay_'+str(side)+'_'+str(level),[side*5.4,cy+level*3.25,-9.58],[side*3.7,cy+level*2.8,-7.0],.55,'steel','antenna')
 box('trunnion_side_'+str(side),(side*5.7-.72,6.85,-7.55),(side*5.7+.72,9.85,-5.25),'teal','frame')
 box('trunnion_front_cap_'+str(side),(side*5.7-.48,7.55,-7.73),(side*5.7+.48,9.15,-7.54),'steel','frame')
 # Two joined angular fork arms, leaving open space behind the array.
 beam('fork_upper_a_'+str(side),[side*4.7,14.25,-6.5],[side*4.3,13.4,-8.4],.75,'steel','frame')
 beam('fork_upper_b_'+str(side),[side*4.3,13.4,-8.4],[side*2.5,12.7,-9.55],.70,'steel','frame')
 box('housing_lower_pad_'+str(side),(side*3.7-.7,1.45,-7.4),(side*3.7+.7,2.2,-5.8),'ochre','frame')

# Equipment bed keeps the same roughly one-block cross-section as the set.
for side in [-1,1]:
 x=side*5.2
 box('runner_'+str(side),(x-.62,1.0,-5.5),(x+.62,1.72,12.66),'teal','frame')
 for i,z in enumerate([-5.45,9.8]):
  box('mount_foot_'+str(side)+'_'+str(i),(x-.98,.55,z),(x+.98,1.0,z+1.9),'dark','frame')
  box('isolation_pad_'+str(side)+'_'+str(i),(x-.6,1.72,z+.3),(x+.6,2.25,z+1.55),'ochre','frame')
for i,z in enumerate([-4.9,3,10.5]):box('crossmember_'+str(i),(-5.2,1.75,z),(5.2,2.20,z+.7),'steel','frame')
box('equipment_tray',(-5.8,2.25,-5.2),(5.8,2.85,11.6),'steel','frame')
for side in [-1,1]:
 x=side*5.55
 box('fork_pedestal_'+str(side),(x-.45,2.85,-5.25),(x+.45,8.4,-3.85),'steel','frame')
 beam('fork_brace_'+str(side),[x,3.1,-1.2],[x,8.1,-4.45],.6,'teal','frame')

# Independent compact cabinets rather than the N001 open rectangular cage.
box('cabinet_main',(-4.5,3.1,-3.8),(2.6,11.5,6.7),'steel_panel')
box('cabinet_upper_cover',(-4.65,11.5,-3.9),(2.75,12.05,6.85),'steel')
box('cabinet_rear',(-4.5,3.15,7.1),(4.3,10.75,10.9),'teal_panel')
box('cabinet_rear_lid',(-4.65,10.75,6.95),(4.45,11.25,11.05),'steel')
box('cabinet_side',(2.95,4.1,-2.5),(5.5,10.4,4.5),'canvas')
box('cabinet_side_lid',(2.85,10.4,-2.65),(5.6,10.8,4.65),'steel')
for i,z in enumerate([-2.4,-.3,1.8,3.9]):
 box('cooling_plate_'+str(i),(-4.89,4.6,z),(-4.49,10.2,z+.55),'steel')
for i,x in enumerate([-3.0,-.75,1.5]):
 box('socket_base_'+str(i),(x-.55,11.25,8),(x+.55,11.72,9.2),'dark')
 box('socket_cap_'+str(i),(x-.39,11.72,8.12),(x+.39,12.1,9.08),'steel')
 cable('top_harness_'+str(i),[[x,11.95,8.6],[x,12.9,7.7],[x,12.9,4.0],[x,12.0,3.1]],.38,'cable')
box('service_back',(-3.7,4.4,10.9),(3.5,8.6,11.5),'steel_panel')
for i,x in enumerate([-2.5,0,2.5]):
 box('service_socket_'+str(i),(x-.5,5.65,11.5),(x+.5,6.75,11.8),'dark')
 box('service_socket_pin_'+str(i),(x-.25,5.9,11.8),(x+.25,6.5,11.98),'ochre')
cable('side_harness',[[-5.8,6.1,-5.7],[-6.1,4.4,-3.1],[-6.1,4.4,7.2],[-4.5,5.2,9.7]],.48,'cable')
box('identity_plate',(-1.7,9.5,10.91),(1.7,10.15,11.05),'dark')
for i in range(3):box('identity_pixel_'+str(i),(-1.25+i*.82,9.65,11.05),(-.8+i*.82,9.98,11.1),'canvas')

atlas.save(ROOT/'zhukme-atlas.png')
from shade_base import apply_base_shadows
apply_base_shadows(ROOT,meshes,atlas)
for i,key in enumerate(['array_face','canvas','teal_panel','steel_panel','ochre','cable']):
 x,y=tiles[key];size=64 if key=='array_face' else 32
 sample.paste(atlas.crop((x,y,x+size,y+size)).resize((128,128),Image.Resampling.NEAREST),(24+i*156,44))
sample.save(ROOT/'material-swatches.png')
exec(compile((ROOT/'export_model.py').read_text(encoding='utf-8'),'export_model.py','exec'),globals())
