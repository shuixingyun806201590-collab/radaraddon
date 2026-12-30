"""Articulated cannon feeds. External magazines have recessed mouths, compact feeds return to the receiver."""
from math import cos, sin, pi, hypot
import numpy as np

if __package__:
    from .aircraft_cannon import Mesh, ring, texcoords, atlas, heavy_atlas, cannon_pixels
else:
    from aircraft_cannon import Mesh, ring, texcoords, atlas, heavy_atlas, cannon_pixels


# L is the full case + projectile visible in the preceding build.
# The curve is traced in the hull's transverse plane, with an axial offset into each socket.
# The incoming belt rises from a recessed seat in the drum, turns through a right angle
# beneath a set of rolled shields, then continues onto the exposed articulated run.
# X, Z, roof ordinate, compression rim, bend tangent, bend radius, hidden tongue length.
SEATS={
    127:(7.88,30.24,11.28,11.71,11.91,.82,.98),
    20:(7.54,39.97,10.925,11.64,11.87,1.02,1.24),
    30:(5.63,63.25,15.20,16.66,17.08,1.87,2.10),
    40:(9.49,50.40,15.70,16.53,16.87,1.40,1.53),
    # The two larger guns are modelled in muzzle-local coordinates. The magazine
    # under the 75 mm receiver uses a reflected roof at y = 16 - 0.74.
    57:(9.27,90.38,15.19,16.14,16.51,1.83,1.50),
    75:(8.00,89.24,15.26,16.36,16.81,2.18,1.73)}
SPEC={
 127:(3.54,11,8,[
    (8.70,12.73,30.24),(9.52,12.57,29.81),(10.24,12.04,28.97),(10.64,11.18,27.92),
    (10.69,10.21,26.86),(10.47,9.15,25.93),(10.21,8.13,25.31),(9.86,7.58,25.07),(9.39,7.32,24.99)]),
 20:(6.20,14,9,[
    (8.56,12.89,39.97),(10.03,12.68,38.73),(11.56,11.81,36.55),(12.38,10.45,34.58),
    (12.49,8.87,32.70),(12.00,7.46,31.12),(11.45,6.17,30.45),(10.34,5.38,30.04)]),
 30:(11.95,16,10,[
    (7.50,18.95,63.25),(10.34,18.68,61.10),(13.33,17.65,57.19),(15.67,15.48,53.63),
    (16.59,12.54,49.87),(15.88,9.48,46.89),(14.85,6.84,44.52),(13.71,4.41,43.58),(11.92,3.02,42.96)]),
 40:(9.40,13,8,[
    (10.89,18.27,50.40),(12.36,17.98,49.10),(13.87,16.70,46.74),(14.53,14.81,44.32),
    (14.47,12.73,42.39),(13.86,10.66,40.89),(13.12,8.61,39.97),(12.70,6.73,39.41),(11.81,4.57,39.23)]),
 57:(12.15,10,7,[
    (11.10,18.34,90.38),(12.85,17.94,90.27),(14.22,16.60,89.85),(14.87,14.46,89.10),
    (14.91,12.23,88.38),(14.54,10.14,87.86),(13.88,8.14,87.44),(12.88,6.69,87.24),(11.66,6.0,87.19)]),
 75:(9.01,9,6,[
    (10.18,18.99,89.24),(12.13,18.57,89.54),(13.64,17.22,89.94),(14.42,15.11,90.40),
    (14.46,12.62,90.58),(14.05,10.18,90.15),(13.47,7.84,89.59),(12.48,6.12,89.16),(11.03,5.38,89.02)]),
 # The short side windows meet the receiver at both ends. Keep their old
 # cartridge lengths, the twin's rear bridge and the underside ejection ports.
 'belly':(4.60,11,9,[
    (11.04,12.43,8.20),(12.34,12.09,8.18),(13.47,11.20,8.15),(14.02,9.95,8.11),
    (14.14,8.48,8.11),(13.93,7.28,8.16),(13.38,6.32,8.20),(12.44,5.55,8.20),(11.12,5.20,8.20)]),
 's20':(4.94,9,7,[
    (10.22,9.46,32.87),(11.28,9.58,32.64),(12.14,9.31,32.26),(12.67,8.60,31.83),
    (12.71,7.80,31.39),(12.25,7.10,30.99),(11.32,6.74,30.72),(10.23,6.78,30.64)]),
 's30':(9.81,9,7,[
    (11.90,10.70,36.78),(13.43,10.89,36.62),(14.84,10.54,36.29),(15.66,9.42,35.90),
    (15.79,8.25,35.48),(15.15,7.03,35.13),(13.77,6.48,34.95),(11.90,6.52,34.89)]),
 't30':(7.05,10,8,[
    (11.10,9.38,38.78),(12.50,9.56,38.43),(13.53,9.28,37.97),(14.11,8.61,37.51),
    (14.15,7.72,37.09),(13.56,6.94,36.76),(12.43,6.57,36.56),(11.10,6.60,36.48)])}


