"""Orthographic review from the actual SAM suit face lists and UV atlases (CPU, no game launch)."""
from pathlib import Path
import json
import math
import sys
import numpy as np
from PIL import Image, ImageDraw, ImageFont
from bionic_uniform import ASSETS

OUTPUT=ASSETS.parents[4]/'build/bionic-art'


def rot(axis,angle):
    x=np.eye(3)
    a,b=(axis+1)%3,(axis+2)%3
    x[a,a]=x[b,b]=math.cos(math.radians(angle))
    x[b,a]=math.sin(math.radians(angle))
    x[a,b]=-x[b,a]
    return x


def transform(faces,matrix):
    faces[:,:,:3]=faces[:,:,:3]@matrix[:3,:3].T+matrix[:3,3]
    faces[:,:,5:]=faces[:,:,5:]@matrix[:3,:3].T


def infantry(model,skin,bones,rig=None):
    def walk(n):
        yield n
        for child in n['children']: yield from walk(child)
    root=json.loads((ASSETS/'sam_models'/(model+'.json')).read_bytes())['nodes'][0]
    texture=np.asarray(Image.open(ASSETS/'textures/sam'/(skin+'.png')).convert('RGB'))
    for n in walk(root):
        bone=n['name']
        if bone not in bones: continue
        faces=np.array(n['q'],float).reshape(-1,4,8)
        faces[:,:,:3]*=16
        if rig is not None: transform(faces,rig[bone])
        for face in faces: yield face,texture,False


def mask(lod,rig):
    # Same existing infantry mesh, atlas, head attachment and 1.5 block offset as SoldierWardrobe.mask.
    node=json.loads((ASSETS/'sam_models/gas_mask.json').read_bytes())['nodes'][lod]
    tex=np.asarray(Image.open(ASSETS/'textures/entity/gas_mask.png').convert('RGB'))
    assert not any(node['r']) and not node['children']
    faces=np.array(node['q'],float).reshape(-1,4,8)
    faces[:,:,:3]=faces[:,:,:3]*16+[0,24,0]
    if rig is not None: transform(faces,rig['head'])
    for face in faces: yield face,tex,False


def load(name,lod=0,role=True,rig=None,kind='rifle',heads=False,bare=False,fallout=False):
    # drawDressed and drawSuit both use this part of the active weapon rig.
    model='soldier_'+kind+'_rigs_hold'
    masked=not bare and (name=='bionic_walker' or fallout)
    yield from infantry(model,model,('head',) if masked else ('head','nose'),rig)
    if bare: return
    if name=='dress_grove':
        yield from infantry(name,name+'_red',('hat',),rig)
        return
    groups=json.loads((ASSETS/'sam_models'/(name+'.json')).read_bytes())['groups']
    tex=np.asarray(Image.open(ASSETS/'textures/sam'/(name+'.png')).convert('RGBA'))
    for group in sorted(groups,key=lambda g:g['bone']=='visor'):
        if not group['min']<=lod<=group['max'] or group['role'] and not role:
            continue
        bone=group['bone']
        if heads and bone not in ('hat','visor','respirator'): continue
        if masked and bone in ('visor','respirator'): continue
        faces=np.array(group['q']).reshape(-1,4,8)
        faces[:,:,:3]*=16
        if rig is not None:
            transform(faces,rig['hat' if bone in ('visor','respirator') else bone])
        elif 'arm' in bone:
            sign=-1 if bone.startswith('right') else 1
            pivot=np.array([sign*5,22,0])
            matrix=rot(2,sign*4)
            faces[:,:,:3]=(faces[:,:,:3]-pivot)@matrix.T+pivot
            faces[:,:,5:]=faces[:,:,5:]@matrix.T
        for face in faces:
            yield face,tex,group['lit']
    if masked: yield from mask(lod,rig)


def posed(suit,kind,clip,tick):
    """Sample the same source skeleton, launch tracks and held-item subtree used by SamNode."""
    model='soldier_'+kind+'_rigs_'
    def read(k):
        return json.loads((ASSETS/'sam_models'/(model+k+'.json')).read_bytes())['nodes'][0]
    def sample(key,base):
        if not key:return np.full(3,base)
        a=np.array(key)
        return np.array([np.interp(tick/20,a[:,0],a[:,i]) for i in range(1,4)])
    skin=np.asarray(Image.open(ASSETS/'textures/sam'/(model+'hold.png')).convert('RGB'))
    rig={}
    gun=[]
    def walk(n,track,parent,item=False):
        bone=n['name']
        assert track['name']==bone
        pivot=np.array(n['p'])*16
        keys=track['launch']
        angle=n['r']+sample(keys['r'],0)
        xyz=sample(keys['p'],0)*16
        scale=sample(keys['s'],1)
        m=np.eye(4)
        m[:3,:3]=rot(2,angle[2])@rot(1,angle[1])@rot(0,angle[0])@np.diag(scale)
        m[:3,3]=pivot+xyz-m[:3,:3]@pivot
        rig[bone]=matrix=parent@m
        item=item or bone=='weapon'
        if item and n['q'] and scale.min()>.001:
            faces=np.array(n['q'],float).reshape(-1,4,8)
            faces[:,:,:3]*=16
            transform(faces,matrix)
            gun.extend((f,skin,False) for f in faces)
        for child,source in zip(n['children'],track['children'],strict=True):
            walk(child,source,matrix,item)
    walk(read('hold'),read(clip),np.eye(4))
    assert gun
    return gun+list(load(suit,rig=rig,kind=kind))


