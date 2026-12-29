"""57 mm geometry in sixteenths. Bore at (8,8), muzzle toward -Z."""
if __package__:
    from .aircraft_cannon import Mesh, ring, shoulder
else:
    from aircraft_cannon import Mesh, ring, shoulder


def octagon(z,rx,ry,c,x=8,y=8):
    return [(u+x-8,v+y-8,w) for u,v,w in shoulder(rx,ry,c,z)]


def shell(m,paths,x=8,y=8,start=1,end=1):
    loops=[octagon(z,w,h,r,x,y) for z,w,h,r,_ in paths]
    if start is not None:
        m.disc(loops[0],start,False)
    for i,b in enumerate(loops[1:]):
        m.span(loops[i],b,paths[i+1][-1])
    if end is not None:
        m.disc(loops[-1],end,True)


def plate(m,points,vector,mat,cap,base=1):
    # Convex section ordered counterclockwise when viewed from outside the plate.
    a,b,c=points[:3]
    d=[y-x for x,y in zip(a,b)]
    e=[y-x for x,y in zip(a,c)]
    n=[d[i-1]*e[i-2]-d[i-2]*e[i-1] for i in range(3)]
    if sum(u*v for u,v in zip(n,vector))>0:
        points=points[::-1]
    top=[tuple(p+v for p,v in zip(point,vector)) for point in points]
    m.span(points,top,mat)
    if len(points)==4:
        m.face(points[::-1],base)
        m.face(top,cap)
    else:
        m.disc(points,base,False)
        m.disc(top,cap,True)



def sleeve(m):
    # The slots are true openings. Inner and outer walls meet at each port.
    n=16
    outer=1.75
    bore=1.022
    def loop(z,r):
        return ring(z,r,n)
    m.turn([(0,1.12,None),(0,1.57,3),(.13,1.72,4),(.32,outer,3)],n=n)
    m.span(loop(.16,bore),loop(0,1.12),2)
    m.span(loop(.32,bore),loop(.16,bore),0)
    breaks=[.32]
    for i in range(7):
        z=.65+.875*i
        breaks.extend([z,z+.47])
    breaks.append(6.83)
    for i,(a,b) in enumerate(zip(breaks,breaks[1:])):
        fa,fb=loop(a,outer),loop(b,outer)
        ia,ib=loop(a,bore),loop(b,bore)
        omit=(15,0,7,8) if i%2 else ()
        m.span(fa,fb,2,skip=omit)
        m.span(ib,ia,0,skip=omit)
        if omit:
            for j in omit:
                q=(j+1)%n
                m.face([fa[j],fa[q],ia[q],ia[j]],1)
                m.face([fb[q],fb[j],ib[j],ib[q]],0)
            for j in (15,7):
                q=(j+2)%n
                m.face([fa[j],ia[j],ib[j],fb[j]],1)
                m.face([fa[q],fb[q],ib[q],ia[q]],0)
    m.turn([(6.83,outer,None),(7.01,1.60,3),(7.26,1.60,1),
            (7.36,1.69,3),(7.71,1.69,2),(7.85,1.46,3),(8,1.325,1)],n=n)
    m.disc(loop(6.83,bore),0,False)


def tube(m):
    # A continuous long shallow taper, broken only at the three thermal bands.
    def r(z):
        return 1.325+.475*(z-8)/62
    q=[(8,r(8),None)]
    for i,(z,length) in enumerate(((17.3,.57),(39.3,1.23),(57.38,1.8))):
        v=z+length
        q.extend([(z,r(z),2),(z+.06,r(z)+.074,3),
                  (z+.24*length,r(z)+.075,1),(v-.11,r(v)+.075,3),(v,r(v),1)])
    q.extend([(62.42,r(62.42),2),(62.43,1.8,3),(70,1.80,2)])
    m.turn(q,n=16,cap=1)


def bearing(m):
    # Angular bearing seat just in front of the flared shroud.
    m.turn([(62.88,1.79,None),(63.16,2.04,3),(63.63,2.04,2),
            (63.72,1.91,1),(64.07,1.91,1),(64.18,2.15,4),
            (64.7,2.15,2),(64.85,2.03,1),(65.85,2.03,1),
            (65.85,1.79,1),(62.88,1.79,1)],n=16)


