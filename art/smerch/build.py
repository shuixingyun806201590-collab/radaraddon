"""Original Smerch vehicle art. Run with Python + Pillow + NumPy; no game files modified.

Coordinates are authored in blocks (16 model units per block), front=-Z, left=+X.
Only the exported Blockbench files are read back to produce the review images.
"""
from pathlib import Path
import base64
import copy
import hashlib
import io
import json
import math
import sys
import uuid
import zipfile
import numpy as np
from PIL import Image, ImageDraw
import render_support as core
import rig_support as motion

HERE = Path(__file__).resolve().parent
OUT = (HERE.parents[1] / 'docs/ai/assets/smerch' if (HERE.parents[1]/'AGENTS.md').is_file()
       else HERE.parent / 'rebuilt_assets')
SIZE = 512
P = {
    'olive': '#535d40', 'lit': '#697351', 'dark': '#363e2c', 'edge': '#798061',
    'panel': '#49533b', 'deep': '#252c23', 'rubber': '#292d2b', 'tread': '#3b4039',
    'rubber_hi': '#4b5047', 'steel': '#7d8580', 'steel_dark': '#4c5753',
    'glass': '#334a50', 'glass_hi': '#637b7e', 'glass_dark': '#24383d',
    'black': '#171e1c', 'cream': '#c6c8a5', 'amber': '#ae7932', 'red': '#844738',
}


def uid(name):
    return str(uuid.uuid5(uuid.NAMESPACE_URL, 'radaraddon:smerch:20261026:' + name))


