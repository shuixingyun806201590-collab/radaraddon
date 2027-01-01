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


def check_submitted_columns(ctx):
    # Draw the unmodified fragment shader. A clear depth sample cannot tell a
    # missing chunk from the sky above a levelled cliff. The atlas can.
    frag = (MAIN / "resources/assets/radaraddon/shaders/core/far_mesh.fsh").read_text("utf8")
    vert = """#version 150
        uniform vec2 Offset;
        uniform float Alpha;
        out vec4 vertexColor;
        out vec3 normalV, upV, viewPos, objectNormal;
        out vec2 relXZ, worldXZ, texCoord0, objectLight;
        out float vertexDistance, curveSagV, objectWorldY, fadeV, valleyV;
        void main() {
            gl_Position = vec4(gl_VertexID == 1 ? 3. : -1., gl_VertexID == 2 ? 3. : -1., 0., 1.);
            vertexColor = vec4(1., 0., 1., Alpha);
            relXZ = worldXZ = Offset;
            texCoord0 = vec2(.5);
            normalV = upV = objectNormal = vec3(0., 1., 0.);
            objectLight = vec2(0., 15.);
            viewPos = vec3(0., -32., -128.);
            vertexDistance = 128.;
            objectWorldY = 64.;
            curveSagV = valleyV = fadeV = 0.;
        }"""
    p = ctx.program(vertex_shader=vert, fragment_shader=frag)
    draw = ctx.vertex_array(p, [])
    # One 16-block atlas cell per draw, at the actual world cell.
    atlas = ctx.texture((1, 3), 4, dtype="i4")
    atlas.use(1)
    ctx.texture((1, 1), 4, np.ones(4, "f4").tobytes(), dtype="f4").use(0)
    target = ctx.framebuffer(ctx.texture((1, 1), 4, dtype="f4"))
    target.use()
    ctx.disable(gl.DEPTH_TEST)
    for name, value in dict(FarDhCoverage=1, FarObjectShadow=1, FarDhCoverageLevels=1,
                            FarDhLag=(40., 0.), FarDh=(0., 1., 1., 1.), FarFog=(100., 200.)).items():
        p[name].value = value

    def alpha(dh, near, offset=(128, 0), radius=128, water=False, mode=2, surface_pass=0):
        x, z = offset
        atlas.write(np.array([x//16, z//16, 0, 2, 1, 1, 0, 0, dh, near, 0, 0], "i4").tobytes())
        p["Offset"].value = offset
        p["Alpha"].value = 0. if water else 1.
        p["FarMode"].value = mode
        p["FarPass"].value = surface_pass
        p["FarDhOwnershipRadius"].value = radius
        target.clear()
        draw.render(vertices=3)
        return np.frombuffer(target.read(components=4, dtype="f4"), "f4")[3]

    for water, drawn in ((False, 1.), (True, .75)):
        assert alpha(1, 0, (-40, 64), water=water) == 0
        assert alpha(1, 0, water=water) == 0  # radius, including the boundary
        assert alpha(1, 0, (128, 1), water=water) == drawn
        assert alpha(1, 0, radius=0, water=water) == drawn
        assert alpha(0, 0, (16, 16), water=water) == drawn
        assert alpha(0, 1, (16, 16), water=water) == 0
        assert alpha(1, 0, (32, 32), water=water, surface_pass=2 if water else 1) == 0
    assert alpha(1, 0, (32, 32), mode=1, surface_pass=1) == 1  # retain composite depth fallback
    assert ctx.error == "GL_NO_ERROR"
    print("PASS 15 fragment checks for pack ownership, clear depth, water, radius, missing and vanilla cells")


def main():
    ctx = gl.create_standalone_context(require=330)
    source = (CLIENT / "DhGroundComposite.java").read_text("utf8")
    bind = source.split("private static void prime(", 1)[1].split("int dhCompare", 1)[0]
    # A cached _bindTexture hit does not repair a raw sampler binding changed by the pack.
    # The built-in cloud path also changes raw GL bindings. Both paths need this repair.
    statements = [line.strip() for line in bind.splitlines()]
    assert "org.lwjgl.opengl.GL13.glActiveTexture(org.lwjgl.opengl.GL13.GL_TEXTURE0);" in statements
    for raw in ("mcDepth", "dhDepth > 0 ? dhDepth : mcDepth"):
        assert f"GL11.glBindTexture(GL11.GL_TEXTURE_2D, {raw});" in statements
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
    pack = (CLIENT / "DhGroundMeshAfterPack.java").read_text("utf8")
    tag = pack[pack.index("float meshTag("):pack.index("// One owner classification")]
    inset = pack[pack.index("float coverageInset("):pack.index("void buildEdge(")]
    test = ctx.program(vertex_shader=vs, fragment_shader="#version 150\nuniform sampler2D Mesh; out float shade;\n"
                       + tag + inset + "void main(){shade=coverageInset(gl_FragCoord.xy/128.);}")
    mask = np.ones((128,128,4), dtype='f4')
    mask[:,64:,3] = .75
    mask[48:80,48:80,3] = 0
    ctx.texture((128,128),4,mask.tobytes(),dtype='f4').use(0)
    target = ctx.framebuffer(ctx.texture((128,128),1,dtype='f4'))
    target.use()
    ctx.disable(gl.DEPTH_TEST)
    ctx.vertex_array(test,[]).render(vertices=3)
    a = np.frombuffer(target.read(components=1,dtype='f4'),np.float32).reshape(128,128)
    assert a[64,64] == 0 and a[0,0] == 1 and a[20,64] == 1
    assert a[64,47] < .02 and .2 < a[64,37] < .8 and a[64,18] == 1
    assert np.allclose(a[64,:46],a[64,:81:-1],atol=.03)
    assert ctx.error == "GL_NO_ERROR"
    print("PASS pack depth prime, 32/16 depth grids, protected tops, foreground, rear walls and sky")
    check_submitted_columns(ctx)


if __name__ == "__main__":
    main()
