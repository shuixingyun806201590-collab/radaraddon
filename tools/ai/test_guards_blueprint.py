"""Verify Guards resources against immutable VMod fixtures, without running packing.

Use --baseline-ref <git SHA> to run the same contract against older resources.
The placement/weapon expectations are independent of guards_blueprint constants.
"""
import argparse
import hashlib
import json
import struct
import subprocess
from pathlib import Path

from jar_ai_blueprint import read_nbt
from rotate_ai_blueprint import unpack
from vmod_contraptions import read_vschem, dbl

ROOT = Path(__file__).resolve().parents[2]
DATA = ROOT / 'src/main/resources/data/radaraddon'
FIXTURES = ROOT / 'tools/ai/fixtures/guards'
COORD_KEYS = ('x','y','z','KineticPos','Source','Network')
EXPECTED = {
    'n54': {'ai': ((0,-1,0),(1,-1,0)), 'core': (3,-1,0), 'old_core': (3,-1,0),
            'mount': (2,-2,0), 'tel': (2,-2,0), 'kind':'cbc', 'elevation':(-5.,25.),
            'glue_bridges': ((2,-1,0,3,0,2),(2,-1,1,3,1,2)), 'glue_trims':{},'old_ai':(),
            'weapons':{'createbigcannons:steel_quickfiring_breech':1,'radaraddon:heavymachinegunstandlow':1,
                       'radaraddon:track_heavy':20,'radaraddon:aps_type_2_green':0}},
    'n90m': {'ai': ((0,-1,0),(1,-1,0)), 'core': (3,-1,0), 'old_core': (5,-1,0),
             'mount': (2,-2,0), 'tel': (2,-2,0), 'kind': 'cbc', 'elevation': (-5.,25.),
             'glue_bridges': ((2,-1,0,3,0,2),(2,-1,1,3,1,2)),
             'glue_trims': {(5,-1,-2,6,2,2): (5,0,-2,6,2,2)},
             'old_ai': ((-2,0,-1),(-2,0,1)), 'weapons': {
                 'radaraddon:heavymachinegunstandlow': 1,
                 'radaraddon:weapon_station_type_1_green': 1,
                 'createbigcannons:steel_quickfiring_breech': 1}},
    'z90m': {'ai': ((-1,-1,0),(0,-1,0)), 'core': (3,0,0), 'old_core': (3,0,0),
             'mount': (1,1,0), 'tel': (1,-1,0), 'kind': 'rcws', 'elevation': (-60.,60.),
             'glue_bridges': (),
             'glue_trims': {},
             'old_ai': ((3,1,0),(4,1,0)), 'weapons': {
                 'radaraddon:heavycannonweaponstation': 1,
                 'radaraddon:ur77_launcher': 4}},
}


def read_bundle(path, baseline=None):
    if baseline:
        data = subprocess.run(['git','show',baseline+':'+path.relative_to(ROOT).as_posix()],
                              cwd=ROOT,check=True,capture_output=True).stdout
    else:
        data = path.read_bytes()
    return read_nbt(data)[1]


def without_coords(tag):
    if tag is None:
        return None
    return {k:v for k,v in tag.items() if k not in COORD_KEYS}


def manager_reference():
    c = read_bundle(DATA/'ai_schematics/default-T72.nbt')['schematicsContent'][1]
    pal, tags = c['offset_palette'][1],c['saved_be_tags'][1]
    for typ,block in c['block_data'][1].values():
        if typ==10 and pal[str(block['paletteId'][1])][1]['Name'][1]=='taov_core:ai_manager':
            return without_coords(tags['element_'+str(block['extraDataId'][1])][1])
    raise AssertionError('Reference TAOV manager missing')


