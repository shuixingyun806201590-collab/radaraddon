"""Generate the turret, including the editor project, and proof the exported Java model.
Python 3.10+, Pillow and NumPy. No game or other models are needed.
python tools/ai/build_amphibious_dual_turret.py --preview turret.png
"""
import argparse
import base64
import hashlib
import json
import math
import uuid
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw, ImageFont

ID = 'amphibious_dual_turret'
ASSETS = Path(__file__).resolve().parents[2] / 'src/main/resources/assets/radaraddon'
MODEL = ASSETS / f'models/custom/{ID}.json'
EDITOR = MODEL.with_suffix('.bbmodel')
TEXTURE = ASSETS / f'textures/block/{ID}.png'
BLOCK = ASSETS / f'models/block/{ID}.json'
ITEM = ASSETS / f'models/item/{ID}.json'
PARTS = ('base', 'yaw', 'pitch')
PIVOTS = ((8, 0, 8), (8, 3, 8), (8, 9, 8))
SIDES = ('north', 'south', 'west', 'east', 'up', 'down')
PALETTE = {
    'blue_facet':'414952', 'blue':'343A42', 'lock':'414B58', 'steel_dark':'30363F', 'sleeve':'626A74',
    'suppressor':'2C3138', 'rim':'363C45',
    'nickel':'7C8693','edge_steel':'9BA5B2','vent_hole':'212731','soot':'050709',
    'heat_a':'373E49','heat_b':'30353F','heat_c':'292E35','char':'202328',
    'paint': '58634B', 'lip': '738064', 'olive': '515C45', 'seat': '3A4236',
    'edge': '889076', 'joint': '2A3024', 'black': '12171C', 'bore': '090C12',
    'steel': '3D434B', 'band': '7A838E', 'burn': '26292E', 'hose': '32373E',
    'rib': '484F57', 'glass': '18232E', 'slot': '111A23', 'vent': '6F7782',
}
PALETTE = {k: tuple(bytes.fromhex(v)) for k, v in PALETTE.items()}
BOXES = []


def uid(key):
    return str(uuid.uuid5(uuid.NAMESPACE_URL, f'radaraddon/{ID}/{key}'))


def rnd(v):
    return [round(float(x), 5) for x in v]


def rotate(axis, degrees):
    a = math.radians(degrees)
    i = 'xyz'.index(axis)
    u, v = (i + 1) % 3, (i + 2) % 3
    m = np.eye(3)
    m[u, u] = m[v, v] = math.cos(a)
    m[u, v], m[v, u] = -math.sin(a), math.sin(a)
    return m


def mc(p):
    # Draw from the front. The pod is on the viewer's right and the muzzle points north.
    x, y, z = p
    return rnd((8 - x, y, 8 + z))


def box(part, label, center, size, material, *, turn=None, trim='', faces=None, tube=False):
    c, d = np.array(center,dtype=float), np.array(size) * .5
    if part:
        c[1] -= 1.25
    ends = np.array((mc(c - d), mc(c + d)))
    assert min(size) > 0 and ends.min() >= -16 and ends.max() <= 32, label
    key = ('tube_' if tube else '') + label
    b = dict(name=key, origin=mc(c), uuid=uid(key), type='cube', box_uv=False,
             export=True, shade=True, autouv=0, rescale=False, color=part,
             **{'from': rnd(ends.min(0)), 'to': rnd(ends.max(0))})
    if turn:
        axis, angle = turn
        assert abs(angle) in (22.5, 45)
        # Mirror the drawing X axis into model space.
        r = [0, 0, 0]
        r['xyz'.index(axis)] = angle if axis == 'x' else -angle
        b['rotation'] = r
    tiles = {}
    for face, (u, v) in zip(SIDES, [(0, 1)]*2 + [(2, 1)]*2 + [(0, 2)]*2):
        mat = (faces or {}).get(face, material)
        if not mat:
            continue
        w, h = (max(1, math.ceil(size[i]-1e-5)) for i in (u, v))
        # Crop fractional extents in the atlas; one model pixel always covers one texel.
        tiles[face] = ((mat, w, h, face, face in trim.split()), size[u], size[v])
    BOXES.append((b, tiles))


def armor(name, center, size, mat='paint', **kw):
    box(1, name, center, size, mat, **kw)


def octagon(part, name, x, y, z, width, height, mat):
    # Four crossed rectangles form an octagonal prism. Only one pair of faces per
    # strip is on the perimeter. Slightly stagger the caps to prevent coplanar quads.
    span = width * (math.sqrt(2) - 1)
    for j, ang in enumerate((0, 90, 45, -45)):
        sideways = ang == 90
        cut = ('west', 'east') if sideways else ('north', 'south')
        box(part, f'{name}_{j}', (x, y, z),
            (span if sideways else width, height - .012*j, width if sideways else span),
            mat, turn=('y', ang) if abs(ang) == 45 else None, faces=dict.fromkeys(cut))


