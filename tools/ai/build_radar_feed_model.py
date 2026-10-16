"""Native Java-block model redesign; isolated client resource pack and editable source."""
from pathlib import Path
import base64,copy,hashlib,json,math,subprocess,uuid,zipfile
import numpy as np
from PIL import Image,ImageDraw
import fleet_art_geometry as core
import build_rim162_model as exporter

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
    # Match old installation bounds [3,3,-7]..[13,13,16], bore center [8,8].
    box('rear_mount_flange',[4,4,14.5],[12,12,16],'shaft','mount')
    box('rear_gasket',[4.25,4.25,14.15],[11.75,11.75,14.5],'joint','mount')
    box('receiver_neck',[5.4,5.4,3.0],[10.6,10.6,14.15],'shaft','neck')
    box('neck_front_flange',[5,5,2.4],[11,11,3.25],'rim','neck')
    box('recessed_throat',[6,6,2.25],[10,10,2.4],'throat','interior')
    # Ring sections with finite thickness. Empty aperture faces north (-Z).
    for i in range(8):
        z0=-6.5+i*1.12;z1=z0+1.12
        r=4.7-i*.29;t=.5
        box(f'flare_left_{i}',[8-r,8-r,z0],[8-r+t,8+r,z1],'shell','horn')
        box(f'flare_right_{i}',[8+r-t,8-r,z0],[8+r,8+r,z1],'shell','horn')
        box(f'flare_lower_{i}',[8-r+t,8-r,z0],[8+r-t,8-r+t,z1],'lining','horn')
        box(f'flare_upper_{i}',[8-r+t,8+r-t,z0],[8+r-t,8+r,z1],'lining','horn')
    for side in [-1,1]:
        x=8+side*4.65;y=8+side*4.65
        box('rim_side_'+str(side),[x-.35,3,-7],[x+.35,13,-6.45],'rim','mouth_rim')
        box('rim_horizontal_'+str(side),[3.7,y-.35,-7],[12.3,y+.35,-6.45],'rim','mouth_rim')
    for x in [3.4,12.4]:
        for y in [3.4,12.4]:box(f'mouth_fastener_{x}_{y}',[x-.12,y-.12,-7],[x+.12,y+.12,-6.96],'bolt','fasteners')
    for x in [4.6,11.4]:
        for y in [4.6,11.4]:box(f'mount_fastener_{x}_{y}',[x-.22,y-.22,14.05],[x+.22,y+.22,14.15],'bolt','fasteners')
    for z in [6.3,8.3,10.3,12.3]:
        box('neck_cooling_left_'+str(z),[5.05,5.6,z],[5.4,10.4,z+.28],'joint','neck')
        box('neck_cooling_right_'+str(z),[10.6,5.6,z],[10.95,10.4,z+.28],'joint','neck')
    box('support_foot',[5.1,3.75,7],[10.9,4.55,12.8],'shaft','bracket')
    for x in [5.5,10.1]:box('support_web_'+str(x),[x,4.55,7.8],[x+.4,5.4,12],'shell','bracket')
    box('service_label',[7,10.6,9.6],[9,10.64,11.3],'label','details')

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
        'gui':{'rotation':[25,225,0],'translation':[0,0,0],'scale':[.85,.85,.85]},
        'ground':{'rotation':[0,0,0],'translation':[0,3,0],'scale':[.35,.35,.35]},
        'fixed':{'rotation':[0,180,0],'translation':[0,0,0],'scale':[.55,.55,.55]},
        'thirdperson_righthand':{'rotation':[75,45,0],'translation':[0,2.5,0],'scale':[.35,.35,.35]},
        'firstperson_righthand':{'rotation':[0,45,0],'translation':[0,0,0],'scale':[.45,.45,.45]}}}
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
    assert np.all(low>=np.array([3,3,-7])-1e-8) and np.all(high<=np.array([13,13,16])+1e-8)
    for b,e in zip(boxes,elements):
        assert all(q>p for p,q in zip(b['lo'],b['hi']))
        for face,uv in b['faces'].items():
            assert np.allclose(np.array(e['faces'][face]['uv'])*32,uv,atol=2e-6)
            u0,v0,u1,v1=uv
            assert all(0<=x<512 for x in uv)
            for y in range(math.floor(v0),math.ceil(v1)):
                for x in range(math.floor(u0),math.ceil(u1)):assert im.getpixel((x,y))[3]==255
        # Mouth remains open on its central axis until the recessed back plate.
        if b['lo'][2]<2.25:assert not (b['lo'][0]<8<b['hi'][0] and b['lo'][1]<8<b['hi'][1])
    statepath='src/main/resources/assets/radaraddon/blockstates/radar_feed.json'
    assert (ROOT/statepath).read_bytes().replace(b'\r\n',b'\n')==git_bytes(statepath).replace(b'\r\n',b'\n')
    assert base64.b64decode(bb['textures'][0]['source'].split(',',1)[1])==(RES/'textures/block/radar_feed_v2.png').read_bytes()
    # Exact old model and texture preview, with fixed same-size framing for comparison.
    old,oldim=old_preview();core.BOXES=boxes
    view=(.85,.55,-1)
    sheet=Image.new('RGB',(1600,1050),(18,28,37));d=ImageDraw.Draw(sheet)
    d.text((40,25),'RADAR FEED / RECTANGULAR HORN REDESIGN',font=core.font(32),fill='#e7eef0')
    for x,data,tex,title in [(0,old,oldim,'CURRENT / 2 SOLID BOXES'),(800,boxes,im,'NEW / RECESSED APERTURE')]:
        core.BOXES=data
        sheet.paste(core.render(tex,view,800,540,horizontal=False,framing_points=np.concatenate([core.world_points(b) for b in old+boxes])),(x,100))
        d.text((x+40,90),title,font=core.font(21),fill='#a7c5ce')
    core.BOXES=boxes
    sheet.paste(core.render(im,(0,0,-1),550,350,horizontal=False),(20,680))
    sheet.paste(core.render(im,(1,.3,.9),970,350,horizontal=False),(600,680))
    d.text((40,660),'FRONT / OPEN HORN',font=core.font(20),fill='#a7c5ce')
    d.text((620,660),'REAR / MOUNT + SUPPORT',font=core.font(20),fill='#a7c5ce')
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
            'checks':'PASS positive volumes, opaque UV, source/BB/pack consistency, aperture opening, original mounting bounds and blockstates',
            'pack_sha256':hashlib.sha256(pack.read_bytes()).hexdigest(),'runtime':'NOT_RUN Minecraft/Blockbench GUI'}
    (OUT/'validation.json').write_text(json.dumps(report,indent=2)+'\n')
    print(json.dumps(report))

if __name__=='__main__':main()
