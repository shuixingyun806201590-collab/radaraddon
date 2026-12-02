#!/usr/bin/env python3
"""Execute the production GL transaction against indexed GL/cache recorders.

All state operations come from the unmodified VaporCloudGlState class. The
recorder models Minecraft's cached setters and OpenGL's indexed/broadcast state.
The emitted operation traces are also replayed on a real Mesa GL context.
"""
from pathlib import Path
import argparse
import ctypes as C
import hashlib
import json
import subprocess
import tempfile

from gl_mesh import MeshGL

ROOT = Path(__file__).resolve().parents[3]
PACKAGE = "com/yourname/radaraddon/client/vapor"
SOURCE = "src/main/java/" + PACKAGE + "/VaporCloudGlState.java"

FAKE_GL = r'''package org.lwjgl.opengl;
import java.util.*;
public final class FakeGL {
    public static int buffers=8,program,queries,coreCalls,arbCalls,indexQueries;
    public static boolean depth,write,cull;
    public static boolean[] enabled;
    public static int[][] blend;
    public static final List<Map<String,Object>> calls=new ArrayList<>();
    public static Map<String,Object> map(Object... a){Map<String,Object> m=new LinkedHashMap<>();for(int i=0;i<a.length;i+=2)m.put((String)a[i],a[i+1]);return m;}
    public static void event(String op,int... args){List<Integer> a=new ArrayList<>();for(int v:args)a.add(v);calls.add(map("op",op,"args",a));}
    public static int parameter(int name){return switch(name){case 32969->0;case 32968->1;case 32971->2;case 32970->3;case 32777->4;case 34877->5;default->throw new AssertionError("Unexpected parameter "+name);};}
    public static void set(int cap,boolean v){switch(cap){case 2929->depth=v;case 2884->cull=v;case 3042->{Arrays.fill(enabled,v);}default->throw new AssertionError("Unexpected cap "+cap);}}
    public static void factors(int i,int a,int b,int c,int d){blend[i][0]=a;blend[i][1]=b;blend[i][2]=c;blend[i][3]=d;}
    public static Map<String,Object> snapshot(){
        List<Boolean> e=new ArrayList<>();List<List<Integer>> f=new ArrayList<>();
        for(int i=0;i<buffers;i++){e.add(enabled[i]);List<Integer> row=new ArrayList<>();for(int value:blend[i])row.add(value);f.add(row);}
        return map("depth",depth,"write",write,"cull",cull,"enabled",e,"blend",f,"program",program);
    }
    public static void setup(String mode,int size,int scenario){
        buffers=size;GL.capabilities.OpenGL40=mode.equals("core");GL.capabilities.GL_ARB_draw_buffers_blend=mode.equals("arb");
        enabled=new boolean[size];blend=new int[size][6];depth=scenario==2;write=scenario!=2;cull=scenario!=2;program=17;
        int[][] pattern={{770,771,1,771,32774,32774},{1,0,1,0,32779,32778},{774,775,772,773,32778,32774},{0,1,770,771,32776,32775}};
        for(int i=0;i<size;i++){enabled[i]=scenario==2?i%2==0:i%2!=0;blend[i]=pattern[mode.equals("plain")?0:i%4].clone();}
        calls.clear();queries=coreCalls=arbCalls=indexQueries=0;
    }
}'''

