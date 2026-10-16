"""Original Minecraft exterior art for LD-10, classic Kh-58 and Kh-31P.

All output stays in docs/ai/assets/arm_set: no weapon registration or runtime edits.
Public photographs inform silhouettes; small dimensions are artistic approximations.
"""
from pathlib import Path
import json
import math
import uuid
import zipfile
import numpy as np
from PIL import Image, ImageDraw
import fleet_art_geometry as core
import build_rim162_model as export

ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / 'docs/ai/assets/arm_set'
SIZE = 512
PALETTE = dict(shell=(215,221,218), radome=(224,226,220), wing=(215,222,220),
               metal=(112,128,133), dark=(39,48,53), seam=(116,132,136),
               panel=(193,205,202), blue=(48,87,147), yellow=(220,164,50),
               steel=(147,160,162), collar=(113,152,168), bronze=(128,114,94),
               intake_cover=(159,181,191))
SPECS = {
    'ld10': dict(title='LD-10 / LEI DIAN 10', java='ModelLd10', length=3.93,
                 diameter=.203, span=.72, variant='2012 exhibition silhouette',
                 size_status='Artist scale estimate; published dimensions conflict; span estimated from photo',
                 reference='https://pbs.twimg.com/media/Gp-cd7VWoAEIYvS.jpg'),
    'kh58': dict(title='Kh-58 / CLASSIC LONG BODY', java='ModelKh58', length=4.8,
                 diameter=.38, span=1.17, variant='Classic Kh-58/Kh-58U exterior, not UShKE',
                 size_status='Nominal family proportions, not variant-exact manufacturer dimensions',
                 reference='https://commons.wikimedia.org/wiki/File:Kh-58U_anti-radiation_missile_in_Park_Patriot_01.jpg'),
    'kh31p': dict(title='Kh-31P / ANTI-RADIATION VARIANT', java='ModelKh31p', length=4.7,
                 diameter=.36, span=.914, variant='Short-body P exterior, not PD or anti-ship A',
                 size_status='Nominal family proportions; intake and panel dimensions estimated from photos',
                 reference='https://www.roe.ru/en/production/aerospace-forces/air-weapons/guided-weapons/aviatsionnye-upravlyaemye-rakety-klassa-vozdukh-rls-aviatsionnye-protivoradiolokatsionnye-rakety/kh-31p/'),
}


def box(name, lo, hi, material='shell', group='airframe', angle=0):
    core.box(name, [v*16 for v in lo], [v*16 for v in hi], material, group, angle)


def tube(name, y0, y1, radius, material='shell', group='airframe', offset=(0,0)):
    start = len(core.BOXES)
    core.octagon(name, y0*16, y1*16, radius*16, material, group)
    for b in core.BOXES[start:]:
        for key in ('lo','hi','origin'):
            b[key][0] += offset[0]*16
            b[key][2] += offset[1]*16


def cone(name, y0, y1, radius, material='radome', group='radome', offset=(0,0), steps=24):
    # Artistic stepped profile, no engineering surface definitions.
    for j in range(steps):
        t=(j+.5)/steps
        r=radius*(1-t**1.65)
        tube(name+'_'+str(j), y0+(y1-y0)*j/steps, y0+(y1-y0)*(j+1)/steps,
             max(.002,r), material, group, offset)


def band(name, y, width, radius, material='seam'):
    tube(name,y,y+width,radius+.0009,material,'markings')


def fins(prefix, radius, reach, root_aft, root_fore, tip_aft, tip_fore, material='wing', steps=16):
    for i in range(4):
        for j in range(steps):
            t=(j+.5)/steps
            a=radius+(reach-radius)*j/steps
            b=radius+(reach-radius)*(j+1)/steps
            box(f'{prefix}_{i}_{j}', [a,root_aft+(tip_aft-root_aft)*t,-.007],
                [b,root_fore+(tip_fore-root_fore)*t,.007],material,f'{prefix}_{i}',i*90)
        box(f'{prefix}_root_{i}',[radius-.004,root_aft+.025,-.012],
            [radius+.009,root_fore-.025,.012],'panel','details',i*90)


def dorsal(radius, aft, fore):
    box('cable_cover',[-.014,aft,radius-.005],[.014,fore,radius+.017],'panel','details')
    for i,y in enumerate([aft*.45,fore*.45]):
        box('mount_lug_'+str(i),[-.021,y-.035,radius],[.021,y+.035,radius+.043],'metal','mounts')


