"""Offline orthographic rasterization of the shipped mesh UVs and the mod's original block rail."""
from pathlib import Path
import json
import math
import numpy as np
from PIL import Image, ImageDraw, ImageFont

HERE = Path(__file__).resolve().parent
ASSETS = HERE.parents[1] / "src/main/resources/assets/radaraddon"
MODEL = ASSETS / "models/custom/air_rounds"
SCALE = 2


def mesh(name):
    vertices, uvs, normals, faces = [], [], [], []
    for line in (MODEL/(name+".obj")).read_text().splitlines():
        tok = line.split()
        if tok[0] == "v": vertices.append(list(map(float,tok[1:])))
        elif tok[0] == "vt": uvs.append(list(map(float,tok[1:])))
        elif tok[0] == "vn": normals.append(list(map(float,tok[1:])))
        elif tok[0] == "f":
            refs = [t.split("/") for t in tok[1:]]
            for i in range(1,len(refs)-1):
                face = [refs[0],refs[i],refs[i+1]]
                pts = np.array([vertices[int(f[0])-1] for f in face])
                uv = np.array([uvs[int(f[1])-1] for f in face])
                ns = np.array([normals[int(f[2])-1] for f in face]) if len(face[0])>2 else None
                faces.append((pts,uv,ns,0))
    return faces


def rail():
    src = json.loads((ASSETS/"models/custom/gua_jia_.json").read_text())
    # Minecraft FaceInfo vertex order for corners indexed as 4*x + 2*y + z.
    order = {"west":[2,0,1,3],"east":[7,5,4,6],"down":[1,0,4,5],
             "up":[2,3,7,6],"north":[6,4,0,2],"south":[3,1,5,7]}
    result=[]
    for e in src["elements"]:
        lo,hi=e["from"],e["to"]
        pts=np.array([[x,y,z] for x in (lo[0],hi[0]) for y in (lo[1],hi[1])
                      for z in (lo[2],hi[2])],dtype=float)
        if "rotation" in e:
            rot=e["rotation"]; axis="xyz".index(rot["axis"]); a=math.radians(rot["angle"])
            j,k=(axis+1)%3,(axis+2)%3
            pts-=rot["origin"]
            pts[:,[j,k]]=pts[:,[j,k]]@[[math.cos(a),math.sin(a)],[-math.sin(a),math.cos(a)]]
            pts+=rot["origin"]
        for side, face in e["faces"].items():
            p=pts[order[side]]/16
            u,v,r,b=np.array(face["uv"])/16
            uv=np.roll(np.array([[u,v],[u,b],[r,b],[r,v]]),-(face.get("rotation",0)//90),axis=0)
            for tri in ([0,1,2],[0,2,3]):
                result.append((p[tri],uv[tri],None,1))
    return result


def render(faces,textures,width,height,center,scale,camera):
    camera=np.asarray(camera,dtype=float);camera/=np.linalg.norm(camera)
    right=np.cross([0,1,0],camera);right/=np.linalg.norm(right);up=np.cross(camera,right)
    projection=np.array([right,-up,camera]).T
    w,h=width*SCALE,height*SCALE
    pix=np.full((h,w,3),[209,216,217],np.uint8);depth=np.full((h,w),-np.inf)
    light=np.array([.34,.84,-.38]);light/=np.linalg.norm(light)
    for pts,uv,ns,tex_id in faces:
        n=np.cross(pts[1]-pts[0],pts[2]-pts[0])
        if n@camera<=0:continue
        x,y,z=(((pts-center)@projection)*(scale*SCALE)+[w/2,h/2,0]).T
        i,j=max(0,int(x.min())),min(w-1,math.ceil(x.max()))
        k,m=max(0,int(y.min())),min(h-1,math.ceil(y.max()))
        if i>j or k>m:continue
        det=(y[1]-y[2])*(x[0]-x[2])+(x[2]-x[1])*(y[0]-y[2])
        if abs(det)<1e-7:continue
        gy,gx=np.mgrid[k:m+1,i:j+1]+.5
        a=((y[1]-y[2])*(gx-x[2])+(x[2]-x[1])*(gy-y[2]))/det
        b=((y[2]-y[0])*(gx-x[2])+(x[0]-x[2])*(gy-y[2]))/det
        weights=np.dstack((a,b,1-a-b))
        zz=weights@z;local=depth[k:m+1,i:j+1]
        mask=(weights.min(axis=2)>=-1e-6)&(zz>local+1e-7)
        if not mask.any():continue
        local[mask]=zz[mask];weights=weights[mask]
        texture=textures[tex_id];th,tw=texture.shape[:2]
        samples=np.clip((weights@uv*[tw,th]).astype(int),[0,0],[tw-1,th-1])
        color=texture[samples[:,1],samples[:,0]]
        if ns is None:
            shading=.75+.25*max(0,n@light/np.linalg.norm(n))
        else:
            blend=weights@ns
            shading=(.75+.25*np.maximum(0,(blend@light)/np.maximum(1e-10,np.linalg.norm(blend,axis=1))))[:,None]
        pix[k:m+1,i:j+1][mask]=np.clip(color*shading,0,255)
    return Image.fromarray(pix).resize((width,height),Image.Resampling.LANCZOS)


if __name__ == "__main__":
    page=Image.new("RGB",(1140,774),(247,248,247));d=ImageDraw.Draw(page)
    try:
        title=ImageFont.truetype("msyhbd.ttc",30);caption=ImageFont.truetype("msyh.ttc",17)
    except OSError:
        title=ImageFont.load_default(size=30);caption=ImageFont.load_default(size=17)
    d.text((29,14),"空空导弹 · 普通挂架",font=title,fill="#22323c")
    d.text((794,30),"弹身与尾翼局部",font=caption,fill="#42555e")
    mounts=rail()
    rt=np.asarray(Image.open(ASSETS/"textures/block/gua_jia_.png").convert("RGB"))
    for i,(name,label) in enumerate([("light_ir_a","轻型近距红外空空导弹一型"),
                                     ("light_ir_b","轻型近距红外空空导弹二型"),
                                     ("medium_radar_a","中型中距雷达空空导弹")]):
        top=69+i*229
        d.text((30,top),label,font=caption,fill="#263b46")
        body=mesh(name)
        skin=np.asarray(Image.open(ASSETS/f"textures/block/air_rounds/{name}.png").convert("RGB"))
        page.paste(render(body+mounts,[skin,rt],735,188,[.5,.64,.5],180,[1,.43,.18]),(28,top+30))
        page.paste(render(body,[skin],321,188,[.5,.50,1.46 if i<2 else 1.78],270,[1,.44,.32]),(791,top+30))
    page.save(HERE/"mounted.png")
