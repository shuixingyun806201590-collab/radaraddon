"""Adapt the approved empty supply pallet; retain its geometry and original atlas."""
from pathlib import Path
import base64, copy, hashlib, json, uuid
import numpy as np

ROOT=Path(__file__).resolve().parent
R=ROOT/'pallets'
SOURCE=ROOT.parent/'supply_pallet'
MODELS=R/'assets/radaraddon/models/block'
TEX=R/'assets/radaraddon/textures/block'
BB=R/'blockbench'
STATES=R/'assets/radaraddon/blockstates'
for p in (MODELS,TEX,BB,STATES,R/'preview'):p.mkdir(parents=True,exist_ok=True)

# Read the original geometry, stopping before cargo construction or any export.
source=(SOURCE/'build.py').read_text(encoding='utf8').split("\ncrate('lower_left'",1)[0]
scope={'__file__':str(SOURCE/'build.py')}
exec(compile(source,str(SOURCE/'build.py'),'exec'),scope)
parts=scope['parts']
assert len(parts)==50
atlas=(SOURCE/'models/empty_pallet/palette.png').read_bytes()
(TEX/'pallet_original.png').write_bytes(atlas)
tile_bounds={}
for tile in (0,1,5):
    v=np.concatenate([p['vertices'] for p in parts if p['tile']==tile])
    tile_bounds[tile]=(v.min(axis=0),np.maximum(np.ptp(v,axis=0),.001))
directions={'north':1,'east':2,'south':4,'west':8}
models={};variants={}

def uid(value):return str(uuid.uuid5(uuid.NAMESPACE_URL,'radaraddon/pallet_original/'+value))

def part_name(i):
    if i<12:return 'bottom_runner' if i%4==0 else 'fork_pocket_post'
    if i<15:return 'load_crossbeam'
    return 'deck_plank' if (i-15)%5==0 else 'nail_head'

for mask in range(16):
    es=[]
    for i,part in enumerate(parts):
        a=part['vertices'].min(axis=0);b=part['vertices'].max(axis=0)
        lo=(a*np.array([16/2.4,8,8])+[8,0,8]).tolist()
        hi=(b*np.array([16/2.4,8,8])+[8,0,8]).tolist()
        kind=part_name(i)
        # Fine end seams on independent boards; touching tiles meet at the grid plane.
        if kind in ('deck_plank','bottom_runner'):
            lo[2]=0 if mask&1 else .045
            hi[2]=16 if mask&4 else 15.955
        if kind=='deck_plank':
            if i==15 and mask&8:lo[0]=0
            if i==45 and mask&2:hi[0]=16
        tile=part['tile'];lower,extent=tile_bounds[tile]
        faces={}
        for face,pair in [('north',[0,1]),('south',[0,1]),('east',[2,1]),('west',[2,1]),('up',[0,2]),('down',[0,2])]:
            # Preserve the original exporter's shared world-projected grain.
            uv0=((a[pair]-lower[pair])/extent[pair]*59+2+[tile%4*64,tile//4*64])/16
            uv1=((b[pair]-lower[pair])/extent[pair]*59+2+[tile%4*64,tile//4*64])/16
            faces[face]={'texture':'#body','uv':[round(float(n),6) for n in [*uv0,*uv1]]}
        es.append({'name':kind,'from':[round(n,6) for n in lo],
                   'to':[round(n,6) for n in hi],'faces':faces})
    name=f'pallet_original_{mask:02d}'
    model={'credit':'Adapted from approved art/supply_pallet empty pallet',
           'ambientocclusion':True,'textures':{'body':'radaraddon:block/pallet_original','particle':'radaraddon:block/pallet_original'},
           'elements':es,'display':{'gui':{'rotation':[30,225,0],'translation':[0,0,0],'scale':[.8,.8,.8]}}}
    models[name]=model
    (MODELS/(name+'.json')).write_text(json.dumps(model,indent=2),encoding='utf8')
    elements=copy.deepcopy(es)
    for i,e in enumerate(elements):
        e.update(uuid=uid(name+'/'+str(i)),type='cube',box_uv=False,autouv=0,origin=[8,0,8],rotation=[0,0,0])
        for f in e['faces'].values():f['texture']=0
    doc={'meta':{'format_version':'4.10','model_format':'java_block','box_uv':False},
         'name':name,'model_identifier':name,'resolution':{'width':16,'height':16},
         'elements':elements,'outliner':[e['uuid'] for e in elements],
         'textures':[{'name':'pallet_original.png','id':'0','uuid':uid('texture'),
                      'width':256,'height':256,'uv_width':16,'uv_height':16,
                      'source':'data:image/png;base64,'+base64.b64encode(atlas).decode()}]}
    (BB/(name+'.bbmodel')).write_text(json.dumps(doc,separators=(',',':')),encoding='utf8')
    state=','.join(f'{k}={str(bool(mask&v)).lower()}' for k,v in directions.items())
    variants[state]={'model':'radaraddon:block/'+name}

(STATES/'pallet_original.json').write_text(json.dumps({'variants':variants},indent=2),encoding='utf8')
(R/'preview/models.json').write_text(json.dumps(models),encoding='utf8')
(R/'connection_contract.json').write_text(json.dumps({
    'asset_names':['pallet_original'],'source':'art/supply_pallet/models/empty_pallet',
    'preserved':'7 deck boards, 9 posts, 3 runners, 3 crossbeams, 28 nails; original atlas',
    'mask_bits':directions,'footprint_blocks_xz':[1,1],'visual_height_blocks':.186,
    'collision_box_px':[[0,0,0],[16,3,16]],
    'join_rule':'Same-height pallets on N/E/S/W; extend touching boards to grid boundary. Keep original open fork pockets.',
    'placement_and_removal':'Update self and four neighbors on placement/removal/load. No diagonal or cross-height connections.',
    'game_status':'Art/state assets only; game registration and neighbor updates not implemented.'
},ensure_ascii=False,indent=2),encoding='utf8')
errors=[]
for name,model in models.items():
    for el in model['elements']:
        if not all(0<=a<b<=16 for a,b in zip(el['from'],el['to'])):errors.append(name+': bounds')
        if el['to'][1]>3:errors.append(name+': height')
        for face in el['faces'].values():
            if not all(0<=v<=16 for v in face['uv']):errors.append(name+': UV')
    counts={k:sum(e['name']==k for e in model['elements']) for k in ['deck_plank','fork_pocket_post','bottom_runner','load_crossbeam','nail_head']}
    if list(counts.values())!=[7,9,3,3,28]:errors.append(name+': original structure')
assert not errors,errors
(R/'validation.json').write_text(json.dumps({'styles':1,'models':16,'parts_per_tile':counts,
    'original_atlas_sha256':hashlib.sha256(atlas).hexdigest(),'errors':errors},indent=2),encoding='utf8')
print('16 original-pallet states: original structure, bounds and UV checks passed')
