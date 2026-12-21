"""Export neutral-pose GLBs, preserving the game meshes, material atlases and part pivots."""
import json, math, struct, sys, zipfile
from pathlib import Path

here=Path(__file__).resolve().parent
root=here if (here/'sam_models').exists() else here.parents[2]/'src/main/resources/assets/radaraddon'
poses=json.loads(Path(sys.argv[1]).read_text())[68][1][1:]
parts=['tow_mount','tow_leg','tow_foot','tow_tube']
def padded(b,fill=b'\0'):
    return b+fill*(-len(b)%4)

def export(instances):
    g=dict(asset=dict(version='2.0'),scene=0,scenes=[dict(nodes=[])],nodes=[],meshes=[],
           bufferViews=[],accessors=[],materials=[],images=[],textures=[],
           samplers=[dict(magFilter=9728,minFilter=9728)])
    blob=bytearray()
    def add(key,value):
        g[key].append(value)
        return len(g[key])-1
    def view(b):
        idx=add('bufferViews',dict(buffer=0,byteOffset=len(blob),byteLength=len(b)))
        blob.extend(padded(b))
        return idx
    def attr(rows):
        width=len(rows[0])
        raw=b''.join(struct.pack('<'+'f'*width,*r) for r in rows)
        a=dict(bufferView=view(raw),componentType=5126,type='VEC'+str(width),count=len(rows))
        if width==3:
            cols=list(zip(*struct.iter_unpack('<fff',raw)))
            a.update(min=list(map(min,cols)),max=list(map(max,cols)))
        return add('accessors',a)
    cache={}
    for name,x,y,z,yaw,pitch in instances:
        a,b=math.radians(yaw)*.5,math.radians(pitch)*.5
        node=dict(name=name,translation=[x/32,y/32,z/32],rotation=[
            math.cos(a)*math.sin(b),math.sin(a)*math.cos(b),-math.sin(a)*math.sin(b),math.cos(a)*math.cos(b)],children=[])
        g['scenes'][0]['nodes'].append(add('nodes',node))
        if name not in cache:
            png=(root/f'textures/sam/field_{name}.png').read_bytes()
            img=add('images',dict(bufferView=view(png),mimeType='image/png'))
            tex=add('textures',dict(sampler=0,source=img))
            mat=add('materials',dict(name=name,pbrMetallicRoughness=dict(
                baseColorTexture=dict(index=tex),metallicFactor=0,roughnessFactor=.88)))
            src=json.loads((root/f'sam_models/field_{name}.json').read_text())['nodes'][0]
            cache[name]=[]
            for bone in [src]+src['children']:
                if not bone['q']:continue
                assert not bone['children'] and not any(bone['p']+bone['r'])
                rows=[]
                for f in bone['q']:
                    assert len(f)==32 and all(map(math.isfinite,f))
                    for tri in [(0,1,2),(0,2,3)]:
                        p,q,r=[f[j*8:j*8+8] for j in tri]
                        u=[q[j]-p[j] for j in range(3)]
                        v=[r[j]-p[j] for j in range(3)]
                        cross=[u[j-2]*v[j-1]-v[j-2]*u[j-1] for j in range(3)]
                        assert sum(x*y for x,y in zip(cross,p[5:]))>1e-10,(name,bone['name'])
                        rows.extend([p,q,r])
                assert all(0<=p[3]<=1 and 0<=p[4]<=1 and abs(math.hypot(*p[5:])-1)<1e-5 for p in rows)
                attrs=dict(POSITION=attr([p[:3] for p in rows]),NORMAL=attr([p[5:] for p in rows]),
                           TEXCOORD_0=attr([p[3:5] for p in rows]))
                mesh=add('meshes',dict(name=bone['name'],primitives=[dict(attributes=attrs,material=mat)]))
                cache[name].append(dict(name=bone['name'],mesh=mesh))
        node['children'].extend(add('nodes',m) for m in cache[name])
    g['buffers']=[dict(byteLength=len(blob))]
    desc=padded(json.dumps(g,separators=(',',':')).encode(),b' ')
    return struct.pack('<4sIII4s',b'glTF',2,28+len(desc)+len(blob),len(desc),b'JSON')+desc+struct.pack('<I4s',len(blob),b'BIN\0')+blob

with zipfile.ZipFile(sys.argv[2],'w',zipfile.ZIP_DEFLATED) as out:
    for name,part in [('s12','s12_mag'),('1897','1897_slide'),('fal','fal_mag')]:
        out.writestr(name+'.glb',export([(key,0,0,0,0,0) for key in (name,part)]))
    out.writestr('tow.glb',export([(parts[k],*values) for k,*values in poses]))
    for folder,ext in [('sam_models','json'),('textures/sam','png')]:
        for path in sorted((root/folder).glob('field_*.'+ext)):
            out.write(path,path.relative_to(root).as_posix())
    for name in ('models.py','export.py'):
        out.write(Path(__file__).with_name(name),name)
    out.write(sys.argv[1],'poses.json')
    out.writestr('说明.txt','战区装备 75\n四个 GLB 为静态模型，可直接导入 Blender。手持武器沿负 Z 朝前，使用游戏骨架原点。\n'
        'sam_models 与 textures 为游戏原文件。解压后可在本目录运行 python models.py 重新生成（需安装 Pillow），再运行 python export.py poses.json 新装备.zip。\n'
        'poses.json 为游戏姿态采样。完整架设动作请看配套 HTML。面包重机枪使用整合包现有模型，本压缩包只含四个新模型。\n')
with zipfile.ZipFile(sys.argv[2]) as z:
    assert z.testzip() is None
    for name in ('s12','fal','1897','tow'):
        glb=z.read(name+'.glb')
        magic,version,total,size=struct.unpack_from('<4sIII',glb)
        assert magic==b'glTF' and version==2 and len(glb)==total
        data=json.loads(glb[20:20+size])
        assert 28+size+data['buffers'][0]['byteLength']==total
        print(name,len(data['nodes']),'nodes',total,'bytes')
