"""Native mesh preview with a separate fullbright, pixel-bloom FX buffer.
Demonstrates an emission material; it is not a Minecraft renderer implementation.
"""
import inspect
import numpy as np
from PIL import Image,ImageFilter
import build_laser as prior
s=prior.s

def render(d,im,view,size=(1100,660),clip=None,t=0,bounds=None,heat=0,particles=None):
    src=inspect.getsource(s.core.render).replace('def render(','def raster(')
    src=src.replace('if abs(direction[1])<.95:right,up=up,-right','if False:right,up=up,-right')
    src=src.replace('pts=np.concatenate([world_points(b)@basis.T for b in active])','pts=CAMERA_POINTS@basis.T')
    src=src.replace('[18+int(5*yy/height),28+int(5*yy/height),37+int(7*yy/height)]','[220-int(12*yy/height),227-int(12*yy/height),230-int(12*yy/height)]')
    src=src.replace('for face,ids in FACES.items():',"for face,ids in b.get('face_indices',FACES).items():")
    src=src.replace('uv=np.array([[u0,v1],[u1,v1],[u1,v0],[u0,v0]])','uv=np.array(uvcoords(b,face))')
    src=src.replace('for ids3 in [(0,1,2),(0,2,3)]:','for ids3 in [(0,i,i+1) for i in range(1,len(ids)-1)]:')
    src=src.replace('shade=.62+.38*max(0,np.dot(normal,light))',"shade=1.0 if b['name'].startswith('demo_') else max(.76+.24*max(0,np.dot(normal,light)), .9*HEAT if '_fin_' in b['name'] else 0)")
    src=src.replace('depth=np.full((height,width),-np.inf);tex=np.asarray(im)','emission=np.zeros_like(pixels)\n    depth=np.full((height,width),-np.inf);tex=np.asarray(im)')
    src=src.replace('depth[y0:y1+1,x0:x1+1][mask]=z[mask]',"emission[y0:y1+1,x0:x1+1][mask]=color[:,:,:3][mask] if b['name'].startswith('demo_') else color[:,:,:3][mask]*HEAT*.5 if '_fin_' in b['name'] else 0\n                depth[y0:y1+1,x0:x1+1][mask]=z[mask]")
    src=src.replace('return Image.fromarray(pixels)','return finish(pixels,emission,depth,basis,scale,center)')
    boxes=s.scene(d,clip,t);env=dict(s.core.__dict__)
    env.update(SIZE=512,BOXES=boxes,world_points=lambda b:b['_points'],uvcoords=s.uvcoords,
        CAMERA_POINTS=np.concatenate([b['_points'] for b in boxes]) if bounds is None else bounds,HEAT=heat,
        finish=lambda p,e,z,basis,scale,center:smoke(bloom(p,e),z,basis,scale,center,particles or []))
    exec(src,env);return env['raster'](im,view,*size)

def bloom(pixels,emission):
    if not emission.any():return Image.fromarray(pixels)
    h,w=pixels.shape[:2]
    # Glow is coarse and stepped. Geometry and surface textures remain nearest-neighbour.
    small=Image.fromarray(emission).resize((max(1,w//4),max(1,h//4)),Image.Resampling.BOX)
    halo=small.filter(ImageFilter.BoxBlur(2)).resize((w,h),Image.Resampling.NEAREST)
    bright=np.asarray(halo,dtype=float)*np.array([.16,.27,.34])
    return Image.fromarray(np.clip(pixels.astype(float)+bright,0,255).astype('uint8'))

def smoke(im,depth,basis,scale,center,particles):
    """Camera-facing original sprites, alpha blended and occluded by actual mesh depth."""
    pixels=np.array(im,dtype=float);h,w=pixels.shape[:2]
    for p in sorted(particles,key=lambda p:np.dot(p['position'],basis[2])):
        q=np.array(p['position'])@basis.T
        cx,cy=(q[:2]-center[:2])*[scale,-scale]+[w/2,h/2]
        side=max(1,round(p['width']*16*scale));x,y=round(cx-side/2),round(cy-side/2)
        sprite=p['sprite'].resize((side,side),Image.Resampling.NEAREST)
        x0,y0=max(0,x),max(0,y);x1,y1=min(w,x+side),min(h,y+side)
        if x1<=x0 or y1<=y0:continue
        rgba=np.asarray(sprite,dtype=float)[y0-y:y1-y,x0-x:x1-x]
        alpha=rgba[:,:,3:4]/255*p['alpha']
        alpha*= (q[2]>=depth[y0:y1,x0:x1])[:,:,None]
        pixels[y0:y1,x0:x1]=pixels[y0:y1,x0:x1]*(1-alpha)+rgba[:,:,:3]*alpha
    return Image.fromarray(np.clip(pixels,0,255).astype('uint8'))
