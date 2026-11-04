"""Targeted connection and animation checks plus actual exported-model previews."""
import base64,hashlib,json,math
import numpy as np
from PIL import Image,ImageDraw,ImageFont
import build as b

out=b.OUT;d=json.loads((out/'phalanx.bbmodel').read_text(encoding='utf-8'))
old=json.loads((out/'before_structure_revision/phalanx.bbmodel').read_text(encoding='utf-8'))
tex=Image.open(out/'phalanx.png').convert('RGBA');oldtex=Image.open(out/'before_structure_revision/phalanx.png').convert('RGBA')
scene={q['name']:q for q in b.scene(d)}
def intersect(a,c):
    # Separating axes for the selected convex solids (not the curved feed strip).
    A=scene[a];B=scene[c];axes=[];edges=[]
    for shape in [A,B]:
        vs=shape['_points'];local=[]
        for ids in shape.get('face_indices',b.core.FACES).values():
            p=vs[ids];normal=np.cross(p[1]-p[0],p[2]-p[0]);axes.append(normal)
            local.extend(p[(i+1)%len(p)]-p[i] for i in range(len(p)))
        edges.append(local)
    axes.extend(np.cross(e,f) for e in edges[0] for f in edges[1])
    for ax in axes:
        n=np.linalg.norm(ax)
        if n<1e-8:continue
        ax=ax/n;p=A['_points']@ax;q=B['_points']@ax
        if p.max()<q.min()-1e-5 or q.max()<p.min()-1e-5:return False
    return True

pairs=[('radome_lower','radar_saddle'),('radar_saddle','receiver'),
       ('receiver','trunnion_bridge_-1'),('receiver','trunnion_bridge_1'),
       ('trunnion_bridge_-1','hinge_-1'),('trunnion_bridge_1','hinge_1'),
       ('hinge_-1','yoke_-1'),('hinge_1','yoke_1'),('yoke_-1','rotating_deck'),('yoke_1','rotating_deck'),
       ('rotating_deck','bearing'),('bearing','pedestal'),('pedestal','foundation'),
       ('optics_housing','optics_mount_mast'),('optics_mount_mast','optics_mount_foot'),
       ('optics_mount_foot','radar_saddle'),('optics_gusset_0','optics_mount_foot'),('optics_gusset_1','optics_housing'),
       ('drum_lid','feed_drum'),('drum_mount','feed_drum'),('drum_mount','receiver'),
       ('rear_electronics','rotating_deck'),('feed_exit_socket','feed_drum'),('feed_entry_socket','receiver')]
connections={a+' -> '+c:intersect(a,c) for a,c in pairs}
assert all(connections.values()),{k:v for k,v in connections.items() if not v}
for name in ['feed_drum','drum_lid']:
    points=scene[name]['_points'];assert np.allclose((points.max(0)+points.min(0))[:2]/32,[0,1.42])
assert not any(q in scene for q in ['feed_lower','feed_rise','feed_upper','optics_arm','radome_handle_1','radome_handle_-1'])
assert base64.b64decode(d['textures'][0]['source'].split(',')[1])==(out/'phalanx.png').read_bytes()
clip=next(c for c in d['animations'] if c['name']=='feed_cycle_demo');length=clip['length']
start={q['name']:q['_points'] for q in b.scene(d,clip,0)}
end={q['name']:q['_points'] for q in b.scene(d,clip,length)}
assert all(np.allclose(start[k],end[k],atol=1e-5) for k in start),'Visible loop discontinuity'
assert len([g for g in b.rig.groups(d['outliner']) if g['name'].startswith('feed_link_')])==24
max_step=0.;previous=None
for t in np.linspace(0,length,241):
    points={q['name']:q['_points'] for q in b.scene(d,clip,float(t))}
    assert all(np.isfinite(v).all() for v in points.values())
    for name in ['foundation','radar_saddle','optics_mount_foot','feed_entry_socket','feed_exit_socket']:
        assert np.allclose(start[name],points[name])
    centers=np.array([points[f'feed_link_{i:02d}_case'].mean(0) for i in range(24)])/16
    if previous is not None:max_step=max(max_step,float(np.linalg.norm(centers-previous,axis=1).max()))
    previous=centers
assert max_step<.04,'Feed link teleports at path wrap'

font=lambda n:ImageFont.truetype('C:/Windows/Fonts/msyh.ttc',n)
sheet=Image.new('RGB',(1800,1120),'#dce3e6');dr=ImageDraw.Draw(sheet)
for i,(data,im,label) in enumerate([(old,oldtex,'修改前：空架、块状弹链、薄悬臂'),(d,tex,'修改后：托座、分节弹链、加劲支撑')]):
    image=b.render(data,im,[1,.3,-1.3],(900,1000),reference=True)
    sheet.paste(image,(900*i,100));dr.text((900*i+24,22),label,font=font(26),fill='#293f4a')
    dr.text((900*i+24,62),'相同相机与灯光；结构返修第 2 轮',font=font(18),fill='#536a75')
sheet.save(out/'structure_before_after.png')
b.render(d,tex,[1,.3,-1.3],(1100,1000),reference=True).save(out/'feed_side.png')

bounds=np.array([[x,y,z] for x in [.20*16,1.15*16] for y in [1.08*16,2.28*16] for z in [-.84*16,-.24*16]])
frames=[]
for i in range(60):
    im=b.render(d,tex,[1,.2,-1.4],(760,760),clip=clip,t=i*.04,bounds=bounds)
    frames.append(b.caption(im,'FEED / ARTICULATION STUDY','24 linked parts | Continuous path | Game-art demonstration'))
frames[0].save(out/'feed_animation.gif',save_all=True,append_images=frames[1:],duration=40,loop=0,optimize=False)
for i in [0,7,16,31,46]:frames[i].save(out/f'feed_frame_{i:02d}.png')
report={'revision':'structure-v2','static_convex_contacts':connections,'drum_axis_aligned':True,
        'feed_links':24,'sampled_animation_poses':241,'loop_endpoints_equal':True,'max_link_step_per_0_01s_blocks':max_step,
        'embedded_texture_matches':True,'full_model_collision_test':False,
        'limits':'Targeted contact checks are visual topology checks, not load-bearing physics; no full swept collision certification',
        'blockbench_gui_tested':False,'minecraft_tested':False,'independent_review':False,
        'sha256':{p.name:hashlib.sha256(p.read_bytes()).hexdigest() for p in [out/'phalanx.bbmodel',out/'phalanx.png']}}
(out/'structure_revision_checks.json').write_text(json.dumps(report,indent=2),encoding='utf-8');print(json.dumps(report,indent=2))
