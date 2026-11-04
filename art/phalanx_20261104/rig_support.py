"""Blockbench 4 generic-model articulation and static export transforms."""
import uuid
import math
import inspect
import numpy as np
import render_support as core

def uid(s):
    return str(uuid.uuid5(uuid.NAMESPACE_URL, 'radaraddon:phalanx-animation:' + s))

def groups(nodes):
    for n in nodes:
        if isinstance(n, dict):
            yield n
            yield from groups(n.get('children', []))

def rot(angles):
    # All source cubes rotate around only one axis. Generic model uses ZYX.
    x,y,z=np.radians(angles);cx,sx=np.cos(x),np.sin(x);cy,sy=np.cos(y),np.sin(y);cz,sz=np.cos(z),np.sin(z)
    return np.array([[cz,-sz,0],[sz,cz,0],[0,0,1]]) @ np.array([[cy,0,sy],[0,1,0],[-sy,0,cy]]) @ np.array([[1,0,0],[0,cx,-sx],[0,sx,cx]])

def shift_model(d, delta):
    for e in d['elements']:
        for k in ('from', 'to', 'origin'):
            e[k] = (np.array(e.get(k,[0,0,0])) + delta).tolist()
    for g in groups(d['outliner']):
        g['origin'] = (np.array(g.get('origin',[0,0,0])) + delta).tolist()

def clip(d, name, length, channels):
    anim = dict(uuid=uid(d['name']+':'+name),name=name,loop='hold',override=False,length=length,snapping=20,animators={})
    index = {g['name']:g for g in groups(d['outliner'])}
    for bone, streams in channels.items():
        frames=[]
        for channel, samples in streams.items():
            for time, val in samples:
                # BB <5 uses inverted animation X position and X/Y rotation.
                # Static bone/cube angles are unchanged. BB 5's compatibility loader
                # converts these fields back to the renderer convention below.
                val=list(val)
                if channel in ('position','rotation'):val[0]*=-1
                if channel=='rotation':val[1]*=-1
                frames.append(dict(uuid=uid(f'{d["name"]}:{name}:{bone}:{channel}:{time}'),channel=channel,time=time,
                                   interpolation='linear',data_points=[dict(zip('xyz',val))]))
        anim['animators'][index[bone]['uuid']] = dict(name=bone,type='bone',keyframes=frames)
    d['animations'].append(anim)
    return anim

def smooth_samples(a,b,t0,t1,count=12):
    a=np.array(a);b=np.array(b)
    return [(round(t0+(t1-t0)*i/count,6),(a+(b-a)*((i/count)**2*(3-2*i/count))).tolist()) for i in range(count+1)]

def sample(anim, ident, channel, t):
    keys=sorted([k for k in anim.get('animators',{}).get(ident,{}).get('keyframes',[]) if k['channel']==channel],key=lambda k:k['time'])
    if not keys:return np.array([1.,1.,1.] if channel=='scale' else [0.,0.,0.])
    def val(k):
        v=np.array([float(k['data_points'][0][a]) for a in 'xyz'])
        if channel in ('position','rotation'):v[0]*=-1
        if channel=='rotation':v[1]*=-1
        return v
    if t<=keys[0]['time']:return val(keys[0])
    for a,b in zip(keys,keys[1:]):
        if t<=b['time']:return val(a)+(val(b)-val(a))*(t-a['time'])/(b['time']-a['time'])
    return val(keys[-1])

def scene(d, anim, t):
    elems={e['uuid']:e for e in d['elements']};result=[]
    def walk(nodes, parent):
        for n in nodes:
            if isinstance(n,dict):
                p=np.array(n.get('origin',[0,0,0]),float)
                r=rot(np.array(n.get('rotation',[0,0,0]))+sample(anim,n['uuid'],'rotation',t))
                s=sample(anim,n['uuid'],'scale',t);r=r@np.diag(s)
                matrix=np.eye(4);matrix[:3,:3]=r
                matrix[:3,3]=p-r@p+sample(anim,n['uuid'],'position',t)
                walk(n['children'],parent@matrix)
            else:
                e=elems[n];x,y,z=e['from'];X,Y,Z=e['to']
                pts=np.array([[x,y,z],[X,y,z],[X,Y,z],[x,Y,z],[x,y,Z],[X,y,Z],[X,Y,Z],[x,Y,Z]],float)
                p=np.array(e.get('origin',[0,0,0]));pts=(pts-p)@rot(e.get('rotation',[0,0,0])).T+p
                pts=pts@parent[:3,:3].T+parent[:3,3]
                result.append(dict(name=e['name'],uuid=n,_points=pts,faces={k:v['uv'] for k,v in e['faces'].items()},group='visual'))
    walk(d['outliner'],np.eye(4))
    return result

def fixed_renderer():
    # Reuse the established textured z-buffer, changing only camera auto-fit and orientation.
    src=inspect.getsource(core.render).replace('def render(', 'def render_fixed(')
    src=src.replace('if abs(direction[1])<.95:right,up=up,-right','if False:right,up=up,-right')
    src=src.replace('pts=np.concatenate([world_points(b)@basis.T for b in active])', 'pts=CAMERA_POINTS@basis.T')
    env=dict(core.__dict__);env['world_points']=lambda b:b['_points'];env['SIZE']=1024
    exec(src,env)
    return env
