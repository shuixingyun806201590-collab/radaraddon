"""Original, stylized Lancet-inspired game prop. No imported meshes or functional engineering."""
from pathlib import Path
import copy, json, math
import numpy as np
from PIL import Image, ImageDraw
from exporter import export
ROOT=Path(__file__).resolve().parent
parts=[]
F=[[0,2,1],[0,3,2],[4,5,6],[4,6,7],[0,1,5],[0,5,4],[3,7,6],[3,6,2],[0,4,7],[0,7,3],[1,2,6],[1,6,5]]
def mesh(g,t,v,f): parts.append(dict(group=g,tile=t,vertices=np.array(v,float),faces=np.array(f,int),original=0))
def box(g,t,c,s):
    mesh(g,t,np.array([[-1,-1,-1],[1,-1,-1],[1,1,-1],[-1,1,-1],[-1,-1,1],[1,-1,1],[1,1,1],[-1,1,1]])*np.array(s)/2+c,F)
def beam(g,t,a,b,w,h=None):
    a=np.array(a,float);b=np.array(b,float);axis=b-a;axis/=np.linalg.norm(axis)
    ref=[1,0,0] if abs(axis[1])>.95 else [0,1,0]
    side=np.cross(axis,ref);side/=np.linalg.norm(side);up=np.cross(side,axis)
    mesh(g,t,[p+side*x*w/2+up*y*(h or w)/2 for p in (a,b) for x,y in [(-1,-1),(1,-1),(1,1),(-1,1)]],F)
def lathe(g,t,profile,c=(0,0,0),n=12):
    v=[[r*math.cos(a)+c[0],r*math.sin(a)+c[1],z+c[2]] for z,r in profile for a in np.arange(n)*math.tau/n]
    f=[]
    for k in range(len(profile)-1):
        for i in range(n):
            a=k*n+i;b=k*n+(i+1)%n;d=(k+1)*n+i;e=(k+1)*n+(i+1)%n
            f.extend([[a,b,e],[a,e,d]])
    v.extend([[c[0],c[1],profile[0][0]+c[2]],[c[0],c[1],profile[-1][0]+c[2]]])
    for i in range(n):f.extend([[len(v)-2,(i+1)%n,i],[len(v)-1,(len(profile)-1)*n+i,(len(profile)-1)*n+(i+1)%n]])
    mesh(g,t,v,f)
def prism(g,t,poly,thickness):
    # Polygon in x/z; thin y extrusion preserves real sloped edges.
    v=[[x,y,z] for y in (-thickness/2,thickness/2) for x,z in poly];n=len(poly);f=[]
    for i in range(1,n-1):f.extend([[0,i+1,i],[n,n+i,n+i+1]])
    for i in range(n):j=(i+1)%n;f.extend([[i,j,n+j],[i,n+j,n+i]])
    mesh(g,t,v,f)

# Twin guide surfaces; ground support endpoints are derived after the incline.
for x in (-.13,.13):
    box('rail',3,[x,1.03,-.15],[.09,.15,3.7])
    box('rail',6,[x,1.115,-.15],[.105,.018,3.7])
    box('rail',5,[x,1.02,-.15],[.097,.048,3.56])
for z in np.linspace(-1.83,1.55,9):box('rail',4,[0,.96,z],[.36,.045,.065])
for z in (-1.99,1.7):box('rail',4,[0,1.025,z],[.38,.18,.09])
box('rail',9,[0,1.126,-1.9],[.32,.022,.065])
# The carriage is a visual cradle, with no simulated real launch mechanism.
box('carriage',4,[0,1.17,.48],[.37,.09,.91])
for z in (.18,.8):
    for s in (-1,1):beam('carriage',6,[s*.13,1.19,z],[s*.075,1.43,z],.045)
    box('carriage',5,[0,1.43,z],[.19,.06,.07])

