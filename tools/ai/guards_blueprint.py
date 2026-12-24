"""Pack Guards combat hulls, keeping their controllers inside the fixed body.

Original VMod files are immutable. Only the explicitly listed interior armour
cells are replaced; the N90M drive core is exchanged with an interior cell so
that the original super-glue cannot take it into the moving turret. Two narrow
N90M glue bridges join the mount's bearing anchor to the original turret shell.
The original rear glue box is clipped at the deck so its four hull cells stay
fixed when the now-connected shell is assembled.
"""
import copy
import hashlib
import json
import struct
import sys
from pathlib import Path

from truck_blueprint import ROOT, taov_root, _t72_manager_tag
from vmod_contraptions import read_vschem
from jar_ai_blueprint import read_nbt, write_nbt

FIXTURES = Path(__file__).parent / 'fixtures/guards'
DATA = ROOT / 'src/main/resources/data/radaraddon'
HULL = 'railways:light_gray_flat_riveted_locometal'
CORE = 'radaraddon:ground_ai_core'
# Original VMod coordinates. These cells lie below the roof and outside every
# turret glue region; no weapon, wheel, mount or companion is replaced.
SLOTS = {'n90m': ((0,-1,0),(1,-1,0)), 'z90m': ((-1,-1,0),(0,-1,0))}
CORE_CELLS = {'n90m': (3,-1,0), 'z90m': (3,0,0)}
MOUNTS = {'n90m': (2,-2,0), 'z90m': (1,1,0)}
# CBC's tel is its mount. RCWS tel is the body floor below the station;
# GroundTankBuild uses gv.mount for the weapon and gv.tel for drop clearance.
ANCHORS = {'n90m': (2,-2,0), 'z90m': (1,-1,0)}
KINDS = {'n90m': 'cbc', 'z90m': 'rcws'}
ELEVATION = {'n90m': (-5.,25.), 'z90m': (-60.,60.)}
# TAOV 0.7.21 assembles a single-mount companion from mount + facing, not
# companion + facing. Like the working T72, that bearing anchor needs a glued
# path into the shell. N90M's original eight boxes do not connect its mount + UP
# cell, so Create previously captured that one armour block and left the shell.
# Half-open AABBs, in original VMod coordinates: anchor -> side floor -> shell.
# Keep the two joins separate: neither includes the CBC gun at (2,0,0), any
# controller, the mount, the companion, or the surrounding fixed hull.
TURRET_BRIDGES = {'n90m': ((2,-1,0,3,0,2), (2,-1,1,3,1,2)), 'z90m': ()}
# The original rear box reaches one layer into the hull at x=5, z=-2..1.
# Keep its complete upper shell region; only exclude those four deck cells.
# Match the original full bounds rather than relying on entity order.
TURRET_GLUE_TRIMS = {'n90m': {(5,-1,-2,6,2,2): (5,0,-2,6,2,2)}, 'z90m': {}}


# The N-54 carries the same mount and bearing anchor. Its original core is already below the turret.
for table in (SLOTS,MOUNTS,ANCHORS,KINDS,ELEVATION,TURRET_BRIDGES):
    table['n54']=table['n90m']
CORE_CELLS['n54']=(3,-1,0)
TURRET_GLUE_TRIMS['n54']={}


SLOTS['n1000']=((0,-3,0),(1,-3,0))
CORE_CELLS['n1000']=(-3,-3,0)
MOUNTS['n1000']=ANCHORS['n1000']=(-5,0,-2)
KINDS['n1000']='cbc'
ELEVATION['n1000']=(-5.,25.)
# Exclude the fixed row of mount controllers and companion beneath the rotating shell.
TURRET_GLUE_TRIMS['n1000']={(-5,0,-3,-4,2,3):(-5,1,-3,-4,2,3)}
TURRET_BRIDGES['n1000']=()


def ints(values):
    return 9, (3, list(values))


def dbl(raw):
    return struct.unpack('>d', raw)[0]


