#!/usr/bin/env python3
"""Run actual Java render-time expressions and VaporPuffs with vertex recorders.

No Minecraft, Forge, VS, GPU, texture sampling, or game performance is emulated.
External rendering APIs only record the vertices emitted by the production class.
The old and candidate sources can be selected with --root; baseline failures stay
in the report even when --expect-baseline accepts the known counterexamples.
"""
from pathlib import Path
import argparse
import hashlib
import json
import re
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[3]
PACKAGE = "com/yourname/radaraddon/client/vapor"
SOURCE = "src/main/java/" + PACKAGE + "/"


def call_arguments(source, call):
    start = source.index(call) + len(call)
    depth, result, begin, i = 1, [], start, start
    while depth:
        char = source[i]
        if char == "(":
            depth += 1
        elif char == ")":
            depth -= 1
        elif char == "," and depth == 1:
            result.append(source[begin:i].strip())
            begin = i + 1
        i += 1
    result.append(source[begin:i - 1].strip())
    return result


STUBS = {
    "org/joml/Matrix4f.java": "package org.joml; public final class Matrix4f {}",
    "net/minecraft/world/phys/Vec3.java": """package net.minecraft.world.phys;
public final class Vec3 { public final double x,y,z;
public Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;} }""",
    "net/minecraft/resources/ResourceLocation.java": """package net.minecraft.resources;
public final class ResourceLocation {public ResourceLocation(String namespace,String path){}}""",
    "net/minecraft/client/renderer/GameRenderer.java": """package net.minecraft.client.renderer;
public final class GameRenderer { public static Object getPositionColorShader(){return null;}
public static Object getPositionTexColorShader(){return null;} }""",
    "com/mojang/blaze3d/systems/RenderSystem.java": """package com.mojang.blaze3d.systems;
import java.util.function.Supplier; import net.minecraft.resources.ResourceLocation;
public final class RenderSystem {public static int getShaderTexture(int unit){return 7;}
public static void setShaderTexture(int unit,int id){} public static void setShaderTexture(int unit,ResourceLocation id){}
public static void enableBlend(){} public static void defaultBlendFunc(){} public static void enableDepthTest(){}
public static void depthMask(boolean value){} public static void disableCull(){} public static void enableCull(){}
public static void disableBlend(){} public static void setShaderColor(float r,float g,float b,float a){}
public static void setShader(Supplier<Object> shader){} }""",
    "com/mojang/blaze3d/vertex/VertexFormat.java": """package com.mojang.blaze3d.vertex;
public final class VertexFormat {public enum Mode {TRIANGLES,QUADS}}""",
    "com/mojang/blaze3d/vertex/DefaultVertexFormat.java": """package com.mojang.blaze3d.vertex;
public final class DefaultVertexFormat {public static final Object POSITION_COLOR=new Object();}""",
    "com/mojang/blaze3d/vertex/BufferBuilder.java": """package com.mojang.blaze3d.vertex;
import java.util.*; import org.joml.Matrix4f;
public final class BufferBuilder { public final List<float[]> vertices=new ArrayList<>();
private float[] value=new float[9];
public BufferBuilder vertex(Matrix4f ignored,float x,float y,float z){value[0]=x;value[1]=y;value[2]=z;return this;}
public BufferBuilder uv(float u,float v){value[3]=u;value[4]=v;return this;}
public BufferBuilder color(int r,int g,int b,int a){value[5]=r;value[6]=g;value[7]=b;value[8]=a;return this;}
public void endVertex(){vertices.add(value);value=new float[9];} }""",
    "com/yourname/radaraddon/client/ImmediateMeshGuard.java": """package com.yourname.radaraddon.client;
import com.mojang.blaze3d.vertex.*;
public final class ImmediateMeshGuard {public static BufferBuilder last=new BufferBuilder();
public static ImmediateMeshGuard worldColor(String name,int capacity){return new ImmediateMeshGuard();}
public boolean tryEnter(){return true;} public BufferBuilder begin(VertexFormat.Mode mode,Object format){return last=new BufferBuilder();}
public BufferBuilder beginWorldTexture(VertexFormat.Mode mode){return last=new BufferBuilder();}
public void drawIfBuilding(){} public void exit(){} }""",
}


