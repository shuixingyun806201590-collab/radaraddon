"""Asset regression for actual game resources: complete polygons, unchanged payload scale and clearance."""
from pathlib import Path
import json,math,sys,subprocess
import numpy as np
from PIL import Image
from polygon_triangles import triangles
from import_kg_bombs import parse,ASSETS,RES,ROOT

def area(p):
    n=np.sum(np.cross(p,np.roll(p,-1,axis=0)),axis=0)
    return np.linalg.norm(n)*.5

def points(node):return np.array([q[k:k+3] for q in node['q'] for k in range(0,32,8)])
def separate(a,b):return np.any(np.maximum(a[0]-b[1],b[0]-a[1])>=-1e-5)
def bounds(p):return np.min(p,axis=0),np.max(p,axis=0)

def main():
    count=0;ngons=0
    for src in [ASSETS/'mk82_study_20261104/mk82.obj',ASSETS/'bomb_racks_20261104/single_empty.obj',
                *[ASSETS/f'heavy_bomber_bombs_20261104/heavy_{i}.obj' for i in range(1,4)]]:
        vs,uv,groups=parse(src)
        for fs in groups.values():
            for f in fs:
                p=np.array([vs[i] for i,t in f]);ts=triangles(p.tolist())
                assert set(k for tri in ts for k in tri)==set(range(len(f))),('lost corner',src)
                assert abs(sum(area(p[list(t)]) for t in ts)-area(p))<1e-7,('overlapping / missing triangle',src)
                count+=1;ngons+=len(f)>4
    notch=[(0,0,0),(4,0,0),(4,4,0),(3,4,0),(3,1,0),(1,1,0),(1,4,0),(0,4,0)]
    for poly in [notch,list(reversed(notch))]:
        p=np.array(poly);assert abs(sum(area(p[list(t)]) for t in triangles(poly))-10)<1e-8
    old=np.array(notch);assert sum(area(old[[0,k,k+1]]) for k in range(1,7))>area(old),'old fan counterexample'
    for obj in (RES/'models').rglob('kg*.obj'):
        faces=[line.split()[1:] for line in obj.read_text(encoding='utf-8').splitlines() if line.startswith('f ')]
        assert faces and all(len(f)==3 for f in faces),obj
    for mark,src in [(110,'mk82_study_20261104/mk82.obj'),(240,'heavy_bomber_bombs_20261104/heavy_1.obj'),(540,'heavy_bomber_bombs_20261104/heavy_2.obj'),(870,'heavy_bomber_bombs_20261104/heavy_3.obj')]:
        source=np.array(parse(ASSETS/src)[0]);extent=source.max(0)-source.min(0)
        data=json.loads((RES/f'sam_models/kg{mark}_bomb_bay.json').read_text(encoding='utf-8'));nodes={n['name']:n for n in data['nodes']}
        boxes=[]
        for slot in range(6):
            p=points(nodes[f'missile_{slot}']);lo,hi=bounds(p);assert np.max(np.abs(hi-lo-extent))<2e-5,(mark,slot,'scaled payload')
            assert lo[1]>=0 and hi[1]<=5 and lo[0]>=-3 and hi[0]<=3 and lo[2]>=-2 and hi[2]<=2
            boxes.append((lo,hi))
            # Entire falling envelope must clear the lower tier once those rails have retracted.
            sweep=(lo.copy(),hi.copy());sweep[0][1]=-20
            for lower in range((slot//2)*2):
                slide=nodes[f'slide_{lower}'];p2=points(slide)+np.array(slide['launch']['p'][-1][1:]);assert separate(sweep,bounds(p2)),(mark,slot,'rail obstructs')
                for j in [0,1]:
                    arm=nodes[f'arm_{lower}_{j}'];pivot=np.array(arm['p']);scale=np.array(arm['launch']['s'][-1][1:]);p2=(points(arm)-pivot)*scale+pivot
                    assert separate(sweep,bounds(p2)),(mark,slot,'arm obstructs')
        assert all(separate(a,b) for i,a in enumerate(boxes) for b in boxes[i+1:]),mark
        assert len([n for n in nodes if n.startswith('missile_')])==6
    # Exact source cap UV regions are unnumbered; no global palette replacement.
    regions=json.loads((ASSETS/'sea_sparrow_quad_20261105/atlas_regions.json').read_text(encoding='utf-8'))
    im=Image.open(RES/'textures/sam/sea_sparrow_quad.png').convert('RGBA')
    for r in regions:
        if r['style'].startswith('lid_'):
            assert (213,217,199,255) not in set(map(tuple,np.array(im.crop(r['uv'])).reshape(-1,4))),r
    original=json.loads(subprocess.check_output(['git','show','dcd4320f:docs/ai/assets/searam_bread_20261105/searam_bread.bbmodel']))
    revised=json.loads((ASSETS/'searam_bread_20261105/searam_bread.bbmodel').read_text(encoding='utf-8'))
    old={e['name']:e for e in original['elements']};new={e['name']:e for e in revised['elements']}
    for name,e in new.items():
        if name.startswith('sealed_cap_'):assert e==old[name],('mouth moved',name)
    plate=new['eleven_aperture_front'];front_area=0
    for name,f in plate['faces'].items():
        if name.startswith(('front_','back_')):
            p=np.array([plate['vertices'][k] for k in f['vertices']]);n=np.cross(p[1]-p[0],p[2]-p[0])
            assert n[2]<0 if name.startswith('front_') else n[2]>0,('inverted plate',name)
            if name.startswith('front_'):front_area+=area(p)
    ps=np.array([plate['vertices'][str(k)] for k in range(96)])
    assert abs(front_area-(area(ps[:8])-sum(area(ps[k:k+8]) for k in range(8,96,8))))<1e-7
    shell=np.array([p for n,e in new.items() if n.startswith('pod_skin_') for p in e['vertices'].values()])/16
    for name in ['bread_pitch_0','bread_pitch_1']:
        p=np.array(list(new[name]['vertices'].values()))/16
        assert np.allclose(p.min(0)[:2],shell.min(0)[:2]) and np.allclose(p.max(0)[:2],shell.max(0)[:2]),name
    print(f'PASS model fit: {count} source faces ({ngons} n-gons), all game OBJ triangles, four full-size payloads / six slots / lower-rail clearance, plain lids, flush SeaRAM / fixed mouths')

if __name__=='__main__':main()
