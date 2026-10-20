"""Reuse radaraddon's exact gua_jia_ rack; export a mount-ready exterior assembly.
Run after build.py: blender -b -t 6 -P build_mount.py
"""
import bpy,json,math,uuid,base64,hashlib,shutil
from pathlib import Path
from mathutils import Vector,Matrix
from mathutils.bvhtree import BVHTree
ROOT=Path(__file__).resolve().parent;P=ROOT/'mount';P.mkdir(exist_ok=True)
CENTER=.5625-.216-.025
bpy.ops.wm.open_mainfile(filepath=str(ROOT/'kh35u.blend'))
payload=[o for o in bpy.data.objects if o.type=='MESH' and not o.name.startswith('STUDIO_')]
# Model unit -> Minecraft block coordinate -> Blender Z-up. Proper rotation, no mirror.
for o in payload:
 o.parent=None
 for v in o.data.vertices:
  x,y,z=v.co;v.co=(y+.5,-x-.5,z+CENTER)
 o['group']='payload/'+o.get('group','body')
for o in list(bpy.data.objects):
 if o.type=='EMPTY':bpy.data.objects.remove(o,do_unlink=True)
rackmat=bpy.data.materials.new('Original_mod_rack');rackmat.use_nodes=True
tex=bpy.data.images.load(str(P/'gua_jia_.png'));tex.pack()
node=rackmat.node_tree.nodes.new('ShaderNodeTexImage');node.image=tex;node.interpolation='Closest'
bs=rackmat.node_tree.nodes.get('Principled BSDF');bs.inputs['Roughness'].default_value=.8
rackmat.node_tree.links.new(node.outputs['Color'],bs.inputs['Base Color'])
source=json.loads((P/'source/gua_jia_.json').read_text());rack=[];exact_vertices=[]
# Corner labels and vertex order match Minecraft FaceInfo.
patterns={'down':[(0,0,1),(0,0,0),(1,0,0),(1,0,1)],'up':[(0,1,0),(0,1,1),(1,1,1),(1,1,0)],'north':[(1,1,0),(1,0,0),(0,0,0),(0,1,0)],'south':[(0,1,1),(0,0,1),(1,0,1),(1,1,1)],'west':[(0,1,0),(0,0,0),(0,0,1),(0,1,1)],'east':[(1,1,1),(1,0,1),(1,0,0),(1,1,0)]}
for i,e in enumerate(source['elements']):
 lo,hi=e['from'],e['to'];rot=e.get('rotation',{});origin=Vector(rot.get('origin',[0,0,0]));R=Matrix.Rotation(math.radians(rot.get('angle',0)),3,rot.get('axis','y').upper())
 vs=[];fs=[];faceuv=[];lookup={}
 for name,face in e['faces'].items():
  inds=[]
  for c in patterns[name]:
   if c not in lookup:
    v=R@(Vector([hi[k] if c[k] else lo[k] for k in range(3)])-origin)+origin;v/=16
    lookup[c]=len(vs);vs.append((v.x,-v.z,v.y));exact_vertices.append(tuple(v))
   inds.append(lookup[c])
  fs.append(inds);u0,v0,u1,v1=face['uv'];faceuv.append([(u0/16,1-v0/16),(u0/16,1-v1/16),(u1/16,1-v1/16),(u1/16,1-v0/16)])
 me=bpy.data.meshes.new(f'rack_element_{i:02}');me.from_pydata(vs,[],fs);me.update()
 ob=bpy.data.objects.new(me.name,me);bpy.context.collection.objects.link(ob);ob.data.materials.append(rackmat);ob['group']='original_mod_rack';rack.append(ob)
 uv=me.uv_layers.new(name='UVMap')
 for poly,coords in zip(me.polygons,faceuv):
  for li,co in zip(poly.loop_indices,coords):uv.data[li].uv=co
