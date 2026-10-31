#!/usr/bin/env python3
"""Validate buildable node resources against vanilla blockstate definitions and usable entrances.
Optional --vanilla-jar points to the official 1.20.1 client jar; no Minecraft assets are copied into the repository.
"""
import argparse, collections, functools, hashlib, importlib.util, json, re, shutil, subprocess, tempfile, zipfile
from pathlib import Path

ROOT=Path(__file__).resolve().parents[2]
REQUIRED={'command_house','barracks','workshop','supply_shed','watchtower','aid_station','checkpoint','radar_hut','mess_hall'}
COMPOUNDS={f'compound_{kind}_{variant}' for kind in ('pac','radar','coastal','depot','strike') for variant in range(3)}
FORTIFICATIONS={'fort_launcher','fort_coastal','fort_sensor','fort_ciws'}
CLUSTERS={'command_l','command_compact','barracks_long','barracks_short','garage_twin','repair_canopy',
          'supply_bunker','supply_store','signals_room','mess_kitchen','aid_post','sentry'}
FORBIDDEN={'chest','trapped_chest','barrel','hopper','dispenser','dropper','furnace','blast_furnace','smoker',
           'brewing_stand','spawner','end_portal','end_gateway','command_block','structure_block','jigsaw','beacon',
           'bedrock','barrier','lava','water','tnt','respawn_anchor','ender_chest','jukebox','lectern',
           'chiseled_bookshelf','decorated_pot','campfire','soul_campfire','suspicious_sand','suspicious_gravel'}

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


def validate_cluster(p,doc,cells):
    """Walk the actual floor/door/ladder geometry, including the upper command room."""
    w,h,d=doc['size']
    assert p.stem in CLUSTERS,(p.name,'unknown cluster module')
    assert doc['role'] in {'command','barracks','workshop','supply','signals','service','checkpoint'},(p.name,'role')
    assert len(doc['tags'])>=2 and len(set(doc['tags']))==len(doc['tags']),(p.name,'style tags')
    assert doc['roofStyle'] in doc['tags'],(p.name,'roof style missing from tags')
    assert max(w,d)<=20 and (min(w,d)>=9 or p.stem=='sentry'),(p.name,'small individual module dimensions')
    assert not any(k in doc for k in ('buildings','anchor','inventory','loot','blockEntities')),(p.name,'not an independent inventory-free building')
    ex,ey,ez=doc['entrance']
    assert 0<=ex<w and ey==0 and ez==0,(p.name,'entrance contract')
    state=lambda x,y,z:cells.get((x,y,z),'minecraft:air')
    ladder=lambda x,y,z:state(x,y,z).split('[',1)[0]=='minecraft:ladder'
    def clear(x,y,z):
        return (0<=x<w and 1<=y<h-1 and 0<=z<d and
                passable(state(x,y,z)) and passable(state(x,y+1,z)) and
                (not passable(state(x,y-1,z)) or ladder(x,y,z)))
    assert clear(ex,ey+1,ez),(p.name,'blocked entrance or missing floor')
    seen={(ex,ey+1,ez)};todo=collections.deque(seen)
    while todo:
        x,y,z=todo.popleft()
        neighbours=[(x+1,y,z),(x-1,y,z),(x,y,z+1),(x,y,z-1)]
        if ladder(x,y,z) or ladder(x,y-1,z):
            neighbours.extend((x,y+dy,z) for dy in (-1,1))
        for pos in neighbours:
            if pos not in seen and clear(*pos):seen.add(pos);todo.append(pos)
    assert doc['walkTargets'] and doc['doorways'],(p.name,'missing explicit interior/door targets')
    for target in doc['walkTargets']+doc['doorways']:
        x,y,z=target
        assert (x,y+1,z) in seen,(p.name,'unreachable interior/door',target)
    # Door halves must be complete; treating any door as traversable must not hide
    # broken placement states that Minecraft would remove during neighbour updates.
    for (x,y,z),s in cells.items():
        if s.split('[',1)[0].endswith('_door'):
            props=dict(item.split('=') for item in s.split('[',1)[1][:-1].split(','))
            half=props['half'];assert half in ('lower','upper'),(p.name,'door half')
            other_y=y+(1 if half=='lower' else -1)
            expected=s.replace('half='+half,'half='+('upper' if half=='lower' else 'lower'))
            assert state(x,other_y,z)==expected,(p.name,'unpaired door',x,y,z)
            if half=='lower':
                assert not passable(state(x,y-1,z)),(p.name,'door has no support')
        if ladder(x,y,z):
            facing=re.search(r'facing=(north|east|south|west)',s).group(1)
            dx,dz={'north':(0,1),'east':(-1,0),'south':(0,-1),'west':(1,0)}[facing]
            assert not passable(state(x+dx,y,z+dz)),(p.name,'unsupported ladder',x,y,z)
    interior=[pos for pos in seen if 0<pos[0]<w-1 and 1<pos[2]<d-1]
    assert len(interior)>=6,(p.name,'insufficient accessible interior')
    assert any(y>=4 and not passable(s) for (x,y,z),s in cells.items()),(p.name,'missing roof')
    for x,floor,z,upper in doc.get('verticalAccess',[]):
        assert (x,floor+1,z) in seen and (x,upper+1,z) in seen,(p.name,'upper floor inaccessible')
    occupied=[(x,y,z) for (x,y,z),s in cells.items() if not passable(s)]
    return {'id':'clusters/'+p.stem,'type':'cluster_module','role':doc['role'],'tags':doc['tags'],
            'size':doc['size'],'entrance':doc['entrance'],'blocks':len(cells),
            'solid_blocks':len(occupied),'accessible_interior_columns':len(interior),
            'walk_targets_checked':len(doc['walkTargets']),'sha256':hashlib.sha256(p.read_bytes()).hexdigest()}

