"""Editable game art. Unit is one soldier model pixel (1/32 block).
A profile runs along -Z. Cross-sections are clipped rectangles or octagons.
The same quad and pixel data goes to SAM, the turntable and the GLB exporter.
"""
from pathlib import Path
from math import sin,cos,pi,dist,hypot,isfinite
import json,struct,zlib,io
from PIL import Image

HERE=Path(__file__).resolve().parent
ROOT=HERE if (HERE/'sam_models').exists() else HERE.parents[2]/'src/main/resources/assets/radaraddon'
COLORS={
 'iron':'20262c 303a43 42505a 596873 80909a',
 'blue':'151b21 232b34 333f4c 485665 647686',
 'black':'0e1216 171c21 23292e 363d42 535e62',
 'light':'323c40 455157 5c696c 748387 9daba7',
 'walnut':'3a2018 602f1d 864324 ae6330 ca8147',
 'grain':'422318 713920 93502c ad6334 d48c52',
 'leaf':'323426 474b36 616748 788159 979d6e',
 'sage':'383f2d 555e3b 747e4d 8d995e a7ae78',
 'web':'222b21 35402e 464f3a 5a6646 83905e',
 'brass':'62381d 906030 c28e40 e4b860 f6d68e',
 'lens':'0c1d24 193343 225168 538b95 a3d6ce',
 'paper':'555341 827f60 b6ae81 d6d1ab e7e4c7'
}
S=128
def sheet():
    # Paint native directional pixel rows. Light edge and groove are sparse.
    im=Image.new('RGB',(S,S))
    for j,(name,colors) in enumerate(COLORS.items()):
        for x in range(S):
            for y in range(10):
                level=2
                if name in ('walnut','grain'):
                    level=[2,3,2,1,2,3,2,2,1,2][(y+(x//8)%3)%10]
                    if (x+y*11)%19<3: level=min(4,level+1)
                elif name=='lens':
                    level=4 if (x+y)%6==1 else 2 if y<5 else 1
                elif y==0:level=3 if x%13!=2 else 4
                elif y==1 and x%15<4:level=3
                elif y>=8:level=1 if y==8 else 0
                elif (x+7*y)%23<2:level=1
                elif y==4 and x%17<4:level=3
                im.putpixel((x,j*10+y),tuple(bytes.fromhex(colors.split()[level])))
    return im
ATLAS=sheet()
def bone(name):
    return dict(name=name,p=[0,0,0],r=[0,0,0],cell=0,ready=dict(p=[],r=[],s=[]),launch=dict(p=[],r=[],s=[]),q=[],children=[])
def begin(name,origin=(0,0,0)):
    global model,offset,part
    model=bone(name)
    offset=origin
    part=model
def group(name):
    global part
    part=bone(name)
    model['children'].append(part)
def put(a,b,c,d,mat):
    pts=[tuple((v+o)/32 for v,o in zip(p,offset)) for p in (a,b,c,d)]
    u,v=[[y-x for x,y in zip(a,p)] for p in (b,d)]
    n=[u[i-2]*v[i-1]-u[i-1]*v[i-2] for i in range(3)]
    l=hypot(*n)
    assert l>1e-7,(a,b,c,d)
    n=[f/l for f in n]
    w=max(.25,(dist(a,b)+dist(c,d))*.5)
    h=max(.25,(dist(a,d)+dist(b,c))*.5)
    # Tile long side horizontally without stretching texels.
    if h>w:
        pts=pts[1:]+pts[:1]
        w,h=h,w
    assert w<120 and h<=10.01,(w,h)
    x=(len(part['q'])*7)%29+1
    y=list(COLORS).index(mat)*10
    if h<1.5:y+=3
    q=[]
    for p,(s,t) in zip(pts,[(0,0),(w,0),(w,h),(0,h)]):
        q.extend(round(value,7) for value in (*p,(x+s)/S,(y+t)/S,*n))
    assert len(q)==32 and all(map(isfinite,q))
    part['q'].append(q)
def section(a,y,w,h,cut,x=0):
    r=w/2;v=h/2
    k=min(cut,.48*w,.48*h)
    coords=[(-r+k,-v),(r-k,-v),(r,-v+k),(r,v-k),(r-k,v),(-r+k,v),(-r,v-k),(-r,-v+k)] if k else [(-r,-v),(r,-v),(r,v),(-r,v)]
    return [(x+s,y+t,-a) for s,t in coords]
def cap(r,reverse,mat):
    if reverse:r=list(reversed(r))
    if len(r)==4:put(*r,mat)
    else:
        # Three quads fill the octagon without a diagonal fan of zero-area triangles.
        put(r[0],r[1],r[2],r[7],mat)
        put(r[7],r[2],r[3],r[6],mat)
        put(r[6],r[3],r[4],r[5],mat)
def profile(mat,cut,*spec,x=0):
    rings=[section(a,y,w,h,cut,x) for a,y,w,h in spec]
    cap(rings[0],False,mat)
    cap(rings[-1],True,mat)
    for r,s in zip(rings,rings[1:]):
        for j in range(len(r)):
            put(r[j-1],s[j-1],s[j],r[j],mat)
def bar(a,b,y,w,h,mat,cut=0,x=0):
    profile(mat,cut,(a,y,w,h),(b,y,w,h),x=x)
def tube(a,b,y,d,mat,x=0):bar(a,b,y,d,d,mat,d*.29,x)
def upright(y0,y1,a0,a1,w,depth,mat,x=0):
    r=[(x+dx,y,-a+dz) for y,a in ((y0,a0),(y1,a1)) for dx,dz in [(-w/2,-depth/2),(w/2,-depth/2),(w/2,depth/2),(-w/2,depth/2)]]
    put(*r[:4],mat);put(*r[4:][::-1],mat)
    for j in range(4):put(r[j-1 if j else 3],r[j+3 if j else 7],r[j+4],r[j],mat)
def finish():
    name=model['name']
    def count(n):return len(n['q'])+sum(map(count,n['children']))
    print(name,count(model))
    (ROOT/'sam_models'/f'{name}.json').write_text(json.dumps({'nodes':[model]},separators=(',',':'))+'\n')
    ATLAS.save(ROOT/'textures/sam'/f'{name}.png',optimize=True)
def sides(a,b,y,x,d,h,m):
    for sign in [-1,1]:bar(a,b,y,d,h,m,x=x*sign)
def guard(a):
    bar(a,a+3,-2.9,.55,.42,'black')
    upright(-2.9,-1.2,a+3,a+2.7,.55,.44,'black')
    upright(-2.35,-1.05,a+1.25,a+1.55,.55,.48,'iron')
def bolt(x,a,y):
    for sign in (-1,1):bar(a,a+.55,y,.21,.55,'light',x=x*sign)

GRIP=(-6.4,42,0)
begin('field_s12',GRIP)
group('polymer')
profile('black',.33,(-5.5,-1.1,2.68,4.6),(-3,-.94,2.65,4.25),(2,-.65,2.36,2.6),(5.9,-.4,1.88,1.76))
bar(-6,-5.4,-1.1,2.8,4.75,'blue',.35)
sides(-4.35,-.8,-.75,1.34,.14,.55,'blue')
bar(4.5,6,-.4,2.24,2.14,'iron',.2)
upright(-6.2,-1.2,5,7.1,1.95,2.5,'black')
bar(3.48,6.27,-6.07,2.1,.59,'blue')
guard(8)
group('receiver')
profile('blue',.28,(5.7,-.18,2.7,2.8),(7.5,.15,2.86,3.55),(16.2,.15,2.9,3.55),(17.4,.08,2.75,3.03))
bar(7.25,16,1.94,2.29,.55,'iron')
bar(7.7,14.8,2.27,1.8,.4,'black')
sides(8.7,14.35,.65,1.47,.18,.65,'black')
bar(8.8,10.35,.67,.8,.48,'light',x=1.74)
for d in (6.6,14.85):bolt(1.45,d,-.58)
bar(11.2,15.7,-1.73,2.93,1.1,'black',.15)
group('fore_end')
profile('black',.32,(17.2,.1,2.76,3.25),(20,.05,2.57,2.93),(24.1,.2,2.38,2.57))
tube(18,26.3,1.17,1.34,'blue')
for a in (18,19.1,20.2,21.3):sides(a,a+.54,-.3,1.28,.28,1.32,'iron')
bar(23.46,24.2,.05,2.64,2.81,'iron',.22)
tube(24,36,.14,1.18,'blue')
bar(25.35,26.4,1,1.32,2.62,'black',.16)
bar(25.51,26.18,2.46,.64,.8,'iron')
tube(34,36.95,.14,1.58,'black')
tube(36.93,37,.14,.88,'blue')
finish()
begin('field_s12_mag',GRIP)
group('curved')
for y0,y1,a,b in [(-5.1,-1.8,14.05,13.4),(-8.12,-5.05,15.25,14.05),(-10.85,-8.08,16.95,15.25)]:
    upright(y0,y1,a,b,2.52,3.94,'iron')
    for sign in (-1,1):
        for dx in (-.83,.72):upright(y0,y1,a+dx,b+dx,.18,.38,'blue',x=1.29*sign)
bar(14.75,19.18,-10.85,2.79,.66,'black',.14)
finish()
begin('field_1897',GRIP)
group('walnut_stock')
profile('walnut',.32,(-6,-3.49,2.72,5.78),(-3,-3.18,2.71,5.15),(3.5,-2.31,2.57,3.93),(5.24,-2.36,2.22,3.15),(7.3,-1.29,1.94,2.02),(9.8,-.39,2.1,1.93))
bar(-6.55,-5.96,-3.49,2.81,5.86,'black',.38)
profile('grain',.2,(3.6,-3.48,2.26,1.6),(5.2,-3.12,2.28,2.14),(6.3,-2.41,2.02,1.54))
group('action')
profile('iron',.22,(9,-.51,2.32,1.96),(10.58,.05,2.68,3),(15.9,.05,2.69,3),(16.4,.23,2.42,2.38))
bar(10.85,15.7,.64,.23,1.19,'black',x=1.35)
bar(11.23,12.66,.56,.2,.87,'light',x=1.5)
bar(15.64,16.47,.09,2.84,3.19,'blue',.25)
upright(.8,1.95,10.4,9.66,1.2,.71,'black')
guard(9.24)
bolt(1.34,10.44,-.47);bolt(1.35,14.72,-.56)
group('barrel')
tube(16.2,38,.75,1.22,'blue')
tube(16.35,34.7,-.71,1.23,'iron')
bar(33.64,34.46,-.11,1.68,3.25,'black',.21)
bar(36.86,37.44,1.44,.49,.67,'brass')
tube(37.95,38.1,.75,.82,'black')
finish()
begin('field_1897_slide',GRIP)
group('slide')
profile('walnut',.44,(20.5,-.83,2.18,1.8),(21.3,-.83,2.61,2.19),(27.9,-.83,2.61,2.19),(28.41,-.83,2.15,1.76))
for a in range(22,28):sides(a,a+.52,-.84,1.3,.18,1.27,'grain')
finish()
begin('field_fal',GRIP)
group('stock')
profile('web',.3,(-5.93,-1.79,2.73,5.1),(-4,-1.58,2.69,4.71),(2.41,-.48,2.21,2.47),(4.68,-.15,2.16,1.79),(6.34,.16,2.46,2.56))
bar(-6.54,-5.91,-1.79,2.84,5.21,'black',.31)
bar(5.84,6.57,.21,2.72,2.91,'black',.25)
upright(-5.65,-1.14,6.06,8.96,2,2.23,'web')
bar(4.69,7.3,-5.59,2.18,.51,'black')
guard(9.65)
group('action')
bar(6.42,17.41,-.36,2.56,2.18,'iron',.15)
profile('blue',.35,(6.4,1,2.37,1.41),(13,.99,2.58,1.83),(17.65,1.04,2.25,1.67))
sides(8,12.65,.13,1.31,.32,.55,'black')
bar(11.55,12.6,.08,.46,.92,'light',x=-1.55)
bar(12.34,16.44,-1.56,2.71,1.3,'blue',.18)
bar(6,7.42,1.72,1.21,1.51,'black')
for a in (6.8,10.1,16.6):bolt(1.3,a,-.8)
upright(1.2,3.42,17,16.54,.5,.45,'iron',x=.9)
bar(12.54,16.92,3.46,.97,.95,'black',.22,x=.9)
group('handguard')
profile('leaf',.37,(17.45,.58,2.71,2.9),(19,.54,2.91,2.97),(28.7,.66,2.3,2.12))
for a in (23,24.65,26.3):sides(a,a+1,1.14,1.25,.29,.51,'black')
sides(18.87,24,-.18,1.38,.21,.42,'web')
bar(28.68,30.35,.62,2.28,2.18,'blue',.25)
bar(29.15,29.94,2,1.01,1.78,'black')
tube(30,40,.32,1,'iron')
tube(38.2,41.72,.32,1.56,'blue')
tube(41.63,41.81,.32,.95,'black')
finish()
begin('field_fal_mag',GRIP)
upright(-7.4,-1.74,14.67,14.45,2.27,3.78,'iron')
for x in (-1.14,1.14):
    for a in (13.44,15.54):upright(-7.27,-2,a+.2,a,.17,.42,'light',x=x)
bar(12.63,16.77,-7.43,2.49,.51,'blue')
finish()

# TOW. Local origin at tube centre or pivot. All proportions are for this game's soldier rig.
begin('field_tow_tube')
group('shell')
tube(-21.1,21.1,0,8.48,'sage')
for sign in (-1,1):
    for mid,w,d,m in [(20.5,2.48,9.5,'black'),(18.91,1.02,9.17,'web'),(12.7,1.17,8.97,'leaf'),(11.83,.54,8.77,'web'),(6.4,.96,8.86,'leaf')]:
        tube(mid*sign-w/2,mid*sign+w/2,0,d,m)
    tube(21.74*sign-.09,21.74*sign+.09,0,7.46,'blue')
    tube(21.86*sign-.09,21.86*sign+.09,0,6.55,'black')
    sides(7.86,10.83,.36,4.27,.18,1.42,'paper')
    sides(8.14,10.22,.36,4.4,.1,.52,'web')
group('handle')
for a in (-3.42,2.44):bar(a,a+1,4.87,1.35,1.78,'web')
bar(-3.49,3.49,5.86,1.47,.85,'black',.15)
finish()
begin('field_tow_mount')
group('cradle')
bar(-9.51,9.52,5.26,7.89,5.1,'leaf',.65)
bar(-10.27,10,7.97,8.11,1.22,'web',.22)
bar(-5.42,5.42,2.13,5.21,2.87,'iron',.3)
bar(-3.72,3.72,.31,7.14,1.97,'black',.34)
sides(-2.65,2.66,2.51,3.8,2.45,5.33,'sage')
sides(-1.35,1.35,2.47,5,.8,2.67,'iron')
sides(-.68,.68,2.47,5.41,.32,1.31,'light')
group('optic')
bar(-5.7,7.85,6.44,4.41,6.36,'sage',.51,x=-5.49)
tube(6.73,10.11,6.58,5.32,'web',-5.65)
tube(9.5,11,6.58,4.64,'black',-5.65)
tube(10.96,11.21,6.58,3.6,'lens',-5.65)
tube(-10.65,-5.34,6.62,3.42,'iron',-5.45)
tube(-11.48,-9.55,6.62,4.03,'black',-5.45)
for a in range(-4,3,2):bar(a,a+1,6,.42,2.34,'web',x=-7.72)
group('controls')
sides(-15.73,-6,4.86,3.38,1.23,1.28,'iron')
sides(-16.33,-14.25,5.48,3.39,2.1,5.02,'black')
sides(-15.88,-14.77,8.04,3.39,1.13,.54,'brass')
finish()
begin('field_tow_leg')
group('leg')
bar(-1.21,1.21,-7.2,2.52,15.17,'leaf',.22)
bar(-.85,.85,-19.7,1.76,11.07,'iron',.14)
bar(-1.34,1.34,-14.73,2.88,2.53,'web',.24)
bar(-1.1,1.1,-2,2.66,2.1,'iron')
bar(-1.24,1.24,-24.99,2.63,1.71,'black',.15)
finish()
begin('field_tow_foot')
bar(-2.68,2.1,.65,3.57,1.3,'black',.19)
bar(-.93,.93,1.69,2.35,1.46,'light')
finish()