# BVH surface intersections: only the explicitly named contact lugs may penetrate the mounting rail.
def bvh(ob):return BVHTree.FromPolygons([v.co for v in ob.data.vertices],[list(p.vertices) for p in ob.data.polygons])
rackb=[(o,bvh(o)) for o in rack];collisions=[];intentional=[];minimum=10
for ob in payload:
 tree=bvh(ob)
 for other,rt in rackb:
  overlap=tree.overlap(rt)
  if overlap:
   hit={'payload':ob.name,'rack':other.name,'triangle_pairs':len(overlap)}
   (intentional if ob.name.startswith('Suspension_lug_') else collisions).append(hit)
  if not ob.name.startswith(('Suspension_lug_','Lug_slot_')):
   for v in ob.data.vertices:
    hit=rt.find_nearest(v.co)
    if hit and hit[0] is not None:minimum=min(minimum,hit[3])
assert not collisions,collisions
# Four-facing transform check, independent corner rotation vs existing launch offset switch.
def rotate(v,f):
 x,y,z=v
 return {'north':(x,y,z),'east':(-z,y,x),'south':(-x,y,-z),'west':(z,y,-x)}[f]
pose={};nose=Vector((.5,CENTER,-1.46));offset=nose-Vector((.5,.5,.5))
for f,deg in [('north',0),('east',-90),('south',180),('west',90)]:
 # Mathematical Y rotation uses opposite sign to Minecraft blockstate clockwise yaw.
 R=Matrix.Rotation(math.radians(deg),3,'Y');v=R@offset+Vector((.5,.5,.5));q=Vector(rotate(offset,f))+Vector((.5,.5,.5))
 assert (v-q).length<1e-6,(f,v,q)
 pose[f]={'nose_marker_block':[round(x,6) for x in q],'forward':list(rotate((0,0,-1),f))}
contract={'status':'art_asset_contract_not_runtime_registration','rack_model':'radaraddon:custom/gua_jia_','rack_texture':'radaraddon:block/gua_jia_','baseline':'art/kh35u-model-20261020@13d863891aa4f662334ca3ca00789c4d61f75df9','block_anchor':[.5,0,.5],'center_y':CENTER,'body_radius':.216,'rack_underside_y':.5625,'body_to_rail_gap':.025,'dorsal_fairing_to_rail_gap':.0085,'contact_lug_overlap':.004,'standalone_blender_to_minecraft_north':'(x,y,z) -> (0.5+y, center_y+z, 0.5+x)','mounted_glb_axes':'Minecraft X/Y/Z, origin is block corner; do not add another half-block translation','blockbench_units_per_block':16,'payload_length':3.9,'payload_nose_from_center':1.96,'payload_tail_from_center':1.94,'facings':pose,'runtime_note':'Kh35U is not in FleetRound/FleetLauncherKind. These are proposed visual/launch anchors only. A future renderer must place the center-authored payload 1.96 units behind a nose-anchored entity to avoid a spawn jump. No runtime classes or weapon behavior changed.'}
(P/'mount_contract.json').write_text(json.dumps(contract,indent=2))
# UV/material-aware exporter. Original rack texture remains separate and unchanged.
shutil.copy(ROOT/'kh35u_atlas.png',P/'kh35u_atlas.png')
textures=[]
for tid,(name,size) in enumerate([('kh35u_atlas.png',256),('gua_jia_.png',64)]):
 textures.append({'name':name,'path':name,'id':str(tid),'uuid':str(uuid.uuid5(uuid.NAMESPACE_DNS,'kh35u-mounted/'+name)),'width':size,'height':size,'uv_width':size,'uv_height':size,'visible':True,'mode':'bitmap','source':'data:image/png;base64,'+base64.b64encode((P/name).read_bytes()).decode()})
