"""Small real-GL test runner using EGL/Mesa; no Python GL package or game stubs.

Only the test harness uses ctypes. Production GLSL is loaded without rewriting it.
On Linux, Mesa's surfaceless EGL backend is enough; no window/X server is needed.
"""
from __future__ import annotations

import ctypes as C
import os
from pathlib import Path

import numpy as np


class GL:
    def __init__(self):
        os.environ.setdefault("LIBGL_ALWAYS_SOFTWARE", "1")
        self.egl = C.CDLL("libEGL.so.1")
        self.egl.eglGetProcAddress.argtypes = [C.c_char_p]
        self.egl.eglGetProcAddress.restype = C.c_void_p
        platform = C.CFUNCTYPE(C.c_void_p, C.c_uint, C.c_void_p, C.POINTER(C.c_int))(
            self.egl.eglGetProcAddress(b"eglGetPlatformDisplayEXT"))
        self.display = platform(0x31DD, None, None)  # EGL_PLATFORM_SURFACELESS_MESA
        self.egl.eglInitialize.argtypes = [C.c_void_p, C.POINTER(C.c_int), C.POINTER(C.c_int)]
        self.egl.eglInitialize.restype = C.c_uint
        major, minor = C.c_int(), C.c_int()
        if not self.egl.eglInitialize(self.display, C.byref(major), C.byref(minor)):
            raise RuntimeError("Surfaceless EGL initialization failed")
        self.egl.eglBindAPI.argtypes = [C.c_uint]
        if not self.egl.eglBindAPI(0x30A2):  # EGL_OPENGL_API
            raise RuntimeError("EGL could not bind OpenGL")
        attrs = (C.c_int * 13)(0x3024, 8, 0x3023, 8, 0x3022, 8,
                              0x3033, 1, 0x3040, 8, 0x3021, 8, 0x3038)
        config, count = C.c_void_p(), C.c_int()
        self.egl.eglChooseConfig.argtypes = [C.c_void_p, C.POINTER(C.c_int),
                                            C.POINTER(C.c_void_p), C.c_int, C.POINTER(C.c_int)]
        if not self.egl.eglChooseConfig(self.display, attrs, C.byref(config), 1, C.byref(count)) or not count.value:
            raise RuntimeError("EGL has no OpenGL pbuffer config")
        self.egl.eglCreateContext.argtypes = [C.c_void_p, C.c_void_p, C.c_void_p, C.POINTER(C.c_int)]
        self.egl.eglCreateContext.restype = C.c_void_p
        self.context = self.egl.eglCreateContext(self.display, config, None,
            (C.c_int * 7)(0x3098, 3, 0x30FB, 3, 0x30FD, 1, 0x3038))
        self.egl.eglCreatePbufferSurface.argtypes = [C.c_void_p, C.c_void_p, C.POINTER(C.c_int)]
        self.egl.eglCreatePbufferSurface.restype = C.c_void_p
        self.surface = self.egl.eglCreatePbufferSurface(self.display, config,
            (C.c_int * 5)(0x3057, 4, 0x3056, 4, 0x3038))
        self.egl.eglMakeCurrent.argtypes = [C.c_void_p] * 4
        if not self.context or not self.egl.eglMakeCurrent(self.display, self.surface, self.surface, self.context):
            raise RuntimeError("EGL could not activate OpenGL 3.3 core")
        U, I, F, V = C.c_uint, C.c_int, C.c_float, C.c_void_p
        P = C.POINTER
        signatures = {
            "glGetString": (C.c_char_p, [U]), "glGetError": (U, []),
            "glCreateShader": (U, [U]), "glShaderSource": (None, [U, I, P(C.c_char_p), P(I)]),
            "glCompileShader": (None, [U]), "glGetShaderiv": (None, [U, U, P(I)]),
            "glGetShaderInfoLog": (None, [U, I, P(I), V]),
            "glCreateProgram": (U, []), "glAttachShader": (None, [U, U]),
            "glLinkProgram": (None, [U]), "glGetProgramiv": (None, [U, U, P(I)]),
            "glGetProgramInfoLog": (None, [U, I, P(I), V]),
            "glUseProgram": (None, [U]), "glDeleteShader": (None, [U]),
            "glGetUniformLocation": (I, [U, C.c_char_p]),
            "glUniform1i": (None, [I, I]), "glUniform1f": (None, [I, F]),
            "glUniform2i": (None, [I, I, I]),
            "glUniform2f": (None, [I, F, F]), "glUniform3f": (None, [I, F, F, F]),
            "glUniform4f": (None, [I, F, F, F, F]),
            "glUniform4i": (None, [I, I, I, I, I]),
            "glUniformMatrix4fv": (None, [I, I, C.c_ubyte, P(F)]),
            "glGenTextures": (None, [I, P(U)]), "glDeleteTextures": (None, [I, P(U)]),
            "glActiveTexture": (None, [U]), "glBindTexture": (None, [U, U]),
            "glTexImage2D": (None, [U, I, I, I, I, I, U, U, V]),
            "glTexImage3D": (None, [U, I, I, I, I, I, I, U, U, V]),
            "glTexParameteri": (None, [U, U, I]),
            "glGenFramebuffers": (None, [I, P(U)]), "glBindFramebuffer": (None, [U, U]),
            "glFramebufferTexture2D": (None, [U, U, U, U, I]),
            "glCheckFramebufferStatus": (U, [U]), "glDrawBuffers": (None, [I, P(U)]),
            "glGenVertexArrays": (None, [I, P(U)]), "glBindVertexArray": (None, [U]),
            "glViewport": (None, [I, I, I, I]), "glDrawArrays": (None, [U, I, I]),
            "glReadBuffer": (None, [U]), "glReadPixels": (None, [I, I, I, I, U, U, V]),
            "glDisable": (None, [U]), "glFinish": (None, []),
            "glClearColor": (None, [F, F, F, F]), "glClear": (None, [U]),
        }
        for name, (result, arguments) in signatures.items():
            ptr = self.egl.eglGetProcAddress(name.encode())
            if not ptr:
                raise RuntimeError(f"Missing OpenGL function {name}")
            setattr(self, name, C.CFUNCTYPE(result, *arguments)(ptr))
        self.version = self.glGetString(0x1F02).decode()
        self.renderer = self.glGetString(0x1F01).decode()
        vao = U()
        self.glGenVertexArrays(1, C.byref(vao))
        self.glBindVertexArray(vao)
        for capability in (0x0BE2, 0x0B71, 0x0B44, 0x0C11):
            self.glDisable(capability)  # Blend, depth, cull, scissor

    def shader(self, source, kind, label):
        handle = self.glCreateShader(kind)
        text = C.c_char_p(source.encode())
        self.glShaderSource(handle, 1, C.byref(text), None)
        self.glCompileShader(handle)
        status = C.c_int()
        self.glGetShaderiv(handle, 0x8B81, C.byref(status))
        if not status.value:
            log = C.create_string_buffer(65536)
            self.glGetShaderInfoLog(handle, len(log), None, log)
            raise AssertionError(f"{label} compile failed:\n{log.value.decode()}")
        return handle

    def program(self, vertex, fragment, label="test"):
        vs = self.shader(vertex, 0x8B31, label + " vertex")
        fs = self.shader(fragment, 0x8B30, label + " fragment")
        program = self.glCreateProgram()
        self.glAttachShader(program, vs)
        self.glAttachShader(program, fs)
        self.glLinkProgram(program)
        status = C.c_int()
        self.glGetProgramiv(program, 0x8B82, C.byref(status))
        if not status.value:
            log = C.create_string_buffer(65536)
            self.glGetProgramInfoLog(program, len(log), None, log)
            raise AssertionError(f"{label} link failed:\n{log.value.decode()}")
        self.glDeleteShader(vs)
        self.glDeleteShader(fs)
        return program

    def uniform(self, program, name, value):
        location = self.glGetUniformLocation(program, name.encode())
        if location < 0:
            return  # Optional production uniforms may optimize out.
        if isinstance(value, (int, np.integer)):
            self.glUniform1i(location, int(value))
        elif np.asarray(value).shape == (4, 4):
            matrix = np.ascontiguousarray(value, dtype=np.float32)
            self.glUniformMatrix4fv(location, 1, 1, matrix.ctypes.data_as(C.POINTER(C.c_float)))
        elif np.asarray(value).ndim == 0:
            self.glUniform1f(location, float(value))
        elif isinstance(value, tuple) and len(value) in (2, 4) and all(isinstance(v, int) for v in value):
            getattr(self, f"glUniform{len(value)}i")(location, *value)
        else:
            getattr(self, f"glUniform{len(value)}f")(location, *map(float, value))

    def texture(self, data, *, linear=False):
        data = np.ascontiguousarray(data, dtype=np.float32)
        if data.ndim == 2:
            data = data[..., None]
        height, width, components = data.shape
        format_ = {1: 0x1903, 2: 0x8227, 3: 0x1907, 4: 0x1908}[components]
        internal = {1: 0x822E, 2: 0x8230, 3: 0x8815, 4: 0x8814}[components]
        handle = C.c_uint()
        self.glGenTextures(1, C.byref(handle))
        self.glBindTexture(0x0DE1, handle.value)
        self.glTexImage2D(0x0DE1, 0, internal, width, height, 0, format_, 0x1406, data.ctypes.data)
        for parameter in (0x2801, 0x2800):
            self.glTexParameteri(0x0DE1, parameter, 0x2601 if linear else 0x2600)
        for parameter in (0x2802, 0x2803):
            self.glTexParameteri(0x0DE1, parameter, 0x812F)
        return handle.value

    def texture3d(self, data):
        data = np.ascontiguousarray(data, dtype=np.float32)
        depth, height, width, components = data.shape
        if components != 4:
            raise ValueError("3D fixtures use RGBA")
        handle = C.c_uint()
        self.glGenTextures(1, C.byref(handle))
        self.glBindTexture(0x806F, handle.value)
        self.glTexImage3D(0x806F, 0, 0x8814, width, height, depth, 0, 0x1908, 0x1406, data.ctypes.data)
        for parameter in (0x2801, 0x2800):
            self.glTexParameteri(0x806F, parameter, 0x2601)
        for parameter in (0x2802, 0x2803, 0x8072):
            self.glTexParameteri(0x806F, parameter, 0x2901)
        return (0x806F, handle.value)

    def texture_int(self, data):
        data = np.ascontiguousarray(data, dtype=np.int32)
        height, width, components = data.shape
        if components != 4:
            raise ValueError("Coverage fixtures use RGBA32I")
        handle = C.c_uint()
        self.glGenTextures(1, C.byref(handle))
        self.glBindTexture(0x0DE1, handle.value)
        self.glTexImage2D(0x0DE1, 0, 0x8D82, width, height, 0, 0x8D99, 0x1404, data.ctypes.data)
        for parameter in (0x2801, 0x2800):
            self.glTexParameteri(0x0DE1, parameter, 0x2600)
        for parameter in (0x2802, 0x2803):
            self.glTexParameteri(0x0DE1, parameter, 0x812F)
        return (0x0DE1, handle.value)

    def draw(self, program, width, height, textures=None, uniforms=None, outputs=1):
        self.glActiveTexture(0x84C0)
        framebuffer = C.c_uint()
        self.glGenFramebuffers(1, C.byref(framebuffer))
        self.glBindFramebuffer(0x8D40, framebuffer.value)
        for i in range(outputs):
            target = self.texture(np.zeros((height, width, 4), np.float32))
            self.glFramebufferTexture2D(0x8D40, 0x8CE0 + i, 0x0DE1, target, 0)
        attachments = (C.c_uint * outputs)(*(0x8CE0 + i for i in range(outputs)))
        self.glDrawBuffers(outputs, attachments)
        if self.glCheckFramebufferStatus(0x8D40) != 0x8CD5:
            raise AssertionError("Incomplete test framebuffer")
        self.glViewport(0, 0, width, height)
        self.glUseProgram(program)
        for unit, (name, data) in enumerate((textures or {}).items()):
            self.glActiveTexture(0x84C0 + unit)
            if isinstance(data, tuple):
                target, texture = data
            else:
                target = 0x0DE1
                texture = data if isinstance(data, int) else self.texture(data)
            self.glBindTexture(target, texture)
            self.uniform(program, name, unit)
        for name, value in (uniforms or {}).items():
            self.uniform(program, name, value)
        self.glClearColor(0, 0, 0, 0)
        self.glClear(0x4000)
        self.glDrawArrays(0x0004, 0, 3)
        self.glFinish()
        results = []
        for i in range(outputs):
            result = np.empty((height, width, 4), np.float32)
            self.glReadBuffer(0x8CE0 + i)
            self.glReadPixels(0, 0, width, height, 0x1908, 0x1406, result.ctypes.data)
            results.append(result)
        error = self.glGetError()
        if error:
            raise AssertionError(f"OpenGL error 0x{error:04x}")
        return results[0] if outputs == 1 else results


