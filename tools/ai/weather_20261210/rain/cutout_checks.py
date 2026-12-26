"""Composite the production rain shader over depth-alternating cutouts. No Minecraft or FPS claims."""
import argparse
import json
from pathlib import Path
import sys

import numpy as np

ROOT = Path(__file__).resolve().parents[4]
sys.path.insert(0, str(ROOT / 'tools/ai/farmesh_cloud_regression'))
from gl_harness import GL, depth_for, perspective, read_shader

parser = argparse.ArgumentParser()
parser.add_argument('--output', type=Path, required=True)
out = parser.parse_args().output
out.mkdir(parents=True, exist_ok=True)
gl = GL()
sh = ROOT / 'src/main/resources/assets/radaraddon/shaders/cloud'
program = gl.program(read_shader(sh/'cumulus.vert'), read_shader(sh/'composite.frag'), 'rain cutouts')
w, h = 16, 8
lh, lw = 4, 8
planes = {'SceneDepth': (.05, 4096.), 'FarDepth': (.4, 64000.), 'DhDepth': (.9, 32768.)}
# A narrow horizontal slice eliminates zenith fade. Each pixel retains the same radial distance.
projection = perspective(*planes['SceneDepth'], w / h, 2.)
y, x = np.indices((h, w))
leaves = (x+y)%2 == 0
axial = 1/np.sqrt(1+(((x+.5)*2/w-1)/projection[0,0])**2+(((y+.5)*2/h-1)/projection[1,1])**2)
# AtmosphereMixer.set(1, 1, 1, 1, 0, 0): full storm, outdoors, clear of fallout.
fog = np.array([88.,105.,124.])/255
near, far = 28.8, 96.
uniforms = dict(InverseProjection=np.linalg.inv(projection), InverseView=np.eye(4),
                Camera=[0.,68.,0.], SeaLevel=63., Sun=[0.,1.,0.], SkyLight=[.55,.63,.70],
                CloudLight=[.7,.75,.8], RainEnabled=1, RainFog=[*fog,1.], RainGrade=[near,far,.43,.65],
                FarPlanes=planes['FarDepth'], DhPlanes=planes['DhDepth'], HasFar=1, HasDh=1,
                Resolution=[float(lw),float(lh)])
noise = [gl.texture3d(np.full((2,2,2,4), value, np.float32)) for value in (0.,1.)]
mismatch = np.indices((lh,lw)).sum(axis=0)%2 == 0
checks = 0
rows = []

def check(cond, msg):
    global checks
    checks += 1
    if not cond:
        raise AssertionError(msg)

def depths(owner, distance):
    textures = {}
    for name, limits in planes.items():
        d = np.where(leaves, depth_for(axial*(distance if name==owner else 190.), *limits), 1.)
        if name != 'SceneDepth':
            # Linear-filtered borrowed depth: one selected and one opposite texel per screen pixel.
            # A filtered read would invent a phantom depth at every single leaf boundary.
            d = np.stack((np.roll(d,1,axis=1),d),axis=2).reshape(h,w*2)
        textures[name] = gl.texture(d,linear=True)
    return textures

for distance in (8., 25., 50., 80., 120.):
    for owner in planes:
        buffers = depths(owner,distance)
        # Native geometry already gets Forge foreground fog. This is the final guard
        # even when a cutout shader has skipped that stage. Non-native LOD gets the full veil.
        start = near+.56*(far-near) if owner=='SceneDepth' else near
        t = np.clip((distance-start)/(far-start),0.,1.)
        target = t*t*(3.-2.*t)
        for mode in ('allClear','mixed','rescue','mixedMiss','wetRescue'):
            meta = np.zeros((lh,lw,4),np.float32)
            cloud = np.zeros_like(meta)
            meta[:,:,1],meta[:,:,3] = distance,2.
            if mode != 'allClear':
                behind = mismatch if mode=='mixed' else np.ones_like(mismatch)
                meta[behind,1],meta[behind,3] = 64000.,1.
                cloud[behind] = [.07,.08,.10,.82]
                if mode=='mixedMiss':
                    meta[mismatch,1] = distance+4.25*max(1.,distance*.012)
            u = dict(buffers, Cloud=gl.texture(cloud,linear=True), Metadata=meta,
                     Noise=noise[int(mode=='wetRescue')], Shape=noise[0])
            result = gl.draw(program,w,h,textures=u,uniforms=uniforms)
            label = f'{owner}/{mode}/{distance:g}m'
            check(np.isfinite(result).all(),label+' finite')
            check(np.all(result[~leaves,3]>.999),label+' sky through cutout holes')
            leaf = result[leaves]
            alpha = leaf[:,3]
            # Zero noise isolates the depth envelope on the exact rescue path. Saturated
            # weather also runs the emissive/absorbing cloud march up to the leaf surface.
            if mode=='wetRescue':
                check(alpha.min()>=target-.001 and alpha.max()<=target+.12*(1.-target)+.001,
                      label+' guard and bounded wet extinction')
                if distance in (50.,80.):
                    check(alpha.min()>target+.001,label+' true volume contributes on the rescue ray')
            else:
                check(np.allclose(leaf,np.r_[fog,1.]*target,atol=.001),label+' premultiplied fog')
            rgb = leaf[:,:3] + (1.-alpha[:,None])*[.10,.97,.07]
            if distance<=25.:
                check(np.max(alpha)<.01,label+' near grass remains unobscured')
            if distance>=100.:
                check(np.max(np.abs(rgb-fog))<.018,label+' no vivid grass through dense fog')
            rows.append(dict(owner=owner,mode=mode,metres=distance,alpha_min=float(alpha.min()),
                             alpha_max=float(alpha.max()),max_green=float(rgb[:,1].max())))
report = dict(renderer=gl.renderer,checks=checks,scenes=len(rows),cutouts_per_scene=int(leaves.sum()),
              scope='Production composite.frag, synthetic depths + weather, no live game or Forge foreground pass',
              measurements=rows)
(out/'cutout-results.json').write_text(json.dumps(report,indent=2)+'\n')
print('PASS',gl.renderer,checks,'checks',len(rows),'scenes')
for owner in planes:
    print(owner,[(row['metres'],round(row['alpha_min'],4),round(row['alpha_max'],4))
                 for row in rows if row['owner']==owner and row['mode']=='wetRescue'])