STUBS = {
    "org/lwjgl/opengl/FakeGL.java": FAKE_GL,
    "org/lwjgl/opengl/GLCapabilities.java": "package org.lwjgl.opengl; public final class GLCapabilities {public boolean OpenGL40,GL_ARB_draw_buffers_blend;}",
    "org/lwjgl/opengl/GL.java": "package org.lwjgl.opengl; public final class GL {public static final GLCapabilities capabilities=new GLCapabilities();public static GLCapabilities getCapabilities(){return capabilities;}}",
    "org/lwjgl/opengl/GL11.java": r'''package org.lwjgl.opengl;
public final class GL11 {
    public static final int GL_DEPTH_TEST=2929,GL_DEPTH_WRITEMASK=2930,GL_BLEND=3042,GL_CULL_FACE=2884,GL_SRC_ALPHA=770,GL_ONE_MINUS_SRC_ALPHA=771,GL_ONE=1;
    public static boolean glIsEnabled(int cap){FakeGL.queries++;return switch(cap){case GL_DEPTH_TEST->FakeGL.depth;case GL_CULL_FACE->FakeGL.cull;case GL_BLEND->FakeGL.enabled[0];default->throw new AssertionError("cap");};}
    public static boolean glGetBoolean(int name){FakeGL.queries++;if(name!=GL_DEPTH_WRITEMASK)throw new AssertionError("boolean");return FakeGL.write;}
    public static int glGetInteger(int name){FakeGL.queries++;if(name==34852)return FakeGL.buffers;if(name==35725)return FakeGL.program;return FakeGL.blend[0][FakeGL.parameter(name)];}
    public static void glEnable(int cap){FakeGL.set(cap,true);FakeGL.event("glEnable",cap);}
    public static void glDisable(int cap){FakeGL.set(cap,false);FakeGL.event("glDisable",cap);}
    public static void glDepthMask(boolean value){FakeGL.write=value;FakeGL.event("glDepthMask",value?1:0);}
}''',
    "org/lwjgl/opengl/GL14.java": r'''package org.lwjgl.opengl;
public final class GL14 {
    public static final int GL_BLEND_SRC_RGB=32969,GL_BLEND_DST_RGB=32968,GL_BLEND_SRC_ALPHA=32971,GL_BLEND_DST_ALPHA=32970,GL_FUNC_ADD=32774;
    public static void glBlendFuncSeparate(int a,int b,int c,int d){for(int i=0;i<FakeGL.buffers;i++)FakeGL.factors(i,a,b,c,d);FakeGL.event("glBlendFuncSeparate",a,b,c,d);}
}''',
    "org/lwjgl/opengl/GL20.java": r'''package org.lwjgl.opengl;
public final class GL20 {
    public static final int GL_BLEND_EQUATION_RGB=32777,GL_BLEND_EQUATION_ALPHA=34877,GL_CURRENT_PROGRAM=35725,GL_MAX_DRAW_BUFFERS=34852;
    public static void glBlendEquationSeparate(int a,int b){for(int i=0;i<FakeGL.buffers;i++){FakeGL.blend[i][4]=a;FakeGL.blend[i][5]=b;}FakeGL.event("glBlendEquationSeparate",a,b);}
    public static void glUseProgram(int p){FakeGL.program=p;FakeGL.event("glUseProgram",p);}
}''',
    "org/lwjgl/opengl/GL30.java": r'''package org.lwjgl.opengl;
public final class GL30 {
    public static boolean glIsEnabledi(int cap,int index){FakeGL.queries++;if(cap!=3042)throw new AssertionError("indexed cap");return FakeGL.enabled[index];}
    public static int glGetIntegeri(int name,int index){if(!GL.capabilities.OpenGL40&&!GL.capabilities.GL_ARB_draw_buffers_blend)throw new AssertionError("GL33 has no indexed blend factors");FakeGL.queries++;FakeGL.indexQueries++;return FakeGL.blend[index][FakeGL.parameter(name)];}
    public static void glEnablei(int cap,int index){if(cap!=3042)throw new AssertionError("indexed cap");FakeGL.enabled[index]=true;FakeGL.event("glEnablei",cap,index);}
    public static void glDisablei(int cap,int index){if(cap!=3042)throw new AssertionError("indexed cap");FakeGL.enabled[index]=false;FakeGL.event("glDisablei",cap,index);}
}''',
    "org/lwjgl/opengl/GL40.java": r'''package org.lwjgl.opengl;
public final class GL40 {
    public static void glBlendFuncSeparatei(int i,int a,int b,int c,int d){if(!GL.capabilities.OpenGL40)throw new AssertionError("GL40 not available");FakeGL.coreCalls++;FakeGL.factors(i,a,b,c,d);FakeGL.event("glBlendFuncSeparatei",i,a,b,c,d);}
    public static void glBlendEquationSeparatei(int i,int a,int b){if(!GL.capabilities.OpenGL40)throw new AssertionError("GL40 not available");FakeGL.coreCalls++;FakeGL.blend[i][4]=a;FakeGL.blend[i][5]=b;FakeGL.event("glBlendEquationSeparatei",i,a,b);}
}''',
    "org/lwjgl/opengl/ARBDrawBuffersBlend.java": r'''package org.lwjgl.opengl;
public final class ARBDrawBuffersBlend {
    public static void glBlendFuncSeparateiARB(int i,int a,int b,int c,int d){if(!GL.capabilities.GL_ARB_draw_buffers_blend)throw new AssertionError("ARB not available");FakeGL.arbCalls++;FakeGL.factors(i,a,b,c,d);FakeGL.event("glBlendFuncSeparateiARB",i,a,b,c,d);}
    public static void glBlendEquationSeparateiARB(int i,int a,int b){if(!GL.capabilities.GL_ARB_draw_buffers_blend)throw new AssertionError("ARB not available");FakeGL.arbCalls++;FakeGL.blend[i][4]=a;FakeGL.blend[i][5]=b;FakeGL.event("glBlendEquationSeparateiARB",i,a,b);}
}''',
    "net/minecraft/client/renderer/ShaderInstance.java": "package net.minecraft.client.renderer;public final class ShaderInstance {public final int id;public ShaderInstance(int id){this.id=id;}}",
    "com/mojang/blaze3d/platform/GlStateManager.java": "package com.mojang.blaze3d.platform;public final class GlStateManager {public static void _glUseProgram(int p){org.lwjgl.opengl.GL20.glUseProgram(p);}}",
    "com/mojang/blaze3d/systems/RenderSystem.java": r'''package com.mojang.blaze3d.systems;
import java.util.*;import java.util.function.Supplier;import org.lwjgl.opengl.*;import net.minecraft.client.renderer.ShaderInstance;
public final class RenderSystem {
    public static boolean depth,write,cull,blend;public static int[] factors;public static ShaderInstance shader;public static float[] color;
    public static void setup(int scenario){depth=FakeGL.depth;write=FakeGL.write;cull=FakeGL.cull;blend=FakeGL.enabled[0];factors=Arrays.copyOf(FakeGL.blend[0],4);
        if(scenario==1){depth=true;write=false;cull=false;blend=true;factors=new int[]{770,771,1,771};}
        shader=new ShaderInstance(17);color=new float[]{.2f,.4f,.6f,.8f};}
    public static ShaderInstance getShader(){return shader;}public static float[] getShaderColor(){return color;}
    public static void setShader(Supplier<ShaderInstance> p){shader=p.get();}public static void setShaderColor(float r,float g,float b,float a){color=new float[]{r,g,b,a};}
    public static void enableDepthTest(){if(!depth){depth=true;GL11.glEnable(GL11.GL_DEPTH_TEST);}}
    public static void disableDepthTest(){if(depth){depth=false;GL11.glDisable(GL11.GL_DEPTH_TEST);}}
    public static void depthMask(boolean value){if(write!=value){write=value;GL11.glDepthMask(value);}}
    public static void enableCull(){if(!cull){cull=true;GL11.glEnable(GL11.GL_CULL_FACE);}}
    public static void disableCull(){if(cull){cull=false;GL11.glDisable(GL11.GL_CULL_FACE);}}
    public static void enableBlend(){if(!blend){blend=true;GL11.glEnable(GL11.GL_BLEND);}}
    public static void disableBlend(){if(blend){blend=false;GL11.glDisable(GL11.GL_BLEND);}}
    public static void blendFuncSeparate(int a,int b,int c,int d){int[] next={a,b,c,d};if(!Arrays.equals(factors,next)){factors=next;GL14.glBlendFuncSeparate(a,b,c,d);}}
}''',
}

