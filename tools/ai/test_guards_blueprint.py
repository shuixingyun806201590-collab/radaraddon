"""Compare released TAOV cells with original VMod coordinates, independent of packing."""
from guards_blueprint import DATA, FIXTURES, read_nbt, read_vschem, dbl
from rotate_ai_blueprint import unpack
import json

def check(name, fixture):
    source=read_vschem((FIXTURES/fixture['file']).read_bytes())
    model=name.lower()
    t=read_nbt((DATA/f'ai_schematics/radaraddon-{model}.nbt').read_bytes())[1]
    assert t['schematicsKey'][1]['name'][1]==model
    c=t['schematicsContent'][1]
    data=c['block_data'][1]
    pal=c['offset_palette'][1]
    tags=c['saved_be_tags'][1]
    cells={}
    for i in range(data['size'][1]):
        b=data[str(i)][1]
        pos=unpack(b['pos'][1])
        assert pos not in cells
        state=pal[str(b['paletteId'][1])][1]
        k=b['extraDataId'][1]
        tag=None if k<0 else tags[f'element_{k}'][1]
        if tag is not None:
            assert tuple(tag[a][1] for a in 'xyz')==pos
        cells[pos]=(state,tag)
    orig=next(iter(source['gridData'][1].values()))[1][1]
    assert len(cells)==len(orig)+2
    def unique(key):
        found=[p for p,(s,_) in cells.items() if s['Name'][1]==key]
        assert len(found)==1
        return found[0]
    assert unique('taov_core:ai_schematic')==(0,0,0)
    unique('taov_core:ai_manager')
    core=unique('radaraddon:ground_ai_core')
    palette=source['blockPalette'][1][1]
    original_core=next(x for x in orig if palette[x['pid'][1]]['Name'][1]=='radaraddon:ground_ai_core')
    shift=[core[i]-original_core[k][1] for i,k in enumerate('xyz')]
    for x in orig:
        p=tuple(x[k][1]+shift[i] for i,k in enumerate('xyz'))
        state,tag=cells[p]
        assert state==palette[x['pid'][1]],p
        if x['edi'][1]<0:
            assert tag is None
        else:
            src=source['extraBlockData'][1][1][x['edi'][1]]
            for k,v in src.items():
                if k not in ('x','y','z','KineticPos','Source','Network'):
                    assert tag[k]==v
    glue=c['super_glue'][1]
    assert glue['count'][1]==fixture['entities']
    entities=[x for group in source['entityData'][1].values() for x in group[1][1]]
    for i,item in enumerate(entities):
        box=glue[f'element_{i}'][1]
        for j,k in enumerate('xyz'):
            local=dbl(item['pos'+k][1]) + (0 if k=='y' else .5) + shift[j]
            for key,side in [('min','From'),('max','To')]:
                assert dbl(box[key+k.upper()][1])==local+dbl(item['entity'][1][side][1][1][j])
    print(name,len(orig),'original states, positions and block tags validated;',len(entities),'glue regions matched')

if __name__=='__main__':
    for name,fixture in json.loads((FIXTURES/'manifest.json').read_text('utf8'))['vehicles'].items():
        check(name,fixture)