def spans(m,a,b,mat):
    # Twisted lofts are split, planar quads are retained.
    for i,(v,w) in enumerate(zip(a,b)):
        j=(i+1)%len(a)
        n=mat[i] if isinstance(mat,list) else mat
        u,t=a[j],b[j]
        x,y,z=(u[i]-v[i] for i in range(3));d,e,f=(t[i]-v[i] for i in range(3));g,h,l=(w[i]-v[i] for i in range(3))
        if abs((y*f-z*e)*g+(z*d-x*f)*h+(x*e-y*d)*l)<1e-10:
            m.face([v,u,t,w],n)
        else:
            m.face([v,u,t],n);m.face([t,w,v],n)

class Route:
    def __init__(self,k):
        self.k=k
        self.L,self.count,self.open,knots=SPEC[k]
        q=np.asarray(knots)
        before=q[0]*2-q[1]
        before[1:]=q[1][1:]
        q=np.vstack((before,q,q[-1]*2-q[-2]))
        dense=[]
        for i in range(len(q)-3):
            p,a,b,c=q[i:i+4];t=np.linspace(0,1,161)[:-1,None]
            dense.append(.5*((2*a)+(-p+b)*t+(2*p-5*a+4*b-c)*t*t+(-p+3*a-3*b+c)*t*t*t))
        dense.append(q[-2][None])
        self.pts=np.vstack(dense)
        dist=np.r_[0,np.cumsum(np.linalg.norm(np.diff(self.pts[:,:2],axis=0),axis=1))]
        self.pitch=dist[-1]/self.count
        self.r=.458*self.pitch
        self.t=dist/self.pitch
        self.half=self.L*.5
        self.b=self.half+.13*self.pitch
        self.grid={}
    def eval(self,s):
        s=max(0,min(s,self.count))
        return np.array([np.interp(s,self.t,c) for c in self.pts.T])
    def base(self,s):
        if s not in self.grid:
            x,y,z=self.eval(s)
            dx,dy,_=self.eval(s+.058)-self.eval(s-.058)
            inv=1./hypot(dx,dy)
            self.grid[s]=tuple(float(a) for a in (x,y,z,-dy*inv,dx*inv))
        return self.grid[s]
    def point(self,s,d,z):
        x,y,a,nx,ny=self.base(s)
        return x+nx*d,y+ny*d,a+z
    def strip(self,m,a,b,lo,hi,start,end,mat,cap=1,bevel=0,steps=1):
        assert hi>lo and b>a and end>start
        c=min(bevel,(hi-lo)*.42,(end-start)*.42)
        if c:
            prof=[(lo,start),(hi-c,start),(hi,start+c),(hi,end-c),(hi-c,end),(lo,end)]
        else:prof=[(lo,start),(hi,start),(hi,end),(lo,end)]
        for i in range(steps+1):
            t=a+(b-a)*i/steps
            loop=[self.point(t,d,z) for d,z in prof]
            if i:
                spans(m,old,loop,mat)
            else:m.disc(loop,cap,False)
            old=loop
        m.disc(old,cap,True)
    def pin(self,m,s,d,z,r):
        x,y,a,nx,ny=self.base(s)
        def circle(q,rad):
            # (Ytangent, axial) around +normal
            return [(x+nx*q-ny*rad*cos(i*pi/3),y+ny*q+nx*rad*cos(i*pi/3),a+z+rad*sin(i*pi/3)) for i in range(6)]
        p=circle(d-.16*r,r);u=circle(d+.23*r,r);v=circle(d+.46*r,.77*r)
        m.span(p,u,0);m.span(u,v,4);m.disc(v,2,True)
    def shell(self,m,i):
        # Circumferential direction changes from link to link. Their axes never rotate out of Z.
        x,y,z,_,_=self.base(i+.5);r=self.r;a=z-self.half
        # A short retaining band leaves a continuous strip of brass visible at either side.
        band=8 if i%3!=1 else 7
        prof=[(0,.055,None),(.066,.51,3),(.158,.708,4),(.177 if self.k in (20,30,40) else .194,.71,band),
              (.246,.755,3),(.262,.777,6),(.30,.789,7),(.347,.966,6),
              (.878,1,7),(.898,.90,6),(.934,.90,6),(.945,1,7),(1,1,6)]
        m.turn([(a+f*self.L,r*g,c) for f,g,c in prof],x=x,y=y,n=8,cap=6)
        m.disc(ring(a,.055*r,8,x,y),3,False)
    def catches(self,m,i):
        # Folded steel closures on the two original retaining rails.
        p=self.pitch
        for frac in (.437,.785):
            z=(frac-.5)*self.L
            self.strip(m,i+.28,i+.72,.472*p,.604*p,z-.176*p,z+.176*p,
                       [1,3,2,3,1,0],1,.044*p)
            self.strip(m,i+.405,i+.595,.575*p,.65*p,z-.102*p,z+.102*p,3,2,.024*p)
    def rib(self,m,t,thick=.226,h=.808):
        p=self.pitch;b=self.b
        # Rolled blade with two edge bevels and a dark reveal.
        def cross(t,ht):
            return [self.point(t,d*p,z) for d,z in [(.165,-b-.19*p),(ht,-b-.19*p),(ht,b+.19*p),(.165,b+.19*p)]]
        prev=None
        for a,y,c in [(-.5,h-.061,0),(-.24,h,4),(.28,h,2),(.5,h-.062,3)]:
            pts=cross(t+a*thick,y)
            if prev is None:self.mdisc(m,pts,1,False)
            else:spans(m,prev,pts,[2,c,2,1])
            prev=pts
        self.mdisc(m,prev,1,True)
    def mdisc(self,m,pts,c,back):
        m.face(pts if back else pts[::-1],c)
    def pivot(self,m,sign,i):
        # Flush hinge knuckles follow the taper of the track rather than forming a single long border.
        p=self.pitch
        def outline(a,c,h):
            w=.424-a;y=.67-a;z=-.47+a
            points=[(-w+c,z),(w-c,z),(w,z+c),(w,y-c),(w-c,y),(-w+c,y),(-w,y-c),(-w,z+c)]
            return [self.point(i+.5+u,d*p,sign*(self.b+h*p)) for u,d in points[::sign]]
        a=outline(0,.174,.225);b=outline(.015,.171,.361);c=outline(.082,.126,.418)
        spans(m,a,b,1);spans(m,b,c,3)
        m.disc(c,2,True)
        def loop(h,r):
            return [self.point(i+.5+r*cos(ang),(.087+r*sin(ang))*p,sign*(self.b+h*p))
                    for ang in [sign*pi*j/3 for j in range(6)]]
        a,b,c=loop(.345,.193),loop(.506,.193),loop(.565,.145)
        spans(m,a,b,0);spans(m,b,c,4);m.disc(c,1,True)
    def shoe(self,m,i):
        p=self.pitch;b=self.b
        # Twin edge tracks, one set of blocks and a fixing on each pitch.
        for sign in (-1,1):
            z=sign*(b+.045*p)
            self.strip(m,i+.033,i+.967,-.55*p,.62*p,z-.238*p,z+.238*p,
                       [2,3,2,3,2,1],1,.095*p)
            self.pin(m,i+.5,.62*p,z,.144*p)
            self.pivot(m,sign,i)
            if i!=0 and i!=self.open:
                self.strip(m,i-.164,i+.164,.58*p,.902*p,z-.27*p,z+.27*p,[1,3,2,3,1,1],1,.07*p)
        if i>=self.open:
            # Stepped closed end: thin shadow line, folded cover and a rolled raised edge.
            self.strip(m,i+.048,i+.952,.46*p,.59*p,-b+.22*p,b-.22*p,1,0)
            self.strip(m,i+.151,i+.89,.565*p,.69*p,-b+.29*p,b-.29*p,[2,3,2,3,2,1],1,.06*p)
            self.strip(m,i+.15,i+.38,.658*p,.827*p,-b+.46*p,b-.46*p,[1,4,3,3,2,2],2,.063*p)
    def flange(self,m,t,end):
        p=self.pitch; b=self.b
        u,v=(t-.39,t+.39)
        if end and t==0:u=0;v=.491
        if end and t==self.count:u=t-.491;v=t
        a=b+p*(.55 if end else .36)
        self.strip(m,u,v,-1.83*p if end else -.64*p,.89*p,-a,a,
                   [1,3,2,3,1,0],2,.135*p)
        self.strip(m,u+.079,v-.079,.84*p,.966*p,-a+.12*p,a-.12*p,3,2)
        s=(u+v)*.5
        for f in [-.891,-.496,.496,.891]:self.pin(m,s,.966*p,a*f,.156*p if end else .184*p)
        if end:
            # Rear socket and front trunnion extend into the mounting surfaces.
            q=b+.37*p
            self.strip(m,u,v,-2.56*p,-1.71*p,-q,q,1,1)
    def mount(self,m):
        # A continuous recessed bed follows the approved hull. The ends pass into solid flats.
        for j in range(2*self.count+1):
            t=j*.5
            x,y,z,nx,ny=self.base(t)
            ox,oy=x-.914*self.pitch*nx,y-.914*self.pitch*ny
            if self.k in (40,57,127):
                # Stay outside the throat of the offset saddle magazine.
                cx={40:9.65,57:10.54,127:8.60}[self.k]
                ix=cx+.18*(ox-cx)
                iy=8+.342*(oy-8)
            else:
                f=(1.42 if self.k==20 else 3.43)/hypot(x-8,y-8)
                ix,iy=8+(x-8)*f,8+(y-8)*f
            w=self.b-.174*self.pitch
            sec=[(ix,iy,z-w),(ox,oy,z-w),(ox,oy,z+w),(ix,iy,z+w)]
            if j==0:m.face(sec[::-1],2)
            else:spans(m,old,sec,[1,0,1,1])
            old=sec
        m.face(old,1)
    def fill(self,d):
        p=self.pitch;b=self.b;n=self.count
        def add(name):d[name]=Mesh();return d[name]
        under=add('chute_liner');tracks=add('articulated_shoes');ribs=add('transverse_ribs')
        flanges=add('flanges');links=add('chain_guides')
        compact=self.k not in SEATS
        clips=add('feed_clips') if compact or self.k in (57,75,127) else None
        if not compact:self.mount(add('mounting_saddle'))
        self.strip(under,0,n,-1.12*p,-.46*p,-b-.13*p,b+.13*p,[1,0,1,1],1,steps=2*n)
        for side in [-1,1]:
            o=side*(b+.106*p)
            self.strip(under,0,n,-.58*p,.42*p,o-.09*p,o+.09*p,0,steps=n)
        for k in (.437,.785):
            z=(k-.5)*self.L
            self.strip(links,0,self.open,.311*p,.535*p,z-.123*p,z+.123*p,[1,2,1,2,1,0],0,.04*p,steps=2*self.open)
        for i in range(n):
            m=add('cartridge_'+str(i+1));self.shell(m,i)
            if clips and i<self.open:self.catches(clips,i)
            self.shoe(tracks,i)
            if 0<i<n and i!=self.open:self.rib(ribs,i)
        self.flange(flanges,self.open,False);self.flange(flanges,n,True)
        if compact:self.flange(flanges,0,True)
        else:attach(self,add('drum_socket'),add('inlet_elbow'),SEATS[self.k])


