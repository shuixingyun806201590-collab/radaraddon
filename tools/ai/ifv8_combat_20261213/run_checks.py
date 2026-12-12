#!/usr/bin/env python3
"""Focused production checks: genuine MC/Forge API compilation + standalone behavior.

No code under net.minecraft or net.minecraftforge is generated or replaced.
Project-boundary facades and the one optional annotation marker are explicitly
recorded. This does not run Forge, native VS/TAOV/CBC, reobfJar, or sealCores.
"""
import argparse
import hashlib
import json
import os
from pathlib import Path
import shutil
import subprocess
import time

import compile_facades

HERE=Path(__file__).resolve().parent
ROOT=HERE.parents[2]
SRC=ROOT/"src/main/java"
PACKAGE=Path("com/yourname/radaraddon")


def sha(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def run(command, output):
    result=subprocess.run([str(x) for x in command],text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT)
    output.write_text(result.stdout)
    return {"exitCode":result.returncode,"log":str(output.relative_to(HERE)),"logSha256":sha(output)}


def main():
    parser=argparse.ArgumentParser()
    parser.add_argument("--minecraft-runtime",type=Path,required=True)
    parser.add_argument("--forge-runtime",type=Path,required=True)
    parser.add_argument("--java-home",type=Path)
    parser.add_argument("--baseline-root",type=Path,help="exact base checkout, for the same pool-reset test's expected counterexample")
    parser.add_argument("--reference-root",type=Path,help="optional exact-base reference source root for sparse checkouts; defaults to baseline-root")
    parser.add_argument("--api-only",action="store_true",help="after an API/syntax fix, retain unchanged gate/pool evidence and rerun only compile scopes")
    args=parser.parse_args()
    runtime=args.minecraft_runtime.resolve();forge=args.forge_runtime.resolve()
    jdk=(args.java_home or Path((runtime/"jdk-home.txt").read_text().strip())).resolve()
    javac=jdk/"bin/javac";java=jdk/"bin/java"
    cp=(runtime/"classpath.txt").read_text().strip()+os.pathsep+os.pathsep.join(str(p) for p in sorted(forge.glob("*.jar")))
    extra=sorted((forge/"dependencies").glob("*.jar"))
    if extra: cp+=os.pathsep+os.pathsep.join(str(p) for p in extra)
    jars=[Path(p) for p in cp.split(os.pathsep)]
    if not all(p.is_file() for p in jars): raise SystemExit("Missing real dependency jar; refusing fake MC/Forge substitute")
    build=HERE/"build"
    if build.exists() and not args.api_only: shutil.rmtree(build)
    build.mkdir(exist_ok=True);(build/"empty-sourcepath").mkdir(exist_ok=True)
    evidence=HERE/"evidence";evidence.mkdir(exist_ok=True)
    result=json.loads((evidence/"result.json").read_text()) if args.api_only else {}
    if args.api_only:
        for name in ("ai/ground/ifv/GroundIfvFireGate.java","ai/ground/GroundShipReset.java"):
            source=SRC/PACKAGE/name
            if result.get("sources",{}).get(str(source.relative_to(ROOT)))!=sha(source):
                raise SystemExit("Gate/reset source changed: --api-only cannot retain old behavior evidence")
    result.update({"scope":"Focused source/API and bounded simulation checks; not full Forge/native weapon runtime validation",
            "jdk":str(jdk),"sources":{},"facades":{},"dependencies":[{"path":str(p),"sha256":sha(p)} for p in jars]})
    prod=list(sorted((SRC/PACKAGE/"ai/ground/ifv").glob("*.java")))
    for name in ("ai/ground/GroundRcwsGun.java","ai/ground/GroundShipReset.java","ai/ground/GroundTruckTest.java","ai/ground/body/GroundTankSpawner.java","ai/ground/tac/GroundGunPort.java"):
        prod.append(SRC/PACKAGE/name)
    for name in ("rcws/GunPodBallistics.java","rcws/RcwsBallistics.java"):
        path=SRC/PACKAGE/name
        if not path.is_file():
            reference=args.reference_root or args.baseline_root
            if reference is None: raise SystemExit("Missing production helper: "+str(path))
            path=reference.resolve()/"src/main/java"/PACKAGE/name
        prod.append(path)
    for path in prod: result["sources"][os.path.relpath(path,ROOT)]=sha(path)
    facade_root=build/"facades"
    if facade_root.exists(): shutil.rmtree(facade_root)
    facade_files=compile_facades.write(build/"facades")
    for path in facade_files: result["facades"][str(path.relative_to(build))]=sha(path)
    result["facadeBoundary"]=str(len(facade_files)-1)+" project signature facades plus optional Nullable annotation metadata. Minecraft/Forge use unmodified real jars. None of these generated facades establishes native VS/TAOV/CBC semantics."
    common=[javac,"-proc:none","-implicit:none","--release","17","-encoding","UTF-8","-sourcepath",build/"empty-sourcepath"]
    api=build/"api-classes"
    if api.exists(): shutil.rmtree(api)
    api.mkdir()
    result["apiCompile"]=run(common+["-cp",cp,"-d",api]+prod+facade_files,evidence/"api-javac.log")
    result["apiCompile"]["productionFiles"]=len(prod)
    result["apiCompile"]["generatedClasses"]=len(list(api.rglob("*.class")))
    (evidence/"api-command.json").write_text(json.dumps([str(x) for x in common+["-cp",cp,"-d",api]+prod+facade_files],indent=2)+"\n")

    if args.api_only:
        core=SRC/PACKAGE/"ai/ground/core/GroundCoreBlockEntity.java"
        result["corePatchedApiAttempt"]=run(common+["-cp",str(api)+os.pathsep+cp,"-d",build/"core-classes",core],evidence/"core-javac.log")
        result["corePatchedApiAttempt"]["sourceSha256"]=sha(core)
        result["corePatchedApiAttempt"]["knownLimitation"]="Available Minecraft jar is official vanilla Mojmap. Forge-injected BlockEntity onLoad/onChunkUnloaded super hooks require the absent ForgeGradle patched Minecraft artifact. This class is not claimed compile-verified here."
        result["unchangedDuringVerification"]=all(sha(ROOT/path)==expected for path,expected in result["sources"].items())
        (evidence/"result.json").write_text(json.dumps(result,ensure_ascii=False,indent=2)+"\n")
        print(json.dumps({k:result[k] for k in ("apiCompile","corePatchedApiAttempt","unchangedDuringVerification")},ensure_ascii=False,indent=2))
        raise SystemExit(0 if result["apiCompile"]["exitCode"]==0 and result["unchangedDuringVerification"] else 1)

    gate=build/"gate-classes";gate.mkdir()
    gate_source=SRC/PACKAGE/"ai/ground/ifv/GroundIfvFireGate.java"
    result["fireGateCompile"]=run(common+["-d",gate,gate_source,HERE/"FireGateChecks.java"],evidence/"gate-javac.log")
    if result["fireGateCompile"]["exitCode"]==0:
        result["fireGateBehavior"]=run([java,"-ea","-Xverify:all","-cp",gate,"com.yourname.radaraddon.ai.ground.ifv.FireGateChecks"],evidence/"gate-behavior.log")

    # Compile and execute the actual old/new reset method with a counted combat boundary.
    pool_boundary=build/"pool-boundary/com/yourname/radaraddon/ai/ground/ifv/GroundIfvCombat.java"
    pool_boundary.parent.mkdir(parents=True)
    pool_boundary.write_text("package com.yourname.radaraddon.ai.ground.ifv; public final class GroundIfvCombat { public static int calls; public static long last; public static void forget(long id){ calls++; last=id; } }\n")
    current=SRC/PACKAGE/"ai/ground/GroundShipReset.java"
    pool_inputs=[("current",current)]
    if args.baseline_root:
        old=args.baseline_root.resolve()/"src/main/java"/PACKAGE/"ai/ground/GroundShipReset.java"
        pool_inputs.append(("baseline",old))
    for label,source in pool_inputs:
        dest=build/("pool-"+label);dest.mkdir()
        compile_result=run(common+["-cp",cp,"-d",dest,source,pool_boundary,HERE/"PoolResetChecks.java"]+facade_files,evidence/("pool-"+label+"-javac.log"))
        result["pool_"+label]={"compile":compile_result,"sourceSha256":sha(source)}
        if compile_result["exitCode"]==0:
            execution=run([java,"-ea","-Xverify:all","-cp",str(dest)+os.pathsep+cp,"com.yourname.radaraddon.ai.ground.PoolResetChecks"],evidence/("pool-"+label+"-behavior.log"))
            result["pool_"+label]["behavior"]=execution
            if label=="baseline":
                log=(HERE/execution["log"]).read_text()
                result["pool_"+label]["counterexampleVerified"]=execution["exitCode"]!=0 and "IFV controller was not forgotten" in log

    # Honest bound: vanilla mapped MC lacks Forge-patched BE hooks. Record that
    # compiler result instead of fabricating net.minecraft replacements.
    core=SRC/PACKAGE/"ai/ground/core/GroundCoreBlockEntity.java"
    result["corePatchedApiAttempt"]=run(common+["-cp",str(api)+os.pathsep+cp,"-d",build/"core-classes",core],evidence/"core-javac.log")
    result["corePatchedApiAttempt"]["sourceSha256"]=sha(core)
    result["corePatchedApiAttempt"]["knownLimitation"]="Available Minecraft jar is official vanilla Mojmap. Forge-injected BlockEntity onLoad/onChunkUnloaded super hooks require the absent ForgeGradle patched Minecraft artifact. This class is not claimed compile-verified here."
    result["unchangedDuringVerification"]=all(sha(ROOT/path)==expected for path,expected in result["sources"].items())
    (evidence/"result.json").write_text(json.dumps(result,ensure_ascii=False,indent=2)+"\n")
    summary={k:result[k] for k in ("apiCompile","fireGateCompile","fireGateBehavior","pool_current","pool_baseline","corePatchedApiAttempt","unchangedDuringVerification") if k in result}
    print(json.dumps(summary,ensure_ascii=False,indent=2))
    required=[result["apiCompile"]["exitCode"]==0,result["fireGateCompile"]["exitCode"]==0,
              result.get("fireGateBehavior",{}).get("exitCode")==0,result["pool_current"].get("behavior",{}).get("exitCode")==0,
              result["unchangedDuringVerification"]]
    if args.baseline_root: required.append(result.get("pool_baseline",{}).get("counterexampleVerified",False))
    raise SystemExit(0 if all(required) else 1)


if __name__=="__main__": main()
