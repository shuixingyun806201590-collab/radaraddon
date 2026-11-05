"""250/500/1000 game mass classes: existing bread effects, accepted art and common full-size KG racks."""
from pathlib import Path
import sys, json, copy, base64, io
from PIL import Image
import numpy as np
from import_kg_bombs import (ROOT, RES, ASSETS, bomb_mesh, write_forge_obj, model_json,
                             display, block_frame, write_loaded_pylon, parse, axis_y, lug_top, BOMB_OBJ)
sys.path.insert(0, str(ROOT/'art/incendiary_bomb_20261104'))
import make_incendiary as fire


def fire_variants():
    for kg in (250, 500, 1000):
        name=f'incendiary_{kg}'
        fire.SPEC.update(id=name, label=f'{kg}KG')
        data, texture=fire.model()
        scale=(kg/500)**(1/3)
        for e in data['elements']:
            def transform(p):
                x,y,z=p
                return [x,y+(.39*scale-.39)*16,z] if e['name'].startswith('lug_') else [x*scale,12.8+(y-12.8)*scale,z*scale]
            if 'vertices' in e:
                e['vertices']={k:transform(p) for k,p in e['vertices'].items()}
            else:
                e['from']=transform(e['from']);e['to']=transform(e['to'])
        data['art_spec'].update(mass_class_kg=kg, art_only=False, model_scale=scale)
        fire.export(data,texture,name)
        yield f'fire{kg}',fire.OUT/name


def payload_bay(mark, src):
    # Keep the accepted 4x5x6 wall frame/animations, replace only six full-size payloads and rail heights.
    base='kg110_bomb_bay'
    data=json.loads((RES/f'sam_models/{base}.json').read_text(encoding='utf-8'))
    shapes=json.loads((RES/'kg_bay_shapes/kg110.json').read_text(encoding='utf-8'))
    raw=json.loads((RES/f'sam_models/{mark}_bomb.json').read_text(encoding='utf-8'))['nodes'][0]['q']
    vs,_,groups=parse(src.with_suffix('.obj'));ay=axis_y(vs,groups)
    basevs,_,basegroups=parse(BOMB_OBJ)
    lift=.04 if mark=='cluster1000' else 0
    dy=(lug_top(src.with_suffix('.obj'))-ay)-(lug_top(BOMB_OBJ)-axis_y(basevs,basegroups))+lift
    def move(n):
        n['p'][1]+=dy
        for q in n['q']:
            for i in range(0,len(q),8):q[i+1]+=dy
        for child in n['children']:move(child)
    for n in data['nodes']:
        if n['name'].startswith('missile_'):
            slot=n['cell'];cy=.64+(slot//2)*1.65+lift;cz=(-1 if slot%2==0 else 1)*.70
            n['q']=copy.deepcopy(raw)
            for q in n['q']:
                for i in range(0,len(q),8):
                    # missile frame (z,x,y-axis) -> art frame; bomb atlas occupies top left 256 of 512.
                    x,y,z,u,v,nx,ny,nz=q[i:i+8]
                    q[i:i+8]=[y,z+cy,x+cz,u*.5,v*.5,ny,nz,nx]
        elif n['cell']>=0:move(n)
    shapes=[s for s in shapes if s['kind']!=1]
    for s in shapes:
        if s['slot']>=0:s['min'][1]+=dy;s['max'][1]+=dy
    # Separate bounds per art element retain selection accuracy and exclude payload from solid collision.
    for slot in range(6):
        off=np.array([0,.64+slot//2*1.65-ay+lift,(-1 if slot%2==0 else 1)*.70])
        for faces in groups.values():
            pts=np.array([vs[i] for f in faces for i,_ in f])+off
            shapes.append(dict(slot=slot,kind=1,min=pts.min(axis=0).tolist(),max=pts.max(axis=0).tolist()))
    assert min(s['min'][1] for s in shapes)>=-.001
    assert max(s['max'][1] for s in shapes)<=5
    assert all(s['min'][0]>=-3 and s['max'][0]<=3 and s['min'][2]>=-2 and s['max'][2]<=2 for s in shapes)
    data['source']=src.name+' + accepted full-size wall bay; six unsqueezed payloads'
    (RES/f'sam_models/{mark}_bomb_bay.json').write_text(json.dumps(data,separators=(',',':')),encoding='utf-8')
    (RES/f'kg_bay_shapes/{mark}.json').write_text(json.dumps(shapes,separators=(',',':')),encoding='utf-8')
    atlas=Image.open(RES/f'textures/sam/{base}.png').convert('RGBA')
    atlas.paste(Image.open(src.with_suffix('.png')),(0,0))
    atlas.save(RES/f'textures/sam/{mark}_bomb_bay.png')
    print(mark, 'bay rail height offset=',round(dy,4),'six full-size rounds')


def main():
    models=list(fire_variants())+[(f'cluster{kg}',ASSETS/f'unguided_cluster_20261104/cluster_{i}') for i,kg in enumerate((250,500,1000),1)]
    for mark,src in models:
        tex=mark+'_bomb'
        image=Image.open(src.with_suffix('.png'))
        for sub in ('block','sam'):image.save(RES/f'textures/{sub}/{tex}.png')
        write_forge_obj(tex,'item',src.with_suffix('.obj'),tex,block_frame,centre=True)
        model_json(tex,'item',tex,display(.3))
        bomb_mesh(src.with_suffix('.obj'),tex)
        write_loaded_pylon(tex+'_rack',src.with_suffix('.obj'),tex)
        variants={f'facing={face}':{'model':f'radaraddon:block/{tex}_rack','y':yaw} for face,yaw in [('north',0),('east',90),('south',180),('west',270)]}
        (RES/f'blockstates/{tex}_rack.json').write_text(json.dumps({'variants':variants},indent=2)+'\n',encoding='utf-8')
        payload_bay(mark,src)
    print('Imported six special bomb models, pylons, bays and dynamic shape data.')

if __name__=='__main__':main()
