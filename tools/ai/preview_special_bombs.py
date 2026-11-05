"""Preview the actual SamModels game meshes and UVs through the existing software renderer."""
from pathlib import Path
import json, sys
from PIL import Image, ImageDraw
ROOT=Path(__file__).resolve().parents[2]
sys.path.insert(0,str(ROOT/'art/phalanx_20261104'))
import build as render
RES=ROOT/'src/main/resources/assets/radaraddon'
OUT=ROOT/'docs/ai/assets/special_bombs_20261105'

def model(mark, bay):
    name=mark+'_bomb'+('_bay' if bay else '')
    data=json.loads((RES/f'sam_models/{name}.json').read_text())
    tex=Image.open(RES/f'textures/sam/{name}.png').convert('RGBA');d=dict(elements=[],outliner=[])
    for n in data['nodes']:
        vertices={};faces={}
        for j,q in enumerate(n['q']):
            keys=[];uv={}
            for k in range(4):
                key=str(j*4+k);v=q[k*8:k*8+8];keys.append(key)
                xyz=v[:3] if bay else [v[1],v[2],v[0]]
                vertices[key]=[x*16 for x in xyz];uv[key]=[v[3]*tex.width,v[4]*tex.height]
            faces[str(j)]={'vertices':keys,'uv':uv}
        if vertices:
            d['elements'].append(dict(type='mesh',uuid=n['name'],name=n['name'],vertices=vertices,faces=faces));d['outliner'].append(n['name'])
    render.SIZE=tex.width
    return render.render(d,tex,[-.35,.28,1],(600,430))

if __name__=='__main__':
    OUT.mkdir(parents=True,exist_ok=True)
    for bay in (False,True):
        sheet=Image.new('RGB',(1800,940),'#dce3e6');draw=ImageDraw.Draw(sheet)
        for row,fam in enumerate(('fire','cluster')):
            for col,kg in enumerate((250,500,1000)):
                sheet.paste(model(f'{fam}{kg}',bay),(col*600,row*470));draw.text((col*600+20,row*470+435),f'{fam.upper()} {kg} KG'+(' / SIX-ROUND BAY' if bay else ''),fill='#203438',font=render.core.font(22))
        path=OUT/('bays.png' if bay else 'bombs.png');sheet.save(path);print(path,flush=True)