def validate(folder,vanilla=None):
    rows=[]
    assert REQUIRED | COMPOUNDS | FORTIFICATIONS <= {p.stem for p in folder.glob('*.json')},'missing building/compound types'
    assert CLUSTERS=={p.stem for p in (folder/'clusters').glob('*.json')},'missing/extra cluster modules'
    for p in sorted(folder.glob('*.json'))+sorted((folder/'clusters').glob('*.json')):
        doc=json.loads(p.read_text());assert doc['schema']==1
        compound=p.stem in COMPOUNDS
        fortification=doc.get('type')=='fortification'
        cluster=p.parent.name=='clusters'
        assert (doc.get('type')=='cluster_module')==cluster,(p.name,'cluster type marker')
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
        if cluster:
            rows.append(validate_cluster(p,doc,cells));continue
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
    clusters=[r for r in rows if r.get('type')=='cluster_module']
    assert len({tuple(r['size']) for r in clusters})>=9,'cluster geometry lacks size variation'
    for role in ('command','barracks','workshop','supply','service'):
        areas=[r['size'][0]*r['size'][2] for r in clusters if r['role']==role]
        assert len(areas)==2 and max(areas)>=1.4*min(areas),(role,'variants do not have meaningful volume differences')
    return rows


def negative_checks(folder,vanilla=None):
    """Corrupt copies only; every case must fail on a geometry/state invariant."""
    cases=[]
    def change_cell(doc,pos,state):
        if state not in doc['palette']:doc['palette'].append(state)
        index=doc['palette'].index(state)
        doc['blocks']=[b for b in doc['blocks'] if b[:3]!=list(pos)]+[[*pos,index]]
    def mutate(name,resource,change):
        cases.append((name,resource,change))
    mutate('closed_compound_gate','compound_pac_0',lambda d:change_cell(d,(d['entrance'][0],1,0),'minecraft:stone'))
    mutate('open_compound_perimeter','compound_pac_0',lambda d:[change_cell(d,(0,y,10),'minecraft:air') for y in (1,2)])
    mutate('oversized_compound','compound_pac_0',lambda d:d['size'].__setitem__(0,46))
    mutate('fort_front_intrusion','fort_launcher',lambda d:change_cell(d,(d['anchor'][0],1,0),'minecraft:coarse_dirt'))
    mutate('fort_missing_cell','fort_sensor',lambda d:d['blocks'].pop())
    mutate('fort_wrong_anchor','fort_coastal',lambda d:d['anchor'].__setitem__(0,d['anchor'][0]+1))
    mutate('fort_wrong_palette','fort_ciws',lambda d:d['palette'].__setitem__(0,'minecraft:stone'))
    mutate('fort_high_wall','fort_launcher',lambda d:change_cell(d,(0,2,d['anchor'][2]),'minecraft:light_gray_concrete'))
    mutate('cluster_blocked_door','clusters/barracks_long',lambda d:change_cell(d,(4,1,1),'minecraft:stone'))
    mutate('cluster_unpaired_door','clusters/sentry',lambda d:change_cell(d,(3,2,1),'minecraft:air'))
    mutate('cluster_missing_floor','clusters/supply_store',lambda d:change_cell(d,(4,0,0),'minecraft:air'))
    mutate('cluster_disconnected_room','clusters/command_l',lambda d:[change_cell(d,(8,y,z),'minecraft:stone') for y in (1,2,3) for z in range(8,14)])
    mutate('cluster_broken_upper_access','clusters/command_l',lambda d:change_cell(d,(7,5,9),'minecraft:stone'))
    mutate('cluster_inventory','clusters/aid_post',lambda d:change_cell(d,(1,1,3),'minecraft:barrel'))
    mutate('cluster_oversized','clusters/garage_twin',lambda d:d['size'].__setitem__(0,21))
    mutate('cluster_missing_style','clusters/repair_canopy',lambda d:d['tags'].clear())
    if vanilla:
        mutate('cluster_invalid_material_state','clusters/barracks_short',lambda d:change_cell(d,(2,3,3),'minecraft:stone_slab[type=invalid]'))
    killed=[]
    with tempfile.TemporaryDirectory(prefix='campaign-resource-negatives-') as directory:
        target=Path(directory)/'structures';shutil.copytree(folder,target)
        for name,resource,change in cases:
            path=target/(resource+'.json');original=path.read_bytes();doc=json.loads(original)
            change(doc);path.write_text(json.dumps(doc))
            try:
                validate(target,vanilla)
            except (AssertionError,KeyError):
                killed.append(name)
            else:
                raise AssertionError('resource corruption survived: '+name)
            finally:
                path.write_bytes(original)
    return killed

def main():
    ap=argparse.ArgumentParser();ap.add_argument('--vanilla-jar',type=Path);ap.add_argument('--report',type=Path);ap.add_argument('--negative-checks',action='store_true');args=ap.parse_args()
    with zipfile.ZipFile(args.vanilla_jar) if args.vanilla_jar else __import__('contextlib').nullcontext() as vanilla:
        rows=validate(ROOT/'src/main/resources/data/radaraddon/campaign_structures',vanilla)
        negative=negative_checks(ROOT/'src/main/resources/data/radaraddon/campaign_structures',vanilla) if args.negative_checks else []
    result={'buildings':rows,'vanilla_properties_checked':bool(args.vanilla_jar),'scope':'resource and entrance validation, not Minecraft execution'}
    if args.negative_checks:result['corruptions_rejected']=negative
    if args.report:args.report.parent.mkdir(parents=True,exist_ok=True);args.report.write_text(json.dumps(result,ensure_ascii=False,indent=2)+'\n')
    print('PASS',len(rows),'resources; 12 independent cluster modules, historical 15 compounds and 4 exact production fortifications;',len(negative),'corruptions rejected; vanilla properties checked:',bool(args.vanilla_jar))

if __name__=='__main__':main()
