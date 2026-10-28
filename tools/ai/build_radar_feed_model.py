"""Native Java-block model redesign; isolated client resource pack and editable source."""
from pathlib import Path
import base64,copy,hashlib,json,math,subprocess,uuid,zipfile
import numpy as np
from PIL import Image,ImageDraw
import fleet_art_geometry as core
import build_rim162_model as exporter
import zfight_lib  # ZF-1：模型写出前错开同平面、同朝向、露在外面的重叠面（tools/ai/zfight_lib.py）

ROOT=Path(__file__).resolve().parents[2]
RES=ROOT/'src/main/resources/assets/radaraddon'
OUT=ROOT/'docs/ai/assets/radar_feed_redesign'
BASE='b738dde'
PALETTE={'shell':(56,69,80),'rim':(111,124,130),'lining':(74,85,91),'throat':(25,32,37),
         'joint':(40,48,53),'bolt':(151,158,156),'shaft':(80,93,99),'label':(177,151,79)}

def box(name,lo,hi,mat='shell',group='housing'):
    core.box(name,lo,hi,mat,group)

def geometry():
    core.BOXES.clear()
    # FACING remains the radar boresight (-Z); the physical feed illuminates the dish (+Z).
    # Receiver lies outside the reflector. The under-slung fork clears the mouth axis.
    box('outer_back_cap',[5,5,-7],[11,11,-6.3],'shaft','receiver')
    box('receiver_case',[5.4,5.4,-6.3],[10.6,10.6,-.25],'shell','receiver')
    box('throat_flange',[5,5,-.45],[11,11,.35],'rim','neck')
    box('recessed_throat',[6,6,.2],[10,10,.36],'throat','interior')
    for i in range(8):
        z0=.35+i*1.12;z1=z0+1.12;r=2.67+i*.29;t=.5
        box(f'flare_left_{i}',[8-r,8-r,z0],[8-r+t,8+r,z1],'shell','horn')
        box(f'flare_right_{i}',[8+r-t,8-r,z0],[8+r,8+r,z1],'shell','horn')
        box(f'flare_lower_{i}',[8-r+t,8-r,z0],[8+r-t,8-r+t,z1],'lining','horn')
        box(f'flare_upper_{i}',[8-r+t,8+r-t,z0],[8+r-t,8+r,z1],'lining','horn')
    for side in [-1,1]:
        x=8+side*4.65;y=8+side*4.65
        box('rim_side_'+str(side),[x-.35,3,9.25],[x+.35,13,9.8],'rim','mouth_rim')
        box('rim_horizontal_'+str(side),[3.7,y-.35,9.25],[12.3,y+.35,9.8],'rim','mouth_rim')
    for x in [3.4,12.4]:
        for y in [3.4,12.4]:box(f'mouth_fastener_{x}_{y}',[x-.12,y-.12,9.76],[x+.12,y+.12,9.8],'bolt','fasteners')
    for x in [5.6,10.4]:
        for y in [5.6,10.4]:box(f'back_fastener_{x}_{y}',[x-.18,y-.18,-7],[x+.18,y+.18,-6.96],'bolt','fasteners')
    for z in [-5,-3,-1]:
        box('case_rib_left_'+str(z),[5.05,5.6,z],[5.4,10.4,z+.28],'joint','receiver')
        box('case_rib_right_'+str(z),[10.6,5.6,z],[10.95,10.4,z+.28],'joint','receiver')
    # Two narrow arms below the optical/radiating aperture, toward the reflector support.
    for x in [3.45,11.85]:
        box('fork_rail_'+str(x),[x,3,-4.8],[x+.7,3.65,16],'shaft','bracket')
        box('receiver_cradle_'+str(x),[x,3.65,-5.2],[x+.7,5.85,-3.9],'shell','bracket')
    box('cradle_crossbar',[3.45,5.1,-5.2],[12.55,5.75,-3.9],'shaft','bracket')
    box('rear_mount_foot',[3.1,3,14.5],[12.9,4.25,16],'shaft','mount')
    for x in [4.5,11.5]:box('mount_bolt_'+str(x),[x-.22,4.25,15],[x+.22,4.35,15.5],'bolt','mount')
    box('service_label',[7,10.6,-4.8],[9,10.64,-3.1],'label','details')
    # Move the head/cradle outward by half a block; keep the mounting foot at Z=16.
    for b in core.BOXES:
        if b['group']=='mount':
            continue
        if b['name'].startswith('fork_rail_'):
            b['lo'][2]-=8
        else:
            b['lo'][2]-=8;b['hi'][2]-=8