def make_base():
    box(0, 'mounting_plate', (0, 1.25, 0), (20, 2.5, 20), 'paint',
        trim='north south east west up', faces={'down':'seat'})
    for x in (-8.5,8.5):
        for z in (-8.5,8.5):
            box(0,f'fastener_{x}_{z}',(x,2.52,z),(1,.16,1),'seat',faces={'up':'lip'})
    octagon(0, 'race', 0, 2.66, 0, 18.86, .48, 'joint')
    octagon(1, 'bearing', 0, 4.01, 0, 18.58, .56, 'seat')


def shell_band(name, y, height, half, front, rear, cut, mat, trim=''):
    # Two crossed webs and four diamond cheeks give a continuous mitred perimeter.
    x, z = -.7, (rear+front)/2
    w, d = half*2, rear-front
    armor(name+'_long', (x,y,z), (w-2*cut,height,d), mat, trim=trim)
    armor(name+'_cross', (x,y,z), (w,height-.008,d-2*cut), mat, trim=trim)
    for sx in (-1,1):
        for sz in (-1,1):
            edge=cut*math.sqrt(2)
            armor(f'{name}_cut_{sx}_{sz}', (x+sx*(half-cut),y,z+sz*(d/2-cut)),
                  (edge,height-.016,edge), mat, turn=('y',45), trim=trim)


def make_shell():
    shell_band('skirt',5.96,3.78,9.41,-10.54,9.68,4.03,'olive','north south west east')
    shell_band('seal',7.97,.32,9.63,-10.83,9.89,4.18,'joint')
    shell_band('waist',8.34,.48,9.7,-10.94,9.97,4.18,'paint')
    # The cheeks narrow towards the crown. The central opening stays recessed.
    shell_band('body',11.09,5.12,9.25,-6.91,9.77,3.7,'paint','west east south')
    shell_band('roof_seal',13.68,.23,9.31,-6.37,9.78,3.74,'joint')
    shell_band('roof',14.03,.54,9.13,-6.26,9.61,3.63,'paint')
    armor('roof_inset',(-.7,14.31,1.51),(10.36,.11,14.9),trim='up')
    for sign in (-1,1):
        # Chamfer the shoulders in plan, keeping the forward slope inside the mitre.
        armor(f'cheek_{sign}',(-.7+sign*6.37,9.84,-5.83),
              (5.68,2.79,3.10) if sign<0 else (3.10,2.79,5.68),'paint',turn=('y',45),trim='north west east')
        armor(f'cheek_upper_{sign}',(-.7+sign*6.13,11.87,-4.74),
              (5.32,3.09,3.30) if sign<0 else (3.30,3.09,5.32),'paint',turn=('y',45))
        armor(f'cheek_web_{sign}',(-.7+sign*5.79,10.24,-6.96),(1.37,4.42,3.52),'olive',turn=('x',45))
        armor(f'cheek_fill_{sign}',(-.7+sign*7.44,10.74,-4.55),
              (3.08,4.37,2.14),'paint')
    for label, left, right in [('outer', -6.32, -5.19), ('inner', -1.31, 4.92)]:
        x, w = (left+right)/2, right-left
        armor(label+'_wedge', (x, 9.19, -6.64), (w, 7.23, 5.37), 'olive', turn=('x',45),
              faces={'north':'joint','up':'seat'})
        armor(label+'_glacis', (x, 11.11, -8.63), (w-.025, 7.42, .62), turn=('x',45),
              trim='north', faces={'east':'seat','west':'seat','down':'seat'})
    armor('well_back', (-3.25, 11, -6.92), (4.1, 5.56, .66), 'joint')
    armor('well_sill', (-3.25, 8.5, -9.22), (4, .62, 3.62), 'seat')
    for n,x in enumerate((-5.94,-.55)):
        armor(f'guide_{n}', (x, 11.36, -8.86), (1.48, 7.85, .83), 'paint',
              turn=('x',45), trim='north', faces={'west':'olive','east':'olive','down':'seat'})
    armor('brow', (-3.25, 13.99, -6.05), (6.88, .83, 1.14), 'paint', trim='up')
    armor('rear_access', (-.72, 14.51, 7.49), (9, .48, 1.76), 'olive', trim='up')
    for i,x in enumerate((-4.3,2.87)):
        armor(f'hinge_{i}', (x,14.9,7.62),(1.04,.62,1.25),'paint')


