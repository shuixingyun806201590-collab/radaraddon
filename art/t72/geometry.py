"""Original T-72M1 game-art geometry; photographic references only."""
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
    pivots={k:np.array(v,float) for k,v in {
        'chassis':[0,0,0],'turret':[0,1.65,.20],'gun':[0,2.18,1.30],
        'barrel':[0,2.18,1.30],'muzzle':[0,2.18,6.40],
        'commander_hatch':[.59,2.79,-.65],'loader_hatch':[-.59,2.55,-.49],
        'mg_yaw':[.72,2.79,-.46],'mg_pitch':[.72,3.05,-.40]}.items()}
    parent={'chassis':None,'turret':'chassis','gun':'turret','barrel':'gun','muzzle':'barrel',
            'commander_hatch':'turret','loader_hatch':'turret','mg_yaw':'turret','mg_pitch':'mg_yaw'}
    # Low wedge hull and separate rubber-sided running gear.
    prism('chassis',0,[(.54,-3.22),(1.40,-3.25),(1.53,-2.95),(1.53,1.85),(1.04,3.40),(.54,3.12)],-1.20,1.20)
    box('chassis',1,[0,.63,0],[2.13,.28,5.9])
    for sign in (-1,1):
        x=sign*1.43
        outer=[(.72,-3.25),(.17,-2.75),(.12,2.70),(.64,3.20),(1.20,2.78),(1.21,-2.78)]
        inner=[(.72,-3.03),(.31,-2.71),(.29,2.65),(.65,2.98),(1.03,2.74),(1.03,-2.75)]
        n=len(outer);verts=[]
        for xx in (x-.28,x+.28):
            for poly in (outer,inner):verts += [[xx,y,z] for y,z in poly]
        faces=[]
        for j in range(n):
            k=(j+1)%n
            for q in ((j,k,2*n+k,2*n+j),(n+j,3*n+j,3*n+k,n+k),(j,n+j,n+k,k),(2*n+j,2*n+k,3*n+k,3*n+j)):
                faces.extend([[q[0],q[1],q[2]],[q[0],q[2],q[3]]])
        add('chassis',2,verts,faces)
        # Individual shoes follow the whole polygon loop, not disconnected steps.
        perimeter=np.array(outer,float)
        for a,b in zip(perimeter,np.roll(perimeter,-1,axis=0)):
            delta=b-a;length=np.linalg.norm(delta)
            for q in np.arange(0,length,.205):
                y,z=a+delta*(q+.04)/length
                angle=-math.atan2(delta[0],delta[1])
                box('chassis',5,[x,y,z],[.61,.052,.12],angle)
                box('chassis',8,[x,y+.018,z],[.35,.06,.07],angle)
        for z in (-2.35,-1.41,-.47,.47,1.41,2.35):
            disc('chassis',2,[x,.66,z],.49,.43,n=16)
            disc('chassis',0,[x+sign*.23,.66,z],.403,.045,n=16)
            disc('chassis',1,[x+sign*.257,.66,z],.335,.025,n=16)
            disc('chassis',0,[x+sign*.275,.66,z],.26,.028,n=12)
            disc('chassis',5,[x+sign*.30,.66,z],.105,.07,n=10)
            for a in np.linspace(0,math.tau,6,endpoint=False):
                yy=.66+.19*math.cos(a);zz=z+.19*math.sin(a)
                disc('chassis',5,[x+sign*.30,yy,zz],.026,.018,n=6)
                beam('chassis',3,[x+sign*.29,.66+.13*math.cos(a),z+.13*math.sin(a)],[x+sign*.29,.66+.29*math.cos(a),z+.29*math.sin(a)],.04)
        for z in (-2.96,2.96):
            disc('chassis',5,[x,.82,z],.33,.42,n=12)
            disc('chassis',0,[x+sign*.24,.82,z],.24,.04,n=12)
            disc('chassis',3,[x+sign*.27,.82,z],.09,.03,n=8)
        # Narrow top fender and five separated flexible skirt sections.
        box('chassis',0,[x,1.43,-.15],[.66,.09,6.05])
        for z in (-2.45,-1.35,-.25,.85,1.95):
            prism('chassis',2,[(.91,z-.49),(1.38,z-.49),(1.38,z+.49),(.90,z+.49)],min(sign*1.73,sign*1.77),max(sign*1.73,sign*1.77))
            beam('chassis',1,[sign*1.79,1.35,z-.42],[sign*1.79,1.35,z+.42],.045)
            for zz in (z-.38,z+.38):disc('chassis',5,[sign*1.80,1.30,zz],.018,.02,n=4)
        prism('chassis',0,[(1.43,2.52),(1.38,2.96),(1.12,3.37),(.98,3.40),(1.00,3.27),(1.28,2.91),(1.36,2.52)],min(sign*1.15,sign*1.76),max(sign*1.15,sign*1.76))
        # Fender storage tanks and boxes, latches and carry handles.
        for z,length in ((-2.2,1.12),(-.85,1.12),(.50,1.02)):
            box('chassis',0,[x,1.57,z],[.56,.23,length])
            box('chassis',1,[x,1.69,z],[.56,.025,length])
            for dz in (-length*.35,length*.35):
                beam('chassis',5,[x-.20,1.72,z+dz],[x+.20,1.72,z+dz],.025)
                box('chassis',5,[sign*1.73,1.59,z+dz],[.03,.07,.06])
    # Driver hatch and V splash rail on the front glacis.
    box('chassis',1,[0,1.54,1.85],[.68,.07,.49],-.27)
    box('chassis',0,[0,1.58,1.82],[.56,.055,.40],-.27)
    box('chassis',5,[0,1.61,1.54],[.34,.11,.14])
    box('chassis',10,[0,1.63,1.625],[.27,.055,.018])
    for sign in (-1,1):
        beam('chassis',1,[0,1.27,2.67],[sign*1.10,1.43,2.12],.065)
        disc('chassis',5,[sign*.99,1.27,2.90],.13,.09,axis=2,n=12)
        disc('chassis',11,[sign*.99,1.27,2.956],.102,.018,axis=2,n=12)
        for xx in (sign*.81,sign*1.16):beam('chassis',5,[xx,1.18,2.91],[xx,1.48,2.91],.025)
        beam('chassis',5,[sign*.81,1.48,2.91],[sign*1.16,1.48,2.91],.025)
        beam('chassis',5,[sign*.73,.89,3.32],[sign*.73,1.04,3.38],.065)
        disc('chassis',5,[sign*.73,.89,3.34],.09,.06,axis=2,n=8)
    # Engine deck grille, rear drums, tow log and separate rear supports.
    for x in (-.62,.62):
        box('chassis',1,[x,1.56,-2.28],[1.04,.06,1.10])
        box('chassis',2,[x,1.60,-2.28],[.92,.025,.99])
        for z in np.arange(-2.73,-1.83,.10):box('chassis',0,[x,1.63,z],[.89,.045,.035])
    for sign in (-1,1):
        x=sign*.75
        lathe('chassis',0,[x,1.48,-3.56],[(-.59,.30),(-.54,.34),(.54,.34),(.59,.30)],axis=0,n=16)
        for xx in (x-.40,x+.40):
            lathe('chassis',5,[xx,1.48,-3.56],[(-.026,.346),(.026,.346)],axis=0,n=16)
            beam('chassis',5,[xx,1.12,-3.12],[xx,1.12,-3.65],.06)
        disc('chassis',1,[x+sign*.60,1.48,-3.56],.26,.025,axis=0,n=16)
        disc('chassis',5,[x,1.81,-3.56],.055,.028,axis=1,n=8)
    lathe('chassis',7,[0,.85,-3.42],[(-1.27,.13),(1.27,.13)],axis=0,n=10)
    for x in (-.84,.84):lathe('chassis',5,[x,.85,-3.42],[(-.035,.145),(.035,.145)],axis=0,n=10)
    # Fixed roof collar overlaps the deck and meets the rotating bearing.
    # It remains part of the hull while the upper turret traverses.
    lathe('chassis',0,[0,0,.106],[(1.50,1.19),(1.545,1.19),(1.59,1.13)],axis=1,n=24)
    # Continuous convex cast forehead; the mantlet sits outside the casting.
    # Do not cut a V-shaped recess through the shell's height contours.
    base=[(0,1.79),(.39,1.76),(.78,1.65),(1.17,1.47),(1.45,1.08),(1.61,.60),
          (1.58,.03),(1.36,-.62),(1.02,-1.10),(.58,-1.31),(0,-1.35),
          (-.61,-1.34),(-1.08,-1.10),(-1.42,-.60),(-1.63,.07),(-1.62,.64),
          (-1.45,1.10),(-1.17,1.48),(-.78,1.65),(-.39,1.76)]
    shoulder=[(0,1.66),(.38,1.63),(.73,1.53),(1.09,1.38),(1.36,1.03),(1.50,.55),
              (1.47,.01),(1.25,-.59),(.94,-1.00),(.54,-1.20),(0,-1.23),
              (-.56,-1.22),(-.99,-1.01),(-1.31,-.57),(-1.52,.05),(-1.51,.59),
              (-1.36,1.05),(-1.10,1.39),(-.73,1.53),(-.38,1.63)]
    # The upper forehead rolls inward with height, never inward in plan view.
    roof=[(0,1.14),(.31,1.12),(.61,1.03),(.88,.85),(1.05,.58),(1.10,.22),
          (1.07,-.16),(.94,-.57),(.71,-.86),(.40,-1.00),(0,-1.03),
          (-.42,-1.01),(-.77,-.88),(-1.01,-.57),(-1.14,-.14),(-1.15,.23),
          (-1.09,.60),(-.91,.88),(-.63,1.03),(-.32,1.12)]
    for outline in (base,shoulder,roof):
        front=np.array([outline[i] for i in (-3,-2,-1,0,1,2,3)])
        slopes=np.diff(front[:,1])/np.diff(front[:,0])
        assert np.all(np.diff(slopes)<1e-8), "Turret forehead must be convex"
    n=len(base);vertices=[]
    blend=lambda t:[(x*(1-t)+xx*t,z*(1-t)+zz*t) for (x,z),(xx,zz) in zip(shoulder,roof)]
    contours=[[(x*.96,z*.98) for x,z in base],base,shoulder,blend(.25),blend(.70),roof]
    for k,contour in enumerate(contours):
        for j,(x,z) in enumerate(contour):
            if k==0:y=1.65
            elif k==1:y=1.79
            elif k==2:y=2.16-.12*max(0,z)/1.65
            elif k==3:y=2.37-.16*max(0,z)/1.4
            elif k==4:y=2.49-.14*max(0,z)
            else:y=2.52-.12*max(0,z)
            vertices.append([x,y,z])
    faces=[]
    for k in range(len(contours)-1):
        for j in range(n):
            aa=k*n+j;bb=k*n+(j+1)%n;cc=bb+n;dd=aa+n
            faces.extend([[aa,bb,cc],[aa,cc,dd]])
    center=len(vertices);vertices.append([0,2.54,-.05]);last=(len(contours)-1)*n
    for j in range(n):faces.append([center,last+j,last+(j+1)%n])
    add('turret',13,vertices,faces)
    # Low cast lip follows the actual footprint; not a circular skirt.
    for j,(x,z) in enumerate(base):
        xx,zz=base[(j+1)%n]
        beam('turret',0,[x*.974,1.708,z*.988],[xx*.974,1.708,zz*.988],.032)
    disc('turret',1,[0,1.63,.10],1.23,.11,axis=1,n=24)
    roof_details_start=len(parts)
    # Restrained cast weld bead at rear and lifting loops.
    for sign in (-1,1):
        for z,x,y in ((.76,1.25,2.36),(-.88,.92,2.39)):
            xx=sign*x
            for zz in (z-.06,z+.06):beam('turret',1,[xx,y,zz],[xx,y+.10,zz],.025)
            beam('turret',1,[xx,y+.10,z-.06],[xx,y+.10,z+.06],.03)
        chain=[[sign*1.48,1.98,.33],[sign*1.42,1.98,-.18],[sign*1.25,1.98,-.65]]
        for aa,bb in zip(chain,chain[1:]):beam('turret',5,aa,bb,.03)
        for aa in chain:beam('turret',5,aa,[aa[0]*.94,aa[1],aa[2]],.025)
    # Broad D-shaped left hatch, raised right commander cupola; different silhouettes.
    left=-.59;right=.59
    hatchpoly=[(left+.43*math.cos(a),-.23+.43*math.sin(a)) for a in np.linspace(-.15,math.pi+.15,13)]
    hatchpoly += [(left-.39,-.49),(left+.39,-.49)]
    prism('turret',5,hatchpoly,2.515,2.555,axis=1)
    prism('loader_hatch',0,[(left+(x-left)*.93,-.23+(z+.23)*.93) for x,z in hatchpoly],2.555,2.595,axis=1)
    # Broad shallow stamped lid, with inset rim rather than a second lid on top.
    prism('loader_hatch',3,[(left+(x-left)*.79,-.23+(z+.23)*.79) for x,z in hatchpoly],2.595,2.607,axis=1)
    disc('loader_hatch',0,[left-.15,2.618,-.25],.095,.018,axis=1,n=10)
    for dx in (-.23,.23):box('turret',5,[left+dx,2.57,-.49],[.13,.08,.10])
    beam('loader_hatch',5,[left-.10,2.63,-.18],[left+.10,2.63,-.18],.028)
    lathe('turret',0,[right,0,-.29],[(2.51,.49),(2.61,.46),(2.74,.42),(2.77,.42)],axis=1,n=16)
    disc('commander_hatch',5,[right,2.79,-.29],.415,.035,axis=1,n=16)
    disc('commander_hatch',0,[right,2.815,-.29],.375,.025,axis=1,n=16)
    for dx in (-.23,.23):box('turret',5,[right+dx,2.79,-.65],[.13,.08,.10])
    for a in np.linspace(.15,math.pi-.15,5):
        xx=right+.44*math.cos(a);zz=-.29+.44*math.sin(a)
        box('turret',5,[xx,2.72,zz],[.14,.10,.12])
        box('turret',10,[xx,2.776,zz],[.10,.016,.075])
    for dx in (-.12,.12):beam('commander_hatch',5,[right+dx,2.83,-.27],[right+dx,2.90,-.27],.024)
    beam('commander_hatch',5,[right-.12,2.90,-.27],[right+.12,2.90,-.27],.027)
    # Recessed roof fasteners and raised hatch seals are discrete, not coplanar.
    for a in np.linspace(0,math.tau,10,endpoint=False):
        disc('commander_hatch',5,[right+.34*math.cos(a),2.835,-.29+.34*math.sin(a)],.014,.012,axis=1,n=6)
    # Small rear round service cover and asymmetric low optical housings.
    disc('turret',1,[.04,2.53,-.90],.22,.025,axis=1,n=12)
    disc('turret',0,[.04,2.551,-.90],.195,.018,axis=1,n=12)
    for x,z,w,h in ((-.59,.62,.38,.17),(.57,.51,.25,.125)):
        prism('turret',0,[(2.52,z-.20),(2.52+h,z-.14),(2.52+h,z+.07),(2.55,z+.16)],x-w/2,x+w/2)
        box('turret',5,[x,2.54+h*.55,z+.135],[w*.82,h*.65,.026])
        box('turret',10,[x,2.54+h*.55,z+.153],[w*.64,h*.36,.014])
        beam('turret',3,[x-w*.46,2.53+h,z+.08],[x+w*.46,2.53+h,z+.08],.025)
        box('turret',1,[x,2.55,z-.28],[w,.035,.15])
        for dx in (-w*.36,w*.36):disc('turret',5,[x+dx,2.575,z-.28],.017,.018,axis=1,n=6)
    # Low angular sight blister and protective wire loop behind the main sight.
    prism('turret',0,[(2.53,.08),(2.67,.13),(2.67,.31),(2.53,.37)],-.93,-.72)
    for xx in (-.95,-.70):beam('turret',5,[xx,2.54,.13],[xx,2.72,.13],.022)
    beam('turret',5,[-.95,2.72,.13],[-.70,2.72,.13],.022)
    for x,z,r in ((.05,.38,.10),(-.19,-.67,.075),(.98,-.54,.065)):
        disc('turret',1,[x,2.545,z],r,.018,axis=1,n=10)
        disc('turret',0,[x,2.56,z],r*.78,.015,axis=1,n=10)
    # Cast-in bosses and tied cable clips interrupt the empty shoulder.
    for sign in (-1,1):
        for z,x,y in ((.48,1.21,2.41),(-.33,1.15,2.43)):
            disc('turret',0,[sign*x,y,z],.055,.028,axis=1,n=8)
            box('turret',5,[sign*x,y+.025,z],[.055,.025,.025])
    roof_layout_end=len(parts)
    # Sight adjacent to the gun and independently bracketed infrared searchlight.
    box('turret',0,[-.38,2.40,1.00],[.24,.13,.27])
    box('turret',10,[-.38,2.43,1.143],[.15,.06,.02])
    lathe('turret',0,[-.65,2.12,1.82],[(-.13,.245),(.04,.28),(.12,.28)],axis=2,n=16)
    disc('turret',5,[-.65,2.12,1.96],.255,.035,axis=2,n=16)
    disc('turret',10,[-.65,2.12,1.982],.223,.012,axis=2,n=16)
    for dx in (-.17,.17):
        beam('turret',5,[-.65+dx,1.82,1.67],[-.65+dx,1.92,1.86],.055)
        disc('turret',1,[-.65+dx,2.12,1.84],.065,.04,axis=0,n=8)
    beam('turret',5,[-.89,2.37,1.75],[-.47,2.37,1.75],.025)
    # Lower forward roof equipment onto the new sloping casting. A rigid offset
    # per attachment keeps optical housings intact rather than bending them.
    for item in parts[roof_details_start:]:
        if item['group']=='turret':
            mid=item['vertices'].mean(axis=0)
            if mid[1]>2.45 and mid[2]>.0:
                item['vertices'][:,1]-=.12*min(mid[2],1.0)
    rear_equipment_start=len(parts)
    # Asymmetric equipment layout: long rear bin, one side bin, diagonal snorkel.
    box('turret',0,[.19,1.99,-1.43],[1.46,.43,.42])
    box('turret',1,[.19,2.22,-1.43],[1.51,.04,.46])
    for x in (-.39,.19,.77):
        box('turret',5,[x,2.00,-1.653],[.06,.13,.025])
        beam('turret',1,[x,2.08,-1.674],[x,2.16,-1.674],.023)
    for y in (1.91,2.07):beam('turret',1,[-.48,y,-1.67],[.85,y,-1.67],.026)
    box('turret',0,[1.38,2.03,-.77],[.37,.44,.86])
    box('turret',1,[1.38,2.27,-.77],[.40,.04,.90])
    for z in (-1.05,-.48):box('turret',5,[1.581,2.05,z],[.025,.10,.065])
    snorkel_start=len(parts)
    lathe('turret',0,[-1.33,2.08,0],[(-1.12,.115),(.22,.115)],axis=2,n=12)
    for z in (-.91,.03):
        lathe('turret',5,[-1.33,2.08,0],[(z-.025,.128),(z+.025,.128)],axis=2,n=12)
        beam('turret',5,[-1.24,1.98,z],[-1.33,1.98,z],.04)
    # Side tube runs diagonally along the rear shoulder in the supplied plan view.
    center=np.array([-1.33,2.08,-.45]);angle=-.40;c=math.cos(angle);ss=math.sin(angle)
    rot=np.array([[c,0,ss],[0,1,0],[-ss,0,c]])
    for item in parts[snorkel_start:]:item['vertices']=(item['vertices']-center)@rot.T+center
    disc('turret',5,[.85,2.47,-.87],.065,.13,axis=1,n=8)
    beam('turret',5,[.85,2.53,-.87],[.89,4.13,-.94],.015)
    rear_equipment_end=len(parts)
    # Two rigid smoke-launcher banks, each on one backed mounting panel.
    def cup(center,direction,r=.075,length=.32,tile=1):
        center=np.array(center,float);direction=np.array(direction,float);direction/=np.linalg.norm(direction)
        u=np.cross(direction,[0,1,0]);u/=np.linalg.norm(u);v=np.cross(direction,u)
        verts=[];n=10
        for d,rr in ((0,r),(length,r),(length,r*.68),(length-.07,r*.68)):
            verts += [center+direction*d+(u*math.cos(a)+v*math.sin(a))*rr for a in np.linspace(0,math.tau,n,endpoint=False)]
        faces=[]
        for j in range(3):
            for k in range(n):a=j*n+k;b=j*n+(k+1)%n;c=b+n;d=a+n;faces.extend([[a,b,c],[a,c,d]])
        add('turret',tile,verts,faces)
    for sign,count in ((-1,7),(1,5)):
        tangent=np.array([sign*.75,0,-.66]);tangent/=np.linalg.norm(tangent)
        normal=np.array([sign*.66,0,.75]);normal/=np.linalg.norm(normal)
        center=np.array([sign*1.36,1.98,1.27])
        axis=np.array([sign*.16,.72,.68]);axis/=np.linalg.norm(axis)
        pitch=.18;span=(count-1)*pitch
        a=center-tangent*(span/2+.10);b=center+tangent*(span/2+.10)
        beam('turret',0,a,b,.065,.23)
        # Continuous lower flange, two stand-offs, and evenly pitched sockets.
        beam('turret',1,a+[0,-.11,0],b+[0,-.11,0],.08,.035)
        for offset in (-span*.40,span*.40):
            p=center+tangent*offset
            beam('turret',5,p-normal*.24,p-normal*.02,.085,.10)
        for i in range(count):
            socket=center+tangent*((i-(count-1)/2)*pitch)+normal*.055
            cup(socket,axis,r=.066,length=.31,tile=0)
            cup(socket+axis*.035,axis,r=.079,length=.045,tile=5)
            beam('turret',5,socket-normal*.075,socket,.06,.08)
    # Rectangular gathered canvas boot: broad attachment, irregular folds,
    # tapering only at the barrel collar rather than a conical metal nut.
    mantlet_start=len(parts)
    box('gun',1,[0,2.14,1.22],[.65,.43,.24])
    outlines=[(1.23,.42,.285),(1.32,.435,.30),(1.43,.40,.28),
              (1.55,.35,.255),(1.66,.245,.20),(1.76,.175,.168)]
    ring=[(-1,-.65),(-.67,-1),(-.28,-1),(.28,-1),(.67,-1),(1,-.65),
          (1,.10),(1,.65),(.67,1),(.24,1),(-.24,1),(-.67,1),(-1,.65),(-1,.10)]
    nr=len(ring)
    vv=[]
    for k,(z,w,h) in enumerate(outlines):
        for j,(xx,yy) in enumerate(ring):
            fold=(.025 if (j+k)%3==0 else -.012)*math.sin(math.pi*k/(len(outlines)-1))
            vv.append([xx*(w+fold),2.18+yy*(h+fold)-(.035 if k in (2,3) and yy<0 else 0),z])
    ff=[]
    for k in range(len(outlines)-1):
        for j in range(nr):aa=k*nr+j;bb=k*nr+(j+1)%nr;cc=bb+nr;dd=aa+nr;ff.extend([[aa,bb,cc],[aa,cc,dd]])
    add('gun',8,vv,ff)
    for sign in (-1,1):
        beam('gun',1,[sign*.37,2.42,1.25],[sign*.31,2.41,1.48],.012)
        beam('gun',1,[sign*.31,2.41,1.48],[sign*.12,2.32,1.74],.012)
        beam('gun',1,[sign*.40,2.01,1.29],[sign*.17,2.04,1.74],.011)
    for xx in (-.26,0,.26):
        box('gun',5,[xx,2.475,1.245],[.04,.018,.055])
    lathe('gun',1,[0,2.18,0],[(1.75,.178),(1.82,.178)],axis=2,n=12)
    # Move the boot onto the new convex surface, preserving its rigid gun pivot.
    for item in parts[mantlet_start:]:item['vertices'][:,2]+=.23
    lathe('barrel',5,[0,2.18,0],[(1.52,.125),(2.05,.125),(2.12,.104),(3.01,.104),(3.07,.165),(3.46,.165),(3.53,.105),(5.99,.105),(6.30,.095)],n=12)
    for z0,z1 in ((2.12,2.88),(3.61,4.53),(4.60,5.51),(5.58,6.21)):
        lathe('barrel',0,[0,2.18,0],[(z0,.113),(z1,.113)],n=12)
        lathe('barrel',1,[0,2.18,0],[(z0,.123),(z0+.035,.123)],n=12)
    # Open bore: outer/inner rings, with dark recessed disc behind the muzzle.
    verts=[];n=12
    for z,r in ((6.23,.111),(6.40,.111),(6.40,.075),(6.12,.075)):
        verts += [[r*math.cos(a),2.18+r*math.sin(a),z] for a in np.linspace(0,math.tau,n,endpoint=False)]
    faces=[]
    for j in range(3):
        for k in range(n):a=j*n+k;b=j*n+(k+1)%n;c=b+n;d=a+n;faces.extend([[a,b,c],[a,c,d]])
    add('barrel',5,verts,faces)
    disc('barrel',2,[0,2.18,6.115],.075,.012,axis=2,n=12)
    # Slim external roof machine-gun silhouette; no internal mechanism modelled.
    disc('mg_yaw',5,[.72,2.83,-.46],.16,.10,axis=1,n=12)
    beam('mg_yaw',5,[.72,2.83,-.46],[.72,3.04,-.40],.09)
    box('mg_pitch',5,[.72,3.05,-.18],[.095,.11,.49])
    box('mg_pitch',1,[.72,3.115,-.19],[.105,.022,.35])
    lathe('mg_pitch',5,[.72,3.05,0],[(.05,.037),(.15,.037),(.19,.025),(.91,.025),(.94,.037),(1.01,.037)],n=8)
    beam('mg_pitch',5,[.72,3.00,.12],[.72,3.00,.42],.027)
    box('mg_pitch',0,[.91,3.005,-.14],[.20,.15,.29])
    box('mg_pitch',1,[.91,3.088,-.14],[.215,.02,.30])
    for z in (-.24,-.05):beam('mg_pitch',1,[1.017,2.95,z],[1.017,3.06,z],.018)
    beam('mg_pitch',5,[.77,3.06,-.13],[.81,3.03,-.13],.04)
    box('mg_pitch',7,[.72,3.04,-.50],[.085,.08,.16])
    for x in (.65,.79):
        beam('mg_pitch',5,[x,3.05,-.41],[x,3.12,-.48],.018)
        beam('mg_pitch',7,[x,3.12,-.48],[x,3.12,-.55],.023)
    for z in (.03,.83):beam('mg_pitch',5,[.72,3.07,z],[.72,3.14,z],.015)
    # The user plan view puts the commander station on vehicle right, the D lid
    # and diagonal tube on vehicle left. +Z forward means vehicle right is -X.
    mirrored_groups={'commander_hatch','loader_hatch','mg_yaw','mg_pitch'}
    for index,item in enumerate(parts):
        if item['group'] in mirrored_groups or (item['group']=='turret' and
            (roof_details_start<=index<roof_layout_end or rear_equipment_start<=index<rear_equipment_end)):
            item['vertices'][:,0]*=-1
            item['faces']=item['faces'][:,[0,2,1]]
    for group in mirrored_groups:pivots[group][0]*=-1
    # Reference front photo: the bore sits low in the turret face, below the
    # searchlight center. Move the whole gun assembly and every dependent pivot.
    gun_drop=.24
    for item in parts:
        if item['group'] in {'gun','barrel','muzzle'}:item['vertices'][:,1]-=gun_drop
    for group in ('gun','barrel','muzzle'):pivots[group][1]-=gun_drop
    # User three-view: compact cast turret, broad deck visible to either side.
    # Apply to the full rigid hierarchy so sights, mounts, barrel and pivots agree.
    for item in parts:
        if item['group']!='chassis':
            item['vertices'][:,0]*=.88
            item['vertices'][:,1]=1.65+(item['vertices'][:,1]-1.65)*.85
            item['vertices'][:,2]=.20+(item['vertices'][:,2]-.20)*.94
    for name,pivot in pivots.items():
        if name!='chassis':
            pivot[0]*=.88;pivot[1]=1.65+(pivot[1]-1.65)*.85;pivot[2]=.20+(pivot[2]-.20)*.94
    # Seat the entire upper hierarchy on the hull collar, keeping animation
    # pivots and the recently corrected bore/light height relationship intact.
    for item in parts:
        if item['group']!='chassis':item['vertices'][:,1]-=.055
    for name,pivot in pivots.items():
        if name!='chassis':pivot[1]-=.055
    return parts,pivots,parent
