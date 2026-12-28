"""Offline OpenGL 3.3 probe for FarFX finite values, depth, and alpha. Requires moderngl."""
import json
import math
from pathlib import Path
import re
import struct

import moderngl as gl


SH = Path(__file__).resolve().parents[3] / "src/main/resources/assets/radaraddon/shaders"
INCLUDE = re.compile(r'#moj_import <radaraddon:([^>]+)>|#include "([^"]+)"')
FIXTURE = """#version 150
uniform vec4 SampleTint;
uniform float Axial;
out vec4 tint;
out float axial;
out vec2 uv;
void main() {
    tint=SampleTint;
    axial=Axial;
    uv=vec2((gl_VertexID<<1)&2, gl_VertexID&2);
    gl_Position=vec4(uv*2.0-1.0,0.0,1.0);
}
"""


def source(path):
    def expand(m):
        if m[1]:
            return source(SH / "include" / m[1])
        if m[2].startswith("shared/"):
            return source(SH / "include" / m[2][7:])
        return source(SH / "cloud" / m[2])
    return INCLUDE.sub(expand, path.read_text(encoding="utf-8"))


def main():
    ctx = gl.create_standalone_context(require=330)
    print(ctx.info["GL_RENDERER"], ctx.info["GL_VERSION"])
    colour = ctx.texture((1, 1), 4, dtype="f4")
    target = ctx.framebuffer([colour])
    hdr = ctx.framebuffer([ctx.texture((1, 1), 3, dtype="f4", internal_format=0x8C3A)])
    expected = (0.125, 0.25, 0.5, 0.625)
    identity = (1., 0., 0., 0., 0., 1., 0., 0., 0., 0., 1., 0., 0., 0., 0., 1.)
    checks = 0
    for name in ("precipitation", "lightning"):
        ctx.program(vertex_shader=source(SH / "cloud" / (name + ".vert")),
                    fragment_shader=source(SH / "cloud" / (name + ".frag"))).release()
    for name in ("far_fx_color", "far_fx_tex", "far_fx_particle", "far_fx_smoke",
                 "far_body_composite", "far_shell", "shockwave_refraction"):
        cfg = json.loads((SH / "core" / (name + ".json")).read_text(encoding="utf-8"))
        vert, frag = [source(SH / "core" / (cfg[k].split(":")[-1] + ext))
                      for k, ext in (("vertex", ".vsh"), ("fragment", ".fsh"))]
        ctx.program(vertex_shader=vert, fragment_shader=frag).release()
        if name in ("far_shell", "shockwave_refraction"):
            continue
        program = ctx.program(vertex_shader=FIXTURE, fragment_shader=frag)
        vao = ctx.vertex_array(program, [])
        body = name == "far_body_composite"
        textures = {}
        for unit, sampler in enumerate(cfg["samplers"]):
            key = sampler["name"]
            if key in program:
                tex = ctx.texture((1, 1), 4, struct.pack("4f", 1, 1, 1, 1), dtype="f4")
                tex.use(unit)
                program[key].value = unit
                textures[key] = tex
        program["FxViewport"].value = (1, 1)
        program["MeshPlanes"].value = (1, 1000)
        if body:
            program["ModelPlanes"].value = (1, 1000)
        else:
            program["Axial"].value = 100

        def draw(sample, want, frame=target):
            nonlocal checks
            if body:
                textures["Sampler0"].write(struct.pack("4f", *sample))
            else:
                program["SampleTint"].value = sample
            frame.use()
            frame.clear(*expected)
            vao.render(vertices=3)
            got = struct.unpack("4f", frame.read(components=4, dtype="f4"))
            assert ctx.error == "GL_NO_ERROR"
            assert all(math.isclose(g, w, abs_tol=1e-5) for g, w in zip(got, want)), (name, sample, got, want)
            checks += 1

        tint = (0.5, 0.25, 0.375, 0.625)
        draw(tint, tint)
        draw((0.1, math.nan, 0.3, 1), expected)
        draw((math.inf, 0.2, 0.5, 1), expected)
        draw((0., 0., 0., math.nan), expected)
        draw((0.1, 0.2, 0.5, -0.3), expected)
        draw((-2., 1., 20., 1.2), (0., 1., 8., 1.))
        draw((-2., 1., 20., 1.), (0., 1., 8., 1.), hdr)
        draw((math.nan, 1., 20., 1.), expected[:3] + (1.,), hdr)
        textures["Sampler1"].write(struct.pack("4f", 0.25, 0, 0, 0))
        draw(tint, expected)
        textures["Sampler1"].write(struct.pack("4f", 1, 1, 1, 1))
        if body:
            textures["Sampler2"].write(struct.pack("4f", math.nan, 0, 0, 0))
            draw(tint, expected)
        elif "CloudPrefixReady" in program:
            program["CloudPrefixReady"].value = 1
            program["CloudPrefixSize"].value = (1, 1)
            program["CloudPrefixRange"].value = 1000
            textures["CloudPrefix"].write(struct.pack("4f", 0.2, 0.3, 0.4, 0.5))
            program["CloudInverseProjection"].value = identity
            draw(tint, (0.45, 0.425, 0.5875, 0.625))
            program["CloudInverseProjection"].value = (0.,) * 16
            draw(tint, tint)
        vao.release()
        program.release()
        for tex in textures.values():
            tex.release()
    print(f"PASS 9 production links and {checks} pixel checks (RGBA32F, R11F_G11F_B10F)")


if __name__ == "__main__":
    main()
