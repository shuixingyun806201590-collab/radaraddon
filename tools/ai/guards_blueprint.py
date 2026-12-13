"""Pack the two Guards VMod hulls for TAOV and the movement-only GV driver."""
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
# Two free cells on the original hull; never replace an existing player block.
SLOTS = {'n90m': ((-2,0,-1),(-2,0,1)), 'z90m': ((3,1,0),(4,1,0))}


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
    def offset(pos):
        return tuple(a-b for a,b in zip(pos,lo))
    def inside(pos):
        return all(l <= p <= h for l,p,h in zip(lo,pos,hi))
    assert all(inside(x) and x not in coords for x in (center, manager))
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
            for k in ('x','y','z','KineticPos','Source','Network'):
                tag.pop(k,None)
        if state['Name'][1]=='radaraddon:ground_ai_core':
            cores.append(offset(pos))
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
            assert entity['id'][1]=='create:super_glue'
            local = [dbl(x)-o for x,o in zip(entity['Pos'][1][1],origin)]
            bounds = [a+dbl(x) for k in ('From','To') for a,x in zip(local,entity[k][1][1])]
            assert len(bounds)==6 and all(x==round(x) for x in bounds)
            bounds = list(map(int,bounds))
            assert all(bounds[i]<bounds[i+3] for i in range(3))
            assert inside(bounds[:3]) and inside([x-1 for x in bounds[3:]])
            boxes.append(bounds)
    assert len(boxes)==source['entities']
    anchor = tuple((h-l)//2 if i!=1 else 0 for i,(h,l) in enumerate(zip(hi,lo)))
    root = {'DataVersion':(3,3465),'palette':(9,(10,states)),'blocks':(9,(10,blocks)),
            'size':ints(h-l+1 for h,l in zip(hi,lo)),
            'gv':(10,{'version':(3,1),'kind':(8,'unarmed'),'core':ints(cores[0]),
            'mount':ints(cores[0]),'tel':ints(anchor),'profileStep':(3,5),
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
    manifest = json.loads((FIXTURES/'manifest.json').read_text('utf8'))
    for name,source in manifest['vehicles'].items():
        model = name.lower()
        root,taov = generate(model,source)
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
