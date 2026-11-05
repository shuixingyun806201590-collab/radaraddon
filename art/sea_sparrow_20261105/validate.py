"""Asset-level acceptance, actual sampled hierarchy, GLB agreement and negative cases."""
from pathlib import Path
import base64, copy, hashlib, json, math, struct, subprocess, sys
import numpy as np
import make_model as art

OUT=art.OUT
def read(name):return json.loads((OUT/(name+'.bbmodel')).read_text())
def require(ok,message):
    if not ok:raise AssertionError(message)
def groups(d):return {g['name']:g for g in art.rig.groups(d['outliner'])}
def cloud(d,clip=None,t=0):return np.concatenate([o['_points'] for o in art.shared.scene(d,clip,t)])/16

def basic(d):
    ids={e['uuid'] for e in d['elements']};gs=groups(d)
    leaves=[c for g in gs.values() for c in g['children'] if isinstance(c,str)]
    require(len(ids)==len(d['elements'])==len(set(leaves))==len(leaves),'unique element ownership')
    require(set(leaves)==ids,'all mesh leaves linked')
    require(base64.b64decode(d['textures'][0]['source'].split(',')[1])==(OUT/'sea_sparrow.png').read_bytes(),'embedded atlas differs')
    for e in d['elements']:
        for f in e['faces'].values():
            uv=np.array(list(f['uv'].values()) if e['type']=='mesh' else f['uv'])
            require(np.isfinite(uv).all() and uv.min()>=-1e-5 and uv.max()<=art.SIZE,'UV finite/in atlas')
    pts=cloud(d);require(np.isfinite(pts).all(),'finite world coordinates')
    for o in art.shared.scene(d):
        for ids in o.get('face_indices',art.shared.core.FACES).values():
            p=o['_points'][ids]
            require(np.linalg.norm(np.cross(p[1]-p[0],p[2]-p[0]))>1e-7,'nondegenerate face: '+o['name'])
    return {'elements':len(d['elements']),'groups':len(gs),'bounds_blocks':[pts.min(0).tolist(),pts.max(0).tolist()]}

def missile_shape(d):
    pts=cloud(d);dims=np.ptp(pts,axis=0)
    require(abs(dims[1]-3.64)<1e-6,'RIM-7 length / nose +Y')
    require(abs(dims[0]-1.02)<1e-6 and abs(dims[2]-1.02)<1e-6,'unfolded cruciform span')
    es={e['name']:e for e in d['elements']}
    require(sum(n.startswith('rim7_fin_') for n in es)==4,'four tail fins')
    require(sum(n.startswith('rim7_wing_tip_') for n in es)==4,'four main wings; no ESSM strakes')
    shell=np.array(list(es['rim7_shell']['vertices'].values()))/16
    require(abs(np.ptp(shell[:,0])-.203)<1e-6,'body diameter')
    return dims.tolist()

def launcher(d,full=True):
    gs=groups(d)
    require('launch_box' in gs,'bare box root missing')
    forbidden=('stand_','deck_','mounting_','bearing_','cradle_')
    require(not any(e['name'].startswith(forbidden) for e in d['elements']),'mount hardware remains')
    require('launcher_base' not in gs and 'tube_elevation' not in gs,'mount hierarchy remains')
    for i in range(1,5):
        require(f'cell_{i}' in gs,'missing cell')
        require(f'round_{i}' in gs,'missing loaded round')
        require(f'lid_{i}' in gs,'missing independent cover')
    clip=d['animations'][0]
    require(clip['loop']=='hold','one-shot must hold')
    for i in range(1,5):
        s=-1 if i%2 else 1
        lid=gs[f'lid_{i}'];end=art.rig.sample(clip,lid['uuid'],'rotation',1)
        require(np.allclose(end,[0,0,-s*110]),'lid must rotate outward about local Z')
        x=(-1 if i%2 else 1)*art.CELL/2;z=(-1 if i<=2 else 1)*art.CELL/2
        require(np.allclose(np.array(lid['origin'])/16,[x+s*.39,art.TOP+.045,z]),'cover pivot edge')
        for t in [0,.9,2,6]:
            require(np.allclose(art.rig.sample(clip,gs[f'round_{i}']['uuid'],'scale',t),[1,1,1]),'payload must never shrink')
        start=1.25+(i-1)*.9
        require(np.allclose(art.rig.sample(clip,gs[f'round_{i}']['uuid'],'position',.95),[0,0,0]),'release before cover clear')
    if not full:return
    # Sample 241 poses. Transform back into the tube's local frame so pitch does
    # not hide a cross-section violation. Convex wing/wall geometry is linear.
    min_margin=10.;base=None;R=art.rig.rot([art.DEFAULT_PITCH,0,0]);pivot=np.array(art.PIVOT)
    for t in np.linspace(0,6,241):
        scene=art.shared.scene(d,clip,float(t))
        covers=[]
        for i in range(1,5):
            p=next(o['_points'] for o in scene if o['name']==f'cell_{i}_lid')/16
            local=(p-pivot)@R+pivot
            require(local[:,1].min()>art.TOP+.015,'cover intersects mouth collar')
            covers.append((local.min(0),local.max(0)))
        for i in range(4):
            for j in range(i):
                lo=np.maximum(covers[i][0],covers[j][0]);hi=np.minimum(covers[i][1],covers[j][1])
                require(not np.all(hi-lo>1e-6),'covers overlap')
        static={o['name']:o['_points'] for o in scene if o['name']=='box_rear_panel' or '_wall_' in o['name']}
        require(len(static)==17,'fixed box shell missing')
        if base is None:base=static
        else:require(all(np.allclose(base[n],p) for n,p in static.items()),'box moved with payload')
        for i in range(1,5):
            x=(-1 if i%2 else 1)*art.CELL/2;z=(-1 if i<=2 else 1)*art.CELL/2
            payload=np.concatenate([o['_points'] for o in scene if o['name'].startswith(f'round_{i}_')])/16
            local=(payload-pivot)@R+pivot
            in_tube=local[(local[:,1]<=art.TOP+.016)&(local[:,1]>=art.BOTTOM)]
            if len(in_tube):
                extent=np.max(np.abs(in_tube[:,[0,2]]-[x,z]))
                margin=art.BORE/2-extent;min_margin=min(min_margin,margin)
                require(margin>=-1e-6,'payload intersects tube bore at '+str(t))
            # The demonstration unfolds only after the whole round clears.
            angle=art.rig.sample(clip,gs[f'round_{i}_wing_fold_1']['uuid'],'rotation',float(t))[1]
            if abs(angle)>1e-6:require(local[:,1].min()>art.TOP+.015,'wing opened inside canister')
    # At the parked pose, no global scale change is hidden in the static hierarchy.
    for g in gs.values():require(np.allclose(g.get('scale',[1,1,1]),[1,1,1]),'static payload scale')
    return {'sampled_poses':241,'minimum_vertex_bore_margin_blocks':round(min_margin,6),
            'coverage':'bare box with no mount; convex payload vertex envelope in square channel; lids above rim and pairwise AABB separation; fixed shell; timing; no general mesh-mesh collision solver'}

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

