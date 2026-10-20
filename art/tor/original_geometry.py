"""Hand-built game-art geometry. Does not read or import any downloaded mesh.

Visual references guide the arrangement only. Every vertex below is generated
from newly authored boxes, extruded polygons, rings, and braces.
Coordinates are an art layout, not engineering dimensions.
"""
import math
import numpy as np


def make_vehicle(pivots):
    parts=[]
    def add(group,tile,v,f):
        parts.append(dict(group=group,tile=tile,vertices=np.array(v,float),
                          faces=np.array(f,int),original=0))

    def box(group,tile,center,size,angle=0):
        c=np.array(center,float);s=np.array(size,float)/2
        v=np.array([[-1,-1,-1],[1,-1,-1],[1,1,-1],[-1,1,-1],
                    [-1,-1,1],[1,-1,1],[1,1,1],[-1,1,1]])*s
        if angle:
            co,si=math.cos(angle),math.sin(angle)
            v=v@np.array([[1,0,0],[0,co,si],[0,-si,co]])
        f=[[0,2,1],[0,3,2],[4,5,6],[4,6,7],[0,1,5],[0,5,4],
           [3,7,6],[3,6,2],[0,4,7],[0,7,3],[1,2,6],[1,6,5]]
        add(group,tile,v+c,f)

    def prism(group,tile,polygon,lo,hi,axis=0):
        """Extrusion of a convex planar polygon."""
        axes=[a for a in range(3) if a!=axis];v=[]
        for depth in (lo,hi):
            for p in polygon:
                point=[0,0,0];point[axis]=depth
                point[axes[0]],point[axes[1]]=p;v.append(point)
        n=len(polygon);f=[]
        for j in range(1,n-1):f.extend([[0,j+1,j],[n,n+j,n+j+1]])
        for j in range(n):k=(j+1)%n;f.extend([[j,k,n+k],[j,n+k,n+j]])
        add(group,tile,v,f)

    def disc(group,tile,center,radius,thick,axis=0,n=12):
        axes=[a for a in range(3) if a!=axis]
        poly=[(center[axes[0]]+math.cos(a*2*math.pi/n)*radius,
               center[axes[1]]+math.sin(a*2*math.pi/n)*radius) for a in range(n)]
        prism(group,tile,poly,center[axis]-thick/2,center[axis]+thick/2,axis)

    def beam(group,tile,a,b,width,depth=None):
        a,b=np.array(a,float),np.array(b,float);delta=b-a
        direction=delta/np.linalg.norm(delta)
        helper=np.array([0,1,0]) if abs(direction[1])<.9 else np.array([1,0,0])
        side=np.cross(direction,helper);side/=np.linalg.norm(side)
        up=np.cross(direction,side)
        side*=width/2;up*=(depth or width)/2
        v=[p+s*side+t*up for p in (a,b) for s,t in ((-1,-1),(1,-1),(1,1),(-1,1))]
        f=[[0,2,1],[0,3,2],[4,5,6],[4,6,7],[0,1,5],[0,5,4],
           [1,2,6],[1,6,5],[2,3,7],[2,7,6],[3,0,4],[3,4,7]]
        add(group,tile,v,f)

    chassis="chassis";combat="combat_module";search="search_radar";track="tracking_radar"
    # Long low hull, raked glacis, rear engine deck and side skirts.
    hull=[(.65,-3.6),(.76,-4.1),(1.65,-4.1),(1.92,-3.55),
          (1.92,2.6),(1.72,3.15),(1.13,4.1),(.78,3.9)]
    for lo,hi in ((-1.35,-.65),(.65,1.35)):
        prism(chassis,0,hull,lo,hi)
    # Leave the launch well open through the deck; no hidden solid roof below it.
    prism(chassis,0,[(.65,.51),(1.92,.51),(1.92,2.6),(1.72,3.15),
                     (1.13,4.1),(.78,3.9)],-.65,.65)
    prism(chassis,0,[(.65,-3.6),(.76,-4.1),(1.65,-4.1),
                     (1.92,-3.55),(1.92,-.65),(.65,-.65)],-.65,.65)
    for x in (-.95,.95):box(chassis,8,[x,.74,-.1],[.55,.32,6.3])
    box(chassis,8,[0,.56,-.07],[1.30,.08,1.16])
    for sign in (-1,1):
        box(chassis,3,[sign*1.46,1.08,-.03],[.22,.12,7.1])
        box(chassis,0,[sign*1.43,1.17,-.13],[.28,.10,6.8])
        for z in (-2.0,-1.02,-.04,.94,1.92):
            box(chassis,1,[sign*1.375,1.55,z],[.08,.58,.92])
            box(chassis,3,[sign*1.425,1.82,z],[.025,.035,.84])
        for z in (-3.35,-2.91,-2.47):
            box(chassis,8,[sign*1.37,1.58,z],[.05,.37,.30])
        # Static track band, with a hollow middle and simple individual shoes.
        outer=np.array([[.68,-3.52],[.13,-3.04],[.09,2.65],[.60,3.36],
                        [.93,3.33],[1.02,2.85],[1.02,-3.10],[.91,-3.52]])
        inner=np.array([[.67,-3.32],[.30,-2.96],[.27,2.59],[.63,3.16],
                        [.76,3.12],[.82,2.80],[.82,-3.03],[.76,-3.32]])
        xx=[sign*1.08,sign*1.58];v=[]
        for x in xx:
            for poly in (outer,inner):v.extend([[x,y,z] for y,z in poly])
        f=[]
        for j in range(8):
            k=(j+1)%8
            f.extend([[j,k,k+16],[j,k+16,j+16],[j+8,j+24,k+24],[j+8,k+24,k+8],
                      [j,j+8,k+8],[j,k+8,k],[j+16,k+16,k+24],[j+16,k+24,j+24]])
        add(chassis,2,v,f)
        for z in np.arange(-2.9,2.66,.25):
            box(chassis,5,[sign*1.33,.105,z],[.55,.055,.12])
        for z in np.arange(-3.1,2.86,.27):
            box(chassis,5,[sign*1.33,1.025,z],[.55,.04,.10])
        for z in (-3.35,3.15):
            for y in (.43,.66,.83):
                box(chassis,5,[sign*1.34,y,z],[.56,.09,.07])
        # Six prominent road wheels and two smaller end wheels.
        for z in (-2.48,-1.52,-.56,.40,1.36,2.32):
            disc(chassis,2,[sign*1.34,.48,z],.365,.38,n=12)
            disc(chassis,0,[sign*1.545,.48,z],.265,.035,n=12)
            disc(chassis,3,[sign*1.57,.48,z],.13,.05,n=8)
            disc(chassis,8,[sign*1.60,.48,z],.055,.025,n=8)
        for z in (-3.13,3.0):
            disc(chassis,5,[sign*1.34,.68,z],.265,.35,n=12)
            disc(chassis,3,[sign*1.545,.68,z],.17,.04,n=8)
        # Front access hatch with a dark inset periscope.
        box(chassis,1,[sign*.67,1.68,3.12],[.91,.07,.75],-.36)
        box(chassis,8,[sign*.67,1.85,2.90],[.36,.10,.13])
        box(chassis,10,[sign*.67,1.885,2.971],[.26,.05,.015])
        box(chassis,8,[sign*1.12,1.36,3.72],[.30,.23,.24])
        box(chassis,6,[sign*1.12,1.36,3.855],[.19,.13,.02])
        beam(chassis,3,[sign*1.30,1.48,3.95],[sign*.92,1.48,3.95],.045)
        box(chassis,1,[sign*1.12,1.96,2.8],[.16,.10,.16])
        beam(chassis,5,[sign*1.12,1.98,2.8],[sign*1.12,3.1,2.8],.035)
        box(chassis,5,[sign*.94,.93,4.06],[.18,.12,.10])
    # Rear louvers and two large service panels.
    box(chassis,8,[0,1.94,-3.02],[2.50,.03,1.20])
    for z in np.arange(-3.54,-2.43,.12):
        box(chassis,3,[0,1.97,z],[2.37,.04,.055])
    for x in (-.72,.72):
        box(chassis,1,[x,1.54,-4.125],[1.12,.45,.04])
        box(chassis,8,[x,1.56,-4.15],[.22,.035,.035])

    def tube(x,z,inner,outer,low,high,tile,n=8):
        v=[]
        for y in (low,high):
            for r in (outer,inner):
                v.extend([[x+r*math.cos(a*2*math.pi/n),y,z+r*math.sin(a*2*math.pi/n)] for a in range(n)])
        f=[]
        for a in range(n):
            b=(a+1)%n
            for q in ((a,b,2*n+b,2*n+a),(n+a,3*n+a,3*n+b,n+b),
                      (2*n+a,2*n+b,3*n+b,3*n+a),(a,n+a,n+b,b)):
                f.extend([[q[0],q[1],q[2]],[q[0],q[2],q[3]]])
        add(combat,tile,v,f)

    # Turntable and tapered, chamfered combat cabin.
    tube(0,-.25,.90,1.05,1.92,2.04,8,n=16)
    for x in (-.8675,.8675):box(combat,1,[x,2.28,-.35],[.435,.50,3.56])
    box(combat,1,[0,2.28,-1.39],[1.30,.50,1.48])
    box(combat,1,[0,2.28,.94],[1.30,.50,.86])
    cabin=[(-1.14,2.43),(1.14,2.43),(1.14,2.79),(.76,3.24),
           (-.76,3.24),(-1.14,2.79)]
    for lo,hi in ((-2.18,-.65),(.51,1.37)):
        prism(combat,0,cabin,lo,hi,axis=2)
    for sign in (-1,1):
        side=[(sign*x,y) for x,y in ((.65,2.43),(1.14,2.43),(1.14,2.79),(.76,3.24),(.65,3.24))]
        prism(combat,0,side,-.65,.51,axis=2)
    for sign in (-1,1):
        box(combat,1,[sign*1.165,2.53,-.4],[.10,.40,3.20])
        for z in (-1.65,-.85,-.05,.75):
            # Sloping side hatches, handmade as four-corner shallow panels.
            x0,x1=sign*1.10,sign*.80
            beam(combat,3,[x0,2.81,z],[x1,3.18,z],.048,.048)
            box(combat,8,[sign*1.223,2.54,z],[.02,.035,.18])
        beam(combat,3,[sign*1.10,2.83,-2.03],[sign*1.10,2.83,1.22],.04)
    # Roof leaves an actual launch opening; covers are separate animated parts.
    box(combat,1,[0,3.27,-1.44],[1.55,.08,1.22])
    box(combat,1,[0,3.27,.94],[1.55,.08,.69])
    for x in (-.70,.70):box(combat,3,[x,3.28,-.06],[.17,.09,1.18])
    # Eight real hollow art tubes: inner walls, outer walls and annular rims.
    # These are visual details only, not an engineering reconstruction.
    box(combat,8,[0,.61,-.07],[1.24,.05,1.12])
    # Structural partitions around and between the two rows.
    for x in (-.62,-.30,0,.30,.62):
        box(combat,8,[x,1.96,-.07],[.018,2.64,1.10])
    for z in (-.57,-.07,.43):
        box(combat,8,[0,1.96,z],[1.24,2.64,.02])
    for z in (-.70,.54):
        box(combat,3,[0,3.285,z],[1.25,.07,.20])
    box(combat,3,[0,3.285,-.07],[1.25,.07,.22])
    for i,(z,x) in enumerate((z,x) for z in (-.36,.22) for x in (-.45,-.15,.15,.45)):
        tube(x,z,.136,.147,.64,3.285,5)
        tube(x,z,.136,.149,3.265,3.33,3)
        tube(x,z,.136,.149,.65,.73,3)
        # Small visible guides below the mouth, and a dark recessed bottom.
        for dx in (-.125,.125):
            box(combat,9,[x+dx,2.00,z],[.012,2.42,.025])
        disc(combat,2,[x,.645,z],.133,.018,axis=1,n=8)
    # Two large panels, each spanning four cells. The internal well stays intact.
    for g,z,sgn in (("rear_cover",-.36,1),("front_cover",.22,-1)):
        p=pivots[g]
        box(g,0,[0,p[1]+.025,z],[1.24,.04,.50])
        box(g,8,[0,p[1]-.001,z],[1.17,.012,.45])
        box(g,3,[0,p[1]+.051,z],[1.10,.012,.36])
        for x in (-.40,.40):
            box(g,8,[x,p[1]+.068,z+sgn*.13],[.12,.025,.035])
            box(combat,5,[x,p[1]+.01,p[2]],[.15,.050,.065])

    # Front angular tracking-radar cabinet, with a faceted round radome.
    box(track,1,[0,2.89,1.63],[1.73,1.60,.24])
    box(track,8,[0,2.89,1.765],[1.55,1.43,.035])
    disc(track,3,[0,2.91,1.80],.705,.055,axis=2,n=16)
    disc(track,0,[0,2.91,1.845],.625,.035,axis=2,n=16)
    for sign in (-1,1):
        box(track,3,[sign*.84,2.89,1.71],[.055,1.52,.08])
        beam(combat,1,[sign*.89,2.2,.92],[sign*.89,2.84,1.52],.13)
    box(track,1,[-1.0,3.31,1.42],[.31,.30,.35])
    disc(track,5,[-1.0,3.31,1.62],.12,.05,axis=2,n=8)
    box(track,8,[.98,2.7,1.50],[.21,.42,.26])

    # Search radar pedestal belongs to the cabin; the reflector rotates alone.
    box(combat,1,[0,3.30,-1.80],[.57,.20,.57])
    disc(combat,3,[0,3.46,-1.80],.23,.15,axis=1,n=12)
    box(search,1,[0,3.68,-1.79],[.20,.38,.24])
    for sign in (-1,1):
        beam(search,3,[0,3.75,-1.82],[sign*.82,4.03,-1.94],.07)
    # A gently curved screen. Coarse ribs are geometry; fine grid is pixel alpha.
    xs=np.linspace(-.94,.94,9)
    def depth(x):return -1.73-.28*(x/.94)**2
    for x in xs:
        beam(search,3,[x,4.03,depth(x)],[x,5.08,depth(x)],.035,.045)
    for y in (4.03,4.37,4.73,5.08):
        for a,b in zip(xs[:-1],xs[1:]):
            beam(search,1,[a,y,depth(a)],[b,y,depth(b)],.045)
    for a,b in zip(xs[:-1],xs[1:]):
        add(search,7,[[a,4.04,depth(a)],[b,4.04,depth(b)],
                      [b,5.07,depth(b)],[a,5.07,depth(a)]],[[0,1,2],[0,2,3]])
    for sign in (-1,1):
        beam(search,1,[0,3.92,-1.98],[sign*.87,4.98,depth(sign*.87)-.12],.06)
    beam(search,1,[0,3.92,-1.98],[0,5.06,-1.83],.07)
    # Narrow top array, sparse and recognisable at Minecraft viewing distance.
    for x in (-.38,.38):beam(search,1,[x,5.07,-1.82],[x,5.25,-1.82],.045)
    for y in (5.25,5.52):
        beam(search,3,[-.61,y,-1.85],[.61,y,-1.85],.035)
    for x in np.linspace(-.61,.61,7):
        beam(search,1,[x,5.25,-1.85],[x,5.52,-1.85],.025)
    return parts