def mantlet(m):
    side=[2,3,2,3,2,1,1,1]
    shell(m,[(65,2.24,2.32,.92,None),(65.37,2.42,2.52,1.04,3),
             (66.18,2.46,2.57,1.04,2),(66.31,2.39,2.50,1,1),
             (66.55,2.40,2.51,1,1),(66.71,2.51,2.65,1.10,3),
             (78.75,3.66,3.92,1.43,side),(79.06,3.78,4.02,1.47,3),
             (79.81,3.78,4.02,1.47,2),(80.11,3.57,3.84,1.38,1),
             (81,3.56,3.81,1.39,1)],start=2)
    def sx(z): return 2.51+1.15*(z-66.71)/12.04
    def sy(z): return 2.65+1.27*(z-66.71)/12.04
    for sign in (-1,1):
        def cheek(out,thick,poly,cap,border=1):
            plate(m,[(8+sign*(sx(z)+out),8+y,z) for y,z in poly],
                  (sign*thick,0,0),border,cap)
        # Swept side inspection plate with a raised lower flange.
        cheek(-.07,.13,[(-.8,67.36),(.58,67.36),(1.16,68.49),
                        (1.87,77.7),(-.99,77.7),(-1.41,77.2)],1)
        cheek(.04,.103,[(-.68,67.61),(.49,67.61),(.99,68.56),
                         (1.71,77.49),(-.86,77.49),(-1.22,77.04)],3,2)
        cheek(.12,.15,[(-.58,68.02),(-.13,68.44),(-.64,77.22),(-1.01,77.02)],2,1)
        for z in (72.71,73.98,75.25):
            cheek(.13,.054,[(.02,z),(.95,z+.39),(.99,z+.83),(.02,z+.45)],0)
            cheek(.15,.08,[(.06,z+.4),(.98,z+.78),(.99,z+.94),(.06,z+.55)],3)
        for z,y in ((68.44,.34),(76.87,1.02),(76.87,-.09)):
            cheek(.134,.068,[(y-.14,z-.14),(y+.14,z-.14),(y+.14,z+.14),(y-.14,z+.14)],1,4)
        # Tapered dorsal rails follow the two slopes, without floating above them.
        plate(m,[(8+sign*x,8+sy(z)-.04,z) for x,z in
                 ((.82,68.3),(1.1,68.3),(2.08,78.60),(1.63,78.60))],(0,.21,0),1,3)
        plate(m,[(8+sign*x,8-sy(z)+.04,z) for x,z in
                 ((.57,68.8),(1,68.8),(1.73,78.87),(1.20,78.87))],(0,-.21,0),1,2)
    plate(m,[(8+x,8+sy(z)-.03,z) for x,z in
             ((-.60,69.71),(.60,69.71),(1.27,77.86),(-1.27,77.86))],(0,.16,0),1,'lid')


def receiver(m):
    shell(m,[(80,3.39,3.49,1.2,None),(80.86,3.39,3.49,1.2,1),
             (81.16,3.75,4,1.38,3),(82.02,3.75,4,1.38,2),
             (82.26,3.57,3.84,1.31,1),(98.32,3.57,3.84,1.31,[2,3,2,3,2,1,1,2]),
             (98.43,3.75,4,1.38,3),(99.3,3.75,4,1.38,2),
             (99.55,3.46,3.72,1.33,1),(99.92,3.46,3.72,1.33,2),
             (100.24,3.25,3.56,1.23,3),(100.45,3.25,3.56,1.23,1)],end=2)
    # Dark lower ejection channel has a real recessed sill and two runners.
    m.box((6.68,4.08,86.5),(9.32,4.42,97.8),1,down=0)
    for s in (-1,1):
        x=8+s*1.57
        m.box((x-.19,4,83.0),(x+.19,4.43,98.3),2,down=3)
        x=8+s*3.55
        m.box((x-.18,5.97,82.18),(x+.18,6.42,98.37),2,up=3)
    m.box((4.31,6.87,83.07),(4.56,9.41,97.6),1,west='slot')
    m.box((4.26,9.72,82.26),(4.61,10.22,98.39),2,up=3)
    # Stepped breech, inset central plug and small paired retaining ears.
    m.disc(ring(100.32,2.43,12),1,False)
    m.turn([(100.32,2.43,None),(100.65,2.43,2),(100.84,2.2,3),
            (100.84,1.92,1),(101.19,1.92,1),(101.26,2.01,4),
            (101.83,2.01,2),(102,1.82,3),(102,1.32,2),
            (101.74,1.32,0),(101.74,.99,1),(101.94,.99,3)],n=12,cap=2)
    m.box((7.37,7.86,101.84),(8.63,8.14,101.978),1,south=0)
    for x in (5.29,10.71):
        m.box((x-.35,6.27,100.34),(x+.35,9.73,100.84),2,south=3)
        for y in (6.82,9.18):
            m.disc(ring(100.8,.245,6,x,y),1,False)
            m.turn([(100.8,.245,None),(101,.245,1)],n=6,x=x,y=y,cap=1)
    for y in (5.22,10.78):
        m.box((6.72,y-.18,100.34),(9.28,y+.18,100.75),1,south=3)