def git_bytes(path):return subprocess.check_output(['git','show',BASE+':'+path],cwd=ROOT)

def old_preview():
    data=json.loads(git_bytes('src/main/resources/assets/radaraddon/models/block/radar_feed.json'))
    im=Image.new('RGBA',(512,512),(0,0,0,0))
    import io
    for offset,name in [(0,'horn'),(16,'shaft')]:
        tex=Image.open(io.BytesIO(git_bytes('src/main/resources/assets/radaraddon/textures/block/radar_feed_'+name+'.png')))
        im.paste(tex,(offset,0))
    boxes=[]
    for i,e in enumerate(data['elements']):
        faces={k:[v+(16 if j%2==0 and f['texture']=='#body' else 0) for j,v in enumerate(f['uv'])] for k,f in e['faces'].items()}
        boxes.append(dict(name='old_'+str(i),lo=e['from'],hi=e['to'],origin=[0,0,0],rotation=0,group='old',faces=faces))
    return boxes,im

def main():
    OUT.mkdir(parents=True,exist_ok=True);geometry()
    for b in core.BOXES:
        b['lo']=[round(v,6) for v in b['lo']];b['hi']=[round(v,6) for v in b['hi']]
    exporter.OUT=OUT;exporter.STEM='radar_feed_v2';exporter.SIZE=core.SIZE=512;exporter.PALETTE=PALETTE
    exporter.uid=lambda s:str(uuid.uuid5(uuid.NAMESPACE_URL,'radaraddon:radar-feed-v2/'+s))
    im=exporter.atlas();boxes=copy.deepcopy(core.BOXES)
    elements=[]
    for b in boxes:
        elements.append({'name':b['name'],'from':b['lo'],'to':b['hi'],
                         'faces':{k:{'uv':[round(v/32,7) for v in uv],'texture':'#feed'} for k,uv in b['faces'].items()}})
    model={'parent':'minecraft:block/block','ambientocclusion':False,
           'textures':{'feed':'radaraddon:block/radar_feed_v2','particle':'radaraddon:block/radar_feed_shaft'},'elements':elements}
    item={'parent':'radaraddon:block/radar_feed','display':{
        'gui':{'rotation':[25,225,0],'translation':[-3.6,1.5,0],'scale':[.68,.68,.68]},
        'ground':{'rotation':[0,0,0],'translation':[0,3,0],'scale':[.35,.35,.35]},
        'fixed':{'rotation':[0,180,0],'translation':[0,0,0],'scale':[.55,.55,.55]},
        'thirdperson_righthand':{'rotation':[75,45,0],'translation':[0,2.5,0],'scale':[.35,.35,.35]},
        'firstperson_righthand':{'rotation':[0,45,0],'translation':[0,0,0],'scale':[.45,.45,.45]}}}
    zfight_lib.fix_data(model)
    (RES/'models/block/radar_feed.json').write_text(json.dumps(model,indent=2)+'\n')
    (RES/'models/item/radar_feed.json').write_text(json.dumps(item,indent=2)+'\n')
    (RES/'blockbench/radar_feed.json').write_text(json.dumps(model,indent=2)+'\n')
    im.save(RES/'textures/block/radar_feed_v2.png')
    exporter.export_bb();exporter.export_obj()
    p=OUT/'radar_feed_v2.bbmodel';bb=json.loads(p.read_text());bb['name']='Radar feed - dark rectangular horn'
    bb['meta']['model_format']='java_block';bb['meta']['box_uv']=False;bb['box_uv']=False
    bb['parent']='minecraft:block/block';bb['java_block_version']='1.20.1';bb['ambientocclusion']=False
    bb.pop('modded_entity_version',None);bb.pop('model_identifier',None)
    for e in bb['elements']:e['box_uv']=False
    bb['textures'][0].update(folder='block',path='radar_feed_v2.png',relative_path='radar_feed_v2.png',id='feed')
    bb['display']=item['display'];p.write_text(json.dumps(bb,indent=2)+'\n')
    (RES/'blockbench/radar_feed.bbmodel').write_bytes(p.read_bytes())
    # Validate source/editor/resource consistency and preserve the six-direction blockstates.
    assert len(elements)==len(bb['elements'])==len(boxes)
    points=np.concatenate([core.world_points(b) for b in boxes]);low=points.min(0);high=points.max(0)
    assert np.all(low>=np.array([3,3,-15])-1e-8) and np.all(high<=np.array([13,13,16])+1e-8)
    assert np.allclose(next(b for b in boxes if b['name']=='rear_mount_foot')['hi'],[12.9,4.25,16])
    assert all(abs(b['hi'][2]-b['lo'][2]-28.8)<1e-6 for b in boxes if b['name'].startswith('fork_rail_'))
    for b,e in zip(boxes,elements):
        assert all(q>p for p,q in zip(b['lo'],b['hi']))
        for face,uv in b['faces'].items():
            assert np.allclose(np.array(e['faces'][face]['uv'])*32,uv,atol=2e-6)
            u0,v0,u1,v1=uv
            assert all(0<=x<512 for x in uv)
            for y in range(math.floor(v0),math.ceil(v1)):
                for x in range(math.floor(u0),math.ceil(u1)):assert im.getpixel((x,y))[3]==255
        # Mouth remains open on its central axis until the recessed back plate.
        if b['hi'][2]>-7.64:assert not (b['lo'][0]<8<b['hi'][0] and b['lo'][1]<8<b['hi'][1])
    statepath='src/main/resources/assets/radaraddon/blockstates/radar_feed.json'
    assert (ROOT/statepath).read_bytes().replace(b'\r\n',b'\n')==git_bytes(statepath).replace(b'\r\n',b'\n')
    assert base64.b64decode(bb['textures'][0]['source'].split(',',1)[1])==(RES/'textures/block/radar_feed_v2.png').read_bytes()
    # Exact old model and texture preview, with fixed same-size framing for comparison.
    old,oldim=old_preview();core.BOXES=boxes
    view=(.85,.55,1)
    sheet=Image.new('RGB',(1600,1050),(18,28,37));d=ImageDraw.Draw(sheet)
    d.text((40,25),'RADAR FEED / RECTANGULAR HORN REDESIGN',font=core.font(32),fill='#e7eef0')
    for x,data,tex,title in [(0,old,oldim,'CURRENT / 2 SOLID BOXES'),(800,boxes,im,'NEW / MOUTH TOWARD REFLECTOR')]:
        core.BOXES=data
        sheet.paste(core.render(tex,view,800,540,horizontal=False,framing_points=np.concatenate([core.world_points(b) for b in old+boxes])),(x,100))
        d.text((x+40,90),title,font=core.font(21),fill='#a7c5ce')
    core.BOXES=boxes
    sheet.paste(core.render(im,(0,0,1),550,350,horizontal=False),(20,680))
    sheet.paste(core.render(im,(1,.3,-.9),970,350,horizontal=False),(600,680))
    d.text((40,660),'DISH SIDE / OPEN HORN',font=core.font(20),fill='#a7c5ce')
    d.text((620,660),'OUTWARD SIDE / BACK + FORK',font=core.font(20),fill='#a7c5ce')
    sheet.save(OUT/'comparison.png')
    core.render(im,view,1000,850,horizontal=False).save(OUT/'preview.png')
    pack=OUT/'Radar_Feed_Redesign_MC1.20.1.zip'
    with zipfile.ZipFile(pack,'w',zipfile.ZIP_DEFLATED) as z:
        z.writestr('pack.mcmeta',json.dumps({'pack':{'pack_format':15,'description':'Radaraddon: dark rectangular radar feed model'}},ensure_ascii=False))
        for rel in ['models/block/radar_feed.json','models/item/radar_feed.json','textures/block/radar_feed_v2.png']:
            z.write(RES/rel,'assets/radaraddon/'+rel)
    with zipfile.ZipFile(pack) as z:
        assert z.testzip() is None and len(z.namelist())==4
        assert z.read('assets/radaraddon/models/block/radar_feed.json')==(RES/'models/block/radar_feed.json').read_bytes()
    report={'cuboids':len(boxes),'bounds_units':[low.tolist(),high.tolist()],'atlas':[512,512],
            'checks':'PASS positive volumes, opaque UV, source/BB/pack consistency, aperture opening, half-block extension, unchanged mounting foot and blockstates',
            'pack_sha256':hashlib.sha256(pack.read_bytes()).hexdigest(),'runtime':'NOT_RUN Minecraft/Blockbench GUI'}
    (OUT/'validation.json').write_text(json.dumps(report,indent=2)+'\n')
    print(json.dumps(report))

if __name__=='__main__':main()
