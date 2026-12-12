"""Run the actual cloud shaders against synthetic depth transitions (requires moderngl)."""
from pathlib import Path
import re
import struct
import moderngl

root = Path(__file__).resolve().parents[2] / "src/main/resources/assets/radaraddon/shaders/cloud"
ctx = moderngl.create_standalone_context(require=330)
print(ctx.info["GL_RENDERER"])
vertex = """#version 330 core
out vec2 uv;
void main(){
 uv = vec2((gl_VertexID << 1) & 2, gl_VertexID & 2);
 gl_Position = vec4(uv*2.-1.,0.,1.);
}"""


def source(name):
    return re.sub(r'#include "([^"]+)"', lambda m: source(m[1]), (root/name).read_text(encoding="utf8"))


composite = ctx.program(vertex_shader=vertex, fragment_shader=source("composite.frag"))
p = ctx.program(vertex_shader=vertex, fragment_shader=source("resolve.frag"))
vao = ctx.vertex_array(p, [])
fbo = ctx.framebuffer([ctx.texture((9, 9), 4, dtype="f4") for _ in range(2)])
fbo.use()
identity = (1.,0.,0.,0., 0.,1.,0.,0., 0.,0.,1.,0., 0.,0.,0.,1.)
projection = identity[:8] + (0.,0.,-1.002,-1., 0.,0.,-2.002,0.)
inverse = identity[:8] + (0.,0.,0.,-1./2.002, 0.,0.,-1.,1.002/2.002)
for name, matrix in (("InverseProjection", inverse), ("PreviousInverseViewProjection", inverse),
                     ("CurrentViewProjection", projection), ("PreviousViewProjection", projection),
                     ("InverseView", identity)):
    p[name].write(struct.pack("16f", *matrix))
p["HistoryValid"].value = 1
p["Resolution"].value = (9.,9.)
textures = {}
for unit, name in enumerate(("SceneDepth","Fresh","FreshMeta","History","HistoryMeta","FarDepth","DhDepth")):
    n = 5 if name.startswith("Fresh") else 9
    tex = ctx.texture((n,n), 4, dtype="f4")
    textures[name] = tex
    tex.use(unit)
    p[name].value = unit


def run(old, fresh=100., dz=0., phase=(1.,1.), wind=0.):
    p["SampleOffset"].value = phase
    p["CameraDelta"].value = (0.,0.,dz)
    p["WindDelta"].value = wind
    for name, rgba in (("SceneDepth",(1.001-1.001/100.,0.,0.,0.)),
                       ("Fresh",(.2,)*4), ("FreshMeta",(40.,fresh,0.,1.)),
                       ("History",(.8,)*4), ("HistoryMeta",(40.-dz,old,0.,1.))):
        tex = textures[name]
        tex.write(struct.pack("4f", *rgba) * (tex.width**2))
    vao.render(vertices=3)
    return tuple(struct.unpack("4f", fbo.read(viewport=(4,4,1,1),attachment=i,components=4,dtype="f4"))[3]
                 for i in range(2))


for wind in (0.,.016,.05):
    for old in (60., 106., 400., 14000.):
        alpha, valid = run(old, wind=wind)
        print("wall", old, wind, round(alpha,4), valid)
        assert abs(alpha-.2)<.001 and valid==1.
    assert run(100.,wind=wind)[0]>.79
assert run(90.,dz=10.)[0]>.79
assert run(90.)[0]<.21
assert run(100.,fresh=106.)[1]==0.
assert abs(run(400.,phase=(0.,0.))[0]-.2)<.001
print("PASS history, wind, camera translation, thin foreground and measured phase")
