"""75 mm aircraft cannon. Lengths in sixteenths. Local forward is -Z."""
from math import cos,sin,pi
if __package__:
    from .aircraft_cannon_feed import install_large
    from .aircraft_cannon import Mesh, ring, shoulder
else:
    from aircraft_cannon_feed import install_large
    from aircraft_cannon import Mesh, ring, shoulder

def dot(a,b): return sum(x*y for x,y in zip(a,b))
def vec(p,q): return [b-a for a,b in zip(p,q)]
def cross(a,b): return [a[1]*b[2]-a[2]*b[1], a[2]*b[0]-a[0]*b[2], a[0]*b[1]-a[1]*b[0]]
def face(m,p,mat,direction):
    n=cross(vec(p[0],p[1]),vec(p[0],p[2]))
    if dot(n,direction)<0: p=p[::-1]
    if len(p)==4 and abs(dot(n,vec(p[0],p[3])))>1e-7:
        m.face(p[:3],mat);m.face([p[0],p[2],p[3]],mat)
    else: m.face(p,mat)

def octagon(z,w,h,c,y=8,x=8):
    return [(a+x-8,b+y-8,z) for a,b,_ in shoulder(w,h,c,z)]
def hull(m,profile,front=2,back=2,x=8):
    # Closed, faceted steel skins. Profile rows give z, half-width, half-height, bevel, centreline and material.
    old=None
    for z,w,h,c,y,mat in profile:
        pts=octagon(z,w,h,c,y,x)
        if old is None: m.disc(pts,front,False)
        else: m.span(old,pts,mat)
        old=pts
    m.disc(old,back,True)
def band(m,z,w,h,c,y,t):
    hull(m,[(z,w-.12,h-.12,c,y,0),(z+.13,w,h,c,y,3),(z+t-.1,w,h,c,y,2),
            (z+t,w-.11,h-.11,c,y,3)],1,1)
def bolt(m,x,y,z,r=.21,sign=1):
    a=ring(z,r,6,x,y);b=ring(z+sign*.092,r*.84,6,x,y)
    m.span(a,b,1) if sign>0 else m.span(b,a,1)
    m.disc(b,3,sign>0)
def transverse(m,sg,y,z,profile,n=12,close=2):
    # Lathed transverse bosses. Local spin axis points out of the receiver.
    old=None
    for h,r,k in profile:
        loop=[(8+sg*h,y+r*cos(sg*2*pi*i/n),z+r*sin(sg*2*pi*i/n)) for i in range(n)]
        if old is not None:m.span(old,loop,k)
        old=loop
    if close is not None:m.disc(old,close,True)
def pin(m,sg,h,y,z,r=.15):
    transverse(m,sg,y,z,[(h-.04,r,0),(h+.04,r,1),(h+.07,r*.78,4)],6,2)

def muzzle(m):
    m.turn([(0,1.045,0),(0,1.51,3),(.14,1.7,4),(.68,1.7,2),(.74,1.64,3),
            (.81,1.50,1),(1.08,1.50,1),(1.12,1.59,3),(3.56,1.59,2),
            (3.78,1.7,3),(4.46,1.7,2),(4.56,1.69,4),(5,1.475,3)],n=16)
    m.span(ring(3.45,.91,16),ring(.17,.91,16),0)
    m.span(ring(.17,.91,16),ring(0,1.045,16),1)
    m.disc(ring(3.45,.91,16),0,False)
    # A short angled reference tab with a recessed dark face.
    hull(m,[(1.1,.42,.225,.1,9.56,3),(1.35,.48,.4,.105,9.71,3),
            (2.85,.48,.4,.105,9.71,2),(3.56,.36,.15,.08,9.58,3)])
    m.box((7.77,9.60,1.08),(8.23,9.74,1.115),0)

