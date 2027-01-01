#!/usr/bin/env python3
"""Compile actual near-backfill state and extracted production Mesh routing.

Only narrow environment fixtures surround the real Java state class, tick
update, frame latch, radius predicate, square assignment, PRIME loadedHalf
assignment, and reset statements. The baseline comparison reads old Mesh from
an explicit pinned revision without editing or checking out production files. GPU consumers
use the resulting square/prime uniforms, not a hand-written fast-mode switch.
This remains a focused integration probe, not a full Forge build.
"""
from pathlib import Path
import argparse
import hashlib
import json
import re
import shutil
import subprocess
import tempfile


ROOT = Path(__file__).resolve().parents[3]
PACKAGE = "com/yourname/radaraddon/dhground/client"
MESH = "src/main/java/" + PACKAGE + "/DhGroundMesh.java"
MOTION = "src/main/java/" + PACKAGE + "/DhGroundNearBackfill.java"
DEFAULT_BASELINE_REF = "df5ab3729173cb34676942138a212cd703271ef0"


def method(source, signature):
    start = source.index(signature)
    at = source.index("{", start)
    depth = 1
    end = at + 1
    while depth:
        depth += (source[end] == "{") - (source[end] == "}")
        end += 1
    return source[start:end]


def routing(source, baseline=False):
    tick = method(source, "private static void tick0(")
    render = method(source, "private static void render(")
    composite = method(source, "private static void compositePass(")
    forget = method(source, "static void forget(")
    square = re.search(r'shader\.safeGetUniform\("FarVanillaSquare"\)\.set\(.*?;', render, re.S).group(0)
    loaded = re.search(r'float loadedHalf\s*=.*?;', composite, re.S).group(0)
    update_match = re.search(r'NEAR_BACKFILL\.update\(.*?;', tick, re.S)
    update = update_match.group(0) if update_match else ""
    latch_calls = re.findall(r'\blatchNearBackfill\(\)\s*;', source)
    has_latch = "private static void latchNearBackfill()" in source
    has_predicate = "private static boolean useNearRadiusExclusion(" in source
    latch_method = method(source, "private static void latchNearBackfill()") if has_latch else ""
    predicate = method(source, "private static boolean useNearRadiusExclusion(") if has_predicate else ""
    frame_call = "latchNearBackfill();" if "latchNearBackfill();" in render else ""
    resets = "\n".join(re.findall(r'(?:NEAR_BACKFILL\.reset\(\)|nearBackfillFrame\s*=\s*false)\s*;', forget))
    invariants = {
        "tick_uses_real_motion_update": bool(update),
        "only_tick_updates_motion": bool(update) and len(re.findall(r'NEAR_BACKFILL\.update\(', source)) == 1,
        "motion_update_is_before_ten_tick_ring_gate": bool(update and tick.index(update) < tick.index("tick % 10")),
        "only_primary_render_latches_mode": len(latch_calls) == 1 and bool(frame_call),
        "render_latches_after_camera_before_square": bool(frame_call and render.index("Vec3 cam =") < render.index(frame_call) < render.index(square)),
        "sample_current_window_before_radius_guess": "DhGroundNearCoverage.sample(cam);" in render and
            render.index(frame_call) < render.index("DhGroundNearCoverage.sample(cam);") < render.index(square),
        "composite_does_not_relatch_or_resample": "latchNearBackfill();" not in composite and "NEAR_BACKFILL.update" not in composite,
        "square_uses_shared_predicate": "useNearRadiusExclusion(DhGroundConfig.meshYieldLoaded())" in square,
        "prime_uses_shared_predicate": "useNearRadiusExclusion(DhGroundComposite.loadedYield)" in loaded,
        "forget_resets_motion_and_frame": "NEAR_BACKFILL.reset();" in resets and "nearBackfillFrame = false;" in resets,
    }
    if not baseline and not all(invariants.values()):
        raise AssertionError("Production routing invariant failed: " + ", ".join(k for k, v in invariants.items() if not v))
    return {"update": update, "latch": latch_method, "predicate": predicate, "frame_call": frame_call,
            "square": square, "loaded": loaded, "resets": resets, "invariants": invariants}


