"""ODAB-500PM exterior art and separate retarding-canopy rig. Blender 4.3+."""
import bpy,math,json,base64,uuid
from pathlib import Path
from mathutils import Vector
P=Path(__file__).resolve().parent
bpy.ops.object.select_all(action='SELECT');bpy.ops.object.delete(use_global=False)
parts=[];report={}
mat=bpy.data.materials.new('ODAB_paint_and_fabric');mat.use_nodes=True
tex=mat.node_tree.nodes.new('ShaderNodeTexImage');tex.image=bpy.data.images.load(str(P/'odab_atlas.png'));tex.image.pack()
bs=mat.node_tree.nodes.get('Principled BSDF');bs.inputs['Roughness'].default_value=.67;mat.node_tree.links.new(tex.outputs['Color'],bs.inputs['Base Color'])
def root(name,parent=None):
 o=bpy.data.objects.new(name,None);bpy.context.collection.objects.link(o);o.parent=parent;return o
rig=root('DROP_RIG');bomb=root('ODAB500PM_BODY',rig);chute=root('PARACHUTE',rig);chute.location.z=1.16
attach=root('PARACHUTE_ATTACHMENT',bomb);attach.location.z=1.16
nose=root('NOSE_MARKER',bomb);nose.location.z=-1.20

def mesh(name,vs,fs,tile=0,parent=bomb,group='body'):
 me=bpy.data.meshes.new(name);me.from_pydata(vs,[],fs);me.update();o=bpy.data.objects.new(name,me);bpy.context.collection.objects.link(o);o.parent=parent;o['group']=group;me.materials.append(mat);parts.append(o);uv=me.uv_layers.new()
 for f in me.polygons:
  for j,li in enumerate(f.loop_indices):
   u,v=[(.03,.03),(.97,.03),(.97,.97),(.03,.97)][j%4];uv.data[li].uv=((tile%4+u)/4,1-(tile//4+v)/4)
 return o

def lathe(name,rings,tile=0,n=32,parent=bomb,group='body',cap=True):
 vs=[(r*math.cos(j*2*math.pi/n),r*math.sin(j*2*math.pi/n),z) for z,r in rings for j in range(n)];fs=[]
 for k in range(len(rings)-1):
  for j in range(n):fs.append((k*n+j,k*n+(j+1)%n,(k+1)*n+(j+1)%n,(k+1)*n+j))
 if cap:
  c=len(vs);vs.extend([(0,0,rings[0][0]),(0,0,rings[-1][0])])
  for j in range(n):fs.extend([(c,(j+1)%n,j),(c+1,(len(rings)-1)*n+j,(len(rings)-1)*n+(j+1)%n)])
 o=mesh(name,vs,fs,tile,parent,group)
 for f in o.data.polygons:f.use_smooth=len(f.vertices)==4
 return o
def ring(name,z,w,r,tile=1,ri=None):
 ri=r-.007 if ri is None else ri
 return lathe(name,[(z,r),(z+w,r),(z+w,ri),(z,ri),(z,r)],tile,32,cap=False)
def box(name,c,s,tile=0,parent=bomb,group='body'):
 vs=[tuple(c[k]+a[k]*s[k]/2 for k in range(3)) for a in [(-1,-1,-1),(1,-1,-1),(1,1,-1),(-1,1,-1),(-1,-1,1),(1,-1,1),(1,1,1),(-1,1,1)]]
 return mesh(name,vs,[(0,3,2,1),(4,5,6,7),(0,1,5,4),(1,2,6,5),(2,3,7,6),(3,0,4,7)],tile,parent,group)
def cylinder_between(name,a,b,r,tile=1,parent=bomb,group='detail',n=8):
 a=Vector(a);b=Vector(b);axis=(b-a).normalized();u=axis.cross(Vector((0,0,1)))
 if u.length<.01:u=axis.cross(Vector((0,1,0)))
 u.normalize();v=axis.cross(u);vs=[tuple(p+r*(u*math.cos(j*2*math.pi/n)+v*math.sin(j*2*math.pi/n))) for p in [a,b] for j in range(n)]
 fs=[(j,(j+1)%n,(j+1)%n+n,j+n) for j in range(n)];return mesh(name,vs,fs,tile,parent,group)
# Same-type MAKS-2009 exterior: rounded short nose, barrel, tapered aft housing,
# four small radial stabilizers within a rear annular band. No internal structure.
lathe('Nose_access_cap',[(-1.20,.025),(-1.186,.043),(-1.166,.043)],1,24)
lathe('Rounded_nose',[(-1.168,.044),(-1.15,.078),(-1.11,.122),(-1.04,.177),(-.94,.220),(-.82,.245),(-.76,.250)],0)
ring('Nose_joint',-.774,.013,.252,1)
lathe('Main_outer_shell',[(-.76,.250),(.46,.250),(.55,.242),(.66,.207),(.78,.172),(.82,.164)],0)
ring('Aft_shell_joint',.47,.008,.248,1)
lathe('Parachute_housing',[(.80,.163),(1.125,.163),(1.16,.150)],0)
ring('Aft_retainer',1.125,.032,.176,1,ri=.151)
ring('Tail_annular_stabilizer',1.02,.132,.238,0,ri=.228)
for k in range(4):
 a=k*math.pi/2;g=root('FIN_'+str(k),bomb);g.rotation_euler.z=a
 box('Rear_stabilizer_'+str(k),(.197,0,.98),(.072,.009,.34),0,g,'tail')
 # sloped leading root of the small stabilizer
 mesh('Fin_root_'+str(k),[(.163,-.004,.75),(.231,-.004,.83),(.231,-.004,.85),(.163,-.004,.85),(.163,.004,.75),(.231,.004,.83),(.231,.004,.85),(.163,.004,.85)],[(0,3,2,1),(4,5,6,7),(0,1,5,4),(1,2,6,5),(2,3,7,6),(0,4,7,3)],0,g,'tail')
for k,z in enumerate([-.39,.29]):
 box('Lug_pad_'+str(k),(0,0.249,z),(.105,.012,.15),0,group='suspension_lugs')
 # ring opening, not a solid block lug
 vs=[];fs=[];n=12
 for yy in [.256,.276]:
  for rad in [.035,.020]:
   for j in range(n):vs.append((rad*math.cos(j*2*math.pi/n),yy+.025+rad*math.sin(j*2*math.pi/n),z))
 # Use an eye standing in YZ plane, extruded X.
 vs=[(xx,.279+rad*math.sin(j*2*math.pi/n),z+rad*math.cos(j*2*math.pi/n)) for xx in [-.008,.008] for rad in [.034,.020] for j in range(n)]
 for j in range(n):
  q=(j+1)%n;fs.extend([(j,q,n+q,n+j),(2*n+j,3*n+j,3*n+q,2*n+q),(j,2*n+j,2*n+q,q),(n+j,n+q,3*n+q,3*n+j)])
 mesh('Suspension_eye_'+str(k),vs,fs,1,group='suspension_lugs')
# Small visible surface inspection plate on upper shell.
plate=lathe('Inspection_plate',[(-.007,.039),(.007,.039)],0,24);plate.location=(0,.249,-.58);plate.rotation_euler.x=math.pi/2
# Curved stencil facing the studio camera.
vs=[];fs=[]
for k in range(9):
 a=-math.pi/2-.24+.48*k/8
 for z in [-.42,.19]:vs.append((.252*math.cos(a),.252*math.sin(a),z))
for k in range(8):fs.append((2*k,2*k+1,2*k+3,2*k+2))
o=mesh('ODAB500PM_stencil',vs,fs)
for f in o.data.polygons:
 for li in f.loop_indices:
  vi=o.data.loops[li].vertex_index;k=vi//2;u=(vi%2);v=k/8;o.data.uv_layers.active.data[li].uv=((10+u*490)/512,1-(305+v*117)/512)
# Separate canopy, 24 sewn gores and 24 suspension lines. Bottom knot is local zero.
# Deployed dimensions are art choices; public photo does not establish canopy construction.
N=48;R=1.52;H=3.15
vs=[];fs=[]
for j in range(9):
 phi=.10+(math.pi/2-.10)*j/8
 for k in range(N):
  a=k*2*math.pi/N;radius=R*math.sin(phi)*(1+.022*math.cos(a*24)*math.sin(phi));z=H+.90*math.cos(phi)-.055*math.cos(a*24)*math.sin(phi)**3
  vs.append((radius*math.cos(a),radius*math.sin(a),z))
for j in range(8):
 for k in range(N):fs.append((j*N+k,j*N+(k+1)%N,(j+1)*N+(k+1)%N,(j+1)*N+k))
canopy=mesh('Canopy_24_gores',vs,fs,4,chute,'canopy');canopy.data.materials[0].use_backface_culling=False
for f in canopy.data.polygons:f.use_smooth=True
for f in canopy.data.polygons:
 tile=4 if (f.index%N)//2%3 else 5
 for j,li in enumerate(f.loop_indices):
  u,v=[(.03,.03),(.97,.03),(.97,.97),(.03,.97)][j%4];canopy.data.uv_layers.active.data[li].uv=((tile%4+u)/4,1-(tile//4+v)/4)
ropes=[]
for k in range(24):
 a=k*2*math.pi/24;end=(R*1.022*math.cos(a),R*1.022*math.sin(a),H-.055)
 ropes.append(cylinder_between('Suspension_line_%02d'%k,(0,0,0),end,.005,6,chute,'suspension_lines',6))
 # Narrow seam tape from vent to skirt, following canopy curvature.
 seam=[];faces=[]
 for j in range(9):
  phi=.10+(math.pi/2-.10)*j/8;radius=R*math.sin(phi)*(1+.022*math.sin(phi));z=H+.90*math.cos(phi)-.055*math.sin(phi)**3+.003
  for da in [-.0035,.0035]:seam.append((radius*math.cos(a+da),radius*math.sin(a+da),z))
 for j in range(8):faces.append((j*2,j*2+1,j*2+3,j*2+2))
 mesh('Gore_tape_%02d'%k,seam,faces,6,chute,'canopy_tapes')
# Shape keys include actual suspension-line ends; no disconnected dangling lines.
chuteparts=[o for o in parts if o.parent==chute]
for o in chuteparts:
 o.shape_key_add(name='Basis');key=o.shape_key_add(name='deploy')
 for v in o.data.vertices:
  original=v.co.copy();key.data[v.index].co=original
  f=original.z/(H+.90);v.co.x*=.065;v.co.y*=.065;v.co.z*=.31
  o.data.shape_keys.key_blocks['Basis'].data[v.index].co=v.co
 key.value=1
# Correct own face normals before export.
for o in parts:
 bpy.ops.object.select_all(action='DESELECT');o.select_set(True);bpy.context.view_layer.objects.active=o
 bpy.ops.object.mode_set(mode='EDIT');bpy.ops.mesh.select_all(action='SELECT');bpy.ops.mesh.normals_make_consistent(inside=False);bpy.ops.object.mode_set(mode='OBJECT')
def under(o,r):
 while o:
  if o==r:return True
  o=o.parent
 return False
payload=[o for o in parts if under(o,bomb)]
textures=[{'name':'odab_atlas.png','id':'0','uuid':str(uuid.uuid5(uuid.NAMESPACE_DNS,'odab-atlas')),'width':512,'height':512,'uv_width':512,'uv_height':512,'mode':'bitmap','source':'data:image/png;base64,'+base64.b64encode((P/'odab_atlas.png').read_bytes()).decode()}]

def select(obs):
 bpy.ops.object.select_all(action='DESELECT')
 if any(under(o,bomb) for o in obs):
  attach.select_set(True);nose.select_set(True)
 for o in obs:
  o.select_set(True);q=o.parent
  while q:q.select_set(True);q=q.parent

def export(name,obs):
 bpy.context.view_layer.update();deps=bpy.context.evaluated_depsgraph_get();es=[];groups={};tris=0
 for o in obs:
  me=o.evaluated_get(deps).to_mesh();tid=0;size=512;uid=str(uuid.uuid5(uuid.NAMESPACE_DNS,name+'/'+o.name));groups.setdefault(o['group'],[]).append(uid)
  vertices={}
  for v in me.vertices:
   x,y,z=o.matrix_world@v.co;vertices['v'+str(v.index)]=[round(x*16,6),round(z*16,6),round(-y*16,6)]
  faces={}
  for f in me.polygons:
   uv={}
   for li in f.loop_indices:
    u,v=me.uv_layers.active.data[li].uv;uv['v'+str(me.loops[li].vertex_index)]=[round(u*size,5),round((1-v)*size,5)]
   faces[str(f.index)]={'vertices':['v'+str(i) for i in f.vertices],'uv':uv,'texture':tid};tris+=len(f.vertices)-2
  assert all(math.isfinite(a) for v in vertices.values() for a in v)
  assert all(f.area>1e-12 and len(f.vertices)<=4 for f in me.polygons),o.name
  assert all(0<=a<=1 for v in me.uv_layers.active.data for a in v.uv)
  es.append({'name':o.name,'type':'mesh','uuid':uid,'origin':[0,0,0],'vertices':vertices,'faces':faces,'rotation':[0,0,0],'visibility':True,'export':True})
  o.evaluated_get(deps).to_mesh_clear()
 doc={'meta':{'format_version':'4.10','model_format':'free','box_uv':False},'name':name,'resolution':{'width':512,'height':512},'elements':es,'outliner':[{'name':g,'uuid':str(uuid.uuid5(uuid.NAMESPACE_DNS,name+g)),'origin':[0,0,0],'children':ids,'export':True} for g,ids in groups.items()],'textures':textures}
 (P/(name+'.bbmodel')).write_text(json.dumps(doc,separators=(',',':')));select(obs)
 bpy.ops.export_scene.gltf(filepath=str(P/(name+'.glb')),export_format='GLB',use_selection=True,export_yup=True,export_animations=False,export_morph=True)
 bpy.ops.wm.obj_export(filepath=str(P/(name+'.obj')),export_selected_objects=True,export_materials=True,forward_axis='NEGATIVE_Z',up_axis='Y',apply_modifiers=True)
 report[name]={'meshes':len(obs),'triangles':tris,'finite_geometry':True,'nonzero_faces':True,'positive_scales':all(all(x>0 for x in o.scale) for o in obs),'uv_in_bounds':True}
export('odab500pm',payload)
# Independent canopy origin is at attachment, not world offset.
chute.location.z=0;export('parachute_open',chuteparts)
for o in chuteparts:o.data.shape_keys.key_blocks['deploy'].value=0
export('parachute_packed',chuteparts)
chute.location.z=1.16
for o in chuteparts:o.data.shape_keys.key_blocks['deploy'].value=1
export('odab500pm_rig',parts)
# Export deploy/sway clip separately from the full-fall art timeline.
scene=bpy.context.scene;scene.render.fps=30;scene.frame_start=1;scene.frame_end=121
for o in chuteparts:
 key=o.data.shape_keys.key_blocks['deploy']
 for f,v in [(1,0),(12,.08),(24,.72),(34,1),(121,1)]:key.value=v;key.keyframe_insert('value',frame=f)
 action=o.data.shape_keys.animation_data.action
 for fc in action.fcurves:
  for k in fc.keyframe_points:k.interpolation='LINEAR'
 track=o.data.shape_keys.animation_data.nla_tracks.new();track.name='parachute_deploy';track.strips.new('parachute_deploy',1,action);o.data.shape_keys.animation_data.action=None
for f,a in [(1,0),(34,.07),(55,-.055),(80,.042),(100,-.028),(121,0)]:
 rig.rotation_euler.y=a;rig.keyframe_insert('rotation_euler',frame=f)
action=rig.animation_data.action;track=rig.animation_data.nla_tracks.new();track.name='parachute_deploy';track.strips.new('parachute_deploy',1,action);rig.animation_data.action=None
scene.frame_set(1);select(parts);bpy.ops.export_scene.gltf(filepath=str(P/'parachute_deploy.glb'),export_format='GLB',use_selection=True,export_yup=True,export_animations=True,export_animation_mode='NLA_TRACKS',export_force_sampling=True,export_morph=True)
# Studio previews; project opens with animateable rig.
for o in chuteparts:
 for tr in o.data.shape_keys.animation_data.nla_tracks:tr.mute=True
 o.data.shape_keys.key_blocks['deploy'].value=1
for tr in rig.animation_data.nla_tracks:tr.mute=True
rig.rotation_euler=(0,0,0)
scene.render.engine='CYCLES';scene.cycles.samples=32;scene.cycles.use_denoising=False;scene.render.resolution_x=1400;scene.render.resolution_y=1000;scene.render.resolution_percentage=100;scene.view_settings.view_transform='AgX';scene.world.color=(.22,.22,.22)
for pos,power,size in [((-4,-5,7),1100,5),((4,2,6),900,4),((0,4,4),600,3)]:
 bpy.ops.object.light_add(type='AREA',location=pos);o=bpy.context.object;o.name='STUDIO_light';o.data.energy=power;o.data.size=size;o.rotation_euler=(-o.location).to_track_quat('-Z','Y').to_euler()
bpy.ops.object.camera_add();cam=bpy.context.object;cam.name='STUDIO_camera';cam.data.type='ORTHO';scene.camera=cam
scene.render.image_settings.file_format='PNG';scene.render.film_transparent=False
bpy.ops.mesh.primitive_plane_add(size=200,location=(0,0,-1.35));floor=bpy.context.object;floor.name='STUDIO_floor';fm=bpy.data.materials.new('STUDIO_floor');fm.diffuse_color=(.045,.060,.065,1);floor.data.materials.append(fm)
def render(name,pos,target,scale,showchute):
 for o in chuteparts:o.hide_render=not showchute
 cam.location=pos;cam.rotation_euler=(Vector(target)-cam.location).to_track_quat('-Z','Y').to_euler();cam.data.ortho_scale=scale;scene.render.filepath=str(P/'previews'/(name+'.png'));bpy.ops.render.render(write_still=True)
rig.rotation_euler=(math.pi/2,0,math.pi/2);bpy.context.view_layer.update();render('model_hero',(-4,-6,3),(0,0,0),3.4,False);render('model_side',(0,-7,.3),(0,0,0),3.1,False)
rig.rotation_euler=(0,0,0);render('parachute_rig',(7,-10,5),(0,0,2.0),10.5,True)
for tr in rig.animation_data.nla_tracks:tr.mute=False
for o in chuteparts:
 for tr in o.data.shape_keys.animation_data.nla_tracks:tr.mute=False
scene.frame_set(1);bpy.ops.wm.save_as_mainfile(filepath=str(P/'odab500pm_rig.blend'),compress=True)
report['animation']={'clip':'parachute_deploy','seconds':4,'independent_canopy':True,'suspension_lines':24,'same_morph_for_canopy_and_rope_endpoints':True,'attachment_local_blender':[0,0,1.16]}
(P/'model_validation.json').write_text(json.dumps(report,indent=2));print('MODEL_REPORT',json.dumps(report),flush=True)
