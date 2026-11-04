"""Three original conventional bomber-bomb art assets. No game weapon logic."""
from pathlib import Path
import sys,math,json,uuid,base64,copy,hashlib,zipfile
import numpy as np
from PIL import Image,ImageDraw,ImageFont
HERE=Path(__file__).resolve().parent;ROOT=HERE.parents[1]
sys.path.insert(0,str(HERE.parent/'phalanx_20261104'))
import build as shared
import structure_parts as parts
SIZE=256;OUT=ROOT/'docs/ai/assets/heavy_bomber_bombs_20261104'
GREEN=['#303b26','#454e30','#59613b','#6e7549','#898d5c']
STEEL=['#364647','#536464','#748582','#9ba79b']
GLYPHS={'K':'101/110/100/110/101','G':'111/100/101/101/111','0':'111/101/101/101/111','1':'010/110/010/010/111','2':'111/001/111/100/111','3':'111/001/111/001/111','4':'101/101/111/001/001','5':'111/100/111/001/111','6':'111/100/111/101/111','7':'111/001/010/010/010','8':'111/101/111/101/111','9':'111/101/111/001/111'}
SPECS=json.loads((HERE/'specs.json').read_text(encoding='utf-8'))
CURRENT=None

def paint(style,w,h,p):
    r=STEEL if style in ('tail','fin','mount','nose') else GREEN
    im=Image.new('RGBA',(w,h),r[2]);d=ImageDraw.Draw(im)
    if style=='bodywrap':
        band=max(3,round(w*.13));d.rectangle((band,0,band+1,h-1),fill='#b0a250');d.line((band,0,band,h-1),fill='#d2c66e')
        if CURRENT['id']=='heavy_3':
            d.line((band+3,0,band+3,h-1),fill='#b0a250');d.line((w-4,0,w-4,h-1),fill='#b0a250')
        d.line((w-1,0,w-1,h-1),fill=GREEN[0]);d.line((w-2,0,w-2,h-1),fill=GREEN[3])
        for x,y in [(w//3,2),(w-12,26),(w//2,44)]:
            d.line((x,y,x+2,y),fill=GREEN[3]);d.point((x+1,y+1),fill=GREEN[3])
        # Opposed readable stencil panels; no prototype text or TNT letters.
        for lane in [1,5]:
            word=CURRENT['label'];x0=max(band+6,(w-len(word)*4)//2)
            for j,c in enumerate(word):
                for y,row in enumerate(GLYPHS[c].split('/')):
                    for x,on in enumerate(row):
                        px=x0+j*4+x if lane==1 else x0+len(word)*4-2-(j*4+x)
                        if on=='1':d.point((px,lane*8+1+y),fill='#c1bd87')
    elif style in ('fin','tail'):
        if min(w,h)>3:
            d.line((0,h-1,w-1,h-1),fill=r[0]);d.line((1,0,w-2,0),fill=r[3])
            if w>8:d.line((w//3,2,w//3+2,2),fill=r[3])
    elif style in ('nose','mount'):
        d.line((0,0,w-1,0),fill=r[3]);d.line((0,h-1,w-1,h-1),fill=r[0])
    return im

def profile(m,name,levels,parent,style,wrap=False):
    verts=[];n=8;cy=.8
    for x,r in levels:
        for i in range(n):
            a=math.pi/8+i*math.pi/4;verts.append([x,cy+r*math.cos(a)/math.cos(math.pi/8),r*math.sin(a)/math.cos(math.pi/8)])
    faces=[list(reversed(range(n))),list(range((len(levels)-1)*n,len(levels)*n))]
    faces += [[j*n+k,j*n+(k+1)%n,(j+1)*n+(k+1)%n,(j+1)*n+k] for j in range(len(levels)-1) for k in range(n)]
    e=parts.mesh(m,name,verts,faces,parent,style)
    if wrap:
        u,v,U,V=m.atlas.tile('bodywrap',round((levels[-1][0]-levels[0][0])*16),64)
        for j in range(len(levels)-1):
            for k in range(n):
                f=e['faces'][str(2+j*n+k)]
                for key in f['vertices']:
                    idx=int(key);ring=idx//n;side=idx%n;x,r=levels[ring]
                    # Independent rows prevent labels from bleeding onto adjacent facets.
                    row=(0 if side==k else 8)
                    if k==5:row=8-row
                    f['uv'][key]=[u+(x-levels[0][0])*16,v+k*8+row]
    return e

def geometry(spec):
    global CURRENT;CURRENT=spec
    shared.SIZE=SIZE;shared.paint=paint;shared.uid=lambda n:str(uuid.uuid5(uuid.NAMESPACE_URL,'radaraddon:bomber:'+spec['id']+':'+n))
    m=shared.Model();root=m.group('bomb_body');tail=m.group('tail_assembly',root);mount=m.group('suspension_lugs',root)
    L=spec['length'];R=spec['radius'];front=-L/2;back=L/2;end=L*.205
    levels=[(front+.07,.05),(front+.20,R*.38),(front+L*.12,R*.76),(front+L*.23,R),(end-.20,R),(end,R*.84)]
    if spec['id']=='heavy_3':levels=[(front+.07,.07),(front+.23,R*.42),(front+.48,R*.78),(front+.86,R),(end-.23,R),(end,R*.91)]
    profile(m,'shell',levels,root,'olive',True)
    profile(m,'nose_cap',[(front,.028),(front+.07,levels[0][1])],root,'nose')
    profile(m,'tail_collar',[(end-.012,levels[-1][1]+.01),(end+.10,levels[-1][1]+.01)],tail,'tail')
    tipradius=R*.35
    profile(m,'tail_cone',[(end+.09,levels[-1][1]),(back-.39,tipradius)],tail,'tail')
    profile(m,'tail_hub',[(back-.40,tipradius),(back,tipradius*.89)],tail,'tail')
    span=spec['fin_radius'];finstart=end+.13
    for i in range(4):
        polygon=[(finstart,R*.48),(back-.43,span),(back,span),(back,tipradius*.78),(back-.38,tipradius*.78)]
        if spec['id']=='heavy_3':polygon=[(finstart,R*.55),(back-.62,span),(back,span),(back,tipradius*.78),(back-.38,tipradius*.78)]
        e=parts.prism(m,f'tail_fin_{i}',polygon,[-.025,.025],2,tail,'fin')
        angle=math.pi/4+i*math.pi/2
        for key,p in e['vertices'].items():
            x,y,z=np.array(p)/16;e['vertices'][key]=[x*16,(.8+y*math.cos(angle)-z*math.sin(angle))*16,(y*math.sin(angle)+z*math.cos(angle))*16]
    # Reuse the accepted game-art interface, not real aircraft lug dimensions.
    for i,x in enumerate([-.45,.30]):
        g=m.group(f'load_lug_{i}',mount);Y=.8+R
        m.box(f'lug_{i}_foot',(x-.14,Y-.011,-.10),(x+.14,Y+.044,.10),g,'mount')
        for sign in [-1,1]:
            a=x+sign*.055;m.box(f'lug_{i}_leg_{sign}',(a-.025,Y+.035,-.045),(a+.025,Y+.17,.045),g,'mount')
        m.box(f'lug_{i}_bridge',(x-.08,Y+.145,-.045),(x+.08,Y+.20,.045),g,'mount')
    d=m.data(spec['id'])
    for key in ['name','path','relative_path']:d['textures'][0][key]=spec['id']+'.png'
    return d,m.atlas.image

def caption(im,title,sub):
    out=Image.new('RGB',(im.width,im.height+80),'#dce3e6');out.paste(im,(0,80));dr=ImageDraw.Draw(out)
    font=lambda n:ImageFont.truetype('C:/Windows/Fonts/msyh.ttc',n)
    dr.text((24,9),title,font=font(25),fill='#293f4a');dr.text((24,47),sub,font=font(16),fill='#536a75');return out

def validate(d,tex,spec):
    ids=[e['uuid'] for e in d['elements']];assert len(ids)==len(set(ids))
    leaves=[c for g in shared.rig.groups(d['outliner']) for c in g['children'] if isinstance(c,str)];assert sorted(ids)==sorted(leaves)
    for e in d['elements']:
        for f in e['faces'].values():
            uv=np.array(list(f['uv'].values()) if isinstance(f['uv'],dict) else f['uv'])
            assert np.isfinite(uv).all() and uv.min()>=0 and uv.max()<=SIZE
    scene={e['name']:e['_points']/16 for e in shared.scene(d)}
    for i in range(4):assert np.count_nonzero(np.linalg.norm(scene[f'tail_fin_{i}'][:,1:]-[.8,0],axis=1)<spec['radius']*.35)>=4
    for i in range(2):assert scene[f'lug_{i}_foot'][:,1].min()<.8+spec['radius']
    assert base64.b64decode(d['textures'][0]['source'].split(',')[1])==(OUT/(spec['id']+'.png')).read_bytes()
    pts=np.concatenate(list(scene.values()));bounds=(pts.max(0)-pts.min(0)).round(4).tolist()
    return dict(elements=len(ids),bounds_blocks=bounds,fins=4,lugs=2,lug_pitch_blocks=.75,lug_interface_center_y=.8+spec['radius']+.10,uv_checked=True,fin_root_and_lug_contact_checked=True,embedded_texture_matches=True,GUI_game='NOT_RUN')

def six_scene(datasets):
    atlas=Image.new('RGBA',(512,512));combined=copy.deepcopy(datasets[0][1]);combined['elements']=[];combined['outliner']=[];combined['name']='six_bombs_display';combined['model_identifier']=combined['name']
    for i,(spec,d,tex) in enumerate(datasets):
        du,dv=(i%2)*256,(i//2)*256;atlas.paste(tex,(du,dv))
        for j in range(2):
            q=copy.deepcopy(d);groups=list(shared.rig.groups(q['outliner']));mapping={n['uuid']:str(uuid.uuid5(uuid.NAMESPACE_URL,f'heavy-display:{i}:{j}:'+n['uuid'])) for n in q['elements']+groups}
            delta=np.array([(j-.5)*5.9,0,(i-1)*1.8])*16
            for e in q['elements']:
                e['uuid']=mapping[e['uuid']];e['name']=f'{i}_{j}_'+e['name'];e['origin']=(np.array(e['origin'])+delta).tolist()
                if e['type']=='mesh':e['vertices']={k:(np.array(v)+delta).tolist() for k,v in e['vertices'].items()}
                else:
                    for k in ['from','to']:e[k]=(np.array(e[k])+delta).tolist()
                for f in e['faces'].values():
                    if isinstance(f['uv'],dict):f['uv']={k:[v[0]+du,v[1]+dv] for k,v in f['uv'].items()}
                    else:f['uv']=[v+([du,dv][k%2]) for k,v in enumerate(f['uv'])]
            for g in groups:
                g['uuid']=mapping[g['uuid']];g['origin']=(np.array(g['origin'])+delta).tolist();g['name']=f'{i}_{j}_'+g['name'];g['children']=[mapping[c] if isinstance(c,str) else c for c in g['children']]
            combined['elements']+=q['elements'];combined['outliner']+=q['outliner']
    import io
    b=io.BytesIO();atlas.save(b,format='PNG');combined['resolution']={'width':512,'height':512};t=combined['textures'][0]
    for k in ['name','path','relative_path']:t[k]='six_bombs_display.png'
    for k in ['width','height','uv_width','uv_height']:t[k]=512
    t['source']='data:image/png;base64,'+base64.b64encode(b.getvalue()).decode()
    ids=[e['uuid'] for e in combined['elements']]
    assert len(ids)==len(set(ids)) and len(combined['outliner'])==6
    poses=shared.scene(combined);boxes=[]
    for i in range(3):
        for j in range(2):
            pts=np.concatenate([e['_points'] for e in poses if e['name'].startswith(f'{i}_{j}_')]);boxes.append((pts.min(0),pts.max(0)))
    for i,(a,b) in enumerate(boxes):
        for c,d in boxes[i+1:]:assert np.any(b<=c) or np.any(d<=a),'Display payloads overlap'
    for e in combined['elements']:
        for f in e['faces'].values():
            uv=np.array(list(f['uv'].values()) if isinstance(f['uv'],dict) else f['uv'])
            assert np.isfinite(uv).all() and uv.min()>=0 and uv.max()<=512
    (OUT/'six_bombs_display.bbmodel').write_text(json.dumps(combined,indent=2),encoding='utf-8');atlas.save(OUT/'six_bombs_display.png')
    shared.SIZE=512
    caption(shared.render(combined,atlas,[.30,.85,1],(1400,950)),'三档常规航弹 · 每档两枚','六枚陈列预览；不是新增挂架或既有舱位适配证明').save(OUT/'six_bombs_preview.png')
    shared.SIZE=SIZE

def main():
    OUT.mkdir(parents=True,exist_ok=True);datasets=[];reports={}
    for spec in SPECS:
        d,tex=geometry(spec);ident=spec['id'];tex.save(OUT/(ident+'.png'));(OUT/(ident+'.bbmodel')).write_text(json.dumps(d,indent=2),encoding='utf-8')
        shared.OUT=OUT;shared.export_obj(d)
        for ext in ['obj','mtl']:
            p=OUT/('phalanx.'+ext);(OUT/(ident+'.'+ext)).write_text(p.read_text().replace('phalanx',ident),encoding='utf-8');p.unlink()
        d=json.loads((OUT/(ident+'.bbmodel')).read_text(encoding='utf-8'))
        reports[ident]=validate(d,tex,spec);datasets.append((spec,d,tex))
        caption(shared.render(d,tex,[.28,.42,1],(1200,610)),spec['title']+' · '+spec['label'],'连续八面弹体 / 四翼 / 标准游戏挂耳').save(OUT/(ident+'_preview.png'))
        sheet=Image.new('RGB',(1440,1500),'#dce3e6')
        for i,(view,label) in enumerate([([0,.001,1],'侧视'),([0,1,.001],'俯视'),([-1,.001,0],'前视'),([1,.001,0],'后视'),([0,.001,-1],'反侧文字'),([.28,.42,1],'斜视')]):
            im=caption(shared.render(d,tex,view,(720,420)),spec['label']+' / '+label,'同一实际导出模型');sheet.paste(im,((i%2)*720,(i//2)*500))
        sheet.save(OUT/(ident+'_views.png'))
    bounds=np.concatenate([b['_points'] for _,d,_ in datasets for b in shared.scene(d)])
    sheet=Image.new('RGB',(1400,1170),'#dce3e6')
    for i,(spec,d,tex) in enumerate(datasets):
        im=caption(shared.render(d,tex,[.17,.32,1],(1400,310),bounds=bounds),spec['title']+' · '+spec['label'],'同视角 / 同缩放 · 原型仅用于外观参考');sheet.paste(im,(0,i*390))
    sheet.save(OUT/'three_sizes.png');six_scene(datasets)
    (OUT/'validation.json').write_text(json.dumps(reports,indent=2),encoding='utf-8')
    (OUT/'mount_interfaces.json').write_text(json.dumps({s['id']:{'axis':'X, nose=-X','lug_x':[-.45,.30],'lug_center_y':.8+s['radius']+.10,'lug_z':0,'hole_geometry':'same game-art lug dimensions as accepted 110KG model','old_six_bay_fit':'NOT_VERIFIED; no automatic shrinking'} for s in SPECS},indent=2),encoding='utf-8')
    print(json.dumps(reports),flush=True)

if __name__=='__main__':main()
