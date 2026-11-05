"""Read-only independent Java -> source JSON -> BB/GLB fidelity audit.

Does not import or execute either model authoring/export script.
Minecraft Cube polygon construction is specified explicitly below, including
Polygon.remap's per-corner UV order. Reports only into this audit directory.
"""
from pathlib import Path
import base64, hashlib, io, json, math, re, struct
import numpy as np
from PIL import Image

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / 'output'
SRC = ROOT / 'source'
REPORT = Path(__file__).with_suffix('.json')
issues = []

def check(ok, context):
    if not ok:
        issues.append(context)
    return bool(ok)

def close(a,b,tol=1e-7):
    return np.shape(a)==np.shape(b) and bool(np.allclose(a,b,atol=tol,rtol=0))

def blob_sha(data):
    return hashlib.sha1(f'blob {len(data)}\0'.encode()+data).hexdigest()

source = json.loads((SRC/'ciws_source_geometry.json').read_text())
java_bytes = (SRC/source['source_path']).read_bytes()
java = java_bytes.decode()
check(blob_sha(java_bytes)==source['source_git_blob_sha'], 'Source Java Git blob mismatch')

def nums(text):
    return [float(x.rstrip('fF')) for x in text.split(',')]

jparts = {}
for m in re.finditer(r'(\w+)\.addOrReplaceChild\("(\w+)"(.*?);',java,re.S):
    parent,name,body=m.groups()
    pose=re.search(r'PartPose\.(offsetAndRotation|offset)\(([^)]*)\)',body)
    if not pose:
        continue
    vals=nums(pose[2]); rotation=vals[3:] if len(vals)>3 else [0,0,0]
    cubes=[]
    for i,c in enumerate(re.finditer(r'\.texOffs\((\d+),\s*(\d+)\)\.addBox\((.*?),\s*new CubeDeformation\(([^)]*)\)\)',body,re.S)):
        values=nums(c[3])
        cubes.append(dict(name=f'{name}_{i}',origin=values[:3],size=values[3:],uv_offset=[int(c[1]),int(c[2])],deform=nums(c[4])[0],mirror=False))
    jparts[name]=dict(name=name,parent=parent if parent!='partdefinition' else None,pivot=vals[:3],rotation_radians=rotation,cubes=cubes)

sparts={p['name']:p for p in source['parts']}
check(set(sparts)==set(jparts),'Java/JSON part names differ')
for name,jp in jparts.items():
    for key in ('parent','pivot','rotation_radians','cubes'):
        check(jp[key]==sparts[name][key],f'Java/JSON mismatch {name}.{key}')
check(re.search(r'LayerDefinition\.create\(meshdefinition,\s*256,\s*256\)',java) is not None, 'Java atlas dimensions changed')
check(source['texture_size']==[256,256], 'Source JSON atlas dimensions differ')

def matrix(name):
    p=jparts[name];x,y,z=p['rotation_radians']
    rx=np.array([[1,0,0],[0,math.cos(x),-math.sin(x)],[0,math.sin(x),math.cos(x)]])
    ry=np.array([[math.cos(y),0,math.sin(y)],[0,1,0],[-math.sin(y),0,math.cos(y)]])
    rz=np.array([[math.cos(z),-math.sin(z),0],[math.sin(z),math.cos(z),0],[0,0,1]])
    m=np.eye(4);m[:3,:3]=rz@ry@rx;m[:3,3]=p['pivot']
    return matrix(p['parent'])@m if p['parent'] else m

