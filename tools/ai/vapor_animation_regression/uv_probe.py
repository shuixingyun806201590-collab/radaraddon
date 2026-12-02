#!/usr/bin/env python3
"""Execute production vapor geometry and extracted volume clock expressions.

This is a Java 17-source isolation probe, not a Forge build or a GPU/game test.
VaporPreviewMesh, VaporTrail and Wing* geometry classes are compiled unchanged.
The external fixtures only record identity-matrix vertices; no simulated vapor
algorithm replaces production. Volume checks compile the exact caller argument
and Seconds-uniform expression extracted from the selected source tree.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import re
import shutil
import subprocess
import tempfile
from pathlib import Path

PACKAGE = "com.yourname.radaraddon.client.vapor"
SOURCE_DIR = Path("src/main/java/com/yourname/radaraddon/client/vapor")
PRODUCTION_CLASSES = (
    "VaporPreviewMesh", "VaporTrail", "WingGeometry", "WingPanel", "WingStrip", "WingTip"
)

STUBS = {
    "org/joml/Matrix4f.java": "package org.joml; public final class Matrix4f {}\n",
    "net/minecraft/world/phys/Vec3.java": """package net.minecraft.world.phys;
public final class Vec3 { public final double x,y,z;
 public Vec3(double x,double y,double z) { this.x=x;this.y=y;this.z=z; }
}
""",
    "com/mojang/blaze3d/vertex/VertexConsumer.java": """package com.mojang.blaze3d.vertex;
