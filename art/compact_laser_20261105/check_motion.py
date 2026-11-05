"""Targeted convex clearance checks for the laser art rig, in model units."""
import json
from collections import Counter
import numpy as np
import build_laser as b

def geometry(e):
    p=e['_points']; faces=list(e.get('face_indices',b.s.core.FACES).values())
    edges=[]; normals=[]
    for f in faces:
        for i in range(len(f)):
            edges.append(p[f[(i+1)%len(f)]]-p[f[i]])
        for i in range(1,len(f)-1):
            n=np.cross(p[f[i]]-p[f[0]],p[f[i+1]]-p[f[0]])
            if np.linalg.norm(n)>1e-9:
                normals.append(n);break
    return p,np.array(normals),np.array(edges)

def penetrates(a,b):
    p,n,e=a;q,m,f=b
    if np.any(np.minimum(p.max(0),q.max(0))-np.maximum(p.min(0),q.min(0))<=1e-6):return False
    axes=np.concatenate([n,m,np.cross(e[:,None,:],f[None,:,:]).reshape(-1,3)])
    lengths=np.linalg.norm(axes,axis=1);axes=axes[lengths>1e-8]/lengths[lengths>1e-8,None]
    pa=p@axes.T;qa=q@axes.T
    return bool(np.all(np.minimum(pa.max(0),qa.max(0))-np.maximum(pa.min(0),qa.min(0))>1e-6))

def main():
    d=json.loads((b.OUT/'compact_laser.bbmodel').read_text(encoding='utf-8'))
    # Every solid is closed, independently of shared coincident frame-segment faces.
    for e in d['elements']:
        if e['type']!='mesh':continue
        counts=Counter(tuple(sorted((f['vertices'][i],f['vertices'][(i+1)%len(f['vertices'])])))
                       for f in e['faces'].values() for i in range(len(f['vertices'])))
        assert all(n==2 for n in counts.values()),e['name']
    checks=0
    for clip in d['animations']:
        for t in np.linspace(0,clip['length'],41):
            scene=b.s.scene(d,clip,float(t)); by={e['name']:geometry(e) for e in scene}
            supports=[n for n in by if n.startswith('bread_')]
            moving=[n for n in by if not n.startswith(('bread_','pivot_'))]
            for n in moving:
                for support in supports:
                    assert not penetrates(by[n],by[support]),(clip['name'],t,n,support)
                    checks+=1
            # Door hinges intentionally intersect their leaves; shell/frame must not.
            for door in ['left_protective_door','right_protective_door']:
                for n in by:
                    if n.startswith(('shell_','front_frame_','thick_port_surround_','dark_recess_')):
                        assert not penetrates(by[door],by[n]),(clip['name'],t,door,n)
                        checks+=1
    result=json.loads((b.OUT/'validation.json').read_text(encoding='utf-8'))
    result.update(closed_meshes=True,targeted_clearance_pair_checks=checks,
                  clearance_scope='New head vs retained base/yoke (shafts excluded); doors vs shell/front frame/recess; 205 sampled poses. Not full swept collision.')
    (b.OUT/'validation.json').write_text(json.dumps(result,ensure_ascii=False,indent=2),encoding='utf-8')
    print(result)
    from PIL import Image
    gif=Image.open(b.OUT/'animation.gif');sheet=Image.new('RGB',(1230,700))
    for i,frame in enumerate([0,23,38,58,69,95]):
        gif.seek(frame);sheet.paste(gif.convert('RGB').resize((410,350)),((i%3)*410,(i//3)*350))
    sheet.save(b.OUT/'animation_contact_sheet.png')

if __name__=='__main__':main()
