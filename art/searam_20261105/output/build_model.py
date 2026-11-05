"""SeaRAM exterior game asset, adapted from the user's current Bread CIWS.
Run with Python 3 + numpy + Pillow + shapely. Coordinates: 16 units/block, Y up, -Z front.
"""
from pathlib import Path
import base64, copy, hashlib, json, math, shutil, uuid
import numpy as np
from shapely.geometry import Polygon
from shapely.ops import triangulate

P=Path(__file__).resolve().parent
S=P.parent/'source'
SRC=json.loads((S/'ciws_source_geometry.json').read_text())
REG=json.loads((P/'UVregions.json').read_text())
REG=REG.get('regions',REG)
def rect(name):
    v=REG[name]
    if isinstance(v,dict):v=v.get('rect',v.get('xywh'))
    return v
def uid(name):return str(uuid.uuid5(uuid.NAMESPACE_URL,'radaraddon:searam:20261105:'+name))
def sha(b):return hashlib.sha1(f'blob {len(b)}\0'.encode()+b).hexdigest()
for key,out in [('texture','bread_ciws.png'),('emissive_texture','bread_ciws_glow.png')]:
    b=(S/SRC[key]['path']).read_bytes();assert sha(b)==SRC[key]['git_blob_sha'];(P/out).write_bytes(b)

class Model:
    def __init__(self,name):self.name=name;self.elements=[];self.groups={};self.roots=[]
    def group(self,name,parent=None,origin=(0,0,0)):
        g=dict(name=name,uuid=uid(self.name+'/'+name),origin=list(origin),rotation=[0,0,0],children=[],export=True,visibility=True)
        self.groups[name]=g
        (self.groups[parent]['children'] if parent else self.roots).append(g)
        return g
    def mesh(self,name,vertices,faces,parent,tile='shell_side',tid=1,uvs=None,source=None):
        verts={f'v{i}':list(map(float,p)) for i,p in enumerate(vertices)};out={}
        for i,f in enumerate(faces):
            pts=np.array([vertices[k] for k in f],float)
            if uvs is not None:uv=uvs[i]
            else:
                normal=np.cross(pts[1]-pts[0],pts[2]-pts[0]);axis=int(np.argmax(abs(normal)))
                axes=[k for k in range(3) if k!=axis]
                xy=pts[:,axes].copy();xy[:,1]*=-1
                lo=xy.min(0);span=xy.max(0)-lo;x,y,w,h=rect(tile)
                uv=(xy-lo)/np.maximum(span,1e-8)*[w,h]+[x,y]
            out[str(i)]={'vertices':[f'v{k}' for k in f],'uv':{f'v{k}':list(map(float,v)) for k,v in zip(f,uv)},'texture':tid}
        e=dict(name=name,uuid=uid(self.name+'/'+name),type='mesh',origin=[0,0,0],rotation=[0,0,0],vertices=verts,faces=out,export=True,visibility=True)
        if source:e['original_source_cube']=source
        self.elements.append(e);self.groups[parent]['children'].append(e['uuid']);return e
    def box(self,name,lo,hi,parent,tile='shell_side'):
        x,y,z=lo;X,Y,Z=hi
        return self.mesh(name,[(x,y,z),(X,y,z),(X,Y,z),(x,Y,z),(x,y,Z),(X,y,Z),(X,Y,Z),(x,Y,Z)],
          [(0,3,2,1),(4,5,6,7),(0,4,7,3),(1,2,6,5),(0,1,5,4),(3,7,6,2)],parent,tile)
    def data(self):
        tex=[]
        for i,(name,size) in enumerate([('bread_ciws.png',256),('searam_module.png',128)]):
            tex.append(dict(name=name,uuid=uid(name),id=str(i),width=size,height=size,uv_width=size,uv_height=size,
              mode='bitmap',saved=True,path=name,relative_path=name,source='data:image/png;base64,'+base64.b64encode((P/name).read_bytes()).decode()))
        return dict(meta=dict(format_version='4.10',model_format='free',box_uv=False),name=self.name,
          model_identifier=self.name,resolution=dict(width=256,height=256),elements=self.elements,outliner=self.roots,textures=tex,animations=[])