def generate(model, source):
    raw = (FIXTURES / source['file']).read_bytes()
    assert hashlib.sha256(raw).hexdigest() == source['sha256']
    v = read_vschem(raw)
    assert len(v['gridData'][1]) == 1
    entries = next(iter(v['gridData'][1].values()))[1][1]
    palette = v['blockPalette'][1][1]
    extra = v['extraBlockData'][1][1]
    coords = [tuple(b[k][1] for k in 'xyz') for b in entries]
    assert len(set(coords)) == len(entries)
    lo = tuple(map(min, zip(*coords)))
    hi = tuple(map(max, zip(*coords)))
    center, manager = SLOTS[model]
    by_pos = dict(zip(coords, entries))
    if model=='n1000':
        # Guard against silently using N90M's opposite forward vector or shorter barrel.
        def block(pos):
            return palette[by_pos[pos]['pid'][1]]
        assert block(CORE_CELLS[model])['Properties'][1]['facing'][1]=='east'
        assert block(MOUNTS[model])['Name'][1]=='createbigcannons:cannon_mount'
        assert block((-5,2,-2))['Name'][1].endswith('quickfiring_breech')
        assert all('cannon_' in block((x,2,-2))['Name'][1] for x in range(-4,17))
    original_core = next(p for p,b in by_pos.items() if palette[b['pid'][1]]['Name'][1]==CORE)
    core_pos = CORE_CELLS[model]
    core_cell = by_pos[original_core]
    core_state = palette[core_cell['pid'][1]]
    assert core_cell['edi'][1]>=0
    core_tag = copy.deepcopy(extra[core_cell['edi'][1]])
    replacements = [center, manager] + ([core_pos] if core_pos!=original_core else [])
    for pos in replacements:
        cell = by_pos[pos]
        assert palette[cell['pid'][1]]['Name'][1]==HULL and cell['edi'][1]<0, pos
    hull_state = palette[by_pos[center]['pid'][1]]
    def offset(pos):
        return tuple(a-b for a,b in zip(pos,lo))
    def inside(pos):
        return all(l <= p <= h for l,p,h in zip(lo,pos,hi))
    assert len({center,manager,core_pos})==3
    assert all(inside(x) for x in (center,manager,core_pos))
    states, blocks, cores, origins = [], [], [], set()
    def add(pos, state, tag):
        if state not in states:
            states.append(state)
        entry = {'pos':ints(offset(pos)), 'state':(3,states.index(state))}
        if tag is not None:
            entry['nbt'] = (10,tag)
        blocks.append(entry)
    for cell,pos in zip(entries,coords):
        state = palette[cell['pid'][1]]
        i = cell['edi'][1]
        tag = copy.deepcopy(extra[i]) if i>=0 else None
        if tag is not None:
            if all(k in tag for k in 'xyz'):
                origins.add(tuple(tag[k][1]-pos[j] for j,k in enumerate('xyz')))
        if pos in (center,manager):
            continue
        if pos==core_pos:
            state,tag = core_state,copy.deepcopy(core_tag)
            tag['DriveModel'] = (8,model)
        elif pos==original_core:
            state,tag = hull_state,None
        if tag is not None:
            for k in ('x','y','z','KineticPos','Source','Network'):
                tag.pop(k,None)
            if model=='n1000' and state['Name'][1]=='taov_core:cannon_companion':
                assert pos==(-5,0,-1)
                mounts={'count':(4,4)}
                for j,dz in enumerate((-1,-2,2,3)):
                    mount=(pos[0],pos[1],pos[2]+dz)
                    assert block(mount)['Name'][1]=='createbigcannons:cannon_mount'
                    assert block((mount[0],2,mount[2]))['Name'][1].endswith('quickfiring_breech')
                    mounts['element_'+str(j)]=(10,{'value':(4,(dz & 0x3ffffff)<<12)})
                tag['saveloads'][1]['mount_pos']=(10,mounts)
            if model=='n1000' and state['Name'][1].startswith('radaraddon:track_giant_'):
                # Let the new ship reconstruct the belt in its own shipyard.
                for k in ('GiantSprocket','GiantMaster','Giant','GiantDmg','GiantWhy','GiantFront','Speed'):
                    tag.pop(k,None)
        if state['Name'][1]==CORE:
            cores.append(offset(pos))
        if state['Name'][1]=='radaraddon:aps_type_2_green':
            assert tag is not None
            rounds = tag['Items'][1][1]
            assert len(rounds)==1 and rounds[0]['id'][1]=='radaraddon:ap_sammo' and rounds[0]['Count'][1]==4
            tag['aps_sealed'] = (1,1)
            tag['aps_sealed_remaining'] = (3,4)
        add(pos,state,tag)
    assert len(cores)==len(origins)==1
    origin = origins.pop()
    for pos,key,tag in [(center,'ai_schematic',{'id':(8,'vscontrolcraft:ai_schematic'),
            'saveloads':(10,{'name':(10,{'value':(8,model)}),'namespace':(10,{'value':(8,'radaraddon')})})}),
            (manager,'ai_manager',_t72_manager_tag())]:
        add(pos,{'Name':(8,'taov_core:'+key),'Properties':(10,{'facing':(8,'west')})},tag)

    # Create saves From/To relative to Pos (bottom center); convert to local
    # block coordinates, never copy the original UUID or absolute position.
    boxes = []
    for group in v['entityData'][1].values():
        for entry in group[1][1]:
            entity = entry['entity'][1]
            if model=='n1000' and entity['id'][1] in ('minecraft:wandering_trader','minecraft:trader_llama'):
                continue
            assert entity['id'][1]=='create:super_glue'
            local = [dbl(x)-o for x,o in zip(entity['Pos'][1][1],origin)]
            bounds = [a+dbl(x) for k in ('From','To') for a,x in zip(local,entity[k][1][1])]
            assert len(bounds)==6 and all(x==round(x) for x in bounds)
            bounds = list(map(int,bounds))
            assert all(bounds[i]<bounds[i+3] for i in range(3))
            assert inside(bounds[:3]) and inside([x-1 for x in bounds[3:]])
            boxes.append(bounds)
    assert len(boxes)==source['entities']
    for original,trimmed in TURRET_GLUE_TRIMS[model].items():
        assert boxes.count(list(original))==1, ('Expected source glue box changed',original)
        assert all(original[i]<=trimmed[i]<trimmed[i+3]<=original[i+3] for i in range(3))
        boxes[boxes.index(list(original))] = list(trimmed)
    for bridge in TURRET_BRIDGES[model]:
        assert inside(bridge[:3]) and inside([x-1 for x in bridge[3:]])
        boxes.append(list(bridge))
    # A controller glued to the turret disappears from the hull on assembly.
    for pos in (center,manager,core_pos):
        assert all(not all(b[i]<=pos[i]<b[i+3] for i in range(3)) for b in boxes), pos
    if model=='n1000':
        assert all(b[1]>=1 for b in boxes)
        # CBC removes the four bores first. Check Create glue adjacency for the shell left behind.
        shell={p for p in coords if p[1]>=1 and not block(p)['Name'][1].startswith('createbigcannons:')}
        anchor=(-5,1,-1)
        seen={anchor}
        stack=[anchor]
        while stack:
            point=stack.pop()
            for i in range(3):
                for d in (-1,1):
                    q=list(point)
                    q[i]+=d
                    q=tuple(q)
                    if q not in shell or q in seen: continue
                    if any(all(b[k]<=r[k]<b[k+3] for k in range(3) for r in (point,q)) for b in boxes):
                        stack.append(q)
                        seen.add(q)
        assert anchor in shell and not any(block(p)['Name'][1]=='radaraddon:beam_pd' for p in seen)
        print('Turret shell',len(seen),'cells, unglued above deck',len(shell-seen))
        assert len(seen)>300
    assert len(blocks)==len(entries), 'Only exchange existing interior cells'
    anchor = offset(ANCHORS[model])
    root = {'DataVersion':(3,3465),'palette':(9,(10,states)),'blocks':(9,(10,blocks)),
            'size':ints(h-l+1 for h,l in zip(hi,lo)),
            'gv':(10,{'version':(3,1),'kind':(8,KINDS[model]),'core':ints(cores[0]),
            'mount':ints(offset(MOUNTS[model])),'tel':ints(anchor),'profileStep':(3,5),
            'elevMin':(5,struct.pack('>f',ELEVATION[model][0])),
            'elevMax':(5,struct.pack('>f',ELEVATION[model][1])),
            'glue':(9,(9,[ints((*offset(b[:3]),*offset([i-1 for i in b[3:]])))[1] for b in boxes])),
            'comAll':(9,(5,[struct.pack('>f',x) for x in (0.,(hi[1]-lo[1]+1)/2.,0.)]))})}
    taov = taov_root(root,model)
    glue = taov['schematicsContent'][1]['super_glue'][1]
    glue['count'] = (4,len(boxes))
    keys = ['minX','minY','minZ','maxX','maxY','maxZ']
    for i,b in enumerate(boxes):
        glue['element_'+str(i)] = (10,{k:(6,struct.pack('>d',b[j]-center[j%3])) for j,k in enumerate(keys)})
    print(model,len(entries),'original blocks,',len(blocks),'packed,',len(boxes),'glue regions')
    return root,taov


