"""Render exported GLBs with Blender; geometry and texture are never painted over."""
import bpy, sys, math
from pathlib import Path
from mathutils import Vector

HERE=Path(__file__).resolve().parent
OUT=HERE.parents[1]/'docs/ai/assets/heli_ircm_20261105'
args=sys.argv[sys.argv.index('--')+1:] if '--' in sys.argv else []
name=args[0] if args else 'heli_ircm'
destination=args[1] if len(args)>1 else str(OUT/'render_hero.png')
bpy.ops.wm.read_factory_settings(use_empty=True)
for asset,offset in ([('heli_ircm',-1.05),('heli_ircm_lateral',1.05)] if name=='pair' else [(name,0)]):
    before=set(bpy.context.scene.objects)
    bpy.ops.import_scene.gltf(filepath=str(OUT/(asset+'.glb')))
    imported=set(bpy.context.scene.objects)-before
    for o in imported:
        if o.parent is None:o.location.x+=offset
# Render a static rest scene; animated GLB/BB files are delivered separately.
for o in bpy.context.scene.objects:
    if o.animation_data:o.animation_data_clear()
    if o.name in ('head_yaw','head_pitch'):o.rotation_mode='QUATERNION';o.rotation_quaternion=(1,0,0,0)
bpy.context.view_layer.update()
# Blender imports glTF Y up as Blender Z up.
meshes=[o for o in bpy.context.scene.objects if o.type=='MESH']
for o in meshes:
    for p in o.data.polygons:p.use_smooth=False
    for mat in o.data.materials:
        if mat and mat.use_nodes:
            for n in mat.node_tree.nodes:
                if n.type=='TEX_IMAGE':n.interpolation='Closest'
verts=[o.matrix_world@Vector(p) for o in meshes for p in o.bound_box]
low=Vector(tuple(min(p[i] for p in verts) for i in range(3)))
high=Vector(tuple(max(p[i] for p in verts) for i in range(3)))
target=(low+high)/2
bpy.ops.mesh.primitive_plane_add(size=200,location=(0,0,low.z-.025))
plane=bpy.context.object;plane.name='preview_ground_only'
mat=bpy.data.materials.new('neutral_preview_ground');mat.diffuse_color=(.45,.52,.54,1);mat.use_nodes=True
mat.node_tree.nodes['Principled BSDF'].inputs['Base Color'].default_value=(.45,.52,.54,1)
mat.node_tree.nodes['Principled BSDF'].inputs['Roughness'].default_value=1
plane.data.materials.append(mat)
bpy.ops.object.camera_add(location=target+Vector((-7.5,11,4)))
cam=bpy.context.object;cam.rotation_euler=(target-cam.location).to_track_quat('-Z','Y').to_euler()
cam.data.type='ORTHO';cam.data.ortho_scale=4.65 if name=='pair' else 6.1 if name.endswith('_pair') else 3.4 if 'lateral' in name else 2.8

bpy.context.scene.camera=cam
def light(name,loc,power,size):
    data=bpy.data.lights.new(name,'AREA');data.energy=power;data.shape='DISK';data.size=size
    ob=bpy.data.objects.new(name,data);bpy.context.collection.objects.link(ob);ob.location=loc;ob.rotation_euler=(target-ob.location).to_track_quat('-Z','Y').to_euler()
light('softbox',(-3,4,8),650,5)
light('fill',(5,2,5),280,5)
scene=bpy.context.scene;scene.world=bpy.data.worlds.new('neutral_world');scene.world.use_nodes=True
scene.world.node_tree.nodes['Background'].inputs[0].default_value=(.70,.76,.80,1)
scene.world.node_tree.nodes['Background'].inputs[1].default_value=.6
scene.render.engine='CYCLES';scene.cycles.samples=64;scene.cycles.use_denoising=False
scene.render.resolution_x=2000 if name=='pair' else 1600;scene.render.resolution_y=1100;scene.render.resolution_percentage=100
scene.view_settings.view_transform='Standard';scene.view_settings.look='Medium High Contrast' if False else 'None'
scene.view_settings.exposure=0;scene.view_settings.gamma=1
scene.render.image_settings.file_format='PNG';scene.render.filepath=destination
bpy.ops.wm.save_as_mainfile(filepath=str(OUT/('comparison_scene.blend' if name=='pair' else name+'_scene.blend')))
bpy.ops.render.render(write_still=True)