def rotation(v):
    x,y,z=v;cx,sx=math.cos(x),math.sin(x);cy,sy=math.cos(y),math.sin(y);cz,sz=math.cos(z),math.sin(z)
    return np.array([[cz,-sz,0],[sz,cz,0],[0,0,1]])@np.array([[cy,0,sy],[0,1,0],[-sy,0,cy]])@np.array([[1,0,0],[0,cx,-sx],[0,sx,cx]])
parts={p['name']:p for p in SRC['parts']};matrices={}
def transform(name):
    if name in matrices:return matrices[name]
    p=parts[name];m=np.eye(4);m[:3,:3]=rotation(p['rotation_radians']);m[:3,3]=p['pivot']
    if p['parent']:m=transform(p['parent'])@m
    matrices[name]=m;return m

def source_cube(c,p):
    x,y,z=np.array(c['origin'])-c['deform'];X,Y,Z=np.array(c['origin'])+c['size']+c['deform']
    pts=np.array([(x,y,z),(X,y,z),(X,Y,z),(x,Y,z),(x,y,Z),(X,y,Z),(X,Y,Z),(x,Y,Z)],float)
    M=transform(p['name']);pts=pts@M[:3,:3].T+M[:3,3];pts=pts*[-1,-1,1]+[0,24,0]
    # Minecraft ModelPart.Cube polygon order and its box-net UV layout, using uninflated dimensions.
    u,v=c['uv_offset'];w,h,d=c['size'];a=u;b=u+d;cc=b+w;dd=cc+d;ee=dd+w
    faces=[(5,4,0,1),(2,3,7,6),(0,4,7,3),(1,0,3,2),(5,1,2,6),(4,5,6,7)]
    bounds=[(b,v,cc,v+d),(cc,v+d,cc+w,v),(a,v+d,b,v+d+h),(b,v+d,cc,v+d+h),(cc,v+d,dd,v+d+h),(dd,v+d,ee,v+d+h)]
    uv=[[(U,V),(u0,V),(u0,V1),(U,V1)] for u0,V,U,V1 in bounds]
    return pts,faces,uv

source=Model('source_ciws');source.group('SOURCE_CIWS');source.group('base','SOURCE_CIWS');source.group('yaw','SOURCE_CIWS')
source.group('pitch','yaw',(0,24.5,0));source.group('gun','pitch',(0,24,-31.4167))
model=Model('searam');model.group('SEA_RAM');model.group('base','SEA_RAM');model.group('yaw','SEA_RAM');model.group('radar','yaw')
PIVOT=(0,24.5,-24);model.group('launcher_pitch','yaw',PIVOT)
retained=[];removed=[]
for part in SRC['parts']:
    for c in part['cubes']:
        vs,fs,uv=source_cube(c,part);g='base' if part['name']=='base' else 'gun' if part['name']=='gun' else 'pitch' if part['name']=='pitch' else 'yaw'
        source.mesh('original_'+c['name'],vs,fs,g,tid=0,uvs=uv,source=c['name'])
        if part['name']=='gun' or c['name'] in ('pitch_0','pitch_5'):removed.append(c['name']);continue
        g='base' if part['name']=='base' else 'radar' if c['name'] in ('pitch_2','pitch_6','pitch_7','pitch_8') else 'yaw'
        model.mesh('original_'+c['name'],vs,fs,g,tid=0,uvs=uv,source=c['name']);retained.append(c['name'])
assert len(retained)==13 and len(removed)==8

def octagon(cx,cy,r,n=12):return [(cx+math.cos(2*math.pi*i/n)*r,cy+math.sin(2*math.pi*i/n)*r) for i in range(n)]
def ring(name,cx,cy,z,outer,inner,depth,parent,tile='rim',n=12):
    a=octagon(cx,cy,outer,n);b=octagon(cx,cy,inner,n)
    vs=[(x,y,Z) for Z,loop in [(z,a),(z,b),(z+depth,b),(z+depth,a)] for x,y in loop];fs=[]
    for i in range(n):
        j=(i+1)%n
        fs.extend([(i,n+i,n+j,j),(n+i,2*n+i,2*n+j,n+j),(3*n+i,3*n+j,2*n+j,2*n+i),(i,j,3*n+j,3*n+i)])
    return model.mesh(name,vs,fs,parent,tile)
