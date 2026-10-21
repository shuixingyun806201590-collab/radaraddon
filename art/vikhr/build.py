"""Original, exterior-only stylized game mesh. Run with Blender 4.3+."""
import bpy, math, json, uuid, base64, os
from pathlib import Path
from mathutils import Vector
P=Path(__file__).resolve().parent
bpy.ops.object.select_all(action='SELECT');bpy.ops.object.delete(use_global=False)
for m in list(bpy.data.materials):bpy.data.materials.remove(m)
tex=bpy.data.images.load(str(P/'vikhr_atlas.png'));tex.pack()
mat=bpy.data.materials.new('Vikhr_pixel_atlas');mat.use_nodes=True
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
# Model authoring axes: nose -X, Blender up +Z. All dimensions are game units.
import shutil
from mathutils import Matrix
TAIL_FOLD_ANGLE=math.radians(120)
FPS=30;SLOTS=[(-.36,.42),(.36,.42),(-.54,.02),(-.18,.02),(.18,.02),(.54,.02)];ORDER=[2,5,0,1,3,4]
(P/'previews').mkdir(exist_ok=True)
def empty(name,parent=None,at=(0,0,0)):
 o=bpy.data.objects.new(name,None);bpy.context.collection.objects.link(o);o.parent=parent;o.location=at;return o
def adopt(ob,parent):ob.parent=parent;return ob
def smooth(x):x=max(0,min(1,x));return x*x*(3-2*x)
system=empty('VIKHR_SYSTEM');rack=empty('APU6_CARRIER',system);rounds=[];caps=[];finbones=[]
# Independent removable launch tubes; upper two + lower four is this game adapter layout.
for i,(y,z) in enumerate(SLOTS):
 g=empty(f'TUBE_{i+1}',rack,(0,y,z))
 adopt(lathe(f'Tube_shell_{i+1}',[(-1.5,.145,.145),(1.5,.145,.145),(1.5,.114,.114),(-1.5,.114,.114),(-1.5,.145,.145)],5,16,'tube',False),g)
 for j,x in enumerate([-.88,.80]):
  adopt(lathe(f'Tube_band_{i+1}_{j}',[(x,.153,.153),(x+.09,.153,.153),(x+.09,.145,.145),(x,.145,.145),(x,.153,.153)],7,16,'tube',False),g)
  adopt(box(f'Tube_latch_{i+1}_{j}',(x+.045,0,.154),(.14,.13,.035),4,'tube'),g)
 for suffix,x,sign in [('front',-1.52,1),('rear',1.52,-1)]:
  side=1 if i<2 else -1
  pivot=empty(f'CAP_{suffix}_{i+1}',g,(x,0,side*.15));pivot['cap_sign']=side*sign
  cap=adopt(lathe(f'Cover_{suffix}_{i+1}',[(-.018,.147,.147),(.018,.147,.147)],7,16,'caps'),pivot)
  for v in cap.data.vertices:v.co.z-=side*.15
  adopt(box(f'Hinge_{suffix}_{i+1}',(x,0,side*.15),(.07,.11,.048),4,'tube'),g)
  caps.append(pivot)
# External carrier beams, gussets and a compact mating tongue for the mod rail.
for x in [-.74,.74]:
 adopt(box('Cross_member',(x,0,.64),(.14,1.31,.12),7,'carrier'),rack)
 for y in [-.55,.55]:adopt(box('Vertical_strut',(x,y,.33),(.11,.09,.62),4,'carrier'),rack)