C=np.array([0,1.58,.42])
# Classic tandem X arrangement; rounded/faceted camera nose rather than a missile point.
lathe('airframe',0,[(-1.03,.07),(-.96,.115),(-.77,.135),(.64,.11),(.89,.072),(.96,.055)],C)
lathe('airframe',1,[(-.75,.136),(-.72,.136)],C)
lathe('airframe',1,[(.57,.113),(.60,.112)],C)
lathe('airframe',2,[(-1.074,.054),(-1.025,.076),(-.985,.081)],C)
lathe('airframe',10,[(-1.081,.038),(-1.074,.048)],C,n=12)
box('airframe',11,C+[-.018,.019,-1.085],[.016,.012,.005])
for z in (-.61,.35):
    box('airframe',1,C+[0,.134,z],[.095,.014,.15])
    for x in (-.035,.035):box('airframe',4,C+[x,.144,z],[.012,.007,.015])
for station,span,chord in [(-.46,.76,.26),(.65,.50,.185)]:
    for i in range(4):
        start=len(parts);angle=math.pi/4+i*math.pi/2
        poly=[(.10,station-chord*.52),(span*.88,station-chord*.33),(span,station+chord*.08),(span*.95,station+chord*.40),(.10,station+chord*.56)]
        prism('airframe',0,poly,.024)
        prism('airframe',1,[(.15,station+chord*.38),(span*.90,station+chord*.26),(span*.94,station+chord*.39),(.15,station+chord*.52)],.027)
        prism('airframe',8,[(span*.84,station-chord*.31),(span*.9,station-chord*.23),(span*.95,station+chord*.37),(span*.89,station+chord*.38)],.029)
        co=math.cos(angle);si=math.sin(angle);R=np.array([[co,-si,0],[si,co,0],[0,0,1]])
        for p in parts[start:]:p['vertices']=p['vertices']@R.T+C
lathe('airframe',4,[(.87,.067),(.99,.067),(1.025,.037)],C)
lathe('propeller',6,[(1.01,.038),(1.065,.031)],C,n=8)
for s in (-1,1):
    start=len(parts)
    prism('propeller',2,[(.025,1.018),(.30,.984),(.34,1.003),(.31,1.045),(.055,1.066)],.018)
    for p in parts[start:]:
        # blade lies in x/y, z is the shaft direction
        vv=p['vertices'].copy();p['vertices']=np.column_stack((vv[:,0]*s,(vv[:,2]-1.025)*s,vv[:,1]+1.034))+C

# Art-only assembly incline baked once. Motion tracks are relative to this rest pose.
pitch=math.radians(17);R=np.array([[1,0,0],[0,math.cos(pitch),-math.sin(pitch)],[0,math.sin(pitch),math.cos(pitch)]])
origin=np.array([0,1.03,0.]);incline=lambda v:(np.array(v)-origin)@R.T+origin
for p in parts:
    if p['group'] in ('rail','carriage','airframe','propeller'):p['vertices']=incline(p['vertices'])
# Every visible brace terminates inside a shared rail crossmember or leg.
# Compute mounts using the same transform as the rail, avoiding floating ends.
mounts=[]
for z in (-1.2,1.15):
    q=incline([0,.92,z]); mounts.append(q)
    beam('chassis',3,q+[-.32,0,0],q+[.32,0,0],.12,.10)
    lower=[]
    for side in (-1,1):
        foot=np.array([side*.75,.12,q[2]])
        top=q+[side*.24,0,0]
        box('chassis',4,[foot[0],.06,foot[2]],[.38,.12,.32])
        beam('chassis',3,foot,top,.085)
        box('chassis',4,top,[.14,.14,.16])
        box('chassis',6,top+[side*.076,0,0],[.018,.04,.04])
        tie=foot+(top-foot)*((.25-foot[1])/(top[1]-foot[1]))
        lower.append(tie)
        # Fore-aft diagonal also lands on the rail, never in empty space.
        diagonal=incline([side*.13,.96,z+(.28 if z<0 else -.28)])
        beam('chassis',5,foot+(top-foot)*.09,diagonal,.042)
    beam('chassis',3,lower[0],lower[1],.065)
