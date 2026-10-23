"""S-25-O / O-25 original exterior game art. Blender 4.3+. No weapon simulation."""
from pathlib import Path
import bpy, math, json, base64, uuid, hashlib
from mathutils import Vector, Matrix
from mathutils.bvhtree import BVHTree
P=Path(__file__).resolve().parent
CENTER=.29;HINGE_X=1.46;HINGE_R=.09;FOLD=-math.atan2(.495,.35);FPS=30
bpy.ops.object.select_all(action='SELECT');bpy.ops.object.delete(use_global=False)
for m in list(bpy.data.materials):bpy.data.materials.remove(m)
parts=[];bones=[];REPORT={}
def material(name,file):
 m=bpy.data.materials.new(name);m.use_nodes=True;n=m.node_tree.nodes.new('ShaderNodeTexImage');n.image=bpy.data.images.load(str(P/file));n.image.pack();n.interpolation='Closest';bs=m.node_tree.nodes.get('Principled BSDF');bs.inputs['Roughness'].default_value=.78;m.node_tree.links.new(n.outputs['Color'],bs.inputs['Base Color']);return m
atlas=material('S25O_original_atlas','s25o_atlas.png');rackmat=material('Original_mod_rack','gua_jia_.png')
def empty(name,parent=None,at=(0,0,0)):
 o=bpy.data.objects.new(name,None);bpy.context.collection.objects.link(o);o.parent=parent;o.location=at;return o