JAVA = r'''
package com.yourname.radaraddon.client.vapor;
import java.util.*;import org.lwjgl.opengl.*;import com.mojang.blaze3d.systems.RenderSystem;import net.minecraft.client.renderer.ShaderInstance;
public final class VaporCloudStateProbe {
    private static final List<Map<String,Object>> checks=new ArrayList<>(),cases=new ArrayList<>();
    private static Map<String,Object> map(Object... a){return FakeGL.map(a);}
    private static String json(Object value){
        if(value==null)return "null";
        if(value instanceof String s)return "\""+s.replace("\\","\\\\").replace("\"","\\\"")+"\"";
        if(value instanceof Map<?,?> m){List<String> e=new ArrayList<>();for(var x:m.entrySet())e.add(json(x.getKey())+":"+json(x.getValue()));return "{"+String.join(",",e)+"}";}
        if(value instanceof Iterable<?> a){List<String> e=new ArrayList<>();for(Object x:a)e.add(json(x));return "["+String.join(",",e)+"]";}return value.toString();
    }
    private static void check(String name,boolean pass,Object detail){checks.add(map("name",name,"pass",pass,"detail",detail));}
    private static boolean prepared(){
        if(!FakeGL.depth||FakeGL.write||FakeGL.cull)return false;
        for(int i=0;i<FakeGL.buffers;i++)if(!FakeGL.enabled[i]||!Arrays.equals(FakeGL.blend[i],new int[]{770,771,1,771,32774,32774}))return false;
        return true;
    }
    public static void main(String[] args){
        VaporCloudGlState state=new VaporCloudGlState();
        for(String mode:new String[]{"core","arb","plain"})for(int buffers:new int[]{1,4,8})for(int scenario=0;scenario<3;scenario++){
            FakeGL.setup(mode,buffers,scenario);RenderSystem.setup(scenario);Map<String,Object> before=FakeGL.snapshot();
            ShaderInstance shader=RenderSystem.shader;float[] color=RenderSystem.color.clone();String name=mode+"_"+buffers+"_"+scenario;
            state.save();check("save_read_only_"+name,before.equals(FakeGL.snapshot()),FakeGL.queries);
            state.prepare();check("prepare_actual_state_"+name,prepared(),FakeGL.snapshot());
            check("prepare_cache_"+name,RenderSystem.depth&&!RenderSystem.write&&!RenderSystem.cull&&RenderSystem.blend&&Arrays.equals(RenderSystem.factors,new int[]{770,771,1,771}),"cached setters may initially disagree with actual state");
            int mutationAt=FakeGL.calls.size();
            GL11.glDisable(GL11.GL_DEPTH_TEST);GL11.glDepthMask(true);GL11.glEnable(GL11.GL_CULL_FACE);GL11.glDisable(GL11.GL_BLEND);
            GL14.glBlendFuncSeparate(1,0,1,0);GL20.glBlendEquationSeparate(32779,32778);GL20.glUseProgram(99);
            RenderSystem.setShader(()->new ShaderInstance(99));RenderSystem.setShaderColor(1,1,1,1);
            int restoreAt=FakeGL.calls.size();state.restore();
            check("restore_all_draw_buffers_"+name,before.equals(FakeGL.snapshot()),map("before",before,"after",FakeGL.snapshot()));
            check("restore_cache_and_shader_"+name,RenderSystem.depth==FakeGL.depth&&RenderSystem.write==FakeGL.write&&RenderSystem.cull==FakeGL.cull&&RenderSystem.blend==FakeGL.enabled[0]
                &&Arrays.equals(RenderSystem.factors,Arrays.copyOf(FakeGL.blend[0],4))&&RenderSystem.shader==shader&&Arrays.equals(RenderSystem.color,color),"cache canonical state = actual attachment zero; shader/color identity restored");
            boolean branch=mode.equals("core")?FakeGL.coreCalls==buffers*2&&FakeGL.arbCalls==0:mode.equals("arb")?FakeGL.arbCalls==buffers*2&&FakeGL.coreCalls==0:FakeGL.coreCalls==0&&FakeGL.arbCalls==0&&FakeGL.indexQueries==0;
            check("capability_branch_"+name,branch,map("core_calls",FakeGL.coreCalls,"arb_calls",FakeGL.arbCalls,"indexed_factor_queries",FakeGL.indexQueries));
            cases.add(map("name",name,"mode",mode,"buffers",buffers,"scenario",scenario,"initial",before,"calls",new ArrayList<>(FakeGL.calls),"mutation_at",mutationAt,"restore_at",restoreAt,"state_queries",FakeGL.queries));
        }
        long failed=checks.stream().filter(m->!(Boolean)m.get("pass")).count();System.out.println(json(map("checks",checks,"cases",cases,"passed",checks.size()-failed,"failed",failed,"pass",failed==0)));
    }
}
'''


