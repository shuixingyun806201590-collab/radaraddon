"""Export planar tapered surfaces via Forge OBJ, also as editable BB mesh faces."""
from pathlib import Path
import json,uuid,copy,math
import numpy as np

def export_smooth(root):
    root=Path(root);models=root/'assets/radaraddon/models/block'
    preview=json.loads((root/'preview/models.json').read_text(encoding='utf8'))
    spec=preview['crane_bogie']
    removed={'tapered_main_frame','trapezoid_mount','smooth_deck_placeholder','smooth_mount_placeholder'}
    spec['elements']=[e for e in spec['elements'] if e['name'] not in removed]
    face_indices={'down':[0,1,2,3],'up':[4,7,6,5],'north':[0,4,5,1],
                  'east':[1,5,6,2],'south':[2,6,7,3],'west':[3,7,4,0]}
    def vertices(a,b,top=None):
        x,y,z=a;X,Y,Z=b;tx,tz,tX,tZ=top or (x,z,X,Z)
        return [[x,y,z],[X,y,z],[X,y,Z],[x,y,Z],
                [tx,Y,tz],[tX,Y,tz],[tX,Y,tZ],[tx,Y,tZ]]
    def faces_for(verts,faces,name):
        result=[]
        for side,idx in face_indices.items():
            f=faces[side];u,v,U,V=f['uv']
            result.append({'name':name+'_'+side,'vertices':[verts[i] for i in idx],
                'uv':[[u,V],[u,v],[U,v],[U,V]],'texture':f['texture']})
        return result
    slope_faces={side:{'uv':[1,1,15,15],'texture':'#body'} for side in face_indices}
    slope_meshes=[]
    for name,a,b,top in [
        ('smooth_tapered_deck',[0,0,-16],[16,4,32],[1.5,-14.5,14.5,30.5]),
        ('smooth_tapered_mount',[2,5,0],[14,14,16],[4,2,12,14]),
    ]:
        vv=vertices(a,b,top)
        slope_meshes.append({'name':name,'vertices':vv,'faces':copy.deepcopy(slope_faces)})
    spec['mesh_surfaces']=[f for m in slope_meshes for f in faces_for(m['vertices'],m['faces'],m['name'])]
    spec['delivery_format']='forge:obj'
    # All exported faces use exactly the same vertices and UV as the preview.
    surfaces=[]
    for el in spec['elements']:
        assert not el.get('rotation'),'Add baked rotations before introducing rotated cubes.'
        surfaces.extend(faces_for(vertices(el['from'],el['to']),el['faces'],el['name']))
    surfaces+=spec['mesh_surfaces']
    lines=['# Original radaraddon gantry bogie. Units: blocks; anchor block origin [0,0,0].',
           'mtllib crane_bogie.mtl']
    for n,f in enumerate(surfaces):
        p=np.array(f['vertices'])/16;nrm=np.cross(p[1]-p[0],p[2]-p[0]);nrm/=np.linalg.norm(nrm)
        assert abs(np.dot(nrm,p[3]-p[0]))<1e-7,'Nonplanar face'
        lines+=['g '+f['name'],'usemtl '+f['texture'][1:]]
        lines+=['v '+' '.join(f'{v:.8f}' for v in point) for point in p]
        # OBJ V starts at bottom; Forge flip_v restores the Minecraft top-origin UV.
        lines+=['vt %.8f %.8f'%(uv[0]/16,1-uv[1]/16) for uv in f['uv']]
        lines+=['vn '+' '.join(f'{v:.8f}' for v in nrm)]
        lines+=['f '+' '.join(f'{n*4+i+1}/{n*4+i+1}/{n+1}' for i in range(4))]
    (models/'crane_bogie.obj').write_text('\n'.join(lines)+'\n',encoding='utf8')
    mtl=[]
    for key,ref in spec['textures'].items():
        mtl+=['newmtl '+key,'Kd 1 1 1','Ka 0 0 0','d 1','map_Kd '+ref,'']
    (models/'crane_bogie.mtl').write_text('\n'.join(mtl),encoding='utf8')
    loader={'loader':'forge:obj','model':'radaraddon:models/block/crane_bogie.obj',
        'automatic_culling':False,'shade_quads':True,'flip_v':True,'emissive_ambient':False,
        'textures':{**spec['textures'],'particle':spec['textures']['body']},'display':spec['display']}
    (models/'crane_bogie.json').write_text(json.dumps(loader,indent=2),encoding='utf8')
    (root/'preview/models.json').write_text(json.dumps(preview,ensure_ascii=False),encoding='utf8')
    bbpath=root/'blockbench/crane_bogie.bbmodel';bb=json.loads(bbpath.read_text(encoding='utf8'))
    bb['meta']['model_format']='free'
    bb['elements']=[e for e in bb['elements'] if e['name'] not in removed]
    body_index=list(spec['textures']).index('body')
    for mesh in slope_meshes:
        mid=str(uuid.uuid5(uuid.NAMESPACE_URL,'radaraddon/crane/'+mesh['name']))
        element={'type':'mesh','name':mesh['name'],'uuid':mid,'origin':[0,0,0],
                 'rotation':[0,0,0],'vertices':{str(i):v for i,v in enumerate(mesh['vertices'])},'faces':{}}
        for side,ids in face_indices.items():
            u,v,U,V=mesh['faces'][side]['uv'];uv=[[u,V],[u,v],[U,v],[U,V]]
            element['faces'][side]={'vertices':[str(i) for i in ids],
                'uv':{str(i):uv[k] for k,i in enumerate(ids)},'texture':body_index}
        bb['elements'].append(element)
    bb['outliner']=[e['uuid'] for e in bb['elements']]
    bbpath.write_text(json.dumps(bb,separators=(',',':')),encoding='utf8')
    contract=json.loads((root/'mount_contract.json').read_text(encoding='utf8'))
    contract['crane_bogie']['asset_format']='Forge OBJ + MTL; BB Free mesh'
    contract['crane_bogie']['integration_note']='Use JSON + OBJ + MTL together; do not export the BB project as Java cubes.'
    (root/'mount_contract.json').write_text(json.dumps(contract,ensure_ascii=False,indent=2),encoding='utf8')
    report={'sloped_parts':2,'planar_quad_faces':12,'step_elements':0,'obj_quad_faces':len(surfaces),
            'editable_format':'free','game_model_loader':'forge:obj','game_verified':False}
    (root/'preview/smooth-surface-check.json').write_text(json.dumps(report,indent=2),encoding='utf8')
    validation=json.loads((root/'validation.json').read_text(encoding='utf8'))
    validation['models']['crane_bogie']=len(spec['elements'])+len(slope_meshes)
    validation['formats']={'crane_bogie':'forge:obj / BB Free','crane_track_1':'Java Block','crane_motor':'Java Block'}
    validation['smooth_surfaces']=report
    (root/'validation.json').write_text(json.dumps(validation,indent=2),encoding='utf8')
    print(json.dumps(report))
