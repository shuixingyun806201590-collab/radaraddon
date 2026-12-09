#!/usr/bin/env python3
"""Compile/link the actual FarMesh shaders in surfaceless desktop OpenGL.

This is a software-driver shader check, not a Minecraft/Forge or visual test.
Uses the system EGL/OpenGL libraries through ctypes; no Python GL package.
"""
import ctypes as C
import hashlib
from pathlib import Path


ROOT = Path(__file__).resolve().parents[3]
SHADERS = ROOT / "src/main/resources/assets/radaraddon/shaders/core"


def signature(library, name, result, *arguments):
    function = getattr(library, name)
    function.restype = result
    function.argtypes = arguments
    return function


def main(probe=None):
    egl = C.CDLL("libEGL.so.1")
    gl = C.CDLL("libGL.so.1")
    get_proc = signature(egl, "eglGetProcAddress", C.c_void_p, C.c_char_p)
    address = get_proc(b"eglGetPlatformDisplayEXT")
    if not address:
        raise RuntimeError("EGL surfaceless platform entry point unavailable")
    get_display = C.CFUNCTYPE(C.c_void_p, C.c_uint, C.c_void_p, C.POINTER(C.c_int))(address)
    display = get_display(0x31DD, None, None)  # EGL_PLATFORM_SURFACELESS_MESA
    initialize = signature(egl, "eglInitialize", C.c_uint, C.c_void_p,
                           C.POINTER(C.c_int), C.POINTER(C.c_int))
    major, minor = C.c_int(), C.c_int()
    if not initialize(display, C.byref(major), C.byref(minor)):
        raise RuntimeError("Cannot initialize surfaceless EGL")
    bind_api = signature(egl, "eglBindAPI", C.c_uint, C.c_uint)
    if not bind_api(0x30A2):  # EGL_OPENGL_API
        raise RuntimeError("Cannot bind desktop OpenGL")
    choose = signature(egl, "eglChooseConfig", C.c_uint, C.c_void_p,
                       C.POINTER(C.c_int), C.POINTER(C.c_void_p), C.c_int,
                       C.POINTER(C.c_int))
    # Pbuffer + desktop OpenGL + 8-bit RGBA.
    attributes = (C.c_int * 15)(0x3033, 1, 0x3040, 8, 0x3024, 8,
                               0x3023, 8, 0x3022, 8, 0x3021, 8,
                               0x3025, 0, 0x3038)
    config, count = C.c_void_p(), C.c_int()
    if not choose(display, attributes, C.byref(config), 1, C.byref(count)) or count.value < 1:
        raise RuntimeError("No suitable desktop OpenGL pbuffer configuration")
    create_surface = signature(egl, "eglCreatePbufferSurface", C.c_void_p,
                               C.c_void_p, C.c_void_p, C.POINTER(C.c_int))
    surface = create_surface(display, config, (C.c_int * 5)(0x3057, 1, 0x3056, 1, 0x3038))
    create_context = signature(egl, "eglCreateContext", C.c_void_p,
                               C.c_void_p, C.c_void_p, C.c_void_p, C.POINTER(C.c_int))
    context = create_context(display, config, None,
                             (C.c_int * 7)(0x3098, 3, 0x30FB, 2, 0x30FD, 1, 0x3038))
    if not surface or not context:
        raise RuntimeError("Cannot create OpenGL 3.2 core context and pbuffer")
    current = signature(egl, "eglMakeCurrent", C.c_uint,
                        C.c_void_p, C.c_void_p, C.c_void_p, C.c_void_p)
    if not current(display, surface, surface, context):
        raise RuntimeError("Cannot make shader-check context current")
    get_string = signature(gl, "glGetString", C.c_char_p, C.c_uint)
    print("EGL", major.value, minor.value)
    for label, enum in (("vendor", 0x1F00), ("renderer", 0x1F01), ("version", 0x1F02)):
        value = get_string(enum)
        print(f"OpenGL {label}: {value.decode() if value else 'unavailable'}")

    create_shader = signature(gl, "glCreateShader", C.c_uint, C.c_uint)
    shader_source = signature(gl, "glShaderSource", None, C.c_uint, C.c_int,
                              C.POINTER(C.c_char_p), C.POINTER(C.c_int))
    compile_shader = signature(gl, "glCompileShader", None, C.c_uint)
    shader_iv = signature(gl, "glGetShaderiv", None, C.c_uint, C.c_uint, C.POINTER(C.c_int))
    shader_log = signature(gl, "glGetShaderInfoLog", None, C.c_uint, C.c_int,
                           C.POINTER(C.c_int), C.c_char_p)
    shader_ids = []
    for filename, kind in (("far_mesh.vsh", 0x8B31), ("far_mesh.fsh", 0x8B30)):
        source = (SHADERS / filename).read_bytes()
        if b"#moj_import" in source:
            raise RuntimeError("Resolve Minecraft includes before compiling this shader")
        shader = create_shader(kind)
        shader_ids.append(shader)
        data = C.c_char_p(source)
        length = C.c_int(len(source))
        shader_source(shader, 1, C.byref(data), C.byref(length))
        compile_shader(shader)
        status, log_length = C.c_int(), C.c_int()
        shader_iv(shader, 0x8B81, C.byref(status))
        shader_iv(shader, 0x8B84, C.byref(log_length))
        if log_length.value > 1:
            log = C.create_string_buffer(log_length.value)
            shader_log(shader, len(log), None, log)
            print(filename, log.value.decode(errors="replace"))
        print(f"{filename}: {'PASS' if status.value else 'FAIL'} sha256={hashlib.sha256(source).hexdigest()}")
        if not status.value:
            raise RuntimeError(f"Shader compilation failed: {filename}")

    create_program = signature(gl, "glCreateProgram", C.c_uint)
    attach = signature(gl, "glAttachShader", None, C.c_uint, C.c_uint)
    link = signature(gl, "glLinkProgram", None, C.c_uint)
    program_iv = signature(gl, "glGetProgramiv", None, C.c_uint, C.c_uint, C.POINTER(C.c_int))
    program_log = signature(gl, "glGetProgramInfoLog", None, C.c_uint, C.c_int,
                            C.POINTER(C.c_int), C.c_char_p)
    program = create_program()
    for shader in shader_ids:
        attach(program, shader)
    link(program)
    status, log_length = C.c_int(), C.c_int()
    program_iv(program, 0x8B82, C.byref(status))
    program_iv(program, 0x8B84, C.byref(log_length))
    if log_length.value > 1:
        log = C.create_string_buffer(log_length.value)
        program_log(program, len(log), None, log)
        print(log.value.decode(errors="replace"))
    print("far_mesh vertex/fragment link:", "PASS" if status.value else "FAIL")
    if not status.value:
        raise RuntimeError("FarMesh shader interface link failed")
    if probe is not None:
        probe(gl, program)
    signature(gl, "glDeleteProgram", None, C.c_uint)(program)
    delete_shader = signature(gl, "glDeleteShader", None, C.c_uint)
    for shader in shader_ids:
        delete_shader(shader)
    current(display, None, None, None)
    signature(egl, "eglDestroyContext", C.c_uint, C.c_void_p, C.c_void_p)(display, context)
    signature(egl, "eglDestroySurface", C.c_uint, C.c_void_p, C.c_void_p)(display, surface)
    signature(egl, "eglTerminate", C.c_uint, C.c_void_p)(display)
    print("Scope: real software-driver compilation/link" + (" and the named pixel probes" if probe else " only")
          + "; no game, GPU pacing, or visual acceptance claim.")


if __name__ == "__main__":
    main()