import org.joml.Matrix4f;
import java.util.ArrayList;
public final class VertexConsumer {
 public final ArrayList<float[]> vertices = new ArrayList<>();
 private float x,y,z,u=Float.NaN,v=Float.NaN,r,g,b,a;
 public VertexConsumer vertex(Matrix4f m,float x,float y,float z) {
  this.x=x;this.y=y;this.z=z;u=v=Float.NaN;return this;
 }
 public VertexConsumer uv(float u,float v) { this.u=u;this.v=v;return this; }
 public VertexConsumer color(int r,int g,int b,int a) { this.r=r;this.g=g;this.b=b;this.a=a;return this; }
 public void endVertex() { vertices.add(new float[]{x,y,z,u,v,r,g,b,a}); }
}
""",
}

HARNESS = r'''
package com.yourname.radaraddon.client.vapor;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import java.math.BigDecimal;
import java.util.*;

public final class UvHarness {
 static final Matrix4f MATRIX = new Matrix4f();
 static final Vec3 CAMERA = new Vec3(0,0,0);
 static final double[] FRAME = {0,0,-20,1,0,0,0,1,0,0,0,1};
 static final WingPanel PANEL = new WingPanel(0,
   new WingStrip[]{new WingStrip(2,0,6,1,1)},new WingTip(3,0,6,1),new int[]{0,0},new float[]{1});
 static final WingGeometry GEOMETRY = new WingGeometry(1,0,2,new int[]{6,2,4},new int[3],new WingPanel[]{PANEL,null});
 static final LinkedHashMap<String,Stat> STATS = new LinkedHashMap<>();
 static final ArrayList<String> METRICS = new ArrayList<>();
 static final class Stat {
  int checks,failed; double maxError;
  final ArrayList<String> examples = new ArrayList<>();
 }
 static String quoted(String s) { return "\""+s.replace("\\","\\\\").replace("\"","\\\"")+"\""; }
 static void check(String key,boolean ok,double error,String detail) {
  Stat s=STATS.computeIfAbsent(key,k->new Stat());s.checks++;
  s.maxError=Math.max(s.maxError,Double.isFinite(error)?Math.abs(error):Double.MAX_VALUE);
  if(!ok) { s.failed++;if(s.examples.size()<4)s.examples.add(detail); }
 }
 static void near(String key,double actual,double expected,double tolerance,String detail) {
  check(key,Double.isFinite(actual)&&Math.abs(actual-expected)<=tolerance,actual-expected,
    detail+" actual="+actual+" expected="+expected);
 }
 static double fract(double value) { return value-Math.floor(value); }
 static double repeatError(double a,double b) {
  double d=fract(a)-fract(b);return Math.abs(d-Math.rint(d));
 }
 static double periodicSample(double v) { return Math.sin(2*Math.PI*fract(v))*.7+Math.cos(4*Math.PI*fract(v))*.3; }
 static ArrayList<float[]> sheet(double seconds,boolean pack) {
  VertexConsumer out=new VertexConsumer();
  VaporPreviewMesh mesh=VaporPreviewMesh.begin(out,MATRIX,CAMERA,pack);mesh.setFrame(FRAME);
  mesh.sheet(GEOMETRY,1,1f,seconds,3);return out.vertices;
 }
 static ArrayList<float[]> ribbon(VaporTrail t,double now,boolean head,boolean colour) {
  VertexConsumer out=new VertexConsumer();
  VaporPreviewMesh mesh=colour?VaporPreviewMesh.beginColour(out,MATRIX,CAMERA):VaporPreviewMesh.begin(out,MATRIX,CAMERA,false);
  mesh.setFrame(FRAME);mesh.trail(t,head?PANEL:null,GEOMETRY,1,now,1f);return out.vertices;
 }
 static VaporTrail trail(double newest) {
  VaporTrail t=new VaporTrail();
  t.push(2,2,-24,newest-2,5f,1f);
  t.push(1,2,-22,newest-1,5f,1f);
  t.push(0,2,-20,newest,5f,1f);
  return t;
 }
 static void sheetChecks() {
  ArrayList<float[]> origin=sheet(0,false);
  check("sheet_vertex_count",origin.size()==72,origin.size()-72,"one strip, three layers, six quads/layer");
  double[] seconds={0,.125,.5,1.0/0.9-1e-6,1.0/0.9+1e-6,
    (1L<<23)/20.0+.123,(1L<<24)/20.0+.456,(1L<<27)/20.0+.789,(1L<<31)/20.0+.123};
  for(double time:seconds) {
   ArrayList<float[]> got=sheet(time,false);
   for(int i=0;i<origin.size();i++) {
    float[] a=got.get(i),b=origin.get(i);int layer=i/24;
    for(int axis=0;axis<3;axis++)near("sheet_geometry_unchanged",a[axis],b[axis],0,"time="+time+" vertex="+i);
    near("sheet_u_unchanged",a[3],b[3],0,"time="+time+" vertex="+i);
    double rate=.9+.45*layer,expected=b[4]-time*rate,error=repeatError(a[4],expected);
    check("sheet_repeat_sample_equivalence",error<3e-6,error,"time="+time+" layer="+layer+" vertex="+i);
    check("sheet_bounded_v",Math.abs(a[4])<4,Math.max(0,Math.abs(a[4])-4),"time="+time+" v="+a[4]);
   }
   for(int q=0;q<got.size();q+=4) {
    double actual=got.get(q+2)[4]-got.get(q)[4],expected=origin.get(q+2)[4]-origin.get(q)[4];
    near("sheet_quad_gradient_preserved",actual,expected,1e-6,"time="+time+" quad="+(q/4));
   }
  }
  for(int fps:new int[]{60,144}) for(long tick:new long[]{1L<<23,1L<<24,1L<<27,1L<<31}) {
   double base=tick/20.0;ArrayList<float[]> prev=sheet(base,false);int frozen=0;
   double maxError=0;
   for(int frame=1;frame<=fps;frame++) {
    ArrayList<float[]> cur=sheet(base+frame/(double)fps,false);
    for(int layer=0;layer<3;layer++) {
     double motion=fract(prev.get(layer*24)[4]-cur.get(layer*24)[4]),expected=(.9+.45*layer)/fps;
     if(motion==0)frozen++;
     near("sheet_render_frame_motion",motion,expected,3e-6,"fps="+fps+" tick="+tick+" frame="+frame+" layer="+layer);
     maxError=Math.max(maxError,Math.abs(motion-expected));
    }
    prev=cur;
   }
   METRICS.add("{\"kind\":\"sheet_motion\",\"fps\":"+fps+",\"base_tick\":"+tick+",\"frozen_layer_intervals\":"+frozen+",\"max_phase_step_error\":"+maxError+"}");
  }
  // Shader-pack clipping must depend on opacity, not on the clock or UV rebasing.
  ArrayList<float[]> packed0=sheet(0,true),packed1=sheet((1L<<27)/20.0+.2,true);
  check("sheet_pack_count_unchanged",packed0.size()==packed1.size()&&!packed0.isEmpty(),packed0.size()-packed1.size(),"pack vertex count");
  for(int i=0;i<Math.min(packed0.size(),packed1.size());i++) {
   for(int axis=0;axis<3;axis++)near("sheet_pack_geometry_unchanged",packed1.get(i)[axis],packed0.get(i)[axis],0,"vertex="+i);
   near("sheet_pack_alpha_unchanged",packed1.get(i)[8],packed0.get(i)[8],0,"vertex="+i);
  }
 }
 static void ribbonUvChecks() {
  for(long tick:new long[]{0,1L<<23,1L<<24,1L<<27,1L<<31}) {
   double base=Math.floor(tick/20.0)*20,now=base+20.2;
   VaporTrail t=trail(base+20);ArrayList<float[]> got=ribbon(t,now,true,false);
   check("ribbon_vertex_count",got.size()==24,got.size()-24,"tick="+tick);
   double[] times={now,base+20,base+19,base+18};
   for(int segment=0;segment<3;segment++) {
    double va=got.get(segment*8+1)[4],vb=got.get(segment*8+2)[4];
    double a=times[segment]*.05,b=times[segment+1]*.05;
    near("ribbon_edge_gradient_preserved",vb-va,(times[segment+1]-times[segment])*.05,2e-6,"tick="+tick+" segment="+segment);
    check("ribbon_bounded_v",Math.abs(va)<4&&Math.abs(vb)<4,Math.max(0,Math.max(Math.abs(va),Math.abs(vb))-4),"tick="+tick+" segment="+segment);
    for(double mix:new double[]{0,.25,.5,.75,1}) {
     double actual=va+(vb-va)*mix,expected=a+(b-a)*mix;
     near("ribbon_interpolated_repeat_sample",periodicSample(actual),periodicSample(expected),2e-5,"tick="+tick+" segment="+segment+" mix="+mix);
    }
   }
   // Shared origin crossing changes every stored point's UV by the same integer.
   VaporTrail older=trail(base+19);
   ArrayList<float[]> before=ribbon(older,base+19.999,true,false),after=ribbon(older,base+20.001,true,false);
   for(int i:new int[]{2,10,18}) {
    double error=repeatError(before.get(i)[4],after.get(i)[4]);
    check("ribbon_origin_wrap_preserves_stored_sample",error<2e-6,error,"tick="+tick+" vertex="+i);
   }
  }
  // At this boundary, independently applying fract to endpoints would turn -.05 into .95.
  VaporTrail t=trail(20);ArrayList<float[]> got=ribbon(t,20.2,true,false);
  near("ribbon_cross_period_no_seam",got.get(10)[4]-got.get(9)[4],-.05,2e-6,"20-tick to 19-tick edge straddles a texture cycle");
 }
 static void ribbonWobChecks() {
  for(boolean colour:new boolean[]{false,true}) {
   VaporTrail t=trail(100);double now=101.25;
   ArrayList<float[]> before=ribbon(t,now,true,colour),withoutHead=ribbon(t,now,false,colour);
   float[] survivor=before.get(2);
   for(int axis=0;axis<3;axis++)near("ribbon_head_toggle_keeps_survivor",withoutHead.get(1)[axis],survivor[axis],0,"colour="+colour+" axis="+axis);
   t.push(-1,2,-18,101,5f,1f);
   ArrayList<float[]> after=ribbon(t,now,true,colour);
   for(int axis=0;axis<3;axis++)near("ribbon_new_point_keeps_survivor",after.get(10)[axis],survivor[axis],0,"colour="+colour+" axis="+axis);
  }
  // Recover phase from the actual recorded centre x (base x=0), normalising out its fade envelope.
  // The original moving-point sequence advanced .4 radians/tick; continuous phase must retain that rate between ticks.
  VaporTrail fixed=trail(0);double previousPhase=Double.NaN,previousNow=Double.NaN;
  for(double now:new double[]{.25,.5,.75,1,1.25}) {
   float[] centre=ribbon(fixed,now,true,false).get(2);
   float age=(float)(now/20.0),fraction=Math.min(1f,age/5f);
   double phase=Math.asin(Math.max(-1,Math.min(1,centre[0]/(.12*fraction))));
   if(Double.isFinite(previousPhase))near("ribbon_wob_continuous_phase_rate",phase-previousPhase,(now-previousNow)*.4,2e-5,"now="+now);
   previousPhase=phase;previousNow=now;
  }
  // Integer-time anchors with one new point/tick and an active head retain the original k-based phase.
  for(int ageTicks=0;ageTicks<=20;ageTicks++) {
   VaporTrail history=new VaporTrail();
   for(int i=0;i<=ageTicks;i++)history.push(i==0?0:i,2,-20+i*.25,i,5f,1f);
   if(history.count<2)continue;
   ArrayList<float[]> vertices=ribbon(history,ageTicks,true,false);
   int index=(ageTicks)*8+2;
   float fraction=((float)(ageTicks/20.0))/5f;
   double original=Math.sin((ageTicks+1)*.4)*.12*fraction;
   near("ribbon_integer_anchor_phase_unchanged",vertices.get(index)[0],original,1e-7,"ageTicks="+ageTicks);
  }
 }
 static void volumeChecks() {
  for(long period:new long[]{0,838,6710,1000000})for(double phase:new double[]{0,.1,.125,.333,19.5,999.9,999.999,1000,1000.001}) {
   double now=(period*1000.0+phase)*20.0;
   double expected=new BigDecimal(Double.toString(now)).divide(BigDecimal.valueOf(20)).remainder(BigDecimal.valueOf(1000)).doubleValue();
   float actual=VolumeClock.uniform(VolumeClock.caller(now));
   near("volume_mod_before_float",actual,expected,8e-5,"period="+period+" phase="+phase);
  }
  for(int fps:new int[]{60,144})for(long tick:new long[]{1L<<23,1L<<24,1L<<27,1L<<31}) {
   double start=tick+123;float previous=VolumeClock.uniform(VolumeClock.caller(start));
   int frozen=0;double maxError=0;
   for(int frame=1;frame<=fps;frame++) {
    float actual=VolumeClock.uniform(VolumeClock.caller(start+frame*20.0/fps));
    double step=actual-previous;if(step< -500)step+=1000;
    if(step==0)frozen++;
    near("volume_render_frame_motion",step,1.0/fps,8e-5,"fps="+fps+" tick="+tick+" frame="+frame);
    maxError=Math.max(maxError,Math.abs(step-1.0/fps));previous=actual;
   }
   METRICS.add("{\"kind\":\"volume_motion\",\"fps\":"+fps+",\"base_tick\":"+tick+",\"frozen_intervals\":"+frozen+",\"max_seconds_step_error\":"+maxError+"}");
  }
 }
 public static void main(String[] args) {
  sheetChecks();ribbonUvChecks();ribbonWobChecks();volumeChecks();
  StringBuilder out=new StringBuilder("{\"groups\":{");boolean first=true;int total=0,failed=0;
  for(var entry:STATS.entrySet()) {
   if(!first)out.append(',');first=false;Stat s=entry.getValue();total+=s.checks;failed+=s.failed;
   out.append(quoted(entry.getKey())).append(":{\"checks\":").append(s.checks).append(",\"failed\":").append(s.failed)
    .append(",\"max_error\":").append(s.maxError).append(",\"examples\":[");
   for(int i=0;i<s.examples.size();i++){if(i>0)out.append(',');out.append(quoted(s.examples.get(i)));}
   out.append("]}");
  }
  out.append("},\"checks\":").append(total).append(",\"failed\":").append(failed).append(",\"metrics\":[");
  for(int i=0;i<METRICS.size();i++){if(i>0)out.append(',');out.append(METRICS.get(i));}
  System.out.println(out.append("]}"));
 }
}
'''

BASELINE_FAILURES = {
    "sheet_repeat_sample_equivalence", "sheet_bounded_v", "sheet_quad_gradient_preserved", "sheet_render_frame_motion",
    "ribbon_edge_gradient_preserved", "ribbon_bounded_v", "ribbon_interpolated_repeat_sample",
    "ribbon_head_toggle_keeps_survivor", "ribbon_new_point_keeps_survivor", "ribbon_wob_continuous_phase_rate",
    "volume_mod_before_float", "volume_render_frame_motion",
}


def unique(pattern: str, text: str, label: str) -> str:
    matches = re.findall(pattern, text)
    if len(matches) != 1:
        raise RuntimeError(f"Expected exactly one {label}; found {len(matches)}")
    return matches[0]


def run(root: Path) -> dict:
    source = root / SOURCE_DIR
    texts = {name: (source / f"{name}.java").read_text() for name in (*PRODUCTION_CLASSES, "VaporClient", "VaporVolume", "VaporPuffs")}
    volume_call = unique(
        r"VaporVolume\.draw\(r, RF, cam, mat, vis, light\(a, partial\), a\.id, (.+), hybrid \? 1f : 0f\);",
        texts["VaporClient"], "volume clock caller argument",
    )
    volume_uniform = unique(r'safeGetUniform\("Seconds"\)\.set\((.+)\);', texts["VaporVolume"], "Seconds uniform expression")
    colours = unique(r"(static final float PACK_R\s*=\s*[^;]+;)", texts["VaporPuffs"], "pack colour constants")
    bridge = f"""package {PACKAGE};