def view(faces,yaw,size=660,ratio=.62,center=False,portrait=False):
    turn=rot(1,yaw)
    w,h=int(size*ratio),size
    scale=size/(14 if portrait else 38)
    offset=0
    if center:
        limits=np.concatenate([face[:,:3]@turn[0] for face,tex,lit in faces])
        offset=(limits.max()+limits.min())/2
        scale=min(scale,(w-size*.035)/(limits.max()-limits.min()))
    depth=np.full((h,w),1.e4)
    color=np.zeros((h,w,3),float)
    light=np.array([-.42,.64,-.65])
    for face,tex,lit in faces:
        normal=turn@face[0,5:]
        if normal[2]>-.000001: continue
        xyz=face[:,:3]@turn.T
        xyz[:,0]=(xyz[:,0]-offset)*scale+w/2
        xyz[:,1]=((29.4 if portrait else 17.5)-xyz[:,1])*scale+size/2
        uv=face[:,3:5]*tex.shape[1::-1]
        brightness=(.83+.42*max(normal@light,0)+.11*max(normal[0],0))
        if lit: brightness=max(1.29,brightness)
        for indices in [[0,1,2],[0,2,3]]:
            a,b,c=xyz[indices]
            v,t=b-a,c-a
            det=v[0]*t[1]-v[1]*t[0]
            if abs(det)<1.e-7:continue
            x0,y0=np.maximum(0,xyz[indices,:2].min(axis=0).astype(int))
            x1,y1=np.minimum([w,h],xyz[indices,:2].max(axis=0).astype(int)+1)
            if x1<=x0 or y1<=y0:continue
            x=np.arange(x0,x1)[None,:]+.5-a[0]
            y=np.arange(y0,y1)[:,None]+.5-a[1]
            u=(x*t[1]-y*t[0])/det
            v2=(y*v[0]-x*v[1])/det
            z=a[2]+u*v[2]+v2*t[2]
            patch=depth[y0:y1,x0:x1]
            hit=(u>=-1.e-7)&(v2>=-1.e-7)&(u+v2<=1.0000001)&(z<patch)
            if not hit.any():continue
            patch[hit]=z[hit]
            aa,bb,cc=uv[indices]
            st=aa+u[hit,None]*(bb-aa)+v2[hit,None]*(cc-aa)
            px=np.minimum(st.astype(int),[tex.shape[1]-1,tex.shape[0]-1])
            sample=tex[px[:,1],px[:,0]]
            pixels=color[y0:y1,x0:x1]
            alpha=sample[:,3:4]/255 if sample.shape[1]==4 else 1
            pixels[hit]=sample[:,:3]*brightness*alpha+pixels[hit]*(1-alpha)
    # Tight directional contact shading in depth space, never baked into the base color.
    shade=np.zeros_like(depth)
    for dist in (.18,.48,.95):
        d=round(scale*dist)
        for rx,ry in [(1,0),(-1,0),(0,1),(0,-1)]:
            diff=depth-np.roll(depth,(d*ry,d*rx),axis=(0,1))
            shade+=np.clip((diff-.13)/(dist+.08),0,1)*.041
    y,x=np.mgrid[0:h,0:w]
    shadow=0*y if portrait else np.exp(-((x-w/2+offset*scale)/(scale*6))**2-((y-17.41*scale-size/2)/(.55*scale))**2)
    bg=np.array([231,232,226])[None,None,:]-shadow[:,:,None]*55
    output=np.where((depth<100)[:,:,None],color*(1-shade[:,:,None]),bg)
    return Image.fromarray(np.clip(output,0,255).astype('uint8'))


def font(size,bold=False):
    path=Path('C:/Windows/Fonts')/('msyhbd.ttc' if bold else 'msyh.ttc')
    if not path.exists(): path=Path('/usr/share/fonts/opentype/noto/NotoSansCJK-Regular.ttc')
    return ImageFont.truetype(str(path),size)