def check(name, fixture, baseline=None):
    model = name.lower()
    expect = EXPECTED[model]
    raw = (FIXTURES/fixture['file']).read_bytes()
    assert hashlib.sha256(raw).hexdigest()==fixture['sha256'], 'Original fixture changed'
    source = read_vschem(raw)
    assert len(source['gridData'][1])==1
    original = next(iter(source['gridData'][1].values()))[1][1]
    palette,extra = source['blockPalette'][1][1],source['extraBlockData'][1][1]
    originals = {tuple(b[k][1] for k in 'xyz'):
                 (palette[b['pid'][1]],None if b['edi'][1]<0 else extra[b['edi'][1]]) for b in original}
    assert len(originals)==len(original)
    lo,hi = tuple(map(min,zip(*originals))),tuple(map(max,zip(*originals)))
    center,manager = expect['ai']
    taov = read_bundle(DATA/f'ai_schematics/radaraddon-{model}.nbt',baseline)
    assert taov['schematicsKey'][1]=={'namespace':(8,'radaraddon'),'name':(8,model)}
    c = taov['schematicsContent'][1]
    data,pal,tags = c['block_data'][1],c['offset_palette'][1],c['saved_be_tags'][1]
    cells = {}
    for i in range(data['size'][1]):
        b = data[str(i)][1]
        off = unpack(b['pos'][1])
        pos = tuple(off[j]+center[j] for j in range(3))
        assert pos not in cells
        state = pal[str(b['paletteId'][1])][1]
        extra_id = b['extraDataId'][1]
        tag = None if extra_id<0 else tags[f'element_{extra_id}'][1]
        if tag is not None:
            assert tuple(tag[a][1] for a in 'xyz')==off, ('TAOV BE coordinate',pos)
        cells[pos] = state,tag
    assert set(cells)==set(originals), 'Visible AI blocks must move inside the existing hull cells'
    assert all(p not in cells for p in expect['old_ai']), 'Old exposed controllers remain'

    # Every original position/state/tag is preserved except this fixed, narrow
    # exchange list and the additive combat/profile tags. No blanket allowance.
    for pos,(state,tag) in cells.items():
        if pos in (center,manager):
            assert originals[pos][0]['Name'][1]=='railways:light_gray_flat_riveted_locometal'
            assert originals[pos][1] is None
            key = 'ai_schematic' if pos==center else 'ai_manager'
            assert state=={'Name':(8,'taov_core:'+key),'Properties':(10,{'facing':(8,'west')})}
            expected_tag = ({'id':(8,'vscontrolcraft:ai_schematic'),
                'saveloads':(10,{'name':(10,{'value':(8,model)}),'namespace':(10,{'value':(8,'radaraddon')})})}
                if pos==center else manager_reference())
            assert without_coords(tag)==expected_tag, ('AI tag changed',pos)
            assert (pos[0],pos[1]+1,pos[2]) in originals, 'AI controller is exposed above the roof'
            continue
        expected_state,expected_tag = originals[pos]
        if pos==expect['core']:
            expected_state,expected_tag = originals[expect['old_core']]
            expected_tag = dict(without_coords(expected_tag),DriveModel=(8,model))
        elif pos==expect['old_core']:
            expected_state,expected_tag = originals[expect['core']]
        else:
            expected_tag = without_coords(expected_tag)
        if expected_state['Name'][1]=='radaraddon:aps_type_2_green':
            expected_tag = dict(expected_tag,aps_sealed=(1,1),aps_sealed_remaining=(3,4))
        assert state==expected_state, ('Unexpected changed block',pos)
        assert without_coords(tag)==expected_tag, ('Unexpected changed NBT',pos)

    def unique(block_id):
        found = [p for p,(s,_) in cells.items() if s['Name'][1]==block_id]
        assert len(found)==1, (block_id,found)
        return found[0]
    assert unique('taov_core:ai_schematic')==center
    assert unique('taov_core:ai_manager')==manager
    assert unique('radaraddon:ground_ai_core')==expect['core']
    assert cells[expect['core']][0]['Properties'][1]['facing']==(8,'west')
    if model!='n54':
        aps = cells[unique('radaraddon:aps_type_2_green')][1]
        unique('radaraddon:aps_basic_green')
        assert aps['Items']==(9,(10,[{'Slot':(1,0),'id':(8,'radaraddon:ap_sammo'),'Count':(1,4)}]))
    for block_id,count in expect['weapons'].items():
        assert sum(s['Name'][1]==block_id for s,_ in cells.values())==count, block_id

    glue = c['super_glue'][1]
    entities = [e for group in source['entityData'][1].values() for e in group[1][1]]
    assert fixture['entities']==len(entities)
    assert glue['count'][1]==len(entities)+len(expect['glue_bridges'])
    bounds = []
    trimmed_sources = set()
    for i,item in enumerate(entities):
        assert item['entity'][1]['id']==(8,'create:super_glue')
        box = glue[f'element_{i}'][1]
        original_bounds = []
        for side in ('From','To'):
            for j,axis in enumerate('xyz'):
                local = dbl(item['pos'+axis][1])+(0 if axis=='y' else .5)
                original_coord = local+dbl(item['entity'][1][side][1][1][j])
                original_bounds.append(original_coord)
        original_bounds = tuple(original_bounds)
        expected_bounds = expect['glue_trims'].get(original_bounds,original_bounds)
        if original_bounds in expect['glue_trims']:
            trimmed_sources.add(original_bounds)
        actual = [dbl(box[key][1])+center[j%3] for j,key in
                  enumerate(('minX','minY','minZ','maxX','maxY','maxZ'))]
        assert actual==list(expected_bounds), ('Source glue boundary differs',i,actual,expected_bounds)
        bounds.append(actual)
    assert trimmed_sources==set(expect['glue_trims']), 'Expected rear-hull glue trim missing'
    for i,bridge in enumerate(expect['glue_bridges'],len(entities)):
        box = glue[f'element_{i}'][1]
        actual = [dbl(box[key][1])+center[j%3] for j,key in
                  enumerate(('minX','minY','minZ','maxX','maxY','maxZ'))]
        assert actual==list(bridge), ('Bearing anchor bridge differs',i,actual)
        bounds.append(actual)
    for pos in (center,manager,expect['core']):
        assert all(not all(b[j]<=pos[j]<b[j+3] for j in range(3)) for b in bounds), ('Controller joins moving turret',pos)

    # The direct ground-spawn copy must describe the exact same hull, with its
    # own local coordinates rather than stale TAOV offsets or the source shipyard.
    ground = read_bundle(DATA/f'ground_blueprints/{model}.nbt',baseline)
    assert ground['size'][1][1]==[hi[j]-lo[j]+1 for j in range(3)]
    ground_cells = {}
    for b in ground['blocks'][1][1]:
        pos = tuple(b['pos'][1][1][j]+lo[j] for j in range(3))
        assert pos not in ground_cells
        state = ground['palette'][1][1][b['state'][1]]
        tag = b['nbt'][1] if 'nbt' in b else None
        if tag is not None:
            assert all(k not in tag for k in COORD_KEYS)
        ground_cells[pos] = state,tag
    assert ground_cells=={p:(s,without_coords(t)) for p,(s,t) in cells.items()}
    gv = ground['gv'][1]
    assert gv['kind']==(8,expect['kind'])
    for key in ('core','mount','tel'):
        assert gv[key][1][1]==[expect[key][j]-lo[j] for j in range(3)], key
    assert gv['tel'][1][1][1]==0, 'Drop anchor must stay at hull floor'
    assert tuple(struct.unpack('>f',gv[k][1])[0] for k in ('elevMin','elevMax'))==expect['elevation']
    boxes = gv['glue'][1][1]
    assert len(boxes)==len(bounds)
    for (_,box),src in zip(boxes,bounds):
        assert box==[int(src[j])-lo[j%3]-(1 if j>=3 else 0) for j in range(6)]
    print(f'{name}: {len(cells)} body cells; hidden controllers; core retained on hull; '
          f'{len(entities)} source glue regions ({len(expect["glue_trims"])} hull trim) '
          f'+ {len(expect["glue_bridges"])} bearing joins; '
          f'weapons/NBT preserved; {expect["kind"]} metadata PASS')


if __name__=='__main__':
    ap = argparse.ArgumentParser()
    ap.add_argument('--baseline-ref')
    args = ap.parse_args()
    for name,fixture in json.loads((FIXTURES/'manifest.json').read_text('utf8'))['vehicles'].items():
        check(name,fixture,args.baseline_ref)
    if not args.baseline_ref:
        for name,fixture in json.loads((FIXTURES.parent/'motorized/manifest.json').read_text('utf8'))['vehicles'].items():
            check(name,fixture)
