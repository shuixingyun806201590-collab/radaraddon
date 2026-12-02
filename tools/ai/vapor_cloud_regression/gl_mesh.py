"""Thin mesh/depth extension of the repository's real EGL/Mesa GL harness.

No cloud formula lives here. Shader programs and geometry are caller supplied.
RGB uses ordinary source-alpha compositing; diagnostic alpha accumulates coverage.
"""
from pathlib import Path
import ctypes as C
import importlib.util
import sys
import numpy as np

_path = Path(__file__).resolve().parents[1] / "farmesh_cloud_regression" / "gl_harness.py"
_spec = importlib.util.spec_from_file_location("vapor_base_gl", _path)
_base = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(_base)
perspective = _base.perspective
depth_for = _base.depth_for


class MeshGL(_base.GL):
    def __init__(self):
        super().__init__()
        U, I, F, V, P = C.c_uint, C.c_int, C.c_float, C.c_void_p, C.POINTER
        signatures = {
            "glEnable": (None, [U]), "glDepthMask": (None, [C.c_ubyte]),
            "glDepthFunc": (None, [U]), "glCullFace": (None, [U]),
            "glBlendFuncSeparate": (None, [U, U, U, U]),
            "glBlendEquationSeparate": (None, [U, U]),
            "glGenBuffers": (None, [I, P(U)]), "glBindBuffer": (None, [U, U]),
            "glBufferData": (None, [U, C.c_ssize_t, V, U]),
            "glGetAttribLocation": (I, [U, C.c_char_p]),
            "glEnableVertexAttribArray": (None, [U]),
            "glDisableVertexAttribArray": (None, [U]),
            "glVertexAttribPointer": (None, [U, I, U, C.c_ubyte, I, V]),
            "glUniformMatrix3fv": (None, [I, I, C.c_ubyte, P(F)]),
            "glDeleteBuffers": (None, [I, P(U)]),
            "glDeleteFramebuffers": (None, [I, P(U)]),
            "glDeleteProgram": (None, [U]),
        }
        for name, (result, arguments) in signatures.items():
            setattr(self, name, C.CFUNCTYPE(result, *arguments)(self.egl.eglGetProcAddress(name.encode())))

    def uniform(self, program, name, value):
        if np.asarray(value).shape == (3, 3):
            location = self.glGetUniformLocation(program, name.encode())
            if location >= 0:
                matrix = np.ascontiguousarray(value, dtype=np.float32)
                self.glUniformMatrix3fv(location, 1, 1, matrix.ctypes.data_as(C.POINTER(C.c_float)))
        else:
            super().uniform(program, name, value)

    def mesh(self, program, vertices, layout, width, height, *, textures=None,
             uniforms=None, blend=False, depth=None, cull_front=False):
        vertices = np.ascontiguousarray(vertices, dtype=np.float32)
        framebuffer, vbo, depth_texture = C.c_uint(), C.c_uint(), C.c_uint()
        target = self.texture(np.zeros((height, width, 4), np.float32))
        self.glGenFramebuffers(1, C.byref(framebuffer))
        self.glBindFramebuffer(0x8D40, framebuffer.value)
        self.glFramebufferTexture2D(0x8D40, 0x8CE0, 0x0DE1, target, 0)
        attachments = (C.c_uint * 1)(0x8CE0)
        self.glDrawBuffers(1, attachments)
        if depth is not None:
            depth = np.ascontiguousarray(depth, dtype=np.float32)
            if depth.shape != (height, width):
                raise ValueError("Depth fixture size differs from framebuffer")
            self.glGenTextures(1, C.byref(depth_texture))
            self.glBindTexture(0x0DE1, depth_texture.value)
            self.glTexImage2D(0x0DE1, 0, 0x8CAC, width, height, 0, 0x1902, 0x1406, depth.ctypes.data)
            self.glFramebufferTexture2D(0x8D40, 0x8D00, 0x0DE1, depth_texture.value, 0)
            self.glEnable(0x0B71)
            self.glDepthFunc(0x0203)
        else:
            self.glDisable(0x0B71)
        if self.glCheckFramebufferStatus(0x8D40) != 0x8CD5:
            raise AssertionError("Incomplete mesh framebuffer")
        if blend:
            self.glEnable(0x0BE2)
            self.glBlendEquationSeparate(0x8006, 0x8006)
            self.glBlendFuncSeparate(0x0302, 0x0303, 1, 0x0303)
        else:
            self.glDisable(0x0BE2)
        if cull_front:
            self.glEnable(0x0B44)
            self.glCullFace(0x0404)
        else:
            self.glDisable(0x0B44)
        self.glDepthMask(False)
        self.glViewport(0, 0, width, height)
        self.glUseProgram(program)
        active_attributes = []
        self.glGenBuffers(1, C.byref(vbo))
        self.glBindBuffer(0x8892, vbo.value)
        self.glBufferData(0x8892, vertices.nbytes, vertices.ctypes.data, 0x88E4)
        for name, components, offset in layout:
            location = self.glGetAttribLocation(program, name.encode())
            if location < 0:
                continue
            active_attributes.append(location)
            self.glEnableVertexAttribArray(location)
            self.glVertexAttribPointer(location, components, 0x1406, False, vertices.shape[1] * 4, C.c_void_p(offset * 4))
        for unit, (name, data) in enumerate((textures or {}).items()):
            self.glActiveTexture(0x84C0 + unit)
            target_type, texture = data if isinstance(data, tuple) else (0x0DE1, data)
            self.glBindTexture(target_type, texture)
            self.uniform(program, name, unit)
        for name, value in (uniforms or {}).items():
            self.uniform(program, name, value)
        self.glClearColor(0, 0, 0, 0)
        self.glClear(0x4000)
        self.glDrawArrays(0x0004, 0, len(vertices))
        self.glFinish()
        result = np.empty((height, width, 4), np.float32)
        self.glReadBuffer(0x8CE0)
        self.glReadPixels(0, 0, width, height, 0x1908, 0x1406, result.ctypes.data)
        error = self.glGetError()
        for location in active_attributes:
            self.glDisableVertexAttribArray(location)
        self.glDeleteBuffers(1, C.byref(vbo))
        self.glDeleteFramebuffers(1, C.byref(framebuffer))
        for handle in (target, depth_texture.value):
            if handle:
                self.glDeleteTextures(1, C.byref(C.c_uint(handle)))
        self.glDepthMask(True)
        self.glCullFace(0x0405)
        if error:
            raise AssertionError(f"Mesh GL error 0x{error:04x}")
        return result