def barrel(m):
    m.turn([(5,1.475,None),(5.48,1.48,1),(5.59,1.498,3),(22,1.674,"tube"),
            (34,1.804,"tube"),(34.1,1.92,3),(34.54,1.92,3),(34.62,1.83,1),
            (40.9,1.934,"tube"),(41,2.08,3),(41.39,2.08,1),(41.5,2.17,3),
            (42.36,2.17,3),(42.45,2.24,4),(42.92,2.24,2),(43,1.95,1),
            (74.4,1.95,0)],n=16,cap=0)

def width(z):return 2.52+.049*(z-43)
def height(z):return 2.45+.044*(z-43)
def bevel(z):return .49+.014*(z-43)
def wall(z):return octagon(z,width(z),height(z),bevel(z))

def port(m,a,b,r,sg):
    # Each vent is an actual tapered opening, with a small chamfer and a dark return wall.
    top=sg==0
    def pt(z,t,d):
        if top:return (8+t,8+height(z)-d,z)
        return (8+sg*(width(z)-d),8+t,z)
    def edge(z):return (width(z) if top else height(z))-bevel(z)
    z=(a+b)*.5
    normal=(0,1,-.044) if top else (sg,0,-.049)
    n=16
    rim=[]; bevelled=[]; outer=[]; inner=[]
    for i in range(n):
        angle=2*pi*i/n
        u,v=cos(angle),sin(angle)
        t=max(abs(u),abs(v))
        q=z+.5*(b-a)*(u/t)
        outer.append(pt(q,v/t*edge(q),0))
        rim.append(pt(z+u*(r+.117),v*(r+.117),0))
        bevelled.append(pt(z+u*r,v*r,.105))
        inner.append(pt(z+u*(r-.045),v*(r-.045),.59))
    for i in range(n):
        j=(i+1)%n
        face(m,[outer[i],outer[j],rim[j],rim[i]],2,normal)
        face(m,[rim[i],rim[j],bevelled[j],bevelled[i]],4 if i in (11,12,13) else 3,normal)
        inward=vec(rim[i],pt(z,0,0))
        face(m,[bevelled[i],bevelled[j],inner[j],inner[i]],0 if i<8 else 1,inward)
        face(m,[inner[i],inner[j],pt(z,0,.70)],0,normal)

def heatshield(m):
    # Tapering octagonal sleeve, formed upper edges and multiple graduated perforations.
    a,b=44.15,73.94
    facecols=[2,3,2,3,2,2,1,2]
    m.span(wall(a),wall(b),facecols,skip=(0,2,4))
    stations=[a,46.38,48.67,51.02,53.55,56.24,59.16,62.36,65.82,69.63,b]
    for sg in (1,-1):
        for i,(s,t) in enumerate(zip(stations,stations[1:])):
            port(m,s,t,.61+.106*i,sg)
    for i in range(5):
        port(m,a+i*2.49,a+(i+1)*2.49,.57+.061*i,0)
    m.span(wall(a+5*2.49),wall(b),2,skip=(0,1,3,4,5,6,7))
    m.span(wall(43),wall(a),facecols)
    m.span(wall(b),wall(75),facecols)
    # Bevelled forward lip with a circular socket.
    outer=wall(43)
    for i,p in enumerate(outer):
        q=outer[(i+1)%8]
        ang=[-.20*pi,.20*pi,.30*pi,.70*pi,.80*pi,1.20*pi,1.30*pi,1.70*pi,1.80*pi]
        lo,hi=ang[i:i+2];mid=(lo+hi)/2
        def arc(angle):return (8+2.18*cos(angle),8+2.18*sin(angle),43)
        face(m,[p,q,arc(mid)],2,(0,0,-1))
        face(m,[p,arc(mid),arc(lo)],3,(0,0,-1))
        face(m,[q,arc(hi),arc(mid)],3,(0,0,-1))
    m.turn([(42.69,2.18,None),(42.69,2.29,3),(42.88,2.4,4),(43.21,2.4,2)],n=16)
    for i in [43.28,74.03]:
        band(m,i,width(i)+.15,height(i)+.15,bevel(i)+.03,8,.75)
    # Captured lower seam, a thin dark strip under the row of holes.
    for sg in (1,-1):
        def lip(z):
            x=8+sg*width(z);y=8-height(z)+bevel(z)+.28
            return [(x-sg*.07,y-.23,z),(x+sg*.13,y-.23,z),(x+sg*.13,y+.015,z),(x-sg*.07,y+.015,z)][::sg]
        u,v=lip(a),lip(b)
        m.span(u,v,[1,2,3,1]);m.disc(u,1,False);m.disc(v,1,True)
    # Double inset rib on the broad flat part of the top cover.
    for sign in (-1,1):
        def rib(z):
            y=8+height(z)
            x=8+sign*(width(z)-bevel(z)-.64)
            return [(x-.18,y-.06,z),(x+.18,y-.06,z),(x+.18,y+.13,z),(x-.18,y+.13,z)]
        a,b=rib(58.0),rib(73.65)
        m.span(a,b,[1,1,3,1]);m.disc(a,2,False);m.disc(b,2,True)