adopt(box('Central_spine',(0,0,.77),(1.8,.20,.20),5,'carrier'),rack)
adopt(box('Mating_tongue',(0,0,.965),(.72,.11,.195),4,'carrier'),rack)
for x in [-.31,.25]:adopt(box('Adapter_contact',(x,0,1.0595),(.105,.078,.014),4,'carrier'),rack)
# Original mod rack, exact cube transforms and original UV. MC -> local nose -X.
orig=bpy.data.materials.new('Original_mod_rack');orig.use_nodes=True
im=bpy.data.images.load(str(P/'gua_jia_.png'));im.pack();n=orig.node_tree.nodes.new('ShaderNodeTexImage');n.image=im;n.interpolation='Closest';orig.node_tree.links.new(n.outputs['Color'],orig.node_tree.nodes.get('Principled BSDF').inputs['Base Color'])
source=json.loads((P/'source/gua_jia_.json').read_text());modrack=empty('ORIGINAL_MOD_RACK',system)
patterns={'down':[(0,0,1),(0,0,0),(1,0,0),(1,0,1)],'up':[(0,1,0),(0,1,1),(1,1,1),(1,1,0)],'north':[(1,1,0),(1,0,0),(0,0,0),(0,1,0)],'south':[(0,1,1),(0,0,1),(1,0,1),(1,1,1)],'west':[(0,1,0),(0,0,0),(0,0,1),(0,1,1)],'east':[(1,1,1),(1,0,1),(1,0,0),(1,1,0)]}
for i,e in enumerate(source['elements']):
 vs=[];fs=[];uvs=[];lookup={};rot=e.get('rotation',{});origin=Vector(rot.get('origin',[0,0,0]));R=Matrix.Rotation(math.radians(rot.get('angle',0)),3,rot.get('axis','y').upper())
 for side,f in e['faces'].items():
  ids=[]
  for c in patterns[side]:
   if c not in lookup:
    v=R@(Vector([e['to'][k] if c[k] else e['from'][k] for k in range(3)])-origin)+origin;v/=16
    lookup[c]=len(vs);vs.append((v.z-.5,v.x-.5,v.y+.5))
   ids.append(lookup[c])
  fs.append(ids);u0,v0,u1,v1=f['uv'];uvs.append([(u0/16,1-v0/16),(u0/16,1-v1/16),(u1/16,1-v1/16),(u1/16,1-v0/16)])
 ob=adopt(mesh(f'Original_rack_{i:02}',vs,fs,0,'original_rack'),modrack);ob.data.materials.clear();ob.data.materials.append(orig)
 for poly,coords in zip(ob.data.polygons,uvs):
  for li,co in zip(poly.loop_indices,coords):ob.data.uv_layers.active.data[li].uv=co
 ob.visible_shadow=False
# Original low-poly missile exterior, no internal mechanisms.
for i,(y,z) in enumerate(SLOTS):
 root=empty(f'MISSILE_{i+1}',system,(0,y,z));roll=empty(f'ROLL_{i+1}',root);rounds.append((root,roll));bones=[]
 def m(ob):return adopt(ob,roll)
 m(lathe(f'Body_{i+1}',[(-1.13,.072,.072),(-1.02,.084,.084),(.96,.084,.084),(1.22,.079,.079)],0,16,'missile'))
 m(lathe(f'Nose_{i+1}',[(-1.30,.018,.018),(-1.26,.047,.047),(-1.13,.072,.072)],1,16,'missile'))
 m(lathe(f'Head_tip_{i+1}',[(-1.306,.018,.018),(-1.298,.02,.02)],2,12,'missile'))
 m(lathe(f'Aft_collar_{i+1}',[(.96,.086,.086),(1.28,.082,.082)],6,16,'missile'))
 m(lathe(f'Rear_face_{i+1}',[(1.28,.078,.078),(1.29,.078,.078)],2,16,'missile'))
 for side in [-1,1]:
  ob=m(lathe(f'Rear_dark_detail_{i+1}_{side}',[(1.291,.024,.024),(1.296,.024,.024)],3,12,'missile'))
  for v in ob.data.vertices:v.co.y+=side*.035
 for x in [-1.04,-.67,-.18,.38,.93]:m(lathe(f'Seam_{i+1}',[(x,.085,.085),(x+.008,.085,.085)],4,16,'missile'))
 # Separate silhouettes and animation axes for the two fin families.
 # Tail uses a curved strip, wrapped around the body in the folded pose.
 for family,x,radius in [('TAIL',1.015,.094),('CANARD',-.88,.084)]:
  for j in range(4):
   a=j*math.pi/2;hinge=empty(f'{family}_HINGE_{i+1}_{j+1}',roll,(x,radius*math.cos(a),radius*math.sin(a)));hinge.rotation_euler.x=a
   fold=empty(f'{family}_FOLD_{i+1}_{j+1}',hinge);fold['family']=family;bones.append(fold)
   if family=='TAIL':
    # Six low-poly arc stations; clipped outer corners and a broad chord.
    stations=[(0,0,.23),(.18,0,.23),(.40,.014,.23),(.68,.037,.23),(.88,.053,.227),(1,.065,.215)]
    vs=[];R=.094;thick=.005
    for side in [-1,1]:
     for u,front,back in stations:
      angle=u*math.radians(78);radial=R*math.sin(angle);tangent=R*(1-math.cos(angle))
      for xx in [front,back]:vs.append((xx,radial-side*thick/2*math.sin(angle),tangent+side*thick/2*math.cos(angle)))
    n=len(stations);fs=[]
    for k in range(n-1):
     a0=2*k;b0=a0+2
     fs.extend([(a0,b0,b0+1,a0+1),(a0+2*n,a0+1+2*n,b0+1+2*n,b0+2*n),(a0,a0+2*n,b0+2*n,b0),(a0+1,b0+1,b0+1+2*n,a0+1+2*n)])
    fs.extend([(0,1,1+2*n,2*n),(2*n-2,4*n-2,4*n-1,2*n-1)])
    vs=[(xx,yy*math.cos(math.pi/6)+zz*math.sin(math.pi/6),-yy*math.sin(math.pi/6)+zz*math.cos(math.pi/6)) for xx,yy,zz in vs]
    adopt(mesh(f'{family}_BLADE_{i+1}_{j+1}',vs,fs,4,'fins'),fold)
   else:
    # Small aft-swept canard; broad root and narrow, clipped outer edge.
    adopt(fin(f'{family}_BLADE_{i+1}_{j+1}',[(-.019,0),(.019,0),(.056,.070),(.050,.075),(.030,.075)],0,4,'fins',.005),fold)
 finbones.append(bones)
