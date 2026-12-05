"""Compare both production shaders on a surfaceless OpenGL context."""
import argparse
import ctypes as C
import json
from pathlib import Path
import sys

import numpy as np


def fixture(kind):
    """Triangle-list tile shape and per-material alpha ranges used by DhGroundMeshBuild."""
    vertices = []
    def vertex(x, z, surface):
        height = -12 if kind in ("ocean","water_only") else 9 if kind == "dry" else x / 22.0
        height += 2.5 * np.cos(z / 31) + 2 * np.sin(x / 27)
        water = surface == "water"
        y = 0.0 if water else height
        band = (int(x / 16) + int(z / 16)) % 3
        alpha = ((0, 72, 127) if water else (128, 192, 255))[band]
        return (x, y, z, .82, .25, .8, alpha/255., x/512+.5, z/512+1, 0, 1, 0)
    for x in range(-240, 240, 16):
        for z in range(-480, 16, 16):
            corners = [(x,z),(x,z+16),(x+16,z+16),(x+16,z)]
            ground = [vertex(*point, "ground") for point in corners]
            layers = [ground]
            if min(v[1] for v in ground) < 0:
                layers.append([vertex(*point, "water") for point in corners])
            if kind == "water_only":
                layers = layers[1:]
            for layer in layers:
                vertices.extend(layer[i] for i in (0, 1, 2, 2, 3, 0))
    return np.ascontiguousarray(vertices, np.float32)