def magazine(m):
    # Low saddle magazine with 45-degree shoulders, inset hatch and indexed latches.
    x,y=9.27,13.27
    shell(m,[(81.64,2.72,1.64,.77,None),(82.72,3.19,2.01,.93,3),
             (83.1,3.29,2.09,.96,2),(83.58,3.29,2.09,.96,3),
             (83.71,3.11,1.92,.85,1),(97.03,3.11,1.92,.85,[2,3,2,3,2,1,1,1]),
             (97.22,3.30,2.1,.96,3),(97.89,3.30,2.1,.96,2),
             (98.08,3.18,1.97,.92,1),(98.36,3.18,1.97,.92,2),
             (99.14,2.69,1.62,.69,3)],x,y,start=2,end=1)
    shell(m,[(99.08,2.43,1.39,.60,None),(99.48,2.43,1.39,.60,2),
             (99.68,2.29,1.26,.56,3)],x,y,end=2)
    # Recessed top panel with double outside rails and folding release tab.
    for s in (-1,1):
        u=x+s*1.93
        m.box((u-.15,15.1,83.67),(u+.15,15.44,97.14),2,up=3)
        for za in (84.6,95.87):
            m.box((u-.24,15.17,za),(u+.24,15.51,za+.55),1,up=4)
        u=x+s*1.73
        m.box((u-.23,12.71,99.62),(u+.23,13.81,99.87),1,south='latch')
        for z in (85.23,90.16,95.09):
            u=x+s*3.10
            m.box((u-.17,12.31,z),(u+.17,14.21,z+.36),2,east=3,west=3)
    m.box((7.71,15.06,84.06),(10.83,15.27,96.71),1)
    m.box((7.82,15.23,84.24),(10.72,15.36,96.55),2,up='stamp')
    m.box((8.50,15.29,93.78),(10.04,15.49,95.47),1,up='latch')
    for z in (81.61,99.74):
        m.box((8.15,12.91,z-.07),(10.39,13.64,z+.07),1,north='latch',south='latch')
    for u in (7.39,11.15):
        m.box((u-.16,11.29,81.8),(u+.16,12.24,98.58),1,west=3,east=3)


