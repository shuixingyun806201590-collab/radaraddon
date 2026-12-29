"""Underslung 30 mm mount. Model pixels, north = -Z.

Run python -B tools/art/belly_turret.py then python -B tools/art/cannon_belt_paths.py.
Pass --check to the second script when the path and the yaw mesh layout have not changed.
"""
from math import cos, pi, sin

import numpy as np

if __package__:
    from . import aircraft_cannon as art, aircraft_cannon_feed as feed, cannon_pixels
    from .aircraft_hmg_127mm import rivet
else:
    import aircraft_cannon as art, aircraft_cannon_feed as feed, cannon_pixels
    from aircraft_hmg_127mm import rivet

NAME = 'belly_turret_cannon_30mm'
BORE = 5.2
MUZZLE = -25.8


def sheet():
    base, tiles = art.heavy_atlas()
    img = cannon_pixels.steel(True, base)
    # Pixel swatches in the unused right margin. The two lens reflections occupy a single corner.
    for i, (key, color) in enumerate({
        'polish': (140, 150, 162), 'chrome': (181, 192, 204), 'soot': (20, 22, 25),
        'glass': (19, 44, 46), 'glint': (77, 208, 200), 'tint': (31, 73, 77),
    }.items()):
        u, v = 200 + 8*i, 107
        img.paste(color, (u, v, u+8, v+8))
        tiles[key] = (u+2, v+2, u+6, v+6)
    return img, tiles


def loft(m, profile, section, caps=(1, 1)):
    old = None
    for *args, mat in profile:
        face = section(*args)
        if old is None:
            if caps[0] is not None:
                m.disc(face, caps[0], False)
        else:
            m.span(old, face, mat)
        old = face
    if caps[1] is not None:
        m.disc(old, caps[1], True)


def around_y(y, r, n=24):
    return [(8+r*cos(2*pi*i/n), y, 8-r*sin(2*pi*i/n)) for i in range(n)]


def rim(y, r, cut=2.45):
    return [(x, y, 16-z) for x, z, _ in art.shoulder(r, r, cut, 0)]


def cast(z, w, h, c, x=8, y=BORE):
    return [(a+x-8, b+y-8, z) for a,b,_ in art.shoulder(w, h, c, z)]


def axle(x, r, n=12):
    return [(x, BORE+r*cos(2*pi*i/n), 8.2+r*sin(2*pi*i/n)) for i in range(n)]


def pipe(m, nodes, radius, mat=3, n=8):
    # Mitred joints keep the tubular bow continuous through the two bends.
    p = np.asarray(nodes)
    dirs = np.diff(p, axis=0)
    dirs /= np.linalg.norm(dirs, axis=1)[:, None]
    normals = np.vstack((dirs[0], dirs[1:]+dirs[:-1], dirs[-1]))
    u = np.eye(3)[np.argmin(abs(dirs[0]))]
    for i, (o, w) in enumerate(zip(p, normals)):
        w /= np.linalg.norm(w)
        v = np.cross(w, u)
        v /= np.linalg.norm(v)
        u = np.cross(v, w)
        ring = [tuple(o+radius*(u*cos(j*2*pi/n)+v*sin(j*2*pi/n))) for j in range(n)]
        if i:
            m.span(old, ring, mat)
        else:
            m.disc(ring, 1, False)
        old = ring
    m.disc(old, 1, True)


def flange(m):
    # Flush mounting flange, a stepped magazine shell and the fixed rolling race.
    loft(m, [(13,5.54,0),(13.16,5.86,4),(13.42,5.86,2),(13.5,5.69,1),
             (13.61,5.69,0),(13.73,5.88,3),(15.24,5.88,[2,3,2,3,2,3,2,3]),
             (15.39,5.67,1),(15.54,5.67,0),(15.54,6.,3),(15.93,6.,2),(16,5.86,3)], rim)
    for i in range(12):
        a=(i+.5)*pi/6
        x,z=8+5.19*cos(a),8+5.19*sin(a)
        rivet(m,(x,13,z),(0,-1,0),.216,.112)
    for s in (-1,1):
        for x in (5.4,10.1):
            m.box((x,13.6,8+s*5.94-.13),(x+.5,15.43,8+s*5.94+.13),3,down=4)
        m.box((6.64,13.87,8+s*5.89-.052),(9.36,15.09,8+s*5.89+.052),1)
        m.box((6.88,14.04,8+s*5.95-.052),(9.12,14.9,8+s*5.95+.052),2,up=4)
        for x in (5.66,10.34):
            rivet(m,(x,14.61,8+s*6.07),(0,0,s),.163,.09)
        for z in (5.8,10.2):
            x=8+s*5.9
            m.box((x-.16,13.67,z-.27),(x+.16,15.46,z+.27),3)
            rivet(m,(x+s*.16,14.5,z),(s,0,0),.18,.12)


