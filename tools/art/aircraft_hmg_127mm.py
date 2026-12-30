"""12.7 mm aircraft gun, one fixed mesh in sixteenths. Local forward is -Z."""
from math import cos, sin, pi, sqrt

if __package__:
    from . import aircraft_cannon as art
    from . import aircraft_cannon_feed as feed
else:
    import aircraft_cannon as art
    import aircraft_cannon_feed as feed

NAME = 'aircraft_hmg_127mm'


def rivet(mesh, centre, normal, radius, depth=.065):
    """Faceted cap on a receiver side, lid or rear plate."""
    x, y, z = centre
    dx, dy, dz = normal
    def rim(h, r):
        result = []
        for i in range(6):
            u, v = r*cos(i*pi/3), r*sin(i*pi/3)
            if dx:
                result.append((x+dx*h, y+u, z+dx*v))
            elif dy:
                result.append((x+u, y+dy*h, z-dy*v))
            else:
                result.append((x+u, y+dz*v, z+dz*h))
        return result
    base, lip, cap = rim(-.02,radius), rim(depth*.62,radius), rim(depth,radius*.77)
    mesh.span(base,lip,1)
    mesh.span(lip,cap,4)
    mesh.disc(cap,2,True)


def jacket(mesh):
    # The annuli are open all the way through the sheet metal. The darker
    # tube behind them is independent and continues up to the muzzle.
    mesh.turn([(-4.50,.285,None),(-4.50,.57,2),(-4.42,.65,4),
               (-4.11,.65,2),(-4.07,.59,3),(-3.94,.59,1),(-3.9,.64,4),
               (-3.31,.64,2),(-3.22,.55,1),(20.50,.55,"tube")])
    mesh.span(art.ring(-3.05,.285),art.ring(-4.50,.285),0)
    mesh.disc(art.ring(-3.05,.285),0,False)
    mesh.turn([(-2.75,.54,None),(-2.75,.93,2),(-2.63,1.07,4),
               (-2.31,1.07,2),(-2.26,1.02,1),(-2.11,1.02,3),
               (-2.05,1.08,4),(-1.80,1.08,2),(-1.80,.53,0)],n=16)
    mesh.turn([(18.84,.54,None),(18.84,1.065,1),(18.92,1.13,4),
               (19.15,1.13,3),(19.20,1.04,2),(19.33,1.04,1),
               (19.41,1.15,4),(20.35,1.15,2),(20.50,1.09,1)],n=16)
    start, stop = -1.83, 18.87
    outer, inner = .97, .845
    slope = sqrt(2)-1
    half = outer*slope
    for nx, ny in ((1,0), (0,1), (-1,0), (0,-1)):
        def point(t,z,r):
            return 8+nx*r-ny*t, 8+ny*r+nx*t, z

        # Four long corners between the punched flats.
        corner = [point(half,start,outer),point(outer,start,half),
                  point(outer,stop,half),point(half,stop,outer)]
        mesh.face(corner,3 if ny>=0 else 2)
        t=inner*slope
        mesh.face([point(t,stop,inner),point(inner,stop,t),
                   point(inner,start,t),point(t,start,inner)],0)
        holes=11 if nx else 10
        step=(stop-start)/holes
        for i in range(holes):
            z=start+step*(i+.5)
            def ring(h,w,r):
                return [point(w*cos(j*pi/4),z+h*sin(j*pi/4),r) for j in range(8)]
            def frame(w,r):
                return [point(a*w,z+b*step*.5,r) for a,b in (
                    (1,0),(1,1),(0,1),(-1,1),(-1,0),(-1,-1),(0,-1),(1,-1))]
            edge=ring(.52,.334,outer)
            throat=ring(.47,.281,outer-.043)
            dark=ring(.47,.281,inner)
            mesh.span(frame(half,outer),edge,2)
            mesh.span(edge,throat,[3,4,3,2,2,2,3,3])
            mesh.span(throat,dark,0)
            mesh.span(dark,frame(t,inner),0)


