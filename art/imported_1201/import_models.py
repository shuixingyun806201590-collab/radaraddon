"""Read contributed Blockbench mesh/embedded textures; never run archive contents.

Units: one Minecraft block = one metre. Keep authored faces and UVs; calibrate
longitudinal length and body diameter independently (source exports are squashed).
The textures are copied unchanged into padded atlas cells, without repainting.
"""
from pathlib import Path
import argparse, base64, hashlib, io, json, math, zipfile
from PIL import Image

ROOT = Path(__file__).resolve().parents[2]
ASSETS = ROOT / 'src/main/resources/assets/radaraddon'

def write(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, ensure_ascii=False, separators=(',', ':'))+'\n', encoding='utf-8')

def normal(points):
    a = [points[1][i]-points[0][i] for i in range(3)]
    b = [points[2][i]-points[0][i] for i in range(3)]
    n = [a[1]*b[2]-a[2]*b[1], a[2]*b[0]-a[0]*b[2], a[0]*b[1]-a[1]*b[0]]
    length = math.sqrt(sum(v*v for v in n))
    return [v/length for v in n] if length > 1e-12 else [0, 1, 0]

def convert(package, name, ident, length, diameter, body_texture):
    with zipfile.ZipFile(package) as archive:
        data = json.loads(archive.read(name+'.bbmodel'))
    mesh, = data['elements']
    assert mesh['type'] == 'mesh' and not any(mesh.get('rotation', [0,0,0]))
    vertices = mesh['vertices']
    bounds = [(min(a), max(a)) for a in zip(*vertices.values())]
    center = [(a+b)/2 for a,b in bounds]
    body = [vertices[v] for f in mesh['faces'].values() if f['texture'] == body_texture for v in f['vertices']]
    body_width = max(v[2] for v in body)-min(v[2] for v in body)
    axial, radial = length/(bounds[0][1]-bounds[0][0]), diameter/body_width
    atlas = Image.new('RGBA', (128, 16))
    slots = []
    for i,t in enumerate(data['textures']):
        image = Image.open(io.BytesIO(base64.b64decode(t['source'].split(',',1)[1]))).convert('RGBA')
        assert image.size == (8,8)
        # Four-pixel gutters; nearest edge colour remains valid at atlas filtering boundaries.
        atlas.paste(image.resize((16,16), Image.Resampling.NEAREST), (i*16,0))
        atlas.paste(image, (i*16+4,4))
        slots.append((t.get('uv_width',data['resolution']['width']),t.get('uv_height',data['resolution']['height'])))
    tex = ASSETS/'textures/sam'/f'{ident}.png';tex.parent.mkdir(parents=True,exist_ok=True);atlas.save(tex)
    points = {k: ((v[0]-center[0])*axial,(v[1]-center[1])*radial,(v[2]-center[2])*radial) for k,v in vertices.items()}
    quads, faces = [], []
    for f in mesh['faces'].values():
        ids = f['vertices']; texture = f['texture']; uw,vh = slots[texture]
        uv = {k: [(texture*16+4+f['uv'][k][0]/uw*8)/128, (4+f['uv'][k][1]/vh*8)/16] for k in ids}
        split = [ids] if len(ids) <= 4 else [[ids[0],ids[i],ids[i+1]] for i in range(1,len(ids)-1)]
        for face in split:
            if len(face) < 3: continue
            p = [(-points[k][2],-points[k][0],points[k][1]) for k in face]
            n = normal(p); q = []
            for i in list(range(len(face)))+([2] if len(face)==3 else []):
                q += [*p[i], *uv[face[i]], *n]
            quads.append([round(x,7) for x in q]); faces.append((face, uv))
    node = dict(name='body',cell=-1,p=[0,0,0],r=[0,0,0],q=quads,children=[],ready=dict(p=[],r=[],s=[]),launch=dict(p=[],r=[],s=[]))
    write(ASSETS/'sam_models'/f'{ident}.json', {'source':name+'.bbmodel','nodes':[node]})
    # Same asset as a Forge OBJ for the existing bread AAM item/flight renderer.
    for mounted in (False,True):
        objname = ident+('_mounted' if mounted else '')
        folder = ASSETS/'models/custom/air_rounds';folder.mkdir(parents=True,exist_ok=True)
        mount_y = .5625-diameter/2-.025 if mounted else .5
        lines=[f'mtllib radaraddon:models/custom/air_rounds/{objname}.mtl','o body','usemtl exterior']
        indices={k:i for i,k in enumerate(points,1)}
        for x,y,z in points.values(): lines.append('v %.7f %.7f %.7f'%(.5+z,mount_y+y,.5-x))
        uv_index=0
        for face,uv in faces:
            refs=[]
            for k in face:
                u,v=uv[k];lines.append('vt %.7f %.7f'%(u,1-v));uv_index+=1;refs.append(f'{indices[k]}/{uv_index}')
            lines.append('f '+' '.join(refs))
        (folder/f'{objname}.obj').write_text('\n'.join(lines)+'\n',encoding='ascii')
        (folder/f'{objname}.mtl').write_text(f'newmtl exterior\nKd 1 1 1\nd 1\nmap_Kd radaraddon:sam/{ident}\n',encoding='ascii')
        write(folder/f'{objname}.json',dict(loader='forge:obj',model=f'radaraddon:models/custom/air_rounds/{objname}.obj',automatic_culling=False,flip_v=True,shade_quads=True,textures={'particle':f'radaraddon:sam/{ident}'}))
    return dict(source=str(package),sha256=hashlib.sha256(package.read_bytes()).hexdigest(),source_bounds=bounds,source_faces=len(mesh['faces']),exported_faces=len(quads),length=length,body_diameter=diameter,axial_scale=axial,radial_scale=radial,textures=[t['name'] for t in data['textures']])

if __name__ == '__main__':
    parser=argparse.ArgumentParser();parser.add_argument('downloads',type=Path);args=parser.parse_args()
    result={}
    for name,ident,length,diameter,body in [('R73','light_ir_c',2.9,.17,1),('AGM84D','air_medium_antiship',3.8,.343,0)]:
        result[ident]=convert(args.downloads/(name+'_Model.zip'),name,ident,length,diameter,body)
    write(Path(__file__).parent/'manifest.json',result)
    print(json.dumps(result,ensure_ascii=False,indent=2))
