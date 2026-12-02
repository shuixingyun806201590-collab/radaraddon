#!/usr/bin/env python3
"""Render actual Java puffs/emission geometry through an EGL/Mesa raster fixture.

The production aero model, emission method, particle life and billboard geometry
run unchanged. The fixture supplies one explicit wing, aircraft pose, light and
camera. Its simple RGBA transfer shader is not Minecraft/Oculus/BSL lighting.
"""
from pathlib import Path
import argparse
from collections import deque
import hashlib
import importlib.util
import json
import re
import shutil
import struct
import subprocess
import tempfile

import numpy as np
from PIL import Image, ImageDraw

from gl_mesh import MeshGL, perspective, depth_for

ROOT = Path(__file__).resolve().parents[3]
PACKAGE = "com/yourname/radaraddon/client/vapor"
SOURCE = "src/main/java/" + PACKAGE + "/"
PRODUCTION = ["VaporPuffs", "VaporAero", "VaporAeroJob", "VaporAeroResult", "VaporField", "VaporWing", "VaporMesh", "VaporTets"]
REFERENCE = "43292f226968c7e1a8085063f03af41c365a267d"


def method(source, name):
    match = re.search(r"(?:private\s+|public\s+)?static\s+(?:void|double|int|VaporAeroResult)\s+" + re.escape(name) + r"\s*\(", source)
    if not match:
        raise ValueError("Missing production method: " + name)
    opening = source.index("{", match.start())
    end, depth = opening + 1, 1
    while depth:
        depth += (source[end] == "{") - (source[end] == "}")
        end += 1
    return source[match.start():end]