def attach(r,socket,elbow,seat):
    x,z,deck,rim,tangent,radius,depth=seat
    p=r.pitch; b=r.b
    cut=deck-depth
    start=deck-depth-.24*p
    def rect(w,l,bevel):
        return [(-w,-l+bevel),(-w+bevel,-l),(w-bevel,-l),(w,-l+bevel),
                (w,l-bevel),(w-bevel,l),(-w+bevel,l),(-w,l-bevel)]
    def ring(y,w,over,c):
        return [(x-u,y,z+v) for u,v in rect(w*p,b+over*p,c*p)]
    def skin(m,loops,closure=False):
        for (_,a),(mat,q) in zip(loops,loops[1:]):spans(m,a,q,mat)
        if closure:spans(m,loops[-1][1],loops[0][1],1)
    # Continuous female opening. The seat passes through the roof and the two raised shoulders.
    # Stepped outer rim, bright machined arris, a thin compression seam and recessed lining.
    l={20:.81,30:.94,40:.665,57:.69,75:.80,127:.76}[r.k]
    rows=[(cut,1.23,l-.12,.27 if r.k==40 else .21,0),(rim-.32*p,1.23,l-.12,.21,1),
          (rim-.295*p,1.35,l,.24,3),(rim-.14*p,1.35,l,.24,2),
          (rim-.065*p,1.29,l-.06,.20,3),(rim-.064*p,1.24,l-.115,.19,1),
          (rim-.014*p,1.225,l-.13,.18,1),(rim,1.21,l-.145,.16,3),
          (rim,.865,.37,.135,2),(rim-.09*p,.78,.285,.12,3),
          (cut,.78,.285,.12,0)]
    skin(socket,[(mat,ring(y,w,a,c)) for y,w,a,c,mat in rows],True)
    # Machined dark packing between socket and travelling sleeve.
    skin(socket,[(0,ring(rim-.22*p,.795,.30,.115)),(0,ring(rim-.148*p,.795,.30,.115)),
                 (1,ring(rim-.115*p,.76,.26,.10)),(0,ring(rim-.115*p,.66,.15,.08)),
                 (0,ring(rim-.22*p,.66,.15,.08))],True)
    # Two rows of recessed six-sided fasteners on the mounting lips.
    def bolt(cx,cz,rr):
        def loop(y,rad):return [(cx+rad*cos(i*pi/3),y,cz-rad*sin(i*pi/3)) for i in range(6)]
        a=loop(rim-.08*p,rr);q=loop(rim+.035*p,rr);s=loop(rim+.074*p,.78*rr)
        socket.span(a,q,1);socket.span(q,s,4);socket.disc(s,1,True)
    for side in (-1,1):
        for t in (-.93,-.29,.29,.93):
            bolt(x+side*1.033*p,z+t*b,.13*p)
    # A hollow, rolled tube. The lower tangent continues inside the drum, below the seat.
    # t is measured in radians, 0 = straight up, pi/2 = horizontal across the drum.
    def point(t,u,v):
        if t<0:return x-u,tangent+radius*t,z+v
        return x+radius-(radius+u)*cos(t),tangent+(radius+u)*sin(t),z+v
    def loop(t,w,a,c):return [point(t,u,v) for u,v in rect(w*p,b+a*p,c*p)]
    length=pi/2
    ts=[(start-tangent)/radius, (rim-tangent)/radius,0]+[length*i/12 for i in range(1,13)]
    outside=[loop(t,.678,.188,.12) for t in ts]
    inside=[loop(t,.477,-.038,.042) for t in ts]
    for u,v in zip(outside,outside[1:]):spans(elbow,u,v,[2,2,3,2,3,2,2,1])
    for u,v in zip(inside,inside[1:]):spans(elbow,v,u,0)
    spans(elbow,inside[0],outside[0],1)
    spans(elbow,outside[-1],inside[-1],1)
    # Four overlapping steel leaves. Their segmented sides turn concentrically into the throat.
    def shield(t0,t1,lo,hi,a,c):
        def section(t,h):
            return [point(t,u*p,v) for u,v in [(lo,a),(h-.059,a),(h,a+.068*p),
                                              (h,c-.068*p),(h-.059,c),(lo,c)]]
        prev=None
        for i,(s,h) in enumerate(((0,hi-.09),(.14,hi),(.85,hi),(1,hi-.055))):
            q=section(t0+(t1-t0)*s,h)
            if prev is not None:spans(elbow,prev,q,[1,3,3 if i==1 else 2,3,1,1])
            else:elbow.disc(q,1,False)
            prev=q
        elbow.disc(prev,1,True)
    for i in range(4):
        a=(i+.042)*length/4;f=(i+.958)*length/4
        shield(a,f,.58,.81,-b-.25*p,b+.25*p)
        shield(a,a+.29*(f-a),.684,.897,-b+.16*p,b-.16*p)
        for sign in (-1,1):
            # Hinge plates sit proud of both axial edges, with a retained pivot head.
            t=(a+f)*.5
            def cheek(level,inset):
                da=inset*pi/8
                prof=[(a+da,-.37+inset),(f-da,-.37+inset),(f-da,.73-inset),(a+da,.73-inset)]
                return [point(q,u*p,sign*(b+level*p)) for q,u in prof[::sign]]
            a0=cheek(.104,.0);a1=cheek(.332,.0);a2=cheek(.395,.055)
            spans(elbow,a0,a1,1);spans(elbow,a1,a2,3);elbow.face(a2,2)
            xx,yy,_=point(t,.18*p,0)
            def pin(h,w):
                return [(xx+w*p*cos(j*pi/3),yy+w*p*sin(j*pi/3)*sign,z+sign*(b+p*h)) for j in range(6)]
            s1=pin(.335,.156);s2=pin(.468,.156);s3=pin(.511,.12)
            elbow.span(s1,s2,0);elbow.span(s2,s3,3);elbow.disc(s3,1,True)
    # Inner-radius heel supported on the saddle, keeping the tunnel covered at the drum shoulder.
    def heel(t):
        xx,yy,_=point(t,-.61*p,0)
        return [(xx,rim-.19*p,z-b+.065*p),(xx,yy,z-b+.065*p),
                (xx,yy,z+b-.065*p),(xx,rim-.19*p,z+b-.065*p)]
    sections=[heel(q*length/7) for q in range(8)]
    for u,v in zip(sections,sections[1:]):spans(elbow,u,v,[2,1,2,1])
    elbow.face(sections[0][::-1],2);elbow.face(sections[-1],1)
    # Lower end is open. The upper lip overlaps the original articulated run.
    r.rib(elbow,.115,.206,.796)


