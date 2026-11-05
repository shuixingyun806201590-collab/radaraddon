"""Native mesh preview with a separate fullbright, pixel-bloom FX buffer.
Demonstrates an emission material; it is not a Minecraft renderer implementation.
"""
import inspect
import numpy as np
from PIL import Image,ImageFilter
import build_laser as prior
s=prior.s

def render(d,im,view,size=(1100,660),clip=None,t=0,bounds=None):
    src=inspect.getsource(s.core.render).replace('def render(','def raster(')
    src=src.replace('if abs(direction[1])<.95:right,up=up,-right','if False:right,up=up,-right')
    src=src.replace('pts=np.concatenate([world_points(b)@basis.T for b in active])','pts=CAMERA_POINTS@basis.T')
    src=src.replace('[18+int(5*yy/height),28+int(5*yy/height),37+int(7*yy/height)]','[220-int(12*yy/height),227-int(12*yy/height),230-int(12*yy/height)]')
    src=src.replace('for face,ids in FACES.items():',"for face,ids in b.get('face_indices',FACES).items():")
    src=src.replace('uv=np.array([[u0,v1],[u1,v1],[u1,v0],[u0,v0]])','uv=np.array(uvcoords(b,face))')
    src=src.replace('for ids3 in [(0,1,2),(0,2,3)]:','for ids3 in [(0,i,i+1) for i in range(1,len(ids)-1)]:')
    src=src.replace('shade=.62+.38*max(0,np.dot(normal,light))',"shade=1.0 if b['name'].startswith('demo_') else .76+.24*max(0,np.dot(normal,light))")
    src=src.replace('depth=np.full((height,width),-np.inf);tex=np.asarray(im)','emission=np.zeros_like(pixels)\n    depth=np.full((height,width),-np.inf);tex=np.asarray(im)')
    src=src.replace('depth[y0:y1+1,x0:x1+1][mask]=z[mask]',"emission[y0:y1+1,x0:x1+1][mask]=color[:,:,:3][mask] if b['name'].startswith('demo_') else 0\n                depth[y0:y1+1,x0:x1+1][mask]=z[mask]")
    src=src.replace('return Image.fromarray(pixels)','return bloom(pixels,emission)')
    boxes=s.scene(d,clip,t);env=dict(s.core.__dict__)
    env.update(SIZE=512,BOXES=boxes,world_points=lambda b:b['_points'],uvcoords=s.uvcoords,
        CAMERA_POINTS=np.concatenate([b['_points'] for b in boxes]) if bounds is None else bounds,bloom=bloom)
    exec(src,env);return env['raster'](im,view,*size)

def bloom(pixels,emission):
    if not emission.any():return Image.fromarray(pixels)
    h,w=pixels.shape[:2]
    # Glow is coarse and stepped. Geometry and surface textures remain nearest-neighbour.
    small=Image.fromarray(emission).resize((max(1,w//4),max(1,h//4)),Image.Resampling.BOX)
    halo=small.filter(ImageFilter.BoxBlur(2)).resize((w,h),Image.Resampling.NEAREST)
    bright=np.asarray(halo,dtype=float)*np.array([.16,.27,.34])
    return Image.fromarray(np.clip(pixels.astype(float)+bright,0,255).astype('uint8'))
