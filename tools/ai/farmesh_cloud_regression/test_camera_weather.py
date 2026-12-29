"""Offline GL 4.3. Pass an existing directory to save the isolated rain pass."""
import sys
import math
import moderngl as gl, numpy as np, re
from pathlib import Path
src=Path(__file__).resolve().parents[3]/('src/main/resources/assets/radaraddon/shaders')
def shader(name):
    p=src/('include/'+name[7:] if name.startswith('shared/') else 'cloud/'+name)
    return re.sub(r'^\s*#include "(.+)"\s*$',lambda m:shader(m[1])+'\n',p.read_text(encoding='utf8'),flags=re.M)
# Exercise production rain shaders against a constant open air column buffer.
import ctypes as ct
def raincheck(ctx):
    vert,frag=shader('precipitation.vert'),shader('precipitation.frag')
    drops=ctx.program(vertex_shader=vert, varyings=['relativePoint','strength','rainOpacity'])
    linked=ctx.program(vertex_shader=vert,fragment_shader=frag)
    feedback=ctx.vertex_array(drops,[]);vao=ctx.vertex_array(linked,[])
    if sys.platform=='win32':
        gl32=ct.windll.opengl32
        gl32.wglGetProcAddress.restype=ct.c_void_p
        def proc(name,n):
            return ct.WINFUNCTYPE(None,*[ct.c_uint]*n)(gl32.wglGetProcAddress(name))
    else:
        gl32=ct.CDLL('libGL.so.1')
        def proc(name,n):
            return getattr(gl32,name.decode())
    tex=ct.c_uint()
    gl32.glGenTextures(1,ct.byref(tex))
    survey=ctx.buffer(reserve=1024*16)
    proc(b'glActiveTexture',1)(0x84c0+2)
    gl32.glBindTexture(0x8c2a,tex)
    proc(b'glTexBuffer',3)(0x8c2a,0x8814,survey.glo)
    size=(960,540)
    fb=ctx.simple_framebuffer(size,4,dtype='f2');fb.use()
    empty=ctx.texture((1,1),1,np.ones(1,'f4'),dtype='f4');empty.use(0)
    m=np.array([[.8,0,0,0],[0,1.42,0,0],[0,0,-1.0001,-.10],[0,0,-1,0]],dtype='f4')
    inst=256*16
    out=ctx.buffer(reserve=inst*6*5*4)
    view=np.eye(4)
    h=116.
    def draw(t,x,z,amount,motion,render=False,covered=False):
        pr=linked if render else drops
        survey.write(np.tile(np.array([62,amount,500,0],'f4'),(1024,1)))
        tick=t*3/128
        grid=np.floor(np.array([x,z])/4).astype('i')-8
        far=np.floor(np.array([x,z])/12).astype('i')-8
        for k,v in dict(GridOrigin=tuple(grid),FarOrigin=tuple(far),GridRelative=tuple(grid*4-[x,z]),FarRelative=tuple(far*12-[x,z]),CameraHeight=h,Daylight=.83,RainBands=(16,16),ImpactTime=t%4096,FallPhase=(tick%1,0),FallCycle=(int(tick),0),RainSlant=(.26,.05),CameraMotion=motion,Viewport=size).items():
            if k in pr:pr[k].value=v
        for k,v in [('ViewProjection',m@view),('InverseProjection',np.linalg.inv(m)),('InverseView',view.T)]:
            if k in pr:pr[k].write(v.T.astype('f4').tobytes())
        proc(b'glUseProgram',1)(pr.glo)
        proc(b'glUniform1i',2)(pr['Surface'].location,2)
        if render:
            fb.clear(.18,.25,.32,0)
            ctx.enable(gl.BLEND)
            ctx.blend_func=(gl.ONE,gl.ONE_MINUS_SRC_ALPHA)
            vao.render(vertices=6,instances=inst*2)
            ctx.disable(gl.BLEND)
            raw=np.frombuffer(fb.read(components=4,dtype='f4'),dtype='f4').reshape(size[1],size[0],4)
            assert np.isfinite(raw).all() and raw[:,:,3].max()<=1.001
            if covered:
                assert not raw[:,:,3].any(), (np.count_nonzero(raw[:,:,3]), raw[:,:,3].max())
            else:
                assert raw[:,:,3].max()>.08
            return raw
        feedback.transform(out,vertices=6,instances=inst)
        return np.frombuffer(out.read(),'f4').reshape((16,16,16,6,5)).mean(axis=-2)
    run=lambda t,x:draw(t,x,0.,1.,(0,0,0))
    r=run(127.999,3.999)[:,1:]; q=run(128.001,4.001)[:,:-1]
    assert ctx.error=='GL_NO_ERROR'
    ok=(r[...,3]>.05)&(q[...,3]>.05)
    delta=(r-q)[ok]
    speeds=delta[:,1]/.002
    print('wrap',len(delta),speeds.min(),speeds.max(),'offset max',abs(delta[:,0]-.002).max())
    assert len(delta)>900 and speeds.min()>1.67 and speeds.max()<2.84 and abs(delta[:,0]-.002).max()<.01
    for kind,amount,motion in [('light',.20,(0.,0.,-3.)),('moderate',.5,(0.,0.,-3.)),('forward',1.,(0.,0.,-4.)),('strafe',1.,(4.,0.,0.))]:
        raw=draw(195.4,209.,123.,amount,motion,True)
        if len(sys.argv)>1:
            from PIL import Image
            image=Image.frombytes('RGB',size,fb.read(components=3,alignment=1),'raw','RGB',0,-1)
            image.save(Path(sys.argv[1])/(kind+'.png'))
        print(kind,raw[:,:,3].mean(),raw[:,:,3].max())
    # Known flat receiving plane at y=62. Use native scene depth, including
    # sky above the horizon. This also exercises the contact and veil path.
    for k,h,angle in [('ground',64.,35),('high',120.,32),('straight',65.,0)]:
        cs,sn=math.cos(math.radians(angle)),math.sin(math.radians(angle))
        view=np.array([[1,0,0,0],[0,cs,-sn,0],[0,sn,cs,0],[0,0,0,1]])
        dy=cs*(2*(np.arange(size[1])+.5)/size[1]-1)/1.42-sn
        depth=np.where(dy>=0,1.,.5*(1.0001+.1*dy/(h-62.)+1.))
        plane=ctx.texture(size,1,np.repeat(depth.astype('f4'),size[0]),dtype='f4')
        plane.use(0)
        raw=draw(195.4,209.,123.,1.,(0.,0.,-4.),True)
        print(k,raw[:,:,3].mean(),raw[:,:,3].max())
        if len(sys.argv)>1:
            image=Image.frombytes('RGB',size,fb.read(components=3,alignment=1),'raw','RGB',0,-1)
            image.save(Path(sys.argv[1])/(k+'.png'))
        plane.release()
    # Closed cabin, open port and deck. Clip against real projected depths
    # of a flat floor, ceiling and end wall, with an unrelated y=62 heightmap.
    roof=ctx.texture((64,64),1,dtype='f4')
    roof.use(7)
    linked['ShipRoof'].value=7
    linked['RoofEye'].value=(0.,0.)
    view=np.eye(4)
    dy=(2*(np.arange(size[1])+.5)/size[1]-1)/1.42
    for k,h in [('below',68.),('cabin',68.),('window',68.),('deck',74.),('departed',68.)]:
        planar=np.full((64,64),72.,'f4')
        if k=='window':planar[:,32:]=-1e6
        roof.write(planar)
        linked['HasShipRoof'].value=int(k not in ('below','departed'))
        axial=np.where(dy<0.,-2./dy, (64000. if k=='deck' else 4./dy))
        depth=.5*(1.0001-.1/np.minimum(axial,16.)+1.)
        plane=ctx.texture(size,1,np.repeat(depth.astype('f4'),size[0]),dtype='f4')
        plane.use(0)
        raw=draw(195.4,-64.,128.,1.,(0.,0.,0.),True,k=='cabin')
        if k=='window':
            assert not raw[:,481:,3].any() and raw[:,:479,3].any()
        if k=='below':before=raw
        if k=='departed':assert np.array_equal(raw,before)
        print(k,np.count_nonzero(raw[:,:,3]),raw[:,:,3].max())
        if len(sys.argv)>1:
            image=Image.frombytes('RGB',size,fb.read(components=3,alignment=1),'raw','RGB',0,-1)
            image.save(Path(sys.argv[1])/(k+'.png'))
        plane.release()
    roof.release()
    assert ctx.error=='GL_NO_ERROR'


