"""Original wreck variants of this project's three original vehicle models."""
from pathlib import Path
import importlib.util, copy, json, math, hashlib, shutil
import numpy as np
from PIL import Image, ImageDraw
from exporter import export

ROOT=Path(__file__).resolve().parent
ART=ROOT.parent
OUT=ROOT/'models'
OUT.mkdir(exist_ok=True)

def load(name,file):
    spec=importlib.util.spec_from_file_location(name,file)
    m=importlib.util.module_from_spec(spec);spec.loader.exec_module(m);return m

def matrix(e):
    x,y,z=e;cx,cy,cz=np.cos(e);sx,sy,sz=np.sin(e)
    return np.array([[1,0,0],[0,cx,-sx],[0,sx,cx]])@np.array([[cy,0,sy],[0,1,0],[-sy,0,cy]])@np.array([[cz,-sz,0],[sz,cz,0],[0,0,1]])

def move(item,pivot,e,offset=(0,0,0)):
    item['vertices']=(item['vertices']-pivot)@matrix(e).T+pivot+np.array(offset)

def add(parts,group,tile,v,f):
    parts.append(dict(group=group,tile=tile,vertices=np.array(v,float),faces=np.array(f,int),original=0))

def box(parts,group,tile,c,size,e=(0,0,0)):
    v=np.array([[-1,-1,-1],[1,-1,-1],[1,1,-1],[-1,1,-1],[-1,-1,1],[1,-1,1],[1,1,1],[-1,1,1]])*np.array(size)/2
    f=[[0,2,1],[0,3,2],[4,5,6],[4,6,7],[0,1,5],[0,5,4],[3,7,6],[3,6,2],[0,4,7],[0,7,3],[1,2,6],[1,6,5]]
    add(parts,group,tile,v@matrix(e).T+np.array(c),f)

def ring(parts,group,c,inner,outer,y0,y1,n=24):
    """Broken metal lip with a real open center and a deep charred inner wall."""
    vertices=[]
    for r,y in ((outer,y0),(inner,y0),(inner,y1)):
        for i in range(n):
            a=i*math.tau/n;rr=r*(1+.025*math.sin(i*2.1))
            vertices.append([c[0]+rr*math.cos(a),y+(.035*math.sin(i*3.1) if y==y0 else 0),c[1]+rr*math.sin(a)])
    faces=[]
    for j in range(2):
        for i in range(n):
            a=j*n+i;b=j*n+(i+1)%n;faces.extend([[a,b,b+n],[a,b+n,a+n]])
    add(parts,group,5,vertices,faces)

def debris(parts,seed,count=8):
    rng=np.random.default_rng(seed)
    for i in range(count):
        a=i*2.39;x=math.cos(a)*(2.1+rng.random());z=math.sin(a)*(3+rng.random())
        box(parts,'chassis',5 if i%3 else 7,[x,.07,z],[.18+rng.random()*.4,.06,.20+rng.random()*.45],(0,a,0))

def palette():
    colors=['#303329','#20211f','#161918','#53564f','#61665f','#333835','#494231','#40342b',
            '#202420','#484c3d','#151c1d','#50554c','#343b30','#30362d','#b65a25','#4b4136']
    im=Image.new('RGBA',(256,256));d=ImageDraw.Draw(im);rng=np.random.default_rng(72)
    for i,col in enumerate(colors):
        x=i%4*64;y=i//4*64;d.rectangle((x,y,x+63,y+63),fill=col)
        rgb=np.array([int(col[j:j+2],16) for j in (1,3,5)])
        for k in range(24):
            xx=x+int(rng.integers(2,55));yy=y+int(rng.integers(2,55))
            color=tuple(np.clip(rgb+int(rng.choice([-18,-10,6,12])),0,255))
            d.rectangle((xx,yy,xx+int(rng.integers(2,9)),yy+int(rng.integers(2,8))),fill=color)
    return im

def original(vehicle):
    if vehicle=='tor':
        piv={'chassis':np.zeros(3),'combat_module':np.array([0,2.,-.25]),'search_radar':np.array([0,3.46,-1.80]),
             'tracking_radar':np.array([0,2.89,1.63]),'rear_cover':np.array([0,3.33,-.62]),'front_cover':np.array([0,3.33,.48])}
        parts=load('tor_wreck_source',ART/'tor/original_geometry.py').make_vehicle(piv)
        parents={g:None if g=='chassis' else 'chassis' for g in piv}
    else:
        parts,piv,parents=load(vehicle+'_wreck_source',ART/vehicle/'geometry.py').make_vehicle()
    floor=min(p['vertices'][:,1].min() for p in parts if p['group']=='chassis')
    for p in parts:p['vertices'][:,1]-=floor
    for p in piv.values():p[1]-=floor
    return parts,piv,parents,floor