if __name__=='__main__':
    if '--n1000' in sys.argv:
        src = Path(sys.argv[sys.argv.index('--n1000')+1]).resolve()
        manifest = {'vehicles':{'N1000':{'file':src,'entities':10,
            'sha256':'a0fc5a3312ffd1d6b25bfde108e07855bf0582a8748982c3550c6b896ed23477'}}}
    else:
        manifest = json.loads((FIXTURES/'manifest.json').read_text('utf8'))
        manifest['vehicles'].update(json.loads((FIXTURES.parent/'motorized/manifest.json').read_text('utf8'))['vehicles'])
    for name,source in manifest['vehicles'].items():
        if '--motor-only' in sys.argv and name!='N54':continue
        model = name.lower()
        root,taov = generate(model,source)
        if model=='n1000':
            blocks=root['blocks'][1][1]
            states=root['palette'][1][1]
            def of_type(name):
                return [e for e in blocks if states[e['state'][1]]['Name'][1]==name]
            assert len(blocks)==2824 and root['size']==ints((34,10,20))
            assert len(of_type('radaraddon:beam_pd'))==2
            assert all(e['nbt'][1]['PdMode'][1]==0 for e in of_type('radaraddon:beam_pd'))
            assert len(of_type('createbigcannons:cannon_mount'))==5
            assert len(of_type('radaraddon:track_giant_road'))==320
            assert of_type(CORE)[0]['nbt'][1]['DriveModel'][1]==model
            assert all(len(of_type('taov_core:'+k))==1 for k in ('ai_schematic','ai_manager'))
            assert all('GiantSprocket' not in b.get('nbt',(10,{}))[1] for b in blocks)
        for path,data in [(DATA/f'ground_blueprints/{model}.nbt',root),
                          (DATA/f'ai_schematics/radaraddon-{model}.nbt',taov)]:
            if '--check' not in sys.argv:
                path.write_bytes(write_nbt('',data))
            assert read_nbt(path.read_bytes())[1]==data,path
        desc=DATA/f'ai_vehicles/{model}_test.json'
        template=json.loads((DATA/'ai_vehicles/ifv8_test.json').read_text('utf8'))
        template[0]['name']=model
        assert template[0]['weight']==0
        if '--check' not in sys.argv:
            desc.write_bytes((json.dumps(template,separators=(',',':'))+'\n').encode())
        assert json.loads(desc.read_text('utf8'))==template
        index=DATA/'ai_schematics/index.txt'
        key=f'radaraddon-{model}.nbt'
        if '--check' not in sys.argv and key not in index.read_text().splitlines():
            index.write_bytes(index.read_bytes().rstrip()+b'\n'+key.encode()+b'\n')
        assert index.read_text().splitlines().count(key)==1
