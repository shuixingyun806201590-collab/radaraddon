#!/usr/bin/env python3
"""Render actual continuous-cloud Java vertices with an EGL/Mesa RGBA fixture.

Production field, temporal state, material and mesh classes are compiled without
edits. External Vec3 operations and a VertexConsumer recorder replace Minecraft
types; the RGBA shader does not emulate Forge/Oculus/BSL lighting or GL dispatch.
"""
from pathlib import Path
import argparse
import hashlib
import json
import struct
import subprocess
import tempfile

import numpy as np
from PIL import Image, ImageDraw

from gl_mesh import MeshGL, perspective, depth_for
from baseline import metrics, preview
from field_probe import PRODUCTION as FIELD_PRODUCTION

ROOT = Path(__file__).resolve().parents[3]
PACKAGE = "com/yourname/radaraddon/client/vapor"
SOURCE = "src/main/java/" + PACKAGE + "/"
PRODUCTION = [*FIELD_PRODUCTION, "VaporCloudMesh", "VaporCloudMaterial"]

STUBS = {
    "org/joml/Matrix4f.java": "package org.joml; public final class Matrix4f {}",
    "net/minecraft/world/phys/Vec3.java": r'''package net.minecraft.world.phys;
public final class Vec3 {
    public final double x,y,z;
    public Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;}
    public Vec3 cross(Vec3 q){return new Vec3(y*q.z-z*q.y,z*q.x-x*q.z,x*q.y-y*q.x);}
    public Vec3 normalize(){double n=Math.sqrt(x*x+y*y+z*z);return n<1e-4?new Vec3(0,0,0):new Vec3(x/n,y/n,z/n);}
}''',
    "com/mojang/blaze3d/vertex/VertexConsumer.java": r'''package com.mojang.blaze3d.vertex;
import org.joml.Matrix4f;
public interface VertexConsumer {
    VertexConsumer vertex(Matrix4f pose,float x,float y,float z);
    VertexConsumer color(int r,int g,int b,int a);
    void endVertex();
}''',
}

