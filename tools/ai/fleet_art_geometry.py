"""Cuboid UV/preview utilities reused from the project Harpoon art generator. No game mutations."""

from pathlib import Path
import math
import numpy as np
from PIL import Image,ImageDraw,ImageFont
BOXES=[]
SIZE=256

def box(name, lo, hi, material="shell", group="airframe", rotation=0, origin=None):
    assert all(b > a for a, b in zip(lo, hi)), name
    BOXES.append(dict(name=name, lo=list(lo), hi=list(hi), material=material,
                      group=group, rotation=rotation, origin=list(origin or [0, 0, 0])))

def octagon(name, y0, y1, r, material="shell", group="airframe"):
    """Six intersecting cuboids yield an octagonal silhouette (no curved meshes)."""
    a = r * (math.sqrt(2) - 1)
    box(name + "_cross_x", [-r, y0, -a], [r, y1, a], material, group)
    box(name + "_cross_z", [-a, y0, -r], [a, y1, r], material, group)
    h = (r - a) / math.sqrt(2)
    for n, (sx, sz) in enumerate([(1, 1), (1, -1), (-1, 1), (-1, -1)]):
        x, z = sx * a, sz * a
        box(name + f"_bevel_{n}", [x-h, y0, z-h], [x+h, y1, z+h],
            material, group, 45, [x, 0, z])

def uv_faces(u,v,w,h,d):
    return {
        "east":[u,v+d,u+d,v+d+h],
        "north":[u+d,v+d,u+d+w,v+d+h],
        "west":[u+d+w,v+d,u+2*d+w,v+d+h],
        "south":[u+2*d+w,v+d,u+2*d+2*w,v+d+h],
        "up":[u+d,v,u+d+w,v+d],
        "down":[u+d+w,v,u+d+2*w,v+d],
    }

def world_points(b):
    x0,y0,z0=b['lo'];x1,y1,z1=b['hi']
    points=np.array([[x0,y0,z0],[x1,y0,z0],[x1,y1,z0],[x0,y1,z0],
                     [x0,y0,z1],[x1,y0,z1],[x1,y1,z1],[x0,y1,z1]],float)
    angle=math.radians(b['rotation']);c,s=math.cos(angle),math.sin(angle)
    rot=np.array([[c,0,s],[0,1,0],[-s,0,c]])
    return (points-np.array(b['origin']))@rot.T+np.array(b['origin'])

FACES={"north":[1,0,3,2],"south":[4,5,6,7],"east":[5,1,2,6],
       "west":[0,4,7,3],"up":[3,7,6,2],"down":[0,1,5,4]}

def f(x):
    return f'{x:.6f}F'

def render(im, view, width, height, booster=True, horizontal=True, framing_points=None):
    # Orthographic z-buffer, actual exported geometry and UV atlas. No generated mockup.
    direction=np.array(view,dtype=float);direction/=np.linalg.norm(direction)
    preferred=np.array([0.,1.,0.])
    if abs(np.dot(preferred,direction))>.95:preferred=np.array([0.,0.,1.])
    right=np.cross(preferred,direction);right/=np.linalg.norm(right)
    up=np.cross(direction,right)
    # Place the long axis left-to-right for side/oblique plates.
    if horizontal and abs(direction[1])<.95:right,up=up,-right
    basis=np.stack([right,up,direction]);active=[b for b in BOXES if booster or b['group']!='booster']
    pts=(np.asarray(framing_points)@basis.T if framing_points is not None else np.concatenate([world_points(b)@basis.T for b in active]));lo=pts.min(0);hi=pts.max(0)
    scale=min((width-80)/(hi[0]-lo[0]),(height-75)/(hi[1]-lo[1]));center=(hi+lo)/2
    pixels=np.zeros((height,width,3),dtype=np.uint8)
    for yy in range(height):pixels[yy,:,:]=[18+int(5*yy/height),28+int(5*yy/height),37+int(7*yy/height)]
    depth=np.full((height,width),-np.inf);tex=np.asarray(im)
    light=np.array([-.45,.7,1.]);light/=np.linalg.norm(light)
    for b in active:
        wp=world_points(b);p=wp@basis.T;p[:,:2]=(p[:,:2]-center[:2])*[scale,-scale]+[width/2,height/2]
        for face,ids in FACES.items():
            verts=p[ids];normal=np.cross(wp[ids[1]]-wp[ids[0]],wp[ids[2]]-wp[ids[0]])
            normal/=np.linalg.norm(normal)
            if np.dot(normal,direction)<=0:continue
            shade=.62+.38*max(0,np.dot(normal,light))
            u0,v0,u1,v1=b['faces'][face];uv=np.array([[u0,v1],[u1,v1],[u1,v0],[u0,v0]])
            for ids3 in [(0,1,2),(0,2,3)]:
                t=verts[list(ids3)];tu=uv[list(ids3)]
                x0=max(0,int(np.floor(t[:,0].min())));x1=min(width-1,int(np.ceil(t[:,0].max())))
                y0=max(0,int(np.floor(t[:,1].min())));y1=min(height-1,int(np.ceil(t[:,1].max())))
                if x0>x1 or y0>y1:continue
                den=(t[1,1]-t[2,1])*(t[0,0]-t[2,0])+(t[2,0]-t[1,0])*(t[0,1]-t[2,1])
                if abs(den)<1e-9:continue
                yy,xx=np.mgrid[y0:y1+1,x0:x1+1];xx=xx+.5;yy=yy+.5
                w0=((t[1,1]-t[2,1])*(xx-t[2,0])+(t[2,0]-t[1,0])*(yy-t[2,1]))/den
                w1=((t[2,1]-t[0,1])*(xx-t[2,0])+(t[0,0]-t[2,0])*(yy-t[2,1]))/den;w2=1-w0-w1
                z=w0*t[0,2]+w1*t[1,2]+w2*t[2,2]
                mask=(w0>=-1e-7)&(w1>=-1e-7)&(w2>=-1e-7)&(z>depth[y0:y1+1,x0:x1+1]+1e-7)
                u=np.clip((w0*tu[0,0]+w1*tu[1,0]+w2*tu[2,0]).astype(int),0,SIZE-1)
                v=np.clip((w0*tu[0,1]+w1*tu[1,1]+w2*tu[2,1]).astype(int),0,SIZE-1)
                color=tex[v,u];mask &=color[:,:,3]>0
                pixels[y0:y1+1,x0:x1+1][mask]=(color[:,:,:3]*shade).astype(np.uint8)[mask]
                depth[y0:y1+1,x0:x1+1][mask]=z[mask]
    return Image.fromarray(pixels)

def font(size):
    for name in ['C:/Windows/Fonts/segoeui.ttf','C:/Windows/Fonts/arial.ttf']:
        if Path(name).exists():return ImageFont.truetype(name,size)
    return ImageFont.load_default()
