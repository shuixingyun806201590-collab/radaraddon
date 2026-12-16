#!/usr/bin/env python3
"""Validate the actual CPU footprint against production storm GLSL and the real shape volume."""
import argparse
import ctypes as C
import hashlib
import json
from pathlib import Path
import subprocess
import sys

import numpy as np

ROOT = Path(__file__).resolve().parents[4]
sys.path.insert(0, str(ROOT / "tools/ai/farmesh_cloud_regression"))
sys.path.insert(0, str(ROOT / "tools/ai/cloud60"))
from FormsWind import layer_drift
from gl_harness import GL, read_shader
from storm_footprint_probe import volume_texture


def run(args):
    args.output.mkdir(parents=True, exist_ok=True)
    classes = args.output / "classes"
    classes.mkdir(exist_ok=True)
    base = args.root / "src/main/java/com/yourname/radaraddon"
    production = [base / "weather" / (name + ".java") for name in
                  ("RegionalWeatherField", "WeatherMotion", "WeatherNoise", "WeatherSample")]
    production.append(base / "dhground/client/cloud/CloudShear.java")
    production.append(base / "dhground/client/cloud/StormCloudFootprint.java")
    command = [str(args.javac), "--release", "17", "-encoding", "UTF-8", "-d", str(classes),
               *map(str, production), str(Path(__file__).with_name("FootprintProbe.java"))]
    result = subprocess.run(command, capture_output=True, text=True)
    (args.output / "compile.txt").write_text(result.stdout + result.stderr)
    assert result.returncode == 0, result.stderr
    result = subprocess.run([str(args.javac.with_name("java")), "-cp", str(classes),
                             "com.yourname.radaraddon.dhground.client.cloud.FootprintProbe",
                             str(args.shape), str(args.output)], capture_output=True, text=True)
    (args.output / "run.txt").write_text(result.stdout + result.stderr)
    assert result.returncode == 0, result.stdout + result.stderr
    columns = np.genfromtxt(args.output / "columns.csv", delimiter=",", names=True, dtype=None, encoding="utf-8")
    expected = np.genfromtxt(args.output / "java-density.csv", delimiter=",", names=True)
    shape_bytes = args.shape.read_bytes()
    noise_bytes = args.noise.read_bytes()
    assert hashlib.sha256(shape_bytes).hexdigest() == "af5cd13bf0408f6b8e69f2d849fd9c17ce9ca5be508e2af8c7b2f9de62cfb803"
    assert hashlib.sha256(noise_bytes).hexdigest() == "c5717ef0cba3f171348d3a79659a610ebfd9013163f30815718203434579b32f"
    gl = GL()
    textures = {"Shape": volume_texture(gl, np.frombuffer(shape_bytes, dtype=np.uint8), 128, 0x8058, 0x1401),
                "Noise": volume_texture(gl, np.frombuffer(noise_bytes, dtype="<f4"), 32, 0x881A, 0x1406)}
    folder = args.root / "src/main/resources/assets/radaraddon/shaders/cloud"
    fragment = "#version 330 core\nout vec4 result;\n" + read_shader(folder / "depth.glsl") + read_shader(folder / "volume.glsl") + """
uniform float TestBase;
void main(){
    float y=TestBase+floor(gl_FragCoord.x)*(2800.0/96.0);
    vec3 p=vec3(0.0,y,0.0);vec2 extra;vec4 w=weatherAt(p,extra);
    // A rain deck can exist without thunder. Sample the real sheared storm in isolation.
    result=vec4(stormForm(p,w.z,extra.x,true),w.z,120.0+extra.x*220.0,1.0);
}
"""
    program = gl.program(read_shader(folder / "cumulus.vert"), fragment, "actual storm-only column")
    violations=[];near_boundary=0;false_clear=0;false_occupied=0;gpu_occupied=0;cases=[]
    for row in columns:
        uniforms={"TestBase":float(row["base"]),"SeaLevel":63.,"ImpulseCount":0,"WeatherEvolution":float(row["evolution"]),
                  "WeatherPhase":[row["weatherX"],row["weatherZ"]],"StormWeatherPhase":[row["stormX"],row["stormZ"]],
                  "StormPatchLargePhase":[row["patchLX"],row["patchLZ"]],"StormPatchSmallPhase":[row["patchSX"],row["patchSZ"]],
                  "StormBodyPhase":[row["bodyX"],row["bodyZ"]],"StormDetailPhase":[row["detailX"],row["detailZ"]]}
        uniforms["LayerDrift"] = layer_drift(row["tick"])
        actual=gl.draw(program,97,1,textures,uniforms)[0]
        java=expected[expected["index"]==row["index"]]
        error=float(np.maximum(java["density"]-actual[:,0],actual[:,0]-java["upper"]).max());violations.append(error)
        visible=bool((actual[:,0]>.01).any());cpu=bool(row["below64"])
        gpu_occupied+=int(visible)
        false_clear+=int(visible and not cpu);false_occupied+=int(cpu and not visible)
        near_boundary+=int(np.any(np.abs(actual[:,0]-.01)<.002))
        cases.append({"index":int(row["index"]),"max_density_bound_violation":max(0.,error),"cpu_below":cpu,"gpu_occupied":visible,
                      "max_storm_error":float(np.abs(actual[:,1]-row["storm"]).max()),
                      "max_base_error":float(np.abs(actual[:,2]-row["base"]).max())})
    # Compare GPU density with conservative CPU bounds, not an assumed filtering implementation.
    # Finite sampling and strict filtering margins can mute thin fringes; a positive
    # CPU witness must still be an actually occupied production GLSL column.
    report={"renderer":gl.renderer,"density_samples":len(expected),"columns":len(columns),"maximum_density_bound_violation":max(0.,max(violations)),
            "density_bound_tolerance":.0002,"false_occupied_columns":false_occupied,"conservative_silent_columns":false_clear,
            "gpu_occupied_columns":gpu_occupied,"near_threshold_columns":near_boundary,"cases":cases,
            "java":json.loads((args.output/"java-results.json").read_text()),
            "production_sha256":{str(p.relative_to(args.root)):hashlib.sha256(p.read_bytes()).hexdigest() for p in production+[folder/"volume.glsl",folder/"cloud_forms.glsl",folder/"cloud_wind.glsl"]},
            "shape_sha256":hashlib.sha256(shape_bytes).hexdigest(),"noise_sha256":hashlib.sha256(noise_bytes).hexdigest(),
            "scope":"Actual Java/production GLSL and frozen real texture; CPU finite vertical scan may conservatively miss thin cloud edges. No Minecraft, audio hardware or FPS claim."}
    report["passed"] = max(violations)<report["density_bound_tolerance"] and false_occupied==0 and 0<gpu_occupied<len(columns)
    (args.output/"results.json").write_text(json.dumps(report,indent=2)+"\n")
    print(json.dumps({key:report[key] for key in ("passed","columns","density_samples","maximum_density_bound_violation","false_occupied_columns","conservative_silent_columns","gpu_occupied_columns")}))
    return report["passed"]


if __name__ == "__main__":
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root",type=Path,default=ROOT)
    parser.add_argument("--javac",type=Path,required=True)
    parser.add_argument("--shape",type=Path,required=True)
    parser.add_argument("--noise",type=Path,required=True)
    parser.add_argument("--output",type=Path,required=True)
    raise SystemExit(0 if run(parser.parse_args()) else 1)