def split(poly,n,d):
    minus=[];plus=[]
    last=poly[-1];q=last[:3]@n-d
    for cur in poly:
        v=cur[:3]@n-d
        if (q>1e-8 and v< -1e-8) or (q< -1e-8 and v>1e-8):
            cut=last+(cur-last)*(q/(q-v));minus.append(cut);plus.append(cut)
        if v<1e-8:minus.append(cur)
        if v> -1e-8:plus.append(cur)
        q,last=v,cur
    return minus,plus
def aperture(k,r=None):
    x,z,deck,rim,tangent,radius,depth=SEATS[k]
    if r is None:r=Route(k)
    p=r.pitch
    w=.734*p;l=r.b+.244*p;cut=.124*p
    # Cut only the area inside the gasket. No other details can be trimmed by the mask.
    org=np.array([x,deck-depth+.02*p,z])
    sides=[([0,-1,0],0),([0,1,0],rim-org[1]),([1,0,0],w),([-1,0,0],w),
           ([0,0,1],l),([0,0,-1],l)]+[([a,0,b],w+l-cut) for a in (-1,1) for b in (-1,1)]
    return [(np.array(n),d+org@np.array(n)) for n,d in sides]
def open_roof(k,source):
    tiles=(atlas() if k in (20,127) else heavy_atlas())[1]
    new=Mesh()
    planes=aperture(k)
    for face,mat in source.faces:
        xyz=np.asarray(face)
        if any((xyz@n>d+1e-8).all() for n,d in planes):
            new.face(face,mat)
            continue
        uv=cannon_pixels.uv(face,mat,texcoords(mat,tiles),-float("inf"))
        added=[];changed=False
        for t in range(1,len(face)-1):
            tri=[np.array([*face[i],*uv[i]]) for i in (0,t,t+1)]
            inside=tri;pieces=[]
            for n,d in planes:
                inside,outside=split(inside,n,d)
                if len(outside)>=3:pieces.append(outside)
                if len(inside)<3:break
            if len(inside)<3:pieces=[tri]
            else:changed=True
            for piece in pieces:
                for h in range(1,len(piece)-1):
                    a,b,c=[piece[i] for i in (0,h,h+1)]
                    if np.linalg.norm(np.cross((b-a)[:3],(c-a)[:3]))<1e-7:continue
                    added.append(([tuple(v[:3]) for v in (a,b,c)],tuple(tuple(v[3:]) for v in (a,b,c))))
        if changed:new.faces.extend(added)
        else:new.face(face,mat)
    return new


def install(fixed, calibre):
    """Open only external magazines. A compact feed reuses both side lips."""
    if calibre in SEATS:
        fixed.faces = open_roof(calibre, fixed).faces
    groups = {}
    Route(calibre).fill(groups)
    for group in groups.values():
        fixed.faces.extend(group.faces)


def install_large(parts, calibre):
    """Fit a feed only to the magazine. Retain the bore, receiver and barrel as supplied."""
    def reflect(mesh):
        # Reverse the winding and UV order along with the under-slung magazine.
        out = Mesh()
        for face, mat in mesh.faces:
            if isinstance(mat,tuple): mat = tuple(reversed(mat))
            out.face([(x,16-y,z) for x,y,z in reversed(face)], mat)
        return out

    magazine = parts['ammo_bay_box']
    if calibre == 75:
        magazine = reflect(magazine)
    feed = {'ammo_bay_box': open_roof(calibre, magazine)}
    Route(calibre).fill(feed)
    for name, mesh in feed.items():
        parts[name] = reflect(mesh) if calibre == 75 else mesh
