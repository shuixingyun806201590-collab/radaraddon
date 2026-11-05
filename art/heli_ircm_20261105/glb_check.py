"""Independent glTF decode and animated vertex comparison."""
import json, math, struct
import numpy as np
from make_model import OUT
def require(ok,message):
    if not ok:raise AssertionError(message)

def quat_matrix(q):
    x,y,z,w=q
    return np.array([[1-2*(y*y+z*z),2*(x*y-z*w),2*(x*z+y*w)],
                     [2*(x*y+z*w),1-2*(x*x+z*z),2*(y*z-x*w)],
                     [2*(x*z-y*w),2*(y*z+x*w),1-2*(x*x+y*y)]])

def glb_cloud(name,t=None):
    raw=(OUT/(name+'.glb')).read_bytes();magic,ver,total=struct.unpack_from('<III',raw)
    require(magic==0x46546c67 and ver==2 and total==len(raw),'GLB header')
    n,kind=struct.unpack_from('<II',raw,12);g=json.loads(raw[20:20+n]);binary=raw[28+n:]
    def arr(i):
        a=g['accessors'][i];v=g['bufferViews'][a['bufferView']];typ={5126:'<f4',5125:'<u4'}[a['componentType']]
        width={'SCALAR':1,'VEC2':2,'VEC3':3,'VEC4':4}[a['type']]
        return np.frombuffer(binary,dtype=typ,count=a['count']*width,offset=v.get('byteOffset',0)+a.get('byteOffset',0)).reshape(-1,width)
    overrides={}
    if t is not None:
        a=g['animations'][0]
        for ch in a['channels']:
            s=a['samplers'][ch['sampler']];times=arr(s['input'])[:,0];vals=arr(s['output']);i=np.searchsorted(times,t,side='right')-1
            i=max(0,min(i,len(times)-1));v=vals[i].astype(float)
            if i<len(times)-1:
                frac=max(0,min(1,(t-times[i])/(times[i+1]-times[i])));other=vals[i+1]
                if ch['target']['path']=='rotation':
                    dot=np.dot(v,other)
                    if dot<0:other=-other;dot=-dot
                    if dot<.9995:
                        angle=math.acos(np.clip(dot,-1,1));v=(v*math.sin((1-frac)*angle)+other*math.sin(frac*angle))/math.sin(angle)
                    else:v=v*(1-frac)+other*frac
                    v/=np.linalg.norm(v)
                else:v=v*(1-frac)+other*frac
            overrides[(ch['target']['node'],ch['target']['path'])]=v
    points=[]
    def walk(i,parent):
        n=g['nodes'][i];r=quat_matrix(overrides.get((i,'rotation'),n.get('rotation',[0,0,0,1])))
        trans=overrides.get((i,'translation'),n.get('translation',[0,0,0]));scale=overrides.get((i,'scale'),n.get('scale',[1,1,1]))
        m=np.eye(4);m[:3,:3]=r@np.diag(scale);m[:3,3]=trans;world=parent@m
        if 'mesh' in n:
            for p in g['meshes'][n['mesh']]['primitives']:
                v=arr(p['attributes']['POSITION']);points.append(v@world[:3,:3].T+world[:3,3])
        for c in n.get('children',[]):walk(c,world)
    for i in g['scenes'][g['scene']]['nodes']:walk(i,np.eye(4))
    return np.concatenate(points)

def compare_clouds(a,b):
    # Export duplicates face corners for flat normals. Match each actual point,
    # independent of ordering / triangulation; compare in both directions.
    a=np.unique(np.round(a,7),axis=0);b=np.unique(np.round(b,7),axis=0)
    err=max(max(np.linalg.norm(b-p,axis=1).min() for p in a),max(np.linalg.norm(a-p,axis=1).min() for p in b))
    require(err<2e-5,'BB / GLB geometry or animated transform mismatch '+str(err));return float(err)