beam('chassis',5,[0,.25,mounts[0][2]],[0,.25,mounts[1][2]],.075)
piv={'chassis':np.zeros(3),'rail':origin.copy(),'carriage':incline([0,1.17,.48]),'airframe':incline(C),'propeller':incline(C+[0,0,1.034])}
parent={'chassis':None,'rail':'chassis','carriage':'rail','airframe':'chassis','propeller':'airframe'}
# smooth timing sampled from continuous curves; presentation units, not real launch parameters.
times=np.linspace(0,4,161);position=[];rotation=[];cart=[];spin=[]
direction=np.array([0,math.sin(pitch),-math.cos(pitch)])
def prop_rotation(angle):
    co=math.cos(angle);si=math.sin(angle)
    m=R@np.array([[co,-si,0],[si,co,0],[0,0,1]])@R.T
    return [math.atan2(-m[1,2],m[2,2]),math.asin(np.clip(m[0,2],-1,1)),math.atan2(-m[0,1],m[0,0])]
for t in times:
    travel=0 if t<.75 else min(1,(t-.75)/.55)**2*1.72
    offset=direction*travel
    if t>1.30:
        u=t-1.30;offset=direction*1.72+np.array([.32*u*u,.92*u+.08*u*u,-3.8*u-.30*u*u])
    ease=max(0,min(1,(t-1.30)/1.15));ease=ease*ease*(3-2*ease)
    position.append(offset);rotation.append([-pitch*.45*ease,-.10*ease,-.06*ease]);cart.append(direction*travel)
    # Rotation around the already inclined longitudinal shaft.
    spin.append(prop_rotation(t*math.tau*4))
# Align the propeller local z spin to the pre-inclined shaft: export uses quaternion Euler XYZ.
# Conjugated rotations preserve the baked rest pose.
clips=[('launch',4,[('airframe','translation',times,position),('airframe','rotation',times,rotation),('carriage','translation',times,cart),('propeller','rotation',times,spin)]),('propeller_idle',1,[('propeller','rotation',np.linspace(0,1,33),[prop_rotation(t*math.tau*2)for t in np.linspace(0,1,33)])])]
colors=['#d2d7cf','#9da99f','#242d2b','#606a4f','#3c463e','#29382f','#adb3a2','#dddddd','#ded7b7','#c5a458','#234347','#73918a','#77816d','#b8c0b4','#515b51','#e4e6dc']
im=Image.new('RGBA',(256,256));d=ImageDraw.Draw(im)
for i,col in enumerate(colors):
    x=i%4*64;y=i//4*64;d.rectangle([x,y,x+63,y+63],fill=col)
    if i in (0,1,3,4):
        rgb=tuple(int(col[k:k+2],16) for k in (1,3,5))
        for j in range(9):
            xx=x+(j*19+5)%54;yy=y+(j*31+8)%54
            d.rectangle([xx,yy,xx+5,yy+2],fill=tuple(min(255,c+4)for c in rgb))
reports={}
for name,keep in [('lancet_set',set(piv)),('lancet_aircraft',{'chassis','airframe','propeller'}),('lancet_launcher',{'chassis','rail','carriage'})]:
    geometry=copy.deepcopy([p for p in parts if p['group'] in keep and (name=='lancet_set' or p['group']!='chassis' or name=='lancet_launcher')])
    pp={g:v.copy()for g,v in piv.items()if g in keep};pa={g:parent[g]for g in pp}
    tracks=[(n,dur,[tr for tr in trks if tr[0]in keep])for n,dur,trks in clips]
    tracks=[c for c in tracks if c[2] and (name=='lancet_set' or c[0]=='propeller_idle')]
    reports[name]=export(ROOT/'models',name,geometry,pp,pa,tracks,im)
    out=ROOT/'models'/name
    b=json.loads((out/'model.bbmodel').read_text());b['name']=name+' - original pixel game art'
    for a in b['animations']:
        if a['name']=='propeller_idle':a['loop']='loop'
    (out/'model.bbmodel').write_text(json.dumps(b,separators=(',',':')),encoding='utf8')
    (out/'animation_markers.json').write_text(json.dumps({'scope':'presentation only','launch':{'start_slide':.75,'release':1.30,'end':4.0},'forward':'-Z','units':'game-art units, not construction dimensions'},indent=2))
(ROOT/'manifest.json').write_text(json.dumps(reports,indent=2));print(json.dumps(reports))
