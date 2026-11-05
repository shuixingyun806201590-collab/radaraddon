"""Import authored BB meshes, export positive-scale GLBs/Blend/OBJ, validate and render."""
from pathlib import Path
import bpy,json,math,hashlib,sys,struct
from mathutils import Vector
from mathutils.bvhtree import BVHTree
P=Path(__file__).resolve().parent
bpy.ops.object.select_all(action='SELECT');bpy.ops.object.delete(use_global=False)
for m in list(bpy.data.materials):bpy.data.materials.remove(m)
def v(p):return Vector((p[0]/16,-p[2]/16,p[1]/16))
def mat(name,file,glow=None):
    m=bpy.data.materials.new(name);m.use_nodes=True;n=m.node_tree.nodes.new('ShaderNodeTexImage');n.image=bpy.data.images.load(str(P/file));n.image.pack();n.interpolation='Closest'
    bs=m.node_tree.nodes.get('Principled BSDF');bs.inputs['Roughness'].default_value=.85;m.node_tree.links.new(n.outputs['Color'],bs.inputs['Base Color'])
    # Every authored face samples opaque texels. Keep solid GLB materials opaque;
    # exporting the atlas' unused transparent margin as BLEND breaks depth sorting.
    bs.inputs['Alpha'].default_value=1
    if glow:
        g=m.node_tree.nodes.new('ShaderNodeTexImage');g.image=bpy.data.images.load(str(P/glow));g.image.pack();g.interpolation='Closest'
        m.node_tree.links.new(g.outputs['Color'],bs.inputs['Emission Color']);bs.inputs['Emission Strength'].default_value=.7
    return m
mats=[mat('Bread_CIWS_original','bread_ciws.png','bread_ciws_glow.png'),mat('SeaRAM_module','searam_module.png')]
def load(name):
    d=json.loads((P/(name+'.bbmodel')).read_text());es={e['uuid']:e for e in d['elements']};obs=[];bones={};bounds={}
    def walk(nodes,parent=None):
        for n in nodes:
            if isinstance(n,dict):
                o=bpy.data.objects.new(n['name'],None);bpy.context.collection.objects.link(o)
                pivot=v(n.get('origin',[0,0,0]));pp=parent['asset_pivot'] if parent else [0,0,0]
                o.parent=parent;o.location=pivot-Vector(pp);o['asset_pivot']=list(pivot)
                bones[n['name']]=o;obs.append(o);walk(n['children'],o)
            else:
                e=es[n];keys=list(e['vertices']);pivot=Vector(parent['asset_pivot']);vertices=[v(e['vertices'][k])-pivot for k in keys]
                faces=[[keys.index(k) for k in f['vertices']] for f in e['faces'].values()]
                me=bpy.data.meshes.new(e['name']);me.from_pydata(vertices,[],faces);me.update();o=bpy.data.objects.new(e['name'],me);bpy.context.collection.objects.link(o);o.parent=parent
                o['retained_source']=e.get('original_source_cube','');obs.append(o)
                for m in mats:me.materials.append(m)
                uv=me.uv_layers.new(name='UVMap')
                for poly,f in zip(me.polygons,e['faces'].values()):
                    tid=f['texture'];poly.material_index=tid;size=[256,128][tid]
                    for li,k in zip(poly.loop_indices,f['vertices']):
                        x,y=f['uv'][k];uv.data[li].uv=(x/size,1-y/size)
                o['asset_name']=e['name']
    walk(d['outliner']);bpy.context.view_layer.update();return d,obs,bones
d,obs,bones=load('searam');sd,sobs,sbones=load('source_ciws')
def select(objects):
    bpy.ops.object.select_all(action='DESELECT')
    for o in objects:o.select_set(True)
def export(name,objects,animated=False):
    select(objects);bpy.ops.export_scene.gltf(filepath=str(P/(name+'.glb')),export_format='GLB',use_selection=True,export_yup=True,
      export_animations=animated,export_force_sampling=True,export_animation_mode='ACTIONS')