def java_probe(root):
    content = (root / SOURCE).read_bytes()
    with tempfile.TemporaryDirectory(prefix="vapor-gl-state-") as directory:
        scratch = Path(directory)
        target = scratch / PACKAGE / "VaporCloudGlState.java"
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_bytes(content)
        for path, source in STUBS.items():
            target = scratch / path
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_text(source + "\n")
        (scratch / PACKAGE / "VaporCloudStateProbe.java").write_text(JAVA)
        jvm = ["java", "-XX:ActiveProcessorCount=2", "-Xmx256m"]
        command = jvm + ["-m", "jdk.compiler/com.sun.tools.javac.Main", "-source", "17", "-target", "17", "-Xlint:-options", "-d", str(scratch / "classes")]
        command.extend(str(path) for path in sorted(scratch.rglob("*.java")))
        result = subprocess.run(command, text=True, capture_output=True)
        if result.returncode:
            raise RuntimeError(result.stderr)
        result = subprocess.run(jvm + ["-cp", str(scratch / "classes"), PACKAGE.replace("/", ".") + ".VaporCloudStateProbe"], text=True, capture_output=True)
        if result.returncode:
            raise RuntimeError(result.stdout + result.stderr)
    report = json.loads(result.stdout)
    report["source_sha256"] = {SOURCE: hashlib.sha256(content).hexdigest()}
    return report