def verify(harness, base, candidate, report):
    sys.path.insert(0, str(harness))
    from gl_harness import GL, perspective
    gl = GL()
    U, I, F, V = C.c_uint, C.c_int, C.c_float, C.c_void_p
    def proc(name, ret, *args):
        return C.CFUNCTYPE(ret, *args)(gl.egl.eglGetProcAddress(name.encode()))
    def new_handle(name):
        h = U()
        proc(name, None, I, C.POINTER(U))(1, C.byref(h))
        return h.value
    def initialize_color_depth(width, height):
        gl.glBindFramebuffer(0x8d40, new_handle("glGenFramebuffers"))
        color = gl.texture(np.zeros((height, width, 4), np.float32))
        gl.glFramebufferTexture2D(0x8d40, 0x8ce0, 0x0de1, color, 0)
        depth = new_handle("glGenRenderbuffers")
        proc("glBindRenderbuffer", None, U, U)(0x8d41, depth)
        proc("glRenderbufferStorage", None, U, U, I, I)(0x8d41, 0x81a6, width, height)
        proc("glFramebufferRenderbuffer", None, U, U, U, U)(0x8d40, 0x8d00, 0x8d41, depth)
        gl.glDrawBuffers(1, (U*1)(0x8ce0))
        assert gl.glCheckFramebufferStatus(0x8d40) == 0x8cd5
        gl.glViewport(0, 0, width, height)

    width, height = 224, 144
    initialize_color_depth(width, height)
    fragment = (base/"far_mesh.fsh").read_text()
    programs = [gl.program((path/"far_mesh.vsh").read_text(), fragment, label=path.name) for path in (base, candidate)]
    instrumented = fragment.replace("void main() {", "uniform int ProbeRaster;\nvoid main() {\n    if (ProbeRaster != 0) { fragColor = vec4(1.0); return; }", 1)
    raster_programs = [gl.program((path/"far_mesh.vsh").read_text(), instrumented, label="potential raster coverage") for path in (base, candidate)]
    defaults = {}
    for u in json.loads((base/"far_mesh.json").read_text())["uniforms"]:
        values = u["values"]
        if u["type"] == "matrix4x4":
            defaults[u["name"]] = np.array(values).reshape(4, 4)
        else:
            values = tuple(map(int if u["type"] == "int" else float, values))
            defaults[u["name"]] = values[0] if len(values) == 1 else values
    coverage = np.zeros((2+4*16, 16, 4), np.int32)
    for level in range(4):
        coverage[0,level] = (-16,-32,level,2+level*16)
        coverage[1,level,:2] = (16,16)
        if level == 1:
            coverage[2+level*16:2+(level+1)*16:3,2:8,1] = 1
    rgba = np.empty((8,8,4), np.float32)
    v,u = np.mgrid[:8,:8] / 8.
    rgba[:] = np.stack((.18+.2*u,.33+.1*v,.28+.05*u,.6+.2*v),axis=2)
    ocean = rgba.copy()
    ocean[:,:,:3] = [.12,.23,.55]
    ocean[:,:,3] = .2
    textures = [gl.texture(rgba, linear=True), gl.texture(ocean, linear=True), gl.texture(rgba),
                gl.texture(np.ones((4,4),np.float32)), gl.texture(np.ones((4,4),np.float32)),
                gl.texture(rgba), gl.texture_int(coverage)[1]]
    names = [s["name"] for s in json.loads((base/"far_mesh.json").read_text())["samplers"]]
    bind_buffer = proc("glBindBuffer", None, U, U)
    set_buffer = proc("glBufferData", None, U, C.c_ssize_t, V, U)
    get_attrib = proc("glGetAttribLocation", I, U, C.c_char_p)
    attr = proc("glVertexAttribPointer", None, U, I, U, C.c_ubyte, I, V)
    enable_attr = proc("glEnableVertexAttribArray", None, U)
    attr_integer = proc("glVertexAttribI2i", None, U, I, I)
    (enable, scissor, depth_clear, depth_func) = (
        proc("glEnable", None, U), proc("glScissor", None, I, I, I, I),
        proc("glClearDepth", None, C.c_double), proc("glDepthFunc", None, U))
    begin = proc("glBeginQuery", None, U, U)
    end = proc("glEndQuery", None, U)
    read_counter = proc("glGetQueryObjectuiv", None, U, U, C.POINTER(U))
    query_types = [0x82f4, 0x82f7, 0x8914] # FRAGMENT_SHADER_INVOCATIONS_ARB, CLIPPING_OUTPUT_PRIMITIVES_ARB, SAMPLES_PASSED
    ids = [new_handle("glGenQueries") for t in query_types]
    default_vao = new_handle("glGenVertexArrays")
    gl.glBindVertexArray(default_vao)
    buf = new_handle("glGenBuffers")
    camera_specs = [(20, 18, 0, 0), (80, 39, 85, -15), (7, -3, -75, 20)]
    scenarios = {
        "plain": {},
        "flight_backfill": {"FarNearOrigin": (-64.,-192.,1.), "FarNear3": (12,10,8,9), "FarNear1": (-1,512,-1,121), "FarDhCoverageLevels": 4},
        "near_owned": {"FarVanillaSquare": (96.,-32.,-112.,1.), "FarNearOrigin": (-64.,-220.,-42.), "FarDhCoverageLevels": 4},
        "fade_curve_optics": {"FarFade": (40.,35.,1.5), "FarCurve": 0.00003, "FarCurveFrom": 30., "FarArt": 1., "FarAo": 1., "FarOptics": 1.},
        "pack": {"FarMode": 1., "FarDhCoverageLevels": 4},
        "owner_debug": {"FarWaterDiag": 6.},
    }
    def render(program, count, camera, overrides, pass_value, raster=False):
        gl.glUseProgram(program)
        for i, (name, tex) in enumerate(zip(names, textures)):
            gl.glActiveTexture(0x84c0+i)
            gl.glBindTexture(0x0de1, tex)
            gl.uniform(program, name, i)
        camera_y, pitch, camera_x, yaw = camera
        angle, heading = np.deg2rad([pitch,yaw])
        c,s = np.cos(angle), np.sin(angle)
        ch,sh = np.cos(heading), np.sin(heading)
        rotation = np.array([[1,0,0,0],[0,c,-s,0],[0,s,c,0],[0,0,0,1]]) @ np.array(
            [[ch,0,sh,0],[0,1,0,0],[-sh,0,ch,0],[0,0,0,1]])
        translate = np.eye(4)
        translate[:3,3] = (-camera_x,-camera_y,0)
        params = {**defaults, "ModelViewMat":rotation@translate, "ProjMat":perspective(.5,1200,width/height,78),
                  "FarPass": float(pass_value), "FarOrigin": (-float(camera_x),-float(camera_y),0.),
                  "FarFog":(200.,950.), "FarWaterLight":(.8,.85,.91), "FarFogColor": (.3,.44,.61,1.),
                  "FarHaze":(350., .4), "FarHazeH":(float(camera_y),45.),
                  "FarDhOwnershipRadius":180., **overrides}
        for name,value in params.items():
            gl.uniform(program,name,value)
        bind_buffer(0x8892, buf)
        for name, size, offset in [("Position",3,0),("Color",4,12),("UV0",2,28),("Normal",3,36)]:
            loc = get_attrib(program, name.encode())
            enable_attr(loc)
            attr(loc, size, 0x1406, 0, 48, offset)
        attr_integer(get_attrib(program,b"UV2"),4,32767)
        enable(0x0b71)
        depth_func(0x0203)
        gl.glDisable(0x0c11)
        depth_clear(1.)
        gl.glClearColor(.04,.08,.13,0.)
        gl.glClear(0x4100)
        enable(0x0c11)
        scissor(width//2,height//4,width//5,height//3)
        depth_clear(.55)
        gl.glClear(0x0100)
        gl.glDisable(0x0c11)
        if raster:
            gl.uniform(program, "ProbeRaster", 1)
            gl.glDisable(0x0b71)
        for target,q in zip(query_types, ids):
            begin(target,q)
        gl.glDrawArrays(4,0,count)
        for target in query_types:
            end(target)
        counters = []
        for q in ids:
            val=U()
            read_counter(q,0x8866,C.byref(val))
            counters.append(val.value)
        pix = np.empty((height,width,4),np.float32)
        depth = np.empty((height,width),np.float32)
        gl.glReadPixels(0,0,width,height,0x1908,0x1406,pix.ctypes.data)
        gl.glReadPixels(0,0,width,height,0x1902,0x1406,depth.ctypes.data)
        assert gl.glGetError() == 0
        return pix, depth, np.array(counters)

    entries = []
    raster_runs = []
    total_visible = 0
    for kind in ("dry","water_only","coast","ocean"):
        geometry = fixture(kind)
        bind_buffer(0x8892,buf)
        set_buffer(0x8892,geometry.nbytes,geometry.ctypes.data,0x88e4)
        for camera_id, camera in enumerate(camera_specs):
            for pass_value in (0,1,2):
                counters = [render(p,len(geometry),camera,{},pass_value,True)[2].tolist() for p in raster_programs]
                # Controls include the dry W that Java skips and a pure water G that its builder does not submit alone.
                if (kind == "dry" and pass_value == 2) or (kind == "water_only" and pass_value == 1):
                    assert counters[0][2] > 0 and counters[1][2] == 0
                raster_runs.append({"fixture":kind, "camera":camera_id, "pass":pass_value, "baseline":counters[0],"candidate":counters[1]})
            for name, overrides in scenarios.items():
                for pass_value in (0,1,2):
                    # Production skips the water draw entirely for a dry VBO.
                    if (kind == "dry" and pass_value == 2) or (kind == "water_only" and pass_value == 1):
                        continue
                    old, new = [render(p,len(geometry),camera,overrides,pass_value) for p in programs]
                    color_diff = np.any(old[0] != new[0], axis=2)
                    depth_diff = old[1] != new[1]
                    if np.any(color_diff):
                        ii=np.argwhere(color_diff)[0]
                        print("different at",ii.tolist(),old[0][*ii].tolist(),new[0][*ii].tolist(), "nonfinite values",np.count_nonzero(~np.isfinite(old[0])),np.count_nonzero(~np.isfinite(new[0])),flush=True)
                    assert not np.any(color_diff) and not np.any(depth_diff), (kind,camera,name,pass_value,color_diff.sum(),depth_diff.sum())
                    visible = int(np.count_nonzero(old[0][:,:,3]))
                    total_visible += visible
                    entries.append({"fixture":kind,"camera":camera_id,"style":name,"pass":pass_value,
                                    "visible":visible,"baseline":old[2].tolist(),"candidate":new[2].tolist()})
    summary={}
    for kind in ("dry","water_only","coast","ocean"):
        for pass_name,modes in [("single",(0,)),("composite",(1,2))]:
            runs = [e for e in entries if e["fixture"]==kind and e["pass"] in modes]
            a,b=[np.sum([e[key] for e in runs],axis=0) for key in ("baseline","candidate")]
            raw_runs = [e for e in raster_runs if e["fixture"]==kind and e["pass"] in modes
                        and not (kind == "dry" and e["pass"] == 2 or kind == "water_only" and e["pass"] == 1)]
            ra, rb = [sum(e[key][2] for e in raw_runs) for key in ("baseline","candidate")]
            assert b[1] <= a[1] and b[2] == a[2] and rb <= ra
            if kind in ("coast","ocean") and pass_name == "composite":
                assert b[1] < a[1] and rb < ra
            if pass_name == "single" or kind in ("dry","water_only"):
                assert np.array_equal(a,b) and ra == rb
            summary[kind+"_"+pass_name]={"baseline":a.tolist(),"candidate":b.tolist(),"potentialSamplesBeforeDepthAndMaterialDiscard":[ra,rb], "potentialSampleReductionPercent":round(100*(1-rb/ra),2)}
    assert total_visible > 100000
    result = {"renderer":gl.renderer, "resolution":[width,height],"fieldOrder":["driverFragmentShaderInvocations","clippingOutputPrimitives","samplesPassed"],
              "pairs":len(entries),"comparedPixels":width*height*len(entries),"visiblePixels":total_visible,"colorMismatches":0,"depthMismatches":0,
              "aggregate":summary,"cases":entries, "coverageProbe":raster_runs}
    report.write_text(json.dumps(result, indent=2)+"\n")
    print(json.dumps({k:v for k,v in result.items() if k not in ("cases","coverageProbe")}, indent=2))

if __name__ == "__main__":
    ap = argparse.ArgumentParser(description=__doc__)
    for name in ("harness","base","candidate","report"):
        ap.add_argument("--"+name, type=Path, required=True)
    verify(**vars(ap.parse_args()))