export('searam',obs);export('source_ciws',sobs)
raw=(P/'searam.glb').read_bytes();length=struct.unpack_from('<I',raw,12)[0];gltf=json.loads(raw[20:20+length])
assert all(m.get('alphaMode','OPAQUE')=='OPAQUE' for m in gltf['materials'])
select(obs);bpy.ops.wm.obj_export(filepath=str(P/'searam.obj'),export_selected_objects=True,export_materials=True,forward_axis='NEGATIVE_Z',up_axis='Y')
# Keep source textures referenced by the portable OBJ beside it.
meshes=[o for o in obs if o.type=='MESH'];original=[o for o in meshes if o['retained_source']]
new=[o for o in meshes if not o['retained_source']]
def worldverts(o):return [o.matrix_world@q.co for q in o.data.vertices]
def bvh(o):return BVHTree.FromPolygons(worldverts(o),[list(f.vertices) for f in o.data.polygons])
pitch=bones['launcher_pitch'];yaw=bones['yaw'];radar=bones['radar'];base=bones['base']
def under(o,g):
    while o:
        if o==g:return True
        o=o.parent
    return False
moving=[o for o in meshes if under(o,pitch)]
fixed=[o for o in original if not under(o,base)]
pose_checks=[];unintended=[];hinge0=pitch.matrix_world.translation.copy();radar0=radar.matrix_world.copy()
for deg in range(0,61,5):
    pitch.rotation_euler.x=math.radians(deg);bpy.context.view_layer.update()
    assert (pitch.matrix_world.translation-hinge0).length<1e-8
    assert all(abs(radar.matrix_world[i][j]-radar0[i][j])<1e-8 for i in range(4) for j in range(4))
    for a in moving:
        aa=bvh(a)
        for b in fixed:
            if aa.overlap(bvh(b)):unintended.append([deg,a.name,b.name])
    pose_checks.append(deg)
pitch.rotation_euler.x=0;bpy.context.view_layer.update()
assert not unintended,unintended[:20]
verts=[p for o in meshes for p in worldverts(o)]
checks={'finite_vertices':all(math.isfinite(x) for p in verts for x in p),'positive_object_scales':all(all(s>0 for s in o.scale) for o in obs),
 'nonzero_faces':all(f.area>1e-10 for o in meshes for f in o.data.polygons),'UV_in_bounds':all(0<=x<=1 for o in meshes for t in o.data.uv_layers.active.data for x in t.uv),
 'tri_or_quad_faces':all(len(f.vertices)<=4 for o in meshes for f in o.data.polygons),'retained_original_count':len(original)==13,'11_slot_groups':len([x for x in bones if x.startswith('slot_')])==11,
 'no_launcher_original_collision_0_to_60':not unintended,'solid_glb_materials_opaque':True}
assert all(checks.values()),checks
report={'checks':checks,'meshes':len(meshes),'triangles':sum(len(f.vertices)-2 for o in meshes for f in o.data.polygons),
 'bounds_blender_blocks':[[min(p[i] for p in verts) for i in range(3)],[max(p[i] for p in verts) for i in range(3)]],
 'pitch_samples_degrees':pose_checks,'fixed_pitch_pivot':True,'radar_independent_of_pitch':True,'unintended_original_intersections':unintended,
 'scope':'model geometry/UV/rig validation, not Minecraft/Forge runtime verification'}
(P/'model_validation.json').write_text(json.dumps(report,indent=2))
# Independent artistic traverse/elevation motion; no gun spin or physical launch simulation.
scene=bpy.context.scene;scene.render.fps=30;scene.frame_start=1;scene.frame_end=181
for bone,axis,frames in [(yaw,2,[(1,0),(61,-35),(121,35),(181,0)]),(pitch,0,[(1,0),(61,35),(121,55),(181,0)])]:
    for frame,deg in frames:bone.rotation_euler[axis]=math.radians(deg);bone.keyframe_insert(data_path='rotation_euler',frame=frame)
    bone.animation_data.action.name='aim_demo_'+bone.name
    for fc in bone.animation_data.action.fcurves:
        for key in fc.keyframe_points:key.interpolation='LINEAR'