JAVA = r'''
package com.yourname.radaraddon.client.vapor;
import java.util.*;
import java.io.*;
import java.nio.file.*;
import org.joml.Matrix4f;
import net.minecraft.world.phys.Vec3;
import com.mojang.blaze3d.vertex.VertexConsumer;

public final class VaporCloudMeshProbe {
    private static final double[] IDENTITY={0,0,0,1,0,0,0,1,0,0,0,1};
    private static final List<Map<String,Object>> checks=new ArrayList<>(),records=new ArrayList<>();
    private static final List<Map<String,Object>> costs=new ArrayList<>();
    private static volatile double consumed;
    private static int defaultBudget=20000;
    private static Path folder;
    private static Map<String,Object> map(Object... values){Map<String,Object> m=new LinkedHashMap<>();for(int i=0;i<values.length;i+=2)m.put((String)values[i],values[i+1]);return m;}
    private static String json(Object value){
        if(value==null)return "null";
        if(value instanceof String s)return "\""+s.replace("\\","\\\\").replace("\"","\\\"")+"\"";
        if(value instanceof Map<?,?> m){List<String> e=new ArrayList<>();for(var x:m.entrySet())e.add(json(x.getKey())+":"+json(x.getValue()));return "{"+String.join(",",e)+"}";}
        if(value instanceof Iterable<?> a){List<String> e=new ArrayList<>();for(Object x:a)e.add(json(x));return "["+String.join(",",e)+"]";}
        return value.toString();
    }
    private static void check(String name,boolean pass,Object detail){checks.add(map("name",name,"pass",pass,"detail",detail));}
    private static VaporWing wing(){
        VaporWing w=new VaporWing(16);
        for(int side=0;side<2;side++)for(int i=0;i<8;i++)w.set(side*8+i,(side==0?-1:1)*(1.5+i),.5,4-.30*i,-3+.12*i,0,side);
        return w;
    }
    private static VaporCloudState cloud(double strength,double shownTick){
        VaporCloudField field=VaporCloudField.build(wing(),strength);
        VaporField physical=new VaporField(1,1,1,0,0,0,1,new float[1],0,0,60,0);
        VaporAeroResult result=new VaporAeroResult(physical,new VaporMesh[0],new double[]{1,0,0},new double[]{0,1,0},new double[]{0,0,1},0,1,1,field);
        VaporCloudState state=new VaporCloudState();state.accept(result,shownTick-4);return state;
    }
    private static Vec3 point(double[] frame,Vec3 p){return new Vec3(frame[0]+frame[3]*p.x+frame[6]*p.y+frame[9]*p.z,frame[1]+frame[4]*p.x+frame[7]*p.y+frame[10]*p.z,frame[2]+frame[5]*p.x+frame[8]*p.y+frame[11]*p.z);}
    private static Vec3 dir(double[] frame,Vec3 p){return new Vec3(frame[3]*p.x+frame[6]*p.y+frame[9]*p.z,frame[4]*p.x+frame[7]*p.y+frame[10]*p.z,frame[5]*p.x+frame[8]*p.y+frame[11]*p.z);}
    private static Vec3[] camera(double yaw,double elevation,double distance,boolean inside){
        double y=Math.toRadians(yaw),e=Math.toRadians(elevation);
        Vec3 cam=inside?new Vec3(-1,.65,0):new Vec3(-1+Math.cos(y)*Math.cos(e)*distance,1+Math.sin(e)*distance,Math.sin(y)*Math.cos(e)*distance);
        Vec3 forward=inside?new Vec3(-1,0,0):new Vec3(-1-cam.x,1-cam.y,-cam.z).normalize();
        Vec3 right=forward.cross(new Vec3(0,1,0)).normalize(),up=right.cross(forward).normalize();
        return new Vec3[]{cam,right,up};
    }
    private static Capture draw(double strength,double shown,double yaw,double elevation,double distance,boolean inside,double[] frame,int budget){
        return drawState(cloud(strength,shown),shown,yaw,elevation,distance,inside,frame,budget);
    }
    private static Capture drawState(VaporCloudState state,double shown,double yaw,double elevation,double distance,boolean inside,double[] frame,int budget){
        return drawState(state,shown,yaw,elevation,distance,inside,frame,budget,1f);
    }
    private static Capture drawState(VaporCloudState state,double shown,double yaw,double elevation,double distance,boolean inside,double[] frame,int budget,float opacity){
        Vec3[] c=camera(yaw,elevation,distance,inside);c[0]=point(frame,c[0]);c[1]=dir(frame,c[1]).normalize();c[2]=dir(frame,c[2]).normalize();
        Recorder out=new Recorder();int triangles=VaporCloudMesh.draw(out,new Matrix4f(),c[0],c[1],c[2],frame,state,shown,opacity,1f,budget);
        return new Capture(out.vertices,c,triangles);
    }
    private static void record(String name,double strength,double shown,double yaw,double elevation,double distance,boolean inside,double[] frame,int budget)throws Exception{
        Capture c=draw(strength,shown,yaw,elevation,distance,inside,frame,budget);
        String file=name+".bin";
        try(DataOutputStream out=new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(folder.resolve(file))))){
            out.writeInt(c.vertices.size());for(Vec3 v:c.camera){out.writeDouble(v.x);out.writeDouble(v.y);out.writeDouble(v.z);}
            for(float[] v:c.vertices)for(float value:v)out.writeFloat(value);
        }
        boolean finite=true,bounded=true;double previous=-Double.MAX_VALUE,maxOrderError=0;
        Vec3 back=c.camera[1].cross(c.camera[2]);
        for(int i=0;i<c.vertices.size();i++){
            float[] v=c.vertices.get(i);for(float value:v)finite&=Float.isFinite(value);
            for(int j=3;j<7;j++)bounded&=v[j]>=0&&v[j]<=255;
            if(i%3==0){double d=0;for(int j=0;j<3;j++){float[] p=c.vertices.get(i+j);d+=(p[0]*back.x+p[1]*back.y+p[2]*back.z)/3;}
                maxOrderError=Math.max(maxOrderError,previous-d);previous=d;}
        }
        Map<String,Object> r=map("name",name,"file",file,"strength",strength,"shown_tick",shown,"vertices",c.vertices.size(),"triangles",c.triangles,"budget",budget,
            "finite",finite,"bounded_rgba",bounded,"maximum_back_to_front_order_error",maxOrderError,"inside",inside,"distance",distance);
        records.add(r);check("mesh_"+name,finite&&bounded&&c.vertices.size()==c.triangles*3&&c.triangles<=budget&&c.triangles<=VaporCloudMesh.MAX_TRIANGLES&&maxOrderError<2e-5,r);
    }
    private static double difference(Capture a,Capture b){
        if(a.vertices.size()!=b.vertices.size())return 1e30;double m=0;for(int i=0;i<a.vertices.size();i++)for(int j=0;j<7;j++)m=Math.max(m,Math.abs(a.vertices.get(i)[j]-b.vertices.get(i)[j]));return m;
    }
    private static void materials(){
        boolean finite=true,bounded=true;double maxPeriod=0,maxSpatialPeriod=0;
        for(int i=0;i<100;i++){
            double x=-37+i*.713,y=.3+i*.127,z=-41+i*.271,t=17+i*.037;
            double n=VaporCloudMaterial.noise(x,y,z),s=VaporCloudMaterial.noise(x+32,y-64,z+96);
            maxSpatialPeriod=Math.max(maxSpatialPeriod,Math.abs(n-s));
            float d=VaporCloudMaterial.density(.6f,x,y,z,7,VaporCloudMaterial.phase(t));
            float p=VaporCloudMaterial.density(.6f,x,y,z,7,VaporCloudMaterial.phase(t+VaporCloudMaterial.PERIOD_TICKS));
            finite&=Double.isFinite(n)&&Float.isFinite(d);bounded&=n>=0&&n<=1&&d>=0&&d<=.6f;maxPeriod=Math.max(maxPeriod,Math.abs(d-p));
        }
        check("material_finite_within_envelope",finite&&bounded,"100 varied material samples");
        check("material_true_time_period",maxPeriod<1e-6,maxPeriod);check("material_spatial_tile_continuity",maxSpatialPeriod<1e-10,maxSpatialPeriod);
        double eps=1e-4,x=-1.231,y=.712,z=2.815;
        float left=VaporCloudMaterial.density(.6f,x,y,z,7,VaporCloudMaterial.phase(VaporCloudMaterial.PERIOD_TICKS-eps));
        float right=VaporCloudMaterial.density(.6f,x,y,z,7,VaporCloudMaterial.phase(VaporCloudMaterial.PERIOD_TICKS+eps));
        check("material_wrap_no_jump",Math.abs(left-right)<1e-4,map("before",left,"after",right,"delta",Math.abs(left-right)));
        for(long base:new long[]{1000L,1L<<24,1L<<32})for(int fps:new int[]{60,144}){
            Set<Double> phases=new HashSet<>();Set<Float> density=new HashSet<>();double last=-1,maxStep=0;int repeats=0;
            for(int frame=0;frame<=fps;frame++){
                double tick=base+frame*20.0/fps,phase=VaporCloudMaterial.phase(tick);phases.add(phase);
                float d=VaporCloudMaterial.density(.6f,x,y,z,7,phase);density.add(d);
                if(frame>0){if(d==last)repeats++;maxStep=Math.max(maxStep,Math.abs(d-last));}last=d;
            }
            check("material_partial_tick_"+base+"_"+fps,phases.size()==fps+1&&density.size()>fps*.9&&repeats==0,map("phase_values",phases.size(),"density_values",density.size(),"frozen_intervals",repeats,"max_density_step",maxStep));
        }
    }
    private static void cpuBench(){
        VaporCloudState state=cloud(1,10000);Vec3[] c=camera(140,22,34,false);Matrix4f pose=new Matrix4f();CostConsumer out=new CostConsumer();
        // One shared warmup before the ordered cases prevents the first small-budget
        // case from measuring C1/C2 compilation while later cases measure hot code.
        for(int warm=0;warm<1500;warm++){
            out.sum=0;VaporCloudMesh.draw(out,pose,c[0],c[1],c[2],IDENTITY,state,10000+warm/3.0,1,1,20000);consumed=out.sum;
        }
        for(int budget:new int[]{5000,20000})for(int aircraft:new int[]{1,4}){
            for(int warm=0;warm<200;warm++){
                out.sum=0;for(int n=0;n<aircraft;n++)VaporCloudMesh.draw(out,pose,c[0],c[1],c[2],IDENTITY,state,10000+warm/3.0,1,1,budget);
                consumed=out.sum;
            }
            double[] milliseconds=new double[100];int triangles=0;
            for(int sample=0;sample<milliseconds.length;sample++){
                out.sum=0;long start=System.nanoTime();int emitted=0;
                for(int n=0;n<aircraft;n++)emitted+=VaporCloudMesh.draw(out,pose,c[0],c[1],c[2],IDENTITY,state,10000+sample/3.0,1,1,budget);
                milliseconds[sample]=(System.nanoTime()-start)/1e6;triangles=emitted;consumed=out.sum;
            }
            Arrays.sort(milliseconds);double sum=0;for(double t:milliseconds)sum+=t;
            costs.add(map("aircraft",aircraft,"per_aircraft_budget",budget,"shared_warmup_draws",1500,"warmup_iterations",200,"measured_iterations",100,
                "median_ms",milliseconds[50],"p95_ms",milliseconds[94],"maximum_ms",milliseconds[99],"mean_ms",sum/100,"last_triangles",triangles,
                "scope","Actual Java mesh plus checksum VertexConsumer; no recording allocation, upload, GPU, Forge, VS or game frame time."));
        }
    }
    public static void main(String[] args)throws Exception{
        folder=Path.of(args[0]);Files.createDirectories(folder);int frames=Integer.parseInt(args[1]);defaultBudget=Integer.parseInt(args[2]);materials();double tick=10000;
        String[] names={"rear-quarter","side","front-quarter","high"};double[] yaw={140,90,35,140},elevation={22,10,22,65};
        for(int i=0;i<names.length;i++)for(double strength:new double[]{.25,.6,1})record(names[i]+"-s"+strength,strength,tick,yaw[i],elevation[i],34,false,IDENTITY,defaultBudget);
        record("inside",1,tick,140,22,0,true,IDENTITY,defaultBudget);
        record("close",1,tick,140,22,4,false,IDENTITY,defaultBudget);
        record("zero",0,tick,140,22,34,false,IDENTITY,defaultBudget);
        for(int budget:new int[]{128,256,1000,5000,20000,60000})record("budget-"+budget,1,tick,140,22,34,false,IDENTITY,budget);
        for(int frame=0;frame<frames;frame++)record(String.format(Locale.ROOT,"sequence-%03d",frame),1,tick+frame/3.0,140,22,34,false,IDENTITY,defaultBudget);
        for(int frame=0;frame<frames;frame++)record(String.format(Locale.ROOT,"orbit-%03d",frame),1,tick,40+frame*.25,22,34,false,IDENTITY,defaultBudget);
        for(int frame=0;frame<9;frame++)record(String.format(Locale.ROOT,"wrap-%02d",frame),1,VaporCloudMaterial.PERIOD_TICKS+(frame-4)/3.0,140,22,34,false,IDENTITY,defaultBudget);
        Capture exact=draw(1,tick,140,22,34,false,IDENTITY,defaultBudget),repeat=draw(1,tick,140,22,34,false,IDENTITY,defaultBudget);
        check("paused_mesh_exact",difference(exact,repeat)==0,difference(exact,repeat));
        Capture periodic=draw(1,tick+VaporCloudMaterial.PERIOD_TICKS,140,22,34,false,IDENTITY,defaultBudget);
        check("mesh_true_time_period",difference(exact,periodic)==0,difference(exact,periodic));
        double[] translated=IDENTITY.clone();translated[0]=28_000_000;translated[1]=256;translated[2]=-28_000_000;
        Capture large=draw(1,tick,140,22,34,false,translated,defaultBudget);
        check("camera_relative_large_world",difference(exact,large)<2e-5,difference(exact,large));
        record("large-world",1,tick,140,22,34,false,translated,defaultBudget);
        double angle=.7,cs=Math.cos(angle),sn=Math.sin(angle);double[] rotated={12,4,-17,cs,0,-sn,0,1,0,sn,0,cs};
        record("rotated-aircraft",1,tick,140,22,34,false,rotated,defaultBudget);
        for(double scale:new double[]{.5,2}){
            double[] scaled=IDENTITY.clone();scaled[3]=scale;scaled[7]=scale;scaled[11]=scale;
            record("scale-"+scale,1,tick,140,22,34,false,scaled,defaultBudget);
            // A scaled cloud has a longer optical path and legitimately retains more tiny-alpha cells. Normalize opacity
            // only for this geometry comparison, so both clouds have the same optical depth and transparent-cell culling.
            Capture changed=drawState(cloud(1,tick),tick,140,22,34,false,scaled,defaultBudget,(float)(1/scale));double error=0;
            if(changed.vertices.size()!=exact.vertices.size())error=1e30;
            else for(int i=0;i<exact.vertices.size();i++)for(int c=0;c<3;c++)error=Math.max(error,Math.abs(changed.vertices.get(i)[c]/scale-exact.vertices.get(i)[c]));
            check("scaled_frame_geometry_"+scale,error<2e-5,error);
        }
        Recorder tinted=new Recorder();Vec3[] c=camera(140,22,34,false);
        int tintedTriangles=VaporCloudMesh.draw(tinted,new Matrix4f(),c[0],c[1],c[2],IDENTITY,cloud(1,tick),tick,1,1,defaultBudget,.84f,.91f);
        boolean tintOk=tintedTriangles==exact.triangles&&tinted.vertices.size()==exact.vertices.size();
        if(tintOk)for(int i=0;i<tinted.vertices.size();i++){
            float[] v=tinted.vertices.get(i),v0=exact.vertices.get(i);tintOk&=v[6]==v0[6]&&v[3]<=v[4]&&v[4]<=v[5]&&v[3]<=v0[3]&&v[4]<=v0[4];
        }
        check("pack_tint_preserves_geometry_alpha",tintOk,tintedTriangles);
        cpuBench();
        long failed=checks.stream().filter(m->!(Boolean)m.get("pass")).count();
        Files.writeString(folder.resolve("fixture.json"),json(map("records",records,"checks",checks,"cpu_mesh_cost",costs,"java_version",System.getProperty("java.version"),"passed",checks.size()-failed,"failed",failed,"pass",failed==0))+"\n");
    }
    private static final class Recorder implements VertexConsumer {
        final List<float[]> vertices=new ArrayList<>();float[] v=new float[7];
        public VertexConsumer vertex(Matrix4f ignored,float x,float y,float z){v[0]=x;v[1]=y;v[2]=z;return this;}
        public VertexConsumer color(int r,int g,int b,int a){v[3]=r;v[4]=g;v[5]=b;v[6]=a;return this;}
        public void endVertex(){vertices.add(v);v=new float[7];}
    }
    private static final class Capture {
        final List<float[]> vertices;final Vec3[] camera;final int triangles;
        Capture(List<float[]> v,Vec3[] c,int t){vertices=v;camera=c;triangles=t;}
    }
    private static final class CostConsumer implements VertexConsumer {
        double sum;
        public VertexConsumer vertex(Matrix4f ignored,float x,float y,float z){sum+=x+y+z;return this;}
        public VertexConsumer color(int r,int g,int b,int a){sum+=r+g+b+a;return this;}
        public void endVertex(){}
    }
}
'''

