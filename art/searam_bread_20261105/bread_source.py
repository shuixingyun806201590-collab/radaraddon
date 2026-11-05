"""Import the actual CiwsTurretModel cubes/poses/UVs, with no approximated redraw."""
from pathlib import Path
import hashlib, re, uuid
import numpy as np

ROOT=Path(__file__).resolve().parents[2]
JAVA=ROOT/'src/main/java/com/yourname/radaraddon/client/model/CiwsTurretModel.java'
TEXTURE=ROOT/'src/main/resources/assets/radaraddon/textures/entities/jin_fang_pao_shi_ti_.png'
GLOW=TEXTURE.with_name('jin_fang_pao_shi_ti_fa_guang_.png')

def nums(text):return [float(s.strip().rstrip('fFdD')) for s in text.split(',')]
def rot(angles):
    x,y,z=angles;cx,sx=np.cos(x),np.sin(x);cy,sy=np.cos(y),np.sin(y);cz,sz=np.cos(z),np.sin(z)
    return np.array([[cz,-sz,0],[sz,cz,0],[0,0,1]])@np.array([[cy,0,sy],[0,1,0],[-sy,0,cy]])@np.array([[1,0,0],[0,cx,-sx],[0,sx,cx]])
def ident(name):return str(uuid.uuid5(uuid.NAMESPACE_URL,'radaraddon:searam-bread-study:'+name))

def import_source(m):
    source=JAVA.read_text();transforms={'partdefinition':np.eye(4)};group_by_var={};group_by_name={};elements={};records=[]
    pattern=r'(?:PartDefinition\s+(\w+)\s*=\s*)?(\w+)\s*\.addOrReplaceChild\(\s*"([^"]+)",\s*(.*?),\s*PartPose\.(offsetAndRotation|offset)\(([^;]+?)\)\);'
    for match in re.finditer(pattern,source,re.S):
        var,parent,name,builder,kind,pose=match.groups();vals=nums(pose);local=np.eye(4);local[:3,3]=vals[:3]
        if kind=='offsetAndRotation':local[:3,:3]=rot(vals[3:])
        world=transforms[parent]@local
        if var:transforms[var]=world
        origin=world[:3,3].copy();origin[1]=24-origin[1]
        # Static source rotations are baked into this group's mesh, preserving
        # the absolute pivot for new yaw/pitch animation without negative scale.
        g=m.group('bread_'+name,group_by_var.get(parent),origin/16)
        if var:group_by_var[var]=g
        group_by_name[name]=g
        boxpattern=r'\.texOffs\((\d+),\s*(\d+)\)\s*\.addBox\(([-\d.fF,\s]+),\s*new CubeDeformation\(([-\d.fF]+)\)\)'
        for index,box in enumerate(re.finditer(boxpattern,builder)):
            u,v=int(box[1]),int(box[2]);x,y,z,w,h,depth=nums(box[3]);inflate=float(box[4].rstrip('fF'))
            lo=np.array([x,y,z])-inflate;hi=np.array([x+w,y+h,z+depth])+inflate
            x0,y0,z0=lo;x1,y1,z1=hi
            points=np.array([[x0,y0,z0],[x1,y0,z0],[x1,y1,z0],[x0,y1,z0],
                             [x0,y0,z1],[x1,y0,z1],[x1,y1,z1],[x0,y1,z1]])
            points=points@world[:3,:3].T+world[:3,3];points[:,1]=24-points[:,1]
            a=u+depth;b=a+w;c=b+w;d=b+depth;e=d+w;top=v;mid=v+depth;bottom=mid+h
            specs=[('down',[5,4,0,1],(a,top,b,mid)),('up',[2,3,7,6],(b,mid,c,top)),
                   ('west',[0,4,7,3],(u,mid,a,bottom)),('north',[1,0,3,2],(a,mid,b,bottom)),
                   ('east',[5,1,2,6],(b,mid,d,bottom)),('south',[4,5,6,7],(d,mid,e,bottom))]
            faces={}
            for face,keys,(U,V,W,H) in specs:
                # ModelPart.Polygon remaps [0..3] to [(u2,v1),(u1,v1),(u1,v2),(u2,v2)].
                uv=dict(zip(map(str,keys),[[W,V],[U,V],[U,H],[W,H]]))
                faces[face]={'vertices':list(map(str,reversed(keys))),'uv':uv,'texture':0}
            key=f'{name}_{index}';uid=ident(key)
            item={'name':'bread_'+key,'uuid':uid,'type':'mesh','origin':[0,0,0],'rotation':[0,0,0],
                  'vertices':{str(i):p.tolist() for i,p in enumerate(points)},'faces':faces,
                  'visibility':True,'export':True,'source_part':name,'source_index':index}
            m.elements.append(item);g['children'].append(uid);elements[key]=item
            records.append({'key':key,'texture_offset':[u,v],'local_box':[x,y,z,w,h,depth],
                            'inflation':inflate,'world_vertices_model_units':points.tolist()})
    assert len(elements)==source.count('.addBox(')==21
    return group_by_name,elements,records

def evidence(records):
    return {'baseline':'032ced36449445789ee67157410c23efd9c41c36',
            'sources':{str(p.relative_to(ROOT)):hashlib.sha256(p.read_bytes()).hexdigest() for p in [JAVA,TEXTURE,GLOW]},
            'source_cube_count':len(records),'conversion':'Y_up = 24 - Java_Y; X/Z retained; winding reversed; no negative scale',
            'uv':'ModelPart.Cube box UV and Polygon corner order; inflation changes geometry only',
            'cubes':records}
