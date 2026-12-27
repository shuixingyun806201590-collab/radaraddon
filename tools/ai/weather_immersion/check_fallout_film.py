"""Offscreen GL check for the world-only film pass. Requires NumPy and ModernGL."""
from pathlib import Path
import numpy as np, moderngl as gl
a=Path(__file__).resolve().parents[3]/'src/main/resources/assets/radaraddon/shaders/cloud'
ctx=gl.create_standalone_context(require=330)
p=ctx.program(vertex_shader=(a/'cumulus.vert').read_text(), fragment_shader=(a/'fallout_film.frag').read_text())
v=ctx.vertex_array(p,[])
w,h=960,540
tex=ctx.texture((w,h),4,dtype='f4')
tex.filter=(gl.LINEAR,gl.LINEAR);tex.repeat_x=tex.repeat_y=False
tex.use(0); p['Scene'].value=0; p['Pixel'].value=(1/w,1/h)
out=ctx.simple_framebuffer((w,h),components=4,dtype='f4');out.use()
def draw(s, tick=1):
    p['FilmTick'].value=tick
    p['Intensity'].value=s
    v.render(vertices=3)
    img=np.frombuffer(out.read(components=4,dtype='f4'),dtype='f4').reshape(h,w,4)
    assert np.isfinite(img).all() and ctx.error=='GL_NO_ERROR'
    return img
raw=np.ones((h,w,4),dtype='f4')*(.28,.68,.30,.53)
raw=raw.astype('f4')
tex.write(raw.tobytes())
assert np.array_equal(draw(0.),raw)
full=draw(1.)
assert np.array_equal(full[...,3],raw[...,3])
mean=full[h//2-20:h//2+20,w//2-20:w//2+20,0:3].mean((0,1))
sat=(mean[1]-mean[0])/.4
print(ctx.info['GL_RENDERER'], 'green',mean,'relative saturation',sat)
assert .58<sat<.68
raw[:]=(.4,.4,.4,1.)
tex.write(raw.tobytes())
assert draw(.4499)[...,0].max()<.45
full=draw(1.)
core=full[200:330,300:640,0]
normal=core[core<.5]
corner=full[:25,:25,0].mean()
specks=sum((draw(1.,i)[...,0]>.57).sum() for i in range(10))
print('grain std',normal.std(),'vignette',corner/normal.mean(),'specks/10frames',specks)
assert .8<corner/normal.mean()<.90 and .002<normal.std()<.009 and 50<specks<190
raw[:,::2,:3]=.72
tex.write(raw.tobytes())
strip=draw(1.)[250,:,:3]
delta=(strip[:,0]-strip[:,2])
print('edge fringing',delta[0], 'center',delta[450])
# Monochrome pattern retains centre contrast. A sharp discontinuity near
# the right edge may mix red and blue, the centre must remain unshifted.
assert strip[450,0]-strip[451,0]>.3
raw[:,:,:3]=.35
for i in (15,450):
    raw[:,i,:3]=.68
tex.write(raw.tobytes())
strip=draw(1.)[250,:,:3]
f=lambda i:abs(strip[i,0]-strip[i,2])
assert f(14)>.06 and f(449)<.012
print('outer edge RGB separation',f(14), 'centre',f(449),'PASS')
raw[:,:,:3]=.18
raw[260:270,375:410,:3]=.62
raw[260:270,420:455,:3]=1.
raw[260:270,465:500,:3]=(.3,.84,.12)
raw[:170,:,:3]=.58
tex.write(raw.tobytes())
dry=draw(1.)
p['LocalRain'].value=1.
wet=draw(1.)
assert wet[265,390,0]<dry[265,390,0]*.77
assert np.array_equal(wet[265,420:500],dry[265,420:500])
assert np.array_equal(wet[:140],dry[:140])
assert np.array_equal(draw(0.),raw)
print('black rain diffuse local highlights, white flash, chroma, uniform sky, film bypass PASS')