# Correct normals before writing files.
for ob in parts:
 bpy.context.view_layer.objects.active=ob;ob.select_set(True);bpy.ops.object.mode_set(mode='EDIT');bpy.ops.mesh.select_all(action='SELECT');bpy.ops.mesh.normals_make_consistent(inside=False);bpy.ops.object.mode_set(mode='OBJECT');ob.select_set(False)
FPS=30;scene=bpy.context.scene;scene.render.fps=FPS
animated=[o for pair in rounds for o in pair]+caps+[o for bs in finbones for o in bs]
def pose(t,mode='single',key=False):
 for i,(root,roll) in enumerate(rounds):
  start=ORDER.index(i)*.7 if mode=='salvo' else (0 if i==2 else 1000);a=t-start;d=max(0,a-.55)*6;u=smooth((a-1.12)/.4);phase=max(0,a-1.12)*math.pi*3
  root.location=(-d,SLOTS[i][0]-.12*u*math.cos(phase),SLOTS[i][1]+.12*u*math.sin(phase));roll.rotation_euler.x=max(0,a-1.05)*math.pi*2.4
  for ob in finbones[i]:
   f=(1-smooth((a-1.05)/.22))*math.pi/2
   ob.rotation_euler=(f*4/3,0,0) if ob['family']=='TAIL' else (0,0,-f)
  for cap in caps[2*i:2*i+2]:cap.rotation_euler.y=cap['cap_sign']*math.radians(115)*smooth((a-.06)/.30)
 if key:
  for ob in animated:
   ob.keyframe_insert(data_path='location',frame=round(t*FPS));ob.keyframe_insert(data_path='rotation_euler',frame=round(t*FPS))
 bpy.context.view_layer.update()
# Real GLB/Blend clips: single shot and six-cell sequence. Independent named node tracks.
for mode,duration in [('single',4.6),('salvo',8.1)]:
 for ob in animated:
  ob.animation_data_create();ob.animation_data.action=bpy.data.actions.new(mode+'_'+ob.name)
 for frame in range(round(duration*FPS)+1):pose(frame/FPS,mode,True)
 for ob in animated:
  action=ob.animation_data.action
  for fc in action.fcurves:
   for k in fc.keyframe_points:k.interpolation='LINEAR'
  track=ob.animation_data.nla_tracks.new();track.name=mode;strip=track.strips.new(mode,0,action);strip.name=mode;track.mute=True;ob.animation_data.action=None
