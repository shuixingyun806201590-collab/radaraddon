"""Blender renders the delivered GLB mesh and original atlas, no image painting."""
import bpy, sys, math
from pathlib import Path
from mathutils import Vector, Quaternion
ROOT=Path(__file__).resolve().parents[2];OUT=ROOT/'docs/ai/assets/soldier_20261106'
args=sys.argv[sys.argv.index('--')+1:] if '--' in sys.argv else []
mode=args[0] if args else 'lineup'
bpy.ops.wm.read_factory_settings(use_empty=True)

def add(name,offset,angle=0,clip='hold',t=0):
 before=set(bpy.context.scene.objects);bpy.ops.import_scene.gltf(filepath=str(OUT/(name+'.glb')))
 obs=set(bpy.context.scene.objects)-before;parents=[o for o in obs if o.parent is None]
 # Reset every imported action; then apply the exact authoring poses to glTF bones.
 for o in obs:
  if o.animation_data:o.animation_data_clear()
 if name.startswith('soldier_') and name!='soldier_unarmed':
  sys.path.insert(0,str(Path(__file__).parent));from build import pose,quat,SCALES
  kind={'soldier_lmg':'lmg','soldier_sniper':'svd','soldier_verba':'verba'}.get(name,'rifle');poses,_=pose(clip,t,kind)
  for o in obs:
   bone=o.name.split('.')[0]
   if bone not in poses:continue
   q=quat(poses[bone]['rotation']);conversion=Quaternion((1,0,0),math.pi/2)
   o.rotation_mode='QUATERNION';o.rotation_quaternion=conversion @ Quaternion((q[3],q[0],q[1],q[2])) @ conversion.inverted()
   if bone=='weapon':o.location=conversion @ (Vector(poses[bone]['position'])/16)
   if bone=='magazine':o.location=conversion @ Vector((0,poses[bone]['position'][1]/16,-1.6*SCALES[kind]/16))
 # glTF importer applies Y-up -> Z-up to root bones; wrap that transform.
 pivot=bpy.data.objects.new('display_position',None);bpy.context.collection.objects.link(pivot)
 for o in parents:o.parent=pivot
 pivot.location=offset;pivot.rotation_euler.z=math.radians(angle)
 for o in obs:
  if o.type!='MESH':continue
  for p in o.data.polygons:p.use_smooth=False
  for mat in o.data.materials:
   if mat and mat.use_nodes:
    for n in mat.node_tree.nodes:
     if n.type=='TEX_IMAGE':n.interpolation='Closest'

if mode=='face_compare':
 add('pillager_reference',(-1.3,0,0),0)
 add('before_face_revision/soldier_rifle',(0,0,0),0)
 add('soldier_rifle',(1.3,0,0),0,'hold',0)
 target=Vector((0,0,1.13));scale=4.8;loc=Vector((0,10,2.8));res=(1800,1100)
elif mode=='lineup':
 for name,i in [('soldier_rifle',-1),('soldier_lmg',0),('soldier_sniper',1)]:add(name,(i*.99,i*1.32,0),0,'aim',1.5)
 target=Vector((0,.3,1.08));scale=5.8;loc=Vector((-8,6,3));res=(2000,1120)
elif mode=='holding_side':
 for name,y in [('soldier_rifle',-2.4),('soldier_lmg',0),('soldier_sniper',2.4)]:add(name,(0,y,0),0,'aim',1.5)
 target=Vector((0,.35,1.08));scale=7.6;loc=Vector((-10,0,.4));res=(2400,1000)
elif mode in ['verba','verba_grey','verba_side']:
 add('verba_launcher',(0,0,1.35),0);add('verba_missile',(0,0,.5),0)
 target=Vector((0,-.4,1.08));scale=3.0;loc=Vector((-9,2.5,2.4)) if mode!='verba_side' else Vector((-10,0,0));res=(1600,1100)
 if mode=='verba_grey':
  for o in bpy.context.scene.objects:
   if o.type=='MESH':
    mat=bpy.data.materials.new('clay');mat.diffuse_color=(.38,.43,.4,1);o.data.materials.clear();o.data.materials.append(mat)