def receiver(m):
    # Shoulder saddle and the low, one-piece receiver. The starboard side steps
    # inward under the breech cover, leaving an actual recess for the feed.
    sides=[2,3,2,3,2,1,1,2]
    hull(m,[(75,width(75),height(75),bevel(75),8,0),
            (75.34,4.25,4.25,1.08,8,3),
            (76.18,4.25,4.25,1.08,8,sides),
            (76.26,4.12,4.12,1.05,8,1),
            (76.42,4.12,4.12,1.05,8,0),
            (76.55,4.25,4.25,1.08,8,3),
            (83.7,4.25,4.25,1.08,8,sides)],1,1)
    hull(m,[(83.66,3.275,4.25,1.08,8,0),
            (95.64,3.275,4.25,1.08,8,[1,3,2,3,2,1,1,2])],1,1,x=7.025)
    # Shallow inset cover and two captive rails, no overhanging handles.
    hull(m,[(82.93,2.06,.13,.07,12.27,1),(83.38,2.40,.36,.18,12.37,3),
            (94.38,2.40,.36,.18,12.37,[2,3,"lid",3,2,1,1,1]),
            (95.21,2.14,.16,.1,12.25,3)],1,1,x=7.39)
    for x in (5.04,9.76):
        hull(m,[(83.55,.22,.19,.1,12.33,0),(84.08,.22,.31,.1,12.45,3),
                (93.54,.22,.31,.1,12.45,[2,3,4,3,2,1,1,1]),
                (94.21,.22,.17,.1,12.29,3)],1,1,x=x)
    # Flush inspection panel on the opposite cheek; folded lips and fasteners.
    m.box((3.61,5.04,84.02),(3.82,10.86,95.27),1,west=0)
    m.box((3.51,5.28,84.25),(3.65,10.62,95.06),2,west="slot")
    for y in (5.48,10.43):
        m.box((3.41,y-.09,84.34),(3.57,y+.09,94.97),2,up=4,west=3)
        for z in (84.64,94.67):
            pin(m,-1,4.58,y,z,.19)
    for z in (86.12,86.77,87.42,88.07):
        m.box((3.39,6.33,z),(3.55,7.8,z+.25),1,west=3,up=4)
    # Counterweight, nested seals and a machined blind rear socket.
    hull(m,[(95.57,4.25,4.25,1.08,8,0),
            (97.15,4.25,4.25,1.08,8,sides),
            (97.33,4.02,4.02,1.04,8,3),
            (97.53,4.02,4.02,1.04,8,0),
            (97.7,4.21,4.21,1.06,8,3),
            (98.62,4.21,4.21,1.06,8,sides),
            (99.03,3.8,3.8,.99,8,3),
            (99.28,3.8,3.8,.99,8,1),
            (99.48,3.62,3.62,.86,8,3),
            (100.12,3.62,3.62,.86,8,2),
            (100.38,3.33,3.33,.82,8,3)],1,2)
    m.turn([(100.35,2.55,None),(100.63,2.55,1),(100.71,2.44,3),
            (100.71,2.21,3),(100.57,2.08,1),(100.57,1.73,0),
            (100.8,1.73,2),(100.95,1.88,3),(101.57,1.88,2),
            (101.75,1.69,3),(101.75,1.35,2),(101.96,1.18,3),
            (102,.98,4),(102,.73,2),(101.9,.63,0)],n=12,cap=1)
    for x in (5.64,10.36):
        for y in (5.64,10.36): bolt(m,x,y,100.37,.3)
    for sg in (-1,1):
        for y in (5.53,10.47):
            pin(m,sg,4.23,y,96.61,.29)
            pin(m,sg,4.2,y,98.1,.205)