# Flatten current world pose into static Free BBModel. Animation is in GLB / Blend.
textures=[]
for tid,(name,size) in enumerate([('vikhr_atlas.png',256),('gua_jia_.png',64)]):textures.append({'name':name,'path':name,'id':str(tid),'uuid':str(uuid.uuid5(uuid.NAMESPACE_DNS,'vikhr/'+name)),'width':size,'height':size,'uv_width':size,'uv_height':size,'mode':'bitmap','source':'data:image/png;base64,'+base64.b64encode((P/name).read_bytes()).decode()})
def descendants(root):return [root]+list(root.children_recursive)
def static_export(name,objects):
 bpy.ops.object.select_all(action='DESELECT');elements=[];out={}
 for o in objects:
  o.select_set(True)
  if o.type!='MESH':continue
  tid=1 if o.data.materials[0]==orig else 0;size=[256,64][tid];uid=str(uuid.uuid5(uuid.NAMESPACE_DNS,name+'/'+o.name));out.setdefault(o.get('group','parts'),[]).append(uid)
  verts={}
  for v in o.data.vertices:
   q=o.matrix_world@v.co;verts['v'+str(v.index)]=[round(q.x*16,6),round(q.z*16,6),round(-q.y*16,6)]
  faces={}
  for poly in o.data.polygons:
   uv={}
   for li in poly.loop_indices:
    u,v=o.data.uv_layers.active.data[li].uv;uv['v'+str(o.data.loops[li].vertex_index)]=[round(u*size,5),round((1-v)*size,5)]
   ids=['v'+str(j) for j in poly.vertices]
   polygons=[ids] if len(ids)<=4 else [[ids[0],ids[k],ids[k+1]] for k in range(1,len(ids)-1)]
   for k,vs in enumerate(polygons):faces[str(poly.index)+'_'+str(k)]={'vertices':vs,'uv':{v:uv[v] for v in vs},'texture':tid}
  elements.append({'name':o.name,'type':'mesh','uuid':uid,'origin':[0,0,0],'rotation':[0,0,0],'vertices':verts,'faces':faces,'visibility':True,'export':True})
 outliner=[{'name':n,'uuid':str(uuid.uuid5(uuid.NAMESPACE_DNS,name+'/group/'+n)),'origin':[0,0,0],'children':ids,'export':True} for n,ids in out.items()]
 (P/(name+'.bbmodel')).write_text(json.dumps({'meta':{'format_version':'4.10','model_format':'free','box_uv':False},'name':name,'resolution':{'width':256,'height':256},'elements':elements,'outliner':outliner,'textures':textures},separators=(',',':')))
 bpy.ops.export_scene.gltf(filepath=str(P/(name+'.glb')),export_format='GLB',use_selection=True,export_yup=True,export_animations=False)
 bpy.ops.wm.obj_export(filepath=str(P/(name+'.obj')),export_selected_objects=True,export_materials=True,forward_axis='NEGATIVE_Z',up_axis='Y')
pose(0);static_export('apu6_loaded',descendants(system))
for c in caps:c.rotation_euler.y=c['cap_sign']*math.radians(115)
bpy.context.view_layer.update();static_export('apu6_empty',descendants(rack)+descendants(modrack))
root,roll=rounds[2];root.location=(0,0,0)
for b in finbones[2]:b.rotation_euler=(0,0,0)
bpy.context.view_layer.update();static_export('vikhr_deployed',descendants(root))
for b in finbones[2]:b.rotation_euler=(TAIL_FOLD_ANGLE,0,0) if b['family']=='TAIL' else (0,0,-math.pi/2)
bpy.context.view_layer.update();static_export('vikhr_folded',descendants(root))
pose(0)
for ob in animated:
 for tr in ob.animation_data.nla_tracks:tr.mute=False
bpy.ops.object.select_all(action='DESELECT')
for o in descendants(system):o.select_set(True)
bpy.ops.export_scene.gltf(filepath=str(P/'vikhr_launch.glb'),export_format='GLB',use_selection=True,export_yup=True,export_animations=True,export_animation_mode='NLA_TRACKS',export_force_sampling=True,export_frame_range=False)
for ob in animated:
 for tr in ob.animation_data.nla_tracks:tr.mute=True
pose(0)
# Studio: separate from exported geometry.
scene.render.engine='CYCLES';scene.cycles.samples=20;scene.cycles.use_denoising=False;scene.render.resolution_x=1600;scene.render.resolution_y=1000;scene.render.resolution_percentage=100
scene.world.color=(.18,.18,.18);scene.view_settings.view_transform='AgX'
fm=bpy.data.materials.new('Studio_floor');fm.diffuse_color=(.024,.041,.048,1)
bpy.ops.mesh.primitive_plane_add(size=200,location=(0,0,-.40));floor=bpy.context.object;floor.name='STUDIO_floor';floor.data.materials.append(fm)
for name,pos,power,size,color in [('key',(-3,-4,6),950,5,(.85,.93,1)),('fill',(2,4,4),1100,4,(.63,.79,1)),('rim',(1,-1,5),550,3,(1,.88,.68))]:
 bpy.ops.object.light_add(type='AREA',location=pos);o=bpy.context.object;o.name='STUDIO_'+name;o.data.energy=power;o.data.shape='DISK';o.data.size=size;o.data.color=color;o.rotation_euler=(-o.location).to_track_quat('-Z','Y').to_euler()
bpy.ops.object.camera_add();cam=bpy.context.object;cam.name='STUDIO_camera';scene.camera=cam;cam.data.type='ORTHO'
def render(name,pos,target,scale):
 cam.location=pos;cam.rotation_euler=(Vector(target)-cam.location).to_track_quat('-Z','Y').to_euler();cam.data.ortho_scale=scale;scene.render.filepath=str(P/'previews'/name);bpy.ops.render.render(write_still=True)
