"""Original mod art: conventional cluster canisters and illustrative opening.
All dimensions, internal samples and timing are artistic game units, not engineering.
"""
from pathlib import Path
import sys, math, json, uuid, copy, base64
import numpy as np
from PIL import Image, ImageDraw, ImageFont
HERE=Path(__file__).resolve().parent; ROOT=HERE.parents[1]
sys.path.insert(0,str(HERE.parent/'heavy_bomber_bombs_20261104'))
import make_bombs as old
s=old.shared; parts=old.parts
OUT=ROOT/'docs/ai/assets/unguided_cluster_20261104'
SPECS=[dict(id='cluster_1',mass=250,label='250KG',length=3.5,radius=.29,fin_radius=.43,rows=3),
       dict(id='cluster_2',mass=500,label='500KG',length=4.2,radius=.39,fin_radius=.55,rows=4),
       dict(id='cluster_3',mass=1000,label='1000KG',length=4.9,radius=.49,fin_radius=.67,rows=5)]
CURRENT=None; SIZE=256; DURATION=4

def paint(style,w,h,p):
    if style.startswith('panel_'):
        side=int(style.split('_')[1]); im=Image.new('RGBA',(w,h),'#61684a'); d=ImageDraw.Draw(im)
        d.line((0,0,0,h-1),fill='#89916c');d.line((w-1,0,w-1,h-1),fill='#414b36')
        band=3;d.rectangle((band,0,band+1,h-1),fill='#b3a360')
        if side in (1,5):
            word=CURRENT['label'];start=max(7,(w-len(word)*4)//2);top=max(0,(h-5)//2)
            for j,c in enumerate(word):
                for y,row in enumerate(old.GLYPHS[c].split('/')):
                    for x,on in enumerate(row):
                        px=start+j*4+x if side==1 else start+len(word)*4-2-(j*4+x)
                        if on=='1':d.point((px,top+y),fill='#d1cca0')
        elif side in (0,3,6):
            d.line((w-7,2,w-4,2),fill='#77825b');d.line((w-7,3,w-6,3),fill='#77825b')
        return im
    if style=='inner':
        im=Image.new('RGBA',(w,h),'#384740');d=ImageDraw.Draw(im);d.line((0,0,w-1,0),fill='#64746a');return im
    if style=='sub':
        im=Image.new('RGBA',(w,h),'#7b8263');d=ImageDraw.Draw(im);d.line((0,0,w-1,0),fill='#b0b38a');d.line((0,h-1,w-1,h-1),fill='#465542');return im
    return old.paint(style,w,h,p)

def arc(m,name,x0,x1,R,thick,quarter,parent,style='olive',panel=False):
    # A watertight annular sector. Correct explicit winding for the inner wall;
    # a convex-centroid heuristic alone flips that concave surface incorrectly.
    angles=[math.pi/8+(quarter*2+i)*math.pi/4 for i in range(3)]
    poly=[(.8+R*math.cos(a)/math.cos(math.pi/8),R*math.sin(a)/math.cos(math.pi/8)) for a in angles]
    poly +=[(.8+(R-thick)*math.cos(a)/math.cos(math.pi/8),(R-thick)*math.sin(a)/math.cos(math.pi/8)) for a in reversed(angles)]
    verts=[[x,y,z] for x in [x0,x1] for y,z in poly];n=len(poly)
    # Split concave end faces into convex quads, so OBJ triangulators cannot
    # fan-fill the empty center of the shell / tail ring.
    caps=[[i,i+1,n-2-i,n-1-i] for i in range(2)]
    faces=[list(reversed(c)) for c in caps]+[[k+n for k in c] for c in caps]
    faces +=[[i,(i+1)%n,(i+1)%n+n,i+n] for i in range(n)]
    e=parts.mesh(m,name,verts,faces,parent,style)
    for f,keys in zip(e['faces'].values(),faces):f['vertices']=[str(k) for k in keys]
    for j in range(2):
        k=quarter*2+j;f=e['faces'][str(4+j)]
        u,v,U,V=m.atlas.tile(f'panel_{k}' if panel else style,(x1-x0)*16,R*.83*16)
        for key in f['vertices']:
            idx=int(key);row=0 if idx%n==j else 1
            if k==5:row=1-row
            f['uv'][key]=[u+(U-u)*(idx//n),v+(V-v)*row]
    if panel:
        for fidx in [7,8]:
            f=e['faces'][str(fidx)];u,v,U,V=m.atlas.tile('inner',(x1-x0)*16,R*.83*16)
            for j,key in enumerate(f['vertices']):f['uv'][key]=[[u,v],[U,v],[U,V],[u,V]][j]
    return e

def geometry(spec):
    global CURRENT;CURRENT=spec;old.CURRENT=spec;s.SIZE=SIZE;s.paint=paint
    s.uid=lambda name:str(uuid.uuid5(uuid.NAMESPACE_URL,'radaraddon:cluster:'+spec['id']+':'+name))
    m=s.Model();root=m.group('canister');R=spec['radius'];L=spec['length'];front=-L/2;back=L/2
    x0=front+.43;x1=back-.70;channels={};centers=[]
    nose=m.group('nose_section',root);tail=m.group('fixed_tail',root)
    old.profile(m,'nose',[(front,.06),(front+.12,R*.61),(front+.32,R*.96),(x0,R)],nose,'olive')
    old.profile(m,'nose_button',[(front-.025,.035),(front,.055)],nose,'nose')
    old.profile(m,'rear_body',[(x1,R),(back-.18,R*.90),(back,R*.77)],tail,'tail')
    for q in range(4):
        g=m.group(f'casing_panel_{q}',root,(0,.8,0));arc(m,'shell' if q==0 else f'shell_{q}',x0,x1,R,.035,q,g,panel=True)
        a=math.pi/8+(q*2+1)*math.pi/4;direction=np.array([0,math.cos(a),math.sin(a)])
        channels[g['name']]={'position':[(0,[0,0,0]),(.9,[0,0,0]),(1.65,(direction*1.4*16).tolist()),(4,(direction*3.2*16).tolist())]}
    # Short, accepted two-lug game interface on the upper shell panel.
    mount=m.group('suspension_lugs',m.named['casing_panel_3']);Y=.8+R
    for i,x in enumerate([-.45,.30]):
        g=m.group(f'load_lug_{i}',mount)
        m.box(f'lug_{i}_foot',(x-.14,Y-.011,-.10),(x+.14,Y+.044,.10),g,'mount')
        for sign in [-1,1]:
            a=x+sign*.055;m.box(f'lug_{i}_leg_{sign}',(a-.025,Y+.035,-.045),(a+.025,Y+.17,.045),g,'mount')
        m.box(f'lug_{i}_bridge',(x-.08,Y+.145,-.045),(x+.08,Y+.20,.045),g,'mount')
    # Four broad connected fins and a genuinely open tail ring.
    F=spec['fin_radius']
    for i in range(4):
        e=parts.prism(m,f'fixed_fin_{i}',[(x1+.04,R*.82),(back-.30,F),(back-.06,F),(back-.06,R*.73)],[-.021,.021],2,tail,'fin')
        a=math.pi/4+i*math.pi/2
        for key,p in e['vertices'].items():
            x,y,z=np.array(p)/16;e['vertices'][key]=[x*16,(.8+y*math.cos(a)-z*math.sin(a))*16,(y*math.sin(a)+z*math.cos(a))*16]
        arc(m,f'tail_ring_{i}',back-.30,back-.06,F,.04,i,tail,'tail')
    # Mod-only display samples; no real packaging/mechanism is reconstructed.
    sr=.068 if spec['mass']==250 else .082;length=.29
    for row,x in enumerate(np.linspace(x0+.25,x1-.25,spec['rows'])):
        for lane,sign in enumerate([-1,1]):
            n=row*2+lane;c=np.array([x,.8,sign*R*.38]);centers.append(c.tolist())
            g=m.group(f'sample_{n:02d}',root,c)
            parts.octagon(m,f'sub_body_{n:02d}',c,sr,length,'x',g,'sub')
            parts.octagon(m,f'sub_end_{n:02d}',c+[length/2,0,0],sr*.84,.035,'x',g,'tail')
            start=1.85+row*.055;end=4;times=[start,start+.30,start+.70,start+1.10,end]
            path=[(0,[0,0,0])]
            for t in times:
                u=t-start;path.append((t,[(row-(spec['rows']-1)/2)*u*.16*16,-u*u*.85*16,sign*u*.34*16]))
            channels[g['name']]={'position':path,'rotation':[(0,[0,0,0]),(start,[0,0,0]),(4,[0,0,-42]) ]}
    d=m.data(spec['id']);s.rig.clip(d,'open_and_disperse',DURATION,channels)
    for k in ['name','path','relative_path']:d['textures'][0][k]=spec['id']+'.png'
    d['cluster_art']={'mass_class_kg':spec['mass'],'not_explosive_equivalent':True,'guidance':'unguided_visual','sample_count':len(centers),'sample_centers':centers,'sample_radius':sr,'sample_length':length,'shell_x':[x0,x1],'shell_thickness':.035,'opening_start':.9,'opening_clear':1.65,'first_sample_release':1.85,'art_only':True}
    return d,m.atlas.image

def caption(im,title,sub):return old.caption(im,title,sub)

def export(d,name):
    (OUT/(name+'.bbmodel')).write_text(json.dumps(d,indent=2),encoding='utf-8');s.OUT=OUT;s.export_obj(d)
    for ext in ['obj','mtl']:
        p=OUT/('phalanx.'+ext);(OUT/(name+'.'+ext)).write_text(p.read_text().replace('phalanx',name),encoding='utf-8');p.unlink()

def verify(d,tex,spec):
    ids=[e['uuid'] for e in d['elements']];leaves=[c for g in s.rig.groups(d['outliner']) for c in g['children'] if isinstance(c,str)]
    assert len(ids)==len(set(ids)) and sorted(ids)==sorted(leaves)
    for e in d['elements']:
        for f in e['faces'].values():
            uv=np.array(list(f['uv'].values()) if isinstance(f['uv'],dict) else f['uv']);assert np.isfinite(uv).all() and uv.min()>=0 and uv.max()<=SIZE
    a=d['cluster_art'];R=spec['radius'];scene0={e['name']:e['_points']/16 for e in s.scene(d)}
    subs=[k for k in scene0 if k.startswith('sub_')];shells=[k for k in scene0 if k.startswith('shell')]
    for k in subs:
        p=scene0[k];assert p[:,0].min()>a['shell_x'][0] and p[:,0].max()<a['shell_x'][1]
        assert np.max(np.linalg.norm(p[:,1:]-[.8,0],axis=1))<R-a['shell_thickness']
    for i in range(2):assert scene0[f'lug_{i}_foot'][:,1].min()<.8+R
    # The displayed shell is hollow and sealed when closed; open before samples move.
    for t in np.linspace(1.85,4,65):
        sc={e['name']:e['_points']/16 for e in s.scene(d,d['animations'][0],float(t))}
        for k in subs:
            p=sc[k]
            for q in shells:
                b=sc[q];assert np.any(p.max(0)<b.min(0)) or np.any(b.max(0)<p.min(0)),('sample crosses shell',t,k,q)
    assert base64.b64decode(d['textures'][0]['source'].split(',')[1])==(OUT/(spec['id']+'.png')).read_bytes()
    pts=np.concatenate(list(scene0.values()))
    return dict(elements=len(ids),mass_class_kg=spec['mass'],visual_samples=len(subs)//2,bounds_xyz=(pts.max(0)-pts.min(0)).round(4).tolist(),uv_and_hierarchy=True,initial_samples_inside=True,open_shell_clearance_65_poses=True,embedded_texture_matches=True,GUI_game='NOT_RUN')

def stills():
    OUT.mkdir(parents=True,exist_ok=True);items=[];reports={}
    (HERE/'specs.json').write_text(json.dumps(SPECS,indent=2),encoding='utf-8')
    for spec in SPECS:
        d,tex=geometry(spec);name=spec['id'];tex.save(OUT/(name+'.png'));export(d,name);reports[name]=verify(d,tex,spec);items.append((spec,d,tex))
        caption(s.render(d,tex,[-.3,.36,1],(1200,550)),f"{spec['mass']} kg 级 · 常规无制导集束航弹",'整弹重量级 / 固定尾翼 / 双短挂耳 / 原创游戏模型').save(OUT/(name+'_preview.png'))
        sheet=Image.new('RGB',(1440,1290),'#dce3e6')
        for j,(view,title) in enumerate([([0,.001,1],'侧视'),([0,1,.001],'俯视'),([-1,.001,0],'前视'),([1,.001,0],'后视'),([0,.001,-1],'反侧标字'),([-.3,.36,1],'斜视')]):
            sheet.paste(caption(s.render(d,tex,view,(720,350)),f"{spec['mass']} kg / {title}",'实际导出几何'),((j%2)*720,(j//2)*430))
        sheet.save(OUT/(name+'_views.png'));print(name,reports[name],flush=True)
    bounds=np.concatenate([e['_points'] for _,d,_ in items for e in s.scene(d)])
    sheet=Image.new('RGB',(1350,1080),'#dce3e6')
    for i,(spec,d,tex) in enumerate(items):
        sheet.paste(caption(s.render(d,tex,[-.18,.35,1],(1350,280),bounds=bounds),f"{spec['mass']} kg 级 · 无制导集束航弹",'同视角、同缩放；数字为整弹重量级'),(0,i*360))
    sheet.save(OUT/'three_sizes.png');(OUT/'validation.json').write_text(json.dumps(reports,indent=2),encoding='utf-8')

def motions():
    s.SIZE=SIZE
    for spec in SPECS:
        name=spec['id'];d=json.loads((OUT/(name+'.bbmodel')).read_text());tex=Image.open(OUT/(name+'.png'));anim=d['animations'][0]
        bounds=np.concatenate([e['_points'] for t in [0,2.6,4] for e in s.scene(d,anim,t)])
        frames=[]
        for t in np.linspace(0,4,49):
            stage='闭合弹体' if t<.9 else '母弹分瓣开舱' if t<1.85 else '子弹依次散布'
            im=caption(s.render(d,tex,[-.25,.3,1],(850,650),clip=anim,t=float(t),bounds=bounds),f"{spec['mass']} kg 级 / {stage}",'美术动作演示 · 子弹数量与运动不代表现实参数')
            frames.append(im.convert('P',palette=Image.Palette.ADAPTIVE,colors=128))
        frames[0].save(OUT/(name+'_opening.gif'),save_all=True,append_images=frames[1:]+[frames[-1]]*8,duration=80,loop=0,disposal=2)
        sheet=Image.new('RGB',(1275,730),'#dce3e6')
        for j,i in enumerate([0,14,20,27,36,48]):sheet.paste(frames[i].convert('RGB').resize((425,365)),((j%3)*425,(j//3)*365))
        sheet.save(OUT/(name+'_storyboard.png'));print(name,'animation done',flush=True)

if __name__=='__main__':
    if '--animate' not in sys.argv:stills()
    if '--still' not in sys.argv:motions()
