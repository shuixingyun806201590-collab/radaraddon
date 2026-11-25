#!/usr/bin/env python3
"""Actual V4f land GLSL with synthetic dependency stubs and pixel checks.
No Minecraft launch; Linux Mesa EGL/GL. Full shader compile is a separate gate.
"""
import ctypes as C
import math
import os
from test_farmesh_atmosphere_v4f_gl import fn, shaders, ROOT, SOURCE, V, I, U, S

F=C.c_float
PREFIX="""#version 150
in vec2 uv; out vec4 o;
uniform sampler2D Scene,Dh,SceneOpaque,DhOpaque,Pic,FogSky,LandField;
uniform vec4 DepthPlanes;
uniform float V6CameraHeight,EdgeFar,RegionalStrength,Dip,EdgeReach,uZ,uElevation;
uniform int HasDh,HasSceneOpaque,HasDhOpaque,V6Land,V4Region,Primed,V6LandReady,uOwner,uWater,uMode;
float lum(vec3 c){return dot(c,vec3(.2126,.7152,.0722));}
float rayLength(vec2 p){return 1.;}
float elevation(vec2 p){return uElevation;}
int owner(vec2 p){return uOwner;}
bool meshWater(vec2 p){return uWater!=0;}
bool inside(vec2 p){return all(greaterThanEqual(p,vec2(0)))&&all(lessThanEqual(p,vec2(1)));}
bool dhAt(vec2 p){return texture(Dh,p).r<.99999;}
float axialDepth(float d,vec2 planes){if(!(planes.x>0.&&planes.y>planes.x&&d>=0.&&d<1.))return 0.;return planes.x*planes.y/max(planes.y*(1.-d)+planes.x*d,.00001);}
float terrainDepth(vec2 p,int k){return uZ;}
float atmosphereT(float d){return .5;}
vec3 regionalAir(vec2 p){return texture(FogSky,vec2(.5)).rgb;}
vec3 oldAir(vec2 p){return texture(FogSky,vec2(.5)).rgb;}
vec3 meshShown(vec2 p,float e){return vec3(.45,.40,.35);}
vec3 meshTone(vec2 p){return vec3(.45,.40,.35);}
vec3 luminanceBudget(vec3 a,vec3 b,float dn,float up){float d=lum(b-a);return mix(a,b,d<0.?min(1.,dn/max(-d,.000001)):min(1.,up/max(d,.000001)));}
"""
MAIN="""
void main(){if(uMode==0)o=buildLand(uv);else if(uMode==2){o=vec4(landDepthPixel(Scene,uv),texture(Scene,uv).r,0.,1.);}else{float c;o=vec4(applyLand(uv,vec3(.45,.40,.35),c),c);}}
"""

