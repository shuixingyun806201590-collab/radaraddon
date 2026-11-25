#!/usr/bin/env python3
"""FAR-MESH canopy: actual GLSL compile/link, synthetic pixels, legacy A/B.
Linux with libEGL.so.1 + libGL.so.1 (Mesa surfaceless works); no Python packages.
Not a Minecraft, terrain accuracy, or GPU performance benchmark.
"""
import argparse
import ctypes as C
import hashlib
import os
from pathlib import Path
import struct
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[2]
SHADERS = "src/main/resources/assets/radaraddon/shaders/core"
BASE = "290397aeebf74effabb3d32dbba66251588dd1d0"
V, I, U, S, F = C.c_void_p, C.c_int, C.c_uint, C.c_char_p, C.c_float

def fn(lib, name, ret, args):
    f = getattr(lib, name)
    f.restype, f.argtypes = ret, args
    return f

def source(name, baseline):
    path = SHADERS + "/" + name
    if baseline:
        return subprocess.check_output(["git", "show", BASE + ":" + path], cwd=ROOT)
    return (ROOT / path).read_bytes()

def worker(mode):
    os.environ.setdefault("EGL_PLATFORM", "surfaceless")
    egl, gl = C.CDLL("libEGL.so.1"), C.CDLL("libGL.so.1")
    d = fn(egl, "eglGetDisplay", V, [V])(None)
    a, b = I(), I()
    assert fn(egl, "eglInitialize", U, [V,C.POINTER(I),C.POINTER(I)])(d,C.byref(a),C.byref(b)), "EGL initialization failed"
    assert fn(egl, "eglBindAPI", U, [U])(0x30A2)
    config, n = V(), I()
    assert fn(egl,"eglChooseConfig",U,[V,C.POINTER(I),C.POINTER(V),I,C.POINTER(I)])(d,(I*5)(0x3040,8,0x3033,1,0x3038),C.byref(config),1,C.byref(n)) and n.value
    ctx=fn(egl,"eglCreateContext",V,[V,V,V,C.POINTER(I)])(d,config,None,(I*1)(0x3038)); assert ctx
    surface=fn(egl,"eglCreatePbufferSurface",V,[V,V,C.POINTER(I)])(d,config,(I*5)(0x3057,64,0x3056,64,0x3038)); assert surface
    assert fn(egl,"eglMakeCurrent",U,[V,V,V,V])(d,surface,surface,ctx)
    if mode == "smoke":
        print("GL:",fn(gl,"glGetString",S,[U])(0x1F02).decode(),fn(gl,"glGetString",S,[U])(0x1F01).decode())
    cs=fn(gl,"glCreateShader",U,[U]); ss=fn(gl,"glShaderSource",None,[U,I,C.POINTER(S),C.POINTER(I)])
    co=fn(gl,"glCompileShader",None,[U]); iv=fn(gl,"glGetShaderiv",None,[U,U,C.POINTER(I)])
    sl=fn(gl,"glGetShaderInfoLog",None,[U,I,C.POINTER(I),C.c_char_p])
    shaders=[]
    for name, kind in [("far_mesh.vsh",0x8B31),("far_mesh.fsh",0x8B30)]:
        src=source(name,mode=="compare-base"); s=cs(kind); psrc=S(src)
        ss(s,1,C.byref(psrc),None); co(s); ok=I(); iv(s,0x8B81,C.byref(ok))
        log=C.create_string_buffer(8192); sl(s,8192,None,log)
        assert ok.value, log.value.decode()
        if mode=="smoke": print("PASS compile",name)
        shaders.append(s)
    p=fn(gl,"glCreateProgram",U,[])(); attach=fn(gl,"glAttachShader",None,[U,U])
    for s in shaders: attach(p,s)
    fn(gl,"glLinkProgram",None,[U])(p); ok=I()
    fn(gl,"glGetProgramiv",None,[U,U,C.POINTER(I)])(p,0x8B82,C.byref(ok))
    log=C.create_string_buffer(8192); fn(gl,"glGetProgramInfoLog",None,[U,I,C.POINTER(I),C.c_char_p])(p,8192,None,log)
    assert ok.value,log.value.decode()
    if mode=="smoke": print("PASS link")
    fn(gl,"glUseProgram",None,[U])(p)
    loc=fn(gl,"glGetUniformLocation",I,[U,S]); attr=fn(gl,"glGetAttribLocation",I,[U,S])
    uf1=fn(gl,"glUniform1f",None,[I,F]); ui1=fn(gl,"glUniform1i",None,[I,I])
    uf2=fn(gl,"glUniform2f",None,[I,F,F]); uf3=fn(gl,"glUniform3f",None,[I,F,F,F])
    uf4=fn(gl,"glUniform4f",None,[I,F,F,F,F]); umat=fn(gl,"glUniformMatrix4fv",None,[I,I,C.c_ubyte,C.POINTER(F)])
    for name,value in [("ModelViewMat",[1,0,0,0,0,1,0,0,0,0,1,0,0,0,0,1]),("ProjMat",[2/512,0,0,0,0,2/128,0,0,0,0,1/1024,0,-1,-.5,0,1])]:
        umat(loc(p,name.encode()),1,0,(F*16)(*value))
    for name,val in [("FarFog",(100000.,200000.)),("FarHaze",(6500.,1.)),("FarHazeH",(63.,1350.))]: uf2(loc(p,name.encode()),*val)
    for name,val in [("FarOrigin",(0.,0.,0.)),("FarFade",(0.,0.,0.)),("FarWaterLight",(.99,.99,.99)),("SunDir",(0.,1.,0.)),("SunColour",(1.,1.,1.)),("Ambient",(.5,.5,.5)),("FarHazeColor",(.7,.8,.9))]: uf3(loc(p,name.encode()),*val)
    uf4(loc(p,b"FarFogColor"),.7,.8,.9,1.); uf4(loc(p,b"FarVanillaSquare"),128.,0.,0.,0.)
    tex=(U*5)(); fn(gl,"glGenTextures",None,[I,C.POINTER(U)])(5,tex)
    active=fn(gl,"glActiveTexture",None,[U]); bind=fn(gl,"glBindTexture",None,[U,U]); param=fn(gl,"glTexParameteri",None,[U,U,I])
    img=fn(gl,"glTexImage2D",None,[U,I,I,I,I,I,U,U,V])
    for i,colour in enumerate([(100,160,70,255),(35,85,130,255),(155,190,235,255),(255,255,255,255),(255,255,255,255)]):
        active(0x84C0+i); bind(0x0DE1,tex[i]); param(0x0DE1,0x2801,0x2600); param(0x0DE1,0x2800,0x2600)
        data=C.create_string_buffer(bytes(colour)*4)
        img(0x0DE1,0,0x8058,2,2,0,0x1908,0x1401,C.cast(data,V))
        ui1(loc(p,[b"Sampler0",b"Sampler1",b"Sampler2",b"DhDepth",b"McDepth"][i]),i)
    vao=U(); fn(gl,"glGenVertexArrays",None,[I,C.POINTER(U)])(1,C.byref(vao)); fn(gl,"glBindVertexArray",None,[U])(vao)
    vbo=U(); fn(gl,"glGenBuffers",None,[I,C.POINTER(U)])(1,C.byref(vbo)); fn(gl,"glBindBuffer",None,[U,U])(0x8892,vbo)
    upload=fn(gl,"glBufferData",None,[U,C.c_ssize_t,V,U]); ptr=fn(gl,"glVertexAttribPointer",None,[U,I,U,C.c_ubyte,I,V])
    iptr=fn(gl,"glVertexAttribIPointer",None,[U,I,U,I,V]); en=fn(gl,"glEnableVertexAttribArray",None,[U])
    for name,count,typ,norm,off in [(b"Position",3,0x1406,0,0),(b"Color",4,0x1401,1,12),(b"UV0",2,0x1406,0,16),(b"Normal",3,0x1406,0,24),(b"UV2",2,0x1402,0,36)]:
        a=attr(p,name); assert a>=0,(name,a)
        en(a)
        if name==b"UV2": iptr(a,count,typ,40,V(off))
        else: ptr(a,count,typ,norm,40,V(off))
    fn(gl,"glViewport",None,[I,I,I,I])(0,0,64,64)
    clear=fn(gl,"glClear",None,[U]); fn(gl,"glClearColor",None,[F]*4)(0,0,0,0)
    draw=fn(gl,"glDrawArrays",None,[U,I,I]); read=fn(gl,"glReadPixels",None,[I,I,I,I,U,U,V])
    def render(x=256,y=5,mark=20000,lift=80,old=0,fade=(0,0,0),pas=0,water=False):
        uf3(loc(p,b"FarFade"),*fade); uf1(loc(p,b"FarPass"),pas)
        raw=b"".join(struct.pack("<fffBBBBfffffhh",xx,yy,0.,235,lift,old,60 if water else 128,.25,.25,0.,1.,0.,mark,0) for xx,yy in [(x,y),(x+64,y),(x+32,y+16)])
        data=C.create_string_buffer(raw); upload(0x8892,len(raw),C.cast(data,V),0x88E0); clear(0x4000); draw(0x0004,0,3)
        out=(C.c_ubyte*(64*64*4))(); read(0,0,64,64,0x1908,0x1401,C.cast(out,V))
        pixels=[i//64 for i in range(64*64) if any(out[i*4+j] for j in range(3))]
        return len(pixels),sum(pixels)/len(pixels) if pixels else 0,hashlib.sha256(bytes(out)).hexdigest()
    if mode != "smoke":
        for art in (0,1):
            for shader_mode in (0,1):
                for water in (False,True):
                    for glow in (0.,.9):
                        uf1(loc(p,b"FarArt"),art); uf1(loc(p,b"FarMode"),shader_mode); uf1(loc(p,b"FarGlow"),glow)
                        for fade in [(0,0,0),(20,0,4),(40,0,4)]:
                            print("PIX",art,shader_mode,water,glow,fade,render(mark=0,lift=32,old=255,water=water,fade=fade)[2])
        return
    base=render(mark=0,lift=0); crown=render()
    # The crown texture must not follow cloud drift. Exercise the near
    # texture path and a whole noise period at a stationary synthetic camera.
    uf4(loc(p,b"FarCloud"),123.,456.,0.,0.)
    drifted=render()
    uf4(loc(p,b"FarCloud"),0.,0.,0.,0.)
    uf2(loc(p,b"FarCanopyOffset"),1536.,-1536.)
    periodic=render()
    uf2(loc(p,b"FarCanopyOffset"),0.,0.)
    checks=[
        ("crown raises synthetic silhouette",base[0]>0 and crown[0]>0 and crown[1]-base[1]>8),
        ("crown color independent of cloud drift",drifted[2]==crown[2]),
        ("crown noise periodic under camera offset wrapping",periodic[2]==crown[2]),
        ("zero lift culled",render(lift=0)[0]==0),
        ("loaded square culled",render(x=0)[0]==0),
        ("subsea base culled",render(y=-25)[0]==0),
        ("crown rejected by water pass",render(pas=2)[0]==0),
        ("crown accepted in ground pass",render(pas=1)[0]>0),
        ("water accepted in water pass",render(mark=0,lift=0,pas=2,water=True)[0]>0),
        ("water rejected in ground pass",render(mark=0,lift=0,pas=1,water=True)[0]==0),
        ("morph old zero at start",render(fade=(0,0,4))[0]==0),
        ("morph reaches new lift",render(fade=(40,0,4))[1]==crown[1]),
        ("bare marker threshold not misclassified",render(mark=8000,lift=0)[0]==base[0])]
    for name,value in checks: print("PASS" if value else "FAIL",name)
    print("base/crown silhouette pixels and mean y",base[:2],crown[:2])
    assert all(v for _,v in checks)

def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--mode",choices=["smoke","compare-current","compare-base"])
    parser.add_argument("--skip-baseline",action="store_true",help="shallow checkout without baseline commit")
    args=parser.parse_args()
    if args.mode:
        worker(args.mode)
        return
    cmd=[sys.executable,str(Path(__file__).resolve()),"--mode"]
    subprocess.run(cmd+["smoke"],check=True)
    if not args.skip_baseline:
        new=subprocess.check_output(cmd+["compare-current"])
        old=subprocess.check_output(cmd+["compare-base"])
        assert len(new.splitlines())==48 and new==old, "legacy pixel regression"
        print("PASS legacy 48/48 byte-identical synthetic pixel buffers")

if __name__=="__main__":
    main()