def feed(m):
    # Short return chute wrapping from the sloped upper magazine shoulder
    # down the side to the receiver. Both ends are sealed by folded flanges.
    def section(z,extra):
        return [(11.15,7.14-extra,z),(13.55,7.14-extra,z),
                (14.23+extra,7.82-extra,z),(14.23+extra,11.70,z),
                (13.26+extra,12.67,z),(11.8,12.67,z),
                (11.8,11.36,z),(11.15,11.36,z)]
    def strip(poly,a,b,mats):
        lo,hi=[(x,y,a) for x,y in poly],[(x,y,b) for x,y in poly]
        m.span(lo,hi,mats)
        m.disc(lo,1,False)
        m.disc(hi,1,True)
    m.box((11.25,7.29,83),(12.31,11.91,97.48),1,east=0)
    strip([(11.13,7.13),(13.58,7.13),(14.18,7.73),(14.18,7.81),
           (11.13,7.81)],82.96,97.51,[1,2,3,1,1])
    strip([(11.36,11.44),(14.18,11.44),(14.18,11.64),(13.26,12.56),
           (12.11,12.56),(11.36,11.81)],82.96,97.51,[1,3,3,2,2,1])
    for z1,z2 in ((82.34,83.57),(96.86,98.13)):
        front,back=section(z1,.18),section(z2,.18)
        m.span(front,back,[1,3,2,3,2,1,1,1])
        m.disc(front,2,False)
        m.disc(back,2,True)
        d=(z1+z2)/2
        m.box((14.37,8.08,d-.29),(14.56,10.98,d+.29),1,east=3)
        for y in (7.92,11.13):
            m.box((12.17,y-.17,z1-.075),(12.51,y+.17,z2+.075),1,up=4)
            m.box((13.43,y-.17,z1-.075),(13.77,y+.17,z2+.075),1,up=4)
    for z in (88.8,93.62):
        m.box((12.22,7.7,z),(12.61,11.59,z+.45),1,east=3)
    for z in (85.1,94.83):
        strip([(13.09,12.43),(14.06,11.46),(14.23,11.73),
               (13.28,12.68)],z,z+.48,[1,2,3,1])


def cartridge(m,y,band):
    # Each necked case, narrow ID ring and pointed nose forms a separate solid.
    x=13.17
    front,back=84.13,96.28
    r=.83
    def p(t,v,mat):
        return front+(back-front)*t,v*r,mat
    m.turn([p(0,.066,None),p(.067,.43,3),p(.152,.65,4),p(.173,.68,band),
            p(.254,.71,3),p(.262,.77,6),p(.315,.77,7),p(.36,.956,6),
            p(.92,1.0,'rim'),p(.934,.88,6),p(.956,.88,6),p(.965,1,7),
            p(1,1,6)],n=10,x=x,y=y,cap=6)
    m.disc(ring(front,.066*r,10,x,y),3,False)


CLAMPS=(89.27,93.69)


def link(m,y):
    # Chamfered paired link straps with a shallow fold on the exposed side.
    for z in CLAMPS:
        m.turn([(z-.40,.768,None),(z-.40,.876,1),(z-.30,.923,3),
                (z+.28,.923,1),(z+.40,.878,2),(z+.40,.768,1),
                (z-.40,.768,1)],n=10,x=13.17,y=y)
        m.box((14.00,y-.228,z-.29),(14.14,y+.228,z+.26),1,east=2)
        m.box((14.10,y-.06,z-.24),(14.17,y+.06,z+.21),1,east=3)


def joiners(m):
    # Cross tabs lock the two pairs of rings to one another and the guide lips.
    for z in CLAMPS:
        m.box((12.56,9.39,z-.23),(13.74,9.86,z+.23),1,east=2)
        m.box((13.72,9.5,z-.125),(13.83,9.75,z+.125),1,east=4)
        for y in (7.89,11.36):
            m.box((13.34,y-.21,z-.255),(13.77,y+.21,z+.255),1,east=3)
            m.box((13.67,y-.14,z-.215),(13.98,y+.14,z+.215),1,east=2)
    # Two small folded catches at each guide rail hold the window sides.
    for z in (87.3,95.41):
        for y,s in ((7.72,1),(11.52,-1)):
            poly=[(13.76,y-s*.085,z-.32),(13.76,y-s*.085,z+.32),
                  (13.76,y+s*.23,z+.32),(13.76,y+s*.41,z+.14),
                  (13.76,y+s*.41,z-.14),(13.76,y+s*.23,z-.32)]
            plate(m,poly,(.48,0,0),1,3)


def build():
    parts={}
    for key,fn in (('muzzle_sleeve',sleeve),('barrel_main',tube),
                   ('mantlet_collar',bearing),('mantlet_shroud',mantlet),('receiver_housing',receiver),
                   ('ammo_bay_box',magazine),('feed_chute',feed)):
        m=parts[key]=Mesh()
        fn(m)
    for i,(y,band) in enumerate(((10.53,8),(8.72,7)),1):
        m=parts['cartridge_'+str(i)]=Mesh()
        cartridge(m,y,band)
        m=parts['belt_link_'+str(i)]=Mesh()
        link(m,y)
    m=parts['feed_clips']=Mesh()
    joiners(m)
    return parts