def make_roof():
    x, z = -4.53, -1.75
    armor('sight_foot', (x,14.51,z), (6.29,.46,5.02), 'olive')
    armor('sight_box', (x,16.17,z+.14), (5.88,3.01,4.1), trim='west east')
    armor('sight_lid', (x,17.84,z-.16), (6.02,.34,4.95), faces={'north':'lip'})
    armor('sight_shade', (x,16.17,z-2.01), (5.55,3.02,.34), 'hose')
    armor('sight_glass', (x,16.19,z-2.2), (4.97,2.57,.09), 'glass')
    for j, sign in enumerate((-1,1)):
        armor(f'sight_post_{j}', (x+sign*2.72,16.18,z-2.29), (.42,3.06,.64), 'olive',
              faces={'north':'paint'})
    armor('sight_sill', (x,14.8,z-2.28), (5.19,.32,.61), 'hose')
    armor('sight_heel', (x,16.03,z+2.25), (5.72,2.68,1.32), 'olive', turn=('x',-22.5))
    x, z = 3.21, .46
    octagon(1,'hatch_ring',x,15.21,z,8.52,1.95,'olive')
    octagon(1,'hatch_lip',x,16.26,z,8.68,.36,'lip')
    octagon(1,'hatch',x,16.54,z,7.27,.35,'paint')
    for i in range(8):
        ang = math.radians(i*45)
        dx, dz = math.sin(ang), -math.cos(ang)
        w, d = (2.58,.22) if i%4!=2 else (.22,2.58)
        # The four diagonal windows meet the 45 degree faces of the coaming.
        turn = ('y', -45 if i%4==1 else 45) if i%2 else None
        armor(f'periscope_{i}',(x+4.32*dx,15.26,z+4.32*dz),(w,1.02,d),'slot',turn=turn)
    for i, x0 in enumerate((x-1.38,x+1.38)):
        armor(f'hatch_lock_{i}', (x0,16.82,z+3.56),(.62,.6,2.48),'olive')
    armor('hatch_pin',(x,16.3,z+4.73),(3.53,.73,.72),'seat')
    octagon(1,'cap',-.8,14.55,3.19,1.98,.58,'seat')