def burn(parts,seed):
    rng=np.random.default_rng(seed)
    for p in parts:
        v=p['vertices'];c=v.mean(axis=0)
        hot=c[1]>1.5 and abs(c[2])<1.6
        if p['tile'] in (0,1,3,9,13) and rng.random()<(.65 if hot else .28):p['tile']=1
        if p['tile']==10:p['tile']=2
        # Buckled back-left panels, not random noise over the entire vehicle.
        if p['group']=='chassis' and c[0]<-1 and c[2]<-.7 and c[1]>.9:
            move(p,c,(.11,0,-.13),(-.06,-.09,0))

def tor():
    parts,piv,_,floor=original('tor');burn(parts,9)
    for p in parts:
        g=p['group']
        if g=='search_radar':move(p,piv[g],(1.20,.15,-.23),(0,-.14,.12))
        elif g=='tracking_radar':move(p,piv[g],(.16,.10,-.16),(.10,-.12,0))
        elif g=='front_cover':move(p,piv[g],(-1.12,.12,.14))
        elif g=='rear_cover':move(p,piv[g],(1.32,-.12,-.20))
        if g=='combat_module':
            v=p['vertices'];c=v.mean(axis=0)
            if c[0]>.65 and c[1]>2.0:
                v[:,0]+=.18*np.clip((v[:,1]-2)/1.2,0,1)
                v[:,1]-=.10*np.clip((v[:,0]-.65),0,1)
        p['group']='chassis'
    # Exposed burned bay: protruding peeled strips, empty cassette cells remain.
    for i in range(6):
        box(parts,'chassis',5,[(-1)**i*.55,3.25-floor,-.48+i*.17],[.09,.32,.06],(.3*(-1)**i,0,.45*(-1)**i))
    debris(parts,9)
    return parts

def gepard():
    parts,piv,_,floor=original('gepard');burn(parts,35);out=[]
    for p in parts:
        g=p['group']
        if g.startswith(('case_','flash_')):continue
        if g in ('search_radar','search_arm'):move(p,piv['search_arm'],(1.10,.15,.25),(0,-.12,0))
        if g in ('tracking_radar','track_yaw'):move(p,piv['track_yaw'],(.22,0,.30),(0,-.10,0))
        if g in ('gun_right','barrel_right'):
            move(p,piv['gun_right'],(.19,.08,-.15))
        if g=='barrel_left':
            # A single continuous kink at the damaged sleeve, with distal tip gone.
            v=p['vertices'];mask=v[:,2]>1.4
            hinge=np.array([-1.36,2.74-floor,1.4])
            v[mask]=(v[mask]-hinge)@matrix((.20,.16,0)).T+hinge
            if v[:,2].min()>3.7:continue
        if g!='chassis':move(p,piv['turret'],(.035,.14,.065))
        p['group']='chassis';out.append(p)
    # Separated barrel segment and exposed torn mounting plate beside the hull.
    box(out,'chassis',5,[2.6,.15,1.65],[.10,.10,1.3],(0,.55,.10))
    box(out,'chassis',7,[-1.68,1.54,-.8],[.08,.42,.65],(.13,0,-.45))
    debris(out,35,10)
    return out

