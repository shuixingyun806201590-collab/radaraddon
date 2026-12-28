"""Offline GL 3.3 probe for the standalone post-pack sky. Requires moderngl and numpy.

The framebuffer formats below exercise blending and optical range. They do not
load an Iris pack, Minecraft, or a player profile. Run directly with Python 3.
"""
from pathlib import Path
import math
import re

import moderngl as gl
import numpy as np

SHADERS = Path(__file__).resolve().parents[3] / "src/main/resources/assets/radaraddon/shaders/cloud"
W, H = 400, 260


def source(name):
    return re.sub(r'^\s*#include "(.+)"\s*$', lambda m: source(m[1]) + "\n",
                  (SHADERS / name).read_text(encoding="utf-8"), flags=re.M)


def uniforms(props, y, sun, rain, flash, wind, pitch, cloud, old, seconds, terrain_far, regional=0):
    n, f = .05, 1400.
    proj = np.array([[1, 0, 0, 0], [0, W/H, 0, 0], [0, 0, -(f+n)/(f-n), -2*f*n/(f-n)], [0, 0, -1, 0]])
    a = math.radians(pitch)
    cs, sn = math.cos(a), math.sin(a)
    view = np.array([[1, 0, 0, 0], [0, cs, sn, 0], [0, -sn, cs, 0], [0, 0, 0, 1.]])
    clip = proj @ view

    def flat(m):
        return tuple(m.T.flatten())

    def phase(scale):
        return tuple((coord / scale) % 1 for coord in wind)

    values = dict(
        Scene=0, Distant=1, Terrain=2, DepthSources=(1, 1), Planes=(n, f, 2, 12000),
        TerrainPlanes=(1, terrain_far), CameraHeight=y, InvClip=flat(np.linalg.inv(clip)), InvScale=(1., H/W),
        Wind=phase(8000)+phase(1800), MacroWind=phase(24000), CurtainPhase=seconds % 3000 * math.tau / 3000,
        Shape=3, Volume=3, Noise=4, WetGround=7, WetEye=(0., y, 0., 0.), LayerDrift=(0.,65.,0.,645.),
        RainEnabled=int(regional != 0), WeatherPhase=(.5, (17.5-regional)/32.), StormWeatherPhase=(.5,.8),
        Sun=(0.,sun,-math.sqrt(max(0.,1.-sun*sun))), SeaLevel=63., RainSlant=(.22,.13),
        Climate=(y-63, sun, rain, 192), Layers=(cloud, old), StormCount=1 if flash else 0,
        StormOrigin=[(0., 265., -1000., flash)] + [(0., 0., -1200., 0.)] * 3,
        StormShape=[(300., 103.)] * 4, Viewport=(W, H),
        InverseView=flat(np.linalg.inv(view)), ViewProjection=flat(clip)
    )
    for name, value in values.items():
        if name in props:
            props[name].value = value