def main():
    os.environ.setdefault("EGL_PLATFORM","surfaceless")
    egl,gl=C.CDLL("libEGL.so.1"),C.CDLL("libGL.so.1")
    d=fn(egl,"eglGetDisplay",V,[V])(None); a,b=I(),I()
    assert fn(egl,"eglInitialize",U,[V,C.POINTER(I),C.POINTER(I)])(d,C.byref(a),C.byref(b))
    assert fn(egl,"eglBindAPI",U,[U])(0x30A2)
    cfg,n=V(),I()
    assert fn(egl,"eglChooseConfig",U,[V,C.POINTER(I),C.POINTER(V),I,C.POINTER(I)])(d,(I*5)(0x3040,8,0x3033,1,0x3038),C.byref(cfg),1,C.byref(n)) and n.value
    ctx=fn(egl,"eglCreateContext",V,[V,V,V,C.POINTER(I)])(d,cfg,None,(I*1)(0x3038)); assert ctx
    surf=fn(egl,"eglCreatePbufferSurface",V,[V,V,C.POINTER(I)])(d,cfg,(I*5)(0x3057,8,0x3056,8,0x3038)); assert surf
    assert fn(egl,"eglMakeCurrent",U,[V,V,V,V])(d,surf,surf,ctx)
    vs,fs=shaders((ROOT/SOURCE).read_text(encoding="utf-8"))
    fs=PREFIX+fs[fs.index("float landDepthPixel"):fs.index("// Debug modes may overwrite")]+MAIN
    p=fn(gl,"glCreateProgram",U,[])()
    for kind,src in [(0x8B31,vs),(0x8B30,fs)]:
        s=fn(gl,"glCreateShader",U,[U])(kind); ptr=S(src.encode())
        fn(gl,"glShaderSource",None,[U,I,C.POINTER(S),C.POINTER(I)])(s,1,C.byref(ptr),None)
        fn(gl,"glCompileShader",None,[U])(s); ok=I();log=C.create_string_buffer(65536)
        fn(gl,"glGetShaderiv",None,[U,U,C.POINTER(I)])(s,0x8B81,C.byref(ok))
        fn(gl,"glGetShaderInfoLog",None,[U,I,C.POINTER(I),C.c_char_p])(s,len(log),None,log)
        assert ok.value,log.value.decode()
        fn(gl,"glAttachShader",None,[U,U])(p,s)
    fn(gl,"glLinkProgram",None,[U])(p); ok=I()
    fn(gl,"glGetProgramiv",None,[U,U,C.POINTER(I)])(p,0x8B82,C.byref(ok))
    fn(gl,"glGetProgramInfoLog",None,[U,I,C.POINTER(I),C.c_char_p])(p,len(log),None,log)
    assert ok.value,log.value.decode()
    fn(gl,"glUseProgram",None,[U])(p)
    loc=fn(gl,"glGetUniformLocation",I,[U,S])
    ui=fn(gl,"glUniform1i",None,[I,I]); uf=fn(gl,"glUniform1f",None,[I,F])
    def si(k,v):ui(loc(p,k.encode()),v)
    def sf(k,v):uf(loc(p,k.encode()),v)
    for k,v in dict(V6Land=1,V6LandReady=1,uOwner=1,uWater=0,V4Region=1,Primed=1,HasSceneOpaque=1,HasDhOpaque=0,HasDh=0,uMode=0).items():si(k,v)
    for k,v in dict(V6CameraHeight=100,EdgeFar=.9,RegionalStrength=0,Dip=0,EdgeReach=.1,uZ=1000,uElevation=0).items():sf(k,v)
    fn(gl,"glUniform4f",None,[I,F,F,F,F])(loc(p,b"DepthPlanes"),1,10000,1,10000)
    tex=(U*8)();fn(gl,"glGenTextures",None,[I,C.POINTER(U)])(8,tex)
    active=fn(gl,"glActiveTexture",None,[U]);bind=fn(gl,"glBindTexture",None,[U,U])
    param=fn(gl,"glTexParameteri",None,[U,U,I]);img=fn(gl,"glTexImage2D",None,[U,I,I,I,I,I,U,U,V])
    def upload(i,cols,w,h,linear=False):
        active(0x84C0+i);bind(0x0DE1,tex[i])
        for k in (0x2801,0x2800):param(0x0DE1,k,0x2601 if linear else 0x2600)
        for k in (0x2802,0x2803):param(0x0DE1,k,0x812F)
        data=(F*(w*h*4))(*(v for c in cols for v in c)) if cols is not None else None
        img(0x0DE1,0,0x8814,w,h,0,0x1908,0x1406,C.cast(data,V) if data is not None else None)
    def flat(i,c):upload(i,[c]*4,2,2)
    def depth(z):return (10000-10000/z)/9999
    for i,k in enumerate(["Scene","Dh","SceneOpaque","DhOpaque","Pic","FogSky","LandField"]):si(k,i)
    for i,c in enumerate([(depth(1000),0,0,1),(1,0,0,1),(depth(1000),0,0,1),(1,0,0,1),(.35,.50,.45,1),(.5,.5,.5,1),(0,0,0,0)]):flat(i,c)
    upload(7,None,8,8)
    vao=U();fn(gl,"glGenVertexArrays",None,[I,C.POINTER(U)])(1,C.byref(vao));fn(gl,"glBindVertexArray",None,[U])(vao)
    fb=U();fn(gl,"glGenFramebuffers",None,[I,C.POINTER(U)])(1,C.byref(fb))
    fn(gl,"glBindFramebuffer",None,[U,U])(0x8D40,fb)
    fn(gl,"glFramebufferTexture2D",None,[U,U,U,U,I])(0x8D40,0x8CE0,0x0DE1,tex[7],0)
    assert fn(gl,"glCheckFramebufferStatus",U,[U])(0x8D40)==0x8CD5
    fn(gl,"glViewport",None,[I,I,I,I])(0,0,8,8)
    draw=fn(gl,"glDrawArrays",None,[U,I,I]);read=fn(gl,"glReadPixels",None,[I,I,I,I,U,U,V])
    def pixel():
        draw(4,0,3); out=(F*4)();read(4,4,1,1,0x1908,0x1406,C.cast(out,V));return tuple(out)
    def unchanged(c):return max(abs(c[i]-[.45,.40,.35][i]) for i in range(3))<1e-5 and c[3]==0
    count=0
    def check(name,value):
        nonlocal count
        assert value,name
        count+=1;print("PASS",name)
    base=pixel();check("same ray field",base[0]<-.05 and base[1]>.05 and base[3]>.95)
    flat(6,base);si("uMode",1);a=pixel();check("signed residual applied",a[0]<.40 and a[1]>.45 and a[3]>.95)
    for k,v,reset in [("uWater",1,0),("V6Land",0,1),("V6LandReady",0,1),("uOwner",2,1)]:
        si(k,v);check("receiver veto "+k,unchanged(pixel()));si(k,reset)
    si("uMode",0);flat(2,(depth(1100),0,0,1));check("translucent",pixel()[3]==0)
    flat(2,(depth(1000),0,0,1));sf("uZ",1300);check("mismatched depth",pixel()[3]==0)
    sf("uZ",1000);si("HasSceneOpaque",0);check("unpaired reduced confidence",0<pixel()[3]<base[3])
    sf("V6CameraHeight",0);check("low camera",pixel()[3]==0)
    sf("V6CameraHeight",100);sf("uElevation",math.asin(-97.5/1000));si("HasSceneOpaque",1)
    check("low paired island",pixel()[3]>.9)
    si("HasSceneOpaque",0);check("low island requires pair",pixel()[3]==0)
    si("HasSceneOpaque",1);sf("uElevation",math.asin(-100/1000));check("sea level",pixel()[3]==0)
    sf("uElevation",0);si("uMode",1);flat(0,(1,0,0,1));flat(4,(.95,.95,.95,1));sf("RegionalStrength",1)
    check("cloud veto",unchanged(pixel()))
    flat(0,(depth(1000),0,0,1));a=pixel();check("terrain opens cloud gate",a[3]>.95 and a[1]>.45)
    si("uMode",2);upload(0,[(.2,0,0,1),(.9,0,0,1)]*2,2,2,True)
    a=pixel();check("exact depth despite GL_LINEAR",abs(a[0]-.9)<1e-5 and abs(a[1]-a[0])>.1)
    si("uMode",0);si("HasSceneOpaque",0);sf("RegionalStrength",0)
    upload(0,[(depth(1000),0,0,1)]*4096,64,64);upload(4,[(.65,.40,.35,1)]*4096,64,64);coherent=pixel()
    upload(4,[(.25,.40,.35,1) if x<32 else (.65,.40,.35,1) for y in range(64) for x in range(64)],64,64);mixed=pixel()
    check("conflicting stencil reduces support",coherent[3]>.4 and mixed[3]<coherent[3]*.85)
    assert fn(gl,"glGetError",U,[])()==0
    print("PASS",count,"isolated land pixel checks; not full game rendering")

if __name__=="__main__":
    main()
