"""Export the actual BB mesh hierarchy, pixel UVs and hold animations to GLB."""
import io, json, math, struct
import numpy as np
import build as shared
import rig_support as rig

def quat(angles):
    # Euler ZYX, same convention as the BB scene sampler.
    x,y,z=np.radians(angles)/2
    cx,sx=math.cos(x),math.sin(x); cy,sy=math.cos(y),math.sin(y); cz,sz=math.cos(z),math.sin(z)
    return [sx*cy*cz-cx*sy*sz, cx*sy*cz+sx*cy*sz, cx*cy*sz-sx*sy*cz, cx*cy*cz+sx*sy*sz]

def export_glb(d,path,atlas):
    binary=bytearray()
    gltf={'asset':{'version':'2.0','generator':'radaraddon helicopter IR countermeasure pod art export'},
          'scene':0,'scenes':[{'nodes':[]}],'nodes':[],'meshes':[],'bufferViews':[],'accessors':[],
          'materials':[{'name':d['name']+'_pixel','pbrMetallicRoughness':{'baseColorTexture':{'index':0},'metallicFactor':0,'roughnessFactor':1},'doubleSided':False,'alphaMode':'MASK','alphaCutoff':0.5}],
          'textures':[{'source':0,'sampler':0}],
          'samplers':[{'magFilter':9728,'minFilter':9728,'wrapS':33071,'wrapT':33071}]}
    def blob(raw,target=None):
        while len(binary)%4:binary.append(0)
        v={'buffer':0,'byteOffset':len(binary),'byteLength':len(raw)}
        if target:v['target']=target
        gltf['bufferViews'].append(v);binary.extend(raw);return len(gltf['bufferViews'])-1
    def acc(arr,kind,target=None):
        arr=np.asarray(arr,dtype=np.float32 if kind!='SCALAR_INDEX' else np.uint32)
        idx=kind=='SCALAR_INDEX';typ='SCALAR' if idx else kind
        a={'bufferView':blob(arr.tobytes(),target),'componentType':5125 if idx else 5126,'count':len(arr),'type':typ}
        if typ=='SCALAR':a.update(min=[float(arr.min())],max=[float(arr.max())])
        else:a.update(min=arr.min(0).tolist(),max=arr.max(0).tolist())
        gltf['accessors'].append(a);return len(gltf['accessors'])-1
    stream=io.BytesIO();atlas.save(stream,format='PNG')
    gltf['images']=[{'bufferView':blob(stream.getvalue()),'mimeType':'image/png','name':d['textures'][0]['name']}]
    lookup={e['uuid']:e for e in d['elements']}; nodes={}; poses={}
    def walk(groups,parent_index=None,parent_origin=None):
        parent_origin=np.zeros(3) if parent_origin is None else parent_origin
        for g in groups:
            if not isinstance(g,dict):continue
            origin=np.array(g.get('origin',[0,0,0]),float)/16
            node={'name':g['name'],'translation':(origin-parent_origin).tolist(),'rotation':quat(g.get('rotation',[0,0,0])),'children':[]}
            ni=len(gltf['nodes']);gltf['nodes'].append(node);nodes[g['uuid']]=ni;poses[g['uuid']]=(origin-parent_origin,np.array(g.get('rotation',[0,0,0])))
            if parent_index is None:gltf['scenes'][0]['nodes'].append(ni)
            else:gltf['nodes'][parent_index]['children'].append(ni)
            verts=[];normals=[];uv=[];indices=[]
            for ident in g.get('children',[]):
                if not isinstance(ident,str):continue
                e=lookup[ident]
                # No parent transforms here: the glTF node tree carries those.
                obj=shared.scene({'elements':[e],'outliner':[ident]})[0]
                pts=obj['_points']/16-origin
                for face,inds in obj.get('face_indices',shared.core.FACES).items():
                    p=pts[inds];tex=np.array(shared.uvcoords(obj,face))/atlas.width
                    n=np.cross(p[1]-p[0],p[2]-p[0]);ln=np.linalg.norm(n)
                    if ln<1e-10:raise ValueError('Degenerate face '+e['name']+':'+face)
                    n=n/ln;first=len(verts);verts.extend(p.tolist());normals.extend([n.tolist()]*len(p));uv.extend(tex.tolist())
                    for j in range(1,len(p)-1):indices.extend([first,first+j,first+j+1])
            if verts:
                node['mesh']=len(gltf['meshes'])
                gltf['meshes'].append({'name':g['name'],'primitives':[{'attributes':{'POSITION':acc(verts,'VEC3',34962),'NORMAL':acc(normals,'VEC3',34962),'TEXCOORD_0':acc(uv,'VEC2',34962)},'indices':acc(indices,'SCALAR_INDEX',34963),'material':0}]})
            walk(g.get('children',[]),ni,origin)
            if not node['children']:del node['children']
    walk(d['outliner'])
    if d.get('animations'):gltf['animations']=[]
    for clip in d.get('animations',[]):
        anim={'name':clip['name'],'samplers':[],'channels':[],'extras':{'loop':clip['loop'],'purpose':'visual demo; not game entity movement'}}
        for ident,stream in clip['animators'].items():
            for channel in sorted(set(k['channel'] for k in stream['keyframes'])):
                times=sorted(set(float(k['time']) for k in stream['keyframes'] if k['channel']==channel))
                samples=[rig.sample(clip,ident,channel,t) for t in times];pos,rot=poses[ident]
                if channel=='rotation':vals=[quat(rot+s) for s in samples];kind='VEC4';target='rotation'
                elif channel=='position':vals=[(pos+s/16).tolist() for s in samples];kind='VEC3';target='translation'
                elif channel=='scale':vals=[s.tolist() for s in samples];kind='VEC3';target='scale'
                else:raise ValueError(channel)
                sid=len(anim['samplers']);anim['samplers'].append({'input':acc(times,'SCALAR'),'output':acc(vals,kind),'interpolation':'LINEAR'})
                anim['channels'].append({'sampler':sid,'target':{'node':nodes[ident],'path':target}})
        gltf['animations'].append(anim)
    gltf['buffers']=[{'byteLength':len(binary)}]
    js=json.dumps(gltf,separators=(',',':')).encode();js+=b' '*((-len(js))%4);binary+=b'\0'*((-len(binary))%4)
    path.write_bytes(struct.pack('<III',0x46546c67,2,12+8+len(js)+8+len(binary))+struct.pack('<II',len(js),0x4e4f534a)+js+struct.pack('<II',len(binary),0x004e4942)+binary)