def bearing(m):
    loft(m, [(11.86,3.77,0),(11.99,4.24,3),(12.18,4.24,2),
             (12.23,4.01,4),(12.54,4.01,1),(12.59,4.37,4),(12.77,4.37,3),
             (12.81,4.17,0),(13.06,4.17,1)], around_y)
    # Captive pins and a recessed central plate viewed from below.
    loft(m,[(11.7,2.59,0),(11.79,3.,3),(11.89,3.,1)],around_y)
    for i in range(10):
        a=i*pi/5
        rivet(m,(8+3.38*cos(a),11.86,8+3.38*sin(a)),(0,-1,0),.141,.096)
    for s in (-1,1):
        # Side rocking arms wrap the trunnions. The right-hand pair cradles the flexible feed.
        inner,outer=8+s*3.30,8+s*4.38
        for z, depth in ((6.85,.98),(9.44,.67)):
            path=[(8+s*2.48,12.10,z-1.04),(inner,11.64,z-.81),
                  (8+s*3.70,10.75,z-.5),(8+s*4.08,5.29,z+.23)]
            pipe(m,path,depth*.63,2)
        def cheek(x):
            return [(x,y,z) for y,z in [(4.46,6.89),(7.34,5.60),(10.89,4.71),(11.99,5.12),
                     (12.28,8.92),(11.62,9.75),(5.84,9.77),(4.5,9.42)]]
        a,b=sorted((inner,outer))
        loft(m, [(a,0),(b,3)],cheek,caps=(2,2))
        # A raised strip follows the raked leading edge, with two countersunk heads.
        pipe(m,[(outer,5.28,7.7),(outer,11.08,5.69)],.19,3,6)
        for y,z in ((10.73,6.59),(8.29,7.56),(7.33,8.93)):
            rivet(m,(outer,y,z),(s,0,0),.335,.108)
        a,b=sorted((8+s*2.72,8+s*4.67))
        loft(m,[(a,1.64,0),(a+.14,1.78,4),(b-.15,1.78,2),(b,1.62,3)],axle)
    # Lock nut and cap only on the exposed side. Opposite side is the rotary feed joint.
    loft(m,[(2.82,.81,0),(2.95,1.11,4),(3.13,1.11,2),(3.17,1.42,1),(3.34,1.42,4)],axle,(3,1))
    for i in range(4):
        rivet(m,(3.15,5.2+1.29*cos(i*pi/2),8.2+1.29*sin(i*pi/2)),(-1,0,0),.142,.085)
    # Open nose. A transverse bar across the front would intersect the depressed barrel.
    for s in (-1,1):
        x=8+s*4.52
        pipe(m,[(x,5.13,7.11),(x,4.12,3.75),(x,3.57,-3.55),(x,3.43,-4.37),
                (x,3.13,-4.87),(x,2.79,-4.54),(x,.93,4.32),(x,.69,5.22),
                (x,.69,14.48),(x,1.03,15.34),(x,2.17,15.79),(x,4.30,15.50),
                (x,4.92,14.82),(x,5.19,8.83)],.60,2)
        pipe(m,[(x,4.70,7.56),(x,1.01,4.55)],.37,3)
        pipe(m,[(x,4.53,8.64),(x,1.17,13.31)],.36,3)
    pipe(m,[(3.48,1.06,15.28),(4.34,.63,16.15),(11.66,.63,16.15),(12.52,1.06,15.28)],.60,2)
    # Side loom and two strain reliefs.
    pipe(m,[(4.85,11.94,8.39),(3.42,11.6,9.08),(2.95,10.27,9.57),
            (2.74,8.1,9.63),(3.07,6.4,9.42),(3.74,5.99,9.07)],.195,1,6)
    for y,z in ((8.35,9.61),(9.75,9.59)):
        m.box((2.45,y,z-.28),(3.76,y+.25,z+.28),3)
    # Forward sight on the left shoulder of the rotating race.
    m.box((3.90,10.23,3.97),(6.51,12.05,6.84),1)
    def cover(z,w,h,b):
        return cast(z,w,h,b,4.79,10.65)
    loft(m,[(1.14,1.49,1.11,.36,0),(1.29,1.62,1.26,.39,3),(1.50,1.62,1.26,.39,2),
            (1.57,1.50,1.14,.35,1),(4.63,1.50,1.14,.35,2),(4.93,1.37,1.02,.35,1)],cover)
    for x,y,r in ((4.34,10.65,.82),(5.86,10.69,.356)):
        m.turn([(.60,.76*r,0),(.59,r,4),(.68,1.06*r,3),(1.24,1.06*r,2)],x=x,y=y)
        m.span(art.ring(.74,.76*r,12,x,y),art.ring(.60,.76*r,12,x,y),0)
        m.disc(art.ring(.74,.76*r,12,x,y),'glass',False)
        a=x-r*.39
        m.box((a,y+.14*r,.719),(a+.30*r,y+.43*r,.748),'tint',north='glint')
        m.box((a+.31*r,y+.31*r,.724),(a+.6*r,y+.44*r,.749),'tint')
    for y in (9.95,10.43,10.91):
        m.box((3.16,y,2.12),(3.38,y+.17,4.32),3)
    d={}
    feed.Route('belly').fill(d)
    for part in d.values():
        m.faces.extend(part.faces)


