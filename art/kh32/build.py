"""Original, exterior-only stylized game mesh. Run with Blender 4.3+."""
import bpy, math, json, uuid, base64, os
from pathlib import Path
from mathutils import Vector
P=Path(__file__).resolve().parent
bpy.ops.object.select_all(action='SELECT');bpy.ops.object.delete(use_global=False)
for m in list(bpy.data.materials):bpy.data.materials.remove(m)
tex=bpy.data.images.load(str(P/'kh32_atlas.png'));tex.pack()
mat=bpy.data.materials.new('Kh32_pixel_atlas');mat.use_nodes=True
bs=mat.node_tree.nodes.get('Principled BSDF');bs.inputs['Roughness'].default_value=.7
nd=mat.node_tree.nodes.new('ShaderNodeTexImage');nd.image=tex;nd.interpolation='Closest'
mat.node_tree.links.new(nd.outputs['Color'],bs.inputs['Base Color'])
parts=[]
def mesh(name,vs,fs,tile=0,group='body'):
 me=bpy.data.meshes.new(name);me.from_pydata(vs,[],fs);me.update()
 ob=bpy.data.objects.new(name,me);bpy.context.collection.objects.link(ob);ob.data.materials.append(mat)
 ob['group']=group;parts.append(ob)
 uv=me.uv_layers.new(name='UVMap')
 x=(tile%4)*64+6;y=(tile//4)*64+6
 for poly in me.polygons:
  # deterministic per-face UV islands within opaque palette tiles
  for j,li in enumerate(poly.loop_indices):
   q=[(0,0),(1,0),(1,1),(0,1)][j%4];uv.data[li].uv=((x+q[0]*50)/256,1-(y+q[1]*50)/256)
 return ob
# Long axis X; nose at -X. Blender +Z up, left +Y. Normalized game units.
def lathe(name,rings,tile=0,n=16,group='body',cap=True):
 vs=[(x,ry*math.cos(2*math.pi*j/n),rz*math.sin(2*math.pi*j/n)) for x,ry,rz in rings for j in range(n)]
 fs=[]
 for k in range(len(rings)-1):
  for j in range(n):fs.append((k*n+j,k*n+(j+1)%n,(k+1)*n+(j+1)%n,(k+1)*n+j))
 if cap:fs += [tuple(reversed(range(n))),tuple((len(rings)-1)*n+j for j in range(n))]
 ob=mesh(name,vs,fs,tile,group)
 # side winding above faces inward; reverse to point outward
 for p in ob.data.polygons:p.flip()
 # cap signs inverted by blanket flip: restore caps
 if cap:
  ob.data.polygons[-2].flip();ob.data.polygons[-1].flip()
 return ob

def box(name,center,size,tile=0,group='body'):
 x,y,z=center;a,b,c=[v/2 for v in size]
 vs=[(x+sx*a,y+sy*b,z+sz*c) for sx,sy,sz in [(-1,-1,-1),(-1,-1,1),(-1,1,1),(-1,1,-1),(1,-1,-1),(1,-1,1),(1,1,1),(1,1,-1)]]
 return mesh(name,vs,[(0,3,2,1),(4,5,6,7),(0,1,5,4),(3,7,6,2),(1,2,6,5),(0,4,7,3)],tile,group)
def fin(name,outline,angle,tile=0,group='wings',thick=.018):
 # outline in X / radial extension, extrusion tangential
 vs=[]
 for t in [-thick/2,thick/2]:
  for x,r in outline:vs.append((x,r*math.cos(angle)-t*math.sin(angle),r*math.sin(angle)+t*math.cos(angle)))
 n=len(outline);fs=[tuple(reversed(range(n))),tuple(range(n,2*n))]
 fs += [(i,(i+1)%n,(i+1)%n+n,i+n) for i in range(n)]
 return mesh(name,vs,fs,tile,group)
# Kh-32 exterior silhouette, hand-built artistic game proportions.
lathe('Fuselage',[(-2.72,.245,.245),(-2.35,.294,.294),(-1.92,.30,.30),(2.98,.30,.30),(3.26,.278,.278)],0,n=20)
lathe('Short_dark_radome',[(-3.60,.008,.008),(-3.46,.068,.068),(-3.22,.145,.145),(-2.96,.209,.209),(-2.78,.237,.237)],2,n=20,group='radome')
lathe('Forward_fairing',[(-2.785,.237,.237),(-2.55,.274,.274),(-2.32,.296,.296)],0,n=20)
lathe('Radome_joint',[(-2.79,.240,.240),(-2.76,.244,.244)],4,n=20)
lathe('Aft_shell',[(2.97,.301,.301),(3.30,.281,.281),(3.52,.250,.250)],0,n=20,group='tail')
lathe('Nozzle_rim',[(3.50,.251,.251),(3.60,.251,.251),(3.60,.205,.205),(3.50,.205,.205)],4,n=20,group='tail',cap=False)
lathe('Nozzle_shadow',[(3.49,.205,.205),(3.495,.205,.205)],3,n=20,group='tail')
# Two broad swept wings. No Kh-35 belly intake or diagonal cruciform wings.
for i,a in enumerate([0,math.pi]):
 fin('Swept_main_wing_'+str(i),[(-.45,.280),(1.75,.280),(1.95,1.03),(1.10,1.03)],a,1,'main_wings',.035)
 fin('Wing_root_'+str(i),[(-.58,.280),(1.82,.280),(1.82,.346),(-.42,.346)],a,5,'main_wings',.07)
 fin('Wing_trailing_panel_'+str(i),[(1.62,.345),(1.75,.345),(1.94,1.01),(1.82,1.01)],a,0,'main_wings',.038)
# Dorsal and ventral tail fins; static extended display pose.
for i,a in enumerate([math.pi/2,3*math.pi/2]):
 fin('Vertical_tail_'+str(i),[(2.28,.275),(3.37,.250),(3.40,.94),(3.02,.94)],a,0,'tail_fins',.035)
 fin('Tail_rudder_'+str(i),[(3.20,.278),(3.37,.255),(3.40,.935),(3.25,.935)],a,1,'tail_fins',.038)
 fin('Tail_root_'+str(i),[(2.23,.276),(3.38,.25),(3.37,.32),(2.31,.34)],a,5,'tail_fins',.075)
box('Dorsal_low_fairing',(-.55,0,.296),(2.35,.09,.038),0)
for i,x in enumerate([-.31,.25]):
 box('Suspension_lug_'+str(i),(x,0,.322),(.105,.078,.014),4)
 box('Lug_slot_'+str(i),(x,-.040,.321),(.048,.003,.006),3)
for i,x in enumerate([-2.30,-1.65,-.70,.65,1.91,2.94]):
 r=.301
 lathe('Panel_joint_'+str(i),[(x,r,r),(x+.009,r,r)],5,n=20)
for sign in [-1,1]:
 box('Service_panel_'+str(sign),(-1.22,sign*.298,-.035),(.38,.008,.16),5)
 for x in [-1.38,-1.06]:
  for z in [-.09,.025]:box('Panel_fastener',(x,sign*.304,z),(.014,.004,.014),4)
 box('Aft_access_'+str(sign),(2.45,sign*.299,-.02),(.24,.007,.12),5,'tail')
 for x in [-2.05,2.70]:box('Paint_marker',(x,sign*.303,.025),(.018,.005,.11),1)
ob=mesh('Identification_stencil',[(-1.90,-.303,.105),(-1.30,-.303,.105),(-1.30,-.303,-.026),(-1.90,-.303,-.026)],[(0,3,2,1)],0)
coords={0:(0,132),1:(78,132),2:(78,150),3:(0,150)}
for loop in ob.data.loops:
 u,v=coords[loop.vertex_index];ob.data.uv_layers.active.data[loop.index].uv=(u/256,1-v/256)
# All geometry normals are recalculated outward where closed.
for ob in parts:
 bpy.context.view_layer.objects.active=ob;ob.select_set(True)
 bpy.ops.object.mode_set(mode='EDIT');bpy.ops.mesh.select_all(action='SELECT');bpy.ops.mesh.normals_make_consistent(inside=False);bpy.ops.object.mode_set(mode='OBJECT');ob.select_set(False)
# Group hierarchy retained in blend / GLB / BBModel.
groups={}
for group in sorted(set(ob['group'] for ob in parts)):
 e=bpy.data.objects.new(group,None);bpy.context.collection.objects.link(e);groups[group]=e
for ob in parts:ob.parent=groups[ob['group']]
# Export Blockbench Free mesh with +Y up and 16 editor units per game unit.
def bbvec(v):return [round(v[0]*16,6),round(v[2]*16,6),round(-v[1]*16,6)]
elements=[];outliner=[]
for group,empty in groups.items():
 children=[]
 for ob in [o for o in parts if o['group']==group]:
  uid=str(uuid.uuid5(uuid.NAMESPACE_DNS,'kh32/'+ob.name));children.append(uid)
  vertices={'v'+str(v.index):bbvec(v.co) for v in ob.data.vertices};faces={}
  for poly in ob.data.polygons:
   keys=['v'+str(i) for i in poly.vertices];uvs={}
   for li in poly.loop_indices:
    loop=ob.data.loops[li];u,v=ob.data.uv_layers.active.data[li].uv;uvs['v'+str(loop.vertex_index)]=[round(u*256,5),round((1-v)*256,5)]
   faces[str(poly.index)]={'vertices':keys,'uv':uvs,'texture':0}
  elements.append({'name':ob.name,'type':'mesh','uuid':uid,'origin':[0,0,0],'rotation':[0,0,0],'vertices':vertices,'faces':faces,'visibility':True,'export':True,'color':0})
 outliner.append({'name':group,'uuid':str(uuid.uuid5(uuid.NAMESPACE_DNS,'kh32/group/'+group)),'origin':[0,0,0],'rotation':[0,0,0],'children':children,'export':True,'isOpen':True})
bb={'meta':{'format_version':'4.10','model_format':'free','box_uv':False},'name':'Kh-32 | radaraddon','model_identifier':'kh32','resolution':{'width':256,'height':256},'elements':elements,'outliner':outliner,'textures':[{'path':'kh32_atlas.png','name':'kh32_atlas.png','folder':'','namespace':'','id':'0','particle':False,'render_mode':'default','visible':True,'mode':'bitmap','uuid':str(uuid.uuid5(uuid.NAMESPACE_DNS,'kh32/atlas')),'source':'data:image/png;base64,'+base64.b64encode((P/'kh32_atlas.png').read_bytes()).decode()}]}
(P/'kh32.bbmodel').write_text(json.dumps(bb,ensure_ascii=False,separators=(',',':')))
for ob in parts:ob.select_set(True)
for ob in groups.values():ob.select_set(True)
bpy.ops.export_scene.gltf(filepath=str(P/'kh32.glb'),export_format='GLB',use_selection=True,export_yup=True,export_animations=False)
bpy.ops.wm.obj_export(filepath=str(P/'kh32.obj'),export_selected_objects=True,export_materials=True,forward_axis='NEGATIVE_Z',up_axis='Y')
for ob in bpy.context.selected_objects:ob.select_set(False)
# Studio setup is separate from exported assets.
scene=bpy.context.scene;scene.render.engine='CYCLES';scene.cycles.samples=24
scene.cycles.use_denoising=False;scene.render.resolution_x=1600;scene.render.resolution_y=1000;scene.render.resolution_percentage=100
scene.world.color=(.18,.18,.18);scene.view_settings.view_transform='AgX'
floor_mat=bpy.data.materials.new('Studio_floor');floor_mat.diffuse_color=(.024,.041,.048,1)
bpy.ops.mesh.primitive_plane_add(size=200,location=(0,0,-1.08));floor=bpy.context.object;floor.name='STUDIO_floor';floor.data.materials.append(floor_mat)
def light(name,pos,power,size,color):
 bpy.ops.object.light_add(type='AREA',location=pos);o=bpy.context.object;o.name=name;o.data.energy=power;o.data.shape='DISK';o.data.size=size;o.data.color=color;o.rotation_euler=(Vector((0,0,0))-o.location).to_track_quat('-Z','Y').to_euler()
light('STUDIO_key',(-3,-4,6),850,5,(.85,.93,1));light('STUDIO_fill',(2,4,4),1100,4,(.63,.79,1));light('STUDIO_rim',(1,-1,5),550,3,(1,.88,.68))
bpy.ops.object.camera_add();cam=bpy.context.object;cam.name='STUDIO_camera';scene.camera=cam;cam.data.type='ORTHO'
def render(name,pos,scale):
 cam.location=pos;cam.rotation_euler=(Vector((0,0,0))-cam.location).to_track_quat('-Z','Y').to_euler();cam.data.ortho_scale=scale
 floor.hide_render = name == 'underside.png'
 scene.render.filepath=str(P/'previews'/name);bpy.ops.render.render(write_still=True)
render('hero.png',(-4.8,-7,3.6),8.5)
render('side.png',(0,-8,0),8.1)
render('top.png',(0,0,8),8.1)
render('rear.png',(5.8,-5.8,2.7),8.0)
render('underside.png',(-3,-6,-3),8.3)
# Keep hero view and pack atlas.
cam.location=(-4.8,-7,3.6);cam.rotation_euler=(-cam.location).to_track_quat('-Z','Y').to_euler();cam.data.ortho_scale=8.5
floor.hide_render=False
bpy.ops.wm.save_as_mainfile(filepath=str(P/'kh32.blend'),compress=True)
triangles=sum(sum(len(p.vertices)-2 for p in ob.data.polygons) for ob in parts)
report={'mesh_objects':len(parts),'groups':len(groups),'triangles':triangles,'vertices':sum(len(o.data.vertices) for o in parts),'atlas':[256,256],'bounds_game_units':[-3.6,3.6],'axis':'Blender: nose -X, up +Z; Blockbench/GLB: nose -X, up +Y','animation':'Static deployed display; no physical or launch simulation','checks':{'finite_vertices':all(math.isfinite(c) for ob in parts for v in ob.data.vertices for c in v.co),'uv_in_bounds':all(0<=c<=1 for ob in parts for uv in ob.data.uv_layers.active.data for c in uv.uv),'nonzero_face_area':all(p.area>1e-10 for ob in parts for p in ob.data.polygons),'positive_object_scale':all(all(v>0 for v in ob.scale) for ob in parts)}}
(P/'validation.json').write_text(json.dumps(report,indent=2));print('KH32_REPORT',json.dumps(report))