def native_probe(cases):
    gl = MeshGL()
    U, I, B, P = C.c_uint, C.c_int, C.c_ubyte, C.POINTER
    declarations = {
        "glIsEnabled": (B, [U]), "glIsEnabledi": (B, [U, U]),
        "glGetIntegerv": (None, [U, P(I)]), "glGetIntegeri_v": (None, [U, U, P(I)]),
        "glGetBooleanv": (None, [U, P(B)]),
        "glEnable": (None, [U]), "glDisable": (None, [U]),
        "glEnablei": (None, [U, U]), "glDisablei": (None, [U, U]),
        "glDepthMask": (None, [B]), "glBlendFuncSeparate": (None, [U, U, U, U]),
        "glBlendEquationSeparate": (None, [U, U]),
        "glBlendFuncSeparatei": (None, [U, U, U, U, U]), "glBlendEquationSeparatei": (None, [U, U, U]),
        "glBlendFuncSeparateiARB": (None, [U, U, U, U, U]), "glBlendEquationSeparateiARB": (None, [U, U, U]),
        "glUseProgram": (None, [U]),
    }
    for name, (result, arguments) in declarations.items():
        pointer = gl.egl.eglGetProcAddress(name.encode())
        if not pointer:
            raise RuntimeError("Native GL entry point unavailable: " + name)
        setattr(gl, name, C.CFUNCTYPE(result, *arguments)(pointer))

    def integer(pname, index=None):
        value = I()
        if index is None:
            gl.glGetIntegerv(pname, C.byref(value))
        else:
            gl.glGetIntegeri_v(pname, index, C.byref(value))
        return value.value

    maximum = integer(34852)
    vertex = "#version 150\nin vec3 Position; void main(){gl_Position=vec4(Position,1.0);}\n"
    fragment = "#version 150\nout vec4 fragColor; void main(){fragColor=vec4(1.0);}\n"
    programs = {17: gl.program(vertex, fragment, "state original program"), 99: gl.program(vertex, fragment, "state temporary program")}
    inverse_programs = {v: k for k, v in programs.items()}
    results = []

    def snapshot():
        mask = B()
        gl.glGetBooleanv(2930, C.byref(mask))
        return {"depth": bool(gl.glIsEnabled(2929)), "write": bool(mask.value), "cull": bool(gl.glIsEnabled(2884)),
                "enabled": [bool(gl.glIsEnabledi(3042, i)) for i in range(maximum)],
                "blend": [[integer(parameter, i) for parameter in (32969, 32968, 32971, 32970, 32777, 34877)] for i in range(maximum)],
                "program": inverse_programs.get(integer(35725), integer(35725))}

    for case in cases:
        # The trace's queried GL_MAX_DRAW_BUFFERS must match the actual context.
        if case["buffers"] != maximum:
            continue
        initial = case["initial"]
        for cap, enabled in ((2929, initial["depth"]), (2884, initial["cull"])):
            (gl.glEnable if enabled else gl.glDisable)(cap)
        gl.glDepthMask(initial["write"])
        for i in range(maximum):
            (gl.glEnablei if initial["enabled"][i] else gl.glDisablei)(3042, i)
            row = initial["blend"][i]
            gl.glBlendFuncSeparatei(i, *row[:4])
            gl.glBlendEquationSeparatei(i, *row[4:])
        gl.glUseProgram(programs[17])
        before = snapshot()
        prepared = None
        for index, call in enumerate(case["calls"]):
            if index == case["mutation_at"]:
                prepared = snapshot()
            args = list(call["args"])
            if call["op"] == "glUseProgram":
                args[0] = programs[args[0]]
            getattr(gl, call["op"])(*args)
        after = snapshot()
        error = gl.glGetError()
        expected_prepared = {"depth": True, "write": False, "cull": False, "enabled": [True] * maximum,
                             "blend": [[770, 771, 1, 771, 32774, 32774] for _ in range(maximum)], "program": 17}
        results.append({"name": case["name"], "pass": before == initial and after == initial and prepared == expected_prepared and error == 0,
                        "before": before, "prepared": prepared, "after": after, "gl_error": error,
                        "trace_source": "actual production Java helper operations, including cached setter no-ops"})
    gl.glUseProgram(0)
    for program in programs.values():
        gl.glDeleteProgram(program)
    return {"renderer": gl.renderer, "version": gl.version, "max_draw_buffers": maximum, "cases": results,
            "pass": bool(results) and all(case["pass"] for case in results),
            "scope": "Production Java operation traces replayed on real Mesa indexed GL state. GL33/ARB capability branches are selected by the Java API fixture; all native replays use the reported Mesa context, not three separate physical drivers."}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=ROOT)
    parser.add_argument("--out", type=Path, required=True)
    args = parser.parse_args()
    report = java_probe(args.root.resolve())
    report["native"] = native_probe(report["cases"])
    report["pass"] = report["pass"] and report["native"]["pass"]
    report["tool_sha256"] = hashlib.sha256(Path(__file__).read_bytes()).hexdigest()
    report["scope"] = "Actual production helper compiled at target Java17; LWJGL and RenderSystem API recorders exercise indexed state and stale caches, then native GL replays test the emitted state operations. Not a full Forge/BSL runtime test."
    args.out.parent.mkdir(parents=True, exist_ok=True)
    args.out.write_text(json.dumps(report, indent=2, allow_nan=False) + "\n")
    print(json.dumps({"report": str(args.out), "pass": report["pass"], "java_passed": report["passed"], "java_failed": report["failed"],
                      "native_cases": len(report["native"]["cases"]), "native_pass": report["native"]["pass"],
                      "failures": [r for r in report["checks"] if not r["pass"]], "native_failures": [r for r in report["native"]["cases"] if not r["pass"]]}, indent=2))
    return 0 if report["pass"] else 1


if __name__ == "__main__":
    raise SystemExit(main())
