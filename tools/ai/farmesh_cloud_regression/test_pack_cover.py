"""Exercise the production prime and pack owner on a real offscreen depth buffer."""
from pathlib import Path
import re

import moderngl as gl
import numpy as np

MAIN = Path(__file__).resolve().parents[3] / "src/main"
CLIENT = MAIN / "java/com/yourname/radaraddon/dhground/client"
S = 32


def block(text, name):
    return re.search('String ' + name + r' = """\n(.*?)""";', text, re.S)[1]


def depth(z, n, f):
    return f / (f-n) * (1-n/z)


def main():
    ctx = gl.create_standalone_context(require=330)
    source = (CLIENT / "DhGroundComposite.java").read_text("utf8")
    cover = (MAIN / "resources/assets/radaraddon/shaders/include/far_cover.glsl").read_text("utf8")
    vs = re.search(r'PRIME_VSH = "(.+)";', source)[1].replace(r'\n', '\n')
    prime = ctx.program(vertex_shader=vs, fragment_shader="#version 150\n" + cover + "\n" + block(source, "PRIME_MAIN"))
    plane = (0.05, 1600., 2., 8192.)
    mesh = (16., 147456.)
    for name, value in dict(Mc=0, Dh=1, FarScene=plane, FarBias=(1.5,.002,0,0), FarProj=(1,1,*mesh),
                            FarDhYield=1., FarEmptyGap=1e-5, PackCover=1).items():
        prime[name].value = value
    screen = ctx.vertex_array(prime, [])
    mc, dh = [ctx.texture((n,n), 1, dtype='f4') for n in (S, S//2)]
    z = ctx.depth_texture((S,S))
    target = ctx.framebuffer(depth_attachment=z)
    target.use()
    ctx.enable(gl.DEPTH_TEST)
    ctx.depth_func = '<'
    # z is measured along the view axis. A constant plane is a vertical
    # section wall facing the player, or a roof seen straight down.
    def run(native=None, distant=None, down=False):
        for unit, (t, dist) in enumerate(((mc, native), (dh, distant))):
            d = 1 if dist is None else depth(dist, *plane[2*unit:2*unit+2])
            t.write(np.full(t.size, d, dtype='f4'))
            t.use(unit)
        prime["FarUp"].value = (0,0,1,0) if down else (0,1,0,0)
        target.clear(depth=1)
        screen.render(vertices=3)
        return np.frombuffer(z.read(), dtype='f4').reshape(S,S)[S//2,S//2]

    roof = run(distant=140, down=True)
    behind = run(distant=140)
    assert roof == 0 and run(native=140, down=True) == 0
    assert run(native=30) == 0 and run() == 1
    assert depth(120,*mesh) < behind < depth(139,*mesh)
    assert depth(120,*mesh) < run(native=140) < depth(139,*mesh)
    assert run(native=50, distant=140) < depth(120,*mesh)
    assert run(native=140, distant=70) < depth(120,*mesh)
    assert ctx.error == "GL_NO_ERROR"
    print("PASS pack depth prime, 32/16 depth grids, protected tops, foreground, rear walls and sky")


if __name__ == "__main__":
    main()
