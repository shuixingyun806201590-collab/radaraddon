"""Asset checks for real export agreement, fixed shell and articulated clearances."""
import base64, hashlib, json, subprocess
import numpy as np
import make_model as art
from glb_check import require, glb_cloud, compare_clouds

def read(name):return json.loads((art.OUT/(name+'.bbmodel')).read_text())
def groups(d):return {g['name']:g for g in art.rig.groups(d['outliner'])}
def scene(d,t=None):return art.shared.scene(d,d['animations'][0] if t is not None else None,t or 0)
def points(d,t=None):return np.concatenate([o['_points'] for o in scene(d,t)])/16

def basic(d):
    gs=groups(d);ids={e['uuid'] for e in d['elements']}
    leaves=[c for g in gs.values() for c in g['children'] if isinstance(c,str)]
    require(len(ids)==len(d['elements'])==len(set(leaves))==len(leaves) and set(leaves)==ids,'complete unique hierarchy')
    require(base64.b64decode(d['textures'][0]['source'].split(',')[1])==(art.OUT/d['textures'][0]['name']).read_bytes(),'embedded atlas differs')
    for g in gs.values():require(g.get('scale',[1,1,1])==[1,1,1],'no hidden/negative scale')
    triangles=0
    for o in scene(d):
        for face,inds in o.get('face_indices',art.shared.core.FACES).items():
            p=o['_points'][inds];uv=np.array(art.shared.uvcoords(o,face));triangles+=len(inds)-2
            require(np.isfinite(p).all() and np.linalg.norm(np.cross(p[1]-p[0],p[2]-p[0]))>1e-8,'nondegenerate finite surface')
            require(np.isfinite(uv).all() and uv.min()>=0 and uv.max()<=art.SIZE,'valid UV')
    p=points(d)
    return {'elements':len(ids),'groups':len(gs),'triangles':triangles,'bounds_blocks':[p.min(0).tolist(),p.max(0).tolist()]}

def animation(d):
    gs=groups(d);clip=d['animations'][0]
    pitch_names={'optic_head','infrared_window',*(f'window_bezel_{i}' for i in range(8))}
    moving=pitch_names|{'yaw_seal','yoke_bridge',*(f'yoke_arm_{s}' for s in [-1,1]),*(f'pitch_bearing_{s}' for s in [-1,1])}
    rest={o['name']:o['_points']/16 for o in scene(d)};top_gap=100;side_gap=100
    for t in np.linspace(0,6,121):
        current={o['name']:o['_points']/16 for o in scene(d,float(t))}
        for name,p in current.items():
            if name not in moving:require(np.allclose(p,rest[name]),'shell/mount moved with head')
        yaw=art.rig.sample(clip,gs['head_yaw']['uuid'],'rotation',float(t))
        # Undo yaw about its actual pivot; retain the pitch sweep.
        R=art.rig.rot(yaw);pivot=np.array(art.YAW)
        head=np.concatenate([(current[n]-pivot)@R+pivot for n in pitch_names])
        gap=.147-head[:,1].max();top_gap=min(top_gap,gap);require(gap>0,'head intersects bridge envelope')
        gap=.205-np.max(np.abs(head[:,0]));side_gap=min(side_gap,gap);require(gap>0,'head intersects side arm envelope')
    require(np.allclose(points(d,0),points(d,6)),'loop endpoints differ')
    require(np.allclose(points(d),points(d,0)),'rest/start mismatch')
    # The fork pins are inside the true eye opening, rather than piercing its frame.
    if 'mounting_example' in gs:
        for i,z in enumerate([-.28,.28],1):
            p=rest[f'example_pin_{i}'];require(p[:,1].min()>.62 and p[:,1].max()<.695,'pin outside eye vertical opening')
            require(p[:,2].min()>z-.035 and p[:,2].max()<z+.035,'pin outside eye fore/aft opening')
    return {'poses':121,'head_to_bridge_vertical_gap_blocks':round(float(top_gap),6),
            'head_to_arm_lateral_gap_blocks':round(float(side_gap),6),
            'coverage':'fixed shell/mount; articulated head separated from bridge and arms by axis envelopes; pins inside eye apertures; loop endpoints. Not a general mesh collision or engineering solver.'}