# Matches ModelPart.Cube's vertex definitions, Polygon order and UV remapping.
# Each entry is (direction, four corner numbers, (u1,v1,u2,v2)).
def cube_geometry(c,part):
    x,y,z=np.array(c['origin'])-c['deform'];X,Y,Z=np.array(c['origin'])+c['size']+c['deform']
    local=np.array([[x,y,z],[X,y,z],[X,Y,z],[x,Y,z],[x,y,Z],[X,y,Z],[X,Y,Z],[x,Y,Z]])
    m=matrix(part)
    java_world=(m@np.c_[local,np.ones(8)].T).T[:,:3]
    positions=java_world@np.diag([-1,-1,1])+[0,24,0]
    u,v=c['uv_offset'];w,h,d=c['size']
    planes=[('DOWN',[5,4,0,1],(u+d,v,u+d+w,v+d)),
            ('UP',[2,3,7,6],(u+d+w,v+d,u+d+2*w,v)),
            ('WEST',[0,4,7,3],(u,v+d,u+d,v+d+h)),
            ('NORTH',[1,0,3,2],(u+d,v+d,u+d+w,v+d+h)),
            ('EAST',[5,1,2,6],(u+d+w,v+d,u+2*d+w,v+d+h)),
            ('SOUTH',[4,5,6,7],(u+2*d+w,v+d,u+2*d+2*w,v+d+h))]
    faces=[]
    for direction,ids,(u1,v1,u2,v2) in planes:
        faces.append(dict(direction=direction,ids=ids,uv=np.array([[u2,v1],[u1,v1],[u1,v2],[u2,v2]],float)))
    return positions,faces

expected={c['name']:dict(cube=c,part=p['name'],geometry=cube_geometry(c,p['name'])) for p in jparts.values() for c in p['cubes']}
removed={'pitch_0','pitch_5',*[f'gun_{i}' for i in range(6)]}
retained=set(expected)-removed
check(len(expected)==21 and len(retained)==13,'Expected Java original/retained count differs')
bb={name:json.loads((OUT/(name+'.bbmodel')).read_text()) for name in ['searam','source_ciws']}

texture_results=[]
for key,filename in [('texture','bread_ciws.png'),('emissive_texture','bread_ciws_glow.png')]:
    a=(SRC/source[key]['path']).read_bytes();b=(OUT/filename).read_bytes()
    dims=Image.open(io.BytesIO(b)).size
    same=check(a==b,f'{filename}: original bytes changed')
    check(blob_sha(a)==source[key]['git_blob_sha'],f'{filename}: source blob mismatch')
    check(dims==(256,256),f'{filename}: dimensions changed')
    texture_results.append(dict(file=filename,byte_identical=same,bytes=len(b),dimensions=dims,git_blob_sha=blob_sha(b),sha256=hashlib.sha256(b).hexdigest()))

bb_results=[]
for name,doc in bb.items():
    elems={e['original_source_cube']:e for e in doc['elements'] if e.get('original_source_cube')}
    wanted=retained if name=='searam' else set(expected)
    check(set(elems)==wanted,f'{name}: retained cube identity set mismatch')
    image=base64.b64decode(doc['textures'][0]['source'].split(',')[1])
    check(image==(OUT/'bread_ciws.png').read_bytes(),f'{name}: embedded original PNG bytes differ')
    check([doc['textures'][0]['width'],doc['textures'][0]['height']]==[256,256],f'{name}: embedded original PNG dimensions differ')
    for cname,e in elems.items():
        vertices,faces=expected[cname]['geometry']
        actual=np.array([e['vertices'][f'v{i}'] for i in range(8)])
        errs=np.max(abs(vertices-actual))
        check(close(actual,vertices),f'{name}/{cname}: position/rotation/size mismatch')
        check(e['rotation']==[0,0,0] and e['origin']==[0,0,0],f'{name}/{cname}: unexpected baked mesh transform')
        check(len(e['faces'])==6,f'{name}/{cname}: face count mismatch')
        min_dot=math.inf
        for f,expected_face in zip(e['faces'].values(),faces):
            ids=[int(k[1:]) for k in f['vertices']]
            check(ids==expected_face['ids'],f'{name}/{cname}/{expected_face["direction"]}: Java Cube topology mismatch')
            check(close([f['uv'][k] for k in f['vertices']],expected_face['uv']),f'{name}/{cname}/{expected_face["direction"]}: Java Cube UV mismatch')
            check(f['texture']==0,f'{name}/{cname}: original face uses new atlas')
            ps=actual[ids];dot=float(np.cross(ps[1]-ps[0],ps[2]-ps[0])@(ps.mean(0)-actual.mean(0)));min_dot=min(min_dot,dot)
            check(dot>0,f'{name}/{cname}: inward face winding')
        bb_results.append(dict(asset=name,cube=cname,vertex_max_abs_error=float(errs),faces=6,min_outward_dot=min_dot,source_local_dimensions=expected[cname]['cube']['size']))

