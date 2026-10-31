#!/usr/bin/env python3
"""Validate buildable node resources against vanilla blockstate definitions and usable entrances.
Optional --vanilla-jar points to the official 1.20.1 client jar; no Minecraft assets are copied into the repository.
"""
import argparse, collections, functools, hashlib, importlib.util, json, re, subprocess, tempfile, zipfile
from pathlib import Path

ROOT=Path(__file__).resolve().parents[2]
REQUIRED={'command_house','barracks','workshop','supply_shed','watchtower','aid_station','checkpoint','radar_hut','mess_hall'}
COMPOUNDS={f'compound_{kind}_{variant}' for kind in ('pac','radar','coastal','depot','strike') for variant in range(3)}
FORTIFICATIONS={'fort_launcher','fort_coastal','fort_sensor','fort_ciws'}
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

@functools.lru_cache(maxsize=1)
def production_fortifications():
    """Compile actual production geometry; do not regenerate files under test."""
    spec=importlib.util.spec_from_file_location('campaign_fort_export', ROOT/'tools/ai/build_campaign_fortifications.py')
    module=importlib.util.module_from_spec(spec);spec.loader.exec_module(module)
    javac,java=module.java_tools();expected={}
    with tempfile.TemporaryDirectory(prefix='campaign-fort-check-') as folder:
        path=Path(folder);(path/'FortExport.java').write_text(module.JAVA)
        subprocess.run([javac,'-encoding','UTF-8','-d',folder,str(module.SOURCE),str(path/'FortExport.java')],check=True)
        for id,extent,pad,sensor in module.SPECS:
            text=subprocess.check_output([java,'-cp',folder,'FortExport',str(extent),str(pad),str(sensor).lower()],text=True)
            cells=[tuple(map(int,line.split(','))) for line in text.splitlines()]
            expected[id]=(extent,pad,sensor,cells,module.PALETTE)
    return expected


def validate_fortification(p,doc,cells):
    expected=production_fortifications()
    assert p.stem in expected,(p.name,'unknown fortification')
    extent,pad,sensor,raw,palette=expected[p.stem]
    radius=max(max(abs(x),abs(z)) for x,y,z,material in raw)
    assert doc['size']==[2*radius+1,2 if sensor else 3,2*radius+1],(p.name,'fort bounds')
    assert doc['anchor']==[radius,0,radius] and doc['entrance']==[radius,0,0],(p.name,'fort anchor')
    assert doc['extent']==extent and doc['padRadius']==pad and doc['sensor']==sensor,(p.name,'production footprint mismatch')
    assert doc['palette']==palette,(p.name,'runtime palette mismatch')
    authored={(x-radius,y,z-radius):state for (x,y,z),state in cells.items()}
    production={(x,y,z):palette[material] for x,y,z,material in raw}
    assert authored==production,(p.name,'geometry differs from real Java fortificationCells')
    for (x,y,z),state in authored.items():
        assert state!='minecraft:air' and 0<=y<=(1 if sensor else 2),(p.name,'air write or high wall')
        assert z>=0,(p.name,'front half-plane blocked')
        assert max(abs(x),abs(z))>=extent+4,(p.name,'weapon movement clearance')
        assert abs(x)>1,(p.name,'three-block rear service route blocked')
        if sensor:assert z<=min(5,radius//2),(p.name,'sensor wrongly enclosed')
    return {'id':p.stem,'type':'fortification','size':doc['size'],'blocks':len(cells),
            'production_cells_checked':True,'sha256':hashlib.sha256(p.read_bytes()).hexdigest()}

def validate(folder,vanilla=None):
    rows=[]
    assert REQUIRED | COMPOUNDS | FORTIFICATIONS <= {p.stem for p in folder.glob('*.json')},'missing building/compound types'
    for p in sorted(folder.glob('*.json')):
        doc=json.loads(p.read_text());assert doc['schema']==1
        compound=p.stem in COMPOUNDS
        fortification=doc.get('type')=='fortification'
        assert fortification==p.stem.startswith('fort_'),(p.name,'fortification type marker')
        limit=45 if compound else 25
        w,h,d=doc['size'];assert 3<=w<=limit and 3<=d<=limit and 2<=h<=24,(p.name,'bounds')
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
        if fortification:
            rows.append(validate_fortification(p,doc,cells));continue
        ex,ey,ez=doc['entrance'];assert 0<=ex<w and ey==0 and ez==0,(p.name,'entrance contract')
        def clear(x,z):
            return (not compound or not passable(cells.get((x,0,z),'minecraft:air'))) and all(passable(cells.get((x,y,z),'minecraft:air')) for y in (1,2))
        assert clear(ex,ez),(p.name,'blocked entrance')
        # A walkable route must lead from the front toward interior, rather than an inaccessible facade.
        seen={(ex,ez)};todo=collections.deque(seen)
        while todo:
            x,z=todo.popleft()
            for a,b in ((x+1,z),(x-1,z),(x,z+1),(x,z-1)):
                if 0<=a<w and 0<=b<d and (a,b) not in seen and clear(a,b):seen.add((a,b));todo.append((a,b))
        interior=[(x,z) for x,z in seen if 0<x<w-1 and 0<z<d-1]
        assert interior,(p.name,'no accessible interior')
        assert any(y>=4 and not passable(s) for (x,y,z),s in cells.items()),(p.name,'missing roof or tower')
        if compound:
            buildings=doc['buildings']
            assert len(buildings)==5 and sum(b['id']=='checkpoint' for b in buildings)==1,(p.name,'four operational buildings and one gatehouse')
            # Every named room needs a real reachable doorway, not just an empty courtyard behind a gate.
            for b in buildings:
                bx,by,bz=b['entrance'];assert by==0 and (bx,bz) in seen,(p.name,b['id'],'unreachable door')
                x0,z0,x1,z1=b['bounds'];assert 0<x0<=x1<w-1 and 0<z0<=z1<d-1,(p.name,b['id'],'footprint outside fence')
            adjacency={i:set() for i in range(len(buildings))}
            for i,a in enumerate(buildings):
                x0,z0,x1,z1=a['bounds']
                for j,b in enumerate(buildings[:i]):
                    u0,v0,u1,v1=b['bounds']
                    assert x1<u0 or u1<x0 or z1<v0 or v1<z0,(p.name,'overlapping buildings',a['id'],b['id'])
                    gapx=max(0,u0-x1-1,x0-u1-1);gapz=max(0,v0-z1-1,z0-v1-1)
                    if max(gapx,gapz)<=4:adjacency[i].add(j);adjacency[j].add(i)
            cluster={0};pending=[0]
            while pending:
                for n in adjacency[pending.pop()]-cluster:cluster.add(n);pending.append(n)
            assert len(cluster)==len(buildings),(p.name,'buildings are scattered beyond four-block alleys')
            gate={x for x in range(w) if clear(x,0)}
            assert gate==set(range(ex-3,ex+4)),(p.name,'single seven-block gate')
            assert all(not clear(x,d-1) for x in range(w)),(p.name,'open rear perimeter')
            assert all(not clear(x,z) for x in (0,w-1) for z in range(d)),(p.name,'open side perimeter')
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
    print('PASS',len(rows),'resources; vanilla states; 15 compact compounds and 4 exact production fortifications')

if __name__=='__main__':main()