def receiver(m):
    # The pitch carriage rides between concentric hubs. Barrel, ram and brake recoil separately.
    loft(m, [(2.2,2.32,2.06,.59,0),(2.49,2.75,2.50,.68,4),
             (2.92,2.75,2.50,.68,2),(3.01,2.53,2.29,.60,1),
             (10.77,2.53,2.29,.60,[2,3,2,3,2,1,1,2]),(10.92,2.69,2.40,.64,3),
             (11.22,2.69,2.40,.64,2),(11.29,2.53,2.26,.60,0),
             (13.25,2.53,2.26,.60,2),(13.38,2.75,2.50,.68,4),
             (13.85,2.75,2.50,.68,2),(14.20,2.41,2.20,.60,3)],cast)
    for s in (-1,1):
        x=8+s*2.02
        # Chromed piston runs to the moving crosshead. A stack of gland and dust seals hides the joint.
        m.turn([(1.79,.431,0),(1.79,.633,4),(1.91,.71,3),(2.12,.71,2),(2.19,.59,1),
                (2.54,.71,3),(2.80,.71,1),(2.90,.81,4),(9.75,.81,3),
                (9.90,.72,4),(10.36,.72,2),(10.47,.57,1)],n=10,x=x,y=BORE,cap=1)
        for z in (3.63,6.81,9.20):
            m.turn([(z,.78,0),(z+.10,.86,4),(z+.31,.86,2),(z+.38,.76,1)],x=x,y=BORE,n=10)
        for y in (3.72,6.4):
            x=8+s*2.59
            m.box((x-.17,y,3.03),(x+.17,y+.29,10.9),2,up=4)
        for z in (2.32,14.20):
            for y in (3.67,6.73):
                rivet(m,(8+s*1.67,y,z),(0,0,-1 if z<8 else 1),.231,.116)
    # Hinged breech lid and an eccentric motor below the return plate.
    m.box((6.26,7.37,3.42),(9.62,7.73,10.25),1,up=3)
    for x in (6.64,8.96):
        m.box((x,7.68,3.68),(x+.38,7.93,10.05),2,up=4)
    m.turn([(9.7,.69,0),(9.94,.87,4),(10.18,.87,1),(10.26,.96,3),
            (13.51,.96,2),(13.6,.83,1),(13.68,.91,4),(14.11,.91,2),
            (14.26,.72,3),(14.48,.72,1),(14.55,.59,4)],x=9.28,y=3.04,n=10,cap=2)
    for a in range(5):
        x=9.28+.93*cos(pi*a/5+pi)
        y=3.04+.93*sin(pi*a/5+pi)
        m.box((x-.072,y-.08,10.55),(x+.072,y+.08,13.34),3)
    m.box((6.34,3.98,14.17),(8.69,6.61,14.48),1,south=3)
    for y in (4.41,5.07,5.73):
        m.box((6.63,y,14.42),(8.41,y+.28,14.61),1,up=4)
    # Underhung ejection lips. The aperture stays clear of the guard even at full depression.
    m.box((5.47,2.81,8.42),(7.85,3.29,11.94),1,down=0)
    for z in (8.30,11.77):
        m.box((5.25,2.33,z),(8.01,3.26,z+.28),2,down=3)
    m.box((7.61,2.31,8.46),(8.01,3.15,11.93),2)
    m.box((5.21,3.05,8.35),(5.62,3.25,11.97),3)


