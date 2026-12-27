"""Probe production depth selection + atmospheric composition with a real GL 3.3 context.
Requires moderngl and numpy. This test measures the shader, not a Minecraft screenshot.
"""
from pathlib import Path

import moderngl
import numpy as np


def main():
    root = Path(__file__).resolve().parents[3] / 'src/main/resources/assets/radaraddon/shaders/cloud'
    gl = moderngl.create_standalone_context(require=330)
    fragment = """#version 330 core
in vec2 uv;
out vec4 result;
uniform vec3 Camera,Sun;
uniform mat4 InverseView;
uniform vec4 MeasuredCloud;
""" + (root/'depth.glsl').read_text() + '\n' + (root/'ground_shadow.glsl').read_text() + """
void main(){
    bool nativeNearest;
    vec3 ray = vec3(0,0,-1);
    float d = cloudSceneDistance(uv,ray,nativeNearest);
    result = cloudOverLitSurface(MeasuredCloud,ray,d,nativeNearest);
}
"""
    shader = gl.program(vertex_shader=(root/'cumulus.vert').read_text(), fragment_shader=fragment)
    draw = gl.vertex_array(shader, [])
    n, f = .05, 2048.
    shader['HasFar'].value = shader['HasDh'].value = 1
    shader['FarPlanes'].value = shader['DhPlanes'].value = (n, f)
    shader['InverseProjection'].write(np.array([
        [1, 0, 0, 0], [0, 1, 0, 0], [0, 0, 0, (n-f)/(2*n*f)], [0, 0, -1, (n+f)/(2*n*f)]
    ], 'f4'))
    shader['RainGrade'].value = (14,32,.28,.44)
    steps = np.arange(.25,512.25,.25)
    depths = np.append(f*(steps-n)/(steps*(f-n)),1.).astype('f4')
    extent = (len(depths),1)
    fbo = gl.framebuffer([gl.texture(extent,4,dtype='f4')])
    fbo.use()
    sources = []
    for i,name in enumerate(('SceneDepth','FarDepth','DhDepth')):
        src = gl.texture(extent,1,dtype='f4')
        src.use(i)
        sources.append(src)
        shader[name].value = i

    def sample(source=0, day=0., dose=1., up=0., cloud=(0.,0.,0.,0.), rain=0.):
        for i, src in enumerate(sources):
            src.write(depths if i == source else np.ones_like(depths))
        cosine = np.sqrt(1-up*up)
        shader['InverseView'].write(np.array([
            [1,0,0,0],[0,cosine,up,0],[0,-up,cosine,0],[0,0,0,1]],'f4'))
        shader['MeasuredCloud'].value = cloud
        shader['RainFog'].value = (.448,.440,.383,rain) if day else (.097,.095,.088,rain)
        shader['FalloutHaze'].value = (dose,day,5.,40.)
        draw.render(vertices=3)
        row = np.frombuffer(fbo.read(components=4,dtype='f4'),dtype='f4').reshape(-1,4)
        assert np.isfinite(row).all() and 0 <= row.min() <= row.max() <= 1
        return row

    assert np.all(sample(dose=0) == 0), 'clear weather'
    worst = 0.
    for day in (0.,1.):
        for up in (0.,-.85,.45,1.):
            air = sample(day=day,up=up)
            for i in (1,2):
                diff = np.max(abs(air-sample(i,day=day,up=up)))
                worst = max(worst,diff)
                assert diff < .001, ('native/FarMesh/DH disagreement',diff)
            assert np.max(air[:20]) < .00001, 'near field'
            alpha = air[:-1,3]
            assert 0 < alpha[39] < alpha[119] < alpha[239] < alpha[479]
            assert np.diff(alpha).min() >= -1e-6
            assert np.abs(np.diff(alpha)).max() < .003, 'visible distance step'
            ring = alpha[(steps>=25) & (steps<=35)]
            assert np.abs(np.diff(ring,2)).max() < .0001, 'ring around 30'
            if not day:
                for dose in (.005,.01,.06,.2,1.):
                    for rain in (0.,1.):
                        sky = sample(day=day,dose=dose,up=up,rain=rain)[-1,:3]
                        assert (sky > [.05,.045,.04]).all() and sky.max()<.18, ('night sky',sky)
    night, day = sample(), sample(day=1)
    assert (1-night[-2,3]) < (1-day[-2,3]) < .15, 'distant snow reflection'
    thin = sample(up=1., cloud=(.04,.04,.04,.75))
    thick = sample(up=1., cloud=(.12,.12,.12,.75))
    assert (thick[-1,:3]-thin[-1,:3] > .05).all(), 'zenith volume contrast'
    print('PASS',gl.info['GL_RENDERER'],'terrain depth agreement',float(worst),
          'night_sky',night[-1,:3],'day_terrain_alpha_8_30_60_120',day[[31,119,239,479],3])


if __name__ == '__main__':
    main()