def make_weapons():
    def gun(label, center, size, mat, **kw):
        box(2, label, center, size, mat, **kw)
    def barrel(label, diameter, front, back, mat, bore=0, cap=None, fixed=False):
        # Each pair of perpendicular strips runs through the axis. A second pair
        # at 45 degrees closes the octagon without protruding square corners.
        span = diameter*(math.sqrt(2)-1)
        for i in range(4):
            vertical = i%2 == 0
            turn = ('z',45) if i>=2 else None
            for sign in ((-1,1) if bore else (0,)):
                thickness = (diameter-bore)*.5 if bore else diameter
                offset = sign*(diameter+bore)*.25
                dx,dy = (0,offset) if vertical else (offset,0)
                if turn:
                    dx,dy=(dx-dy)/math.sqrt(2),(dx+dy)/math.sqrt(2)
                dims = (span,thickness) if vertical else (thickness,span)
                faces = dict.fromkeys(('east','west') if vertical else ('up','down'))
                if bore:
                    inside = ('down' if sign>0 else 'up') if vertical else ('east' if sign>0 else 'west')
                    faces[inside]='soot'
                faces['north']=cap or mat
                # Only the end caps overlap inside each strip.
                inset=(i*2+(sign==1))*.0016
                gun(f'{label}_{i}_{sign}',(x+dx,10.25+dy,(front+back)/2),
                    (*dims,back-front-inset*2),'blue_facet' if turn and mat=='blue' else mat,tube=not fixed,turn=turn,faces=faces)

    x = -3.25
    gun('cradle',(x,10.25,-8.73),(3.13,3.06,4.52),'olive',trim='up',
        faces={'up':'paint','north':'paint'})
    gun('trunnion',(x,10.25,-7.36),(4.74,2.75,2.75),'steel')
    barrel('lock',2.75,-11.37,-10.76,'lock',fixed=True)
    barrel('socket',2.45,-11.55,-11.33,'steel_dark')
    barrel('rear_clamp',2.26,-11.82,-11.52,'nickel',cap='edge_steel')
    barrel('jacket',1.98,-15.23,-11.78,'sleeve')
    # Recesses follow the facets of the sleeve. Keep all four rows off the bands.
    for i in range(5):
        z=-12.15-i*.676
        for k in range(4):
            dx,dy=((1,0),(0,1),(-1,0),(0,-1))[k]
            gun(f'vent_{i}_{k}',(x+dx*.994,10.25+dy*.994,z),
                (.018 if dx else .36,.018 if dy else .36,.38),'vent_hole',tube=True,
                faces={f:None for f in SIDES if f!=('west','up','east','down')[k]})
    barrel('clamp',2.25,-15.48,-15.2,'nickel',cap='edge_steel')
    barrel('step',1.83,-15.76,-15.45,'edge_steel',cap='nickel')
    barrel('throat',1.38,-16.14,-15.73,'lock')
    barrel('shaft',1.04,-20.69,-16.1,'blue')
    barrel('bluing',1.04,-21.75,-20.66,'heat_a')
    barrel('boss',1.24,-22.03,-21.72,'lock')
    barrel('taper',1.39,-22.36,-22,'heat_b')
    barrel('shroud',1.31,-23.17,-22.33,'heat_c',cap='char')
    barrel('bore',.75,-23.22,-23.16,'soot')
    barrel('tip',1.19,-23.66,-23.13,'char',bore=.68)
    x = 10.45
    armor('hub',(9.27,10.25,.05),(2.36,3.7,6.75),'joint')
    gun('pod',(x,10.25,-.17),(5.4,6.01,10.78),'paint',trim='up west east south north')
    gun('pod_lip',(x,10.25,-5.67),(5.49,6.17,.54),'olive',trim='north',
        faces={'north':'paint','up':'lip'})
    gun('pod_back',(x,10.25,5.26),(5.46,6.04,.32),'olive', faces={'up':'lip'})
    gun('port_frame',(x,10.25,-5.96),(4.21,4.29,.31),'lock')
    gun('flange',(x,10.25,-6.2),(3.97,4.06,.32),'sleeve',faces={'up':'nickel'})
    for sx in (-1,1):
        for sy in (-1,1):
            gun(f'stud_{sx}_{sy}',(x+sx*1.61,10.25+sy*1.64,-6.42),(.45,.45,.28),
                'lock', faces={'north':'edge_steel','up':'nickel'})
    barrel('collar',2.88,-6.71,-6.32,'lock',fixed=True)
    barrel('race',2.48,-6.92,-6.67,'nickel',cap='edge_steel',fixed=True)
    # The sliding tube continues through the fixed collar over its entire stroke.
    barrel('short',1.648,-14.62,-6.61,'blue')
    for n, sign in enumerate((-1,1)):
        gun(f'rail_{n}',(x+.854*sign,10.25,-10.56),(.152,.29,6.96),
            'nickel',faces={'up':'edge_steel'},tube=True)
    barrel('reinforcement',1.99,-10.99,-10.57,'nickel',cap='edge_steel')
    barrel('seat',1.79,-14.78,-14.43,'heat_a')
    barrel('brake_rear',2.01,-15.05,-14.73,'rim',cap='suppressor')
    barrel('brake_inner',1.47,-15.25,-15.01,'steel_dark',bore=.97)
    for sx in (-1,1):
        for sy in (-1,1):
            gun(f'brake_rib_{sx}_{sy}',(x+.619*sx,10.25+.619*sy,-15.49),
                (.32,.32,.98),'rim',turn=('z',45),tube=True)
    barrel('brake_liner',1.37,-15.97,-15.68,'suppressor',bore=.85)
    barrel('brake_crown',1.94,-16.19,-15.91,'rim',bore=.94)
    barrel('brake_lip',1.82,-16.4,-16.15,'suppressor',bore=1.02)
    gun('pod_connector',(13.59,10.25,0),(1.05,2.44,3.05),'olive',trim='west',
        faces={'up':'lip','west':'paint'})
    # The return is attached to the yaw frame at the trunnion, outside the sliding cover.
    armor('feed_inlet',(8.53,4.99,0),(2.19,1.79,3.65),'seat',trim='west')
    armor('feed_socket',(9.42,4.99,0),(.69,1.74,3.16),'hose')
    # A quarter bend composed of five tangent spans, each with its own raised ribs.
    r, cx, cy = 2.68, 10.73, 7.47
    for i, angle in enumerate((0,22.5,45,67.5,90)):
        theta=math.radians(angle)
        dx,dy=math.cos(theta),-math.sin(theta)
        tangent = (-dy,dx)
        turn = ('z',-angle) if 0<angle<=45 else (('z',90-angle) if angle<90 and angle else None)
        for j,(offset,length,thickness,depth,mat) in enumerate([
                (0,1.63,1.07,2.36,'joint'),(-.34,.32,1.32,2.61,'rib'),(.27,.32,1.32,2.61,'rib')]):
            pos=(cx+r*dx+offset*tangent[0],cy+r*dy+offset*tangent[1],0)
            size=(thickness,length,depth) if angle<=45 else (length,thickness,depth)
            armor(f'feed_bend_{i}_{j}',pos,size,mat,turn=turn)
    armor('feed_riser',(13.41,8.72,0),(1.08,1.81,2.36),'joint')
    for i in range(2):
        armor(f'feed_rib_{i}',(13.41,8.39+i*.61,0),(1.31,.33,2.62),'rib')
    armor('return_end',(9.89,4.86,0),(1.52,1.27,2.48),'hose')