def read_glb(path):
    data=path.read_bytes();magic,version,length=struct.unpack_from('<4sII',data)
    check(magic==b'glTF' and version==2 and length==len(data),f'{path.name}: invalid GLB header')
    off=12;doc=None;binary=None
    while off<len(data):
        size,kind=struct.unpack_from('<II',data,off);chunk=data[off+8:off+8+size];off+=8+size
        if kind==0x4e4f534a:doc=json.loads(chunk)
        if kind==0x004e4942:binary=chunk
    def accessor(index):
        a=doc['accessors'][index];v=doc['bufferViews'][a['bufferView']]
        count={'SCALAR':1,'VEC2':2,'VEC3':3,'VEC4':4}[a['type']]
        dt=np.dtype({5120:'i1',5121:'u1',5122:'<i2',5123:'<u2',5125:'<u4',5126:'<f4'}[a['componentType']])
        return np.ndarray((a['count'],count),dtype=dt,buffer=binary,offset=v.get('byteOffset',0)+a.get('byteOffset',0),strides=(v.get('byteStride',dt.itemsize*count),dt.itemsize)).copy()
    def node_m(n):
        if 'matrix' in n:return np.array(n['matrix']).reshape(4,4).T
        x,y,z,w=n.get('rotation',[0,0,0,1]);R=np.array([[1-2*y*y-2*z*z,2*x*y-2*z*w,2*x*z+2*y*w],[2*x*y+2*z*w,1-2*x*x-2*z*z,2*y*z-2*x*w],[2*x*z-2*y*w,2*y*z+2*x*w,1-2*x*x-2*y*y]])
        m=np.eye(4);m[:3,:3]=R@np.diag(n.get('scale',[1,1,1]));m[:3,3]=n.get('translation',[0,0,0]);return m
    mesh_nodes={}
    def walk(i,parent):
        n=doc['nodes'][i];m=parent@node_m(n)
        if 'mesh' in n:mesh_nodes[n['name']]=(doc['meshes'][n['mesh']],m)
        for c in n.get('children',[]):walk(c,m)
    for i in doc['scenes'][doc.get('scene',0)]['nodes']:walk(i,np.eye(4))
    return doc,binary,accessor,mesh_nodes