def main():
    art.setup();report={'models':{},'blockbench_gui_tested':False,'minecraft_tested':False}
    for name in ('rim7','quad_loaded','quad_open','quad_empty','quad_vertical','display'):
        d=read(name);report['models'][name]=basic(d)
        report['models'][name]['glb_max_error_blocks']=compare_clouds(cloud(d),glb_cloud(name))
    report['missile_dimensions']=missile_shape(read('rim7'))
    d=read('quad_loaded');report['animation']=launcher(d)
    report['animated_glb_errors']={str(t):compare_clouds(cloud(d,d['animations'][0],t),glb_cloud('quad_loaded',t)) for t in [.52,1.72,2.48,4.80,6]}
    mutations={}
    for case in ['remove_cell','shrink_payload','wrong_lid_axis','early_release']:
        bad=copy.deepcopy(d);gs=groups(bad);clip=bad['animations'][0]
        if case=='remove_cell':gs['cell_4']['name']='not_a_cell'
        elif case=='shrink_payload':
            clip['animators'][gs['round_1']['uuid']]['keyframes'].append({'channel':'scale','time':0,'data_points':[{'x':.5,'y':.5,'z':.5}]})
        elif case=='wrong_lid_axis':
            for k in clip['animators'][gs['lid_1']['uuid']]['keyframes']:k['data_points'][0]={'x':0,'y':110,'z':0}
        else:
            for k in clip['animators'][gs['round_1']['uuid']]['keyframes']:
                if k['channel']=='position':k['time']=max(0,k['time']-1.5)
        try:launcher(bad,full=False)
        except AssertionError as e:mutations[case]={'rejected':True,'reason':str(e)}
        else:raise AssertionError('Mutation survived: '+case)
    report['mutations']=mutations
    path='docs/ai/assets/sea_sparrow_quad_20261105/quad_loaded.bbmodel'
    baseline=subprocess.run(['git','cat-file','-e','c627a413:'+path],cwd=art.ROOT,capture_output=True)
    require(baseline.returncode!=0,'unexpected baseline resource')
    report['baseline_resource_check']='expected FAIL: new quad asset absent at c627a413'
    result=subprocess.run(['git','diff','c627a413','--','src','docs/ai/assets/rim162_essm','docs/ai/assets/sm6_set'],cwd=art.ROOT,capture_output=True)
    require(result.returncode==0 and not result.stdout,'existing game assets/code changed')
    report['existing_game_assets_unchanged']=True
    report['sha256']={p.name:hashlib.sha256(p.read_bytes()).hexdigest() for p in OUT.glob('*') if p.suffix in ('.bbmodel','.glb','.png')}
    (OUT/'validation.json').write_text(json.dumps(report,ensure_ascii=False,indent=2))
    print('PASS: 6 exported models; 241 animation poses; 5 animated GLB comparisons; 4 mutations rejected; old assets unchanged')
    print(json.dumps(report['animation'],ensure_ascii=False))

if __name__=='__main__':main()