JAVA = r'''
package com.yourname.radaraddon.client.vapor;
import java.util.*;
import java.io.*;
import java.nio.file.*;
import org.joml.Matrix4f;
import net.minecraft.world.phys.Vec3;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.yourname.radaraddon.client.ImmediateMeshGuard;

public final class VaporVisualFixture {
    @@CONSTANTS@@
    @@METHODS@@
    private static float light(VaporAircraft a,float partial){return 1f;}
    private static final double[] IDENTITY={0,0,0,1,0,0,0,1,0,0,0,1};
    private static final List<Map<String,Object>> records=new ArrayList<>();
    private static Path folder;
    private static Map<String,Object> map(Object... values){Map<String,Object> m=new LinkedHashMap<>();for(int i=0;i<values.length;i+=2)m.put((String)values[i],values[i+1]);return m;}
    private static String json(Object value){
        if(value==null)return "null";
        if(value instanceof String s)return "\""+s.replace("\\","\\\\").replace("\"","\\\"")+"\"";
        if(value instanceof Map<?,?> m){List<String> e=new ArrayList<>();for(var x:m.entrySet())e.add(json(x.getKey())+":"+json(x.getValue()));return "{"+String.join(",",e)+"}";}
        if(value instanceof Iterable<?> a){List<String> e=new ArrayList<>();for(Object x:a)e.add(json(x));return "["+String.join(",",e)+"]";}
        return value.toString();
    }
    private static void floats(String name,float[] data)throws Exception{
        try(DataOutputStream out=new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(folder.resolve(name))))){for(float value:data)out.writeFloat(value);}
    }
    private static double[] unit(double[] p){double n=Math.sqrt(p[0]*p[0]+p[1]*p[1]+p[2]*p[2]);return new double[]{p[0]/n,p[1]/n,p[2]/n};}
    private static double[] cross(double[] a,double[] b){return new double[]{a[1]*b[2]-a[2]*b[1],a[2]*b[0]-a[0]*b[2],a[0]*b[1]-a[1]*b[0]};}
    private static void capture(String name,double yaw,double elevation,double shown,boolean pack)throws Exception{
        double y=Math.toRadians(yaw),e=Math.toRadians(elevation),distance=34;
        double[] cam={-1+Math.cos(y)*Math.cos(e)*distance,1+Math.sin(e)*distance,Math.sin(y)*Math.cos(e)*distance};
        double[] forward=unit(new double[]{-1-cam[0],1-cam[1],-cam[2]});
        double[] right=unit(cross(forward,new double[]{0,1,0})),up=unit(cross(right,forward));
        ImmediateMeshGuard.last=new BufferBuilder();
        VaporPuffs.frame(0,IDENTITY);
        VaporPuffs.draw(new Matrix4f(),new Vec3(cam[0],cam[1],cam[2]),new Vec3(right[0],right[1],right[2]),new Vec3(up[0],up[1],up[2]),shown,pack,1f);
        List<float[]> vertices=ImmediateMeshGuard.last.vertices;
        String file=name+(pack?"-fan":"-texture")+".bin";
        try(DataOutputStream out=new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(folder.resolve(file))))){
            out.writeInt(vertices.size());for(double v:cam)out.writeDouble(v);for(double v:right)out.writeDouble(v);for(double v:up)out.writeDouble(v);
            for(float[] vertex:vertices)for(float v:vertex)out.writeFloat(v);
        }
        records.add(map("name",name,"file",file,"pack_geometry",pack,"vertices",vertices.size(),"drawn_puffs",VaporPuffs.drawn,"riding_puffs",VaporPuffs.drawnRiding,"shown_tick",shown));
    }
    public static void main(String[] args)throws Exception{
        folder=Path.of(args[0]);Files.createDirectories(folder);int frames=Integer.parseInt(args[1]);
        VaporWing wing=new VaporWing(16);List<Map<String,Object>> strips=new ArrayList<>();
        for(int side=0;side<2;side++)for(int i=0;i<8;i++){
            int index=side*8+i;double z=(side==0?-1:1)*(1.5+i),le=4-.30*i,te=-3+.12*i;
            wing.set(index,z,.5,le,te,0,side);strips.add(map("z",z,"halfWidth",.5,"leading",le,"trailing",te,"top",0,"side",side));
        }
        VaporAeroResult result=new VaporAeroJob(wing,60,4,new double[]{1,0,0},new double[]{0,1,0},new double[]{0,0,1},1,1).call();
        VaporField field=result.field;
        floats("field-density.f32",field.density);floats("emit-points.f32",result.emitPoints);floats("emit-cumulative.f32",result.emitCumulative);
        VaporAircraft aircraft=new VaporAircraft();aircraft.aero=result;aircraft.vis=1;aircraft.seed=7;aircraft.slot=0;aircraft.nose=1;aircraft.prevFrameOk=true;
        aircraft.main=new VaporPart();aircraft.main.key=1;aircraft.main.scan=new WingScanEntry();aircraft.main.scan.version=1;aircraft.main.frameOk=true;
        System.arraycopy(IDENTITY,0,aircraft.main.frame,0,12);System.arraycopy(IDENTITY,0,aircraft.prevFrame,0,12);
        VaporPuffs.clear();VaporPuffs.clearFrames();long tick=10000;
        for(int i=0;i<40;i++){tick++;VaporPuffs.prune(tick-1);puffs(aircraft,tick);}
        double first=tick-1;
        String[] names={"rear-quarter","side","front-quarter","high"};double[] yaw={140,90,35,140},elevation={22,10,22,65};
        for(int i=0;i<names.length;i++)for(boolean pack:new boolean[]{false,true})capture(names[i],yaw[i],elevation[i],first,pack);
        for(int i=0;i<frames;i++){
            double shown=first+i/3.0;long wanted=(long)Math.floor(shown)+1;
            while(tick<wanted){tick++;VaporPuffs.prune(tick-1);puffs(aircraft,tick);}
            for(boolean pack:new boolean[]{false,true})capture(String.format(Locale.ROOT,"sequence-%03d",i),140,22,shown,pack);
        }
        Map<String,Object> metadata=map("producer","unchanged VaporAeroJob plus extracted VaporClient emission plus unchanged VaporPuffs draw","endianness","big",
            "wing_strips",strips,"speed",60,"load",4,"visibility",1,"light",1,"seed",7,"sequence_fps",60,"records",records,
            "field",map("nx",field.nx,"ny",field.ny,"nz",field.nz,"ox",field.ox,"oy",field.oy,"oz",field.oz,"h",field.h,"total",field.total(),"maxCooling",field.maxCooling),
            "emission",map("count",result.emitCumulative.length,"spacing",result.emitSpacing,"strength",result.strength,"yMin",result.emitYMin,"yMax",result.emitYMax));
        Files.writeString(folder.resolve("fixture.json"),json(metadata)+"\n");
    }
}
final class VaporAircraft {VaporAeroResult aero;VaporPart main;double vis;float seed;int slot,nose;boolean prevFrameOk;double[] prevFrame=new double[12],chord={1,0,0},span={0,0,1};}
final class WingScanEntry {int version;}
final class VaporPart {long key;WingScanEntry scan;boolean frameOk;double[] frame=new double[12];@@APPLY@@}
'''

VERTEX = """#version 150
in vec3 Position;in vec2 UV;in vec4 Color;
uniform mat4 ProjMat, ViewRotation;
out vec2 uv;out vec4 color;
void main(){uv=UV;color=Color;gl_Position=ProjMat*ViewRotation*vec4(Position,1.0);}
"""
FRAGMENT = """#version 150
uniform sampler2D Puff;uniform int Textured;
in vec2 uv;in vec4 color;out vec4 fragColor;
void main(){fragColor=color*(Textured!=0?texture(Puff,uv):vec4(1.0));}
"""


