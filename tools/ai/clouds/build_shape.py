"""Bake periodic Perlin-Worley volume offline; no runtime generation or chunk work.
Channel composition adapted from Sebastien Hillaire's TileableVolumeNoise (MIT),
https://github.com/sebh/TileableVolumeNoise/blob/master/main.cpp .
See the shipped clouds/TileableVolumeNoise-LICENSE.txt. Gradient/feature generation
is our deterministic NumPy implementation. R is Perlin-Worley; GBA are cellular FBMs.
"""
from pathlib import Path
import numpy as np
N=128
rng=np.random.default_rng(0x43554d55)
z,y,x=np.mgrid[0:N,0:N,0:N].astype(np.float32)
xyz=np.stack((x,y,z),axis=-1)/N

def perlin(freq):
 lattice=rng.normal(size=(freq,freq,freq,3)).astype(np.float32)
 lattice/=np.linalg.norm(lattice,axis=-1,keepdims=True)
 q=xyz*freq;i=np.floor(q).astype(np.int32);f=q-i
 smooth=f*f*f*(f*(f*6-15)+10)
 out=np.zeros((N,N,N),np.float32)
 for zz in (0,1):
  for yy in (0,1):
   for xx in (0,1):
    shift=np.array([xx,yy,zz]);idx=(i+shift)%freq
    dot=np.sum(lattice[idx[...,2],idx[...,1],idx[...,0]]*(f-shift),axis=-1)
    w=np.prod(np.where(shift,smooth,1-smooth),axis=-1)
    out+=dot*w
 return np.clip(out*0.8+0.5,0,1)

def worley(freq):
 features=rng.random((freq,freq,freq,3),dtype=np.float32)
 q=xyz*freq;i=np.floor(q).astype(np.int32);f=q-i
 nearest=np.full((N,N,N),100,np.float32)
 for zz in (-1,0,1):
  for yy in (-1,0,1):
   for xx in (-1,0,1):
    shift=np.array([xx,yy,zz]);idx=(i+shift)%freq
    delta=features[idx[...,2],idx[...,1],idx[...,0]]+shift-f
    nearest=np.minimum(nearest,np.sum(delta*delta,axis=-1))
 return 1-np.clip(nearest,0,1)

p=perlin(8)*.625+perlin(16)*.25+perlin(32)*.125
cells={}
for f in (8,16,32,56,64):
 cells[f]=worley(f)
 print('baked cells',f,flush=True)
cell=cells[8]*.625+cells[32]*.25+cells[56]*.125
shape=cell+p*(1-cell)
g=cells[8]*.625+cells[16]*.25+cells[32]*.125
b=cells[16]*.625+cells[32]*.25+cells[64]*.125
a=cells[32]*.75+cells[64]*.25
volume=np.rint(np.clip(np.stack((shape,g,b,a),axis=-1),0,1)*255).astype(np.uint8)
out=Path(__file__).resolve().parents[3]/'src/main/resources/assets/radaraddon/clouds/shape128.rgba8'
out.write_bytes(volume.tobytes())
print(out,len(volume.tobytes()),'shape percentiles',np.quantile(shape,[.01,.1,.5,.9,.99]))
