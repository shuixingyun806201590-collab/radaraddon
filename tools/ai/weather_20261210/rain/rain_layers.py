"""Additional real GLSL checks run by gpu_checks.py. No synthetic rain masks."""
import numpy as np

from gl_harness import perspective, depth_for


def tilt(degrees):
    angle = np.deg2rad(degrees)
    c, s = np.cos(angle), np.sin(angle)
    return np.array([[1, 0, 0, 0], [0, c, -s, 0], [0, s, c, 0], [0, 0, 0, 1]])


def check_impacts(gl, program, uniforms, buffer_surface, ok):
    def draw(age, seed, pitch, spray=False):
        # A single water event, no falling rain. Draw through the first event
        # bank to isolate the surface and through both banks to include spray.
        data = np.zeros((1024, 4), np.float32)
        data[512] = (32., 63.90, 32. if pitch == 90 else 30., 1.)
        data[513] = (100., 1., seed, 16.)
        view = tilt(pitch)
        u = uniforms(100 + age, camera=(0., 65., 0.))
        u.update(ViewProjection=perspective(.05, 30000, 2) @ view, InverseView=view.T)
        gl.glDrawArrays = lambda mode, first, n: gl.glDrawArraysInstanced(mode, first, 6, 2560 if spray else 2304)
        return gl.draw(program, 512, 256, textures={'SceneDepth': np.ones((1, 1, 1), np.float32),
                       'Surface': buffer_surface(data)}, uniforms=u)[:, :, 3]

    # Top down, one pixel bins. No assumptions about the radius in the shader.
    y, x = np.indices((256, 512))
    radius = np.hypot(x + .5 - 256, y + .5 - 128).astype(int).ravel()
    profile = []
    for age in (4, 8, 12):
        alpha = draw(age, .23, 90)
        radial = np.bincount(radius, weights=alpha.ravel()) / np.maximum(np.bincount(radius), 1)
        peak = radial.max()
        bands = radial > .25 * peak
        ok(not bands[0] and np.count_nonzero(np.diff(bands.astype(int)) == 1) == 1,
           'one ring with a transparent centre')
        ok(0 < peak <= alpha.max() < .34, 'subdued water reflection')
        ok(np.count_nonzero(radial > .5 * peak) < .25 * radial.argmax(), 'narrow water ripple')
        profile.append((int(radial.argmax()), float(peak)))
    ok(all(a[0] < b[0] and a[1] > b[1] for a, b in zip(profile, profile[1:])),
       'the same ring expands and fades')

    offsets = []
    for seed in (.11, .23, .57, .83):
        # Use an oblique camera. The harness reads unblended fragments, so
        # an overwritten water pixel also belongs to the airborne particles.
        body = draw(3, seed, 30)
        combined = draw(3, seed, 30, spray=True)
        spray = np.where(np.abs(combined - body) > .0001, combined, 0)
        ok(.002 < spray.max() < .35, 'visible dim spray')
        asymmetry = np.abs(spray - spray[:, ::-1]).sum() / (2 * spray.sum())
        ok(asymmetry > .10, 'airborne particles are not mirrored about the impact')
        offsets.append(float((x * spray).sum() / spray.sum() - 255.5))
    ok(np.ptp(offsets) > 1., 'changing the event seed varies the spray position')
    return dict(radius_px_and_mean_peak_alpha=profile, spray_offset_px=offsets)