JAVA = r'''
package com.yourname.radaraddon.client.vapor;
import java.util.*;
import java.math.BigDecimal;
import java.io.*;
import org.joml.Matrix4f;
import net.minecraft.world.phys.Vec3;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.yourname.radaraddon.client.ImmediateMeshGuard;

public final class VaporAnimationProbe {
    private static final List<Map<String,Object>> contracts=new ArrayList<>(),clocks=new ArrayList<>(),motions=new ArrayList<>();
    private static final World world=new World();
    private static final Matrix4f MAT=new Matrix4f();
    private static final Vec3 CAM=new Vec3(0,0,0),RIGHT=new Vec3(1,0,0),UP=new Vec3(0,1,0);
    private static final class World {long time;long getGameTime(){return time;}}
    private static Map<String,Object> map(Object... values){Map<String,Object> m=new LinkedHashMap<>();for(int i=0;i<values.length;i+=2)m.put((String)values[i],values[i+1]);return m;}
    private static void check(String name,boolean pass,Object detail){contracts.add(map("name",name,"pass",pass,"detail",detail));}
    private static double now(float partial){return @@NOW@@;}
    private static double shown(float partial){double now=@@NOW@@;return @@SHOWN@@;}
    private static double pruneTime(long now){return @@PRUNE@@;}
    private static double oracle(long tick,float partial){return BigDecimal.valueOf(tick).add(new BigDecimal((double)partial)).doubleValue();}
    private static float partial(int frame,int fps){double t=frame*20.0/fps;return (float)(t-Math.floor(t));}
    private static long whole(int frame,int fps){return (long)Math.floor(frame*20.0/fps);}
    private static List<float[]> draw(double tick,boolean pack){
        ImmediateMeshGuard.last=new BufferBuilder();
        VaporPuffs.draw(MAT,CAM,RIGHT,UP,tick,pack,1f);
        return new ArrayList<>(ImmediateMeshGuard.last.vertices);
    }
    private static double centre(List<float[]> vertices,int axis,boolean pack){
        if(vertices.isEmpty())throw new AssertionError("fixture puff unexpectedly invisible");
        if(pack)return vertices.get(0)[axis];
        double total=0;for(float[] v:vertices)total+=v[axis];return total/vertices.size();
    }
    private static double difference(List<float[]> a,List<float[]> b){
        if(a.size()!=b.size())return 1e100;
        double d=0;for(int i=0;i<a.size();i++)for(int j=0;j<a.get(i).length;j++)d=Math.max(d,Math.abs(a.get(i)[j]-b.get(i)[j]));return d;
    }
    private static void add(double birth,float life,boolean owned,boolean stretched){
        VaporPuffs.add(3,2,20,6,0,0,stretched?.6f:0,0,0,birth,life,.8f,1.8f,.7f,1f,VaporPuffs.SHEET,owned?0:-1);
    }
    private static void clocks(){
        for(long base:new long[]{1000L,1L<<20,1L<<22,1L<<23,1L<<24,1L<<27,1L<<32})for(int fps:new int[]{60,144}){
            Set<Double> distinctNow=new HashSet<>(),distinctShown=new HashSet<>();
            double maxError=0,maxStep=0,previous=0,previousShown=0;int repeats=0,shownRepeats=0,badOffset=0,backwards=0;
            for(int f=0;f<=fps;f++){
                world.time=base+whole(f,fps);float p=partial(f,fps);double n=now(p),s=shown(p),ref=oracle(world.time,p);
                distinctNow.add(n);distinctShown.add(s);
                maxError=Math.max(maxError,Math.max(Math.abs(n-ref),Math.abs(s-(ref-1.0))));
                if(n-s!=1.0)badOffset++;
                if(f>0){if(n==previous)repeats++;if(s==previousShown)shownRepeats++;if(n<previous||s<previousShown)backwards++;maxStep=Math.max(maxStep,n-previous);}
                previous=n;previousShown=s;
            }
            Map<String,Object> detail=map("game_time",base,"display_fps",fps,"samples",fps+1,"distinct_now",distinctNow.size(),
                "distinct_shown",distinctShown.size(),"repeated_now_intervals",repeats,"repeated_shown_intervals",shownRepeats,
                "backwards",backwards,"bad_one_tick_offset",badOffset,"max_tick_step",maxStep,"max_absolute_oracle_error",maxError);
            clocks.add(detail);
            check("clock_"+base+"_"+fps,maxError<=Math.ulp((double)(base+21))*2&&repeats==0&&shownRepeats==0&&backwards==0&&badOffset==0,detail);
        }
    }
    private static void motion(){
        for(long base:new long[]{1000L,1L<<23,1L<<24,1L<<27})for(int fps:new int[]{60,144})for(boolean pack:new boolean[]{false,true})for(boolean owned:new boolean[]{false,true}){
            VaporPuffs.clear();VaporPuffs.clearFrames();add(base-9.0,2f,owned,true);
            double previous=0,maxPositionError=0,maxStep=0;int repeated=0,wrongVertices=0,maxAlphaStep=0,previousAlpha=0;
            for(int f=0;f<=fps;f++){
                world.time=base+whole(f,fps);float p=partial(f,fps);
                double[] frame={100+f*.125,5,40, 0,0,-1, 0,1,0, 1,0,0};
                if(owned)VaporPuffs.frame(0,frame);
                List<float[]> v=draw(shown(p),pack);
                if(v.size()!=(pack?54:4))wrongVertices++;
                double age=(oracle(world.time,p)-1.0-(base-9.0))/20.0;
                double expected=owned?-3-6*age:3+6*age;
                double actual=owned?centre(v,2,pack)-frame[2]:centre(v,0,pack);
                maxPositionError=Math.max(maxPositionError,Math.abs(actual-expected));
                int alpha=(int)v.get(0)[8];
                if(f>0){if(actual==previous)repeated++;maxStep=Math.max(maxStep,Math.abs(actual-previous));maxAlphaStep=Math.max(maxAlphaStep,Math.abs(alpha-previousAlpha));}
                previous=actual;previousAlpha=alpha;
            }
            Map<String,Object> detail=map("game_time",base,"display_fps",fps,"shader_pack_fan",pack,"riding_frame",owned,
                "repeated_local_motion_intervals",repeated,"max_position_error_blocks",maxPositionError,"max_local_step_blocks",maxStep,
                "max_alpha_byte_step",maxAlphaStep,"wrong_vertex_counts",wrongVertices);
            motions.add(detail);
            check("puff_motion_"+base+"_"+fps+"_"+pack+"_"+owned,repeated==0&&wrongVertices==0&&maxPositionError<2e-5,detail);
        }
    }
    private static void lifecycle(){
        for(boolean pack:new boolean[]{false,true}){
            VaporPuffs.clear();VaporPuffs.clearFrames();add(100,2f,false,true);
            check("prebirth_hidden_"+pack,draw(99.99,pack).isEmpty(),"actual draw at age<0");
            check("birth_zero_opacity_"+pack,draw(100,pack).isEmpty(),"actual draw at age=0");
            check("postbirth_visible_"+pack,!draw(104,pack).isEmpty(),"actual draw at age=0.2s");
            check("life_end_hidden_"+pack,draw(140,pack).isEmpty(),"actual draw at age=life");
            check("after_life_hidden_"+pack,draw(141,pack).isEmpty(),"actual draw after life");
            VaporPuffs.clear();add(100,2f,true,true);
            check("missing_owner_frame_hidden_"+pack,draw(110,pack).isEmpty(),"unset owner frame skips puff");
        }
        for(long base:new long[]{1000L,(1L<<24)+8}){
            VaporPuffs.clear();world.time=base;add(base-.6,1f,false,true);
            boolean hidden=draw(shown(.3f),false).isEmpty(),visible=!draw(shown(.7f),false).isEmpty();
            check("subtick_birth_gate_"+base,hidden&&visible,map("before_birth_hidden",hidden,"after_birth_visible",visible));
            VaporPuffs.clear();add(base-10.5,.5f,false,true);
            VaporPuffs.prune(pruneTime(base));int still=VaporPuffs.count();
            VaporPuffs.prune(pruneTime(base+1));int gone=VaporPuffs.count();
            check("prune_interpolated_window_"+base,still==1&&gone==0,map("retained_at_start",still,"removed_next_tick",gone));
            VaporTrail trail=new VaporTrail();trail.push(1,2,3,base-10.5,.5f,1f);
            trail.prune(base-1);int before=trail.count;trail.prune(base);int after=trail.count;
            check("ribbon_lifetime_"+base,before==1&&after==0,map("before_expiry",before,"after_expiry",after));
        }
    }
    private static void stability()throws Exception{
        for(boolean pack:new boolean[]{false,true}){
            VaporPuffs.clear();VaporPuffs.clearFrames();add(0,.1f,false,false);add(10,3f,false,false);
            List<float[]> before=draw(20,pack);VaporPuffs.prune(20);List<float[]> after=draw(20,pack);
            double delta=difference(before,after);
            check("swap_remove_survivor_pose_"+pack,delta==0&&VaporPuffs.count()==1,map("max_vertex_or_attribute_change",delta,"remaining",VaporPuffs.count()));
            VaporPuffs.clear();add(10,3f,false,false);List<float[]> first=draw(20,pack);
            for(int i=0;i<5;i++)add(10,3f,false,false);
            VaporPuffs.clear();add(10,3f,false,false);List<float[]> reset=draw(20,pack);
            check("clear_restarts_pose_sequence_"+pack,difference(first,reset)==0,"identical first puff after different earlier counts");
            for(long base:new long[]{1000L,1L<<24}){
                VaporPuffs.clear();world.time=base;add(base-9.0,2f,false,true);
                List<float[]> held=draw(shown(.625f),pack);boolean same=true;
                for(int i=0;i<8;i++)same&=difference(held,draw(shown(.625f),pack))==0;
                check("paused_identical_partial_"+base+"_"+pack,same,"same clock and pose inputs retain identical vertices");
            }
        }
        VaporPuffs.clear();byte[] before=randomBytes(VaporPuffs.rng());
        for(int i=0;i<100;i++)add(10,3f,false,false);
        check("pose_does_not_consume_emission_rng",Arrays.equals(before,randomBytes(VaporPuffs.rng())),"serialize Random state before/after non-full adds");
    }
    private static byte[] randomBytes(Random random)throws Exception{
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();new ObjectOutputStream(bytes).writeObject(random);return bytes.toByteArray();
    }
    private static String json(Object v){
        if(v==null)return "null";
        if(v instanceof String s)return "\""+s.replace("\\","\\\\").replace("\"","\\\"").replace("\n","\\n")+"\"";
        if(v instanceof Map<?,?> m){List<String> e=new ArrayList<>();for(var x:m.entrySet())e.add(json(x.getKey())+":"+json(x.getValue()));return "{"+String.join(",",e)+"}";}
        if(v instanceof Iterable<?> a){List<String> e=new ArrayList<>();for(Object x:a)e.add(json(x));return "["+String.join(",",e)+"]";}
        if(v instanceof Double d&&!Double.isFinite(d))throw new AssertionError("nonfinite report");
        return v.toString();
    }
    public static void main(String[] args)throws Exception{
        clocks();motion();lifecycle();stability();
        long failed=contracts.stream().filter(v->!(boolean)v.get("pass")).count();
        System.out.println(json(map("checks",contracts.size(),"passed",contracts.size()-failed,"failed",failed,
            "contracts",contracts,"clock_sequences",clocks,"puff_motion_sequences",motions)));
    }
}
'''


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=ROOT)
    parser.add_argument("--report", type=Path, required=True)
    parser.add_argument("--expect-baseline", action="store_true")
    args = parser.parse_args()
    root = args.root.resolve()
    client_path = root / SOURCE / "VaporClient.java"
    client = client_path.read_text()
    render = client[client.index("public static void render("):]
    now = re.search(r"double now = (.*?);", render).group(1)
    shown = call_arguments(render, "VaporPuffs.draw(")[4]
    prune = call_arguments(client, "VaporPuffs.prune(")[0]
    java = JAVA.replace("@@NOW@@", now).replace("@@SHOWN@@", shown).replace("@@PRUNE@@", prune)
    production = [SOURCE + name for name in ("VaporClient.java", "VaporPuffs.java", "VaporTrail.java")]
    hashes = {}
    with tempfile.TemporaryDirectory(prefix="vapor-animation-") as directory:
        scratch = Path(directory)
        for relative in production:
            source = root / relative
            data = source.read_bytes()
            hashes[relative] = {"sha256": hashlib.sha256(data).hexdigest(), "git_blob": hashlib.sha1(b"blob " + str(len(data)).encode() + b"\0" + data).hexdigest()}
            if source.name != "VaporClient.java":
                target = scratch / PACKAGE / source.name
                target.parent.mkdir(parents=True, exist_ok=True)
                target.write_bytes(data)
        for relative, text in STUBS.items():
            target = scratch / relative
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_text(text + "\n")
        (scratch / PACKAGE / "VaporAnimationProbe.java").write_text(java)
        command = ["java", "-m", "jdk.compiler/com.sun.tools.javac.Main", "-source", "17", "-target", "17", "-Xlint:-options", "-d", str(scratch / "classes")]
        command.extend(str(p) for p in sorted(scratch.rglob("*.java")))
        compiled = subprocess.run(command, text=True, capture_output=True)
        if compiled.returncode:
            raise RuntimeError("Isolated production Java compilation failed:\n" + compiled.stderr)
        executed = subprocess.run(["java", "-cp", str(scratch / "classes"), PACKAGE.replace("/", ".") + ".VaporAnimationProbe"], text=True, capture_output=True)
        if executed.returncode:
            raise RuntimeError("Isolated production Java execution failed:\n" + executed.stderr)
        output_lines = executed.stdout.splitlines()
        payloads = [line for line in output_lines if line.startswith('{"checks":')]
        if len(payloads) != 1:
            raise RuntimeError("Expected one Java result record:\n" + executed.stdout)
        report = json.loads(payloads[0])
        report["java_stdout_diagnostics"] = [line for line in output_lines if line != payloads[0]]
    report.update({
        "scope": "Actual production VaporPuffs and VaporTrail compiled for Java 17; exact VaporClient render-time/prune expressions extracted. External APIs only record vertices.",
        "not_run": ["Full Forge build/reobfJar/sealCores", "Actual Minecraft tick/render event dispatch", "Real VS frame interpolation", "GPU rendering/texture sampling/BSL", "Game-world footage and FPS"],
        "source_hashes": hashes,
        "extracted_expressions": {"render_now": now, "puff_shown_tick": shown, "puff_prune_tick": prune},
        "tool_sha256": hashlib.sha256(Path(__file__).read_bytes()).hexdigest(),
    })
    failed = {c["name"] for c in report["contracts"] if not c["pass"]}
    expected_failures = {
        f"clock_{base}_{fps}"
        for base in (1000, 1 << 20, 1 << 22, 1 << 23, 1 << 24, 1 << 27, 1 << 32)
        for fps in (60, 144)
    } | {
        f"puff_motion_{base}_{fps}_{pack}_{owned}"
        for base in (1 << 23, 1 << 24, 1 << 27)
        for fps in (60, 144)
        for pack in ("false", "true")
        for owned in ("false", "true")
    } | {"swap_remove_survivor_pose_false", "swap_remove_survivor_pose_true", "subtick_birth_gate_16777224"}
    report["expect_baseline"] = args.expect_baseline
    report["process_gate_passed"] = failed == expected_failures if args.expect_baseline else not failed
    report["baseline_expected_failures"] = sorted(expected_failures) if args.expect_baseline else []
    report["baseline_witnesses"] = ["clock_16777216_144", "puff_motion_16777216_144_false_false", "swap_remove_survivor_pose_false", "swap_remove_survivor_pose_true", "subtick_birth_gate_16777224"] if args.expect_baseline else []
    report["baseline_missing_failures"] = sorted(expected_failures - failed) if args.expect_baseline else []
    report["baseline_unexpected_failures"] = sorted(failed - expected_failures) if args.expect_baseline else []
    args.report.parent.mkdir(parents=True, exist_ok=True)
    args.report.write_text(json.dumps(report, ensure_ascii=False, indent=2, allow_nan=False) + "\n")
    print(json.dumps({"report": str(args.report), "checks": report["checks"], "passed": report["passed"], "failed": report["failed"], "process_gate_passed": report["process_gate_passed"], "failed_names": sorted(failed)}, ensure_ascii=False))
    return 0 if report["process_gate_passed"] else 1


if __name__ == "__main__":
    raise SystemExit(main())