def main():
    ctx=gl.create_standalone_context(require=430, **({} if sys.platform=='win32' else {'backend':'egl'}))
    print(ctx.info['GL_RENDERER'])
    for name in ['precipitation','composite','resolve','cumulus']:
        p=ctx.program(vertex_shader=shader(('precipitation' if name=='precipitation' else 'cumulus')+'.vert'),fragment_shader=shader(name+'.frag'))
    ctx.compute_shader(shader('prefix.comp'))
    print('programs linked')
    a=ctx.vertex_array(p,[])
    bufs=[ctx.texture((1,1),2,dtype='f2') for i in range(2)]
    fb=[ctx.framebuffer([b]) for b in bufs]
    weather=ctx.texture3d((32,32,32),4,np.tile(np.array([.71,.67,.48,.5],'f4'),(32,32,32,1)),dtype='f4')
    shape=ctx.texture3d((16,16,16),4,dtype='f4')
    weather.use(4);shape.use(5)
    for k,v in dict(Noise=4,Shape=5,SeaLevel=63.,EyeState=9,EyeValid=1,EyeSeconds=1/30).items():p[k].value=v
    def field(x):
        shape.write(np.tile(np.array([x,.9,.9,.9],'f4'),(16,16,16,1)))
    def frame(i,y,reset=False):
        j=i%2
        bufs[1-j].use(9);fb[j].use()
        p['Camera'].value=(0,y,0)
        p['EyeSeconds'].value=0 if reset else 1/30
        p['EyePass'].value=2 if reset else 1
        for k,period in [('WeatherPhase',96000),('BodyPhase',8000),('DetailPhase',900)]:
            p[k].value=(i*4/period,i/period)
        a.render(vertices=3)
        return np.frombuffer(bufs[j].read(),dtype='f2').astype('f4')
    field(1.)
    peak,y=max((frame(i,h,True)[1],h) for i,h in enumerate(range(210,2200,10)))
    print('deck',peak,y)
    assert peak==1
    for h,f in [(105,1.),(y,0.)]:
        field(f)
        seq=np.array([frame(i,h,i==0) for i in range(901)])
        print('30s x 30Hz at',h,'shape',f,'max',seq.max(axis=0))
        assert np.isfinite(seq).all() and not seq.any()
    field(1.)
    seq=np.array([frame(i,y,i==0) for i in range(60)])
    print('entry',seq[[0,1,10,59],0])
    assert seq[0,0]==0 and seq[1,0]<.11 and .60<seq[10,0]/seq[59,0]<.7 and seq[59,0]>.80
    field(0.)
    assert not frame(60,y).any()
    assert not frame(61,float('nan')).any()
    assert ctx.error=='GL_NO_ERROR'
    print('OK')
    raincheck(ctx)


if __name__ == '__main__':
    main()
