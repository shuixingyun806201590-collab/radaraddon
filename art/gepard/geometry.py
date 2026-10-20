"""Original Gepard game-art geometry; photographic references only."""
import math
import numpy as np

def make_vehicle():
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

    pivots={'chassis':np.zeros(3),'turret':np.array([0,1.7,.48]),
            'search_arm':np.array([0,3.06,-2.05]),'search_radar':np.array([0,3.55,-2.12]),
            'track_yaw':np.array([0,2.48,1.96]),'tracking_radar':np.array([0,2.48,2.10])}
    parent={'chassis':None,'turret':'chassis','search_arm':'turret','search_radar':'search_arm',
            'track_yaw':'turret','tracking_radar':'track_yaw'}
    for side,x in [('left',-1.36),('right',1.36)]:
        pivots['gun_'+side]=np.array([x,2.64,-.60]);parent['gun_'+side]='turret'
        pivots['barrel_'+side]=pivots['gun_'+side].copy();parent['barrel_'+side]='gun_'+side
        pivots['muzzle_'+side]=np.array([x,2.64,4.75]);parent['muzzle_'+side]='barrel_'+side
    def lathe(group,tile,center,profile,axis=2,n=12):
        center=np.array(center);v=[]
        axes=[j for j in range(3) if j!=axis]
        for depth,r in profile:
            for i in range(n):
                p=center.copy().astype(float);p[axis]+=depth
                p[axes[0]]+=r*math.cos(i*math.tau/n);p[axes[1]]+=r*math.sin(i*math.tau/n);v.append(p)
        f=[]
        for j in range(len(profile)-1):
            for i in range(n):
                a=j*n+i;b=j*n+(i+1)%n;c=b+n;d=a+n
                f.extend([[a,b,c],[a,c,d]])
        for j in (0,len(profile)-1):
            c=center.copy().astype(float);c[axis]+=profile[j][0];idx=len(v);v.append(c)
            for i in range(n):f.append([idx,j*n+i,j*n+(i+1)%n])
        add(group,tile,v,f)
    def frustum(group,tile,lower,upper,y0,y1):
        v=[[x,y0,z] for x,z in lower]+[[x,y1,z] for x,z in upper];n=len(lower);f=[]
        for j in range(1,n-1):f.extend([[0,j+1,j],[n,n+j,n+j+1]])
        for j in range(n):k=(j+1)%n;f.extend([[j,k,n+k],[j,n+k,n+j]])
        add(group,tile,v,f)
    # Broad Leopard-style hull with a low glacis and exposed running gear.
    hull=[(.65,-3.65),(1.22,-3.85),(1.61,-3.20),(1.61,2.30),(1.31,3.75),(.67,3.45)]
    prism('chassis',0,hull,-1.27,1.27)
    box('chassis',1,[0,.73,-.10],[2.1,.34,6.35])
    for sign in (-1,1):
        x=sign*1.43
        # Continuous open track ring, not a solid slab through the wheels.
        outer=[(.65,-3.56),(.13,-3.0),(.10,2.97),(.66,3.53),(1.20,3.13),(1.22,-3.10)]
        inner=[(.66,-3.34),(.29,-2.96),(.28,2.91),(.66,3.30),(1.02,3.07),(1.04,-3.03)]
        n=len(outer);v=[]
        for xx in (x-sign*.25,x+sign*.25):
            for poly in (outer,inner):v += [[xx,y,z] for y,z in poly]
        f=[]
        for j in range(n):
            k=(j+1)%n
            for q in [(j,k,2*n+k,2*n+j),(n+j,3*n+j,3*n+k,n+k),(j,n+j,n+k,k),(2*n+j,2*n+k,3*n+k,3*n+j)]:
                f.extend([[q[0],q[1],q[2]],[q[0],q[2],q[3]]])
        add('chassis',2,v,f)
        for z in np.arange(-2.95,3.00,.24):
            box('chassis',5,[x,.115,z],[.56,.06,.11])
            box('chassis',5,[x,1.235,z],[.56,.045,.11])
        for z in (-3.35,3.35):
            for y in (.43,.65,.85):box('chassis',5,[x,y,z],[.56,.10,.09])
        for z in np.linspace(-2.60,2.60,7):
            disc('chassis',2,[x,.55,z],.445,.40,n=12)
            disc('chassis',0,[x+sign*.215,.55,z],.345,.035,n=12)
            disc('chassis',3,[x+sign*.24,.55,z],.27,.025,n=12)
            disc('chassis',1,[x+sign*.258,.55,z],.225,.022,n=12)
            disc('chassis',5,[x+sign*.278,.55,z],.09,.03,n=8)
            for a in range(5):disc('chassis',4,[x+sign*.275,.55+.15*math.cos(a*math.tau/5),z+.15*math.sin(a*math.tau/5)],.025,.02,n=4)
        for z in (-3.10,3.10):
            disc('chassis',5,[x,.78,z],.33,.40,n=12)
            disc('chassis',0,[x+sign*.22,.78,z],.245,.03,n=12)
            disc('chassis',3,[x+sign*.25,.78,z],.10,.025,n=8)
        for z in (-2.14,-.72,.72,2.14):disc('chassis',5,[x,1.03,z],.12,.25,n=8)
        # Fenders, side toolboxes and distinctive rear ventilation grille.
        box('chassis',0,[x,1.43,-.05],[.63,.13,6.90])
        # Continuous rounded mesh-covered side channel, separated by narrow clamps.
        channel=[(sign*1.20,1.47),(sign*1.20,1.68),(sign*1.30,1.78),
                 (sign*1.61,1.78),(sign*1.74,1.67),(sign*1.74,1.47)]
        prism('chassis',0,channel,-2.04,2.55,axis=2)
        for z in (-1.57,-.66,.25,1.16,2.07):
            box('chassis',12,[sign*1.752,1.61,z],[.018,.195,.84])
        for z in (-2.04,-1.12,-.20,.72,1.64,2.55):
            box('chassis',0,[sign*1.764,1.61,z],[.035,.27,.045])
            box('chassis',0,[sign*1.48,1.79,z],[.55,.025,.045])
        beam('chassis',0,[sign*1.76,1.46,-2.06],[sign*1.76,1.46,2.57],.035)
        beam('chassis',0,[sign*1.76,1.745,-2.06],[sign*1.76,1.745,2.57],.035)
        # Large rear louver housing: sloped end cap and eight narrow recessed slats.
        rear=[(1.31,-3.69),(1.31,-2.12),(1.89,-2.12),(1.89,-3.42),(1.58,-3.82)]
        prism('chassis',0,rear,min(sign*1.18,sign*1.77),max(sign*1.18,sign*1.77))
        box('chassis',2,[sign*1.779,1.60,-2.80],[.012,.48,1.24])
        for yy in [1.385+i*.057 for i in range(8)]:
            blade=[(sign*1.780,yy+.027),(sign*1.818,yy+.008),(sign*1.818,yy-.009),(sign*1.780,yy+.010)]
            prism('chassis',1,blade,-3.40,-2.20,axis=2)
        for zz in (-3.44,-2.16):box('chassis',0,[sign*1.80,1.60,zz],[.045,.52,.055])
        for yy in (1.34,1.86):box('chassis',0,[sign*1.80,yy,-2.80],[.045,.045,1.32])
        box('chassis',5,[sign*1.826,1.60,-2.80],[.018,.46,.026])
        prism('chassis',0,[(1.38,2.83),(1.38,3.70),(1.01,3.88),(.95,3.76)],x-.32,x+.32)
        box('chassis',2,[sign*.99,1.49,3.06],[.36,.26,.25])
        disc('chassis',6,[sign*.99,1.51,3.205],.10,.035,axis=2,n=8)
        beam('chassis',3,[sign*.81,1.65,3.14],[sign*1.18,1.65,3.14],.04)
        beam('chassis',5,[sign*1.23,1.62,2.42],[sign*1.23,2.14,2.42],.035)
        box('chassis',8,[sign*1.23,2.15,2.44],[.23,.18,.06])
        box('chassis',10,[sign*1.23,2.15,2.48],[.18,.12,.015])
        box('chassis',5,[sign*.85,.95,3.67],[.22,.12,.11])
    # Engine deck: broad access lid, divided fan screens, recessed vents and hinges.
    deck=[(1.59,-2.21),(1.69,-2.21),(1.69,-3.27),(1.42,-3.79),(1.32,-3.79),(1.55,-3.22)]
    prism('chassis',0,deck,-1.17,1.17)
    box('chassis',1,[0,1.706,-2.80],[2.12,.025,1.03])
    box('chassis',0,[0,1.725,-2.80],[2.04,.018,.95])
    for xx in (-.52,.52):
        box('chassis',2,[xx,1.741,-2.85],[.83,.012,.64])
        # A physical frame around each pixel perforated screen avoids a flat sticker.
        box('chassis',2,[xx,1.750,-2.85],[.76,.012,.56])
        for gx in np.linspace(xx-.35,xx+.35,9):
            beam('chassis',1,[gx,1.767,-3.12],[gx,1.767,-2.58],.012)
        for gz in np.linspace(-3.12,-2.58,7):
            beam('chassis',1,[xx-.35,1.769,gz],[xx+.35,1.769,gz],.012)
        for zz in (-3.16,-2.54):box('chassis',1,[xx,1.762,zz],[.84,.026,.035])
        for xedge in (xx-.41,xx+.41):box('chassis',1,[xedge,1.762,-2.85],[.035,.026,.65])
        beam('chassis',5,[xx,1.768,-3.13],[xx,1.768,-2.57],.023)
    for xx in (-.84,.84):
        box('chassis',5,[xx,1.753,-2.36],[.21,.05,.08])
        for zz in (-3.22,-2.39):disc('chassis',5,[xx,1.75,zz],.022,.02,axis=1,n=4)
    for xx in (-.18,.18):
        beam('chassis',3,[xx,1.77,-2.38],[xx,1.83,-2.38],.025)
    beam('chassis',3,[-.18,1.83,-2.38],[.18,1.83,-2.38],.025)
    box('chassis',1,[.48,1.57,2.44],[.87,.10,.74],.16)
    for x in (.20,.47,.74):box('chassis',10,[x,1.67,2.15],[.19,.10,.09])
    box('chassis',1,[-.59,1.54,2.6],[.80,.06,.60],.16)
    for x in (-.9,.9):
        box('chassis',8,[x,1.22,-3.76],[.31,.18,.08]);box('chassis',14,[x,1.22,-3.81],[.11,.10,.025])
        beam('chassis',5,[x,1.2,-3.84],[x,.72,-3.84],.045)
    # Longer fighting compartment, tapered front and vertical rear equipment bay.
    # Silhouette follows the user-supplied side/top/front drawings, not source mesh.
    disc('turret',1,[0,1.70,.48],1.35,.28,axis=1,n=20)
    disc('turret',5,[0,1.79,.48],1.38,.045,axis=1,n=20)
    # Side silhouette keyed to the supplied isolated-turret reference:
    # taller main box, a flat forward underside and a distinct rising rear step.
    lo=[(-.75,1.94),(.75,1.94),(1.15,1.43),(1.15,-.78),(1.15,-1.90),
        (.97,-2.28),(-.97,-2.28),(-1.15,-1.90),(-1.15,-.78),(-1.15,1.43)]
    hi=[(-.75,1.43),(.75,1.43),(1.05,1.19),(1.05,-.78),(1.05,-1.90),
        (.94,-2.28),(-.94,-2.28),(-1.05,-1.90),(-1.05,-.78),(-1.05,1.19)]
    lower_y=[1.85,1.85,1.85,1.85,2.08,2.12,2.12,2.08,1.85,1.85]
    v=[[x,y,z] for (x,z),y in zip(lo,lower_y)]+[[x,3.25,z] for x,z in hi]
    n=len(lo);faces=[]
    for i in range(1,n-1):faces.extend([[0,i+1,i],[n,n+i,n+i+1]])
    for i in range(n):j=(i+1)%n;faces.extend([[i,j,n+j],[i,n+j,n+i]])
    add('turret',0,v,faces)
    frustum('turret',0,hi,[(x*.995,z) for x,z in hi],3.25,3.285)
    # Transverse capsule roof hatch and a separate raised forward vision bank.
    # Dimensions are stylized art proportions read from the user's assembly view.
    hatch=[]
    for center,angles in ((.45,np.linspace(-math.pi/2,math.pi/2,9)),(-.45,np.linspace(math.pi/2,3*math.pi/2,9))):
        hatch += [(center+.29*math.cos(a),.05+.29*math.sin(a)) for a in angles]
    prism('turret',5,hatch,3.285,3.315,axis=1)
    inner=[(x*.95,.05+(z-.05)*.89) for x,z in hatch]
    prism('turret',1,inner,3.315,3.355,axis=1)
    prism('turret',0,[(x*.95,.05+(z-.05)*.94) for x,z in inner],3.355,3.385,axis=1)
    for x in (-.43,.43):
        box('turret',5,[x,3.35,-.26],[.17,.07,.08])
        beam('turret',1,[x-.09,3.385,-.26],[x+.09,3.385,-.26],.04)
    beam('turret',5,[-.13,3.40,.09],[-.13,3.45,.09],.025)
    beam('turret',5,[.13,3.40,.09],[.13,3.45,.09],.025)
    beam('turret',1,[-.13,3.45,.09],[.13,3.45,.09],.03)
    # Three upright, chamfered periscopes stand on individual mounting shoes.
    for x,z in ((-.57,.56),(0,.65),(.57,.56)):
        box('turret',1,[x,3.31,z],[.35,.05,.31])
        outline=[(3.32,z-.13),(3.61,z-.09),(3.65,z+.04),(3.59,z+.14),(3.32,z+.15)]
        prism('turret',0,outline,x-.115,x+.115)
        box('turret',5,[x,3.51,z+.145],[.155,.17,.025],-.10)
        for dx in (-.037,.037):box('turret',10,[x+dx,3.53,z+.162],[.057,.105,.014],-.10)
        for dx in (-.145,.145):
            beam('turret',1,[x+dx,3.34,z+.10],[x+dx,3.48,z+.06],.035)
            disc('turret',5,[x+dx,3.39,z+.10],.035,.025,axis=0,n=8)
        for xx in (x-.145,x+.145):disc('turret',5,[xx,3.34,z+.07],.022,.025,axis=1,n=6)
    disc('turret',1,[.32,3.31,-.80],.18,.035,axis=1,n=12)
    disc('turret',0,[.32,3.335,-.80],.157,.018,axis=1,n=12)
    for a in np.linspace(0,math.tau,6,endpoint=False):
        disc('turret',5,[.32+.145*math.cos(a),3.35,-.80+.145*math.sin(a)],.012,.018,axis=1,n=4)
    for sign in (-1,1):
        lid=[(sign*.69,-1.54),(sign*.97,-1.54),(sign*.97,-1.05),(sign*.69,-1.05)]
        prism('turret',1,lid,3.285,3.325,axis=1)
        prism('turret',0,[(x,-1.30+(z+1.30)*.82) for x,z in lid],3.325,3.345,axis=1)
    def smoke_tube(start,direction):
        start=np.array(start,float);direction=np.array(direction,float);direction/=np.linalg.norm(direction)
        u=np.cross(direction,[0,0,1]);u/=np.linalg.norm(u);v=np.cross(direction,u)
        rings=[(0,.066),(.23,.066),(.265,.076),(.285,.076),(.285,.047),(.205,.047)]
        verts=[start+direction*d+(u*math.cos(a)+v*math.sin(a))*r for d,r in rings for a in np.linspace(0,math.tau,10,endpoint=False)]
        faces=[]
        for j in range(len(rings)-1):
            for k in range(10):
                n=(k+1)%10;a=j*10+k;b=j*10+n;c=(j+1)*10+n;d=(j+1)*10+k
                faces.extend([[a,b,c],[a,c,d]])
        add('turret',1,verts,faces)
        # Recessed black end makes each mouth read as a real tube, not a cube.
        center=start+direction*.203
        verts=[center]+[center+(u*math.cos(a)+v*math.sin(a))*.046 for a in np.linspace(0,math.tau,10,endpoint=False)]
        add('turret',2,verts,[[0,k+1,(k+1)%10+1] for k in range(10)])
    for sign in (-1,1):
        # Four individual cups follow a fanned outboard rack, with open mouths.
        box('turret',0,[sign*1.17,1.90,.43],[.065,.09,2.40])
        for i,z in enumerate((.78,1.04,1.30,1.56)):
            xx=sign*(1.23-.045*abs(i-1.5))
            box('turret',0,[xx,2.07,z],[.27,.075,.21])
            disc('turret',5,[xx,2.12,z],.065,.06,axis=1,n=8)
            smoke_tube([xx,2.13,z],[sign*.70,.70,(i-1.5)*.20])
            if i<3:beam('turret',1,[xx,2.08,z],[sign*(1.23-.045*abs(i+1-1.5)),2.08,z+.26],.04)
        box('turret',1,[sign*.64,2.16,-2.32],[.39,.44,.14])
        box('turret',3,[sign*.64,2.16,-2.40],[.30,.32,.025])
        # Separate upright rear equipment bay with round access cap and hinges.
        rear_panel=[(2.13,-2.30),(3.25,-2.30),(3.25,-1.89),(2.92,-1.85),(2.13,-1.85)]
        prism('turret',0,rear_panel,min(sign*1.06,sign*1.105),max(sign*1.06,sign*1.105))
        disc('turret',1,[sign*1.12,3.04,-2.08],.16,.08,axis=0,n=16)
        for a in np.arange(0,math.tau,math.tau/6):
            disc('turret',5,[sign*1.169,3.04+.133*math.cos(a),-2.08+.133*math.sin(a)],.013,.014,axis=0,n=4)
        for y in (2.22,2.46,2.93):
            box('turret',1,[sign*1.13,y,-2.27],[.08,.08,.13])
        # Lower hanging box and antenna base are ahead of the upright rear bay.
        box('turret',1,[sign*1.18,2.28,-1.62],[.22,.40,.35])
        box('turret',0,[sign*1.30,2.28,-1.62],[.026,.34,.29])
        for yy in (2.15,2.40):box('turret',5,[sign*1.32,yy,-1.72],[.024,.04,.055])
        box('turret',5,[sign*1.16,2.62,-1.67],[.19,.22,.20])
        beam('turret',5,[sign*1.16,2.72,-1.67],[sign*1.17,5.10,-2.42],.018)
        # Small lower circular cover beneath the gun receiver.
        disc('turret',1,[sign*1.19,2.02,-1.02],.073,.035,axis=0,n=12)
        for z in (-.62,1.14):
            pts=[[sign*.93,3.27,z-.06],[sign*.93,3.37,z-.045],[sign*.93,3.40,z+.02],
                 [sign*.93,3.37,z+.085],[sign*.93,3.27,z+.10]]
            for a,b in zip(pts,pts[1:]):beam('turret',0,a,b,.035)
    # Front radar: rounded rear body, large coaxial side bosses and an open U cradle.
    base=[(1.85,1.80),(1.99,1.80),(2.08,2.07),(1.99,2.35),(1.86,2.27)]
    prism('track_yaw',0,base,-.72,.72)
    for sign in (-1,1):
        upright=[(1.98,1.86),(2.56,1.86),(2.65,2.05),(2.36,2.22),(1.99,2.20)]
        prism('track_yaw',0,upright,min(sign*.50,sign*.65),max(sign*.50,sign*.65))
        # Closed, shallow convex disks around the side elevation shaft.
        lathe('track_yaw',5,[sign*.57,2.48,2.04],[(sign*0,.35),(sign*.11,.37),(sign*.18,.31),(sign*.205,.18),(sign*.21,0)],0,16)
        lathe('track_yaw',1,[sign*.57,2.48,2.04],[(sign*.105,.378),(sign*.135,.378)],0,16)
        for ang in (math.pi/4,3*math.pi/4,5*math.pi/4,7*math.pi/4):
            disc('track_yaw',1,[sign*.787,2.48+.26*math.sin(ang),2.04+.26*math.cos(ang)],.016,.012,axis=0,n=4)
    # Ball-shaped housing sits behind the round forward radome, visible in side view.
    lathe('tracking_radar',5,[0,2.48,2.06],[(-.34,.10),(-.28,.28),(-.14,.43),(.02,.47),(.18,.41),(.29,.27)],2,16)
    lathe('tracking_radar',10,[0,2.48,2.30],[(-.03,.52),(.025,.585),(.10,.57),(.18,.48),(.23,.29),(.245,0)],2,20)
    lathe('tracking_radar',5,[0,2.48,2.30],[(-.035,.595),(.025,.595)],2,20)
    for ang in np.arange(0,math.tau,math.tau/8):
        disc('tracking_radar',1,[.555*math.cos(ang),2.48+.555*math.sin(ang),2.333],.014,.014,axis=2,n=4)
    # Optical box above the bracket, with two differently sized apertures.
    rear_base_start=len(parts)
    # Rear pedestal, folding hinge and rotating fork support.
    box('turret',1,[0,2.66,-2.24],[.63,.77,.31])
    for y in (2.39,2.53,2.67):box('turret',3,[0,y,-2.41],[.42,.045,.03])
    disc('turret',5,[0,3.06,-2.05],.22,.58,axis=0,n=12)
    for item in parts[rear_base_start:]:item['vertices'][:,1]+=.22
    for x in (-.17,.17):
        chain=[(3.06,-2.05),(3.29,-2.27),(3.49,-2.25),(3.56,-2.12)]
        for (y,z),(yy,zz) in zip(chain,chain[1:]):beam('search_arm',0,[x,y,z],[x,yy,zz],.10)
    disc('search_arm',1,[0,3.55,-2.12],.20,.13,axis=1,n=12)
    for x in (-.22,.22):
        beam('search_radar',0,[x*.65,3.57,-2.12],[x,3.85,-2.38],.09)
    # A continuous double-curved rounded rectangular dish, instead of horizontal strips.
    rows=[(-1,.82),(-.90,.96),(-.60,1),(-.25,1),(.25,1),(.60,1),(.90,.96),(1,.82)]
    v=[];cols=11
    for back in (False,True):
        for t,width in rows:
            for u in np.linspace(-1,1,cols):
                xx=u*.94*width;yy=4.20+t*.47
                zz=-2.36+.17*(xx/.94)**2+.10*t*t-(.065 if back else 0)
                v.append([xx,yy,zz])
    layer=len(rows)*cols;front=[];rear=[];edge=[]
    for row in range(len(rows)-1):
        for col in range(cols-1):
            a=row*cols+col;b=a+1;c=b+cols;d=a+cols
            front.extend([[a,b,c],[a,c,d]])
            rear.extend([[a+layer,c+layer,b+layer],[a+layer,d+layer,c+layer]])
    boundary=list(range(cols))+[r*cols+cols-1 for r in range(1,len(rows))]+list(range(layer-2,layer-cols-1,-1))+[r*cols for r in range(len(rows)-2,0,-1)]
    for a,b in zip(boundary,boundary[1:]+boundary[:1]):edge.extend([[a,a+layer,b+layer],[a,b+layer,b]])
    add('search_radar',10,v,front);add('search_radar',5,v,rear+edge)
    # Back ribs and top locator; segmented geometry remains deliberate pixel styling.
    for xx in (-.58,0,.58):
        pts=[[xx,4.20+t*.47,-2.36+.17*(xx/.94)**2+.10*t*t-.082] for t in (-.85,-.4,0,.4,.85)]
        for a,b in zip(pts,pts[1:]):beam('search_radar',1,a,b,.027)
    beam('search_radar',5,[0,4.67,-2.26],[0,4.84,-2.26],.025)
    disc('search_radar',5,[0,4.72,-2.26],.07,.02,axis=1,n=8)
    # Rounded U-shaped feed pipe, attached to the same rotating radar assembly.
    path=[(3.57,-2.09),(3.57,-1.94),(3.60,-1.78),(3.69,-1.64),(3.83,-1.57),(3.98,-1.57)]
    verts=[];n=8
    for i,(yy,zz) in enumerate(path):
        a=np.array(path[max(0,i-1)]);b=np.array(path[min(len(path)-1,i+1)]);dy,dz=b-a
        length=math.hypot(dy,dz);ny,nz=-dz/length,dy/length
        for k in range(n):
            angle=k*math.tau/n;verts.append([.072*math.cos(angle),yy+.072*math.sin(angle)*ny,zz+.072*math.sin(angle)*nz])
    faces=[]
    for i in range(len(path)-1):
        for k in range(n):a=i*n+k;b=i*n+(k+1)%n;c=b+n;d=a+n;faces.extend([[a,b,c],[a,c,d]])
    add('search_radar',5,verts,faces)
    box('search_radar',1,[0,4.06,-1.57],[.34,.25,.16])
    box('search_radar',5,[0,4.06,-1.665],[.28,.18,.035])
    for xx in (-.12,.12):
        for yy in (3.98,4.14):disc('search_radar',3,[xx,yy,-1.468],.014,.014,axis=2,n=4)
    # Rebuilt gun arms: broad rear receiver, stepped shoulder, narrow front sleeve.
    # All dimensions below describe stylized art surfaces, not mechanical internals.
    def tube(group,tile,x,y,z0,z1,outer,inner,n=12):
        v=[]
        for z,r in ((z0,outer),(z1,outer),(z0,inner),(z1,inner)):
            v += [[x+r*math.cos(i*math.tau/n),y+r*math.sin(i*math.tau/n),z] for i in range(n)]
        f=[]
        for i in range(n):
            j=(i+1)%n
            for q in ((i,j,n+j,n+i),(2*n+i,3*n+i,3*n+j,2*n+j),(i,2*n+i,2*n+j,j),(n+i,n+j,3*n+j,3*n+i)):
                f.extend([[q[0],q[1],q[2]],[q[0],q[2],q[3]]])
        add(group,tile,v,f)
    for side,sign in [('left',-1),('right',1)]:
        x=sign*1.36;g='gun_'+side;b='barrel_'+side
        # Fixed support and coaxial rotating hub; no floating shoulder plates.
        disc('turret',2,[sign*1.21,2.74,-.60],.44,.16,axis=0,n=16)
        disc(g,5,[sign*1.31,2.64,-.60],.40,.16,axis=0,n=16)
        disc(g,1,[sign*1.40,2.64,-.60],.33,.07,axis=0,n=12)
        shield=[(2.74,-.60)]+[(2.74+.67*math.sin(a),-.60+.67*math.cos(a)) for a in np.linspace(math.pi,2*math.pi,15)]
        prism('turret',8,shield,min(sign*1.17,sign*1.28),max(sign*1.17,sign*1.28))
        arc=[[sign*1.29,2.74+.67*math.sin(a),-.60+.67*math.cos(a)] for a in np.linspace(math.pi,2*math.pi,15)]
        for arc_a,arc_b in zip(arc,arc[1:]):beam('turret',1,arc_a,arc_b,.025)
        # Short angular receiver: deep rear box, raised roof cover, abrupt front neck.
        sections=[(-1.34,.10,.25,2.65,.29),(-1.12,.12,.33,2.64,.38),
                  (-.40,.12,.33,2.64,.38),(.10,.08,.27,2.65,.27),
                  (.50,.015,.17,2.64,.16),(.72,0,.145,2.64,.14)]
        ring=[(-.64,-1),(.64,-1),(1,-.64),(1,.64),(.64,1),(-.64,1),(-1,.64),(-1,-.64)]
        vertices=[]
        for z,offset,w,cy,h in sections:
            vertices += [[x+sign*(offset+u*w),cy+vv*h,z] for u,vv in ring]
        faces=[]
        for k in range(len(sections)-1):
            for i in range(8):
                j=(i+1)%8;a0=k*8+i;a1=k*8+j;b0=(k+1)*8+i;b1=(k+1)*8+j
                faces.extend([[a0,a1,b1],[a0,b1,b0]])
        for start in (0,(len(sections)-1)*8):
            for i in range(1,7):faces.append([start,start+i,start+i+1])
        add(g,0,vertices,faces)
        # Separate peaked upper housing, with sloped front and lid lip.
        roof=[(3.015,-1.13),(3.23,-.98),(3.23,-.64),(3.035,-.30)]
        prism(g,1,roof,min(sign*1.30,sign*1.72),max(sign*1.30,sign*1.72))
        roof_inset=[(3.045,-1.08),(3.245,-.96),(3.245,-.65),(3.06,-.36)]
        prism(g,0,roof_inset,min(sign*1.33,sign*1.69),max(sign*1.33,sign*1.69))
        # Outer service cover follows the rear bevel instead of a huge rectangular door.
        plate=[(2.48,-1.09),(2.86,-1.09),(2.91,-.73),(2.82,-.39),(2.47,-.39)]
        prism(g,1,plate,min(sign*1.812,sign*1.832),max(sign*1.812,sign*1.832))
        prism(g,0,[(2.65+(y-2.65)*.88,-.74+(z+.74)*.87) for y,z in plate],min(sign*1.834,sign*1.846),max(sign*1.834,sign*1.846))
        for y in (2.52,2.78):box(g,5,[sign*1.855,y,-1.02],[.035,.07,.10])
        box(g,5,[sign*1.86,2.62,-.49],[.04,.05,.13])
        beam(g,1,[sign*1.88,2.62,-.55],[sign*1.88,2.62,-.43],.025)
        # Small angled inspection window on the forward outer facet.
        window=[(2.60,-.20),(2.80,-.20),(2.79,.10),(2.62,.10)]
        prism(g,5,window,min(sign*1.717,sign*1.738),max(sign*1.717,sign*1.738))
        for yy,zz in ((2.53,-.96),(2.83,-.96),(2.51,-.48),(2.78,-.48)):
            disc(g,5,[sign*1.855,yy,zz],.016,.015,axis=0,n=6)
        # Outward/downward case outlet is attached to the moving arm.
        box(g,2,[sign*1.73,2.30,-.80],[.025,.12,.25])
        box(g,1,[sign*1.75,2.24,-.80],[.11,.035,.29])
        # Fixed front neck wraps a sliding barrel; recoil never opens a gap.
        tube(g,5,x,2.64,.60,.83,.142,.103)
        tube(g,3,x,2.64,.77,.85,.15,.103)
        lathe(b,5,[x,2.64,0],[(.50,.098),(1.46,.098),(1.62,.078),(3.58,.064),(4.40,.055)],2,12)
        for z in (1.60,2.65,3.57,4.28):tube(b,1,x,2.64,z,z+.045,.091,.062)
        for angle in np.arange(0,math.tau,math.tau/6):
            xx=.076*math.cos(angle);yy=.076*math.sin(angle)
            beam(b,8,[x+xx,2.64+yy,1.62],[x+xx,2.64+yy,3.55],.018)
        # Open cage muzzle with actual aperture and a dark recess behind it.
        for z in (4.42,4.72):tube(b,5,x,2.64,z,z+.04,.111,.072)
        for angle in np.arange(0,math.tau,math.tau/4):
            xx=.094*math.cos(angle);yy=.094*math.sin(angle)
            beam(b,1,[x+xx,2.64+yy,4.42],[x+xx,2.64+yy,4.76],.027)
        tube(b,2,x,2.64,4.34,4.43,.060,.042)
    # Visible spent casings are their own transform groups, world-anchored in clips.
    for side in ('left','right'):
        for i in range(18):
            g=f'case_{side}_{i}';pivots[g]=np.zeros(3);parent[g]='chassis'
            lathe(g,6,[0,0,0],[(-.065,.023),(.065,.023),(.08,.017)],2,6)
            lathe(g,7,[0,0,0],[(-.07,.027),(-.055,.027)],2,6)
    for item in parts:
        group=item['group']
        if group.startswith(('gun_','barrel_','muzzle_')):item['vertices'][:,1]+=.10
        elif group in ('track_yaw','tracking_radar'):item['vertices'][:,1]+=.22
        elif group in ('search_arm','search_radar'):
            item['vertices'][:,1]=3.28+(item['vertices'][:,1]-3.06)*.90
            item['vertices'][:,0]*=.80
    for name in pivots:
        if name.startswith(('gun_','barrel_','muzzle_')):pivots[name][1]+=.10
        elif name in ('track_yaw','tracking_radar'):pivots[name][1]+=.22
        elif name in ('search_arm','search_radar'):
            pivots[name][1]=3.28+(pivots[name][1]-3.06)*.90
            pivots[name][0]*=.80
    # Give the larger side bosses room to yaw clear of the sloping turret face.
    for item in parts:
        if item['group'] in ('track_yaw','tracking_radar'):item['vertices'][:,2]+=.12
    for name in ('track_yaw','tracking_radar'):pivots[name][2]+=.12
    prism('turret',0,[(1.85,1.94),(2.18,1.80),(2.20,2.49),(2.08,2.49)],-.72,.72)
    return parts,pivots,parent
