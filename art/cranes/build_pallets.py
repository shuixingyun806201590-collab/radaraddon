"""Three original connectable pallet styles; Java Block art, not gameplay code."""
from pathlib import Path
import json
root=Path(__file__).resolve().parent
helpers=(root/'build.py').read_text(encoding='utf8').split('\ne=[]\n',1)[0]
for a,b in {'crane_yellow':'crane_brown','#d6a52d':'#79553e','#edbd40':'#967057',
            '#b78122':'#5b3f30','#687278':'#747779','#7b8588':'#919496',
            '#59666b':'#595d60','#303c43':'#36393c','#4b5860':'#55595c','#212d32':'#25282b'}.items():
    helpers=helpers.replace(a,b)
scope={'__file__':str(root/'pallets/build.py'),'__name__':'__main__'}
exec(compile(helpers,str(root/'build.py'),'exec'),scope)
C=scope['C'];save=scope['save'];R=scope['R']
directions={'north':1,'east':2,'south':4,'west':8}
styles=['pallet_wood','pallet_reinforced','pallet_grating']
for style in styles:
    variants={}
    for mask in range(16):
        es=[];joined={d:bool(mask&bit) for d,bit in directions.items()}
        metal=style!='pallet_wood';grating=style=='pallet_grating'
        foot='dark' if grating else 'wood'
        for x in (1,7,13):
            C(es,(x,0,0),(x+2,1,16),foot,name='bottom_runner')
            for z in (2,12):C(es,(x,1,z),(x+2,3,z+2),foot,name='fork_pocket_post')
        for z in (1.5,11.5):C(es,(0,3,z),(16,4.5,z+3),'dark' if metal else 'wood',name='load_crossbeam')
        xmin=0 if joined['west'] else 1;xmax=16 if joined['east'] else 15
        zmin=0 if joined['north'] else 1;zmax=16 if joined['south'] else 15
        if not grating:
            for i in range(4):
                a=max(xmin,4*i+(.13 if i else 0));b=min(xmax,4*(i+1)-(.13 if i<3 else 0))
                C(es,(a,4.5,zmin),(b,6,zmax),'wood',name='deck_plank')
        else:
            for i in range(6):
                x=1.1+i*2.7
                C(es,(x,5.2,zmin),(min(x+.55,xmax),6,zmax),'steel',name='grating_long_bar')
            for i in range(6):
                z=1.1+i*2.7
                C(es,(xmin,4.5,z),(xmax,5.2,min(z+.55,zmax)),'steel',name='grating_cross_bar')
        # Edge strips appear only on exposed boundaries; no doubled internal frames.
        rim='steel' if metal else 'wood'
        for side,a,b in [
            ('north',(0,4.5,0),(16,6,1)),('south',(0,4.5,15),(16,6,16)),
            ('west',(0,4.5,zmin),(1,6,zmax)),('east',(15,4.5,zmin),(16,6,zmax))]:
            if not joined[side]:C(es,a,b,rim,name='outer_rim_'+side)
        if metal:
            for side in directions:
                if joined[side]:continue
                for t in (3,12):
                    if side in ('north','south'):
                        z=.05 if side=='north' else 15.75
                        C(es,(t,2.2,z),(t+1,4.3,z+.2),'steel',name='edge_bracket_'+side)
                    else:
                        x=.05 if side=='west' else 15.75
                        C(es,(x,2.2,t),(x+.2,4.3,t+1),'steel',name='edge_bracket_'+side)
        name=f'{style}_{mask:02d}'
        save(name,es,body='crane_wood' if not grating else 'crane_steel',contract={
            'footprint_blocks':[1,1],'height_px':6,'connections':joined,
            'collision_box_px':[[0,0,0],[16,6,16]],'connection_plane':'same Y, horizontal neighbors'})
        model=scope['all_models'][name]
        model['textures']['particle']=model['textures']['body']
        (scope['MODELS']/(name+'.json')).write_text(json.dumps(model,indent=2),encoding='utf8')
        variants[','.join(f'{k}={str(v).lower()}' for k,v in joined.items())]={'model':'radaraddon:block/'+name}
    states=R/'assets/radaraddon/blockstates';states.mkdir(parents=True,exist_ok=True)
    (states/(style+'.json')).write_text(json.dumps({'variants':variants},indent=2),encoding='utf8')
(R/'preview/models.json').write_text(json.dumps(scope['all_models']),encoding='utf8')
(R/'connection_contract.json').write_text(json.dumps({
    'asset_names':styles,'mask_bits':directions,'footprint_blocks_xz':[1,1],'height_px':6,
    'collision_box_px':[[0,0,0],[16,6,16]],
    'join_rule':'Connect same-height compatible pallets on N/E/S/W only. All three styles are compatible.',
    'placement_and_removal':'Recompute own connections and four neighbor connections on placement/removal/load.',
    'diagonals':'Do not connect diagonals; missing-cell edges remain exposed.',
    'game_status':'Art and state assets only. Block registration / properties / neighbor updates are not implemented.'
},ensure_ascii=False,indent=2),encoding='utf8')
errors=[]
for name,model in scope['all_models'].items():
    mask=int(name.rsplit('_',1)[1])
    for side,bit in directions.items():
        present=any(e['name']=='outer_rim_'+side for e in model['elements'])
        if present==bool(mask&bit):errors.append(name+': rim '+side)
    for el in model['elements']:
        if not all(0<=a<b<=16 for a,b in zip(el['from'],el['to'])):errors.append(name+': bounds')
        if el['to'][1]>6:errors.append(name+': height')
        if set(el['faces'])!=set(scope['faces']):errors.append(name+': faces')
        for f in el['faces'].values():
            if not all(0<=n<=16 for n in f['uv']):errors.append(name+': UV')
    for ref in model['textures'].values():
        im=scope['Image'].open(scope['TEX']/(ref.split('/')[-1]+'.png')).convert('RGBA')
        if im.size!=(16,16) or im.getextrema()[3]!=(255,255):errors.append(name+': texture')
(R/'validation.json').write_text(json.dumps({'styles':3,'connection_states_per_style':16,
    'models':len(scope['all_models']),'errors':errors},indent=2),encoding='utf8')
assert not errors,errors
print('48 pallet models: bounds, height, texture and exposed-edge checks passed')