class Atlas:
    def __init__(self):
        self.image = Image.new('RGBA', (SIZE, SIZE))
        self.cache = {}
        self.x = self.y = 2
        self.row = 0
        self.regions = []
        self.free = [(1,1,SIZE-2,SIZE-2)]

    def tile(self, style, w, h):
        w, h = max(1, round(w)), max(1, round(h))
        key = (style, w, h)
        if key in self.cache:
            return self.cache[key]
        rw,rh=w+2,h+2
        choices=[(min(fw-rw,fh-rh),max(fw-rw,fh-rh),x,y) for x,y,fw,fh in self.free if fw>=rw and fh>=rh]
        if not choices:
            raise ValueError('Atlas full; enlarge without changing texel density')
        _,_,px,py=min(choices)
        pieces=[]
        for fx,fy,fw,fh in self.free:
            if px>=fx+fw or px+rw<=fx or py>=fy+fh or py+rh<=fy:
                pieces.append((fx,fy,fw,fh));continue
            if px>fx:pieces.append((fx,fy,px-fx,fh))
            if px+rw<fx+fw:pieces.append((px+rw,fy,fx+fw-px-rw,fh))
            if py>fy:pieces.append((fx,fy,fw,py-fy))
            if py+rh<fy+fh:pieces.append((fx,py+rh,fw,fy+fh-py-rh))
        pieces=list(dict.fromkeys(pieces))
        self.free=[r for i,r in enumerate(pieces) if not any(
            i!=j and r[0]>=s[0] and r[1]>=s[1] and r[0]+r[2]<=s[0]+s[2] and r[1]+r[3]<=s[1]+s[3]
            for j,s in enumerate(pieces))]
        self.x,self.y=px+1,py+1
        im = Image.new('RGBA', (w, h), P.get(style, P['olive']))
        d = ImageDraw.Draw(im)
        if style not in P:
            if w > 3 and h > 3:
                d.line((0, 0, w-1, 0), fill=P['lit'])
                d.line((0, 0, 0, h-1), fill=P['lit'])
                d.line((w-1, 0, w-1, h-1), fill=P['dark'])
                d.line((0, h-1, w-1, h-1), fill=P['dark'])
            if style in ('body', 'deck', 'fuel', 'cab_side', 'crew_side', 'crew_front'):
                if w > 18 and h > 8:
                    for xx in range(14, w-3, 16):
                        d.line((xx, 2, xx, h-3), fill=P['dark'])
                        d.line((xx+1, 3, xx+1, h-4), fill=P['lit'])
                if w > 8 and h > 8:
                    for xx in [2, w-3]:
                        for yy in [2, h-3]:
                            d.point((xx, yy), fill=P['edge'])
            if style == 'deck':
                for yy in range(3, h-2, 5):
                    for xx in range(3+(yy%2)*2, w-2, 6):
                        d.line((xx, yy, min(w-2,xx+1), yy), fill=P['dark'])
            elif style in ('vents', 'grille'):
                d.rectangle((0, 0, w-1, h-1), fill=P['dark'])
                if style == 'grille':
                    for xx in range(2, w-1, 3):
                        d.line((xx, 2, xx, h-3), fill=P['edge'])
                        d.line((xx+1, 2, xx+1, h-3), fill=P['black'])
                else:
                    for yy in range(2, h-1, 3):
                        d.line((2, yy, w-3, yy), fill=P['black'])
                        d.line((2, yy+1, w-3, yy+1), fill=P['lit'])
            elif style == 'windshield':
                d.rectangle((2, 2, w-3, h-3), fill=P['black'])
                if w >= 8 and h >= 7:
                    d.rectangle((3, 3, w-4, h-4), fill=P['glass'])
                    d.line((4, 3, w-5, 3), fill=P['glass_hi'])
                    d.line((4, h-4, w//2, h//2), fill=P['black'])
            elif style == 'cab_door':
                for xx in [2,w//2,w-3]:
                    d.line((xx,1,xx,h-2),fill=P['dark'])
                for xx in [w//4,3*w//4]:
                    d.line((xx,3,xx+2,3),fill=P['black'])
                if w>25 and h>9:
                    for k,rows in enumerate([['111','001','111','001','111'],['111','101','101','101','111']]):
                        for yy,row in enumerate(rows):
                            for xx,c in enumerate(row):
                                if c=='1':d.point((4+k*4+xx,h-7+yy),fill=P['cream'])
            elif style == 'cab_windows':
                for k in range(2):
                    x0=k*(w//2)+2;x1=min(w-2,(k+1)*(w//2)-2)
                    d.rectangle((x0,1,x1,h-2),fill=P['deep'])
                    if h>5:
                        d.rectangle((x0+1,2,x1-1,h-3),fill=P['glass'])
                        d.line((x0+1,2,x1-1,2),fill=P['glass_hi'])
            elif style in ('cab_side', 'crew_side', 'crew_front'):
                windows = 2 if style != 'crew_side' else 1
                stride = w//windows
                for k in range(windows):
                    x0, x1 = k*stride+3, min(w-3,(k+1)*stride-3)
                    y0, y1 = 3, min(h-7,max(6,int(h*.43)))
                    if x1 > x0 and y1 > y0:
                        d.rectangle((x0-1, y0-1, x1+1, y1+1), fill=P['deep'])
                        d.rectangle((x0, y0, x1, y1), fill=P['glass'])
                        d.line((x0, y0, x1, y0), fill=P['glass_hi'])
                        d.line((x0+1, y1+4, min(x1,x0+3), y1+4), fill=P['black'])
                if style == 'cab_side' and w > 28:
                    d.line((w//2, 2, w//2, h-3), fill=P['dark'])
                    # Original simple vehicle number, not a copied photographic decal.
                    if h > 17:
                        d.text((3, h-11), '30', fill=P['cream'], font_size=8)
            elif style == 'tire':
                d.rectangle((0, 0, w-1, h-1), fill=P['rubber'])
                for yy in range(0, h, 4):
                    for xx in range(0, w, 5):
                        d.line((xx, yy, min(w-1,xx+2), min(h-1,yy+2)), fill=P['tread'], width=2)
            elif style == 'sidewall':
                d.rectangle((0, 0, w-1, h-1), fill=P['rubber'])
                if w > 8 and h > 8:
                    d.rectangle((2,2,w-3,h-3), outline=P['tread'])
                    for xx in range(5,w-2,6):
                        d.line((xx,2,min(w-3,xx+2),2),fill=P['rubber_hi'])
            elif style == 'hub':
                d.rectangle((0,0,w-1,h-1), fill=P['panel'])
                if w>7 and h>7:
                    d.rectangle((2,2,w-3,h-3),outline=P['lit'])
                    for xx,yy in [(2,2),(w-3,2),(2,h-3),(w-3,h-3)]:
                        d.point((xx,yy),fill=P['steel'])
            elif style == 'tube':
                # Bands and seams are painted at their actual pixel scale.
                if max(w,h)>40:
                    if w>h:
                        for xx in [4,w//3,2*w//3,w-5]:
                            d.line((xx,0,xx,h-1),fill=P['dark'])
                            d.line((xx+1,0,xx+1,h-1),fill=P['lit'])
                    else:
                        for yy in [4,h//3,2*h//3,h-5]:
                            d.line((0,yy,w-1,yy),fill=P['dark'])
                            d.line((0,yy+1,w-1,yy+1),fill=P['lit'])
            elif style == 'perforated':
                d.rectangle((0,0,w-1,h-1),fill=P['panel'])
                for yy in range(2,h-1,3):
                    for xx in range(2,w-1,3):
                        d.point((xx,yy),fill=(0,0,0,0))
            elif style == 'rear_lamps':
                if w>=7 and h>3:
                    d.rectangle((2,1,4,h-2),fill=P['red'])
                    d.rectangle((5,1,6,h-2),fill=P['amber'])
            elif style == 'front_lamps':
                if w>=7 and h>3:
                    d.rectangle((2,1,4,h-2),fill=P['cream'])
                    d.rectangle((5,1,6,h-2),fill=P['amber'])
            elif style in ('rocket_nose_top','rocket_nose_side'):
                d.rectangle((0,0,w-1,h-1),fill=(0,0,0,0))
                pts=[(w//2,0),(0,h-1),(w-1,h-1)] if style.endswith('top') else [(0,h//2),(w-1,0),(w-1,h-1)]
                d.polygon(pts,fill=P['cream'])
            elif style == 'flame':
                d.rectangle((0,0,w-1,h-1),fill=(0,0,0,0))
                # Crossed, pixel-edged cards; this is a replaceable art preview effect.
                for yy in range(h):
                    q=yy/max(1,h-1);half=max(0,int(w*.48*(1-q)))
                    d.line((w//2-half,yy,w//2+half,yy),fill='#ca7c35')
                    if q<.72:
                        half2=max(0,int(half*.5));d.line((w//2-half2,yy,w//2+half2,yy),fill='#e7c77b')
                    if q<.28:d.point((w//2,yy),fill='#fff0b4')
            elif style == 'flame_side':
                d.rectangle((0,0,w-1,h-1),fill=(0,0,0,0))
                for xx in range(w):
                    q=xx/max(1,w-1);half=max(0,int(h*.48*(1-q)))
                    d.line((xx,h//2-half,xx,h//2+half),fill='#ca7c35')
                    if q<.72:
                        half2=max(0,int(half*.5));d.line((xx,h//2-half2,xx,h//2+half2),fill='#e7c77b')
                    if q<.28:d.point((xx,h//2),fill='#fff0b4')
            elif style in ('smoke','smoke_dark'):
                d.rectangle((0,0,w-1,h-1),fill=(0,0,0,0))
                color='#a4aaa0' if style=='smoke' else '#7e877c'
                d.rectangle((w//4,0,max(w//4,w-1-w//4),h-1),fill=color)
                d.rectangle((0,h//4,w-1,max(h//4,h-1-h//4)),fill=color)
            elif style == 'empty':
                d.rectangle((0,0,w-1,h-1),fill=(0,0,0,0))
        self.image.paste(im, (self.x,self.y))
        uv = [self.x,self.y,self.x+w,self.y+h]
        self.cache[key] = uv
        self.regions.append(dict(style=style,uv=uv,size=[w,h]))
        self.x += w+3
        self.row = max(self.row,h)
        return uv


class Model:
    def __init__(self):
        self.atlas=Atlas()
        self.elements=[]
        self.roots=[]
        self.named={}

    def group(self,name,parent=None,origin=(0,0,0),rotation=(0,0,0)):
        assert name not in self.named, name
        g=dict(name=name,uuid=uid(name),origin=[round(v*16,6) for v in origin],rotation=list(rotation),
               export=True,visibility=True,isOpen=False,children=[])
        self.named[name]=g
        (self.roots if parent is None else parent['children']).append(g)
        return g

    def box(self,name,lo,hi,parent,style='body',rotation=(0,0,0),origin=None,faces=None):
        assert all(a<b for a,b in zip(lo,hi)),name
        size=np.array(hi)-lo
        dimensions={'north':(size[0],size[1]),'south':(size[0],size[1]),
                    'east':(size[2],size[1]),'west':(size[2],size[1]),
                    'up':(size[0],size[2]),'down':(size[0],size[2])}
        f={key:dict(uv=self.atlas.tile((faces or {}).get(key,style),w*16,h*16),texture=0)
           for key,(w,h) in dimensions.items()}
        e=dict(name=name,uuid=uid(name),type='cube',box_uv=False,from_=None,
               to=[round(v*16,6) for v in hi],origin=[round(v*16,6) for v in (origin or lo)],
               rotation=list(rotation),inflate=0,mirror_uv=False,visibility=True,export=True,faces=f)
        e['from']=[round(v*16,6) for v in lo];del e['from_']
        self.elements.append(e);parent['children'].append(e['uuid'])
        return e

    def octagon(self,name,center,r,depth,axis,parent,style='body',capstyle=None):
        # Exact octagonal union from two rectangles and four rotated corner squares.
        ax={'x':0,'y':1,'z':2}[axis];cross=[i for i in range(3) if i!=ax]
        a=r*(math.sqrt(2)-1);h=(r-a)/math.sqrt(2)
        shapes=[(-r,-a,r,a,0),(-a,-r,a,r,0)]
        shapes += [(sx*a-h,sy*a-h,sx*a+h,sy*a+h,45) for sx in [-1,1] for sy in [-1,1]]
        for k,(x0,y0,x1,y1,angle) in enumerate(shapes):
            lo=list(center);hi=list(center);p=list(center)
            lo[ax]-=depth/2;hi[ax]+=depth/2
            for j,v0,v1 in zip(cross,[x0,y0],[x1,y1]):
                lo[j]+=v0;hi[j]+=v1;p[j]+=(v0+v1)/2
            rot=[0,0,0];rot[ax]=angle
            facekeys={0:['east','west'],1:['up','down'],2:['north','south']}[ax]
            fs={f:capstyle for f in facekeys} if capstyle else None
            self.box(f'{name}_{k}',lo,hi,parent,style,rot,p,fs)

    def beam(self,name,a,b,width,parent,style='dark'):
        # Used for YZ-plane supports only, anchored at a and extending along local +Y.
        a=np.array(a,float);b=np.array(b,float);d=b-a
        assert abs(d[0])<1e-6
        l=float(np.linalg.norm(d));angle=math.degrees(math.atan2(d[2],d[1]))
        lo=a+[-width/2,0,-width/2];hi=a+[width/2,l,width/2]
        self.box(name,lo.tolist(),hi.tolist(),parent,style,[angle,0,0],a.tolist())

    def data(self,name):
        stream=io.BytesIO();self.atlas.image.save(stream,format='PNG')
        return dict(meta=dict(format_version='4.10',model_format='free',box_uv=False),name=name,
                    model_identifier=name,resolution=dict(width=SIZE,height=SIZE),elements=self.elements,
                    outliner=self.roots,animations=[],textures=[dict(name='smerch.png',path='smerch.png',
                        relative_path='smerch.png',uuid=uid('texture'),id='0',width=SIZE,height=SIZE,
                        uv_width=SIZE,uv_height=SIZE,mode='bitmap',saved=True,
                        source='data:image/png;base64,'+base64.b64encode(stream.getvalue()).decode())])


PIVOT=np.array([0.,2.05,4.55])
RAM_BASE=np.array([.64,1.65,3.05])
RAM_END=np.array([.64,2.14,.25])


def ram_pose(pitch):
    end=PIVOT+motion.rot([pitch,0,0])@(RAM_END-PIVOT)
    delta=end-RAM_BASE
    return math.degrees(math.atan2(delta[2],delta[1])),float(np.linalg.norm(delta))


def geometry():
    m=Model();truck=m.group('carrier')
    frame=m.group('chassis',truck)
    for x in [-.7,.7]:
        m.box(f'frame_rail_{x}',(x-.12,.72,-5.5),(x+.12,1.12,5.65),frame,'dark')
    for i,z in enumerate([-4.5,-2,0,2.7,4.9]):
        m.box(f'crossmember_{i}',(-1.35,.82,z-.12),(1.35,1.06,z+.12),frame,'deep')
    m.box('driveline',(-.14,.55,-3.7),(.14,.85,4.7),frame,'deep')
    m.box('front_bumper',(-1.64,.8,-6.0),(1.64,1.16,-5.74),frame,'dark')
    m.box('rear_bumper',(-1.5,.66,5.6),(1.5,.98,5.86),frame,'dark')
    for s in [-1,1]:
        m.box(f'bumper_lights_{s}',(s*1.27-.24,.86,-6.05),(s*1.27+.24,1.14,-5.99),frame,'dark',faces={'north':'front_lamps'})
        m.box(f'front_tow_{s}',(s*.9-.09,.81,-6.1),(s*.9+.09,1.04,-5.93),frame,'red')
        m.box(f'underside_guard_{s}',(s*.9-.3,.46,-5.35),(s*.9+.3,.58,-4.45),frame,'deep',[15,0,0])
    wheels=m.group('wheels',truck)
    axles=[-3.95,-1.7,2.55,4.65]
    for i,z in enumerate(axles):
        m.box(f'axle_{i+1}',(-1.45,.57,z-.14),(1.45,.82,z+.14),frame,'deep')
        m.box(f'differential_{i+1}',(-.33,.46,z-.3),(.33,.91,z+.3),frame,'dark')
        for s,side in [(-1,'right'),(1,'left')]:
            center=(s*1.38,.77,z)
            steer=m.group(f'steer_{i+1}_{side}',wheels,center)
            wheel=m.group(f'wheel_{i+1}_{side}',steer,center)
            # Uniform overlapping cap faces avoid coplanar texture fighting; tread stays on the perimeter.
            m.octagon(f'tire_{i+1}_{side}',center,.77,.52,'x',wheel,'tire','rubber')
            hubcenter=(s*1.665,.77,z)
            m.octagon(f'hub_{i+1}_{side}',hubcenter,.39,.075,'x',wheel,'panel','panel')
            m.box(f'axle_cap_{i+1}_{side}',(s*1.7-.05,.63,z-.14),(s*1.7+.05,.91,z+.14),wheel,'dark',faces={'east':'hub','west':'hub'})
    body=m.group('bodywork',truck)
    # Side decks, running boards, toolboxes, fuel and four-wheel fender runs.
    for s,side in [(-1,'right'),(1,'left')]:
        x=s*1.4
        m.box(f'walkway_{side}',(x-.24,1.51,-3.2),(x+.24,1.64,5.47),body,'deck')
        m.box(f'fuel_tank_{side}',(x-.24,.58,-.65),(x+.24,1.25,1.55),body,'fuel')
        for z in [-.4,1.25]:
            m.box(f'tank_strap_{side}_{z}',(x-.26,.57,z-.04),(x+.26,1.28,z+.04),body,'dark')
        m.box(f'toolbox_{side}',(x-.25,1.16,-2.95),(x+.25,1.54,-2.55),body,'body')
        for a,b,label in [(-2.52,-.85,'mid'),(1.7,5.5,'rear')]:
            m.box(f'fender_{side}_{label}',(x-.34,1.59,a),(x+.34,1.72,b),body,'body')
        for z in [-.82,5.51]:
            m.box(f'mudflap_{side}_{z}',(x-.32,.55,z),(x+.32,1.61,z+.08),body,'rubber')
        # Only the functional step bars and mirror supports use small geometry.
        if side=='left':
            for z in [-4.95,-3.45]:
                m.box(f'cab_step_drop_{z}',(1.45,.64,z),(1.53,1.25,z+.08),body,'dark')
            m.box('cab_step', (1.45,.6,-4.95),(1.74,.7,-3.37),body,'deck')
        m.box(f'tail_lamps_{side}',(x-.23,.91,5.51),(x+.23,1.21,5.68),body,'body',faces={'south':'rear_lamps'})
    # Offset driver cab, broad low grille and taller separate crew cabin.
    cab=m.group('driver_cab',truck)
    m.box('cab_lower',(.22,1.13,-5.74),(1.56,2.02,-4.73),cab,'body',faces={'east':'cab_door'})
    m.box('cab_over_wheel',(.22,1.6,-4.73),(1.56,2.02,-3.2),cab,'body',faces={'east':'cab_door'})
    m.box('cab_upper',(.22,2.02,-5.36),(1.56,2.73,-3.2),cab,'body',faces={'east':'cab_windows','west':'cab_windows'})
    m.box('cab_windshield',(.22,1.96,-5.75),(1.56,2.83,-5.65),cab,'body',[23,0,0],(.22,1.96,-5.7),{'north':'windshield'})
    for s,x in enumerate([.22,1.4975]):
        m.box(f'windshield_cheek_{s}',(x,1.96,-5.7),(x+.0625,2.83,-5.14),cab,'olive',[23,0,0],(x,1.96,-5.7))
    m.box('cab_roof',(.16,2.73,-5.42),(1.62,2.86,-3.13),cab,'body')
    m.box('roof_hatch',(.45,2.86,-4.65),(1.28,2.93,-3.7),cab,'panel')
    m.box('mirror_arm',(1.55,2.07,-5.3),(1.85,2.15,-5.22),cab,'deep')
    m.box('mirror',(1.79,1.95,-5.34),(1.92,2.38,-5.22),cab,'dark',faces={'south':'steel_dark'})
    m.box('headlamp_housing',(.4,2.85,-5.12),(.77,3.13,-4.93),cab,'panel',faces={'north':'cream'})
    engine=m.group('engine_cover',truck)
    m.box('nose',(-1.55,1.15,-5.73),(.18,1.94,-4.73),engine,'body',faces={'north':'grille','up':'vents'})
    m.box('engine_over_wheel',(-1.55,1.6,-4.73),(.18,1.94,-3.3),engine,'body',faces={'up':'vents'})
    m.box('nose_top_slope',(-1.55,1.89,-5.68),(.18,2.03,-4.9),engine,'body',[-8,0,0],(-1.55,1.89,-5.68))
    m.box('engine_rear',(-1.43,1.65,-4.5),(.18,2.48,-3.12),engine,'body',faces={'west':'vents','up':'vents'})
    m.box('grille_guard_top',(-1.6,1.88,-5.85),(.13,1.96,-5.77),engine,'dark')
    m.box('grille_guard_low',(-1.6,1.23,-5.85),(.13,1.31,-5.77),engine,'dark')
    crew=m.group('crew_cabin',truck)
    m.box('crew_body',(-1.42,1.61,-3.12),(1.42,3.21,-1.55),crew,'body',faces={'north':'crew_front','east':'crew_side','west':'crew_side','south':'vents'})
    m.box('crew_roof',(-1.48,3.21,-3.16),(1.48,3.34,-1.51),crew,'deck')
    for x in [-.8,.8]:
        m.box(f'crew_hatch_{x}',(x-.4,3.34,-2.87),(x+.4,3.4,-1.95),crew,'panel')
    m.box('antenna_base',(-1.25,3.34,-2.9),(-1.04,3.52,-2.69),crew,'deep')
    m.box('antenna',(-1.17,3.5,-2.82),(-1.11,4.52,-2.76),crew,'dark')

    mount=m.group('mount_base')
    m.box('mount_deck',(-1.12,1.13,1.8),(1.12,1.5,5.2),mount,'dark')
    m.octagon('bearing',(0,1.57,3.55),.96,.22,'y',mount,'panel')
    turn=m.group('turntable',origin=(0,1.65,3.55))
    m.box('rotating_bed',(-1.05,1.64,2.1),(1.05,1.85,5.18),turn,'dark')
    for s in [-1,1]:
        m.box(f'pivot_cheek_{s}',(s*.86-.13,1.72,4.28),(s*.86+.13,2.2,4.82),turn,'body')
        m.octagon(f'pivot_pin_{s}',(s*1.02,2.05,4.55),.2,.12,'x',turn,'steel_dark')
    elev=m.group('elevation',turn,PIVOT)
    for s in [-1,1]:
        m.box(f'cradle_rail_{s}',(s*.58-.12,1.94,-1.37),(s*.58+.12,2.15,5.58),elev,'dark')
    for i,z in enumerate([-1.15,1.05,3.35,5.2]):
        m.box(f'cradle_cross_{i}',(-1.47,2.05,z-.095),(1.47,2.21,z+.095),elev,'dark')
        # Structural side clamps and central web; tube bands themselves stay in texture.
        for s in [-1,1]:
            m.box(f'clamp_leg_{i}_{s}',(s*1.48-.065,2.13,z-.08),(s*1.48+.065,3.1,z+.08),elev,'panel')
        m.box(f'center_web_{i}',(-.35,2.14,z-.08),(.35,3.18,z+.08),elev,'panel')
    tube_rows=[(3.31,[-.75,-.25,.25,.75]),(2.79,[-1.25,-.75,.75,1.25]),(2.27,[-1.25,-.75,.75,1.25])]
    idx=0
    for row,(y,xs) in enumerate(tube_rows):
        for x in xs:
            idx+=1;g=m.group(f'tube_{idx:02d}',elev,(x,y,2.1))
            radius=.2375;flat=radius*math.tan(math.pi/8)
            for k in range(8):
                # Hollow octagonal pipe, with an explicitly dark inner wall.
                m.box(f'tube_{idx:02d}_wall_{k}',(x-flat,y+radius-.042,-1.38),(x+flat,y+radius,5.66),
                      g,'tube',[0,0,k*45],(x,y,0),{'down':'deep'})
                m.box(f'tube_{idx:02d}_rear_lip_{k}',(x-flat-.012,y+radius-.065,5.57),(x+flat+.012,y+radius+.022,5.72),
                      g,'dark',[0,0,k*45],(x,y,0),{'south':'steel_dark'})
            cap=m.group(f'cover_{idx:02d}',g,(x,y,-1.42))
            m.octagon(f'tube_{idx:02d}_front_cap',(x,y,-1.42),radius,.08,'z',cap,'panel','panel')
            # Breech top latch is a single functional silhouette detail per tube.
            m.box(f'tube_{idx:02d}_latch',(x-.065,y+.23,5.36),(x+.065,y+.32,5.73),g,'dark')
    for s,side in [(-1,'right'),(1,'left')]:
        m.box(f'rear_service_platform_{side}',(s*.97-.43,1.99,5.65),(s*.97+.43,2.08,6.18),elev,'perforated')
        m.box(f'rear_platform_rail_{side}',(s*.97-.45,2.06,6.13),(s*.97+.45,2.18,6.23),elev,'dark')
    # Two telescoping display actuators, with endpoint-linked animation rather than loose rods.
    a0,l0=ram_pose(0)
    for s,side in [(-1,'right'),(1,'left')]:
        base=RAM_BASE.copy();base[0]*=s
        root=m.group(f'ram_{side}',turn,base,[a0,0,0])
        m.box(f'ram_housing_{side}',(base[0]-.105,base[1],base[2]-.105),
              (base[0]+.105,base[1]+1.72,base[2]+.105),root,'panel')
        rod=m.group(f'ram_rod_{side}',root,base+[0,1.5,0])
        m.box(f'ram_rod_mesh_{side}',(base[0]-.06,base[1]+1.5,base[2]-.06),
              (base[0]+.06,base[1]+l0,base[2]+.06),rod,'steel')
    return m


def add_animations(d):
    a0,l0=ram_pose(0)
    def act(name,length,poses):
        channels={'elevation':{'rotation':[]},'turntable':{'rotation':[]}}
        for side in ['left','right']:
            channels['ram_'+side]={'rotation':[]}
            channels['ram_rod_'+side]={'scale':[]}
        for t,pitch,yaw in poses:
            angle,extent=ram_pose(pitch)
            channels['elevation']['rotation'].append((t,[pitch,0,0]))
            channels['turntable']['rotation'].append((t,[0,yaw,0]))
            for side in ['left','right']:
                channels['ram_'+side]['rotation'].append((t,[angle-a0,0,0]))
                channels['ram_rod_'+side]['scale'].append((t,[1,(extent-1.5)/(l0-1.5),1]))
        return motion.clip(d,name,length,channels)
    steps=motion.smooth_samples([0,0,0],[40,0,0],0,3,60)
    act('deploy',3,[(t,v[0],0) for t,v in steps])
    act('stow',3,[(t,40-v[0],0) for t,v in steps])
    poses=[]
    for t in np.linspace(0,6,121):
        yaw=22*math.sin(t*math.pi/3)
        poses.append((round(float(t),5),40,yaw))
    act('aim',6,poses)['loop']='loop'
    poses=[]
    for t in np.linspace(0,10,201):
        if t<3:
            q=t/3;pitch=40*q*q*(3-2*q);yaw=0
        elif t<7:
            pitch=40;yaw=22*math.sin((t-3)*math.pi/2)
        else:
            q=(t-7)/3;pitch=40*(1-q*q*(3-2*q));yaw=0
        poses.append((round(float(t),5),pitch,yaw))
    act('showcase',10,poses)['loop']='loop'
    wheelchannels={}
    for i in range(1,5):
        for side in ['left','right']:
            wheelchannels[f'wheel_{i}_{side}']={'rotation':[(0,[0,0,0]),(2,[360,0,0])]}
    motion.clip(d,'wheel_roll',2,wheelchannels)['loop']='loop'
    steerchannels={}
    for i in [1,2]:
        for side in ['left','right']:
            steerchannels[f'steer_{i}_{side}']={'rotation':[(0,[0,0,0]),(1,[0,22,0]),(2,[0,0,0]),(3,[0,-22,0]),(4,[0,0,0])]}
    motion.clip(d,'steering',4,steerchannels)['loop']='loop'
    covers={f'cover_{i:02d}':{'position':[(0,[0,0,0]),(.5,[0,0,-5.6]),(1,[0,0,-5.6])],
                             'scale':[(0,[1]*3),(.5,[1]*3),(.51,[.001]*3),(1,[.001]*3)]} for i in range(1,13)}
    motion.clip(d,'remove_transport_covers',1,covers)


def add_launch_geometry(m):
    for i in range(1,13):
        tube=m.named[f'tube_{i:02d}'];x,y,_=np.array(tube['origin'])/16
        rocket=m.group(f'rocket_{i:02d}',tube,(x,y,-1.3))
        m.octagon(f'rocket_body_{i:02d}',(x,y,1.74),.145,4.92,'z',rocket,'olive','dark')
        m.box(f'rocket_band_{i:02d}',(x-.15,y-.15,-.36),(x+.15,y+.15,-.22),rocket,'cream')
        m.box(f'rocket_nose_h_{i:02d}',(x-.145,y-.03125,-1.3),(x+.145,y+.03125,-.71),rocket,'empty',
              faces={'up':'rocket_nose_top','down':'rocket_nose_top'})
        m.box(f'rocket_nose_v_{i:02d}',(x-.03125,y-.145,-1.3),(x+.03125,y+.145,-.71),rocket,'empty',
              faces={'east':'rocket_nose_side','west':'rocket_nose_side'})
        m.box(f'rocket_fins_h_{i:02d}',(x-.2,y-.03125,3.55),(x+.2,y+.03125,4.18),rocket,'dark')
        m.box(f'rocket_fins_v_{i:02d}',(x-.03125,y-.2,3.55),(x+.03125,y+.2,4.18),rocket,'dark')
        flame=m.group(f'flame_{i:02d}',rocket,(x,y,4.18))
        m.box(f'flame_h_{i:02d}',(x-.21,y-.03125,4.18),(x+.21,y+.03125,6.4),flame,'empty',faces={'up':'flame','down':'flame'})
        m.box(f'flame_v_{i:02d}',(x-.03125,y-.21,4.18),(x+.03125,y+.21,6.4),flame,'empty',faces={'east':'flame_side','west':'flame_side'})
        smoke=m.group(f'exhaust_{i:02d}',tube,(x,y,5.74))
        for n,(r,dz) in enumerate([(.27,0),(.45,.65),(.62,1.4)]):
            style='smoke_dark' if n==0 else 'smoke'
            z=5.74+dz
            m.box(f'smoke_xy_{i:02d}_{n}',(x-r,y-r,z-.03125),(x+r,y+r,z+.03125),smoke,'empty',faces={'north':style,'south':style})
            m.box(f'smoke_yz_{i:02d}_{n}',(x-.03125,y-r,z-r),(x+.03125,y+r,z+r),smoke,'empty',faces={'east':style,'west':style})
        # FX cards remain tiny in Edit mode; animation scales expand them to display size.
        # This avoids parking visible cards far outside the vehicle bounding box.
        for group in [flame,smoke]:
            leaves=set(group['children']);origin=np.array(group['origin'])
            for e in m.elements:
                if e['uuid'] not in leaves:continue
                for key in ['from','to','origin']:
                    e[key]=(origin+(np.array(e[key])-origin)*.002).tolist()


def firing_animations(d):
    for clip in d['animations']:
        for i in range(1,13):
            for prefix in ['flame','exhaust']:
                g=next(g for g in motion.groups(d['outliner']) if g['name']==f'{prefix}_{i:02d}')
                clip['animators'][g['uuid']]=dict(name=g['name'],type='bone',keyframes=[dict(
                    uuid=uid(clip['name']+g['name']),channel='scale',time=0,interpolation='linear',
                    data_points=[dict(x=.001,y=.001,z=.001)])])
    deployed=next(a for a in d['animations'] if a['name']=='deploy')
    bones={g['name']:g['uuid'] for g in motion.groups(d['outliner'])}
    def make(name,sequence,length):
        channels={}
        for bone in ['elevation','turntable','ram_left','ram_right','ram_rod_left','ram_rod_right']:
            channel='scale' if 'rod' in bone else 'rotation'
            value=motion.sample(deployed,bones[bone],channel,3).tolist()
            channels[bone]={channel:[(0,value)]}
        for i in range(1,13):
            channels[f'cover_{i:02d}']={'scale':[(0,[.001]*3)]}
            channels[f'flame_{i:02d}']={'scale':[(0,[.001]*3)]}
            channels[f'exhaust_{i:02d}']={'scale':[(0,[.001]*3)]}
        for i,start in sequence:
            channels[f'rocket_{i:02d}']={
                'position':[(0,[0,0,0]),(start,[0,0,0]),(start+.14,[0,0,-16]),
                            (start+.42,[0,0,-112]),(start+1.1,[0,0,-352]),(length,[0,0,-352])],
                'scale':[(0,[1]*3),(start+1.1,[1]*3),(start+1.12,[.001]*3),(length,[.001]*3)]}
            channels[f'flame_{i:02d}']={'scale':[(0,[.001]*3),(start,[.001]*3),
                 (start+.06,[500,500,500]),(start+.22,[420,420,600]),(start+.45,[500,500,500]),
                 (start+.9,[400,400,600]),(start+1.11,[.001]*3),(length,[.001]*3)]}
            channels[f'exhaust_{i:02d}']={'scale':[(0,[.001]*3),(start,[.001]*3),
                 (start+.1,[500]*3),(start+.5,[750]*3),(start+1.1,[.001]*3),(length,[.001]*3)]}
        motion.clip(d,name,length,channels)
    for i in range(1,13):make(f'fire_{i:02d}',[(i,.6)],2.5)
    make('launch_salvo',[(i,.6+(i-1)*.32) for i in range(1,13)],6.2)
    # An explicit presentation reset makes it easy to inspect the loaded state.
    reset={}
    for i in range(1,13):
        reset[f'rocket_{i:02d}']={'position':[(0,[0,0,0])],'scale':[(0,[1]*3)]}
        reset[f'cover_{i:02d}']={'scale':[(0,[1]*3)]}
        for prefix in ['flame','exhaust']:reset[f'{prefix}_{i:02d}']={'scale':[(0,[.001]*3)]}
    motion.clip(d,'reload_visual_reset',.2,reset)


def split_model(d,name,roots,offset=(0,0,0)):
    result=copy.deepcopy(d);result['name']=name;result['model_identifier']=name
    result['outliner']=[g for g in result['outliner'] if g['name'] in roots]
    gs=list(motion.groups(result['outliner']));gids={g['uuid'] for g in gs}
    ids={v for g in gs for v in g['children'] if isinstance(v,str)}
    result['elements']=[e for e in result['elements'] if e['uuid'] in ids]
    for a in result['animations']:
        a['uuid']=uid(name+':'+a['name'])
        a['animators']={k:v for k,v in a['animators'].items() if k in gids}
    result['animations']=[a for a in result['animations'] if a['animators']]
    motion.shift_model(result,np.array(offset)*16)
    return result


def export_obj(d,path,clip=None,t=0):
    boxes=motion.scene(d,clip or {},t)
    lines=['# Original Minecraft-style model; units=blocks.','mtllib smerch.mtl','usemtl smerch']
    vertex=1;tex=1
    for b in boxes:
        lines.append('o '+b['name'])
        for p in b['_points']/16:
            lines.append('v '+' '.join(f'{x:.7f}' for x in p))
        for face,ids in core.FACES.items():
            u0,v0,u1,v1=b['faces'][face]
            coords=([(u0,v0),(u0,v1),(u1,v1),(u1,v0)] if face=='up' else
                    [(u0,v0),(u1,v0),(u1,v1),(u0,v1)] if face=='down' else
                    [(u0,v1),(u1,v1),(u1,v0),(u0,v0)])
            for u,v in coords:
                lines.append(f'vt {u/SIZE:.7f} {1-v/SIZE:.7f}')
            lines.append('f '+' '.join(f'{vertex+j}/{tex+k}' for k,j in enumerate(ids)))
            tex+=4
        vertex+=8
    path.write_text('\n'.join(lines)+'\n',encoding='utf-8')


def renderer():
    env=motion.fixed_renderer()
    # Readable neutral studio light, still flat-shaded and nearest-neighbour texture sampling.
    import inspect
    source=inspect.getsource(env['render_fixed']) if False else inspect.getsource(core.render)
    source=source.replace('def render(', 'def render_art(')
    source=source.replace('if abs(direction[1])<.95:right,up=up,-right','if False:right,up=up,-right')
    source=source.replace('pts=np.concatenate([world_points(b)@basis.T for b in active])','pts=CAMERA_POINTS@basis.T')
    source=source.replace('[18+int(5*yy/height),28+int(5*yy/height),37+int(7*yy/height)]','[213-int(12*yy/height),219-int(12*yy/height),217-int(12*yy/height)]')
    source=source.replace('shade=.62+.38*max(0,np.dot(normal,light))','shade=.76+.24*max(0,np.dot(normal,light))')
    # The inherited renderer mapped top-face U along Z, stretching narrow pipe UVs.
    # Blockbench top/bottom UVs use X for U and Z for V, just like our atlas/exporter.
    source=source.replace('uv=np.array([[u0,v1],[u1,v1],[u1,v0],[u0,v0]])',
        "uv=np.array([[u0,v0],[u0,v1],[u1,v1],[u1,v0]] if face=='up' else [[u0,v0],[u1,v0],[u1,v1],[u0,v1]] if face=='down' else [[u0,v1],[u1,v1],[u1,v0],[u0,v0]])")
    env['SIZE']=SIZE
    exec(source,env)
    return env


def render(d,atlas,view,size=(1500,900),clip=None,t=0,bounds=None):
    env=renderer();boxes=motion.scene(d,clip or {},t)
    env['BOXES']=boxes;env['CAMERA_POINTS']=np.concatenate([b['_points'] for b in boxes]) if bounds is None else bounds
    return env['render_art'](atlas,view,*size)


def annotate(im,title,subtitle):
    result=Image.new('RGB',(im.width,im.height+110),'#d5dbd9')
    result.paste(im,(0,110));dr=ImageDraw.Draw(result)
    dr.text((30,24),title,font=core.font(28),fill='#26332c')
    dr.text((32,63),subtitle,font=core.font(15),fill='#536153')
    return result


def previews(d,atlas):
    deployed=next(a for a in d['animations'] if a['name']=='deploy')
    hero=render(d,atlas,[1,.55,-1.05],(1600,980))
    hero=annotate(hero,'BM-30 / SMERCH','12-TUBE LAUNCHER + 8x8 CARRIER  |  Original editable Minecraft art')
    hero.save(OUT/'preview_transport.png')
    elevated=render(d,atlas,[1,.45,-1.1],(1600,1100),deployed,3)
    elevated=annotate(elevated,'BM-30 / DEPLOYED','Independent traverse + elevation  |  Endpoint-linked support animation')
    elevated.save(OUT/'preview_deployed.png')
    rear=render(d,atlas,[.7,.35,1],(1400,950))
    rear=annotate(rear,'REAR / LAUNCH TUBE ARRANGEMENT','Top: four central tubes  |  Middle + lower: two tubes on each side')
    rear.save(OUT/'preview_rear.png')
    grey=Image.new('RGBA',atlas.size,(164,171,165,255));grey.putalpha(atlas.getchannel('A'))
    gm=render(d,grey,[1,.55,-1.05],(1400,900))
    gm=annotate(gm,'SILHOUETTE / GREY MODEL','Same exported geometry  |  No painted panel lines')
    gm.save(OUT/'preview_grey.png')
    sheet=Image.new('RGB',(1800,1320),'#d5dbd9')
    views=[([1,.001,0],'LEFT'),([-1,.001,0],'RIGHT'),([0,.001,-1],'FRONT'),([0,.001,1],'REAR'),([0,1,0],'TOP'),([1,.55,-1.05],'THREE-QUARTER')]
    for i,(v,label) in enumerate(views):
        tile=render(d,atlas,v,(900,440))
        ImageDraw.Draw(tile).text((20,15),label,font=core.font(20),fill='#26332c')
        sheet.paste(tile,((i%2)*900,(i//2)*440))
    sheet.save(OUT/'orthographic.png')
    for filename in ['carrier','launcher']:
        component=json.loads((OUT/(filename+'.bbmodel')).read_text(encoding='utf-8'))
        im=render(component,atlas,[1,.55,-1.05],(1300,800))
        im=annotate(im,'SMERCH / '+filename.upper(),'Separate editable component  |  Shared original 512px atlas')
        im.save(OUT/(filename+'_preview.png'))


def animate_preview(d,atlas):
    clip=next(a for a in d['animations'] if a['name']=='showcase')
    # Fixed bounds from sampled actual model geometry prevent camera breathing.
    bounds=np.concatenate([b['_points'] for t in np.linspace(0,10,21) for b in motion.scene(d,clip,t)])
    frames=[]
    for i,t in enumerate(np.linspace(0,10,81)):
        f=render(d,atlas,[1,.48,-1.1],(900,670),clip,float(t),bounds)
        dr=ImageDraw.Draw(f)
        dr.text((22,18),'BM-30  /  ARTICULATED MODEL',font=core.font(23),fill='#26332c')
        phase='DEPLOY' if t<3 else ('TRAVERSE' if t<7 else 'STOW')
        dr.text((23,53),f'{phase}   {t:04.1f}s',font=core.font(15),fill='#536153')
        frames.append(f)
        if i%20==0:print(f'animation {i}/80',flush=True)
    frames[0].save(OUT/'articulation.gif',save_all=True,append_images=frames[1:],duration=125,loop=0,optimize=False)


def launch_preview(d,atlas):
    clip=next(a for a in d['animations'] if a['name']=='launch_salvo')
    bounds=np.array([[x,y,z] for x in [-40,40] for y in [0,180] for z in [-135,105]])
    frames=[];story=[]
    for i,t in enumerate(np.linspace(0,6.2,63)):
        im=render(d,atlas,[1,.35,-1.25],(1000,760),clip,float(t),bounds)
        im=annotate(im,'SMERCH / 12-ROUND DISPLAY SALVO','Editable model animation  |  Preview flame + smoke cards')
        ImageDraw.Draw(im).text((32,88),f'{t:04.1f}s',font=core.font(14),fill='#536153')
        frames.append(im)
        if i in [0,8,16,24,36,50]:story.append(im.copy())
        if i==16:im.save(OUT/'preview_launch.png')
        if i%15==0:print(f'launch animation {i}/62',flush=True)
    frames[0].save(OUT/'launch_salvo.gif',save_all=True,append_images=frames[1:],duration=100,loop=0,optimize=False)
    single=next(a for a in d['animations'] if a['name']=='fire_01')
    singleframes=[]
    for t in np.linspace(0,2.5,26):
        im=render(d,atlas,[1,.35,-1.25],(1000,760),single,float(t),bounds)
        singleframes.append(annotate(im,'SMERCH / SINGLE TUBE','Tube 01  |  Model animation preview'))
    singleframes[0].save(OUT/'launch_single.gif',save_all=True,append_images=singleframes[1:],duration=100,loop=0,optimize=False)
    sheet=Image.new('RGB',(1500,870*2),'#d5dbd9')
    for i,f in enumerate(story):sheet.paste(f.resize((500,435),Image.Resampling.NEAREST),((i%3)*500,(i//3)*435))
    sheet.crop((0,0,1500,870)).save(OUT/'launch_storyboard.png')


def validate_launch(d):
    gs={g['name']:g for g in motion.groups(d['outliner'])}
    assert len([n for n in gs if n.startswith('rocket_')])==12
    clips={a['name']:a for a in d['animations']}
    for i in range(1,13):
        clip=clips[f'fire_{i:02d}']
        # At +0.42s the tail is beyond the front opening, in model units (not blocks).
        travel=motion.sample(clip,gs[f'rocket_{i:02d}']['uuid'],'position',1.02)[2]
        assert 4.2*16+travel < -1.46*16
        assert motion.sample(clip,gs[f'rocket_{i:02d}']['uuid'],'position',1.5)[2]<-112
        for j in range(1,13):
            if j!=i:assert np.all(motion.sample(clip,gs[f'rocket_{j:02d}']['uuid'],'position',1.5)==0)
        assert motion.sample(clip,gs[f'flame_{i:02d}']['uuid'],'scale',0)[0]==.001
    for i in range(1,13):
        assert motion.sample(clips['launch_salvo'],gs[f'rocket_{i:02d}']['uuid'],'scale',6.2)[0]==.001
    points=motion.scene(d,clips['launch_salvo'],0)
    truck={v for g in motion.groups([gs['carrier']]) for v in g['children'] if isinstance(v,str)}
    rest={b['uuid']:b['_points'] for b in points if b['uuid'] in truck}
    for t in [.7,1.6,3,4.4,6.2]:
        for b in motion.scene(d,clips['launch_salvo'],t):
            assert np.all(np.isfinite(b['_points']))
            if b['uuid'] in truck:assert np.allclose(b['_points'],rest[b['uuid']])
    return dict(projectiles=12,independent_fire_clips=12,salvo_rounds=12,carrier_static=True,
                other_projectiles_static_in_single_fire=True,preview_effects='Crossed pixel cards; replace with runtime particles',
                trajectory='Display translation only; no ballistic or damage simulation')


def validate(d,atlas):
    gs=list(motion.groups(d['outliner']));ids={g['uuid'] for g in gs};elements={e['uuid'] for e in d['elements']}
    leaves=[v for g in gs for v in g['children'] if isinstance(v,str)]
    assert len(elements)==len(d['elements'])
    assert len(ids)==len(gs)
    assert len(leaves)==len(set(leaves)) and set(leaves)==elements
    assert not ids&elements
    tubes=[g for g in gs if g['name'].startswith('tube_')]
    wheels=[g for g in gs if g['name'].startswith('wheel_')]
    assert len(tubes)==12 and len(wheels)==8
    max_uv_rounding=0
    for e in d['elements']:
        lengths=np.array(e['to'])-e['from'];assert np.all(lengths>0)
        for f,axes in [('north',(0,1)),('south',(0,1)),('east',(2,1)),('west',(2,1)),('up',(0,2)),('down',(0,2))]:
            uv=e['faces'][f]['uv'];assert all(0<=n<=SIZE for n in uv)
            dims=np.array(uv[2:])-uv[:2]
            rounding=np.abs(dims-lengths[list(axes)])
            assert np.all(rounding<=.51),(e['name'],f,rounding)
            max_uv_rounding=max(max_uv_rounding,float(max(rounding)))
    base={b['uuid']:b['_points'] for b in motion.scene(d,{},0)}
    carrier=next(g for g in d['outliner'] if g['name']=='carrier')
    carrierids={v for g in motion.groups([carrier]) for v in g['children'] if isinstance(v,str)}
    for a in d['animations']:
        assert set(a['animators']).issubset(ids)
        if a['name'] in ['wheel_roll','steering']:continue
        for t in [0,a['length']*.27,a['length']*.62,a['length']]:
            for b in motion.scene(d,a,t):
                assert np.all(np.isfinite(b['_points']))
                if b['uuid'] in carrierids:assert np.max(np.abs(b['_points']-base[b['uuid']]))<1e-7
    # Sample between keyframes as well as on keys to catch interpolation separation.
    gbyname={g['name']:g for g in gs};a0,l0=ram_pose(0);maxgap=0
    for a in d['animations']:
        if a['name'] in ['wheel_roll','steering']:continue
        for t in np.linspace(0,a['length'],91):
            pitch=motion.sample(a,gbyname['elevation']['uuid'],'rotation',t)[0]
            expected=PIVOT+motion.rot([pitch,0,0])@(RAM_END-PIVOT)
            angle=a0+motion.sample(a,gbyname['ram_left']['uuid'],'rotation',t)[0]
            scale=motion.sample(a,gbyname['ram_rod_left']['uuid'],'scale',t)[1]
            actual=RAM_BASE+motion.rot([angle,0,0])@np.array([0,1.5+(l0-1.5)*scale,0])
            gap=float(np.linalg.norm(expected-actual));maxgap=max(gap,maxgap)
    assert maxgap<.005,maxgap
    return dict(model='smerch',cubes=len(d['elements']),groups=len(gs),tubes=len(tubes),wheels=len(wheels),
                texture=[SIZE,SIZE],opaque_palette=len({tuple(p) for p in np.asarray(atlas).reshape(-1,4) if p[3]}),
                texels_per_block=16,maximum_uv_rounding_pixels=round(max_uv_rounding,5),
                maximum_actuator_endpoint_gap_blocks=round(maxgap,7),carrier_static_during_launcher_animation=True,
                animations=[a['name'] for a in d['animations']],exported_files_reloaded=True,
                blockbench_gui_tested=False,minecraft_tested=False,
                bounds_blocks=(np.array([np.concatenate(list(base.values())).min(0),np.concatenate(list(base.values())).max(0)])/16).tolist())


def main():
    OUT.mkdir(parents=True,exist_ok=True)
    m=geometry();d=copy.deepcopy(m.data('smerch_complete'));add_animations(d)
    add_launch_geometry(m);firing=m.data('smerch_launch_animated');add_animations(firing);firing_animations(firing)
    d['textures']=copy.deepcopy(firing['textures'])
    models={'smerch_complete':d,'carrier':split_model(d,'smerch_carrier',{'carrier'}),
            'launcher':split_model(d,'smerch_launcher',{'mount_base','turntable'},(0,-1.13,-2.2))}
    models['smerch_launch_animated']=firing
    m.atlas.image.save(OUT/'smerch.png')
    (OUT/'uv_regions.json').write_text(json.dumps(m.atlas.regions,indent=2),encoding='utf-8')
    (OUT/'smerch.mtl').write_text('newmtl smerch\nKa 1 1 1\nKd 1 1 1\nKs 0 0 0\nd 1\nillum 1\nmap_Kd smerch.png\n',encoding='utf-8')
    for name,model in models.items():
        path=OUT/(name+'.bbmodel');path.write_text(json.dumps(model,ensure_ascii=False,indent=2),encoding='utf-8')
        loaded=json.loads(path.read_text(encoding='utf-8'))
        if name!='smerch_launch_animated':export_obj(loaded,OUT/(name+'.obj'))
    d=json.loads((OUT/'smerch_complete.bbmodel').read_text(encoding='utf-8'))
    atlas=Image.open(OUT/'smerch.png').convert('RGBA')
    assert base64.b64decode(d['textures'][0]['source'].split(',')[1])==(OUT/'smerch.png').read_bytes()
    report=validate(d,atlas)
    firing=json.loads((OUT/'smerch_launch_animated.bbmodel').read_text(encoding='utf-8'))
    report['launch_animation']=validate_launch(firing)
    (OUT/'validation.json').write_text(json.dumps(report,indent=2),encoding='utf-8')
    print(json.dumps(report),flush=True)
    export_obj(d,OUT/'smerch_deployed.obj',next(a for a in d['animations'] if a['name']=='deploy'),3)
    previews(d,atlas)
    if '--still' not in sys.argv:
        animate_preview(d,atlas)
        launch_preview(firing,atlas)
    print('Assets:',OUT,flush=True)


if __name__=='__main__':
    main()
