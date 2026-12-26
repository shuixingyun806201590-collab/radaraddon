"""Build the two original BIONIC suits. Feet y=0, facing -Z, 16 model units per block.

Run without arguments to write the game meshes and their matching pixel atlases.
--check compares the shipped assets and validates against the project's existing infantry rigs.
"""
from collections import defaultdict
from math import cos, sin, pi
from pathlib import Path
import json
import sys
import numpy as np
from PIL import Image, ImageDraw

ASSETS = Path(__file__).resolve().parents[2]/'src/main/resources/assets/radaraddon'
SIZE, DENSITY = 256, 3
# Deep seam, dark plane, main pigment, worn fold, local highlight.
COLORS = {
    'cloth':'23272a 33383a 404647 4c5250 565b56',
    'ash':'282c2c 393d3c 464b48 525852 5e635b',
    'shell':'1e2326 303536 3b4140 494f4d 5e635d',
    'pad':'161c20 252b2d 323839 404646 4d5250',
    'rubber':'0d1319 191f23 22272b 2e3438 3b4143',
    'vent':'0b0f13 11161b 191d21 242b2f 353b3d',
    'olive':'292d27 414534 575942 696b50 7d7e5f',
    'web':'262b26 363a30 494e3e 5a5f4b 717459',
    'plate':'232723 32372e 3f453a 505649 626655',
    'metal':'262b2f 41484a 565e60 707776 929892',
    'red':'300e19 651426 992536 d54247 f67862',
    'gold':'533c25 80552a b87837 e39f4b fdc16a',
    'optic':'3d0610 700c1d b3172c e63538 ff7358',
}
COLORS={k:[tuple(bytes.fromhex(c)) for c in v.split()] for k,v in COLORS.items()}