glb_results=[];glb_image_results=[]
for name in ['searam','source_ciws','searam_aim_demo']:
    doc,binary,accessor,nodes=read_glb(OUT/(name+'.glb'))
    wanted=set(expected) if name=='source_ciws' else retained
    original={re.sub(r'\.\d+$','',n).removeprefix('original_'):(m,t) for n,(m,t) in nodes.items() if n.startswith('original_')}
    check(set(original)==wanted,f'{name}: GLB retained identity set mismatch')
    for cname,(mesh,transform) in original.items():
        expected_verts,expected_faces=expected[cname]['geometry']
        expected_verts=expected_verts/16
        by_face=[[] for _ in expected_faces];max_poserr=0;max_uverr=0;max_normalerr=0;tri_count=0
        for prim in mesh['primitives']:
            check(prim.get('mode',4)==4,f'{name}/{cname}: non-triangle primitive')
            positions=accessor(prim['attributes']['POSITION'])
            positions=(transform@np.c_[positions,np.ones(len(positions))].T).T[:,:3]
            normals=accessor(prim['attributes']['NORMAL'])@np.linalg.inv(transform[:3,:3])
            normals=normals/np.linalg.norm(normals,axis=1)[:,None]
            uvs=accessor(prim['attributes']['TEXCOORD_0'])
            triangles=accessor(prim['indices']).reshape(-1,3)
            mat=doc['materials'][prim['material']]
            check(mat['name']=='Bread_CIWS_original',f'{name}/{cname}: original material differs')
            for ti in triangles:
                tri_count+=1;points=positions[ti];tuv=uvs[ti];matches=[]
                for fi,ef in enumerate(expected_faces):
                    ep=expected_verts[ef['ids']];eu=ef['uv']/256
                    ids=[]
                    for point,uv in zip(points,tuv):
                        corner=[k for k in range(4) if close(point,ep[k],1e-6) and close(uv,eu[k],1e-7)]
                        if not corner:break
                        ids.append(corner[0])
                    if len(ids)==3 and len(set(ids))==3:matches.append((fi,ids))
                if not check(len(matches)==1,f'{name}/{cname}: GLB triangle has no unique Java position+UV face match: {points.tolist()}'):
                    continue
                fi,ids=matches[0];ef=expected_faces[fi];ep=expected_verts[ef['ids']];eu=ef['uv']/256
                normal=np.cross(ep[1]-ep[0],ep[2]-ep[0]);normal/=np.linalg.norm(normal)
                dot=float(np.cross(points[1]-points[0],points[2]-points[0])@normal)
                check(dot>0,f'{name}/{cname}/{ef["direction"]}: GLB triangle winding reversed')
                by_face[fi].append(dot/2)
                max_poserr=max(max_poserr,float(np.max(abs(points-ep[ids]))))
                max_uverr=max(max_uverr,float(np.max(abs(tuv-eu[ids]))))
                max_normalerr=max(max_normalerr,float(np.max(abs(normals[ti]-normal))))
        for fi,areas in enumerate(by_face):
            ep=expected_verts[expected_faces[fi]['ids']]
            area=np.linalg.norm(np.cross(ep[1]-ep[0],ep[3]-ep[0]))
            check(len(areas)==2 and abs(sum(areas)-area)<1e-5,f'{name}/{cname}: GLB face triangle area/count mismatch')
        check(max_normalerr<1e-5,f'{name}/{cname}: GLB normals differ from outward Java planes')
        glb_results.append(dict(asset=name,cube=cname,triangles=tri_count,max_position_error_blocks=max_poserr,max_uv_error_normalized=max_uverr,max_normal_error=max_normalerr))
    for im in doc.get('images',[]):
        if im['name'] not in ['bread_ciws','bread_ciws_glow']:continue
        bv=doc['bufferViews'][im['bufferView']];data=binary[bv.get('byteOffset',0):bv.get('byteOffset',0)+bv['byteLength']]
        original_bytes=(OUT/(im['name']+'.png')).read_bytes()
        px_equal=close(np.array(Image.open(io.BytesIO(data))),np.array(Image.open(io.BytesIO(original_bytes))),0)
        check(px_equal,f'{name}: GLB image {im["name"]} pixel data changed')
        glb_image_results.append(dict(asset=name,image=im['name'],byte_identical=data==original_bytes,pixel_identical=px_equal,dimensions=Image.open(io.BytesIO(data)).size))

contract=json.loads((OUT/'integration_contract.json').read_text())
check(set(contract['reuse']['retained_original_cubes'])==retained,'Contract retained IDs mismatch')
check(set(contract['reuse']['removed_original_cubes'])==removed,'Contract removed IDs mismatch')
check(contract['baseline']==source['source_commit'],'Contract baseline mismatch')
report=dict(passed=not issues,issues=issues,source_commit=source['source_commit'],source_java_git_blob_sha=blob_sha(java_bytes),java_parts=len(jparts),java_cubes=len(expected),retained_cubes=sorted(retained),removed_cubes=sorted(removed),textures=texture_results,bbmodel_cubes=bb_results,glb_cubes=glb_results,glb_embedded_textures=glb_image_results,limitations=['Mesh objects bake original local transforms into their vertices; this audit verifies neutral world-space position, orientation, dimensions and UVs. The new radar/yaw grouping intentionally changes source pitch animation behavior.','No .blend existed at audit start; GLB is the actual exported Blender mesh evidence.','Java numeric literals parsed as Python doubles; GLB errors tolerate float32 export quantization.','Minecraft ModelPart.Cube topology is independently specified from its standard constructor; no network fetch or original build script execution.'])
REPORT.write_text(json.dumps(report,indent=2))
print(json.dumps(dict(report=str(REPORT),passed=report['passed'],issues=issues,bb_cubes=len(bb_results),glb_cubes=len(glb_results),triangles=sum(x['triangles'] for x in glb_results),textures=texture_results,glb_embedded_textures=glb_image_results),indent=2))
raise SystemExit(bool(issues))