def main():
    ctx = gl.create_standalone_context(require=330)
    print(ctx.info["GL_RENDERER"], ctx.info["GL_VERSION"])

    def program(v, f):
        shader = ctx.program(vertex_shader=source(v), fragment_shader=source(f))
        return shader, ctx.vertex_array(shader, [])

    clouds = program("cumulus.vert", "pack_atmosphere.frag")
    march = program("cumulus.vert", "pack_volume.frag")
    data = (SHADERS.parents[1] / "clouds/shape128.rgba8").read_bytes()
    shape = ctx.texture3d((128, 128, 128), 4, data=data)
    shape.build_mipmaps()
    shape.filter = (gl.LINEAR_MIPMAP_LINEAR, gl.LINEAR)
    # XZ cell 16 is dry, cell 15 (3 km ahead) carries a saturated rain front.
    # Storm field remains dry. A local-rain shortcut fails this fixture.
    cells = np.full((32,32,32,4), .4, dtype="f4")
    cells[:, 12:16, :, :2] = .99
    noise = ctx.texture3d((32,32,32), 4, data=cells, dtype="f4")
    noise.filter = (gl.LINEAR, gl.LINEAR)
    field = ctx.texture((W//2, H//2), 4, dtype="f2")
    field.filter = (gl.NEAREST, gl.NEAREST)
    trace = ctx.framebuffer(color_attachments=[field])
    bolts = program("lightning.vert", "pack_lightning.frag")
    depths = [ctx.texture((W, H), 1, dtype="f4") for _ in range(3)]
    frame = ctx.framebuffer(color_attachments=[ctx.texture((W, H), 4, dtype="f4")])

    def draw(target=frame, bolt=False, y=70, sun=1, rain=0, flash=0, mask=None, wind=(41350, 6570),
             pitch=0., cloud=1., old=0., invalid=False, blend=False, seconds=0., samples=(1., 1., 1.),
             terrain_far=56000, regional=0):
        ctx.disable(gl.BLEND)
        for i, depth in enumerate(depths):
            plane = np.full((H, W), samples[i], dtype="f4")
            if i == mask:
                plane[:] = np.nan if invalid else .95
            depth.write(plane)
            depth.use(i)
        if not bolt:
            trace.use()
            shape.use(3)
            noise.use(4)
            uniforms(march[0], y, sun, rain, flash, wind, pitch, cloud, old, seconds, terrain_far, regional)
            march[1].render(vertices=3)
            field.use(3)
        target.use()
        target.clear(0, 0, 0, .25 if blend else 0)
        if blend:
            ctx.enable(gl.BLEND)
            ctx.blend_func = gl.SRC_ALPHA, gl.ONE_MINUS_SRC_ALPHA, gl.ZERO, gl.ONE
        shader, vao = bolts if bolt else clouds
        uniforms(shader, y, sun, rain, flash, wind, pitch, cloud, old, seconds, terrain_far, regional)
        if bolt:
            vao.render(vertices=6, instances=24)
        else:
            vao.render(vertices=3)
        image = np.frombuffer(target.read(components=4, dtype="f4"), dtype="f4").reshape((H, W, 4))
        assert np.isfinite(image).all() and image.min() >= 0 and image.max() <= 6
        assert image[..., 3].max() <= 1
        assert ctx.error == "GL_NO_ERROR"
        return image

    def visible(pic):
        return pic[..., 3].sum() > 0

    def stats(pic):
        return float(pic[..., 3].mean()), float(pic[pic[..., 3] > .001, :3].mean())

    def core(pic):
        return pic[H//2-1:H//2+1,W//2-2:W//2+2].mean(axis=(0,1))

    def depth(metres, near=2., far=12000.):
        return far/(far-near)*(1.-near/metres)

    dry = core(draw(regional=1, samples=(1.,depth(440.),1.)))
    middle = core(draw(regional=1, samples=(1.,depth(1450.),1.)))
    far = core(draw(regional=1, samples=(1.,depth(3000.),1.)))
    assert dry[3] == 0 and .005 < middle[3] < far[3] and far[3] > .8, (dry,middle,far)
    flash = core(draw(regional=1, flash=.90, samples=(1.,depth(3000.),1.)))
    assert flash[2] > far[2]+.04 and abs(flash[3]-far[3]) < .005, (flash,far)
    for blocker in [(depth(440.,.05,1400.),1.,1.),(1.,depth(440.),1.),(1.,1.,depth(440.,1.,56000.))]:
        assert core(draw(regional=1, samples=blocker))[3] == 0
    progress = [core(draw(regional=r, samples=(1.,depth(90.),1.)))[3] for r in (1.,1.35,1.48,1.70,2.)]
    assert np.all(np.diff(progress)>=-.003) and progress[0]==0 and progress[-1]>.12,progress
    print("rain depth, blue flash, advancing eye", dry[3],middle[3],far[3],flash[2]-far[2],progress)

    # A slope directly below the aircraft must hide the rain underneath
    # it. Check both the rain/deck overlap and very high downward cameras.
    for y in (245.,320.):
        a=core(draw(y=y,regional=2,pitch=-.02))
        b=core(draw(y=y,regional=2,pitch=.02))
        assert np.abs(a-b).max()<.03,(a,b)
    for y in (850.,7554.,22000.):
        a=core(draw(y=y,pitch=-89.,regional=2,samples=(1.,depth(180.),1.)))
        b=core(draw(y=y,pitch=-89.,regional=1,samples=(1.,depth(180.),1.)))
        # At the lowest height the foreground *cloud* can legitimately be
        # wet. Above the deck a shallow depth cut must reject both.
        if y>3000.:
            assert a[3]==0 and b[3]==0
    # Shoot identical rays through the built-in integrator, including
    # the pressure history used by the server to disperse precipitation.
    frag = source('cumulus.frag').split('void main()')[0]+"""
        void main() {
            float mean;
            float r=gl_FragCoord.x<1.0?440.0:gl_FragCoord.x<2.0?1450.0:3000.0;
            cloud=traceCloudPrepared(vec3(0.,0.,-1.),r,vec2(30.,20.),0.,mean);
            if (gl_FragCoord.x>3.) cloud=vec4(rainShadow(vec3(0.,70.,-r),r));
        }
    """
    native=ctx.program(vertex_shader=source('cumulus.vert'),fragment_shader=frag)
    triangle=ctx.vertex_array(native,[])
    tiny=ctx.framebuffer(color_attachments=[ctx.texture((4,1),4,dtype="f4")])
    def trace_builtin(strength,impulse):
        tiny.use()
        shape.use(3)
        noise.use(4)
        uniforms(native,70.,1.,0.,strength,(0.,0.),0.,1.,0.,0.,56000.,1.)
        for key,value in dict(Camera=(0.,70.,0.),CloudLight=(1.,1.,1.),SkyLight=(.6,.7,.8),
                              ImpulseCount=impulse,ImpulseCenterAge=[(0.,535.,-1800.,20.)]*8,
                              ImpulseRadiusStrength=[(5000.,1.)]*8).items():
            native[key].value=value
        triangle.render(vertices=3)
        return np.frombuffer(tiny.read(components=4,dtype='f4'),dtype='f4').reshape(4,4)
    normal=trace_builtin(0.,0)
    pulsed=trace_builtin(0.,1)
    lit=trace_builtin(.22,0)
    assert normal[0,3]<.005 and 0.01<normal[1,3]<normal[2,3] and normal[2,3]>.7,normal
    assert lit[2,2]>normal[2,2]+.03 and pulsed[1,3]<normal[1,3],(normal,pulsed,lit)
    assert normal[3,3]>.15 and pulsed[3,3]<normal[3,3],(normal,pulsed)
    print("built-in native depths and shadow",normal[:,3],"after impulse",pulsed[:,3])

    clear, rain = draw(pitch=25), draw(pitch=25, rain=1)
    assert visible(clear) and visible(rain)
    assert stats(clear)[0] < stats(rain)[0] and stats(clear)[1] > stats(rain)[1]
    print("clear and rain (mean alpha, lit RGB)", stats(clear), stats(rain))
    storm = draw(pitch=25, rain=1, flash=.72)
    bolt = draw(bolt=True, flash=.72)
    flash_delta = np.max(storm[..., :3] - rain[..., :3])
    assert flash_delta > .05 and visible(bolt)
    print("sheet flash delta, bolt peak", flash_delta, bolt.max())
    for layer in (0, 1, 2):
        for invalid in (False, True):
            for fork in (False, True):
                assert not visible(draw(mask=layer, flash=.72, bolt=fork, rain=1, invalid=invalid))
    print("scene, DH, mesh: near and invalid depth suppress both draws")
    # A terrain zero marks a transfer of ownership, not a foreground object.
    for fork in (False, True):
        view = dict(flash=.72, bolt=fork, rain=1., **({} if fork else dict(y=1260, pitch=-35)))
        assert visible(draw(**view, samples=(1., .9998, 0.)))
        for blocker in ((0., .9998, 0.), (1., 0., 0.), (1., .95, 0.)):
            assert not visible(draw(**view, samples=blocker))
    print("DH handoff: distant owner preserves foreground sky FX, close owners block them")
    for sun in (-1., 0., 1.):
        assert visible(draw(sun=sun, y=5500, cloud=0))
        assert not visible(draw(y=80, cloud=0, sun=sun))
        assert visible(draw(y=5500, pitch=-35, sun=sun, rain=.5))
        assert not visible(draw(y=22000, rain=1, old=1))
    print("upper sky, no clouds, flight and outer hand-off OK")
    # A flat XZ card misses horizontal rays inside the cloud. Both decks must
    # contribute here, with no camera-height switch at old or new boundaries.
    for height in (680, 1800):
        band = draw(y=height, pitch=0.)[H//2-1:H//2+1, :, 3]
        assert np.mean(band) > .05
        print("in-cloud horizontal alpha", height, np.mean(band))
    for height in (192, 277, 902, 1172, 2782):
        lo = draw(y=height-.25)[..., 3]
        hi = draw(y=height+.25)[..., 3]
        assert np.mean(np.abs(hi-lo)) < .005
    # At Y=7554 the horizon used to be clipped by a binary clear-sky flag.
    # Compare all visible pixels across a synthetic 90km tier boundary.
    far = 160000.
    depth90 = (far-far/90000.)/(far-1.)
    limb = dict(y=7554, pitch=-4.6, terrain_far=far)
    sky = draw(**limb)
    mesh = draw(**limb, samples=(1., 1., depth90))
    assert visible(sky) and np.max(np.abs(sky-mesh)) < .001
    print("continuous fly-through and 90km sky/mesh transition OK")
    # Cross each individual octave wrap, including the old common origin.
    for boundary in (0., 192000., 83200., 26880., 12000., 8000., 1800.):
        a = draw(wind=(boundary - .1, 6500), pitch=25)
        b = draw(wind=(boundary + .1, 6500), pitch=25)
        assert np.abs(a[..., 3] - b[..., 3]).max() < .01
    night = dict(y=5000, pitch=10, sun=-1, cloud=0)
    a = draw(**night, seconds=2999.9, wind=(-10000., 1300.))
    b = draw(**night, seconds=3000.1, wind=(10000., 2300.))
    assert np.abs(a-b).max() < .002
    print("no camera-induced aurora shift or cloud phase jump across wind wraps")
    for fmt, code, channels in (("RGBA8", 0x8058, 4), ("R11F_G11F_B10F", 0x8C3A, 3), ("RGBA16F", 0x881A, 4)):
        rt = ctx.framebuffer(color_attachments=[ctx.texture((W, H), channels, dtype="f4", internal_format=code)])
        fog = draw(rt, blend=True, rain=.8, flash=.8, pitch=24)
        light = draw(rt, blend=True, bolt=True, flash=.8)
        assert fog[..., :3].max() > .02 and light[..., :3].max() > .2
        if channels == 4:
            assert np.max(np.abs(light[..., 3]-.25)) < .005 and np.max(np.abs(fog[..., 3]-.25)) < .005
        print(fmt, "cloud peak, lightning peak, alpha OK", fog[..., :3].max(), light[..., :3].max())
    print("PASS")


if __name__ == "__main__":
    main()