def ld10():
    tube('body',-1.89,1.19,.1015)
    cone('radome',1.19,1.965,.1015)
    tube('nozzle_ring',-1.965,-1.89,.084,'metal','nozzle')
    tube('nozzle_recess',-1.965,-1.961,.059,'dark','nozzle')
    band('blue_identification',1.10,.031,.1015,'blue')
    band('yellow_identification',1.205,.027,.1013,'yellow')
    for i,y in enumerate([-.72,.37,1.18,-1.73]):band('seam_'+str(i),y,.004,.1015)
    # Exhibition photo: small swept central wings, short aft control surfaces.
    fins('mainwing',.099,.36,-.77,-.27,-.75,-.69,steps=18)
    fins('tail',.099,.34,-1.88,-1.50,-1.94,-1.73,steps=16)
    # The long gray bar above the exhibition round is its pylon, not a body fairing.
    # Keep only small mounting lugs on this standalone missile.
    for i,y in enumerate([-.53,.56]):
        box('mount_lug_'+str(i),[-.018,y-.027,.099],[.018,y+.027,.128],'panel','mounts')
    for i in range(4):
        box('service_strip_'+str(i),[.1016,.46,-.005],[.103,.73,.005],'seam','details',i*90)


def kh58():
    tube('main_body',-2.28,1.34,.19)
    cone('radome',1.34,2.4,.19)
    tube('aft_collar',-2.4,-2.28,.177,'metal','nozzle')
    tube('nozzle_recess',-2.4,-2.396,.12,'dark','nozzle')
    # Broad dark identification bands follow the photographed museum specimen.
    for i,y in enumerate([1.17,-.01,-1.56]):band('black_band_'+str(i),y,.16,.19,'dark')
    for i,y in enumerate([.57,-.66,-1.89]):band('joint_'+str(i),y,.004,.19)
    fins('mainwing',.186,.585,-1.36,.09,-1.25,-.52,steps=22)
    fins('tail',.186,.45,-2.31,-1.61,-2.25,-1.95,steps=18)
    dorsal(.19,-1.47,.77)
    for i in range(4):
        box('long_side_fairing_'+str(i),[.181,-1.91,-.024],[.207,.53,.024],'panel','details',i*90)
        # Small rectangular slots follow the photographed side fairing; no rivet-dot texture.
        for j in range(5):
            box(f'fairing_slot_{i}_{j}',[.2071,.22+j*.017,-.012],[.208,.226+j*.017,.012],'seam','details',i*90)
        box('service_strip_'+str(i),[.1905,.29,-.004],[.192,.66,.004],'seam','details',i*90)


def kh31p():
    tube('central_body',-2.10,1.47,.18,'steel')
    cone('dark_radome',1.47,2.35,.18,'dark')
    tube('blue_aft_collar',-2.35,-2.10,.173,'collar','nozzle')
    tube('nozzle_lip',-2.35,-2.32,.178,'metal','nozzle')
    tube('nozzle_recess',-2.35,-2.347,.139,'dark','nozzle')
    for i,y in enumerate([1.46,.67,-.32,-1.98]):band('body_seam_'+str(i),y,.008,.18,'bronze')
    # MAKS-2009 front view shows full-width silver-blue closed conical covers.
    # The previous narrow brown centre spikes and broad black annuli were incorrect.
    # Four covers are separate editor groups, without an invented opening animation.
    # No airflow, engine internals, or physical performance model is provided.
    for i in range(4):
        a=math.radians(i*90);offset=(.247*math.cos(a),-.247*math.sin(a));group='intake_'+str(i)
        tube('duct_aft_'+str(i),-1.80,-.40,.105,'steel',group,offset)
        for j in range(6):
            tube(f'duct_shoulder_{i}_{j}',-.40+.60*j/6,-.40+.60*(j+1)/6,
                 .105-.018*(j+.5)/6,'steel',group,offset)
        tube('duct_front_'+str(i),.20,.68,.087,'steel',group,offset)
        tube('cover_joint_'+str(i),.675,.685,.088,'metal',group,offset)
        tube('cover_base_'+str(i),.685,.745,.087,'intake_cover','intake_cover_'+str(i),offset)
        cone('closed_cover_'+str(i),.745,1.025,.087,'intake_cover','intake_cover_'+str(i),offset,18)
        # Rear fairing tapers back into the body, retaining four separately editable groups.
        for j in range(9):
            t=(j+.5)/9
            tube(f'fairing_{i}_{j}',-2.03+.23*j/9,-2.03+.23*(j+1)/9,
                 .105*(.15+.85*t),'steel',group,offset)
        box('duct_join_'+str(i),[.163,-1.77,-.048],[.265,.63,.048],'steel',group,i*90)
    fins('mainwing',.337,.457,-1.28,-.24,-1.23,-.53,'metal',steps=16)
    fins('tail',.244,.457,-1.95,-1.62,-1.90,-1.79,'metal',steps=14)
    # Outer duct crest has small root fairings; avoid unattached wing strips.
    dorsal(.18,-.20,1.05)


