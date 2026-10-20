"""Original, exterior-only stylized game mesh. Run with Blender 4.3+."""
import bpy, math, json, uuid, base64, os
from pathlib import Path
from mathutils import Vector
P=Path(__file__).resolve().parent
bpy.ops.object.select_all(action='SELECT');bpy.ops.object.delete(use_global=False)
for m in list(bpy.data.materials):bpy.data.materials.remove(m)
tex=bpy.data.images.load(str(P/'kh35u_atlas.png'));tex.pack()
mat=bpy.data.materials.new('Kh35U_pixel_atlas');mat.use_nodes=True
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
lathe('Fuselage', [(-1.40,.205,.205),(-1.32,.216,.216),(1.22,.216,.216),(1.48,.205,.205)],0)
lathe('Graphite_radome',[(-1.96,.018,.018),(-1.92,.066,.066),(-1.83,.124,.124),(-1.69,.173,.173),(-1.53,.199,.199),(-1.405,.205,.205)],2,group='radome')
lathe('Nose_collar',[(-1.405,.207,.207),(-1.36,.214,.214)],1)
lathe('Tail_taper',[(1.47,.205,.205),(1.63,.184,.184),(1.84,.134,.134),(1.91,.118,.118)],0,group='tail')
# annular rim + a shallow dark cavity (visual, no internals)
lathe('Exhaust_rim',[(1.90,.120,.120),(1.94,.120,.120),(1.94,.091,.091),(1.88,.083,.083)],4,group='tail',cap=False)
lathe('Exhaust_shadow',[(1.875,.083,.083),(1.882,.083,.083)],3,group='tail')
# Four swept main wings and compact aft control surfaces, diagonal cruciform.
for i in range(4):
 a=math.pi/4+i*math.pi/2
 fin('Main_wing_'+str(i+1),[(-.48,.204),(.17,.204),(.15,.635),(-.12,.635)],a,1,'main_wings')
 fin('Wing_root_'+str(i+1),[(-.52,.204),(.22,.204),(.19,.239),(-.45,.239)],a,5,'main_wings',.032)
 fin('Tail_fin_'+str(i+1),[(.94,.203),(1.45,.203),(1.47,.46),(1.23,.46)],a,0,'tail_fins')
 fin('Tail_hinge_'+str(i+1),[(1.00,.203),(1.43,.203),(1.43,.229),(1.03,.229)],a,4,'tail_fins',.028)
# Modest dorsal conduit. No downloaded source geometry.
box('Dorsal_fairing',(-.22,0,.212),(2.40,.083,.041),0)
# Chamfered fairing ends
fin('Dorsal_front_ramp',[(-1.51,.205),(-1.36,.205),(-1.36,.234)],math.pi/2,0,'body',.08)
fin('Dorsal_aft_ramp',[(.98,.205),(1.12,.205),(.98,.234)],math.pi/2,0,'body',.08)
# Belly intake, visually inferred recessed opening and aft fairing, closed shell.
# all coordinates are artistic rather than mechanical measurements.
vs=[(.43,-.105,-.17),(.43,.105,-.17),(.48,.105,-.312),(.48,-.105,-.312),
    (1.25,-.12,-.165),(1.25,.12,-.165),(1.21,.12,-.286),(1.21,-.12,-.286)]
mesh('Ventral_intake_fairing',vs,[(0,1,5,4),(3,7,6,2),(0,4,7,3),(1,2,6,5),(4,5,6,7)],0,'intake')
mesh('Intake_dark_recess',[(.46,-.088,-.188),(.46,.088,-.188),(.50,.088,-.295),(.50,-.088,-.295)],[(0,3,2,1)],3,'intake')
box('Intake_lower_lip',(.48,0,-.308),(.055,.212,.018),5,'intake')
for sign in [-1,1]:box('Intake_side_lip_'+str(sign),(.464,sign*.102,-.247),(.045,.016,.12),5,'intake')
# restrained panel rings and latches
for k,x in enumerate([-1.28,-.83,.32,.88,1.47]):
 r=.217 if x<1.4 else .207
 lathe('Panel_seam_'+str(k),[(x,r,r),(x+.012,r,r)],4)
for i,x in enumerate([-.31,.25]):
 box('Suspension_lug_'+str(i),(x,0,.238),(.105,.078,.014),4)
 box('Lug_slot_'+str(i),(x,-.040,.237),(.048,.003,.006),3)
# Four shallow access panels on sides, not fabricated mechanisms.
for sign in [-1,1]:
 box('Access_panel_'+str(sign),(.52,sign*.215,-.025),(.29,.008,.12),5)
 for x in [.40,.64]:
  for z in [-.065,.015]:box('Fastener', (x,sign*.221,z),(.012,.004,.012),2)
 for x in [-1.1,.82]:box('Alignment_mark',(x,sign*.219,.015),(.014,.004,.065),2)
