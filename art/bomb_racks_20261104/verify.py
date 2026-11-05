"""Focused checks of exported rack assets; not a game/physics certification."""
from pathlib import Path
import runpy,json,io,base64
import numpy as np
from PIL import Image

HERE=Path(__file__).resolve().parent
ctx=runpy.run_path(str(HERE/'build.py'),run_name='rack_validation')
shared=ctx['shared'];OUT=ctx['OUT'];SOURCE=ctx['SOURCE']
source=json.loads((SOURCE/'mk82.bbmodel').read_text(encoding='utf-8'))
source_scene={b['name']:b['_points']/16 for b in shared.scene(source)}
result={}
for kind in ['single','six']:
    d=json.loads((OUT/f'{kind}_loaded.bbmodel').read_text(encoding='utf-8'))
    empty=json.loads((OUT/f'{kind}_empty.bbmodel').read_text(encoding='utf-8'))
    checks=ctx['check'](d,empty,kind)
    texture=Image.open(OUT/f'{kind}_rack.png').convert('RGBA')
    embedded=Image.open(io.BytesIO(base64.b64decode(d['textures'][0]['source'].split(',',1)[1]))).convert('RGBA')
    assert np.array_equal(np.array(texture),np.array(embedded))
    assert np.array_equal(np.array(texture.crop((0,128,128,256))),np.array(Image.open(SOURCE/'mk82.png').convert('RGBA')))
    scene={b['name']:b['_points']/16 for b in shared.scene(d)}
    assert len(d['elements'])-len(empty['elements'])==len(source['elements'])*checks['capacity']
    for i,(x,z) in enumerate(d['rack_study']['slots'],1):
        rail=scene[f's{i}_load_beam'];shell=scene[f'payload_{i:02d}__mk82_shell']
        assert np.isclose(rail[:,1].min()-shell[:,1].max(),.07)
        # All lug geometry entering the lowered rail must fit its open-bottom
        # pocket, with clearance to both side walls and roof.
        for j,lug in enumerate([-.45,.30]):
            for suffix in ['bridge','leg_-1','leg_1']:
                pts=scene[f'payload_{i:02d}__lug_{j}_{suffix}']
                assert pts[:,0].min()>x+lug-.10 and pts[:,0].max()<x+lug+.10
                assert pts[:,2].min()>z-.05 and pts[:,2].max()<z+.05
                assert pts[:,1].max()<1.14
        for name,points in source_scene.items():
            assert np.allclose(scene[f'payload_{i:02d}__{name}'],points+[x,0,z])
        order=[0,2,1,3,5,4][i-1] if kind=='six' else 0
        t=.35+order*.35
        unlocked={b['name']:b['_points']/16 for b in shared.scene(d,d['animations'][0],t+.20)}
        assert np.allclose(unlocked[f'payload_{i:02d}__mk82_shell'],scene[f'payload_{i:02d}__mk82_shell'])
        for j in [0,1]:
            pin=unlocked[f's{i}_pin_{j}'];housing=scene[f's{i}_lock_actuator_{j}']
            assert pin[:,2].min()>z+.045
            assert np.all(pin.min(0)>=housing.min(0)-1e-8) and np.all(pin.max(0)<=housing.max(0)+1e-8)
    checks.update(payload_geometry_unchanged=True,payload_texture_unchanged=True,embedded_texture_matches=True,
                  pins_clear_before_drop=True,retracted_pins_inside_housings=True,
                  shell_rail_gap_blocks=.07,lugs_fit_open_bottom_pockets=True)
    result[kind]=checks
(OUT/'verification.json').write_text(json.dumps(result,indent=2),encoding='utf-8')
print(json.dumps(result,indent=2))