def normalize_origins():
    for b in core.BOXES:
        before=core.world_points(b)
        a=math.radians(b['rotation']);c,s=math.cos(a),math.sin(a)
        inv=np.array([[c,0,-s],[0,1,0],[s,0,c]])
        origin=np.array(b['origin']);shift=inv@origin-origin
        b['lo']=(np.array(b['lo'])+shift).tolist();b['hi']=(np.array(b['hi'])+shift).tolist();b['origin']=[0,0,0]
        assert np.allclose(before,core.world_points(b),atol=1e-9)


def atlas(folder, stem):
    # Clean constant material islands. Detail comes from explicit thin strips, not random black pixels.
    im=Image.new('RGBA',(SIZE,SIZE),(0,0,0,0));d=ImageDraw.Draw(im)
    cache={};cx=2;cy=2;rowh=0
    for b in core.BOXES:
        w,h,z=[round(v-u,6) for u,v in zip(b['lo'],b['hi'])];key=(b['material'],w,h,z)
        if key not in cache:
            width=math.ceil(2*(w+z));height=math.ceil(h+z)
            if cx+width+2>=SIZE:cx=2;cy+=rowh+3;rowh=0
            assert cy+height+2<SIZE,'UV atlas overflow'
            cache[key]=(cx,cy)
            d.rectangle((cx,cy,cx+width,cy+height),fill=(*PALETTE[b['material']],255))
            cx+=width+3;rowh=max(rowh,height)
        b['uv_offset']=cache[key];b['faces']=core.uv_faces(*cache[key],w,h,z)
    im.save(folder/(stem+'.png'))
    return im


def validate(folder, stem, spec, im):
    bb=json.loads((folder/(stem+'.bbmodel')).read_text(encoding='utf-8'))
    ids=[b['uuid'] for b in bb['elements']]
    children=[x for g in bb['outliner'][0]['children'] for x in g['children']]
    assert len(ids)==len(set(ids))==len(children) and set(ids)==set(children)
    assert len(core.BOXES)==len(bb['elements'])
    for b,e in zip(core.BOXES,bb['elements']):
        assert b['lo']==e['from'] and b['hi']==e['to']
        assert all(v>u for u,v in zip(b['lo'],b['hi']))
        assert 'fastener' not in b['name']
        for uv in b['faces'].values():
            assert all(0<=v<SIZE for v in uv)
            x0,y0,x1,y1=uv
            tile=im.crop((math.floor(x0),math.floor(y0),math.ceil(x1),math.ceil(y1)))
            assert tile.getextrema()[3]==(255,255)
    pts=np.concatenate([core.world_points(b) for b in core.BOXES])
    dims=(pts.max(0)-pts.min(0))/16
    assert abs(dims[1]-spec['length'])<.002,(stem,dims)
    assert abs(dims[0]-spec['span'])<.002 and abs(dims[2]-spec['span'])<.002,(stem,dims)
    return dict(cubes=len(core.BOXES),dimensions_xyz_blocks=dims.tolist(),
                bbmodel_geometry='PASS',all_faces_opaque='PASS',positive_volumes='PASS',
                java_geometry_roundtrip='PASS',minecraft_runtime='NOT_RUN',
                nominal_body_diameter=spec['diameter'],dimension_status=spec['size_status'])


def preview(folder,stem,spec,im):
    sheet=Image.new('RGB',(1600,1000),(18,28,37));d=ImageDraw.Draw(sheet)
    d.text((45,24),spec['title'],font=core.font(36),fill='#e7edef')
    d.text((46,80),'MINECRAFT EXTERIOR MODEL  /  '+spec['variant'].upper(),font=core.font(18),fill='#9fc1cc')
    sheet.paste(core.render(im,[.72,.27,1],1600,410),(0,130))
    sheet.paste(core.render(im,[0,0,1],1150,260),(0,580))
    sheet.paste(core.render(im,[0,1,0],420,315),(1160,560))
    d.text((45,554),'SIDE PROFILE',font=core.font(19),fill='#9fc1cc')
    d.text((1210,885),'NOSE VIEW',font=core.font(18),fill='#9fc1cc')
    d.line((45,925,1555,925),fill='#354b55')
    d.text((45,946),f"ART SCALE: L {spec['length']:.2f} m | BODY {spec['diameter']:.3f} m | SPAN {spec['span']:.3f} m | 16 UNITS = 1 BLOCK",font=core.font(19),fill='#d0dadd')
    sheet.save(folder/'preview.png')
    orth=Image.new('RGB',(1600,1120),(18,28,37));d=ImageDraw.Draw(orth)
    for i,(name,view) in enumerate([('SIDE',[0,0,1]),('TOP',[1,0,0]),('NOSE',[0,1,0]),('AFT',[0,-1,0])]):
        x=i%2*800;y=i//2*560
        orth.paste(core.render(im,view,800,475),(x,y+50))
        d.text((x+35,y+17),name,font=core.font(24),fill='#c2d7df')
    orth.save(folder/'orthographic.png')