render('loaded_hero.png',(-5,-7,3.4),(0,0,.5),4.8)
render('loaded_front.png',(-7,-.001,1.5),(0,0,.5),3.1)
for c in caps:c.rotation_euler.y=c['cap_sign']*math.radians(115)
for root,roll in rounds:
 for o in descendants(root):o.hide_render=True
render('empty_hero.png',(-5,-7,3.4),(0,0,.5),4.8)
for o in descendants(rack)+descendants(modrack):o.hide_render=True
root,roll=rounds[2];root.location=(0,0,0)
for o in descendants(root):o.hide_render=False
for b in finbones[2]:b.rotation_euler=(0,0,0)
render('missile_hero.png',(-4,-6,2.6),(0,0,0),3.45)
render('missile_side.png',(0,-7,0),(0,0,0),3.1)
render('tail_detail.png',(3.8,-3,1.8),(1.10,0,0),.80)
render('canard_detail.png',(-2.5,-3,1.4),(-.85,0,0),.65)
for o in descendants(system):o.hide_render=False
pose(0);scene.frame_start=0;scene.frame_end=138
for ob in animated:
 for tr in ob.animation_data.nla_tracks:tr.mute=(tr.name!='single')
scene.frame_set(0)
cam.location=(-5,-7,3.4);cam.rotation_euler=(Vector((0,0,.5))-cam.location).to_track_quat('-Z','Y').to_euler();cam.data.ortho_scale=4.8
bpy.ops.wm.save_as_mainfile(filepath=str(P/'vikhr_system.blend'),compress=True)
checks={'finite_vertices':all(math.isfinite(c) for o in parts for v in o.data.vertices for c in v.co),'uv_bounds':all(0<=c<=1 for o in parts for uv in o.data.uv_layers.active.data for c in uv.uv),'nonzero_face_area':all(p.area>1e-10 for o in parts for p in o.data.polygons),'positive_scales':all(c>0 for o in parts for c in o.scale)}
checks['bbmodel_faces_at_most_four_vertices']=all(len(f['vertices'])<=4 for p in P.glob('*.bbmodel') for e in json.loads(p.read_text())['elements'] for f in e['faces'].values())
assert all(checks.values()),checks
# Folded missile clearance checked geometrically, not only by named radius.
for ob in animated:
 for tr in ob.animation_data.nla_tracks:tr.mute=True
pose(0);foldradius=max(math.hypot((o.matrix_world@v.co).y-SLOTS[2][0],(o.matrix_world@v.co).z-SLOTS[2][1]) for o in descendants(rounds[2][0]) if o.type=='MESH' for v in o.data.vertices)
assert foldradius<.114,foldradius
assert (1.05-.55)*6-1.30>1.5
report={'mesh_objects':len(parts),'triangles':sum(sum(len(p.vertices)-2 for p in o.data.polygons) for o in parts),'missile_meshes':sum(o.type=='MESH' for o in descendants(rounds[2][0])),'tube_count':6,'cap_count':12,'revision':'distinct swept canards and curved wraparound tail fins','original_rack_elements':21,'folded_radius':foldradius,'tube_inner_radius':.114,'fin_deploy_tail_clearance':(1.05-.55)*6-1.30-1.5,'clips':['single','salvo'],'checks':checks,'minecraft_runtime':'NOT_RUN'}
(P/'validation.json').write_text(json.dumps(report,indent=2));print('VIKHR_REPORT',json.dumps(report))
(P/'mount_contract.json').write_text(json.dumps({'units':'artistic game units, not engineering measurements','axes':'Blender nose -X up +Z; GLB nose -X up +Y','launcher_layout':'upper 2 / lower 4 game adapter','tube_centers_blender':SLOTS,'fire_order_1based':[i+1 for i in ORDER],'mod_rack_source':'radaraddon:custom/gua_jia_','original_rack_to_blender':'(mcX,mcY,mcZ) -> (mcZ-.5,mcX-.5,mcY+.5)','mount_contact_blender_z':1.0625,'fold_axes_blender':{'TAIL':'local X: +120 degrees folded, 0 deployed','CANARD':'local Z: -90 degrees folded, 0 deployed'},'single_duration':4.6,'salvo_duration':8.1,'animation_notes':'Timings, spiral radius and spin are artistic. Not a real guidance or ballistic model. BBModel/OBJ are static; GLB and Blend contain animation.','runtime_registration':'NOT_IMPLEMENTED'},indent=2))
