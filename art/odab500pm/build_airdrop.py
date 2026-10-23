"""Export the sampled artistic drop motion as a separate reusable GLB animation."""
import bpy,json,math
from pathlib import Path
from mathutils import Vector
P=Path(__file__).resolve().parent
bpy.ops.wm.open_mainfile(filepath=str(P/'odab500pm_rig.blend'))
rig=bpy.data.objects['DROP_RIG'];chute=bpy.data.objects['PARACHUTE'];curves=json.loads((P/'motion_curves.json').read_text())
rig.animation_data_clear();rig.location=(0,0,0);rig.rotation_euler=(0,0,0)
parts=[o for o in bpy.data.objects if o.type=='MESH' and not o.name.startswith('STUDIO_')]
for o in parts:
 o.hide_set(False);o.hide_render=False
 if o.data.shape_keys:o.data.shape_keys.animation_data_clear()
for k in curves:
 f=k['frame']-1;x,y,z=k['position'];rx,ry,rz=k['rotation'];rig.location=(x,-z,y);rig.rotation_euler=(rx,-rz,ry);rig.keyframe_insert('location',frame=f);rig.keyframe_insert('rotation_euler',frame=f)
 for o in parts:
  if o.data.shape_keys:
   key=o.data.shape_keys.key_blocks['deploy'];key.value=k['deploy'];key.keyframe_insert('value',frame=f)
for owner in [rig]+[o.data.shape_keys for o in parts if o.data.shape_keys]:
 action=owner.animation_data.action
 for fc in action.fcurves:
  for k in fc.keyframe_points:k.interpolation='LINEAR'
 track=owner.animation_data.nla_tracks.new();track.name='airdrop';track.strips.new('airdrop',0,action);owner.animation_data.action=None
scene=bpy.context.scene;scene.frame_start=0;scene.frame_end=258;scene.frame_set(0)
bpy.ops.object.select_all(action='DESELECT')
for o in bpy.data.objects:
 if not o.name.startswith('STUDIO_'):o.select_set(True)
bpy.ops.export_scene.gltf(filepath=str(P/'airdrop.glb'),export_format='GLB',use_selection=True,export_yup=True,export_animations=True,export_animation_mode='NLA_TRACKS',export_force_sampling=True,export_morph=True)
scene.camera.location=(35,-40,25);scene.camera.rotation_euler=(Vector((0,0,15))-scene.camera.location).to_track_quat('-Z','Y').to_euler();scene.camera.data.ortho_scale=42
bpy.ops.wm.save_as_mainfile(filepath=str(P/'airdrop.blend'),compress=True)
print('AIRDROP_EXPORTED 259 frames / 8.6 artistic seconds',flush=True)