def chamber(m):
    # A pivot boss on each cheek, with a concentric dark bearing race.
    for sg in (-1,1):
        transverse(m,sg,8,80.13,[(4.17,3.04,0),(4.34,3.04,2),
            (4.46,2.89,3),(4.46,2.48,2),(4.36,2.36,1),
            (4.36,2.09,0),(4.55,2.09,3),(4.73,1.94,2),
            (4.73,1.28,2),(4.61,1.18,1),(4.61,.92,0),
            (4.82,.92,3),(4.92,.79,4)],16,2)
        for i in range(6):
            a=(i+.5)*pi/3
            pin(m,sg,4.46,8+2.69*cos(a),80.13+2.69*sin(a),.155)
        transverse(m,sg,8,80.13,[(4.9,.49,0),(4.98,.49,1)],6,0)
    # Top hatch: stamped reinforcement and countersunk spindle cover.
    hull(m,[(77.01,1.91,.08,.04,12.24,0),(77.57,2.28,.34,.21,12.43,3),
            (82.61,2.28,.34,.21,12.43,2),(83.07,1.95,.12,.07,12.27,3)],1,1)
    old=None
    for y,r,k in [(12.74,1.87,0),(12.9,1.87,1),(13.08,1.71,3),(13.08,1.38,2),
                  (12.99,1.26,0),(12.99,1.03,1),(13.18,1.03,3),(13.25,.88,4)]:
        loop=[(8+r*cos(i*pi/6),y,80.13-r*sin(i*pi/6)) for i in range(12)]
        if old is not None: m.span(old,loop,k)
        old=loop
    m.disc(old,2,True)
    m.box((7.4,13.24,80.02),(8.6,13.28,80.24),1,up=0)

def magazine(m):
    # Chamfers taper into the belly both fore and aft. Three short raised
    # ribs follow the casting around the underside rather than floating off it.
    hull(m,[(79.78,2.12,.42,.25,3.62,0),(81.37,3.47,1.45,.81,3.0,3),
            (82.59,4.22,1.91,1.09,2.65,2),
            (95.82,4.22,1.91,1.09,2.65,[2,2,1,2,2,1,1,2]),
            (97.72,3.75,1.37,.85,3.11,3),(99.18,2.25,.5,.35,3.87,2)],1,1)
    for z in (82.69,88.94,95.05):
        band(m,z,4.37,2.04,1.16,2.65,.64)
    for a,b in ((83.54,88.76),(89.77,94.9)):
        m.box((3.67,1.98,a),(3.84,3.31,b),2,west="end",up=3)
        m.box((5.75,.62,a),(10.25,.79,b),1,down="end")
    for x in (5.24,10.76):
        m.box((x-.14,.49,83.04),(x+.14,.85,95.33),2,down=3)

def build() -> dict[str, Mesh]:
    parts={}
    for key,fn in (("muzzle_tip",muzzle),("barrel_exposed",barrel),
                   ("vented_shroud",heatshield),("receiver_housing",receiver),
                   ("rotating_chamber",chamber),("ammo_bay_box",magazine)):
        m=parts[key]=Mesh()
        fn(m)
    install_large(parts,75)
    return parts
