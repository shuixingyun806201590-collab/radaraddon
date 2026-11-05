"""Compare serialized assets, not a separately styled illustration."""
import base64, copy, hashlib, json
from pathlib import Path
import numpy as np
from PIL import Image, ImageDraw, ImageFont
import build as b

out=b.OUT;before=out/'before_texture_revision'
# Once geometry revision 2 exists, keep this check scoped to the frozen texture
# revision. Never compare revision 0 against later geometry and call it identical.
target=out/'before_structure_revision' if (out/'before_structure_revision').exists() else out
old=json.loads((before/'phalanx.bbmodel').read_text(encoding='utf-8'))
new=json.loads((target/'phalanx.bbmodel').read_text(encoding='utf-8'))
def geometry_signature(d):
    d=copy.deepcopy(d)
    for e in d['elements']:
        for f in e['faces'].values():f.pop('uv')
    return {'elements':d['elements'],'outliner':d['outliner'],'animations':d['animations']}
assert geometry_signature(old)==geometry_signature(new),'Geometry or rig changed during texture-only revision'
assert base64.b64decode(new['textures'][0]['source'].split(',')[1])==(target/'phalanx.png').read_bytes()
for e in new['elements']:
    if e['type']=='mesh':
        for f in e['faces'].values():
            if e['name']=='radome_main' and len(f['vertices'])==4:
                pairs=[(e['vertices'][v][1],f['uv'][v][1]) for v in f['vertices']]
                assert min(v for y,v in pairs if y==max(y for y,v in pairs))<max(v for y,v in pairs if y==min(y for y,v in pairs))
        continue
    dx,dy,dz=np.array(e['to'])-e['from']
    dims={'north':(dx,dy),'south':(dx,dy),'east':(dz,dy),'west':(dz,dy),'up':(dx,dz),'down':(dx,dz)}
    for k,f in e['faces'].items():
        u,v,U,V=f['uv'];expect=[max(1,round(t)) for t in dims[k]]
        assert np.allclose([abs(U-u),abs(V-v)],expect)
regions=json.loads((target/'atlas_regions.json').read_text(encoding='utf-8'))
atlas=Image.open(target/'phalanx.png').convert('RGBA')
for i,a in enumerate(regions):
    u,v,U,V=a['uv']
    assert min(atlas.crop((u-1,v-1,U+1,V+1)).getchannel('A').getextrema())==255
    for c in regions[i+1:]:
        x,y,X,Y=c['uv'];assert U+1<=x-1 or X+1<=u-1 or V+1<=y-1 or Y+1<=v-1
font=lambda n:ImageFont.truetype('C:/Windows/Fonts/msyh.ttc',n)
for unlit,name in [(False,'texture_before_after.png'),(True,'texture_unlit_before_after.png')]:
    sheet=Image.new('RGB',(1600,1030),'#dce3e6');dr=ImageDraw.Draw(sheet)
    for i,(d,p,label) in enumerate([(old,before,'修改前'),(new,target,'修改后')]):
        im=b.render(d,Image.open(p/'phalanx.png').convert('RGBA'),[-1,.42,-1.25],(800,900),reference=True,unlit=unlit)
        sheet.paste(im,(i*800,110));dr.text((i*800+28,22),label,font=font(28),fill='#293f4a')
        dr.text((i*800+28,66),'无光照：直接检查贴图' if unlit else '相同模型、相机、灯光；仅贴图与 UV 调整',font=font(18),fill='#536a75')
    sheet.save(out/name)
grey_old=b.render(old,Image.open(before/'phalanx.png').convert('RGBA'),[-1,.42,-1.25],(500,500),grey=True)
grey_new=b.render(new,atlas,[-1,.42,-1.25],(500,500),grey=True)
assert np.array_equal(np.array(grey_old),np.array(grey_new))
report={
    'geometry_rig_animations_unchanged':True,'grey_preview_pixel_identical':True,
    'embedded_texture_matches_png':True,'cube_uv_matches_rounded_16px_per_block':True,
    'radome_v_direction_top_to_bottom':True,'atlas_extrusion_opaque_and_nonoverlapping':True,
    'third_party_pixels_in_original_atlas':False,
    'visual_checks':'same-camera lit and unlit comparison; six views inspected by author',
    'blockbench_gui_tested':False,'minecraft_tested':False,'independent_review':False,
    'scope':'texture revision 1 only; later geometry changes excluded',
    'sha256':{str(p.relative_to(out)):hashlib.sha256(p.read_bytes()).hexdigest() for p in [target/'phalanx.bbmodel',target/'phalanx.png',before/'phalanx.bbmodel',before/'phalanx.png']}
}
(out/'texture_revision_checks.json').write_text(json.dumps(report,indent=2),encoding='utf-8')
print(json.dumps(report,indent=2))