JAVA = r'''
package com.yourname.radaraddon.dhground.client;
import java.util.*;

public final class NearFlightWiringProbe {
    private static final DhGroundNearBackfill NEAR_BACKFILL = new DhGroundNearBackfill();
    private static boolean nearBackfillFrame;
    private static Object level;
    private static final Minecraft mc = new Minecraft();
    private static Vec3 camera = new Vec3(0,64,0);
    private static final ShaderInstance shader = new ShaderInstance();
    private static float compHighSky;
    private static final List<String> failures = new ArrayList<>(), cases = new ArrayList<>();
    private static int checks;

    static final class Minecraft { Object entity; Object getCameraEntity() { return entity; } }
    static final class DhGroundNearCoverage {
        static boolean compiled;
        static boolean available() { return compiled; }
    }
    static final class Vec3 {
        final double x,y,z;
        Vec3(double x,double y,double z) { this.x=x; this.y=y; this.z=z; }
    }
    static final class DhGroundFlightRadius {
        static boolean flight;
        static int effective() { return 32; }
        static boolean active() { return flight; }
    }
    static final class DhGroundConfig {
        static boolean configured=true;
        static boolean meshYieldLoaded() { return configured; }
    }
    static final class DhGroundComposite { static boolean loadedYield=true; }
    static final class ShaderInstance {
        final Uniform uniform=new Uniform();
        Uniform safeGetUniform(String name) { return uniform; }
        static final class Uniform {
            float[] values=new float[4];
            void set(float a,float b,float c,float d) { values=new float[]{a,b,c,d}; }
        }
    }

    @@LATCH@@
    @@PREDICATE@@

    static void sample(Object nextWorld,Object entity,double x,double y,double z,long now,boolean server) {
        level=nextWorld; mc.entity=entity; camera=new Vec3(x,y,z); DhGroundFlightRadius.flight=server;
        Vec3 cam=camera;
        @@UPDATE@@
    }
    static void beginFrame() {
        Vec3 cam=camera;
        @@FRAME_CALL@@
        int rdNow=DhGroundFlightRadius.effective();
        double scx=(Math.floor(cam.x/16)+0.5)*16, scz=(Math.floor(cam.z/16)+0.5)*16;
        @@SQUARE@@
    }
    static float primeHalf(boolean water) {
        @@LOADED@@
        return loadedHalf;
    }
    static void resetHook() { @@RESETS@@ }
    static void check(boolean ok,String name) { checks++; if(!ok) failures.add("\""+name+"\""); }
    static void snapshot(String name,boolean expectedBackfill) {
        float square=shader.uniform.values[3], ground=primeHalf(false), water=primeHalf(true);
        boolean squareOn=DhGroundConfig.configured && !expectedBackfill;
        boolean primeOn=DhGroundComposite.loadedYield && !expectedBackfill && compHighSky<.99f;
        check(nearBackfillFrame==expectedBackfill,name+" frame mode");
        check(square==(squareOn?1f:0f),name+" square mode");
        check(ground==(primeOn?512f:0f),name+" ground prime mode");
        check(water==0f,name+" water keeps ground ownership depth without repeating radius yield");
        cases.add("\""+name+"\":{\"near_backfill\":"+nearBackfillFrame+",\"motion_active\":"+NEAR_BACKFILL.active()
            +",\"speed\":"+NEAR_BACKFILL.speed()+",\"camera\":["+camera.x+","+camera.y+","+camera.z+"]"
            +",\"square\":"+Arrays.toString(shader.uniform.values)+",\"loaded_half_ground\":"+ground
            +",\"loaded_half_water\":"+water+"}");
    }

    public static void main(String[] args) {
        Object world=new Object(), entity=new Object();
        resetHook(); sample(world,entity,0,64,0,0,false); beginFrame(); snapshot("slow_initial",false);
        DhGroundConfig.configured=false; DhGroundComposite.loadedYield=false;
        beginFrame(); snapshot("configured_off",false);
        DhGroundConfig.configured=true; DhGroundComposite.loadedYield=true;

        sample(world,entity,.65,64,0,50_000_000L,false); beginFrame(); snapshot("fast_horizontal",true);
        // Still below the exit threshold for less than three continuous seconds.
        for(int tick=2;tick<=61;tick++) sample(world,entity,.65,64,0,tick*50_000_000L,false);
        beginFrame(); snapshot("slow_hold",true);
        sample(world,entity,.65,64,0,3_100_000_000L,false); beginFrame(); snapshot("stopped_after_hold",false);

        resetHook(); sample(world,entity,0,64,0,0,false);
        sample(world,entity,0,64.65,0,50_000_000L,false); beginFrame(); snapshot("fast_vertical",true);

        resetHook(); sample(world,entity,0,64,0,0,true); beginFrame(); snapshot("server_fast",true);
        // A tick may update speed/server state after the frame's primary render.
        sample(world,entity,0,64,0,50_000_000L,false);
        snapshot("fast_latch_after_server_stops",true);
        beginFrame(); snapshot("next_frame_after_server_stops",false);
        sample(world,entity,0,64,0,100_000_000L,true);
        snapshot("slow_latch_after_server_starts",false);
        beginFrame(); snapshot("next_frame_after_server_starts",true);

        resetHook(); check(!nearBackfillFrame && !NEAR_BACKFILL.active(),"forget reset clears both modes");
        sample(new Object(),entity,10000,64,-10000,150_000_000L,false); beginFrame(); snapshot("world_reset",false);
        sample(level,new Object(),10000,64,-10000,200_000_000L,false); beginFrame(); snapshot("camera_entity_reset",false);
        if (@@CHECK_COMPILED@@) {
            DhGroundNearCoverage.compiled=true;
            beginFrame();
            check(shader.uniform.values[3]==0 && primeHalf(false)==0, "compiled columns supersede the radius estimate");
        }
        System.out.println("{\"checks\":"+checks+",\"failed_checks\":"+failures.size()
            +",\"failures\":["+String.join(",",failures)+"],\"cases\":{"+String.join(",",cases)+"}}");
    }
}
'''