def surface(key):
    mat, w, h, face, trim = key
    horizontal = face in ('up','down')
    im = Image.new('RGB', (w,h))
    px = im.load()
    grain = (-.018,.012,.024,.038,.015,-.008,-.022,-.033,-.011,.009,.015)
    for v in range(h):
        for u in range(w):
            a,b = (v,u) if horizontal else (u,v)
            g = grain[(a+2*b+b//3)%len(grain)]
            rgb = PALETTE.get(mat,PALETTE['steel'])
            color = tuple(round(c*(1+g)) for c in rgb)
            if trim and w>2 and h>1:
                if v==0 or (u==0 and h>=5):
                    color=PALETTE['lip']
                elif v==h-1 or (u==w-1 and h>=5):
                    color=PALETTE['joint']
            if mat=='paint' and w==20 and h==3 and not horizontal and u in (4,15):
                color=PALETTE['joint']
            if mat=='glass' and u+v==3:
                color=(47,61,76)
            if mat=='steel' and face=='up':
                color=(102,112,124) if u==0 else (77,84,94)
            if mat=='steel' and face in ('east','west') and h>1 and v==h-1:
                color=(50,55,62)
            if mat=='blue':
                if face=='up':
                    color=(107,117,130)
                elif face in ('west','east'):
                    color=(57,64,74)
            if mat=='nickel' and face=='up':
                color=PALETTE['edge_steel']
            if mat=='char' and face=='north':
                color=(32,35,40)
            if mat=='temper':
                end = (v if face=='up' else h-1-v if face=='down' else u if face=='west' else w-1-u)
                shades=[(38,41,46),(48,51,61),(58,64,73)]
                if face=='up':
                    shades=[(44,47,53),(62,67,78),(83,91,101)]
                color=shades[min(2,end)]
            if mat=='vent' and face not in ('north','south'):
                color=(75,83,94) if a in (1,3) and b==(1 if horizontal else 0) else PALETTE['vent']
            px[u,v]=color
    if trim and w>=4 and h>=3:
        for u in (1,w-2):
            for v in ([1,h-2] if h>=6 else [1]):
                px[u,v]=(102,113,87)
    return im


def texture():
    # Each swatch has a duplicated one-pixel guard band for the block atlas.
    keys = {key for _,tiles in BOXES for key,_,_ in tiles.values()}
    sheet = Image.new('RGB',(256,256), PALETTE['joint'])
    uv, x, y, row = {}, 0, 0, 0
    for key in sorted(keys, key=lambda k:(-k[2],-k[1],k)):
        _, w, h, _, _ = key
        if x+w+2>sheet.width:
            y+=row
            x=row=0
        assert y+h+2<=sheet.height, 'Atlas overflow'
        padded=np.pad(np.asarray(surface(key)),((1,1),(1,1),(0,0)),mode='edge')
        sheet.paste(Image.fromarray(padded),(x,y))
        uv[key]=(x+1,y+1)
        x+=w+2
        row=max(row,h+2)
    for b,tiles in BOXES:
        b['faces']={}
        for side,(key,w,h) in tiles.items():
            x,y=uv[key]
            b['faces'][side]={'uv':rnd((x,y,x+w,y+h)),'texture':0}
    return sheet


def write(path, obj):
    path.parent.mkdir(exist_ok=True, parents=True)
    path.write_text(json.dumps(obj,ensure_ascii=False,separators=(',',':'))+'\n',encoding='utf8',newline='\n')


def corners(b):
    # Face order is the same as the Java block renderer's UV order.
    x,y,z = b['from']
    X,Y,Z = b['to']
    q = np.array([(x,y,z),(X,y,z),(X,Y,z),(x,Y,z),(x,y,Z),(X,y,Z),(X,Y,Z),(x,Y,Z)])
    if 'rotation' in b:
        r = b['rotation']
        o = np.asarray(r['origin'])
        q = (q-o)@rotate(r['axis'],r['angle']).T+o
    return q


def display(elements):
    verts=np.concatenate([corners(e) for e in elements])-8
    views={}
    def fit(name, angles, span, height=0, depth=0):
        x,y,z=angles
        m=rotate('x',x)@rotate('y',y)@rotate('z',z)
        p=verts@m.T
        k=round(span/np.ptp(p,axis=0)[:2].max(),5)
        offset=(p.min(0)+p.max(0))*(-k/2)
        offset[1]+=height
        offset[2]=depth
        views[name]={'rotation':angles, 'scale':[k]*3, 'translation':rnd(offset)}
    fit('gui',[27,139,0],14.75)
    fit('fixed',[15,135,0],14.1)
    fit('ground',[0,135,0],7.1,2)
    for hand in ('righthand','lefthand'):
        fit('firstperson_'+hand,[12,52,0],10,-.72,-1.7)
        fit('thirdperson_'+hand,[64,46,0],8,2.6)
    return views


def export():
    BOXES.clear()
    make_base()
    make_shell()
    make_roof()
    make_weapons()
    sheet=texture()
    TEXTURE.parent.mkdir(exist_ok=True,parents=True)
    sheet.save(TEXTURE,compress_level=9)
    write(TEXTURE.with_suffix('.png.mcmeta'),{'texture':{'blur':False,'clamp':False}})
    groups=[]
    outliner=[]
    objects=[]
    for idx, name in enumerate(('base','可水平旋转','可俯仰')):
        group=uid(PARTS[idx])
        groups.append(dict(uuid=group, name=name, origin=PIVOTS[idx], rotation=[0,0,0],
                           color=idx, export=True, visibility=True, children=[],isOpen=True))
        ids=[b['uuid'] for b,_ in BOXES if b['color']==idx]
        outliner.append(dict(uuid=group,children=ids))
        objects.append(dict(name=PARTS[idx],origin=PIVOTS[idx],
                            children=[i for i,(b,_) in enumerate(BOXES) if b['color']==idx]))
    outliner[1]['children'].append(outliner.pop())
    objects[1]['children'].append(objects.pop())
    elements=[]
    for b,_ in BOXES:
        e={'name':b['name'],'from':b['from'],'to':b['to'],'faces':{}}
        if 'rotation' in b:
            i,ang=next((i,n) for i,n in enumerate(b['rotation']) if n)
            e['rotation']={'angle':ang,'axis':'xyz'[i],'origin':b['origin']}
        for side,f in b['faces'].items():
            e['faces'][side]={'uv':[n*16/sheet.width for n in f['uv']], 'texture':'#0'}
        elements.append(e)
    views=display(elements)
    ammo='turret_fragment_round'
    icon=Image.new('RGBA',(16,16))
    pen=ImageDraw.Draw(icon)
    for pos,shade in [((5,1,10,14),'joint'),((4,4,11,13),'joint'),((6,1,9,1),'band'),
                      ((6,2,9,2),'olive'),((5,3,10,8),'paint'),((6,3,6,7),'lip'),
                      ((5,5,10,5),'#D5AB4E'),((5,9,10,12),'#9B7339'),((6,9,6,12),'#E6BF72'),
                      ((5,14,10,14),'#D9AD5A'),((9,3,10,4),'olive')]:
        pen.rectangle(pos,fill=PALETTE.get(shade,shade))
    icon.save(ASSETS/f'textures/item/{ammo}.png')
    write(ASSETS/f'models/item/{ammo}.json',{'parent':'minecraft:item/generated',
                                            'textures':{'layer0':'radaraddon:item/'+ammo}})
    rid='radaraddon:block/'+ID
    write(MODEL,dict(texture_size=sheet.size,textures={'0':rid,'particle':rid},elements=elements,
                     groups=objects,display=views))
    write(BLOCK,{'parent':'radaraddon:custom/'+ID})
    write(ITEM,{'parent':rid,'display':views})
    tex=dict(name=TEXTURE.name,namespace='radaraddon',folder='block',uuid=uid('albedo'),id='0',
             width=sheet.width,height=sheet.height,uv_width=sheet.width,uv_height=sheet.height,
             source='data:image/png;base64,'+base64.b64encode(TEXTURE.read_bytes()).decode('ascii'),
             internal=True, visible=True, particle=True, path='',render_mode='default')
    write(EDITOR,dict(meta=dict(format_version='5.0',model_format='java_block',box_uv=False),
                      java_block_version='1.9.0',name=ID,resolution=dict(width=sheet.width,height=sheet.height),
                      groups=groups,outliner=outliner,elements=[b for b,_ in BOXES],textures=[tex],display=views))


def read(path):
    return json.loads(path.read_text('utf8'))


def validate():
    model,editor=read(MODEL),read(EDITOR)
    assert read(ITEM)['parent']=='radaraddon:block/'+ID and read(BLOCK)['parent']=='radaraddon:custom/'+ID
    tex=Image.open(TEXTURE)
    assert list(tex.size)==model['texture_size'] and not read(TEXTURE.with_suffix('.png.mcmeta'))['texture']['blur']
    assert base64.b64decode(editor['textures'][0]['source'].split(',')[1])==TEXTURE.read_bytes()
    assert all(t=='radaraddon:block/'+ID for t in model['textures'].values())
    ids={b['uuid'] for b in editor['elements']}
    outline=editor['outliner']
    links=outline[0]['children']+outline[1]['children'][:-1]+outline[1]['children'][-1]['children']
    assert len(ids)==len(links)==len(BOXES) and set(links)==ids
    elements=model['elements']
    shell=[e for e in elements if not e['name'].startswith('tube_')]
    ext=np.ptp(np.concatenate([corners(e) for e in shell]),axis=0)
    assert max(ext[0],ext[2])<=27.2, ext
    tubes=[e for e in elements if e not in shell]
    assert all(e['to'][2] <= 2 and b['color']==2 for e,b in zip(elements,editor['elements']) if e in tubes)
    for label, x in [('tube_tip_',11.25),('tube_brake_lip_',-2.45)]:
        rim = [corners(e) for e in tubes if e['name'].startswith(label)]
        assert len(rim)==8
        assert np.allclose(np.concatenate(rim).mean(0)[:2],(x,9),atol=1e-5)
    assert {min(e['from'][2] for e in tubes if e['name'].startswith(prefix)) for prefix in ('tube_brake_', 'tube_tip')} == {-8.4,-15.66}
    base=elements[0]
    assert base['name']=='mounting_plate' and base['from'][1]==0 and 'rotation' not in base
    assert tuple(np.ptp(corners(base),axis=0))==(20,2.5,20)
    faces=0
    for e,b in zip(elements,editor['elements'],strict=True):
        assert e['faces'] and e['name']==b['name']
        for k,f in e['faces'].items():
            assert k in SIDES and f['texture']=='#0' and b['faces'][k]['texture']==0
            u,v,U,V=f['uv']
            assert 0<=u<U<=16 and 0<=v<V<=16 and np.allclose(np.array(f['uv'])*tex.width/16,b['faces'][k]['uv'])
            size=np.array(e['to'])-e['from']
            axes = [0,1] if k in ('north','south') else [2,1] if k in ('east','west') else [0,2]
            assert np.allclose(np.array([U-u,V-v])*tex.width/16,size[axes],atol=.00002)
            faces+=1
    print(f'PASS hull X/Z {ext[0]:.4f} x {ext[2]:.4f} px ({ext[0]/16:.4f} x {ext[2]/16:.4f} blocks)')
    print(f'PASS base 20 x 2.5 x 20 px, {len(elements)} cubes, {faces} valid faces, 16 texels/block')
    print('PASS model parents, texture and three editor groups, embedded texture',hashlib.sha256(TEXTURE.read_bytes()).hexdigest()[:12])
    return elements,np.asarray(tex)


# Orthographic depth rasterizer. All positions and texels come from the exported files.
FACE_IDS = ((2,3,1),(7,6,4),(3,7,0),(6,2,5),(3,2,7),(4,5,0))


def geometry(elements):
    result=[]
    for e in elements:
        pts=corners(e)
        pts[:,0]=8-pts[:,0]
        pts[:,2]-=8
        for name,(i,j,k) in zip(SIDES,FACE_IDS):
            if name not in e['faces']:
                continue
            p,u,v=pts[i],pts[j]-pts[i],pts[k]-pts[i]
            normal=np.cross(u,v)
            normal/=np.linalg.norm(normal)
            if normal@(p-pts.mean(0))<0:
                normal=-normal
            result.append((np.array([p,p+u,p+v]),normal,np.array(e['faces'][name]['uv'])*16))
    return result


def raster(faces, axes, center, scale, w, h, tex=None):
    zbuf=np.full((h,w),-1e5,dtype=np.float32)
    if tex is not None:
        albedo=np.zeros((h,w,3),dtype=np.uint8)
        norm=np.zeros((h,w,3),dtype=np.float32)
    for points,n,uv in faces:
        if n@axes[2]<1e-6:
            continue
        p,a,b=(points-center)@axes.T
        a,b=a-p,b-p
        lo,hi=p+np.minimum(a,0)+np.minimum(b,0),p+np.maximum(a,0)+np.maximum(b,0)
        x,y=np.maximum(0,np.ceil(lo[:2]*scale+[w/2,h/2])).astype(int)
        X,Y=np.minimum([w,h],np.floor(hi[:2]*scale+[w/2,h/2])+1).astype(int)
        if X<=x or Y<=y:
            continue
        s=(np.arange(x,X)-w/2)/scale-p[0]
        t=(np.arange(y,Y)[:,None]-h/2)/scale-p[1]
        det=a[0]*b[1]-a[1]*b[0]
        u=(s*b[1]-t*b[0])/det
        v=(t*a[0]-s*a[1])/det
        z=p[2]+a[2]*u+b[2]*v
        tile=zbuf[y:Y,x:X]
        ok=(u>=-1e-7)&(v>=-1e-7)&(u<=1.0000001)&(v<=1.0000001)&(z>tile)
        tile[ok]=z[ok]
        if tex is not None:
            U,V=(uv[:2]+(uv[2:]-uv[:2])*np.stack((u[ok],v[ok]),axis=1).clip(0,.999999)).T
            albedo[y:Y,x:X][ok]=tex[V.astype(int),U.astype(int)]
            norm[y:Y,x:X][ok]=n
    if tex is None:
        return zbuf
    return zbuf,albedo,norm


def lighting(faces):
    lights=[]
    for j in range(18):
        t=j*2.4
        if j<6:
            ray=np.array([-.55+.28*math.cos(t),1,-.58+.28*math.sin(t)])
        else:
            ray=np.array([math.sin(t),.15+(j-6)*.105,math.cos(t)])
        ray/=np.linalg.norm(ray)
        x=np.cross(ray,[0,1,0])
        x/=np.linalg.norm(x)
        m=np.array([x,np.cross(x,ray),ray])
        lights.append((m.astype(np.float32),raster(faces,m,(2,9,-5),10,576,576)))
    return lights


def render(faces, tex, lights, az, el, span, focus=None):
    a,b=map(math.radians,(az,el))
    axes=np.array([[math.cos(a),0,math.sin(a)],
                   [math.sin(a)*math.sin(b),-math.cos(b),-math.cos(a)*math.sin(b)],
                   [math.sin(a)*math.cos(b),math.sin(b),-math.cos(a)*math.cos(b)]])
    projected=np.concatenate([np.vstack((p,p[1]+p[2]-p[0])) for p,_,_ in faces])@axes.T
    mid=(projected.max(0)+projected.min(0))*.5@axes
    size=np.ptp(projected,axis=0)[:2]
    scale=span*2/size[0]
    w,h=np.ceil(size*scale/2).astype(int)*2+12
    if focus:
        mid, scale, w, h = focus
        mid=np.asarray(mid)
    z,albedo,norm=raster(faces,axes,mid,scale,w,h,tex)
    img=np.zeros((h,w,4),dtype=np.uint8)
    for lo in range(0,h,144):
        sl=slice(lo,lo+144)
        y,x=np.nonzero(z[sl]>-1e4)
        y+=lo
        n=norm[y,x]
        pos=(np.column_stack(((x-w/2)/scale,(y-h/2)/scale,z[y,x]))@axes+mid-[2,9,-5]).astype(np.float32)
        direct=np.zeros(len(y),dtype=np.float32)
        occ=direct.copy()
        for j,(m,depth) in enumerate(lights):
            cosine=np.maximum(0,np.sum(n*m[2],axis=1))
            sx,sy,sd=(pos@m.T).T
            gap=depth[np.rint(sy*10+288).astype(int),np.rint(sx*10+288).astype(int)]-sd
            blocked=gap*cosine>.089
            if j<6:
                direct+=cosine*~blocked
            else:
                occ+=cosine*blocked*np.clip(1-gap/9,0,1)
        k=(.91+.17*n[:,1]-.047*n[:,2]+direct*.355/6)*np.maximum(.57,1-occ*.117)
        img[y,x,:3]=np.clip(albedo[y,x]*k[:,None]+2,0,255)
        img[y,x,3]=255
    return Image.fromarray(img).resize((w//2,h//2),Image.Resampling.BOX)


def proof(path,elements,tex):
    faces=geometry(elements)
    lights=lighting(faces)
    page=Image.new('RGB',(2020,1590),'#e6e9e8')
    draw=ImageDraw.Draw(page)
    def text(pos,s,size=23,color='#434e4e',zh=False):
        fonts=['C:/Windows/Fonts/msyhbd.ttc' if zh else 'C:/Windows/Fonts/bahnschrift.ttf',
               'DejaVuSans.ttf']
        for name in fonts:
            try:
                f=ImageFont.truetype(name,size)
                break
            except OSError:
                f=ImageFont.load_default()
        draw.text(pos,s,font=f,fill=color)
    def view(cx,cy,az,el,span,shadow=0):
        pic=render(faces,tex,lights,az,el,span)
        w,h=pic.size
        if shadow:
            v,u=np.ogrid[:h,:w]
            shade=np.exp(-((u/w-.576)/.261)**2-((v/h-.804)/.112)**2)*.36
            ground=np.array([230,233,232])*(1-shade[:,:,None])
            page.paste(Image.fromarray(ground.astype(np.uint8)),(cx-w//2,cy-h//2))
        page.paste(pic,(cx-w//2,cy-h//2),pic)
    for line in [(64,144,1956,144),(1244,182,1244,1519),(1290,798,1956,798),(64,1040,1194,1040)]:
        draw.line(line,fill='#b6c1bf',width=2)
    text((64,45),'两栖双联小炮塔',53,zh=True)
    text((504,74),'12.7 mm    +    40 mm',28)
    text((1610,78),'AMPHIBIOUS DUAL TURRET',26)
    view(621,595,41,26,1000,1)
    for x,y,t in [(64,184,'01    /    ISOMETRIC'),(1292,184,'02    /    SIDE'),(1292,841,'03    /    TOP'),(64,1084,'04    /    FRONT')]:
        text((x,y),t,23,'#5d7162')
    view(1621,486,90,0,637)
    view(1621,1190,90,90,637)
    view(571,1305,0,0,554)
    text((917,1256),'BASE    20 × 20 px',24)
    text((917,1300),'1 BLOCK    /    16 px',21)
    path.parent.mkdir(parents=True,exist_ok=True)
    page.save(path)
    print('Preview',path)
    # Frame each barrel from its unobstructed outer side, retaining the actual mount.
    close=Image.new('RGB',(1780,1390),'#e6e9e8')
    for i,(az,el,center,scale,caption) in enumerate([
            (-46,14,(-3.25,9,-16.48),268,'01    /    12.7 mm'),
            (50,10,(10.45,9.10,-11.19),211,'02    /    40 mm')]):
        pic=render(faces,tex,lights,az,el,0,(center,scale,3560,1380))
        if not i:
            pic=pic.transpose(Image.Transpose.FLIP_LEFT_RIGHT)
        close.paste(pic,(0,i*700),pic)
        draw=ImageDraw.Draw(close)
        draw.rectangle((24,24+i*700,334,89+i*700),fill='#e6e9e8')
        draw.text((44,40+i*700),caption,font=ImageFont.truetype(
            'C:/Windows/Fonts/bahnschrift.ttf' if Path('C:/Windows/Fonts/bahnschrift.ttf').exists() else 'DejaVuSans.ttf',
            32),fill='#434e4e')
    close.save(path.with_name(path.stem+'_barrels.png'))


if __name__=='__main__':
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--preview',type=Path)
    args=parser.parse_args()
    export()
    data=validate()
    if args.preview:
        proof(args.preview,*data)