def t72():
    parts,piv,_,floor=original('t72');burn(parts,72)
    out=[];roof=1.53-floor
    for index,p in enumerate(parts):
        v=p['vertices'];c=v.mean(axis=0)
        if p['group']=='chassis':
            if index==0:
                p['faces']=np.array([f for f in p['faces'] if not np.all(v[f,1]>roof-.001)])
            # Remove the intact fixed collar before cutting the open seat.
            if abs(c[0])<.05 and abs(c[2]-.106)<.08 and v[:,1].min()>1.49-floor and v[:,1].max()<1.60-floor and np.ptp(v[:,0])>2:
                continue
            p['group']='chassis'
        else:
            # Break the slender aerial rather than leaving it intact on the wreck.
            if v[:,1].min()>2.75 and np.ptp(v[:,0])<.06 and np.ptp(v[:,2])<.12:continue
            p['group']='turret'
        out.append(p)
    n=32;vv=[]
    for inner in (False,True):
        for i in range(n):
            a=i*math.tau/n;dx,dz=math.cos(a),math.sin(a)
            if inner:r=1.035*(1+.035*math.sin(i*2.3))
            else:r=min(1.2/max(abs(dx),1e-9),(1.75 if dz>0 else 3.05)/max(abs(dz),1e-9))
            vv.append([dx*r,roof,.10+dz*r])
    ff=[]
    for i in range(n):
        j=(i+1)%n;ff.extend([[i,j,n+j],[i,n+j,n+i]])
    add(out,'chassis',1,vv,ff)
    ring(out,'chassis',(0,.10),.99,1.13,roof+.045,roof-.60)
    box(out,'chassis',2,[0,roof-.62,.1],[1.8,.05,1.8])
    for x in (-.65,0,.65):
        box(out,'chassis',5,[x,roof-.46,.08],[.07,.26,1.55],(0,.08*x,0))
        for z in (-.40,.35):box(out,'chassis',7,[x,roof-.33,z],[.34,.16,.28],(.1,0,.12))
    for i in range(9):
        a=i*math.tau/9
        box(out,'chassis',5,[math.cos(a)*1.06,roof+.06,.1+math.sin(a)*1.06],[.10,.16,.05],(.25*math.sin(a),a,.35*math.cos(a)))
    debris(out,72,9)
    # Torn basket remnants travel with the turret, not with the hull.
    root=piv['turret']
    for x in (-.55,.55):box(out,'turret',5,root+[x,-.21,0],[.07,.42,.65],(0,.2*x,.12))
    box(out,'turret',2,root+[0,-.04,0],[1.55,.08,1.35])
    return out,root

def cookoff_tracks(parts,root):
    points=np.concatenate([p['vertices'] for p in parts if p['group']=='turret'])-root
    times=np.linspace(0,8,481);translations=[];rotations=[];bottoms=[]
    for t in times:
        if t<.8:
            pos=np.zeros(3);e=np.zeros(3)
        else:
            u=min(1,(t-.8)/2.8)
            e=np.array([0,-.48*u,(math.tau+1.13)*u])
            rotated=points@matrix(e).T
            land_y=-rotated[:,1].min()+.025
            y=root[1]*(1-u)+land_y*u+6.8*4*u*(1-u)
            pos=np.array([5.1*u,y-root[1],-1.5*u])
            if t>3.6:
                age=t-3.6
                bounce=.42*max(0,1-age/.75)*abs(math.sin(math.pi*age/.75)) if age<.75 else 0
                settle=.10*math.exp(-3*age)*math.sin(11*age) if age<1.7 else 0
                e[2]+=settle
                rotated=points@matrix(e).T
                pos[1]=-rotated[:,1].min()+.025-root[1]+bounce
            # Collision floor applies to the entire spinning turret and barrel.
            pos[1]=max(pos[1],-rotated[:,1].min()+.015-root[1])
        bottoms.append(float((points@matrix(e).T+root+pos)[:,1].min()))
        translations.append(pos);rotations.append(e)
    report={'apex':max(root[1]+p[1] for p in translations),'min_ground_clearance_after_lift':min(bottoms[49:]),
            'land_time':3.6,'settled_time':5.3,'final_translation':translations[-1].tolist(),'final_euler':rotations[-1].tolist()}
    return [('cookoff',8,[('turret','translation',times,translations),('turret','rotation',times,rotations)])],report

atlas=palette();reports=[]
for name,make in [('tor_wreck',tor),('gepard_wreck',gepard)]:
    reports.append(export(OUT,name,make(),{'chassis':np.zeros(3)},{'chassis':None},[],atlas))
parts,root=t72()
clips,flight=cookoff_tracks(parts,root)
reports.append(export(OUT,'t72_cookoff',copy.deepcopy(parts),{'chassis':np.zeros(3),'turret':root.copy()},{'chassis':None,'turret':'chassis'},clips,atlas))
for p in parts:
    if p['group']=='turret':move(p,root,flight['final_euler'],flight['final_translation'])
    p['group']='chassis'
reports.append(export(OUT,'t72_wreck',parts,{'chassis':np.zeros(3)},{'chassis':None},[],atlas))
(ROOT/'flight-check.json').write_text(json.dumps(flight,indent=2),encoding='utf-8')
(ROOT/'manifest.json').write_text(json.dumps(reports,indent=2),encoding='utf-8')
print(json.dumps({'models':reports,'flight':flight},indent=2))
