#!/usr/bin/env python3
"""Validate buildable node resources against vanilla blockstate definitions and usable entrances.
Optional --vanilla-jar points to the official 1.20.1 client jar; no Minecraft assets are copied into the repository.
"""
import argparse, collections, hashlib, json, re, zipfile
from pathlib import Path

ROOT=Path(__file__).resolve().parents[2]
REQUIRED={'command_house','barracks','workshop','supply_shed','watchtower','aid_station','checkpoint','radar_hut','mess_hall'}
FORBIDDEN={'chest','trapped_chest','barrel','hopper','dispenser','dropper','furnace','blast_furnace','smoker',
           'brewing_stand','spawner','end_portal','end_gateway','command_block','structure_block','jigsaw','beacon',
           'bedrock','barrier','lava','water','tnt','respawn_anchor'}

def passable(s):
    name=s.split('[',1)[0].split(':')[-1]
    return name in ('air','cave_air','ladder','torch','wall_torch') or name.endswith(('_door','_carpet'))

def properties(definition):
    values=collections.defaultdict(set)
    for key in definition.get('variants',{}):
        for part in key.split(','):
            if '=' in part:
                k,v=part.split('=');values[k].update(v.split('|'))
    def visit(node):
        if isinstance(node,list):
            for n in node:visit(n)
        elif isinstance(node,dict):
            for k,v in node.items():
                if k in ('OR','AND'):visit(v)
                elif isinstance(v,str):values[k].update(v.split('|'))
    for part in definition.get('multipart',[]):visit(part.get('when',{}))
    return values

def validate(folder,vanilla=None):
    rows=[]
    assert REQUIRED <= {p.stem for p in folder.glob('*.json')},'missing building types'
    for p in sorted(folder.glob('*.json')):
        doc=json.loads(p.read_text());assert doc['schema']==1
        w,h,d=doc['size'];assert 3<=w<=25 and 3<=d<=25 and 2<=h<=24,(p.name,'bounds')
        palette=doc['palette'];assert len(set(palette))==len(palette)
        for s in palette:
            match=re.fullmatch(r'minecraft:([a-z_0-9]+)(?:\[([^\]]+)\])?',s);assert match,(p.name,s)
            name,props=match.groups();assert name not in FORBIDDEN and not name.endswith(('_shulker_box','_bed','_sign','_banner')),(p.name,'inventory/BE',s)
            if vanilla:
                spec=json.loads(vanilla.read('assets/minecraft/blockstates/'+name+'.json'));allowed=properties(spec)
                for item in (props.split(',') if props else []):
                    k,v=item.split('=')
                    # These booleans do not change the baked model and are omitted by vanilla's model selectors.
                    if k not in allowed and k in ('waterlogged','powered'):
                        assert v in ('true','false');continue
                    assert v in allowed[k],(p.name,s,'invalid state property',k,v)
        cells={}
        for x,y,z,i in doc['blocks']:
            assert 0<=x<w and 0<=y<h and 0<=z<d and 0<=i<len(palette),(p.name,'out of bounds')
            assert (x,y,z) not in cells,(p.name,'duplicate cell');cells[x,y,z]=palette[i]
        ex,ey,ez=doc['entrance'];assert 0<=ex<w and ey==0 and ez==0,(p.name,'entrance contract')
        def clear(x,z):
            return all(passable(cells.get((x,y,z),'minecraft:air')) for y in (1,2))
        assert clear(ex,ez),(p.name,'blocked entrance')
        # A walkable route must lead from the front toward interior, rather than an inaccessible facade.
        seen={(ex,ez)};todo=collections.deque(seen)
        while todo:
            x,z=todo.popleft()
            for a,b in ((x+1,z),(x-1,z),(x,z+1),(x,z-1)):
                if 0<=a<w and 0<=b<d and (a,b) not in seen and clear(a,b):seen.add((a,b));todo.append((a,b))
        interior=[(x,z) for x,z in seen if 1<x<w-2 and 2<z<d-2]
        assert interior,(p.name,'no accessible interior')
        assert any(y>=4 and not passable(s) for (x,y,z),s in cells.items()),(p.name,'missing roof or tower')
        rows.append({'id':p.stem,'size':doc['size'],'blocks':len(cells),'accessible_interior_columns':len(interior),
                     'sha256':hashlib.sha256(p.read_bytes()).hexdigest()})
    assert len({x['sha256'] for x in rows})==len(rows),'duplicate models'
    return rows

def main():
    ap=argparse.ArgumentParser();ap.add_argument('--vanilla-jar',type=Path);ap.add_argument('--report',type=Path);args=ap.parse_args()
    with zipfile.ZipFile(args.vanilla_jar) if args.vanilla_jar else __import__('contextlib').nullcontext() as vanilla:
        rows=validate(ROOT/'src/main/resources/data/radaraddon/campaign_structures',vanilla)
    result={'buildings':rows,'vanilla_properties_checked':bool(args.vanilla_jar),'scope':'resource and entrance validation, not Minecraft execution'}
    if args.report:args.report.parent.mkdir(parents=True,exist_ok=True);args.report.write_text(json.dumps(result,ensure_ascii=False,indent=2)+'\n')
    print('PASS',len(rows),'distinct structures, bounds, block states, inventory exclusion, usable entrances')

if __name__=='__main__':main()