def export(root, folder, frames):
    spec = importlib.util.spec_from_file_location("vapor_animation_fixture", Path(__file__).resolve().parents[1] / "vapor_animation_regression/run.py")
    previous = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(previous)
    client = (root / SOURCE / "VaporClient.java").read_text()
    methods = "\n".join(method(client, name) for name in ("puffs", "patch", "hash", "pick", "current"))
    constants = "\n".join(re.search(r"static final (?:int|double) " + name + r"\s*=\s*[^;]+;", client).group(0) for name in ("PUFFS_PER_TICK", "PUFF_RATE", "WAKE", "RIDE_DRIFT"))
    java = JAVA.replace("@@METHODS@@", methods).replace("@@CONSTANTS@@", constants).replace("@@APPLY@@", method((root / SOURCE / "VaporPart.java").read_text(), "apply"))
    with tempfile.TemporaryDirectory(prefix="vapor-visual-java-") as directory:
        scratch = Path(directory)
        for name in PRODUCTION:
            target = scratch / PACKAGE / (name + ".java")
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_bytes((root / SOURCE / (name + ".java")).read_bytes())
        for path, source in previous.STUBS.items():
            target = scratch / path
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_text(source + "\n")
        (scratch / PACKAGE / "VaporVisualFixture.java").write_text(java)
        jvm = ["java", "-XX:ActiveProcessorCount=2", "-Xmx512m"]
        command = jvm + ["-m", "jdk.compiler/com.sun.tools.javac.Main", "-source", "17", "-target", "17", "-Xlint:-options", "-d", str(scratch / "classes")]
        command.extend(str(path) for path in sorted(scratch.rglob("*.java")))
        compiled = subprocess.run(command, text=True, capture_output=True)
        if compiled.returncode:
            raise RuntimeError(compiled.stderr)
        result = subprocess.run(jvm + ["-cp", str(scratch / "classes"), PACKAGE.replace("/", ".") + ".VaporVisualFixture", str(folder), str(frames)], text=True, capture_output=True)
        if result.returncode:
            raise RuntimeError(result.stdout + result.stderr)
    return json.loads((folder / "fixture.json").read_text())


def components(mask):
    mask = mask.copy()
    sizes = []
    height, width = mask.shape
    for y, x in zip(*np.nonzero(mask)):
        if not mask[y, x]:
            continue
        mask[y, x] = False
        queue, size = deque([(y, x)]), 0
        while queue:
            yy, xx = queue.popleft();size += 1
            for dy, dx in ((-1, 0), (1, 0), (0, -1), (0, 1)):
                ny, nx = yy + dy, xx + dx
                if 0 <= ny < height and 0 <= nx < width and mask[ny, nx]:
                    mask[ny, nx] = False;queue.append((ny, nx))
        sizes.append(size)
    return sorted(sizes, reverse=True)


def metrics(image):
    alpha = image[..., 3]
    mask = alpha > .08
    sizes = components(mask)
    gradient = np.r_[np.abs(np.diff(alpha, axis=0)).ravel(), np.abs(np.diff(alpha, axis=1)).ravel()]
    return {"alpha_max": float(alpha.max()), "alpha_sum": float(alpha.sum()), "visible_pixels": int(mask.sum()),
            "components_over_4_pixels": sum(n >= 4 for n in sizes), "largest_component_fraction": float(sizes[0] / sum(sizes)) if sizes else 0,
            "soft_edge_pixels": int(((alpha > .03) & (alpha < .3)).sum()), "spatial_alpha_gradient_p95": float(np.quantile(gradient, .95)),
            "finite": bool(np.isfinite(image).all())}