def collect_wiring(root=ROOT, *, baseline=False, baseline_ref=DEFAULT_BASELINE_REF):
    root = Path(root)
    motion = root / MOTION
    source = (subprocess.check_output(["git", "show", baseline_ref + ":" + MESH], cwd=root, text=True)
              if baseline else (root / MESH).read_text())
    parts = routing(source, baseline=baseline)
    java = JAVA.replace("@@CHECK_COMPILED@@", "false" if baseline else "true")
    for key in ("update", "latch", "predicate", "frame_call", "square", "loaded", "resets"):
        java = java.replace("@@" + key.upper() + "@@", parts[key])
    with tempfile.TemporaryDirectory(prefix="farmesh-near-flight-wiring-") as work:
        work = Path(work)
        sources = work / "src" / PACKAGE
        sources.mkdir(parents=True)
        shutil.copy2(motion, sources)
        (sources / "NearFlightWiringProbe.java").write_text(java)
        classes = work / "classes"
        subprocess.run(["java", "-XX:-UsePerfData", "-m", "jdk.compiler/com.sun.tools.javac.Main",
                        "-source", "17", "-target", "17", "-Xlint:-options", "-d", str(classes),
                        *map(str, sorted(sources.glob("*.java")))], check=True)
        result = subprocess.run(["java", "-XX:-UsePerfData", "-cp", str(classes),
                                 PACKAGE.replace("/", ".") + ".NearFlightWiringProbe"],
                                text=True, capture_output=True)
        if result.returncode:
            raise RuntimeError(result.stdout + result.stderr)
        report = json.loads(result.stdout)
    report.update({"kind": "actual_near_flight_state_and_extracted_Mesh_routing", "baseline_mesh_routing": baseline,
                   "scope": "real_motion_class_and_actual_tick_latch_predicate_uniform_reset_statements_with_narrow_environment_fixtures",
                   "routing_invariants": parts["invariants"],
                   "source_sha256": {MESH: hashlib.sha256(source.encode()).hexdigest(),
                                     MOTION: hashlib.sha256(motion.read_bytes()).hexdigest()},
                   "extracted_routing_sha256": hashlib.sha256(java.encode()).hexdigest()})
    if baseline:
        report["baseline_ref"] = baseline_ref
        report["baseline_commit"] = subprocess.check_output(["git", "rev-parse", baseline_ref + "^{commit}"], cwd=root, text=True).strip()
        report["comparison_scope"] = "only_Mesh_routing_is_replaced_by_committed_old_source;_current_motion_class_is_present_but_old_routing_has_no_update_hook"
    return report


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=ROOT)
    parser.add_argument("--report", type=Path)
    parser.add_argument("--compare-baseline", action="store_true")
    parser.add_argument("--baseline-ref", default=DEFAULT_BASELINE_REF,
                        help="Exact git revision for old Mesh routing; defaults to the original df5ab3729 commit, never silently falls back")
    parser.add_argument("--gpu", action="store_true", help="Feed emitted production uniforms into complete real-GL checks")
    args = parser.parse_args()
    candidate = collect_wiring(args.root)
    report = {"candidate": candidate}
    if args.compare_baseline:
        report["baseline"] = collect_wiring(args.root, baseline=True, baseline_ref=args.baseline_ref)
    if args.gpu:
        from near_flight_probe import execute
        report["candidate_gpu"] = execute(args.root, wiring=candidate)
        if args.compare_baseline:
            report["baseline_wiring_gpu"] = execute(args.root, wiring=report["baseline"])
    success = candidate["failed_checks"] == 0
    if args.compare_baseline:
        fast_cases = ("fast_horizontal", "slow_hold", "fast_vertical", "server_fast",
                      "fast_latch_after_server_stops", "next_frame_after_server_starts")
        expected_java = {name + suffix for name in fast_cases for suffix in (" frame mode", " square mode", " ground prime mode")}
        success &= set(report["baseline"]["failures"]) == expected_java
    if args.gpu:
        success &= report["candidate_gpu"]["failed"] == 0
        success &= report["candidate_gpu"]["historical_bit_contract"]["failed"] == 0
        if args.compare_baseline:
            expected_gpu = {name + "_unknown_near_" + material for name in fast_cases for material in ("ground", "water")}
            expected_gpu |= {"fast_actual_vanilla_atlas_does_not_claim_missing_neighbor",
                             "fast_actual_DH_atlas_does_not_claim_missing_neighbor",
                             "fast_negative_atlas_column_upper_boundary_is_unowned",
                             "fast_sky_has_no_fabricated_column_owner",
                             "fast_near_object_occludes_only_its_own_pixel",
                             "fast_aircraft_pixel_does_not_erase_nearer_terrain"}
            observed_gpu = {test["name"] for test in report["baseline_wiring_gpu"]["tests"] if not test["passed"]}
            success &= observed_gpu == expected_gpu
    report["expected_comparison_observed"] = bool(success)
    text = json.dumps(report, indent=2)
    if args.report:
        args.report.write_text(text + "\n")
    print(text)
    return 0 if success else 1


if __name__ == "__main__":
    raise SystemExit(main())