def build_one(stem, spec):
    folder=OUT/stem;folder.mkdir(parents=True,exist_ok=True)
    core.BOXES.clear();globals()[stem]();normalize_origins()
    core.SIZE=SIZE;export.SIZE=SIZE;export.OUT=folder;export.STEM=stem
    export.uid=lambda name:str(uuid.uuid5(uuid.NAMESPACE_URL,'radaraddon:arm-art-v1/'+stem+'/'+name))
    im=atlas(folder,stem)
    export.export_bb();export.export_obj();export.export_java()
    p=folder/(stem+'.bbmodel');bb=json.loads(p.read_text(encoding='utf-8'));bb['name']=spec['title']
    p.write_text(json.dumps(bb,indent=2)+'\n',encoding='utf-8')
    p=folder/'ModelRim162Essm.java';java=p.read_text(encoding='utf-8')
    java=java.replace('ModelRim162Essm',spec['java']).replace('rim162_essm',stem)
    java=java.replace('LayerDefinition.create(mesh, 256, 256)','LayerDefinition.create(mesh, 512, 512)')
    java=java.replace('Unfolded visual candidate. No weapon behavior, folding mechanics, or registration.',
                      'Exterior art candidate only. No weapon behavior or registration.')
    (folder/(spec['java']+'.java')).write_text(java,encoding='utf-8');p.unlink()
    (folder/'geometry.json').write_text(json.dumps(core.BOXES,indent=2)+'\n',encoding='utf-8')
    result=validate(folder,stem,spec,im);preview(folder,stem,spec,im)
    (folder/'validation.json').write_text(json.dumps(result,indent=2)+'\n',encoding='utf-8')
    return im.copy(),json.loads(json.dumps(core.BOXES)),result


def main():
    OUT.mkdir(parents=True,exist_ok=True);assets={};results={}
    for stem,spec in SPECS.items():
        im,boxes,result=build_one(stem,spec);assets[stem]=(im,boxes);results[stem]=result
        print(stem,result)
    sheet=Image.new('RGB',(1600,1600),(18,28,37));d=ImageDraw.Draw(sheet)
    d.text((45,22),'ANTI-RADIATION MISSILES / MODEL COLLECTION',font=core.font(33),fill='#e7edef')
    d.text((45,72),'ORIGINAL MC ART  |  SHARED DISPLAY SCALE  |  NO GAMEPLAY INTEGRATION',font=core.font(18),fill='#9fc1cc')
    # All three use identical framing bounds, so comparative length is honest.
    frame=np.concatenate([core.world_points(b) for _,boxes in assets.values() for b in boxes])
    for i,(stem,spec) in enumerate(SPECS.items()):
        im,boxes=assets[stem];core.BOXES[:]=boxes
        y=123+i*480
        sheet.paste(core.render(im,[.65,.22,1],1600,425,framing_points=frame),(0,y+35))
        d.text((45,y),spec['title'],font=core.font(25),fill='#e7edef')
    sheet.save(OUT/'collection.png')
    manifest=dict(scope='MODEL_ONLY',runtime_files_changed=False,units_per_block=16,
                  origin='body centre; editable/OBJ nose +Y; Java candidate nose -Y',
                  nominal_uniform_scale=1.0,variants=SPECS,validation=results)
    (OUT/'manifest.json').write_text(json.dumps(manifest,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
    with zipfile.ZipFile(OUT/'arm_models.zip','w',zipfile.ZIP_DEFLATED) as z:
        for stem in SPECS:
            for p in sorted((OUT/stem).iterdir()):z.write(p,p.relative_to(OUT))
        for name in ('collection.png','manifest.json','README.md','references.json'):
            if (OUT/name).exists():z.write(OUT/name,name)
    print('All model files, editable sources and previews exported; runtime untouched.')


if __name__=='__main__':main()
