"""Check source retention, exported geometry and the limited demonstration rig."""
import base64, copy, hashlib, json, subprocess
import numpy as np
from PIL import Image
import make_model as art
from glb_check import require, glb_cloud, compare_clouds

def read(name):return json.loads((art.OUT/(name+'.bbmodel')).read_text())
def groups(d):return {g['name']:g for g in art.rig.groups(d['outliner'])}
def scene(d,t=None):return art.shared.scene(d,d['animations'][0] if t is not None else None,t or 0)
def cloud(d,t=None):return np.concatenate([o['_points'] for o in scene(d,t)])/16

def basic(d):
    ids={e['uuid'] for e in d['elements']};gs=groups(d)
    leaves=[c for g in gs.values() for c in g['children'] if isinstance(c,str)]
    require(len(ids)==len(d['elements'])==len(set(leaves))==len(leaves),'unique mesh ownership')
    require(set(leaves)==ids,'mesh hierarchy complete')
    require(base64.b64decode(d['textures'][0]['source'].split(',')[1])==(art.OUT/'searam_bread.png').read_bytes(),'embedded atlas')
    for g in gs.values():require(g.get('scale',[1,1,1])==[1,1,1],'no negative/hidden scale')
    for o in scene(d):
        for f,inds in o.get('face_indices',art.shared.core.FACES).items():
            p=o['_points'][inds]
            require(np.isfinite(p).all() and np.linalg.norm(np.cross(p[1]-p[0],p[2]-p[0]))>1e-7,'finite nondegenerate face '+o['name'])
            uv=np.array(art.shared.uvcoords(o,f))
            require(np.isfinite(uv).all() and uv.min()>=0 and uv.max()<=512,'valid UV')
    pts=cloud(d)
    return {'elements':len(ids),'groups':len(gs),'bounds_blocks':[pts.min(0).tolist(),pts.max(0).tolist()]}

def retained(d,ref):
    source={e['name']:e for e in ref['elements']};kept=[e for e in d['elements'] if e.get('source_part')]
    require(len(source)==21 and len(kept)==14,'21 source / 14 retained')
    for e in kept:require(e==source[e['name']],'changed original geometry/UV: '+e['name'])
    actual=set(source)-{e['name'] for e in kept}
    require(actual=={'bread_'+k for k in art.REMOVED},'replacement list')
    gs=groups(d)
    for i in range(1,12):require(f'tube_{i:02d}' in gs,'missing one of eleven tubes')
    require(sum(n.startswith('tube_') for n in gs)==11,'tube count')
    return True

def motion(d):
    gs=groups(d);clip=d['animations'][0];minimum_gap=100;minimum_joint_overlap=100
    rest={o['name']:o['_points']/16 for o in scene(d)}
    for t in np.linspace(0,6,181):
        current={o['name']:o['_points']/16 for o in scene(d,float(t))}
        yaw=art.rig.sample(clip,gs['bread_yaw']['uuid'],'rotation',float(t))
        rotation=art.rig.rot(yaw)
        # Inverse yaw: isolate the pitch mechanism from whole-turret tracking.
        local={name:p@rotation for name,p in current.items()}
        for name in ['bread_base_0','bread_base_1']:
            require(np.allclose(current[name],rest[name]),'base moved')
        for name in ['bread_pitch_1','bread_pitch_2','bread_pitch_6','bread_pitch_7','bread_pitch_8']:
            require(np.allclose(local[name],rest[name]),'fixed pedestal/sensors pitched')
        pod=np.concatenate([p for n,p in local.items() if not n.startswith('bread_')])
        tower=local['bread_pitch_2']
        gap=tower[:,2].min()-pod[:,2].max();minimum_gap=min(minimum_gap,gap)
        require(gap>0,'launcher intersects tower longitudinal envelope')
        # Intended adapter engagement: AABB overlap only, not a general mesh SAT solver.
        a,b=local['bread_pitch_0'],local['bread_pitch_1']
        overlap=np.minimum(a.max(0),b.max(0))-np.maximum(a.min(0),b.min(0))
        require(overlap.min()>-1e-7,'front adapter separated from receiver pedestal')
        minimum_joint_overlap=min(minimum_joint_overlap,float(overlap.min()))
    require(np.allclose(cloud(d,0),cloud(d,6)),'tracking loop seam')
    require(np.allclose(cloud(d),cloud(d,0)),'start pose differs from rest')
    return {'poses':181,'tower_longitudinal_envelope_gap_blocks':round(minimum_gap,6),
            'adapter_minimum_aabb_overlap_blocks':round(minimum_joint_overlap,6),
            'coverage':'fixed base; yaw-only pedestal/sensors; whole launcher versus tower longitudinal separation; adapter AABB engagement; loop endpoints. No general swept collision or engineering simulation.'}

def main():
    art.setup();ref=read('bread_ciws_reference');d=read('searam_bread');report={'models':{}}
    for name in ['bread_ciws_reference','searam_bread','searam_service']:
        m=read(name);report['models'][name]=basic(m)
        report['models'][name]['glb_error_blocks']=compare_clouds(cloud(m),glb_cloud(name))
    retained(d,ref);retained(read('searam_service'),ref)
    require(sum(e['name'].startswith('sealed_cap_') for e in d['elements'])==11,'eleven removable caps')
    require(not any(e['name'].startswith('sealed_cap_') for e in read('searam_service')['elements']),'service mouths open')
    for source,dest in [(art.bread.TEXTURE,'searam_bread.png'),(art.bread.GLOW,'searam_bread_glow.png')]:
        actual=Image.open(art.OUT/dest).convert('RGBA').crop((0,0,256,256))
        require(np.array_equal(np.array(actual),np.array(Image.open(source).convert('RGBA'))),'source texels changed')
    report['source_geometry_and_uv_retained']=14;report['original_texels_unchanged']=True
    report['motion']=motion(d)
    report['animated_glb_errors']={str(t):compare_clouds(cloud(d,t),glb_cloud('searam_bread',t)) for t in [.41,1.7,3.0,4.65,6.]}
    mutations={}
    for case in ['edited_source_vertex','missing_tube']:
        bad=copy.deepcopy(d)
        if case=='edited_source_vertex':bad['elements'][0]['vertices']['0'][0]+=.25
        else:groups(bad)['tube_11']['name']='removed'
        try:retained(bad,ref)
        except AssertionError as e:mutations[case]=str(e)
        else:raise AssertionError('mutation survived '+case)
    report['rejected_mutations']=mutations
    delta=subprocess.run(['git','diff','032ced36449445789ee67157410c23efd9c41c36','--','src'],cwd=art.ROOT,capture_output=True)
    require(delta.returncode==0 and not delta.stdout,'production assets or Java changed')
    evidence=json.loads((art.OUT/'source_evidence.json').read_text())
    for path,digest in evidence['sources'].items():require(hashlib.sha256((art.ROOT/path).read_bytes()).hexdigest()==digest,'source hash mismatch')
    report.update(game_source_unchanged=True,blockbench_gui_tested=False,minecraft_tested=False)
    (art.OUT/'validation.json').write_text(json.dumps(report,ensure_ascii=False,indent=2))
    print('PASS: 3 models; 14 exact source meshes/UVs; original texture/glow pixels; 181 poses; 5 animated GLB comparisons; 2 negative cases; production unchanged')
    print(json.dumps(report['motion'],ensure_ascii=False))

if __name__=='__main__':main()
