"""Run the field campaign checks against compiled, mapped game classes, without a save."""
from pathlib import Path
import argparse, os, re, subprocess, tempfile
HERE=Path(__file__).resolve().parent
ROOT=HERE.parents[2]
tests = [
    "field92/FieldChecks", "field92/SiegePayoutChecks", "field92/FrontlineChecks",
    "field92/RadioContactChecks", "field92/RadioAgeChecks",
    "ArmorDropChecks", "campaign-tests/LiftChecks", "campaign-tests/GarrisonChecks", "zone74/VehicleChecks",
    "zone74/WatchChecks", "front61/FrontBattleCheck", "front61/GeometryCheck", "front61/LedgerCheck"
]
def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--classpath",type=Path,default=ROOT/"build/classpath/runServer_minecraftClasspath.txt")
    args=parser.parse_args()
    deps=args.classpath.read_text(encoding="utf-8-sig").strip().splitlines()
    compiled=ROOT/"build/classes/java/main"
    if not compiled.is_dir():parser.error("Run gradlew compileJava first")
    files=[HERE.parent/(test+".java") for test in tests]
    failed=[]
    with tempfile.TemporaryDirectory(prefix="field92-") as tmp:
        out=Path(tmp)
        cp=os.pathsep.join([tmp,str(compiled),*deps]).replace(chr(92),"/")
        (out/"args").write_text('-classpath "'+cp+'"', encoding="utf-8")
        subprocess.run(["javac","-encoding","UTF-8","-proc:none","@args","-d",tmp,*files],cwd=tmp,check=True)
        for path in files:
            match=re.search(r"^package ([a-zA-Z0-9_.]+);",path.read_text(encoding="utf-8-sig"),re.M)
            name=(match.group(1)+"." if match else "")+path.stem
            print("==",name,flush=True)
            result=subprocess.run(["java","-ea","-Xmx1400m","@args",name],cwd=tmp)
            if result.returncode:failed.append(name)
    if failed:raise SystemExit("Failed suites: "+", ".join(failed))
    print("Passed",len(files),"suites")
if __name__=="__main__":main()