VERTEX = """#version 150
in vec3 Position;in vec4 Color;
uniform mat4 ProjMat, ViewRotation;
out vec4 color;
void main(){color=Color;gl_Position=ProjMat*ViewRotation*vec4(Position,1.0);}
"""
FRAGMENT = """#version 150
in vec4 color;out vec4 fragColor;
void main(){fragColor=color;}
"""


def export(root, folder, frames, budget):
    hashes = {}
    with tempfile.TemporaryDirectory(prefix="vapor-cloud-mesh-") as directory:
        scratch = Path(directory)
        for name in PRODUCTION:
            target = scratch / PACKAGE / (name + ".java")
            target.parent.mkdir(parents=True, exist_ok=True)
            content = (root / SOURCE / (name + ".java")).read_bytes()
            target.write_bytes(content)
            hashes[SOURCE + name + ".java"] = hashlib.sha256(content).hexdigest()
        for path, source in STUBS.items():
            target = scratch / path
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_text(source + "\n")
        (scratch / PACKAGE / "VaporCloudMeshProbe.java").write_text(JAVA)
        jvm = ["java", "-XX:ActiveProcessorCount=2", "-Xmx512m"]
        command = jvm + ["-m", "jdk.compiler/com.sun.tools.javac.Main", "-source", "17", "-target", "17", "-Xlint:-options", "-d", str(scratch / "classes")]
        command.extend(str(path) for path in sorted(scratch.rglob("*.java")))
        compiled = subprocess.run(command, text=True, capture_output=True)
        if compiled.returncode:
            raise RuntimeError(compiled.stderr)
        result = subprocess.run(jvm + ["-cp", str(scratch / "classes"), PACKAGE.replace("/", ".") + ".VaporCloudMeshProbe", str(folder), str(frames), str(budget)], text=True, capture_output=True)
        if result.returncode:
            raise RuntimeError(result.stdout + result.stderr)
    fixture = json.loads((folder / "fixture.json").read_text())
    fixture["source_sha256"] = hashes
    return fixture


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=ROOT)
    parser.add_argument("--out", type=Path, required=True)
    parser.add_argument("--frames", type=int, default=24)
    parser.add_argument("--width", type=int, default=384)
    parser.add_argument("--height", type=int, default=256)
    parser.add_argument("--budget", type=int, default=20000, help="Production cloud default is 240000 / 12 = 20000 triangles per aircraft")
    parser.add_argument("--keep-vertices", action="store_true")
    args = parser.parse_args()
    root, out = args.root.resolve(), args.out.resolve()
    out.mkdir(parents=True, exist_ok=True)
    fixture = export(root, out / "fixture", args.frames, args.budget)
    gl = MeshGL()
    program = gl.program(VERTEX, FRAGMENT, "continuous cloud geometry RGBA transfer fixture")
    projection = perspective(near=.05, far=300, aspect=args.width / args.height, fov=50)
    records, snapshots, images = [], {}, {}
    occlusion = None
    for record in fixture["records"]:
        path = out / "fixture" / record["file"]
        with path.open("rb") as handle:
            count = struct.unpack(">i", handle.read(4))[0]
            camera = np.frombuffer(handle.read(72), dtype=">f8").reshape(3, 3)
            vertices = np.frombuffer(handle.read(), dtype=">f4").astype(np.float32).reshape(count, 7)
        vertices[:, 3:] /= 255.0
        rotation = np.eye(4)
        rotation[:3, :3] = [camera[1], camera[2], np.cross(camera[1], camera[2])]
        uniforms = {"ProjMat": projection, "ViewRotation": rotation}
        rendered = gl.mesh(program, vertices, [("Position", 3, 0), ("Color", 4, 3)], args.width, args.height, uniforms=uniforms, blend=True)
        if occlusion is None and record["strength"] == 1:
            covered = gl.mesh(program, vertices, [("Position", 3, 0), ("Color", 4, 3)], args.width, args.height, uniforms=uniforms, blend=True,
                              depth=np.full((args.height, args.width), depth_for(2, .05, 300), np.float32))
            occlusion = {"near_occluder_distance": 2, "hidden_max_absolute_rgba": float(np.max(np.abs(covered))), "pass": bool(np.max(np.abs(covered)) == 0)}
        name = record["name"]
        entry = {**record, **metrics(rendered), "rgba_sha256": hashlib.sha256(rendered.tobytes()).hexdigest()}
        records.append(entry)
        images[name] = rendered
        if not name.startswith(("sequence", "orbit", "wrap")):
            snapshots[name] = preview(rendered)
            snapshots[name].save(out / (name + ".png"))
        if not args.keep_vertices:
            path.unlink()
    checks = list(fixture["checks"])
    temporal = {}
    for prefix in ("sequence", "orbit", "wrap"):
        data = np.stack([image for name, image in images.items() if name.startswith(prefix)])
        delta = np.abs(np.diff(data[..., 3], axis=0))
        per_frame_max = delta.max(axis=(1, 2))
        temporal[prefix] = {"samples": len(data), "alpha_step_max": float(delta.max()), "alpha_step_p95": float(np.quantile(delta, .95)), "mean_alpha_step": float(delta.mean()),
                            "per_frame_alpha_step_max": per_frame_max.tolist(), "median_frame_alpha_step_max": float(np.median(per_frame_max))}
        animation = [preview(image) for image in data]
        animation[0].save(out / (prefix + ".webp"), save_all=True, append_images=animation[1:], duration=17, loop=0, lossless=True)
        checks.append({"name": prefix + "_finite_render", "pass": bool(np.isfinite(data).all()), "detail": temporal[prefix]})
        if prefix == "orbit":
            limit = max(.06, float(np.median(per_frame_max)) * 5)
            checks.append({"name": "small_camera_rotation_no_lattice_pop", "pass": float(per_frame_max.max()) <= limit,
                           "detail": {"yaw_step_degrees": .25, "max_alpha_step": float(per_frame_max.max()), "maximum_permitted_isolated_step": limit,
                                      "reason": "Fixed cloud/time; a small uniform camera motion must not create one abrupt resampling jump."}})
    checks.append({"name": "depth_occludes_volume", "pass": occlusion["pass"], "detail": occlusion})
    checks.append({"name": "zero_cloud_clear", "pass": bool(np.max(np.abs(images["zero"])) == 0), "detail": float(np.max(np.abs(images["zero"])))})
    for name in ("inside", "close", "rear-quarter-s1.0", "side-s1.0", "front-quarter-s1.0", "high-s1.0"):
        entry = next(record for record in records if record["name"] == name)
        checks.append({"name": "visible_" + name, "pass": bool(entry["finite"] and entry["visible_pixels"] > 0), "detail": entry["visible_pixels"]})
    # Same camera and cloud transformed together: silhouette and alpha must stay the same.
    reference = images["rear-quarter-s1.0"]
    for name in ("large-world", "rotated-aircraft"):
        alpha_error = float(np.max(np.abs(images[name][..., 3] - reference[..., 3])))
        checks.append({"name": "transform_alpha_" + name, "pass": alpha_error < .005, "detail": alpha_error})
    sheet = Image.new("RGB", (args.width * 4, (args.height + 26) * 3), "#101820")
    painter = ImageDraw.Draw(sheet)
    for row, strength in enumerate((.25, .6, 1.0)):
        for col, name in enumerate(("rear-quarter", "side", "front-quarter", "high")):
            label = name + "-s" + str(strength)
            x, y = col * args.width, row * (args.height + 26)
            painter.text((x + 8, y + 6), label, fill="white")
            sheet.paste(snapshots[label], (x, y + 26))
    sheet.save(out / "candidate-contact.png")
    failed = [check for check in checks if not check["pass"]]
    report = {"renderer": gl.renderer, "gl_version": gl.version, "size": [args.width, args.height], "records": records, "temporal": temporal,
              "cpu_mesh_cost": fixture["cpu_mesh_cost"], "java_version": fixture["java_version"],
              "checks": checks, "passed": len(checks) - len(failed), "failed": len(failed), "pass": not failed,
              "source_sha256": fixture["source_sha256"],
              "tool_sha256": hashlib.sha256(Path(__file__).read_bytes()).hexdigest(),
              "scope": "Complete production pure-Java cloud classes plus actual VertexConsumer mesh; real Mesa GL rasterization with simple RGBA shader.",
              "not_verified": ["Forge/Minecraft full build", "Minecraft render dispatch and GL state restore", "Oculus/BSL shading, bloom and transparency", "User aircraft/world geometry", "Hardware FPS and CPU/GPU game frame times", "Nonidentity Minecraft pose matrices"]}
    (out / "mesh-report.json").write_text(json.dumps(report, indent=2, allow_nan=False) + "\n")
    print(json.dumps({"report": str(out / "mesh-report.json"), "pass": report["pass"], "passed": report["passed"], "failed": report["failed"], "failures": failed, "temporal": temporal}, indent=2))
    return 0 if report["pass"] else 1


if __name__ == "__main__":
    raise SystemExit(main())
