"""N011M Bars-inspired external game art, with a pale faceted array."""
from model_helpers import *

tiles['array_face']=(64,64)
for y in range(64):
 for x in range(64):
  # Quiet pale strips, with grouped pixels in place of the fine real surface.
  c=(193,199,176) if (x//4)%2==0 else (183,191,169)
  if y>47 and x>18:c=tuple(v-5 for v in c)
  draw.point((64+x,64+y),fill=c)
for y in range(3,62,4):
 for x in range(4,62,4):
  yy=y+((x//4)%2)
  draw.point((64+x,64+yy),fill=(107,131,122))
  draw.point((64+x+1,64+yy),fill=(132,151,136))
  draw.point((64+x,64+yy+1),fill=(215,219,191))
tile('edge_layers','teal','plain')
tx,ty=tiles['edge_layers']
for y in [2,6,10,14,18,22,26]:
 draw.rectangle((tx+1,ty+y,tx+28,ty+y+1),fill=(84,109,108))
 draw.rectangle((tx+3,ty+y+1,tx+26,ty+y+1),fill=(169,145,92))

cy=8.3
# Broad front uses dense pixels; its border remains simple, with sixteen facets.
drum('pale_array_plate',[(-10.7,7.45),(-10.22,7.45)],'canvas','antenna',cy=cy,n=16,front='array_face')
m=meshes[-1]
for f in m['f']:
 if all(abs(m['v'][q][2]+10.7)<1e-5 for q in f['v']):
  f['uv']=[[64+32-4*m['v'][q][0],64+32-4*(m['v'][q][1]-cy)] for q in f['v']]
ring('front_array_rim',7.26,7.56,-10.73,-10.17,'steel','antenna',cy=cy,n=16)
ring('exposed_edge_stack',6.75,7.3,-10.15,-7.75,'edge_layers','antenna',cy=cy,n=16)
ring('rear_array_collar',6.5,7.6,-7.78,-6.85,'steel','antenna',cy=cy,n=16)

# Sparse visible edge braces across the shallow layer stack.
for i in range(12):
 a=2*math.pi*(i+.5)/12
 x=7.1*math.cos(a);y=cy+7.1*math.sin(a)
 beam('edge_retainer_'+str(i),[x,y,-10.18],[x,y,-7.77],.28,'steel','antenna')

# Short pale T fittings sit on the lower portion; no connecting front crossbars.
for row,y in enumerate([cy-3.0,cy-.6,cy+1.8]):
 for col,x in enumerate([-4.5,-1.5,1.5,4.5]):
  tag=f'{row}_{col}'
  box('array_fitting_foot_'+tag,(x-.23,y-.24,-10.83),(x+.23,y+.24,-10.69),'ochre','antenna')
  beam('array_fitting_stem_'+tag,[x,y,-10.82],[x,y,-11.86],.14,'canvas','antenna')
  box('array_fitting_tip_'+tag,(x-.08,y-.40,-12),(x+.08,y+.40,-11.84),'canvas','antenna')

# Barrel-shaped drive housing supported on two visible lateral pivots.
drum('drive_faceted_shell',[(-7.0,4.7),(-6.2,4.9),(-3.0,4.0)],'teal','equipment',cy=cy,n=12)
for side in [-1,1]:
 x=side*4.95
 box('trunnion_block_'+str(side),(x-.8,6.7,-6.2),(x+.8,9.9,-4.3),'steel','frame')
 box('trunnion_cap_'+str(side),(x-.56,7.35,-6.38),(x+.56,9.25,-6.18),'ochre','frame')
 box('pedestal_post_'+str(side),(x-.5,3.0,-4.8),(x+.5,12.5,-3.4),'steel','frame')
 box('pedestal_top_'+str(side),(x-.75,12.5,-5.0),(x+.75,13.05,-2.8),'steel','frame')
 beam('pedestal_brace_'+str(side),[x,3.2,-.3],[x,9.0,-3.8],.62,'teal','frame')
 cable('front_loop_'+str(side),[[side*4.2,4.8,-6.4],[side*5.5,4.4,-5.8],[side*5.5,3.7,-2.6],[side*4.4,4.6,-.8]],.55,'dark')
 # Small readable blue and ochre fittings at the drive sides.
 box('drive_blue_module_'+str(side),(x-.65,4.8,-5.0),(x+.65,6.0,-3.35),'blue','equipment')

# Low mounting bed with localized contact shadows, matching the radar family.
for side in [-1,1]:
 x=side*5.0
 box('runner_'+str(side),(x-.65,1.0,-4.7),(x+.65,1.7,12),'teal','frame')
 for i,z in enumerate([-4.6,9.7]):
  box('mount_foot_'+str(side)+'_'+str(i),(x-1.0,.55,z),(x+1.0,1.0,z+2),'dark','frame')
  box('isolation_pad_'+str(side)+'_'+str(i),(x-.6,1.7,z+.3),(x+.6,2.25,z+1.65),'ochre','frame')
for i,z in enumerate([-3.8,3.0,10.8]):box('crossmember_'+str(i),(-5.0,1.73,z),(5.0,2.20,z+.65),'steel','frame')
box('equipment_tray',(-5.7,2.25,-4.4),(5.7,2.85,11.55),'steel','frame')

# Asymmetric exposed rack: open top bridge, tall side cabinet, shorter rear box.
box('cabinet_tall',(-4.5,3.0,-2.4),(.8,12.4,5.25),'steel_panel')
box('cabinet_tall_lid',(-4.65,12.4,-2.55),(.95,12.85,5.4),'steel')
box('cabinet_low',(1.15,3.1,-1.3),(4.7,9.5,5.9),'teal_panel')
box('cabinet_rear',(-4.1,3.2,6.1),(4.2,10.9,10.6),'steel_panel')
box('cabinet_rear_lid',(-4.25,10.9,5.95),(4.35,11.4,10.75),'steel')
for side in [-1,1]:
 x=side*5.1
 box('rack_rear_post_'+str(side),(x-.38,2.85,9.9),(x+.38,12.2,10.6),'steel','frame')
 box('rack_top_rail_'+str(side),(x-.38,12.2,-2.85),(x+.38,12.9,10.8),'steel','frame')
 for z in [-1.9,8.7]:
  box('rack_top_mount_'+str(side)+'_'+str(z),(x-.55,12.9,z),(x+.55,13.45,z+1.2),'ochre','frame')
# Four short horizontal cooling ribs on the outer cabinet wall.
for i,y in enumerate([4.2,6.0,7.8,9.6]):box('cabinet_rib_'+str(i),(-4.85,y,-1.5),(-4.49,y+.42,4.5),'steel')
box('service_rear',(-3.5,4.8,10.6),(3.5,8.65,11.3),'teal_panel')
for row,y in enumerate([5.6,7.2]):
 for col,x in enumerate([-2.5,0,2.5]):
  tag=f'{row}_{col}'
  box('rear_port_'+tag,(x-.46,y-.4,11.3),(x+.46,y+.4,11.7),'dark')
  box('rear_port_cap_'+tag,(x-.25,y-.22,11.7),(x+.25,y+.22,11.9),'steel')
# Pale, separately routed harnesses replace unstructured wire noise.
for i,x in enumerate([-2.9,-1.7,-.5]):
 box('socket_base_'+str(i),(x-.38,11.4,7.3),(x+.38,11.8,8.3),'dark')
 cable('pale_top_harness_'+str(i),[[x,11.75,7.8],[x,13.45,6.9],[x,13.45,2.8],[x,12.85,1.8]],.27,'canvas')
cable('right_harness',[[4.7,8.8,-1.5],[5.3,9.8,.1],[5.3,10.1,5.4],[4.1,9.6,7.1]],.42,'cable')
box('identity_tag',(-1.5,9.4,10.61),(1.5,10.2,10.75),'dark')
for i in range(3):box('identity_pixel_'+str(i),(-1.05+i*.72,9.6,10.75),(-.65+i*.72,9.97,10.79),'canvas')

atlas.save(ROOT/'bars-atlas.png')
from shade_base import apply_base_shadows
apply_base_shadows(ROOT,meshes,atlas)
for i,key in enumerate(['array_face','canvas','teal_panel','steel_panel','ochre','cable']):
 x,y=tiles[key];size=64 if key=='array_face' else 32
 sample.paste(atlas.crop((x,y,x+size,y+size)).resize((128,128),Image.Resampling.NEAREST),(24+i*156,44))
sample.save(ROOT/'material-swatches.png')
exec(compile((ROOT/'export_model.py').read_text(encoding='utf-8'),'export_model.py','exec'),globals())