def disc(name,cx,cy,z,r,parent,tile='cap',n=12):
    vs=[(cx,cy,z)]+[(x,y,z) for x,y in octagon(cx,cy,r,n)]
    e=model.mesh(name,vs,[(0,(i+1)%n+1,i+1) for i in range(n)],parent,tile)
    # One texture across the whole disc; do not repeat a complete cap in each triangle wedge.
    x,y,w,h=rect(tile)
    for f in e['faces'].values():
        for key in f['vertices']:
            px,py,_=e['vertices'][key];f['uv'][key]=[x+(px-cx+r)/(2*r)*w,y+(cy+r-py)/(2*r)*h]
    return e

# A single long chamfered housing, with real recessed ports rather than protruding gun barrels.
outline=[(-10,17), (10,17),(11.5,18.5),(11.5,30.5),(10,32),(-10,32),(-11.5,30.5),(-11.5,18.5)]
front=-42;back=-14;vs=[(x,y,z) for z in [front,back] for x,y in outline]
for i in range(8):
    j=(i+1)%8;tile='shell_top' if i in (0,4) else 'bevel' if i in (1,3,5,7) else 'shell_side'
    model.mesh('housing_skin_'+str(i),[vs[k] for k in [i,j,8+j,8+i]],[(0,1,2,3)],'launcher_pitch',tile)
model.mesh('housing_rear',vs[8:],[(0,1,2),(0,2,3),(0,3,4),(0,4,5),(0,5,6),(0,6,7)],'launcher_pitch','shell_rear')
ports=[]
for y,xs in [(29,[-8.1,-2.7,2.7,8.1]),(24.5,[-5.4,0,5.4]),(20,[-8.1,-2.7,2.7,8.1])]:
    ports.extend([(x,y) for x in xs])
assert len(ports)==11
holes=[octagon(x,y,2.25) for x,y in ports];polygon=Polygon(outline,holes)
front_vertices=[];front_faces=[]
for tri in triangulate(polygon):
    if not polygon.covers(tri):continue
    pts=list(tri.exterior.coords)[:3];i=len(front_vertices);front_vertices.extend([(x,y,front) for x,y in pts]);front_faces.append((i+2,i+1,i))
e=model.mesh('front_plate_11_openings',front_vertices,front_faces,'launcher_pitch','shell_front')
# Shared planar front UV: each triangle samples its position on the same face, not a repeated whole tile.
rx,ry,rw,rh=rect('shell_front')
for f in e['faces'].values():
    for key in f['vertices']:
        x,y,_=e['vertices'][key];f['uv'][key]=[rx+(x+11.5)/23*rw,ry+(32-y)/15*rh]
for i,(x,y) in enumerate(ports,1):
    label=f'{i:02}';model.group('slot_'+label,'launcher_pitch',(x,y,front))
    ring('port_rim_'+label,x,y,front-.04,2.25,1.96,.5,'launcher_pitch')
    ring('port_liner_'+label,x,y,front+.46,1.96,1.84,3.8,'launcher_pitch','dark')
    disc('port_shadow_'+label,x,y,front+4.3,1.84,'launcher_pitch','dark')
    # Cap as a separate named part: filled/empty are asset states, not an invented folding door mechanism.
    model.group('cap_'+label,'launcher_pitch',(x,y,front+.5))
    disc('cover_'+label,x,y,front+.5,1.94,'cap_'+label)
    for a in [0,math.pi/2,math.pi,3*math.pi/2]:
        bx=x+1.62*math.cos(a);by=y+1.62*math.sin(a)
        model.box('cap_fastener_'+label+'_'+str(round(a,2)),(bx-.12,by-.12,front+.38),(bx+.12,by+.12,front+.49),'cap_'+label,'metal')