def perspective(near=0.05, far=1024.0, aspect=2.0, fov=60.0):
    scale = 1.0 / np.tan(np.deg2rad(fov) / 2)
    return np.array([[scale/aspect, 0, 0, 0], [0, scale, 0, 0],
                     [0, 0, -(far+near)/(far-near), -2*far*near/(far-near)],
                     [0, 0, -1, 0]], dtype=np.float64)


def depth_for(distance, near, far):
    return np.asarray((far/(far-near)) * (1.0-near/np.asarray(distance)), dtype=np.float32)


def function(source, name):
    """Extract an actual production GLSL function for numerical probes."""
    import re
    match = re.search(r"\b(?:float|vec[234]|bool)\s+" + re.escape(name) + r"\s*\(", source)
    if not match:
        raise AssertionError(f"Missing GLSL function: {name}")
    start = source.index("{", match.start())
    level = 1
    end = start + 1
    while level:
        level += (source[end] == "{") - (source[end] == "}")
        end += 1
    return source[match.start():end]


def read_shader(path, stack=()):
    """Resolve the local quoted includes used by CloudProgram, preserving source."""
    import re
    path = Path(path)
    if path in stack:
        raise ValueError(f"Cyclic GLSL include: {path}")
    source = path.read_text()
    pattern = re.compile(r'^\s*#include\s+"([^"]+)"\s*$', re.MULTILINE)
    return pattern.sub(lambda m: read_shader((path.parent.parent / "include/cloud_prefix.glsl" if m.group(1)=="shared/cloud_prefix.glsl" else path.parent / m.group(1)), (*stack, path)), source)