def perforated(m, start, end, radius, flat, wall, count, side_only):
    # Octagonal tube with genuinely punched ports. Bevels and the inside of the slots
    # remain visible when viewed from the muzzle or when the assembly pitches down.
    inner = radius-wall
    for nx,ny in ((1,0),(0,1),(-1,0),(0,-1)):
        def pt(t,z,r):
            return (8+nx*r-ny*t, BORE+ny*r+nx*t, z)
        m.face([pt(flat,start,radius),pt(radius,start,flat),
                pt(radius,end,flat),pt(flat,end,radius)],3 if ny>=0 else 2)
        m.face([pt(flat,end,inner),pt(inner,end,flat),
                pt(inner,start,flat),pt(flat,start,inner)],0)
        if side_only and ny:
            m.face([pt(-flat,start,radius),pt(flat,start,radius),
                    pt(flat,end,radius),pt(-flat,end,radius)],3 if ny>0 else 1)
            m.face([pt(-flat,end,inner),pt(flat,end,inner),pt(flat,start,inner),pt(-flat,start,inner)],'soot')
            continue
        step=(end-start)/count
        for i in range(count):
            z=start+(i+.5)*step
            def frame(r):
                return [pt(a*flat,z+b*step/2,r) for a,b in
                        ((1,0),(1,1),(0,1),(-1,1),(-1,0),(-1,-1),(0,-1),(1,-1))]
            def hole(r,shrink):
                a,b=flat*(.84-shrink),step*(.33-shrink)
                c=.73 if side_only else .44
                return [pt(t*a,z+s*b,r) for t,s in
                        ((1,-.64),(1,.64),(c,1),(-c,1),(-1,.64),(-1,-.64),(-c,-1),(c,-1))]
            lip,throat,dark=hole(radius,0),hole(radius-.058,.081),hole(inner,.081)
            m.span(frame(radius),lip,2)
            m.span(lip,throat,[2,3,4,3,2,1,1,1])
            m.span(throat,dark,'soot')
            m.span(dark,frame(inner),0)


