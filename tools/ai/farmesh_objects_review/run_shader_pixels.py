#!/usr/bin/env python3
"""Independent one-pixel probes of the actual FarMesh shader pair.

Tests the object material and exact ownership branch in a software OpenGL
context. These are controlled shader fixtures, not game screenshots or a
replacement for integrated Minecraft renderer acceptance.
"""
import ctypes as C
import json
import sys

sys.dont_write_bytecode = True
from run_shader_compile import SHADERS, main, signature


def probes(gl, program):
    use_program = signature(gl, "glUseProgram", None, C.c_uint)
    location = signature(gl, "glGetUniformLocation", C.c_int, C.c_uint, C.c_char_p)
    attribute = signature(gl, "glGetAttribLocation", C.c_int, C.c_uint, C.c_char_p)
    uniforms = {}
    for integer, suffix, ctype in ((False, "f", C.c_float), (True, "i", C.c_int)):
        for n in range(1, 5):
            uniforms[integer, n] = signature(gl, f"glUniform{n}{suffix}", None,
                                            C.c_int, *([ctype] * n))

    def uniform(name, *values, integer=False, required=False):
        where = location(program, name.encode())
        if where < 0:
            if required:
                raise AssertionError(f"Missing active production uniform: {name}")
            return
        uniforms[integer, len(values)](where, *values)

    use_program(program)
    matrix = signature(gl, "glUniformMatrix4fv", None, C.c_int, C.c_int,
                       C.c_ubyte, C.POINTER(C.c_float))
    for spec in json.loads((SHADERS / "far_mesh.json").read_text())["uniforms"]:
        where = location(program, spec["name"].encode())
        if where < 0:
            continue
        values = spec["values"]
        if spec["type"] == "matrix4x4":
            matrix(where, 1, 0, (C.c_float * 16)(*values))
        elif spec["count"] <= 4:
            uniform(spec["name"], *values, integer=spec["type"] == "int")
        else:
            raise AssertionError(f"Unhandled production default: {spec}")
    # Plain no-fog/no-art fixture isolates RGB ownership from lighting/fog.
    uniform("FarObject", 0.0, required=True)
    uniform("FarFog", 100000.0, 100001.0)
    uniform("FarOrigin", 8.0, 0.0, 8.0)
    uniform("FarPass", 0.0)
    uniform("FarMode", 0.0)
    uniform("FarArt", 0.0)
    uniform("FarLight", 0.0, 1.0, 1.0, 1.0)
    uniform("FarDh", 0.0, 0.0, 0.0, 0.0)
    uniform("FarNearOrigin", 0.0, 0.0, 0.0)
    uniform("FarVanillaSquare", 0.0, 0.0, 0.0, 0.0)
    uniform("FarCurve", 0.0)
    uniform("FarCurveFrom", 0.0)
    uniform("FarFade", 0.0, 0.0, 0.0)
    uniform("FarAo", 0.0)
    uniform("FarOptics", 0.0)
    uniform("FarHighAir", 0.0)
    uniform("FarSkyParams", 0.0, 0.0, 0.0)
    uniform("FarWaterLight", 0.99, 0.99, 0.99)
    uniform("FarGlow", 0.0)
    uniform("FarLandLit", 0.0)
    uniform("FarWaterDiag", 0.0)
    uniform("FarDebug", 0.0)
    uniform("FarCloud", 0.0, 0.0, 0.0, 0.0)
    uniform("FarCloudSun", 0.0, 0.0, 0.0, 0.0)
    uniform("FarDhCoverageLevels", 1, integer=True)
    uniform("FarDhCoverageCameraCell", 0, 0, integer=True)
    uniform("FarDhCoverageCameraFraction", 0.0, 0.0)
    uniform("FarDhOwnershipRadius", 100.0)

    generate = signature(gl, "glGenTextures", None, C.c_int, C.POINTER(C.c_uint))
    active_texture = signature(gl, "glActiveTexture", None, C.c_uint)
    bind_texture = signature(gl, "glBindTexture", None, C.c_uint, C.c_uint)
    texture_parameter = signature(gl, "glTexParameteri", None, C.c_uint, C.c_uint, C.c_int)
    texture_image = signature(gl, "glTexImage2D", None, C.c_uint, C.c_int, C.c_int,
                              C.c_int, C.c_int, C.c_int, C.c_uint, C.c_uint, C.c_void_p)
    texture_ids = (C.c_uint * 7)()
    generate(7, texture_ids)
    for unit in range(7):
        active_texture(0x84C0 + unit)
        bind_texture(0x0DE1, texture_ids[unit])
        texture_parameter(0x0DE1, 0x2801, 0x2600)  # min=nearest
        texture_parameter(0x0DE1, 0x2800, 0x2600)  # mag=nearest
        texture_parameter(0x0DE1, 0x2802, 0x812F)
        texture_parameter(0x0DE1, 0x2803, 0x812F)
        if unit < 6:
            rgba = (31, 77, 155, 255) if unit == 1 else (51, 153, 51, 255)
            texture_image(0x0DE1, 0, 0x8058, 1, 1, 0, 0x1908, 0x1401,
                          (C.c_ubyte * 4)(*rgba))
    for name, unit in (("Sampler0", 0), ("Sampler1", 1), ("Sampler2", 2),
                       ("DhDepth", 3), ("McDepth", 4), ("MacroMap", 5), ("FarDhCoverage", 6)):
        uniform(name, unit, integer=True)

    def owners(dh=0, vanilla=0, objects=0):
        # One exactly bounded chunk cell. Header mirrors DhGroundDhCoverageAtlas.
        pixels = (C.c_int * 12)(0, 0, 0, 2, 1, 1, 0, 0, dh, vanilla, objects, 0)
        active_texture(0x84C0 + 6)
        bind_texture(0x0DE1, texture_ids[6])
        texture_image(0x0DE1, 0, 0x8D82, 1, 3, 0, 0x8D99, 0x1404, pixels)

    vertex_arrays = (C.c_uint * 1)()
    signature(gl, "glGenVertexArrays", None, C.c_int, C.POINTER(C.c_uint))(1, vertex_arrays)
    signature(gl, "glBindVertexArray", None, C.c_uint)(vertex_arrays[0])
    buffers = (C.c_uint * 1)()
    signature(gl, "glGenBuffers", None, C.c_int, C.POINTER(C.c_uint))(1, buffers)
    signature(gl, "glBindBuffer", None, C.c_uint, C.c_uint)(0x8892, buffers[0])
    vertices = (C.c_float * 9)(-1.0, -1.0, -0.5, 3.0, -1.0, -0.5, -1.0, 3.0, -0.5)
    signature(gl, "glBufferData", None, C.c_uint, C.c_ssize_t, C.c_void_p, C.c_uint)(
        0x8892, C.sizeof(vertices), vertices, 0x88E4)
    position = attribute(program, b"Position")
    if position < 0:
        raise AssertionError("Production vertex Position is missing")
    signature(gl, "glEnableVertexAttribArray", None, C.c_uint)(position)
    signature(gl, "glVertexAttribPointer", None, C.c_uint, C.c_int, C.c_uint,
              C.c_ubyte, C.c_int, C.c_void_p)(position, 3, 0x1406, 0, 0, None)
    color_at = attribute(program, b"Color")
    normal_at = attribute(program, b"Normal")
    uv_at = attribute(program, b"UV0")
    fade_at = attribute(program, b"UV2")
    attrib4 = signature(gl, "glVertexAttrib4f", None, C.c_uint,
                        C.c_float, C.c_float, C.c_float, C.c_float)
    attrib3 = signature(gl, "glVertexAttrib3f", None, C.c_uint, C.c_float, C.c_float, C.c_float)
    attrib2 = signature(gl, "glVertexAttrib2f", None, C.c_uint, C.c_float, C.c_float)
    if normal_at >= 0:
        attrib3(normal_at, 0.0, 1.0, 0.0)
    if uv_at >= 0:
        attrib2(uv_at, 0.0, 0.5)
    if fade_at >= 0:
        signature(gl, "glVertexAttribI4i", None, C.c_uint, C.c_int, C.c_int, C.c_int, C.c_int)(
            fade_at, 0, -1, 0, 0)
    signature(gl, "glViewport", None, C.c_int, C.c_int, C.c_int, C.c_int)(0, 0, 1, 1)
    disable = signature(gl, "glDisable", None, C.c_uint)
    for capability in (0x0BE2, 0x0B71, 0x0B44, 0x8DB9):
        disable(capability)  # blending/depth/culling/sRGB off
    clear_color = signature(gl, "glClearColor", None, C.c_float, C.c_float, C.c_float, C.c_float)
    clear = signature(gl, "glClear", None, C.c_uint)
    draw = signature(gl, "glDrawArrays", None, C.c_uint, C.c_int, C.c_int)
    read = signature(gl, "glReadPixels", None, C.c_int, C.c_int, C.c_int, C.c_int,
                     C.c_uint, C.c_uint, C.c_void_p)
    error = signature(gl, "glGetError", C.c_uint)

    def pixel(object_layer=False, alpha=1.0, pass_number=0.0, rgb=(0.9, 0.15, 0.05)):
        uniform("FarObject", float(object_layer), required=True)
        uniform("FarPass", pass_number)
        attrib4(color_at, *rgb, alpha)
        clear_color(0.0, 0.0, 0.0, 0.0)
        clear(0x4000)
        draw(0x0004, 0, 3)
        result = (C.c_ubyte * 4)()
        read(0, 0, 1, 1, 0x1908, 0x1401, result)
        problem = error()
        if problem:
            raise AssertionError(f"OpenGL error 0x{problem:04x}")
        return tuple(result)

    outcomes = []

    def check(name, value, predicate):
        if not predicate(value):
            raise AssertionError(f"{name}: FAIL pixel={value}")
        outcomes.append((name, value))

    visible = lambda p: p[3] == 255
    hidden = lambda p: p == (0, 0, 0, 0)
    red = lambda p: p[3] == 255 and p[0] > 150 and p[1] < 70 and p[2] < 50
    owners()
    check("baseline terrain still uses green atlas", pixel(), lambda p: visible(p) and p[1] > p[0] * 2)
    check("observed roof uses actual red RGB", pixel(True), red)
    owners(objects=1)
    check("object ownership clips old ground", pixel(), hidden)
    check("object ownership clips old water", pixel(alpha=0.25), hidden)
    check("observed roof bypasses own ownership", pixel(True), red)
    check("observed water bypasses own ownership", pixel(True, alpha=0.25), red)
    check("ground pass keeps observed solid", pixel(True, pass_number=1.0), red)
    check("ground pass rejects observed water", pixel(True, alpha=0.25, pass_number=1.0), hidden)
    check("water pass rejects observed solid", pixel(True, pass_number=2.0), hidden)
    check("water pass keeps observed water", pixel(True, alpha=0.25, pass_number=2.0), red)
    owners(vanilla=1, objects=1)
    check("vanilla ownership still clips objects", pixel(True), hidden)
    owners(dh=1, objects=1)
    check("visible DH ownership still clips objects", pixel(True), hidden)
    uniform("FarDhOwnershipRadius", 0.0)
    check("unavailable DH draw does not hide objects", pixel(True), red)
    uniform("FarDhOwnershipRadius", 100.0)
    owners(objects=1)
    uniform("FarOrigin", 24.0, 0.0, 8.0)
    check("neighboring unknown chunk remains visible", pixel(), visible)
    uniform("FarOrigin", -8.0, 0.0, 8.0)
    check("negative neighboring unknown chunk remains visible", pixel(), visible)
    uniform("FarOrigin", 8.0, 0.0, 8.0)
    # Real wall RGB must not inherit terrain's water-depth alpha or top RGB.
    if normal_at >= 0:
        attrib3(normal_at, 1.0, 0.0, 0.0)
    ordinary_wall = pixel(True)
    check("vertical wall keeps actual material hue", ordinary_wall,
          lambda p: visible(p) and p[0] > p[1] * 3 and p[0] > p[2] * 5)
    active_texture(0x84C0 + 1)
    bind_texture(0x0DE1, texture_ids[1])
    texture_image(0x0DE1, 0, 0x8058, 1, 1, 0, 0x1908, 0x1401,
                  (C.c_ubyte * 4)(31, 77, 155, 96))  # terrain atlas claims a deep seabed here
    check("terrain seabed depth cannot darken a real wall", pixel(True), lambda p: p == ordinary_wall)
    uniform("FarArt", 1.0)
    uniform("FarHaze", 1.5, 0.9)
    uniform("FarHazeH", 0.0, 8000.0)
    artistic_wall = pixel(True)
    active_texture(0x84C0)
    bind_texture(0x0DE1, texture_ids[0])
    texture_image(0x0DE1, 0, 0x8058, 1, 1, 0, 0x1908, 0x1401,
                  (C.c_ubyte * 4)(255, 0, 255, 255))
    check("artistic haze does not blur objects into terrain atlas", pixel(True), lambda p: p == artistic_wall)
    uniform("FarArt", 0.0)
    uniform("FarLandLit", 1.0)
    uniform("FarWaterLight", 0.03, 0.03, 0.03)
    check("ordinary observed wall follows night lighting", pixel(True), lambda p: visible(p) and max(p[:3]) < 20)
    if uv_at >= 0:
        attrib2(uv_at, 1.0, 0.5)  # production writer's lava emission marker
    check("observed lava retains emission at night", pixel(True, rgb=(1.0, 0.3, 0.02)),
          lambda p: visible(p) and p[0] > 240 and 60 < p[1] < 90 and p[2] < 15)
    for name, result in outcomes:
        print(f"PIXEL PASS {name}: {result}")
    print(f"FarMesh actual shader pixel probes: {len(outcomes)} passed")
    print("Scope: one-pixel controlled software-GL fixtures; not a game screenshot, full scene, or performance result.")
    signature(gl, "glDeleteBuffers", None, C.c_int, C.POINTER(C.c_uint))(1, buffers)
    signature(gl, "glDeleteVertexArrays", None, C.c_int, C.POINTER(C.c_uint))(1, vertex_arrays)
    signature(gl, "glDeleteTextures", None, C.c_int, C.POINTER(C.c_uint))(7, texture_ids)


if __name__ == "__main__":
    main(probes)