def tile(mat,w,h,detail):
    """Deliberately clustered cloth folds, recessed edges and material-specific hardware."""
    c=COLORS[mat]
    im=Image.new('RGB',(w,h),c[2])
    d=ImageDraw.Draw(im)
    def rect(x,y,a,b,k):
        if a>=x and b>=y: d.rectangle((x,y,a,b),fill=c[k])
    if min(w,h)>=3:
        rect(0,0,w-1,0,3)
        rect(0,h-1,w-1,h-1,1)
        if w>6: rect(w-1,1,w-1,h-2,1)
    if mat in ('cloth','ash') and w>5 and h>6:
        rect(0,h//3,w//3,h//3+2,1)
        rect(w//4,h//3+2,w//2,h//3+2,1)
        rect(w//2,2*w//5,w-2,2*w//5+1,3)
        rect(1,h-4,w//2,h-3,3)
        rect(w//2,h-3,w-1,h-2,1)
    if mat in ('shell','plate','pad') and w>7 and h>=7:
        rect(1,h-3,w//3,h-2,1)
        rect(1,1,2*w//5,1,3)
        rect(1,2,w//4,2,3)
        rect(w-3,h-4,w-2,h-2,1)
    if detail=='fastener' and w>=3:
        rect(0,0,w-1,0,4)
        rect(1,1,w-2,h-2,0)
    if detail=='pouch':
        rect(0,0,w-1,h//2,3)
        rect(0,h//2,w-1,h//2,1)
        rect(w//2-1,1,w//2,h-3,2)
        rect(w//2-1,h//2-1,w//2,h//2+1,0)
    if detail=='rib':
        for x in range(1,w,3): rect(x,0,x,h-1,1)
    if detail in ('louvre','boot'):
        for y in range(2,h-1,3):
            rect(1,y,w-2,y,0)
            rect(1,y+1,w-2,y+1,3)
    if detail=='port':
        rect(0,0,w-1,h-1,3)
        rect(1,1,w-2,h-2,0)
        rect(2,2,w-3,h-3,1)
    if detail=='patch':
        rect(0,0,w-1,h-1,1)
        for i in range(3):
            rect(1+i,1+i,w-2-i,1+i,4)
            rect(2+i,4+i,w-3-i,4+i,3)
    if mat in ('optic','red') and w>=4:
        rect(0,0,w-1,h-1,1)
        rect(0,1,w-1,h-2,2)
        for y in range(1,h-1):
            x=w-2-y
            rect(x,y,x+1,y,3)
        rect(1,1,w//3,1,4)
        rect(w-3,h-2,w-2,h-2,1)
    if mat=='optic': im.putalpha(144)
    return im


def unit(v):
    return v/np.linalg.norm(v)


def axis(a,b):
    n=unit(np.subtract(b,a))
    right=unit(np.cross(n,(0,1,0) if abs(n[1])<.97 else (0,0,1)))
    return right,np.cross(n,right),n


class Suit:
    def __init__(self,walker):
        self.walker=walker
        self.name='bionic_walker' if walker else 'bionic_herder'
        self.faces=[]
        self.part='body'

    def emit(self,p,mat,detail='',lod=2,role=False,lit=False,minimum=0):
        p=np.array(p,float)
        right=unit(p[1]-p[0])
        normal=unit(np.cross(right,p[-1]-p[0]))
        up=np.cross(normal,right)
        uv=p@np.array([right,up]).T
        uv-=uv.min(axis=0)
        span=uv.max(axis=0)
        assert span.min()>0 and np.isfinite(p).all()
        w,h=np.maximum(1,np.round(span*DENSITY).astype(int))
        self.faces.append(((self.part,minimum,lod,role,lit),p,normal,uv/span,(mat,int(w),int(h),detail)))

    def box(self,mat,x,y,z,w,h,d,detail='',sides='fbrltu',**kw):
        a,b=x-w/2,x+w/2
        c,e=y-h/2,y+h/2
        f,g=z-d/2,z+d/2
        for side,points in (
            ('f',[(a,e,f),(b,e,f),(b,c,f),(a,c,f)]),
            ('b',[(b,e,g),(a,e,g),(a,c,g),(b,c,g)]),
            ('r',[(b,e,f),(b,e,g),(b,c,g),(b,c,f)]),
            ('l',[(a,e,g),(a,e,f),(a,c,f),(a,c,g)]),
            ('t',[(a,e,g),(b,e,g),(b,e,f),(a,e,f)]),
            ('u',[(a,c,f),(b,c,f),(b,c,g),(a,c,g)])):
            if side in sides:
                self.emit(points,mat,detail if side in 'fbrl' else '',**kw)

    def bevel(self,mat,x,y,z,w,h,d,r,detail='',**kw):
        """Chamfered front, real slanted perimeter, closed back."""
        a,b=w/2,h/2
        path=[(-a+r,b),(a-r,b),(a,b-r),(a,-b+r),(a-r,-b),(-a+r,-b),(-a,-b+r),(-a,b-r)]
        p=np.array([[x+dx,y+dy,z-d/2] for dx,dy in path])
        q=p+[0,0,d]
        for i in range(8):
            j=(i+1)%8
            self.emit([p[i],q[i],q[j],p[j]],mat,**kw)
        for indices in ([0,1,2,7],[7,2,3,6],[6,3,4,5]):
            self.emit(p[indices],mat,detail if indices[0]==7 else '',**kw)
            self.emit(q[indices][::-1],mat,**kw)

    def window(self,x,y,w,h,r,band):
        """Through-hole rim with a single tinted pane on the hat's translucent pass."""
        def chamfer(a,b,c,z):
            path=((-a+c,b),(a-c,b),(a,b-c),(a,-b+c),(a-c,-b),(-a+c,-b),(-a,-b+c),(-a,b-c))
            return np.array([(x+i,y+j,z) for i,j in path])
        p=chamfer(w/2,h/2,r,-4.58)
        q=chamfer(w/2-band,h/2-band,r-band*.6,-4.58)
        back=p+[0,0,.61]
        inner=q+[0,0,.61]
        for i in range(8):
            j=(i+1)%8
            self.emit([p[i],p[j],q[j],q[i]],'metal')
            self.emit([p[i],back[i],back[j],p[j]],'rubber')
            self.emit([q[i],q[j],inner[j],inner[i]],'vent')
        self.part='visor'
        pane=chamfer(w/2-band+.03,h/2-band+.03,r-band*.6,-4.43)
        for indices in ([0,1,2,7],[7,2,3,6],[6,3,4,5]):
            self.emit(pane[indices],'optic',lit=True)
        self.part='respirator'

    def tube(self,mat,a,b,r,n=8,cap=True,**kw):
        right,down,_=axis(a,b)
        ring=np.array([r*(cos((2*i-1)*pi/n)*right+sin((2*i-1)*pi/n)*down) for i in range(n)])
        for i in range(n):
            j=(i+1)%n
            self.emit([ring[i]+a,ring[j]+a,ring[j]+b,ring[i]+b],mat,**kw)
        if cap:
            for i in range(0,n,2):
                ids=[i,(i+1)%n,(i+2)%n]
                self.emit([*(ring[ids]+b),b],mat,**kw)
                self.emit([*(ring[ids[::-1]]+a),a],mat,**kw)

    def build(self):
        atlas=Image.new('RGBA',(SIZE,SIZE),(29,31,33,255))
        offsets={}
        x=y=row=0
        for key in sorted({f[4] for f in self.faces},key=lambda k:(-k[2],-k[1],k)):
            _,w,h,_=key
            if x+w+2>SIZE: x,y,row=0,y+row,0
            assert y+h+2<=SIZE, ('atlas overflow',self.name,y,h)
            offsets[key]=(x+1,y+1)
            surface=tile(*key)
            atlas.paste(surface,(x+1,y+1))
            x+=w+2
            row=max(row,h+2)
        groups=defaultdict(list)
        for group,p,n,uv,key in self.faces:
            wh=np.array(key[1:3])
            u=(uv*(wh-.06)+np.array(offsets[key])+.03)/SIZE
            data=np.column_stack((p/16,u,np.tile(n,(4,1))))
            groups[group].append(np.round(data,7).ravel().tolist())
        mesh={'groups':[dict(bone=b,min=first,max=last,role=role,lit=lit,q=q)
                        for (b,first,last,role,lit),q in groups.items()]}
        counts=[sum(len(g['q']) for g in mesh['groups'] if g['min']<=i<=g['max']) for i in range(3)]
        print(self.name,'faces',len(self.faces),'LODs',counts,'atlas',SIZE,y+row)
        assert len(self.faces)<=4096 and counts[2]<=counts[1]<=counts[0]
        return mesh,atlas


def uniform(s):
    box=s.box
    suit='ash' if s.walker else 'cloth'
    vest='web' if s.walker else 'plate'
    straps='olive' if s.walker else 'web'
    for sign,side in ((-1,'right'),(1,'left')):
        x=sign*2
        s.part=side+'_leg'
        box(suit,x,9,0,3.95,6.05,4.02)
        box('pad' if s.walker else 'web',x,9.3,0,3.99,.86,4.15,lod=1)
        box(straps,sign*4.28,9.8,.05,.88,2.94,3.25,'pouch',lod=1)
        if sign<0:
            box('metal',x,9.28,-2.12,1.05,.64,.23,'port',lod=0)
        s.part=side+'_shin'
        box(suit,x,3.35,0,3.94,6,3.98)
        box('rubber' if s.walker else 'pad',x,1.85,-.22,3.97,3.4,4.58,'boot' if s.walker else '')
        box('vent',x,.26,-.32,3.99,.52,4.94,'rib',lod=1)
        box('pad',x,.925,-1.57,3.91,.92,2.25,lod=1)
        box(vest,x,3.66,0,3.99,.95,4.34,lod=1)
        if s.walker:
            box('shell',x,5.91,-2.08,3.36,2.07,.43,lod=1)
            box('pad',x,6.01,-2.25,3.51,.63,.23,lod=0)
        else:
            s.bevel('shell',x,5.86,-2.19,2.88,2.87,.66,.46,lod=1)
            box('pad',x,5.9,-2.52,1.95,1.48,.16,lod=0)
        s.part=side+'_arm'
        box(suit,sign*6.08,21,0,3.95,6.04,4.0)
        box('pad',sign*6.1,19.3,0,4.05,1.0,4.1,lod=1)
        box('ash' if s.walker else 'shell',sign*6.35,22.24,.03,3.98,3.94,4.36)
        box(vest,sign*8.37,22.12,0,.48,2.78,3.12,'patch',lod=1)
        box('olive' if s.walker else 'metal',sign*8.68,22.85,.02,.18,.45,1.85,lod=0)
        s.part=side+'_forearm'
        box(suit,sign*6.06,15.42,0,3.94,5.91,3.92)
        box('rubber',sign*6.06,13.16,-.06,3.99,2.62,4.1,'rib')
        box(vest,sign*6.06,14.46,0,4.13,1.0,4.28,lod=1)
        box('pad',sign*7.98,13.14,-.12,.47,1.36,2.94,lod=0)
        box('pad',sign*6.06,17.24,1.89,3.45,2.09,.77,lod=1)
        if not s.walker:
            box('web',sign*7.77,21.89,-2.24,1.13,3.11,.31,lod=1)
            box('olive',sign*6.62,21.16,-2.19,1.64,.47,.15,lod=1)
    s.part='body'
    box(suit,0,18,0,7.98,12,4.04)
    # Flexible waistband covers the gap as the torso twists above the separate leg tracks.
    box('pad',0,12.09,0,8.04,1.75,4.14)
    box(vest,0,18.73,.03,8.2,9.68,5.12)
    box('pad',0,23.65,0,6.85,1.47,5.58)
    box('plate' if not s.walker else 'shell',0,24.21,.12,6.47,.86,5.65,lod=1)
    box('rubber',0,13.56,0,8.26,1.59,4.29)
    box('metal',0,13.56,-2.21,1.86,1.18,.4,'port',lod=1)
    for sign in (-1,1):
        x=sign*3.02
        box(straps,x,21.78,.03,1.29,4.96,5.74)
        box('pad',x,21.49,-2.97,1.42,1.1,.35,'port',lod=1)
        box('web',x,13.43,-2.45,1.96,1.94,1.32,'pouch',lod=1)
        box(straps,x,13.74,2.66,2.24,1.61,1.21,'pouch',lod=1)
    for x in [-2.69,0,2.69]:
        box(straps,x,16.89,-3.02,2.34,3.7,1.28,'pouch',lod=1)
        box('metal' if s.walker else 'plate',x,17.03,-3.74,1.0,.98,.32,'fastener',lod=0)
    box(straps,0,16.9,-3.02,7.65,3.7,1.28,'rib',minimum=2)
    if not s.walker:
        for i in range(3):
            box('web',0,16.75+2*i,2.69,6.94,.99,.48,lod=1)
        box('pad',0,22.12,2.48,5.87,1.48,.92,lod=1)
        # Laser designator, optical window, recessed lateral switch.
        box('pad',-.59,20.95,-2.86,3.22,1.76,1.03)
        box('metal',-1.14,20.95,-3.4,1.6,1.24,.52,'port',lod=1)
        box('red',.36,21.04,-3.45,.76,.71,.22,lit=True)
        box('rubber',1.78,21.55,-2.89,1.24,2.31,.81,'louvre',lod=1)
        # The aerial stays on the shoulder harness during aim and reload.
        box('plate',3.74,22.12,2.76,2.58,4.06,1.82)
        box('pad',5.42,23.66,2.91,2.95,1.25,1.36)
        box('metal',6.41,24.37,2.92,.84,1.07,.84,lod=1)
        box('vent',6.41,26.13,2.92,.44,3.81,.43)
        box('red',6.41,28.12,2.92,.58,.63,.58,lit=True)
        box('metal',3.21,22.19,3.67,1.15,2.45,.17,'louvre',role=True,lod=1)
        box('red',3.27,23.1,3.81,.69,.4,.14,role=True,lit=True,lod=1)
        box('gold',-2.88,22.93,-2.85,.96,.34,.19,role=True,lod=1)
    else:
        for y in [19.66,21.16]:
            box('plate',0,y,-2.66,4.51,.8,.54,lod=1)
            box('gold',-1.73,y,-2.97,.41,.65,.18,lod=0)
        box('pad',1.95,20.48,-2.76,1.92,2.47,1.35,'louvre')
        box('metal',1.95,21.1,-3.46,1.46,.4,.13,lod=1)
        # Sealed back pack on a broad harness, two corrugated inlet loops and two hip returns.
        box('rubber',0,19.11,3.0,6.36,7.75,1.24)
        box('shell',0,19.33,4.22,5.9,6.93,2.31)
        box('metal',0,20.92,5.43,5.24,2.98,.45,'port',lod=1)
        box('gold',-1.27,20.54,5.68,.68,.6,.16,lod=1)
        box('pad',.97,17.76,5.45,2.88,2.06,.75,'port',lod=1)
        box('pad',-1.67,17.76,5.44,1.39,2.14,.74,'louvre',lod=1)
        for sign in [-1,1]:
            box('metal',2.26*sign,22.65,4.3,.99,1.12,1.03,lod=1)
            hose(s,[(2.26*sign,22.64,4.34),(2.87*sign,23.21,4.53),
                    (3.09*sign,23.62,3.87),(2.17*sign,24.12,2.56)])
            hose(s,[(2.6*sign,17.21,4.48),(3.66*sign,16.74,4.19),(3.91*sign,16.02,3.54),(3.41*sign,15.61,2.24)])
        for x in [-3.52,-2.21]:
            s.tube('plate',(x,14.42,3.7),(x,16.62,3.7),.64,role=True,lod=1)
            s.tube('gold',(x,15.15,3.7),(x,15.48,3.7),.65,role=True,lod=0,cap=False)


def hose(s,points):
    for p,q in zip(points,points[1:]):
        dr=unit(np.subtract(q,p))
        s.tube('rubber',p-.17*dr,q+.17*dr,.35,n=6,cap=False,lod=1)
        mid=(np.add(q,p))*.5
        s.tube('shell',mid-.09*dr,mid+.09*dr,.39,n=6,cap=False,lod=0)


def herder_head(s):
    b=s.box
    # Three helmet tiers, ear protection and the front dovetail.
    b('shell',0,32.2,.04,9.21,3.88,9.02)
    b('plate',0,30.53,-.07,9.55,.85,9.64)
    b('shell',0,34.12,.35,8.02,1.36,7.88)
    b('pad',0,32.4,-4.65,3.39,3.43,.82)
    b('metal',0,32.22,-5.18,2.26,2.35,.57,'port',lod=1)
    b('shell',0,28.34,4,8.56,4.49,1.01)
    b('pad',0,28.19,4.51,8.68,1.56,.34,lod=1)
    for sign in (-1,1):
        b('pad',sign*4.56,28.77,.32,.89,4.45,8.13)
        b('shell',sign*4.96,28.34,-.2,1.04,3.78,2.99,'port',lod=1)
        b('web',sign*3.94,32.18,-2.77,1.59,1.11,3.1,lod=1)
    s.part='respirator'
    for sign in (-1,1):
        b('rubber',sign*4.14,26.59,-.63,.68,1.44,7.68,lod=1)
    # The right monocular sits above the seal. A dim glass pass shares the exact head transform.
    b('pad',-4.12,27.67,-4.33,1.12,1.53,1.09)
    s.window(-2.12,27.54,3.44,1.97,.36,.21)
    b('red',-3.96,27.7,-4.9,.48,.51,.13,lit=True,lod=0)
    # The long bridge remains exposed. The respirator cups the nose from below.
    s.bevel('rubber',0,25.15,-4.39,7.48,2.51,.93,.49)
    s.bevel('pad',0,23.45,-5.21,2.72,1.0,1.93,.24)
    b('vent',0,23.45,-6.2,1.93,.48,.22,'rib',lod=1)
    for sign in (-1,1):
        s.bevel('shell',sign*2.58,25.15,-5.29,2.25,2.28,1.37,.37)
        b('metal',sign*2.58,25.15,-5.98,1.49,1.45,.36,'port',lod=1)


def walker_head(s):
    # Hood only. GasMaskModel supplies both straps, facepiece and canister.
    # Keep the neck liner just inside the narrowest 4.08 px strap and its rear clasp.
    b=s.box
    b('ash',0,31.11,3.74,9.22,6.28,2.12)
    b('plate',0,34.13,.02,8.18,1.61,8.02)
    b('ash',0,33.38,-.26,8.99,1.56,8.86)
    b('shell',0,32.58,-4.58,6.89,1.44,1.05)
    b('pad',0,24.61,.02,8.42,1.25,8.14)
    b('ash',0,27.49,3.62,8.06,6.26,.84)
    for sign in (-1,1):
        b('ash',sign*3.83,27.53,.02,.42,6.16,8.0)
        b('ash',sign*4.27,30.91,.86,1.07,5.49,7.22)
        b('shell',sign*3.87,31.84,-3.93,1.06,2.49,1.49,lod=1)
        b('pad',sign*4.47,30.42,-2.76,.56,1.33,2.36,lod=1)


def generate(walker):
    s=Suit(walker)
    uniform(s)
    s.part='hat'
    if s.walker: walker_head(s)
    else: herder_head(s)
    return s


def check_rigs(model,walker):
    """Exercise the same named-bone and weapon boundary used by SamModels.drawSuit."""
    bones={g['bone'] for g in model['groups']}
    extra={'respirator','visor'}
    assert bones.isdisjoint({'head','nose'}) and {'hat','body'}<=bones
    assert bones&extra==(set() if walker else extra)
    for g in model['groups']:
        faces=np.asarray(g['q']).reshape(-1,4,8)
        assert np.all(np.isfinite(faces)) and np.all((faces[:,:,3:5]>0)&(faces[:,:,3:5]<1))
        p=faces[:,:,:3]
        normals=np.cross(p[:,1]-p[:,0],p[:,3]-p[:,0])
        normals/=np.linalg.norm(normals,axis=1)[:,None]
        assert np.allclose(normals[:,None,:],faces[:,:,5:],atol=.0001)
        assert not g['lit'] or g['bone'] in ('respirator','body','visor')
    def nodes(node):
        yield node
        for child in node['children']: yield from nodes(child)
    def read(key):
        base=json.loads((ASSETS/'sam_models'/(key+'.json')).read_bytes())['nodes'][0]
        skin=np.asarray(Image.open(ASSETS/'textures/sam'/(key+'.png')).convert('RGBA'))
        return {n['name']:n for n in nodes(base)},skin
    ref,face=read('soldier_rifle_rigs_hold')
    count=0
    for kind in ('rifle','lmg','sniper','rpg','verba'):
        for mode in ('hold','rigs_hold','walk','aim','reload'):
            if mode=='reload' and kind in ('rpg','verba'): continue
            key='soldier_'+kind+'_'+mode
            rig,skin=read(key)
            order=list(rig)
            body=set(order[:order.index('weapon')])
            if mode!='rigs_hold': body.update(('right_shin','left_shin'))
            assert bones-extra<=body and not bones.intersection(order[order.index('weapon'):]),key
            assert {'hat','nose'}<={n['name'] for n in rig['head']['children']},key
            assert not any(rig['hat']['r']) and rig['hat']['p']==rig['head']['p'],key
            assert face.shape==skin.shape,key
            for name in ('head','nose'):
                assert rig[name]['p']==ref[name]['p'] and rig[name]['q']==ref[name]['q'],(key,name)
                faces=np.asarray(rig[name]['q']).reshape(-1,4,8)
                for q in faces:
                    uv=np.rint(q[:,3:5]*skin.shape[1::-1]).astype(int)
                    x,y=uv.min(0)
                    a,b=uv.max(0)
                    assert np.array_equal(skin[y:b,x:a],face[y:b,x:a]),(key,name)
            count+=1
    for lod in range(3):
        def group(bone):
            return np.asarray([q for g in model['groups'] if g['bone']==bone and g['min']<=lod<=g['max']
                               for q in g['q']]).reshape(-1,4,8)[:,:,:3]*16
        hat=group('hat')
        # No geometry in the existing FM12 lens and valve region, even during a herder mask swap.
        assert not np.any((hat[:,:,1].min(1)<29.85)&(hat[:,:,2].min(1)<-4.14)
                          &(hat[:,:,0].min(1)<4.1)&(hat[:,:,0].max(1)>-4.1)),lod
        if walker:
            # Do not cover either neck strap or the buckle at the back with the hood.
            overlap=(hat[:,:,1].min(1)<27.63)&(hat[:,:,1].max(1)>25.27)
            assert np.max(np.abs(hat[overlap][:,:,[0,2]]))<4.08
        else:
            visor=group('visor')
            assert len(visor)==3 and np.all(visor[:,:,2]<-4)
            assert visor[:,:,0].min()<-3 and visor[:,:,0].max()>-1
            assert visor[:,:,1].min()<27 and visor[:,:,1].max()>28
            # Opaque geometry must leave the original pupils, brows and nose bridge visible.
            opaque=np.concatenate((hat,group('respirator')))
            for x,y,z in [(-1.5,27.5,-4),(1.5,27.5,-4),(-2.5,29.4,-4),(2.5,29.4,-4),
                          (0,24.2,-6),(0,25.5,-6),(0,26.8,-6)]:
                assert not np.any((opaque[:,:,2].min(1)<z)&(opaque[:,:,0].min(1)<x)&(opaque[:,:,0].max(1)>x)
                                  &(opaque[:,:,1].min(1)<y)&(opaque[:,:,1].max(1)>y)),(lod,x,y)
    print(count,'infantry face meshes, UVs, skin pixels and 3 mask fits verified')


if __name__=='__main__':
    for walker in (False,True):
        suit=generate(walker)
        model,atlas=suit.build()
        target=ASSETS/'sam_models'/(suit.name+'.json')
        skin=ASSETS/'textures/sam'/(suit.name+'.png')
        code=json.dumps(model,separators=(',',':'))
        if '--check' in sys.argv:
            assert target.read_text('utf-8')==code
            assert np.array_equal(np.asarray(Image.open(skin)),np.asarray(atlas))
            check_rigs(model,walker)
        else:
            target.write_text(code,'utf-8')
            atlas.save(skin)
