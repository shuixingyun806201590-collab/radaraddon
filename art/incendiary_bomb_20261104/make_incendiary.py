"""Original incendiary-themed mod art. Visual assets only, no real mechanism."""
from pathlib import Path
import sys,math,json,uuid,copy,base64,io
from collections import Counter
import numpy as np
from PIL import Image,ImageDraw
HERE=Path(__file__).resolve().parent;ROOT=HERE.parents[1]
sys.path.insert(0,str(HERE.parent/'heavy_bomber_bombs_20261104'))
import make_bombs as old
s=old.shared;parts=old.parts
OUT=ROOT/'docs/ai/assets/incendiary_bomb_20261104';SIZE=256
SPEC=dict(id='incendiary_1',label='500KG',length=4.3,radius=.39,fin_radius=.55,mass_class_kg=500)



def paint(style,w,h,p):
    if style=='bodywrap':
        im=Image.new('RGBA',(w,h),'#657153');d=ImageDraw.Draw(im)
        for x in [6,8]:d.rectangle((x,0,x+1,h-1),fill='#bd723f')
        d.line((w-2,0,w-2,h-1),fill='#3e503e');d.line((w-3,0,w-3,h-1),fill='#81906a')
        for lane in [1,5]:
            word=SPEC['label'];start=18
            for j,c in enumerate(word):
                for y,row in enumerate(old.GLYPHS[c].split('/')):
                    for x,on in enumerate(row):
                        px=start+j*4+x if lane==1 else start+len(word)*4-2-(j*4+x)
                        if on=='1':d.point((px,lane*8+1+y),fill='#d0ceb0')
            # Small, readable material-category pictogram, not a real marking.
            fx=44;fy=lane*8
            for y,row in enumerate(['00100','01100','01010','11111','11111','01110']):
                for x,on in enumerate(row):
                    if on=='1':d.point((fx+x,fy+1+y),fill='#d3924f')
        for lane,x in [(0,31),(3,46),(6,20)]:d.line((x,lane*8+3,x+2,lane*8+3),fill='#7c8966')
        return im
    if style=='olive':return Image.new('RGBA',(w,h),'#657153')
    return old.paint(style,w,h,p)

def init():
    s.SIZE=SIZE;s.paint=paint;old.CURRENT=SPEC
    s.uid=lambda n:str(uuid.uuid5(uuid.NAMESPACE_URL,'radaraddon:incendiary-art:'+n))

def model():
    init();m=s.Model();root=m.group('bomb_body',origin=(0,.8,0));tail=m.group('fixed_tail',root);mount=m.group('suspension_lugs',root)
    old.profile(m,'shell',[(-2.15,.08),(-2.03,.23),(-1.76,.36),(-1.40,.39),(.87,.39),(1.22,.29)],root,'olive',True)
    old.profile(m,'nose_cap',[(-2.175,.055),(-2.15,.08)],root,'nose')
    old.profile(m,'tail_collar',[(1.21,.30),(1.32,.30)],tail,'tail')
    old.profile(m,'tail_cone',[(1.31,.29),(1.83,.14),(2.15,.12)],tail,'tail')
    for i in range(4):
        e=parts.prism(m,f'tail_fin_{i}',[(1.30,.24),(1.80,.55),(2.15,.55),(2.15,.10),(1.8,.12)],[-.025,.025],2,tail,'fin')
        a=math.pi/4+i*math.pi/2
        for k,p in e['vertices'].items():
            x,y,z=np.array(p)/16;e['vertices'][k]=[x*16,(.8+y*math.cos(a)-z*math.sin(a))*16,(y*math.sin(a)+z*math.cos(a))*16]
    Y=.8+SPEC['radius']
    for i,x in enumerate([-.45,.30]):
        g=m.group(f'load_lug_{i}',mount)
        m.box(f'lug_{i}_foot',(x-.14,Y-.011,-.1),(x+.14,Y+.044,.1),g,'mount')
        for sign in [-1,1]:
            a=x+sign*.055;m.box(f'lug_{i}_leg_{sign}',(a-.025,Y+.035,-.045),(a+.025,Y+.17,.045),g,'mount')
        m.box(f'lug_{i}_bridge',(x-.08,Y+.145,-.045),(x+.08,Y+.20,.045),g,'mount')
    d=m.data(SPEC['id'])
    for k in ['name','path','relative_path']:d['textures'][0][k]=SPEC['id']+'.png'
    d['art_spec']={'mass_class_kg':500,'mass_origin':'original mod category, not a verified real prototype','explosive_equivalent':None,'art_only':True}
    return d,m.atlas.image

def export(d,tex,name,obj=True):
    tex.save(OUT/(name+'.png'))
    for k in ['name','path','relative_path']:d['textures'][0][k]=name+'.png'
    (OUT/(name+'.bbmodel')).write_text(json.dumps(d,indent=2),encoding='utf-8')
    if obj:
        s.OUT=OUT;s.export_obj(d)
        for ext in ['obj','mtl']:
            p=OUT/('phalanx.'+ext);(OUT/(name+'.'+ext)).write_text(p.read_text().replace('phalanx',name),encoding='utf-8');p.unlink()

def caption(im,title,sub):return old.caption(im,title,sub)



def verify(d,tex):
    ids=[e['uuid'] for e in d['elements']];leaves=[c for g in s.rig.groups(d['outliner']) for c in g['children'] if isinstance(c,str)]
    assert len(ids)==len(set(ids)) and sorted(ids)==sorted(leaves)
    for e in d['elements']:
        for f in e['faces'].values():
            uv=np.array(list(f['uv'].values()) if isinstance(f['uv'],dict) else f['uv']);assert np.isfinite(uv).all() and uv.min()>=0 and uv.max()<=tex.width
    points={e['name']:e['_points']/16 for e in s.scene(d)}
    for i in range(2):assert points[f'lug_{i}_foot'][:,1].min()<1.19
    for i in range(4):assert np.linalg.norm(points[f'tail_fin_{i}'][:,1:]-[.8,0],axis=1).min()<.20
    return dict(elements=len(ids),unique_hierarchy=True,uv_checked=True,lugs_and_fins_contact=True,GUI_game='NOT_RUN')

def stills():
    OUT.mkdir(parents=True,exist_ok=True)
    d,tex=model();export(d,tex,SPEC['id']);report=verify(d,tex)
    caption(s.render(d,tex,[-.28,.35,1],(1300,620)),'燃烧航弹 · 500kg级原创游戏外观','橙色环带 / 火焰图标 / 双短挂耳 / 固定尾翼').save(OUT/'preview.png')
    sheet=Image.new('RGB',(1440,1290),'#dce3e6')
    for i,(view,title) in enumerate([([0,.001,1],'侧视'),([0,1,.001],'俯视'),([-1,.001,0],'前视'),([1,.001,0],'后视'),([0,.001,-1],'反侧'),([-.28,.35,1],'斜视')]):
        sheet.paste(caption(s.render(d,tex,view,(720,350)),title,'同一实际导出模型'),((i%2)*720,(i//2)*430))
    sheet.save(OUT/'views.png')
    (OUT/'validation.json').write_text(json.dumps(report,indent=2),encoding='utf-8');print(report,flush=True)


if __name__=='__main__':stills()
