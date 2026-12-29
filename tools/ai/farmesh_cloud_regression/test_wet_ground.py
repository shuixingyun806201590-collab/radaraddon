"""Standalone GL test of the production pack and no-pack fragment shaders."""
from pathlib import Path
import re
import numpy as np
import moderngl as gl
SRC=Path(__file__).resolve().parents[3]/("src/main/resources/assets/radaraddon/shaders/cloud")
def shader(name):
    return re.sub(r'^\s*#include "(.+)"\s*$',lambda m:shader(m[1])+'\n',(SRC/name).read_text(encoding='utf8'),flags=re.M)
C=gl.create_standalone_context(require=330)
print(C.info["GL_RENDERER"],C.info["GL_VERSION"])
W,H=256,144
n,f=.05,300.
P=np.array([[.36,0,0,0],[0,.52,0,0],[0,0,-(f+n)/(f-n),-2*f*n/(f-n)],[0,0,-1,0]])
IV=np.array([[1,0,0,0],[0,0,1,0],[0,-1,0,0],[0,0,0,1]])
def mat(M):return tuple(M.T.flatten())
def depth(z):return (1-n/z)/(1-n/f)
scene=C.texture((W,H),1,dtype='f4')
other=C.texture((W,H),1,dtype='f4')
cloud=C.texture((W,H),4,data=np.zeros((H,W,4),'f4'),dtype='f4')
metadata=C.texture((W,H),4,dtype='f4')
noise=C.texture3d((2,2,2),4,dtype='f4')
wet=C.texture((32,32),2,dtype='f2')
target=C.framebuffer(color_attachments=[C.texture((W,H),4,dtype='f4')])
v,u=np.mgrid[:H,:W]
ray=np.sqrt(1+(((u+.5)/W*2-1)/P[0,0])**2+(((v+.5)/H*2-1)/P[1,1])**2)
def run(name):
    pack=name.startswith("pack")
    prog=C.program(vertex_shader=shader("cumulus.vert"),fragment_shader=shader(name))
    vao=C.vertex_array(prog,[])
    for i,t in enumerate([scene,other,cloud,metadata,noise,noise,other,wet,cloud]):t.use(i)
    def draw(amt=1,material=1,top=64,plane=64,x=0,day=1,block=False,sky=False,repair=False,
             radius=15.,rain=1.,wall=False):
        uniforms=dict(Scene=0,Distant=1,Terrain=6,DepthSources=(1,1),Planes=(n,f,n,f),TerrainPlanes=(n,f),
            CameraHeight=plane+2,InvClip=mat(IV@np.linalg.inv(P)),InvScale=(1/P[0,0],1/P[1,1]),Volume=2,
            SceneDepth=0,FarDepth=1,DhDepth=6,FarPlanes=(n,f),DhPlanes=(n,f),HasFar=1,HasDh=1,
            Noise=4,Shape=5,GroundShadowMap=8,Cloud=2,Metadata=3,WaterCoverage=7,RepairWaterOnly=int(repair),
            InverseView=mat(IV),InverseProjection=mat(np.linalg.inv(P)),Sun=(0,day,0),Camera=(0,plane+2,0),
            WetGround=7,WetRadius=radius,WetEye=(x,plane+2,.5,amt),Resolution=(W,H),Climate=(3,day,rain,192),Layers=(0,0),
            RainFog=(.4,.5,.6,rain),RainGrade=(48.,90.,1.,1.))
        for k,val in uniforms.items():
            if k in prog:prog[k].value=val
        a=np.zeros((32,32,2),'f2');a[...,0]=top-128;a[...,1]=material;wet.write(a)
        # The wall crosses the receiver's Y plane at column 224. A height
        # check alone will incorrectly shade part of this vertical face.
        z=2.*(224.5-W/2)/np.maximum(u+.5-W/2,1.) if wall else np.full((H,W),2.)
        scene.write(np.asarray(np.ones_like(z) if sky else depth(z),'f4'))
        other.write(np.full((H,W),depth(1) if block else 1.,'f4'))
        m=np.zeros((H,W,4),'f4');m[...,1]=64000 if sky else ((1 if block else z)*ray);m[...,3]=2;metadata.write(m)
        target.use();target.clear(.4,.4,.4,.25)
        C.enable(gl.BLEND)
        C.blend_func=(gl.SRC_ALPHA if pack else gl.ONE),gl.ONE_MINUS_SRC_ALPHA,gl.ZERO,gl.ONE
        vao.render(vertices=3)
        img=np.frombuffer(target.read(components=4,dtype='f4'),dtype='f4').reshape((H,W,4))
        assert np.isfinite(img).all() and np.allclose(img[...,3],.25)
        assert C.error=='GL_NO_ERROR'
        return img[...,:3]
    dry=draw(amt=0);assert np.allclose(dry,.4)
    for reasons in ({'top':71},{'top':63.875},{'material':0},{'block':True,'top':65}):
        assert np.allclose(draw(**reasons),dry),reasons
    assert np.allclose(draw(sky=True,amt=0),draw(sky=True))
    if not pack:assert np.allclose(draw(repair=True),dry)
    road=draw();soil=draw(material=.37);night=draw(day=-1)
    for rain in (.5,1.):
        # Compare the same wall in the same rain, with its distant fog intact.
        assert np.allclose(draw(wall=True,rain=rain),draw(wall=True,rain=rain,amt=0))
        grass=draw(material=.37,amt=rain,rain=rain)
        assert grass.min()>=.3999 and grass.mean()<.414, (grass.min(),grass.mean())
        partial=draw(radius=4.,rain=rain)
        assert np.allclose(partial[2*ray>=4.],dry[2*ray>=4.])
        assert not np.allclose(partial,dry)
        print(name,'rain',rain,'grass delta',float(grass.mean()-.4),'vertical wall & coverage OK')
    assert road.mean()<.39 and road.min()<.31 and road.max()>.44, (road.min(),road.max(),road.mean())
    assert road.max()>soil.max()>night.max()
    for top in (73.375,300.375,-59.125):
        assert np.allclose(road,draw(top=top,plane=top),atol=1.e-4)
        assert np.allclose(dry,draw(top=top+.125,plane=top),atol=1.e-4)
    assert np.allclose(road,draw(x=4096),atol=.004)
    print(name,'min/mean/peak',road.min(),road.mean(),road.max(),'soil/night',soil.max(),night.max(),'OK')
    return road
a=run("pack_atmosphere.frag")
b=run("composite.frag")
print('paired wet difference mean/max',abs(a-b).mean(),abs(a-b).max())
assert np.allclose(a,b,atol=.001)