def barrel(m):
    # Tapered tube with a recessed black core underneath the perforated jacket.
    m.turn([(-20.3,.63,0),(-19.51,.63,1),(-19.44,.76,4),(-19.16,.76,2),
            (-19.08,.65,1),(-4.16,.786,[2,3,4,3,2,3,2,1,1,2,1,2]),
            (-4.08,.89,4),(-3.75,.89,2),(-3.57,.79,1),(2.37,.79,1)],y=BORE)
    # Flat-sided muzzle device, five open cross ports and a soot-darkened stepped mouth.
    a,b=MUZZLE+.74,-20.61
    r,f,w=1.125,.74,.245
    def skin(z,t=r,u=f):
        return cast(z,t,t,t-u)
    def muzzle(r):
        return [(8+r*cos(i*pi/4-pi/8), BORE+r*sin(i*pi/4-pi/8), MUZZLE) for i in range(8)]
    mouth=muzzle(.472)
    lip=muzzle(.754)
    m.span(mouth,lip,'soot')
    m.span(lip,skin(MUZZLE+.26,1.01,.62),3)
    m.span(skin(MUZZLE+.26,1.01,.62),skin(MUZZLE+.38),4)
    m.span(skin(MUZZLE+.38),skin(a),2)
    m.span(skin(a,r-w),mouth,'soot')
    perforated(m,a,b,r,f,w,5,True)
    m.span(skin(b),skin(-20.32),2)
    m.span(skin(-20.32),skin(-20.21,.95,.66),3)
    m.span(skin(-20.21,.95,.66),skin(-19.96,.95,.66),1)
    m.span(skin(-19.96,.95,.66),skin(-19.80,.79,.49),4)
    m.span(skin(-19.8,.79,.49),skin(-19.8,.604,.422),1)
    m.disc(skin(b,r-w),0,False)
    # Sliding perforated handguard. Both circular piston heads are fitted to the front crosshead.
    a,b,r,f,w=-3.29,1.60,1.285,.54,.201
    def octagon(z,t,flat):
        return cast(z,t,t,t-flat)
    perforated(m,a,b,r,f,w,4,False)
    for z,cap,sign in ((a,-3.8,-1),(b,2.2,1)):
        shapes=[octagon(z,r,f),octagon(z+.102*sign,r+.096,f+.052),
                octagon(cap-.113*sign,r+.096,f+.052),octagon(cap,r-.085,f),
                octagon(cap,.76,.36)]
        shapes.append(octagon(z,r-w,f))
        for lo,hi,color in zip(shapes,shapes[1:],(4,2,3,1,0)):
            m.span(lo,hi,color) if sign==1 else m.span(hi,lo,color)
    for s in (-1,1):
        x=8+2.02*s
        m.turn([(-1.32,.33,0),(-1.32,.58,3),(-1.20,.68,4),(-.62,.68,2),
                (-.47,.56,3),(-.47,.37,1)],n=10,x=x,y=BORE)
        m.disc(art.ring(-1.29,.34,10,x,BORE),1,False)
        m.turn([(-.59,.412,0),(2.16,.412,[4,'polish','chrome','polish',5,'polish',4,3,4,3])],
               n=10,x=x,y=BORE)
        a,b=sorted((x-.91*s,x))
        m.box((a,4.83,-1.1),(b,5.57,-.63),2,up=4)


def generate():
    whole=art.Mesh()
    material=sheet()
    def model(suffix):
        return {'loader':'forge:obj','automatic_culling':False,'flip_v':False,'shade_quads':True,
                'ambientocclusion':False,'model':f'radaraddon:models/block/{NAME}{suffix}.obj',
                'textures':{'particle':'radaraddon:block/'+NAME}}
    for suffix, build in [('',flange),('_yaw',bearing),('_pitch',receiver),('_barrel',barrel)]:
        m=art.Mesh()
        build(m)
        m.save(NAME+suffix,NAME,front=MUZZLE,sheet=material)
        art.write('models/block/'+NAME+suffix,model(suffix))
        whole.faces.extend(m.faces)
    whole.save(NAME+'_whole',NAME,front=MUZZLE,sheet=material)
    variants={'facing='+d:({'y':i*90} if i else {}) for i,d in enumerate(('north','east','south','west'))}
    variants.update({'facing=up':{'x':270},'facing=down':{'x':90}})
    art.write('blockstates/'+NAME,{'variants':{f:{'model':'radaraddon:block/'+NAME,**v} for f,v in variants.items()}})
    display={'gui':art.pose([22,-119,0],.366,[-4.44,-.55,0]),
             'ground':art.pose([0,90,0],.28,[3.5,0,0]),
             'fixed':art.pose([0,90,0],.34,[4.25,0,0])}
    for hand in ('lefthand','righthand'):
        display['thirdperson_'+hand]=art.pose([72,0,0],.39,[0,4.4,0])
        display['firstperson_'+hand]=art.pose([0,154,-5],.35,[-1.4,2.6,0])
    art.write('models/item/'+NAME,{**model('_whole'),'display':display})


if __name__=='__main__':
    generate()