def receiver(mesh):
    art.body(mesh,[(20.50,1.13,1.24,.36,None),(20.94,1.47,1.56,.36,3),
                   (21.35,1.47,1.56,.36,2),(21.47,1.36,1.44,.27,1),
                   (32.42,1.36,1.44,.27,[2,3,2,3,2,1,1,2]),
                   (32.52,1.50,1.6,.35,3),(33.03,1.50,1.60,.35,2),
                   (33.17,1.32,1.45,.30,1),(33.45,1.32,1.45,.30,2)])
    for sign in (-1,1):
        axis=(sign,0,0)
        def side(lo,hi,y,Y,z,Z,mat,**paint):
            a,b=sorted((8+sign*lo,8+sign*hi))
            mesh.box((a,y,z),(b,Y,Z),mat,**paint)
        side(1.31,1.41,6.94,9.03,21.42,32.5,2)
        for y in (6.97,8.87):
            side(1.37,1.51,y,y+.16,21.20,32.55,2,up=4)
            for z in (21.86,24.58,27.13,29.84,32.04):
                rivet(mesh,(8+sign*1.51,y+.08,z),axis,.105,.048)
        for z in (21.32,31.94):
            side(1.36,1.54,7.05,8.96,z,z+.27,2,up=3)
            for y in (7.44,8.57):
                rivet(mesh,(8+sign*1.54,y,z+.135),axis,.126)
        side(1.38,1.47,7.64,8.40,27.12,31.63,1,east='slot',west='slot')
        for z in (22.55,23.03,23.51):
            side(1.4,1.465,7.58,8.46,z,z+.18,1,up=3)
    # Hinged feed cover, hinge knuckles and catch above the front of the receiver.
    mesh.box((6.78,9.31,21.56),(9.22,9.71,27.92),1)
    mesh.box((6.89,9.68,21.74),(9.11,9.89,27.61),2,up='lid')
    mesh.box((7.37,9.83,22.51),(8.63,10.04,23.12),3,up=4)
    for z in (21.78,23.83,25.89):
        mesh.turn([(z,.145,None),(z+.09,.186,3),(z+1.29,.186,2),(z+1.38,.145,3)],
                  n=8,x=6.79,y=9.63,cap=1)
        mesh.disc(art.ring(z,.145,8,6.79,9.63),1,False)
    for x in (7.17,8.83):
        for z in (22.07,26.98):
            rivet(mesh,(x,9.89,z),(0,1,0),.115)
    # Narrow ejection opening and guides underneath the breech.
    mesh.box((7.30,6.44,22.72),(8.70,6.62,26.97),1,down=0)
    for x in (7.11,8.64):
        mesh.box((x,6.18,22.58),(x+.25,6.63,27.08),2,down=3)
    # Compact rear buffer with a recessed connector and four retaining screws.
    mesh.turn([(33.38,1.04,None),(33.58,1.04,3),(33.69,.81,1),
               (34.72,.81,'buffer'),(34.77,.94,3),(35.13,.94,2),
               (35.24,.76,4),(35.48,.76,2),(35.50,.57,3),(35.33,.57,0),
               (35.33,.36,1),(35.42,.36,3)],n=10,cap=2)
    for x in (7.03,8.97):
        for y in (6.96,9.04):
            rivet(mesh,(x,y,33.45),(0,0,1),.153,.105)


def ammo_bay_box(mesh):
    # Recessed roof seat on the chamfered rear casting. The two lips are
    # pierced only inside the inlet seal by the shared articulated feed.
    def section(z,w,h,bevel):
        return [(x-.12,y+2.13,z) for x,y,_ in art.shoulder(w,h,bevel,z)]
    previous=None
    for z,w,h,b,c in ((27.13,1.40,.88,.36,1),(27.47,1.73,1.15,.43,3),
                      (27.76,1.73,1.15,.43,2),(27.87,1.63,1.07,.39,1),
                      (32.51,1.63,1.07,.39,[2,3,2,3,2,1,1,2]),
                      (32.63,1.73,1.15,.43,3),(32.94,1.73,1.15,.43,2),
                      (33.26,1.42,.91,.38,1)):
        current=section(z,w,h,b)
        if previous is None:
            mesh.disc(current,2,False)
        else:
            mesh.span(previous,current,c)
        previous=current
    mesh.disc(previous,2,True)
    for z in (28.01,30.02,32.21):
        mesh.span(section(z,1.62,1.06,.39),section(z+.05,1.71,1.15,.44),3)
        mesh.span(section(z+.05,1.71,1.15,.44),section(z+.17,1.71,1.15,.44),2)
        mesh.span(section(z+.17,1.71,1.15,.44),section(z+.22,1.62,1.06,.39),1)
    mesh.box((6.74,11.14,27.98),(9.02,11.28,32.47),2)
    mesh.box((6.13,9.63,28.36),(6.30,10.60,29.88),1,west='slot')
    mesh.box((6.13,9.63,30.45),(6.30,10.60,31.98),1,west='lid')
    for x in (6.95,8.81):
        for y in (9.68,10.56):
            rivet(mesh,(x,y,33.26),(0,0,1),.112)
    mesh.box((7.31,9.75,33.20),(8.45,10.51,33.34),1,south='lid')


def build():
    mesh=art.Mesh()
    jacket(mesh)
    receiver(mesh)
    magazine=art.Mesh()
    ammo_bay_box(magazine)
    feed.install(magazine,127)
    mesh.faces.extend(magazine.faces)
    return mesh


def generate():
    mesh=build()
    mesh.save(NAME,art.GUN)
    model={'loader':'forge:obj','automatic_culling':False,'flip_v':False,'shade_quads':True,
           'ambientocclusion':False,'model':f'radaraddon:models/block/{NAME}.obj',
           'textures':{'particle':'radaraddon:block/'+art.GUN}}
    art.write('models/block/'+NAME,model)
    variants={'facing='+d:({'y':i*90} if i else {}) for i,d in enumerate(('north','east','south','west'))}
    variants.update({'facing=up':{'x':270},'facing=down':{'x':90}})
    art.write('blockstates/'+NAME,{'variants':{f:{'model':'radaraddon:block/'+NAME,**v} for f,v in variants.items()}})
    display={'gui':art.pose([26,-121,0],.37,[2.36,-.53,0]),
             'ground':art.pose([0,90,0],.29,[-2.175,0,0]),
             'fixed':art.pose([0,90,0],.35,[-2.625,0,0])}
    for hand in ('lefthand','righthand'):
        display['thirdperson_'+hand]=art.pose([75,0,0],.42,[0,4.2,0])
        display['firstperson_'+hand]=art.pose([0,155,-6],.37,[-1,2,0])
    art.write('models/item/'+NAME,{**model,'display':display})


if __name__ == '__main__':
    generate()