# Forward yoke adapters connect the original pillars to the new trunnion without moving the original model.
for side in [-1,1]:
    x=side*13
    model.box('support_arm_'+str(side),(x-1,22,-25.5),(x+1,27,-7),'yaw','shell_side')
    model.box('support_foot_'+str(side),(x-1.2,20.5,-11),(x+1.2,28.5,-6),'yaw','metal')
    # X-axis trunnion, octagonal; exterior only.
    n=12;vs=[(X,24.5+math.cos(i*2*math.pi/n)*2.45,-24+math.sin(i*2*math.pi/n)*2.45) for X in [side*11.4,side*14.2] for i in range(n)]
    fs=[(i,(i+1)%n,n+(i+1)%n,n+i) for i in range(n)]
    fs.extend([(0,i+1,i) for i in range(1,n-1)]);fs.extend([(n,n+i,n+i+1) for i in range(1,n-1)])
    if side<0:fs=[tuple(reversed(f)) for f in fs]
    model.mesh('trunnion_'+str(side),vs,fs,'yaw','metal')
    model.box('side_access_'+str(side),(side*11.5-.08,20.2,-34),(side*11.5+.08,28.7,-25),'launcher_pitch','shell_rear')
    model.box('side_vent_'+str(side),(side*11.5-.10,22,-23),(side*11.5+.10,28,-16),'launcher_pitch','vent')
# A restrained underside service cover; no fictitious recoil or gun rotation.
model.box('underside_service',(-6,16.65,-35),(6,17,-21),'launcher_pitch','shell_rear')
model.box('warning_marker',(-3,17.05,-42.06),(3,18.1,-42.02),'launcher_pitch','warning')

def clip(d,name,length,tracks):
    anim=dict(uuid=uid(name),name=name,loop='loop',override=False,length=length,snapping=30,animators={})
    for bone,frames in tracks.items():
        anim['animators'][model.groups[bone]['uuid']]={'name':bone,'type':'bone','keyframes':[
          # BB format <5 imports rotation X/Y with a sign conversion; match the repository's rig_support.clip convention.
          dict(channel='rotation',data_points=[dict(x=str(-v[0]),y=str(-v[1]),z=str(v[2]))],uuid=uid(name+bone+str(t)),time=t,interpolation='linear') for t,v in frames]}
    d['animations'].append(anim)
d=model.data();clip(d,'aim_demo',6,{'yaw':[(0,[0,0,0]),(2,[0,-35,0]),(4,[0,35,0]),(6,[0,0,0])],
  'launcher_pitch':[(0,[0,0,0]),(2,[35,0,0]),(4,[55,0,0]),(6,[0,0,0])]})
d['radaraddon_asset']={'source_commit':SRC['source_commit'],'retained_original_cubes':retained,'removed_original_cubes':removed,
 'launcher_count':11,'rows_top_to_bottom':[4,3,4],'status':'art_asset_not_registered','units_per_block':16,'front_axis':'-Z',
 'texture_reuse':'bread_ciws.png and glow are byte-identical source PNGs; added module uses a separate original-palette atlas'}
for name,doc in [('searam',d),('source_ciws',source.data())]:(P/(name+'.bbmodel')).write_text(json.dumps(doc,ensure_ascii=False,separators=(',',':')))
contract={'baseline':SRC['source_commit'],'model_units_per_block':16,'axes':{'up':'+Y','front':'-Z'},'origin':'deck center, lowest base y=0',
 'groups':{'base':'fixed; original cubes preserved','yaw':'Y rotation; radar and side supports follow','radar':'fixed relative to yaw; never follows launcher elevation','launcher_pitch':{'pivot':list(PIVOT),'axis':'+X','preview_range_degrees':[0,60]}},
 'slots':[{'name':f'slot_{i:02}','cap':f'cap_{i:02}','local_asset_position':[x,y,front],'forward':[0,0,-1]} for i,(x,y) in enumerate(ports,1)],
 'animations':{'aim_demo':'6 second reversible art demo; no real servo or weapon timing'},'reuse':d['radaraddon_asset'],
 'integration':'No registry, weapon firing, target selection, network, save format or CIWS replacement; future runtime must transform slots with the same yaw/elevation pose as the mesh.'}
(P/'integration_contract.json').write_text(json.dumps(contract,ensure_ascii=False,indent=2))
print(json.dumps({'retained':len(retained),'removed':removed,'ports':len(ports),'meshes':len(model.elements),'front_area':polygon.area,'front_triangles':len(front_faces)}))