def preview(image):
    alpha = np.clip(image[..., 3:4], 0, 1)
    background = np.array([.20, .30, .43], dtype=np.float32)
    rgb = np.clip(image[..., :3] + background * (1 - alpha), 0, 1)
    return Image.fromarray((np.flipud(rgb) * 255).astype(np.uint8))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=ROOT)
    parser.add_argument("--out", type=Path, required=True)
    parser.add_argument("--frames", type=int, default=24)
    parser.add_argument("--width", type=int, default=384)
    parser.add_argument("--height", type=int, default=256)
    parser.add_argument("--keep-vertices", action="store_true")
    args = parser.parse_args()
    root, out = args.root.resolve(), args.out.resolve()
    out.mkdir(parents=True, exist_ok=True)
    fixture = export(root, out / "fixture", args.frames)
    gl = MeshGL();program = gl.program(VERTEX, FRAGMENT, "puff geometry RGBA transfer fixture")
    texture_path = root / "src/main/resources/assets/radaraddon/textures/misc/vapor_puff.png"
    texture = gl.texture(np.asarray(Image.open(texture_path).convert("RGBA"), dtype=np.float32) / 255.0, linear=True)
    projection = perspective(near=.05, far=300, aspect=args.width / args.height, fov=50)
    records, snapshots, sequences, samples = [], {}, {False: [], True: []}, []
    occlusion = None
    for record in fixture["records"]:
        path = out / "fixture" / record["file"]
        with path.open("rb") as handle:
            count = struct.unpack(">i", handle.read(4))[0]
            camera = np.frombuffer(handle.read(72), dtype=">f8").reshape(3, 3)
            vertices = np.frombuffer(handle.read(), dtype=">f4").astype(np.float32).reshape(count, 9)
        if not record["pack_geometry"]:
            vertices = vertices.reshape(-1, 4, 9)[:, [0, 1, 2, 0, 2, 3], :].reshape(-1, 9)
        vertices[:, 5:] /= 255.0
        rotation = np.eye(4);rotation[:3, :3] = [camera[1], camera[2], np.cross(camera[1], camera[2])]
        uniforms = {"ProjMat": projection, "ViewRotation": rotation, "Textured": int(not record["pack_geometry"])}
        image = gl.mesh(program, vertices, [("Position", 3, 0), ("UV", 2, 3), ("Color", 4, 5)], args.width, args.height,
                        textures={"Puff": texture}, uniforms=uniforms, blend=True)
        if occlusion is None:
            covered = gl.mesh(program, vertices, [("Position", 3, 0), ("UV", 2, 3), ("Color", 4, 5)], args.width, args.height,
                              textures={"Puff": texture}, uniforms=uniforms, blend=True,
                              depth=np.full((args.height, args.width), depth_for(2, .05, 300), np.float32))
            occlusion = {"near_plane_depth_distance": 2, "max_hidden_pixel": float(np.max(np.abs(covered))), "pass": bool(np.max(np.abs(covered)) == 0)}
        label = record["name"] + ("-fan" if record["pack_geometry"] else "-texture")
        entry = {**record, **metrics(image), "rgba_sha256": hashlib.sha256(image.tobytes()).hexdigest()}
        records.append(entry)
        if record["name"].startswith("sequence"):
            sequences[record["pack_geometry"]].append(image)
            if not record["pack_geometry"]:
                samples.append(preview(image))
        else:
            snapshots[label] = preview(image)
            snapshots[label].save(out / (label + ".png"))
            np.save(out / (label + ".npy"), image)
        if not args.keep_vertices:
            path.unlink()
    temporal = {}
    for pack, images in sequences.items():
        data = np.stack(images)
        delta = np.abs(np.diff(data[..., 3], axis=0))
        temporal["fan" if pack else "texture"] = {"samples": len(images), "fps": 60, "alpha_step_max": float(delta.max()),
            "alpha_step_p95": float(np.quantile(delta, .95)), "mean_alpha_step": float(delta.mean())}
    if samples:
        samples[0].save(out / "baseline-sequence.webp", save_all=True, append_images=samples[1:], duration=17, loop=0, lossless=True)
    sheet = Image.new("RGB", (args.width * 4, (args.height + 26) * 2), "#101820")
    painter = ImageDraw.Draw(sheet)
    for index, (label, image) in enumerate(snapshots.items()):
        row, col = index % 2, index // 2
        x, y = col * args.width, row * (args.height + 26)
        painter.text((x + 8, y + 6), label, fill="white")
        sheet.paste(image, (x, y + 26))
    sheet.save(out / "baseline-contact.png")
    hashes = {SOURCE + name + ".java": hashlib.sha256((root / SOURCE / (name + ".java")).read_bytes()).hexdigest() for name in [*PRODUCTION, "VaporClient", "VaporPart"]}
    hashes[str(texture_path.relative_to(root))] = hashlib.sha256(texture_path.read_bytes()).hexdigest()
    report = {"reference": REFERENCE, "renderer": gl.renderer, "gl_version": gl.version, "size": [args.width, args.height],
        "scope": "Real Java aero/emission/puff vertices rasterized in real Mesa GL using a simple RGBA transfer fixture and the exact production puff PNG.",
        "not_verified": ["Minecraft render dispatch and BufferUploader", "Actual Oculus/BSL entity shading or bloom", "Real player aircraft geometry", "GPU/frame-time performance"],
        "source_sha256": hashes, "records": records, "temporal": temporal, "depth_occlusion": occlusion,
        "fixture": fixture, "pass": all(r["finite"] and r["visible_pixels"] > 0 for r in records) and occlusion["pass"]}
    (out / "baseline-report.json").write_text(json.dumps(report, indent=2, allow_nan=False) + "\n")
    print(json.dumps({"report": str(out / "baseline-report.json"), "pass": report["pass"], "renderer": gl.renderer, "samples": len(records), "temporal": temporal}, indent=2))
    return 0 if report["pass"] else 1


if __name__ == "__main__":
    raise SystemExit(main())