def sheet(name,title,en,angles):
    models=list(load(name))
    views=[view(models,a,1000) for a in angles]
    width=views[0].width*4
    image=Image.new('RGB',(width,1240),(231,232,226))
    d=ImageDraw.Draw(image)
    ink=(44,52,54)
    accent=(150,48,48) if 'herder' in name else (101,109,68)
    d.rectangle((64,45,72,101),fill=accent)
    d.text((95,33),title,font=font(53,True),fill=ink)
    d.text((365,54),en,font=font(32,True),fill=accent)
    d.text((width-65,62),'BIONIC   /   仿生作战部队',anchor='ra',font=font(24),fill=ink)
    d.line((62,131,width-62,131),fill=(180,184,174),width=2)
    for index,(label,pic) in enumerate(zip(['正面','斜侧','侧面','背面'],views)):
        image.paste(pic,(index*pic.width,139))
        d.text((int((index+.5)*pic.width),1160),label,font=font(30),anchor='ma',fill=ink)
    image=image.resize((1984,992),Image.Resampling.LANCZOS)
    image.save(OUTPUT/(name+'.png'))


def field():
    poses=[('herder','rifle','hold',0,12,'牧蜘者  /  持枪'),
           ('herder','sniper','aim',36,38,'牧蜘者  /  瞄准'),
           ('walker','rifle','reload',22,-20,'灰雾行者  /  换弹'),
           ('walker','lmg','aim',36,34,'灰雾行者  /  压制')]
    image=Image.new('RGB',(2592,816),(231,232,226))
    d=ImageDraw.Draw(image)
    for i,(name,kind,clip,tick,yaw,label) in enumerate(poses):
        pic=view(posed('bionic_'+name,kind,clip,tick),yaw,720,.9,True)
        image.paste(pic,(648*i,12))
        d.text((648*i+324,752),label,anchor='ma',fill=(44,52,54),font=font(25))
    image.save(OUTPUT/'bionic_pose.png')


def heads():
    image=Image.new('RGB',(2136,1248),(231,232,226))
    d=ImageDraw.Draw(image)
    ink=(44,52,54)
    comparison=[('dress_grove','现役步兵'),('bionic_herder','牧蜘者'),('bionic_walker','灰雾行者')]
    for row in [0,1]:
        y=100+row*566
        d.text((63,y+280),['卸装','着装'][row],anchor='mm',fill=ink,font=font(31))
        for i,(name,label) in enumerate(comparison):
            x=120+672*i
            if row==0: d.text((x+336,59),label,anchor='mm',fill=ink,font=font(43,True))
            faces=list(load(name,heads=True,bare=row==0))
            pic=view(faces,13,560,1.2,False,True)
            if row==0:
                if i==0: reference=np.asarray(pic)
                else: assert np.array_equal(reference,np.asarray(pic)),name
            image.paste(pic,(x,y))
    for y in [98,662]: d.line((40,y,2096,y),fill=(180,184,174),width=2)
    image.save(OUTPUT/'bionic_heads.png')


def swap():
    image=Image.new('RGB',(2016,642),(231,232,226))
    d=ImageDraw.Draw(image)
    variants=[('bionic_herder',False,'牧蜘者  /  常规'),('bionic_herder',True,'牧蜘者  /  核尘区'),
              ('bionic_walker',False,'灰雾行者  /  常驻防毒面具')]
    for i,(name,haze,label) in enumerate(variants):
        faces=list(load(name,heads=True,fallout=haze))
        pic=view(faces,23,560,1.2,False,True)
        image.paste(pic,(672*i,8))
        d.text((672*i+336,579),label,anchor='ma',fill=(44,52,54),font=font(29))
    image.save(OUTPUT/'bionic_mask.png')


def verify_mask_fit():
    """Check all pose-independent head passes, including the mask swap and the far-distance mesh."""
    for lod in range(3):
        shared=list(mask(lod,None))
        assert len(shared)>0
        for name in ('bionic_herder','bionic_walker'):
            groups=json.loads((ASSETS/'sam_models'/(name+'.json')).read_bytes())['groups']
            hat=sum(len(g['q']) for g in groups if g['bone']=='hat' and g['min']<=lod<=g['max'])
            for fallout in (False,True):
                faces=list(load(name,lod,heads=True,fallout=fallout))
                if fallout or name=='bionic_walker':
                    # Six original head faces, helmet, one shared FM12 and no loose nose or visor.
                    assert len(faces)==6+hat+len(shared),(name,lod)
                    for source,actual in zip(shared,faces[-len(shared):],strict=True):
                        assert np.array_equal(source[0],actual[0]) and not actual[2]
                    assert np.array_equal(shared[0][1],faces[-1][1])
                else:
                    extra=sum(len(g['q']) for g in groups if g['bone'] in ('respirator','visor') and g['min']<=lod<=g['max'])
                    assert len(faces)==12+hat+extra and extra>3
    print('FM12 and herder swap verified at all three LODs')


if __name__=='__main__':
    if len(sys.argv)>1: OUTPUT=Path(sys.argv[1])
    OUTPUT.mkdir(exist_ok=True,parents=True)
    verify_mask_fit()
    sheet('bionic_herder','牧蜘者','SPIDER HERDER',[0,-33,90,180])
    sheet('bionic_walker','灰雾行者','ASH-FOG WALKER',[0,33,90,180])
    field()
    heads()
    swap()
    print(OUTPUT)