system=empty('S25O_SYSTEM');rocket=empty('ROCKET',system);launcher=empty('O25_LAUNCHER',system);rackroot=empty('ORIGINAL_MOD_RACK',system)
def mesh(name,vs,fs,tile=0,parent=rocket,group='body'):
 me=bpy.data.meshes.new(name);me.from_pydata(vs,[],fs);me.update();o=bpy.data.objects.new(name,me);bpy.context.collection.objects.link(o);o.parent=parent;o['group']=group;me.materials.append(atlas);parts.append(o);uv=me.uv_layers.new()
 x=(tile%8)*64+5;y=(tile//8)*64+5
 for f in me.polygons:
  for j,li in enumerate(f.loop_indices):
   q=[(0,0),(1,0),(1,1),(0,1)][j%4];uv.data[li].uv=((x+q[0]*54)/512,1-(y+q[1]*54)/512)
 return o
def lathe(name,rings,tile=0,n=24,parent=rocket,group='body',cap=True):
 vs=[(x,r*math.cos(j*2*math.pi/n),r*math.sin(j*2*math.pi/n)) for x,r in rings for j in range(n)];fs=[]
 for k in range(len(rings)-1):
  for j in range(n):fs.append((k*n+j,(k+1)*n+j,(k+1)*n+(j+1)%n,k*n+(j+1)%n))
 if cap:
  first=len(vs);vs.extend([(rings[0][0],0,0),(rings[-1][0],0,0)])
  for j in range(n):fs.extend([(first,(j+1)%n,j),(first+1,(len(rings)-1)*n+j,(len(rings)-1)*n+(j+1)%n)])
 return mesh(name,vs,fs,tile,parent,group)
def ring(name,x,width,radius,tile=4,parent=rocket,group='body',inside=None):
 ri=radius-.006 if inside is None else inside
 return lathe(name,[(x,radius),(x+width,radius),(x+width,ri),(x,ri),(x,radius)],tile,24,parent,group,False)
def box(name,c,size,tile=0,parent=rocket,group='body'):
 x,y,z=c;a,b,c=[s/2 for s in size];vs=[(x+sx*a,y+sy*b,z+sz*c) for sx,sy,sz in [(-1,-1,-1),(-1,-1,1),(-1,1,1),(-1,1,-1),(1,-1,-1),(1,-1,1),(1,1,1),(1,1,-1)]]
 return mesh(name,vs,[(0,3,2,1),(4,5,6,7),(0,1,5,4),(3,7,6,2),(1,2,6,5),(0,4,7,3)],tile,parent,group)
def prism(name,outline,thickness,tile,parent,group):
 n=len(outline);vs=[(x,r,t) for t in [-thickness/2,thickness/2] for x,r in outline];fs=[]
 for j in range(1,n-1):fs.extend([(0,j+1,j),(n,n+j,n+j+1)])
 fs.extend([(j,(j+1)%n,(j+1)%n+n,j+n) for j in range(n)])
 return mesh(name,vs,fs,tile,parent,group)
def label(name,x0,x1,r,patch,parent):
 # Curved decal strip stays outside the cylinder instead of crossing its center facet.
 vs=[];fs=[];rows=8
 for k in range(rows+1):
  z=.039-.078*k/rows;y=-math.sqrt(r*r-z*z)-.0015;vs.extend([(x0,y,z),(x1,y,z)])
 for k in range(rows):fs.append((2*k,2*k+2,2*k+3,2*k+1))
 o=mesh(name,vs,fs,0,parent,'stencil')
 for f in o.data.polygons:
  for li in f.loop_indices:
   vi=o.data.loops[li].vertex_index;k=vi//2;u=patch+(255 if vi%2 else 0);v=320+63*k/rows;o.data.uv_layers.active.data[li].uv=(u/512,1-v/512)
 return o
# Distinct S-25-O bulged head. The grid is only a visual surface texture.
lathe('Nose_tip',[(-1.88,.012),(-1.851,.022),(-1.82,.026)],4,16,group='nose')
lathe('Nose_cone',[(-1.822,.026),(-1.67,.071),(-1.61,.099)],1,24,group='nose')
headrings=[(-1.61,.101),(-1.54,.148),(-1.38,.199),(-1.30,.207),(-1.18,.207),(-1.05,.170),(-.97,.134)]
head=lathe('Bulged_grid_casing',headrings,2,32,group='warhead')
for k in range(len(headrings)-1):
 for j in range(32):
  f=head.data.polygons[k*32+j];u0=j/32;u1=(j+1)/32;v0=(headrings[k][0]+1.61)/.64;v1=(headrings[k+1][0]+1.61)/.64
  for li,(u,v) in zip(f.loop_indices,[(u0,v0),(u0,v1),(u1,v1),(u1,v0)]):head.data.uv_layers.active.data[li].uv=((1+u*510)/512,1-(161+v*125)/512)
ring('Head_center_band',-1.30,.045,.210,1,group='warhead',inside=.205)
ring('Head_rear_collar',-.981,.036,.140,4,group='warhead',inside=.128)
lathe('Motor_outer_shell',[(-.95,.130),(-.88,.133),(1.30,.133),(1.36,.129)],0,24,group='motor')
for i,x in enumerate([-.875,-.72,.58,1.25]):ring('Body_seam_'+str(i),x,.008,.1345,5,group='motor',inside=.131)
ring('Aft_structural_collar',1.30,.14,.138,1,group='tail_hub',inside=.126)
lathe('Rear_face',[(1.43,.127),(1.444,.127)],2,24,group='tail_hub')
for i in range(4):
 a=math.pi/4+i*math.pi/2
 g=empty('EXHAUST_'+str(i+1),rocket,(0,.071*math.cos(a),.071*math.sin(a)))
 lathe('Outlet_rim_'+str(i+1),[(1.437,.049),(1.68,.047),(1.70,.046),(1.70,.037),(1.62,.035)],4,16,g,'exterior_outlets',False)
 lathe('Outlet_shadow_'+str(i+1),[(1.619,.035),(1.622,.035)],3,16,g,'exterior_outlets')
 # Each fin has its own tangent-axis pivot, not the whole rocket origin.
 base=empty('TAIL_AZIMUTH_'+str(i+1),rocket,(HINGE_X,HINGE_R*math.cos(i*math.pi/2),HINGE_R*math.sin(i*math.pi/2)));base.rotation_euler.x=i*math.pi/2
 bone=empty('TAIL_FOLD_'+str(i+1),base);bones.append(bone)
 outline=[(-.07,0),(.07,0),(.42,.495),(.29,.495),(.255,.455)]
 prism('Tail_blade_'+str(i+1),outline,.010,4,bone,'tail_fins')
 # Small raised center rib follows the same pivot as its blade.
 prism('Tail_rib_'+str(i+1),[(-.013,.036),(.018,.036),(.352,.470),(.329,.470)],.016,1,bone,'tail_fins')
 h=empty('HINGE_HOUSING_'+str(i+1),rocket);h.rotation_euler.x=i*math.pi/2
 box('Hinge_block_'+str(i+1),(1.415,.126,0),(.103,.028,.035),1,h,'tail_hub')
label('Rocket_stencil',-.68,-.26,.133,0,rocket)
# Single hollow O-25 tube with two suspension contact lugs; mounting details are
# a game adapter, not a claim of measured real-world hardware.
lathe('O25_hollow_shell',[(-.92,.174),(-.86,.172),(2.13,.172),(2.18,.166),(2.18,.157),(-.92,.157),(-.92,.174)],8,32,launcher,'launch_tube',False)
for j,x in enumerate([-.91,2.11]):ring('O25_end_rim_'+str(j),x,.045,.179,4,launcher,'tube_rims',.156)
for j,x in enumerate([-.52,.95]):
 ring('O25_clamp_band_'+str(j),x,.075,.181,5,launcher,'tube_mounts',.170)
 box('O25_band_saddle_'+str(j),(x+.037,0,.186),(.15,.17,.050),5,launcher,'tube_mounts')
box('O25_top_spine',(.29,0,.220),(1.75,.12,.060),8,launcher,'tube_mounts')
for i,x in enumerate([-.31,.25]):
 box('Rack_contact_lug_'+str(i),(x,0,.26025),(.105,.078,.0325),4,launcher,'rack_contacts')
box('O25_spine_end',(.99,0,.218),(.22,.13,.055),5,launcher,'tube_mounts')
label('Launcher_stencil',-.30,.26,.172,256,launcher)
for x in [-.70,1.88]:
 for sign in [-1,1]:box('Tube_alignment_mark',(x,sign*.172,0),(.012,.003,.075),7,launcher,'tube_markings')
# Reuse the original rack vertices, face UV and PNG exactly. Convert MC north
# coordinates to this common authoring frame, with nose -X and up +Z.
source=json.loads((P/'source/gua_jia_.json').read_text())
patterns={'down':[(0,0,1),(0,0,0),(1,0,0),(1,0,1)],'up':[(0,1,0),(0,1,1),(1,1,1),(1,1,0)],'north':[(1,1,0),(1,0,0),(0,0,0),(0,1,0)],'south':[(0,1,1),(0,0,1),(1,0,1),(1,1,1)],'west':[(0,1,0),(0,0,0),(0,0,1),(0,1,1)],'east':[(1,1,1),(1,0,1),(1,0,0),(1,1,0)]}
for i,e in enumerate(source['elements']):
 vs=[];fs=[];uvs=[];lookup={};rr=e.get('rotation',{});origin=Vector(rr.get('origin',[0,0,0]));R=Matrix.Rotation(math.radians(rr.get('angle',0)),3,rr.get('axis','y').upper())
 for side,f in e['faces'].items():
  ids=[]
  for c in patterns[side]:
   if c not in lookup:
    v=R@(Vector([e['to'][k] if c[k] else e['from'][k] for k in range(3)])-origin)+origin;v/=16;lookup[c]=len(vs);vs.append((v.z-.5,v.x-.5,v.y-CENTER))
   ids.append(lookup[c])
  fs.append(ids);u0,v0,u1,v1=f['uv'];q=[(u0/16,1-v0/16),(u0/16,1-v1/16),(u1/16,1-v1/16),(u1/16,1-v0/16)];turn=int(f.get('rotation',0)//90)%4;uvs.append(q[turn:]+q[:turn])
 ob=mesh('Original_rack_'+str(i),vs,fs,0,rackroot,'original_mod_rack');ob.data.materials.clear();ob.data.materials.append(rackmat);ob.visible_shadow=False
 for poly,coords in zip(ob.data.polygons,uvs):
  for li,co in zip(poly.loop_indices,coords):ob.data.uv_layers.active.data[li].uv=co
# Normalize normals only on newly authored meshes. Original rack face order stays exact.
for ob in parts:
 if ob.parent==rackroot:continue
 bpy.context.view_layer.objects.active=ob;ob.select_set(True);bpy.ops.object.mode_set(mode='EDIT');bpy.ops.mesh.select_all(action='SELECT');bpy.ops.mesh.normals_make_consistent(inside=False);bpy.ops.object.mode_set(mode='OBJECT');ob.select_set(False)
def under(o,root):
 while o:
  if o==root:return True
  o=o.parent
 return False
payload=[o for o in parts if under(o,rocket)];tube=[o for o in parts if under(o,launcher)];rack=[o for o in parts if under(o,rackroot)]
def pose(opened):
 for o in bones:o.rotation_euler.z=FOLD*(1-opened)
 bpy.context.view_layer.update()
pose(0)
def bvh(o):return BVHTree.FromPolygons([o.matrix_world@v.co for v in o.data.vertices],[list(f.vertices) for f in o.data.polygons])
collisions=[];contacts=[]
for a in payload+tube:
 for b in rack:
  overlaps=bvh(a).overlap(bvh(b))
  if overlaps:(contacts if a.name.startswith('Rack_contact_lug_') else collisions).append([a.name,b.name])
assert not collisions,collisions
assert set(a for a,b in contacts)=={'Rack_contact_lug_0','Rack_contact_lug_1'},contacts
# Check the actual folded outer envelope inside the hollow tube, not just body radius.
inside=[o.matrix_world@v.co for o in payload for v in o.data.vertices if -.92-1e-7<=(o.matrix_world@v.co).x<=2.18]
maxr=max(math.hypot(v.y,v.z) for v in inside);assert maxr<.156,(maxr,'tube clearance')
hinges=[o.matrix_world.translation.copy() for o in bones]
for u in [0,.25,.5,.75,1]:
 pose(u);assert all((o.matrix_world.translation-h).length<1e-7 for o,h in zip(bones,hinges))
pose(1)
textures=[]
for i,(file,size) in enumerate([('s25o_atlas.png',512),('gua_jia_.png',64)]):textures.append({'name':file,'id':str(i),'uuid':str(uuid.uuid5(uuid.NAMESPACE_DNS,'s25o/'+file)),'width':size,'height':size,'uv_width':size,'uv_height':size,'mode':'bitmap','source':'data:image/png;base64,'+base64.b64encode((P/file).read_bytes()).decode()})
MOUNT=Matrix(((0,1,0,.5),(-1,0,0,-.5),(0,0,1,CENTER),(0,0,0,1)))
def select(obs):
 bpy.ops.object.select_all(action='DESELECT');chosen=set(obs)
 for o in list(obs):
  q=o.parent
  while q:chosen.add(q);q=q.parent
 for o in chosen:o.select_set(True)
def export(name,obs,mounted=False):
 system.matrix_world=MOUNT if mounted else Matrix.Identity(4);bpy.context.view_layer.update();es=[];groups={}
 for o in obs:
  tid=1 if o in rack else 0;size=[512,64][tid];uid=str(uuid.uuid5(uuid.NAMESPACE_DNS,name+'/'+o.name));groups.setdefault(o['group'],[]).append(uid);vs={}
  for v in o.data.vertices:
   x,y,z=o.matrix_world@v.co;vs['v'+str(v.index)]=[round(x*16,6),round(z*16,6),round(-y*16,6)]
  fs={}
  for f in o.data.polygons:
   uv={}
   for li in f.loop_indices:
    u,v=o.data.uv_layers.active.data[li].uv;uv['v'+str(o.data.loops[li].vertex_index)]=[round(u*size,5),round((1-v)*size,5)]
   fs[str(f.index)]={'vertices':['v'+str(i) for i in f.vertices],'uv':uv,'texture':tid}
  es.append({'name':o.name,'type':'mesh','uuid':uid,'origin':[0,0,0],'vertices':vs,'faces':fs,'rotation':[0,0,0],'visibility':True,'export':True})
 doc={'meta':{'format_version':'4.10','model_format':'free','box_uv':False},'name':name,'resolution':{'width':512,'height':512},'elements':es,'outliner':[{'name':n,'uuid':str(uuid.uuid5(uuid.NAMESPACE_DNS,name+'/group/'+n)),'origin':[0,0,0],'children':ids,'export':True} for n,ids in groups.items()],'textures':textures}
 (P/(name+'.bbmodel')).write_text(json.dumps(doc,separators=(',',':')))
 select(obs);bpy.ops.export_scene.gltf(filepath=str(P/(name+'.glb')),export_format='GLB',use_selection=True,export_yup=True,export_animations=False)
 bpy.ops.wm.obj_export(filepath=str(P/(name+'.obj')),export_selected_objects=True,export_materials=True,forward_axis='NEGATIVE_Z',up_axis='Y')
 verts=[o.matrix_world@v.co for o in obs for v in o.data.vertices]
 checks={'finite_vertices':all(math.isfinite(x) for v in verts for x in v),'positive_scales':all(x>0 for o in obs for x in o.scale),'nonzero_faces':all(f.area>1e-10 for o in obs for f in o.data.polygons),'uv_in_bounds':all(0<=x<=1 for o in obs for uv in o.data.uv_layers.active.data for x in uv.uv),'blockbench_faces_max_four':all(len(f.vertices)<=4 for o in obs for f in o.data.polygons)}
 assert all(checks.values()),(name,checks)
 REPORT[name]={'meshes':len(obs),'triangles':sum(len(f.vertices)-2 for o in obs for f in o.data.polygons),'groups':len(groups),'bounds_blender':[[min(v[a] for v in verts) for a in range(3)],[max(v[a] for v in verts) for a in range(3)]],'checks':checks}
 system.matrix_world=Matrix.Identity(4);bpy.context.view_layer.update()
export('s25o_flight',payload)
pose(0);export('s25o_folded',payload);export('o25_launcher',tube);export('s25o_mounted',payload+tube+rack,True);export('o25_mounted_empty',tube+rack,True)
# Short visual fin-deployment clip. Static BBModel variants remain easy to edit.
scene=bpy.context.scene;scene.render.fps=FPS;scene.frame_start=1;scene.frame_end=19
for o in bones:
 o.animation_data_create();o.animation_data.action=bpy.data.actions.new('tail_deploy_'+o.name)
 for frame,u in [(1,0),(5,.13),(12,.68),(19,1)]:o.rotation_euler.z=FOLD*(1-u);o.keyframe_insert(data_path='rotation_euler',frame=frame)
 action=o.animation_data.action
 for fc in action.fcurves:
  for key in fc.keyframe_points:key.interpolation='LINEAR'
 track=o.animation_data.nla_tracks.new();track.name='tail_deploy';strip=track.strips.new('tail_deploy',1,action);strip.name='tail_deploy';o.animation_data.action=None
scene.frame_set(1);select(payload);bpy.ops.export_scene.gltf(filepath=str(P/'s25o_deploy.glb'),export_format='GLB',use_selection=True,export_yup=True,export_animations=True,export_animation_mode='NLA_TRACKS',export_force_sampling=True)
for o in bones:
 for track in o.animation_data.nla_tracks:track.mute=True
pose(0)
def rotate(v,f):
 x,y,z=v;return {'north':(x,y,z),'east':(-z,y,x),'south':(-x,y,-z),'west':(z,y,-x)}[f]
facings={}
for f,deg in [('north',0),('east',-90),('south',180),('west',90)]:
 offset=Vector((0,CENTER-.5,-1.88));want=Vector(rotate(offset,f))+Vector((.5,.5,.5));actual=Matrix.Rotation(math.radians(deg),3,'Y')@offset+Vector((.5,.5,.5));assert (want-actual).length<1e-6
 facings[f]={'nose_marker_block':[round(x,6) for x in want],'forward':list(rotate((0,0,-1),f))}
contract={'status':'exterior_art_asset_not_runtime_registration','baseline':'build/latest-package-20261020@a7415bd3f957b26e330e34e875d99f036bd0231d','standalone_axes':'nose -X; Blender +Z up; GLB/BB +Y up','mounted_axes':'Minecraft north -Z; origin block corner; already includes half-block placement','standalone_blender_to_minecraft_north':'(x,y,z) -> (0.5+y, 0.29+z, 0.5+x)','blockbench_units_per_block':16,'center_y':CENTER,'rack_underside_y':.5625,'rack_scale':1,'tube_inner_radius':.157,'folded_payload_max_radius_in_tube':maxr,'minimum_radial_clearance':.156-maxr,'contact_lug_overlap':.004,'facings':facings,'animations':{'tail_deploy':'four fixed wing-root pivots; 0.6 second artistic unfolding demonstration, no flight simulation'},'runtime_note':'Future flight renderer must apply the same pose convention and put center-authored rocket 1.88 units behind a nose-anchored entity. No Java registration or gameplay change included.'}
(P/'mount_contract.json').write_text(json.dumps(contract,indent=2))
REPORT['mount_checks']={'original_rack_elements':len(rack),'unintended_rack_surface_intersections':collisions,'intentional_lug_contacts':contacts,'folded_tube_clearance':.156-maxr,'fixed_hinge_checks':True,'four_facing_checks':True,'original_rack_texture_byte_identical':(P/'gua_jia_.png').read_bytes()==(P/'source/gua_jia_.png').read_bytes()}
(P/'validation.json').write_text(json.dumps(REPORT,indent=2))
# Studio is excluded from all asset exports.
scene.render.engine='CYCLES';scene.cycles.samples=40;scene.cycles.use_denoising=False;scene.render.resolution_x=1600;scene.render.resolution_y=1000;scene.render.resolution_percentage=100;scene.view_settings.view_transform='AgX';scene.world.color=(.22,.22,.22)
fm=bpy.data.materials.new('STUDIO_floor');fm.diffuse_color=(.043,.060,.065,1);bpy.ops.mesh.primitive_plane_add(size=200,location=(0,0,-.66));floor=bpy.context.object;floor.name='STUDIO_floor';floor.data.materials.append(fm)
for name,pos,power,size,col in [('key',(-3,-4,6),1050,5,(1,.95,.85)),('fill',(2,4,4),1000,4,(.78,.88,1)),('rim',(2,-1,5),700,3,(1,.90,.73))]:
 bpy.ops.object.light_add(type='AREA',location=pos);o=bpy.context.object;o.name='STUDIO_'+name;o.data.energy=power;o.data.shape='DISK';o.data.size=size;o.data.color=col;o.rotation_euler=(-o.location).to_track_quat('-Z','Y').to_euler()
bpy.ops.object.camera_add();cam=bpy.context.object;cam.name='STUDIO_camera';cam.data.type='ORTHO';scene.camera=cam
def render(name,visible,opened,pos,scale,target=(0,0,0)):
 pose(opened)
 for o in parts:o.hide_render=o not in visible
 cam.location=Vector(pos);cam.rotation_euler=(Vector(target)-cam.location).to_track_quat('-Z','Y').to_euler();cam.data.ortho_scale=scale;scene.render.filepath=str(P/'previews'/(name+'.png'));bpy.ops.render.render(write_still=True)
render('flight_hero',payload,1,(-4,-7,3.1),4.9)
render('flight_side',payload,1,(0,-9,0),4.4)
render('flight_rear',payload,1,(5.3,-5,2.8),4.6)
render('mounted_hero',payload+tube+rack,0,(-4.5,-7,3.4),5.05,(.12,0,.17))
render('mounted_side',payload+tube+rack,0,(0,-9,.14),4.7,(.12,0,.14))
render('empty_launcher',tube+rack,0,(-5,-7,3.1),4.5,(.45,0,.12))
render('folded_tail',payload,0,(4.5,-5,2.5),2.2,(1.35,0,0))
render('head_detail',payload,1,(-4,-6,2.2),1.8,(-1.30,0,0))
pose(0)
for o in parts:
 o.hide_render=o not in payload;o.hide_set(o not in payload)
for o in bones:
 for track in o.animation_data.nla_tracks:track.mute=False
scene.frame_set(1);cam.location=(-4.5,-7,3.4);cam.rotation_euler=(Vector((.12,0,.17))-cam.location).to_track_quat('-Z','Y').to_euler();cam.data.ortho_scale=5.05
bpy.ops.wm.save_as_mainfile(filepath=str(P/'s25o_system.blend'),compress=True)
print('S25O_REPORT',json.dumps(REPORT),flush=True)