final class VolumeClock {{
 static float caller(double now) {{ return {volume_call}; }}
 static float uniform(float seconds) {{ return {volume_uniform}; }}
}}
"""
    with tempfile.TemporaryDirectory(prefix="vapor-uv-") as tmp:
        tmp_path = Path(tmp)
        java_root = tmp_path / "src"
        package_dir = java_root / PACKAGE.replace(".", "/")
        package_dir.mkdir(parents=True)
        for name in PRODUCTION_CLASSES:
            (package_dir / f"{name}.java").write_text(texts[name])
        (package_dir / "VaporPuffs.java").write_text(f"package {PACKAGE}; final class VaporPuffs {{ {colours} }}\n")
        (package_dir / "VolumeClock.java").write_text(bridge)
        (package_dir / "UvHarness.java").write_text(HARNESS)
        for path, text in STUBS.items():
            target = java_root / path
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_text(text)
        classes = tmp_path / "classes"
        classes.mkdir()
        compiler = ["javac"] if shutil.which("javac") else ["java", "-m", "jdk.compiler/com.sun.tools.javac.Main"]
        command = compiler + ["-source", "17", "-target", "17", "-Xlint:-options", "-d", str(classes)]
        command += [str(path) for path in java_root.rglob("*.java")]
        compiled = subprocess.run(command, text=True, capture_output=True, timeout=60)
        if compiled.returncode:
            raise RuntimeError("Java isolation compilation failed:\n" + compiled.stdout + compiled.stderr)
        executed = subprocess.run(["java", "-cp", str(classes), PACKAGE + ".UvHarness"], text=True, capture_output=True, timeout=60)
        if executed.returncode:
            raise RuntimeError("Java isolation execution failed:\n" + executed.stdout + executed.stderr)
        try:
            result = json.loads(executed.stdout)
        except json.JSONDecodeError as error:
            raise RuntimeError("Java probe returned invalid JSON: " + repr(executed.stdout[:1500])) from error
    result.update({
        "scope": "Unmodified Java production PreviewMesh/Trail/Wing geometry; identity-matrix recording vertex fixtures; extracted actual volume caller and uniform expressions.",
        "not_run": ["full Forge/sealCores build", "OpenGL shader execution or compilation", "game/BSL runtime", "hardware frame-time measurement"],
        "volume_existing_limit": "The pre-existing Seconds % 1000 clock wrap is retained. The procedural shader noise is not proven periodic at that boundary.",
        "repeat_sampler_assumption": "vapor_noise is the existing tileable repeating texture; the probe checks periodic samples and interpolated UV gradients, not resource loading.",
        "source_root": str(root),
        "source_sha256": {str(SOURCE_DIR / f"{name}.java"): hashlib.sha256((source / f"{name}.java").read_bytes()).hexdigest() for name in texts},
        "extracted_volume_caller_argument": volume_call,
        "extracted_volume_uniform_expression": volume_uniform,
        "probe_sha256": hashlib.sha256(Path(__file__).read_bytes()).hexdigest(),
    })
    return result


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=Path(__file__).resolve().parents[3])
    parser.add_argument("--report", type=Path)
    parser.add_argument("--expect-baseline", action="store_true", help="Require the exact named baseline failure set; does not label it an accepted candidate.")
    args = parser.parse_args()
    result = run(args.root.resolve())
    failures = {name for name, group in result["groups"].items() if group["failed"]}
    result["failed_groups"] = sorted(failures)
    result["mode"] = "baseline_counterexample" if args.expect_baseline else "candidate"
    result["process_gate"] = failures == BASELINE_FAILURES if args.expect_baseline else not failures
    result["expected_baseline_failure_groups"] = sorted(BASELINE_FAILURES)
    if args.report:
        args.report.parent.mkdir(parents=True, exist_ok=True)
        args.report.write_text(json.dumps(result, ensure_ascii=False, indent=2, allow_nan=False) + "\n")
    print(json.dumps({key: result[key] for key in ("mode", "checks", "failed", "failed_groups", "process_gate")}, ensure_ascii=False))
    return 0 if result["process_gate"] else 1


if __name__ == "__main__":
    raise SystemExit(main())