def export(name,obs):
 elements=[];g={}
 for ob in obs:
  tid=1 if ob in rack else 0;size=[256,64][tid];uid=str(uuid.uuid5(uuid.NAMESPACE_DNS,'kh35u-mounted/'+ob.name));g.setdefault(ob['group'],[]).append(uid)
  vs={'v'+str(v.index):[round(v.co.x*16,6),round(v.co.z*16,6),round(-v.co.y*16,6)] for v in ob.data.vertices};faces={}
  for poly in ob.data.polygons:
   uv={}
   for li in poly.loop_indices:
    u,v=ob.data.uv_layers.active.data[li].uv;uv['v'+str(ob.data.loops[li].vertex_index)]=[round(u*size,6),round((1-v)*size,6)]
   faces[str(poly.index)]={'vertices':['v'+str(i) for i in poly.vertices],'uv':uv,'texture':tid}
  elements.append({'name':ob.name,'type':'mesh','uuid':uid,'origin':[8,CENTER*16,8],'vertices':vs,'faces':faces,'rotation':[0,0,0],'visibility':True,'export':True})
 out=[{'name':n,'uuid':str(uuid.uuid5(uuid.NAMESPACE_DNS,'kh35u-mounted/group/'+n)),'origin':[8,CENTER*16,8],'rotation':[0,0,0],'children':ids,'export':True} for n,ids in g.items()]
 doc={'meta':{'format_version':'4.10','model_format':'free','box_uv':False},'name':name,'resolution':{'width':256,'height':256},'elements':elements,'outliner':out,'textures':textures}
 (P/(name+'.bbmodel')).write_text(json.dumps(doc,separators=(',',':')))
 bpy.ops.object.select_all(action='DESELECT')
 for o in obs:o.select_set(True)
 bpy.ops.export_scene.gltf(filepath=str(P/(name+'.glb')),export_format='GLB',use_selection=True,export_yup=True,export_animations=False)
 bpy.ops.wm.obj_export(filepath=str(P/(name+'.obj')),export_selected_objects=True,export_materials=True,forward_axis='NEGATIVE_Z',up_axis='Y')
export('kh35u_mounted',payload+rack);export('mod_rack_empty',rack)
# Render at actual common scale. Empty and loaded rack reuse identical geometry.
# The original block model has coplanar intersecting cuboids. Exclude its shadow
# rays in the studio only to prevent Cycles self-shadow triangles; geometry stays exact.
for o in rack:o.visible_shadow=False
scene=bpy.context.scene;cam=scene.camera;floor=bpy.data.objects.get('STUDIO_floor');floor.location.z=-.50
scene.cycles.samples=32;scene.render.resolution_x=1600;scene.render.resolution_y=1000
center=Vector((.5,-.5,.35))
def render(name,delta,scale,empty=False):
 for o in payload:o.hide_render=empty
 cam.location=center+Vector(delta);cam.rotation_euler=(center-cam.location).to_track_quat('-Z','Y').to_euler();cam.data.ortho_scale=scale
 scene.render.filepath=str(P/'previews'/name);bpy.ops.render.render(write_still=True)
render('mounted_hero.png',(6,5,3.2),5.05)
render('mounted_side.png',(8,0,0),4.55)
render('mount_contact.png',(5,4,1.7),2.2)
render('rack_empty.png',(5,4,2.7),2.65,True)
for o in payload:o.hide_render=False
cam.location=center+Vector((6,5,3.2));cam.rotation_euler=(center-cam.location).to_track_quat('-Z','Y').to_euler();cam.data.ortho_scale=5.05
# Keep meaningful, editable groups in Blender and save packed textures.
for n in sorted(set(o['group'] for o in payload+rack)):
 e=bpy.data.objects.new(n,None);bpy.context.collection.objects.link(e)
 for ob in payload+rack:
  if ob['group']==n:ob.parent=e
bpy.ops.wm.save_as_mainfile(filepath=str(P/'kh35u_mounted.blend'),compress=True)
report={'rack_source_elements':len(source['elements']),'rack_imported_meshes':len(rack),'loaded_meshes':len(payload+rack),'loaded_triangles':sum(sum(len(p.vertices)-2 for p in o.data.polygons) for o in payload+rack),'rack_geometry_scale':1,'rack_texture_sha256':hashlib.sha256((P/'gua_jia_.png').read_bytes()).hexdigest(),'rack_texture_byte_identical':(P/'gua_jia_.png').read_bytes()==(P/'source/gua_jia_.png').read_bytes(),'surface_intersections_excluding_contact_lugs':collisions,'intentional_contact_intersections':intentional,'sampled_noncontact_vertex_clearance':minimum,'four_facing_nose_anchor_check':True,'uv_bounds':all(0<=c<=1 for o in payload+rack for uv in o.data.uv_layers.active.data for c in uv.uv),'no_negative_scale':all(c>0 for o in payload+rack for c in o.scale),'runtime_registration':'NOT_IMPLEMENTED','minecraft_runtime':'NOT_RUN'}
(P/'mount_validation.json').write_text(json.dumps(report,indent=2));print('MOUNT_REPORT',json.dumps(report))
