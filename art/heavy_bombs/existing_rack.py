"""Import the mod's existing empty rack; retain cuboids, rotations, texture and UVs."""
import hashlib,json,math
from pathlib import Path
import numpy as np
from PIL import Image

def append_rack(builder,mid,height):
    assets=Path(__file__).resolve().parents[2]/'src/main/resources/assets/radaraddon'
    model=assets/'models/custom/gua_jia_.json';texture=assets/'textures/block/gua_jia_.png'
    data=json.loads(model.read_text(encoding='utf8'));atlas=Image.open(texture).convert('RGBA')
    ox,oy=2,512-atlas.height-2
    assert builder.y+builder.row+3<oy
    builder.image.paste(atlas,(ox,oy))
    # Vanilla FaceInfo winding, paired with BlockFaceUV corner order.
    faces={'down':[0,1,2,3],'up':[4,5,6,7],'north':[7,2,1,4],
           'south':[5,0,3,6],'west':[4,1,0,5],'east':[6,3,2,7]}
    for index,e in enumerate(data['elements']):
        x0,y0,z0=e['from'];x1,y1,z1=e['to']
        v=np.array([[x0,y0,z1],[x0,y0,z0],[x1,y0,z0],[x1,y0,z1],
                    [x0,y1,z0],[x0,y1,z1],[x1,y1,z1],[x1,y1,z0]],float)
        rotation=e.get('rotation',{});angle=math.radians(rotation.get('angle',0));axis=rotation.get('axis','y')
        if angle:
            origin=np.array(rotation['origin']);i='xyz'.index(axis);j=(i+1)%3;k=(i+2)%3
            v-=origin
            if rotation.get('rescale',False):v[:,[j,k]]/=math.cos(angle)
            a=v[:,j].copy();b=v[:,k].copy();v[:,j]=a*math.cos(angle)-b*math.sin(angle);v[:,k]=a*math.sin(angle)+b*math.cos(angle);v+=origin
        v=(v-np.array([8,9,8]))/16
        v=np.stack((v[:,2]+mid,v[:,1]+height,-v[:,0]),axis=1)
        for face,settings in e['faces'].items():
            pts=v[faces[face]];normal=np.cross(pts[1]-pts[0],pts[2]-pts[0]);normal/=np.linalg.norm(normal)
            u0,v0,u1,v1=settings['uv'];uv=np.array([[u0,v0],[u0,v1],[u1,v1],[u1,v0]],float)
            uv=np.roll(uv,-settings.get('rotation',0)//90,axis=0)*np.array(atlas.size)/16+[ox,oy]
            f=np.array([[0,1,2],[0,2,3]])
            builder.parts.append(dict(group='existing_rack',tile=0,vertices=pts,faces=f,uv=uv[f],normals=np.repeat(normal[None,:],4,axis=0),original=1))
    return {'model':'radaraddon:custom/gua_jia_','block':'radaraddon:rack','texture':'radaraddon:block/gua_jia_',
            'elements':len(data['elements']),'scale':1,'model_sha256':hashlib.sha256(model.read_bytes()).hexdigest(),
            'texture_sha256':hashlib.sha256(texture.read_bytes()).hexdigest(),
            'native_to_art':'((z-8)/16+mid, (y-9)/16+height, -(x-8)/16)', 'mid':mid,'height':height}