# one understated label; texture plane follows the flat side facet
ob=mesh('Identification_stencil',[(-1.18,-.218,.077),(-.77,-.218,.077),(-.77,-.218,-.015),(-1.18,-.218,-.015)],[(0,3,2,1)],0)
uv=ob.data.uv_layers.active
coords={0:(0,132),1:(78,132),2:(78,150),3:(0,150)}
for loop in ob.data.loops:
 u,v=coords[loop.vertex_index];uv.data[loop.index].uv=(u/256,1-v/256)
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
  uid=str(uuid.uuid5(uuid.NAMESPACE_DNS,'kh35u/'+ob.name));children.append(uid)
  vertices={'v'+str(v.index):bbvec(v.co) for v in ob.data.vertices};faces={}
  for poly in ob.data.polygons:
   keys=['v'+str(i) for i in poly.vertices];uvs={}
   for li in poly.loop_indices:
    loop=ob.data.loops[li];u,v=ob.data.uv_layers.active.data[li].uv;uvs['v'+str(loop.vertex_index)]=[round(u*256,5),round((1-v)*256,5)]
   faces[str(poly.index)]={'vertices':keys,'uv':uvs,'texture':0}
  elements.append({'name':ob.name,'type':'mesh','uuid':uid,'origin':[0,0,0],'rotation':[0,0,0],'vertices':vertices,'faces':faces,'visibility':True,'export':True,'color':0})
 outliner.append({'name':group,'uuid':str(uuid.uuid5(uuid.NAMESPACE_DNS,'kh35u/group/'+group)),'origin':[0,0,0],'rotation':[0,0,0],'children':children,'export':True,'isOpen':True})
bb={'meta':{'format_version':'4.10','model_format':'free','box_uv':False},'name':'Kh-35U | radaraddon','model_identifier':'kh35u','resolution':{'width':256,'height':256},'elements':elements,'outliner':outliner,'textures':[{'path':'kh35u_atlas.png','name':'kh35u_atlas.png','folder':'','namespace':'','id':'0','particle':False,'render_mode':'default','visible':True,'mode':'bitmap','uuid':str(uuid.uuid5(uuid.NAMESPACE_DNS,'kh35u/atlas')),'source':'data:image/png;base64,'+base64.b64encode((P/'kh35u_atlas.png').read_bytes()).decode()}]}
(P/'kh35u.bbmodel').write_text(json.dumps(bb,ensure_ascii=False,separators=(',',':')))
for ob in parts:ob.select_set(True)
for ob in groups.values():ob.select_set(True)
bpy.ops.export_scene.gltf(filepath=str(P/'kh35u.glb'),export_format='GLB',use_selection=True,export_yup=True,export_animations=False)
bpy.ops.wm.obj_export(filepath=str(P/'kh35u.obj'),export_selected_objects=True,export_materials=True,forward_axis='NEGATIVE_Z',up_axis='Y')
for ob in bpy.context.selected_objects:ob.select_set(False)
# Studio setup is separate from exported assets.
scene=bpy.context.scene;scene.render.engine='CYCLES';scene.cycles.samples=48
scene.cycles.use_denoising=False;scene.render.resolution_x=1600;scene.render.resolution_y=1000;scene.render.resolution_percentage=100
scene.world.color=(.18,.18,.18);scene.view_settings.view_transform='AgX'
floor_mat=bpy.data.materials.new('Studio_floor');floor_mat.diffuse_color=(.024,.041,.048,1)
bpy.ops.mesh.primitive_plane_add(size=200,location=(0,0,-.76));floor=bpy.context.object;floor.name='STUDIO_floor';floor.data.materials.append(floor_mat)
def light(name,pos,power,size,color):
 bpy.ops.object.light_add(type='AREA',location=pos);o=bpy.context.object;o.name=name;o.data.energy=power;o.data.shape='DISK';o.data.size=size;o.data.color=color;o.rotation_euler=(Vector((0,0,0))-o.location).to_track_quat('-Z','Y').to_euler()
light('STUDIO_key',(-3,-4,6),850,5,(.85,.93,1));light('STUDIO_fill',(2,4,4),1100,4,(.63,.79,1));light('STUDIO_rim',(1,-1,5),550,3,(1,.88,.68))
bpy.ops.object.camera_add();cam=bpy.context.object;cam.name='STUDIO_camera';scene.camera=cam;cam.data.type='ORTHO'
def render(name,pos,scale):
 cam.location=pos;cam.rotation_euler=(Vector((0,0,0))-cam.location).to_track_quat('-Z','Y').to_euler();cam.data.ortho_scale=scale
 floor.hide_render = name == 'underside.png'
 scene.render.filepath=str(P/'previews'/name);bpy.ops.render.render(write_still=True)
render('hero.png',(-4.8,-7,3.6),5.15)
render('side.png',(0,-8,0),4.6)
render('top.png',(0,0,8),4.6)
render('rear.png',(5.8,-5.8,2.7),4.5)
render('underside.png',(-3,-6,-3),4.9)
# Keep hero view and pack atlas.
cam.location=(-4.8,-7,3.6);cam.rotation_euler=(-cam.location).to_track_quat('-Z','Y').to_euler();cam.data.ortho_scale=5.15
floor.hide_render=False
bpy.ops.wm.save_as_mainfile(filepath=str(P/'kh35u.blend'),compress=True)
triangles=sum(sum(len(p.vertices)-2 for p in ob.data.polygons) for ob in parts)
report={'mesh_objects':len(parts),'groups':len(groups),'triangles':triangles,'vertices':sum(len(o.data.vertices) for o in parts),'atlas':[256,256],'bounds_game_units':[-1.96,1.94],'axis':'Blender: nose -X, up +Z; Blockbench/GLB: nose -X, up +Y','animation':'Static deployed display; no physical or launch simulation','checks':{'finite_vertices':all(math.isfinite(c) for ob in parts for v in ob.data.vertices for c in v.co),'uv_in_bounds':all(0<=c<=1 for ob in parts for uv in ob.data.uv_layers.active.data for c in uv.uv),'nonzero_face_area':all(p.area>1e-10 for ob in parts for p in ob.data.polygons),'positive_object_scale':all(all(v>0 for v in ob.scale) for ob in parts)}}
(P/'validation.json').write_text(json.dumps(report,indent=2));print('KH35U_REPORT',json.dumps(report))
