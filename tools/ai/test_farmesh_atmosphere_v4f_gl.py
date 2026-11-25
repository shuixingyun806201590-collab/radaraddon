#!/usr/bin/env python3
"""Compile/link the actual Java-embedded FAR-MESH V4f compositor and its V4e.1 baseline.
Linux: libEGL.so.1 and libGL.so.1. No Python dependencies; no Minecraft launch.
This is a shader compiler and resource-interface gate, not a real scene or performance test.
"""
import argparse
import ctypes as C
import json
import os
from pathlib import Path
import re
import subprocess

ROOT = Path(__file__).resolve().parents[2]
SOURCE = "src/main/java/com/yourname/radaraddon/dhground/client/DhGroundMeshAfterPack.java"
BASE = "bb3deb0667755056ee7c9bc172d40f68c6d8d2a3"
V,I,U,S=C.c_void_p,C.c_int,C.c_uint,C.c_char_p

def fn(lib,name,ret,args):
    f=getattr(lib,name)
    f.restype,f.argtypes=ret,args
    return f

def shaders(src):
    v=re.search(r'private static final String VSH\s*=\s*("(?:[^"\\]|\\.)*")\s*;',src)
    f=re.search(r'private static final String FSH\s*=\s*"""(.*?)"""',src,re.S)
    assert v and f, "Embedded shader extraction failed"
    return json.loads(v.group(1)),f.group(1).strip()

def norm(src):
    return re.sub(r"\s+","",re.sub(r"//[^\n]*","",src))

def main():
    a=argparse.ArgumentParser(description=__doc__)
    a.add_argument("--skip-baseline",action="store_true")
    args=a.parse_args()
    current=(ROOT/SOURCE).read_text(encoding="utf-8")
    v,f=shaders(current)
    assert "out vec4 oLand" in f and "uniform sampler2D LandField" in f
    programs=[("V4f",v,f,3)]
    if not args.skip_baseline:
        old=subprocess.check_output(["git","show",BASE+":"+SOURCE],cwd=ROOT,text=True)
        ov,of=shaders(old)
        # All pre-existing water helpers must be identical, not just similar.
        assert norm(f[f.index("float lum(vec3"):f.index("float landDepthPixel")])==norm(of[of.index("float lum(vec3"):of.index("// Debug modes may overwrite")])
        assert current.count("GL11.glDrawArrays(")==old.count("GL11.glDrawArrays(")
        assert current.count("glGetTexImage(")==old.count("glGetTexImage(")
        print("PASS original water helpers and draw/readback call counts")
        programs.insert(0,("V4e.1",ov,of,2))
    os.environ.setdefault("EGL_PLATFORM","surfaceless")
    egl,gl=C.CDLL("libEGL.so.1"),C.CDLL("libGL.so.1")
    d=fn(egl,"eglGetDisplay",V,[V])(None)
    a,b=I(),I()
    assert fn(egl,"eglInitialize",U,[V,C.POINTER(I),C.POINTER(I)])(d,C.byref(a),C.byref(b))
    assert fn(egl,"eglBindAPI",U,[U])(0x30A2)
    cfg,n=V(),I()
    assert fn(egl,"eglChooseConfig",U,[V,C.POINTER(I),C.POINTER(V),I,C.POINTER(I)])(d,(I*5)(0x3040,8,0x3033,1,0x3038),C.byref(cfg),1,C.byref(n)) and n.value
    ctx=fn(egl,"eglCreateContext",V,[V,V,V,C.POINTER(I)])(d,cfg,None,(I*1)(0x3038)); assert ctx
    surf=fn(egl,"eglCreatePbufferSurface",V,[V,V,C.POINTER(I)])(d,cfg,(I*5)(0x3057,8,0x3056,8,0x3038)); assert surf
    assert fn(egl,"eglMakeCurrent",U,[V,V,V,V])(d,surf,surf,ctx)
    print("GL",fn(gl,"glGetString",S,[U])(0x1F02).decode(),fn(gl,"glGetString",S,[U])(0x1F01).decode())
    cs=fn(gl,"glCreateShader",U,[U]); ss=fn(gl,"glShaderSource",None,[U,I,C.POINTER(S),C.POINTER(I)])
    co=fn(gl,"glCompileShader",None,[U]); iv=fn(gl,"glGetShaderiv",None,[U,U,C.POINTER(I)])
    sl=fn(gl,"glGetShaderInfoLog",None,[U,I,C.POINTER(I),C.c_char_p])
    for name,vs,fs,count in programs:
        p=fn(gl,"glCreateProgram",U,[])()
        for kind,src in [(0x8B31,vs),(0x8B30,fs)]:
            s=cs(kind); data=S(src.encode()); ss(s,1,C.byref(data),None); co(s)
            ok=I(); iv(s,0x8B81,C.byref(ok)); log=C.create_string_buffer(65536); sl(s,len(log),None,log)
            assert ok.value,(name,kind,log.value.decode())
            fn(gl,"glAttachShader",None,[U,U])(p,s)
            fn(gl,"glDeleteShader",None,[U])(s)
        for j,out in enumerate([b"o",b"oPack",b"oLand"][:count]):
            fn(gl,"glBindFragDataLocation",None,[U,U,S])(p,j,out)
        fn(gl,"glLinkProgram",None,[U])(p)
        ok=I(); fn(gl,"glGetProgramiv",None,[U,U,C.POINTER(I)])(p,0x8B82,C.byref(ok))
        log=C.create_string_buffer(65536)
        fn(gl,"glGetProgramInfoLog",None,[U,I,C.POINTER(I),C.c_char_p])(p,len(log),None,log)
        assert ok.value,(name,log.value.decode())
        if count==3:
            for u in [b"LandField",b"V6Land",b"V6LandReady",b"V6CameraHeight"]:
                assert fn(gl,"glGetUniformLocation",I,[U,S])(p,u)>=0,(name,u)
            assert fn(gl,"glGetFragDataLocation",I,[U,S])(p,b"oLand")==2
        print("PASS",name,"complete shader compile/link")
        fn(gl,"glDeleteProgram",None,[U])(p)
    # Real framebuffer completeness check for the new 3x RGBA16F MRT.
    t=(U*3)(); fn(gl,"glGenTextures",None,[I,C.POINTER(U)])(3,t)
    fb=U(); fn(gl,"glGenFramebuffers",None,[I,C.POINTER(U)])(1,C.byref(fb))
    fn(gl,"glBindFramebuffer",None,[U,U])(0x8D40,fb)
    for j in range(3):
        fn(gl,"glBindTexture",None,[U,U])(0x0DE1,t[j])
        fn(gl,"glTexImage2D",None,[U,I,I,I,I,I,U,U,V])(0x0DE1,0,0x881A,8,8,0,0x1908,0x1406,None)
        fn(gl,"glFramebufferTexture2D",None,[U,U,U,U,I])(0x8D40,0x8CE0+j,0x0DE1,t[j],0)
    fn(gl,"glDrawBuffers",None,[I,C.POINTER(U)])(3,(U*3)(0x8CE0,0x8CE1,0x8CE2))
    assert fn(gl,"glCheckFramebufferStatus",U,[U])(0x8D40)==0x8CD5
    print("PASS 3-attachment RGBA16F framebuffer")

if __name__=="__main__":
    main()