def lateral_animation(d):
    rest={o['name']:o['_points']/16 for o in scene(d)}
    moving={'window_barrel',*(f'window_gasket_{i}' for i in range(8)),*(f'window_glass_{i}' for i in range(8))}
    top=bottom=100
    for t in np.linspace(0,6,121):
        current={o['name']:o['_points']/16 for o in scene(d,float(t))}
        for name,p in current.items():
            if name not in moving:require(np.allclose(p,rest[name]),'lateral fixed caps/lugs/spindle moved')
        pts=np.concatenate([current[n] for n in moving]);top=min(top,.465-pts[:,1].max());bottom=min(bottom,pts[:,1].min()-.045)
        require(top>0 and bottom>0,'window drum intersects fixed cover envelope')
    require(np.allclose(points(d,0),points(d,6)),'lateral loop does not close')
    require(np.allclose(points(d),points(d,0)),'lateral rest/start mismatch')
    spindle=rest['central_spindle'];require(spindle[:,1].min()<.025 and spindle[:,1].max()>.49,'lower cap disconnected from top cap')
    for i in [1,2]:
        foot=rest[f'eye_{i}_foot'];spine=rest['upper_spine']
        require(abs(foot[:,1].min()-spine[:,1].max())<1e-6,'eye foot not seated on spine')
    if 'mounting_example' in groups(d):
        for i,z in enumerate([-.28,.28],1):
            p=rest[f'example_pin_{i}'];require(.62<p[:,1].min()<p[:,1].max()<.695,'lateral pin outside eye')
            require(z-.035<p[:,2].min()<p[:,2].max()<z+.035,'lateral pin outside eye fore/aft')
    return dict(poses=121,window_to_upper_cover_gap_blocks=round(float(top),6),window_to_lower_cover_gap_blocks=round(float(bottom),6),coverage='Fixed covers, spindle and mounts; drum vertical envelope gaps; spindle and eye support contacts; loop. Not full mesh collision.')


def main():
    art.setup();report={'models':{},'blockbench_gui_tested':False,'minecraft_tested':False}
    for name in ['heli_ircm','heli_ircm_mounted','heli_ircm_lateral','heli_ircm_lateral_mounted']:
        d=read(name);report['models'][name]=basic(d)
        report['models'][name]['static_glb_error_blocks']=compare_clouds(points(d),glb_cloud(name))
        report['models'][name]['motion']=lateral_animation(d) if 'lateral' in name else animation(d)
        report['models'][name]['animated_glb_errors']={str(t):compare_clouds(points(d,t),glb_cloud(name,t)) for t in [.43,1.7,3.15,4.72,6.]}
    d=read('heli_ircm')
    # Both deliverables contain exactly the same pod, despite the added fixture.
    a={e['name']:e for e in d['elements']};b={e['name']:e for e in read('heli_ircm_mounted')['elements']}
    require(all(b[n]==e for n,e in a.items()),'mounted example changed pod geometry or UV')
    a={e['name']:e for e in read('heli_ircm_lateral')['elements']};b={e['name']:e for e in read('heli_ircm_lateral_mounted')['elements']}
    require(all(b[n]==e for n,e in a.items()),'lateral mounted variant changed module')
    # Prior ball geometry is unchanged; only its demo animation was expanded.
    original=json.loads(subprocess.check_output(['git','show','c0345b1d:docs/ai/assets/heli_ircm_20261105/heli_ircm.bbmodel'],cwd=art.ROOT))
    require(d['elements']==original['elements'] and d['outliner']==original['outliner'],'original ball geometry changed')
    gs=groups(d);clip=d['animations'][0]
    R=art.rig.rot(art.rig.sample(clip,gs['head_pitch']['uuid'],'rotation',3))
    require(np.allclose(R@np.array([0,0,-1]),[0,-1,0]),'ball cannot face straight down')
    manifest=json.loads((art.OUT/'manifest.json').read_text());lower,lateral=[v['intended_coverage'] for v in manifest['variants']]
    require(lower['elevation_degrees']==[-90,0] and lateral['elevation_degrees']==[-40,40],'coverage intention altered')
    require(all(v['azimuth_degrees']==[0,360] for v in [lower,lateral]),'lateral/lower azimuth not full circle')
    report['ball_geometry_preserved']=True;report['coverage_metadata_only']=True
    result=subprocess.run(['git','diff',art.BASELINE,'--','src'],cwd=art.ROOT,capture_output=True)
    require(result.returncode==0 and not result.stdout,'production files changed')
    report['production_unchanged']=True
    (art.OUT/'validation.json').write_text(json.dumps(report,ensure_ascii=False,indent=2))
    print('PASS: 4 BB/GLB models; 121 poses each; 20 animated comparisons; fixed supports; clearance envelopes; ball geometry preserved; production unchanged')
    print(json.dumps(report['models']['heli_ircm']['motion']))

if __name__=='__main__':main()