def check_veil(gl, program, uniforms, buffer_surface, ok):
    # The first outer slot carries the supplemental layer. Finish on that
    # full-screen instance with blending disabled to read the field alone,
    # while retaining the exact intensity tier passed by the client.
    w, h = 960, 540
    p = perspective(.05, 30000., w/h, 70.)
    y, x = np.indices((h, w))
    axial = 1 / np.sqrt(1 + (((x+.5)*2/w-1)/p[0, 0])**2 + (((y+.5)*2/h-1)/p[1, 1])**2)

    def draw(distance, rain=1., tick=515182, roof=72., pitch=3., day=.85, ash=0.,
             x=.5, ceiling=300., blocker=None):
        data = np.zeros((1024, 4), np.float32)
        data[:512] = (roof, rain, ceiling, max(0., rain))
        u = uniforms(int(tick), tick % 1., camera=(x, 73.67, .5))
        view = tilt(pitch)
        layers = 2 if rain < 0 else 0 if not rain else 8 if rain <= .35 else 12 if rain <= .7 else 16
        gl.glDrawArrays = lambda mode, first, n: gl.glDrawArraysInstanced(mode, first, 6, 256*layers+1)
        u.update(RainBands=(layers, 4), RainSlant=[.16, .03], Viewport=[float(w), float(h)],
                 Daylight=day, RainFallout=ash, ViewProjection=p @ view,
                 InverseView=view.T, InverseProjection=np.linalg.inv(p))
        # Hold radial distance constant, including the corners of the image.
        textures = {'SceneDepth': depth_for(distance * axial, .05, 30000.), 'Surface': buffer_surface(data)}
        if blocker:
            planes = (.4, 64000.)
            u['Has' + blocker] = 1
            u[blocker + 'Planes'] = planes
            del u[blocker + 'Depth']
            textures[blocker + 'Depth'] = depth_for(1. * axial, *planes)
        image = gl.draw(program, w, h, textures=textures, uniforms=u)
        ok(np.isfinite(image).all() and image.min() >= 0 and image.max() <= 1., 'bounded rain veil')
        return image

    for params in (dict(distance=1.), dict(distance=48., blocker='Dh'), dict(distance=48., blocker='Far'),
                   dict(distance=48., rain=0.), dict(distance=48., rain=-1.),
                   dict(distance=48., roof=150.), dict(distance=48., ceiling=5.)):
        ok(not draw(**params).any(), f'no supplemental rain with {params}')

    # At the clock wrap and the 128 m world-origin rebase, a tiny step
    # must not re-roll the whole rain field or reset the sheet noise.
    for before, after in [(dict(tick=4095.999), dict(tick=0)), (dict(x=31.9999), dict(x=32.0001))]:
        delta = np.abs(draw(48., **before)[:, :, 3] - draw(48., **after)[:, :, 3])
        ok(delta.mean() < .002, f'continuous supplemental field after {before}')

    crossings = []
    for amount in (.1864, .70, 1.):
        near = draw(14., rain=amount)
        # Distinct rain line intersections with horizontal scan lines. Thick
        # streaks produce more pixels but cannot raise this count by themselves.
        a = near[:, :, 3]
        visible = a[:, 3:-3] - .5 * (a[:, 6:] + a[:, :-6]) > .025
        runs = int(np.count_nonzero(~visible[:, :-1] & visible[:, 1:]))
        ok(runs > 0 and visible.sum() / runs < 3.5, 'fine individual streaks')
        crossings.append(runs)
    ok(crossings[0] > 1500 and min(crossings[1:]) > 5000, 'dense drizzle and heavy rain before 14 m')
    overhead = draw(14., pitch=-72., day=.18)
    ok(np.max(overhead[:, :, :3]) < .1, 'no bright overhead rods in the dark')
    for pitch in (-70., -85.):
        # Above the near spray, no supplemental trails anywhere in the
        # viewport, even in the lower corners. Individual drops remain.
        ok(not draw(12., pitch=pitch, roof=53.)[:, :, 3].any(), 'no radial fan at high pitch')

    # The median rejects the sparse direct drops, leaving the broad sheet
    # contribution. Sample at the horizon, avoiding the sky and ground.
    def curtain(distance, tick=515182):
        return draw(distance, tick=tick)[h//2:h//2+h//8, :, 3]
    mid = curtain(32.)
    far = curtain(48.)
    levels = [float(np.median(a)) for a in (near[h//2:h//2+h//8, :, 3], mid, far)]
    ok(levels[0] < levels[1] < levels[2] < .45, 'soft growing extinction from 14 to 48 m')
    ok(np.median(np.abs(curtain(48., 515202) - far)) > .0005, 'the curtain moves over time')
    high = draw(14., roof=45.)[h//2:h//2+h//8, :, 3]
    ok(levels[0] > np.median(high) + .005, 'low spray follows the surveyed ground height')
    soot = draw(48., ash=1.)[h//2:h//2+h//8]
    ok(np.array_equal(soot[:, :, 3], far) and soot[:, :, 0].mean() > soot[:, :, 2].mean(),
       'ash warms the veil without changing coverage')
    return dict(near_scanline_crossings=crossings, curtain_alpha=levels)