scene.frame_set(1);export('searam_aim_demo',obs,True)
for bone in [yaw,pitch]:
    bone.animation_data.action=None;bone.rotation_euler=(0,0,0)
bpy.context.view_layer.update()
# Neutral lighting: comparable source/new turntables, no heavy bloom or procedural surface noise.
scene.render.engine='CYCLES';scene.cycles.samples=24;scene.cycles.use_denoising=False
scene.render.resolution_x=1440;scene.render.resolution_y=1280;scene.render.resolution_percentage=100
scene.world.color=(.28,.28,.28);scene.view_settings.view_transform='Standard';scene.view_settings.look='Medium High Contrast'
fm=bpy.data.materials.new('Studio floor');fm.diffuse_color=(.12,.16,.19,1)
bpy.ops.mesh.primitive_plane_add(size=200,location=(0,0,-.012));floor=bpy.context.object;floor.name='STUDIO_floor';floor.data.materials.append(fm)
for name,at,power,size in [('key',(-4,5,8),1200,6),('fill',(5,3,5),700,5),('rim',(0,-5,7),900,4)]:
    bpy.ops.object.light_add(type='AREA',location=at);o=bpy.context.object;o.name='STUDIO_'+name;o.data.energy=power;o.data.shape='DISK';o.data.size=size
    o.rotation_euler=(Vector((0,.3,1.7))-o.location).to_track_quat('-Z','Y').to_euler()
bpy.ops.object.camera_add();cam=bpy.context.object;cam.name='STUDIO_camera';cam.data.type='ORTHO';scene.camera=cam
def render(name,source=False,elevation=0,at=(6,9,6),target=(0,.45,1.8),scale=5.4):
    for o in obs:o.hide_render=source
    for o in sobs:o.hide_render=not source
    pitch.rotation_euler.x=math.radians(elevation);bpy.context.view_layer.update()
    cam.location=Vector(at);cam.rotation_euler=(Vector(target)-cam.location).to_track_quat('-Z','Y').to_euler();cam.data.ortho_scale=scale
    scene.render.filepath=str(P/'previews'/(name+'.png'));bpy.ops.render.render(write_still=True)
if '--skip-renders' not in sys.argv:
    render('searam_hero');render('searam_front',at=(0,12,2.2),target=(0,.4,1.8),scale=4.8)
    render('searam_side',at=(12,0,2),target=(0,.7,1.75),scale=5.2)
    render('searam_rear',at=(-6,-9,5));render('searam_elevated',elevation=45)
    render('source_ciws',source=True)
    render('searam_ports',at=(3,9,3.4),target=(0,2.2,1.55),scale=2.2)
pitch.rotation_euler.x=0
for o in obs:o.hide_render=False
for o in sobs:o.hide_render=True;o.hide_set(True)
# Keep the demo actions available in the .blend without changing the default pose.
for name in ['yaw','launcher_pitch']:
    action=bpy.data.actions.get('aim_demo_'+name)
    if action:
        bone=bones[name];bone.animation_data_create();track=bone.animation_data.nla_tracks.new();track.name='aim_demo';track.strips.new('aim_demo',1,action);track.mute=True
cam.location=(6,9,6);cam.rotation_euler=(Vector((0,.45,1.8))-cam.location).to_track_quat('-Z','Y').to_euler();cam.data.ortho_scale=5.4
bpy.ops.wm.save_as_mainfile(filepath=str(P/'searam.blend'),compress=True)
print('SEARAM_VALIDATION',json.dumps(report))