elif mode in ['verba_shoulder','verba_carry','verba_profile']:
 add('soldier_verba',(0,0,0),0,'hold' if mode=='verba_carry' else 'aim',0 if mode=='verba_carry' else 1.5)
 target=Vector((0,-.4,1.1));scale=3.5;loc=Vector((-10,0,.4)) if mode=='verba_profile' else Vector((-7,6,3.0));res=(1400,1200)
elif mode=='pose_compare':
 add('before_pose_revision/soldier_rifle',(-.85,0,0),0)
 add('soldier_rifle',(.85,0,0),0,'aim',1.5)
 target=Vector((0,0,1.08));scale=3.9;loc=Vector((-5,9,3.6));res=(1500,1100)
elif mode in ['weapons','weapons_grey','weapons_side','weapons_before']:
 # Same scale and camera on all three rows; muzzle towards screen right.
 for name,z in [('field_rifle',2.05),('squad_lmg',1.22),('marksman_svd',.39)]:
  if mode=='weapons_before':
   if name=='marksman_svd':continue
   name='before_weapon_revision/'+name
  add(name,(0,0,z),0)
 if mode=='weapons_grey':
  for o in bpy.context.scene.objects:
   if o.type=='MESH':
    mat=bpy.data.materials.new('clay');mat.diffuse_color=(.38,.43,.4,1);o.data.materials.clear();o.data.materials.append(mat)
 target=Vector((0,.32,1.24));scale=3.05;loc=Vector((-9,2.5,2.4)) if mode not in ['weapons_side'] else Vector((-10,0,0));res=(1800,1500)

else:
 add('soldier_rifle',(0,0,0),0,mode,1.5 if mode=='aim' else 1.4 if mode=='reload' else 0)
 target=Vector((0,0,1.05));scale=2.7;loc=Vector((-5,9,3.5));res=(1200,1200)
bpy.ops.mesh.primitive_plane_add(size=200,location=(0,0,-.006));floor=bpy.context.object;floor.name='preview_floor'
mat=bpy.data.materials.new('neutral_floor');mat.use_nodes=True;mat.node_tree.nodes['Principled BSDF'].inputs['Base Color'].default_value=(.58,.64,.55,1);mat.node_tree.nodes['Principled BSDF'].inputs['Roughness'].default_value=1;floor.data.materials.append(mat)
bpy.ops.object.camera_add(location=target+loc);cam=bpy.context.object;cam.rotation_euler=(target-cam.location).to_track_quat('-Z','Y').to_euler();cam.data.type='ORTHO';cam.data.ortho_scale=scale
sc=bpy.context.scene;sc.camera=cam;sc.world=bpy.data.worlds.new('world');sc.world.use_nodes=True;sc.world.node_tree.nodes['Background'].inputs[0].default_value=(.73,.78,.68,1);sc.world.node_tree.nodes['Background'].inputs[1].default_value=.65
for name,loc,power,size in [('soft_key',(-3,5,7),650,5),('fill',(4,2,5),300,4)]:
 data=bpy.data.lights.new(name,'AREA');data.energy=power;data.shape='DISK';data.size=size;o=bpy.data.objects.new(name,data);bpy.context.collection.objects.link(o);o.location=loc;o.rotation_euler=(target-o.location).to_track_quat('-Z','Y').to_euler()
sc.render.engine='CYCLES';sc.cycles.samples=32;sc.cycles.use_denoising=False;sc.render.resolution_x,sc.render.resolution_y=res;sc.render.resolution_percentage=int(args[1]) if len(args)>1 else 100;sc.view_settings.view_transform='Standard';sc.view_settings.look='None';sc.render.image_settings.file_format='PNG';sc.render.filepath=str(OUT/(mode+'.png'))
bpy.ops.render.render(write_still=True)
