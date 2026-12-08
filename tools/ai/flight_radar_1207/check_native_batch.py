from pathlib import Path
import os,subprocess
P=Path(__file__).resolve().parent
root=P.parents[2]
# Reuse the already pinned local VS/native dependency setup; no game process.
context={"__file__":str(Path("D:/CodexBuilds/flight-radar-1207/check_native_read.py"))}
source=Path(context["__file__"]).read_text(encoding="utf-8")
exec(source.split("src=Path(")[0],context)
cp=context["classpath"]+os.pathsep+str(root/"build/classes/java/main")
out=context["out"]
production=root/"src/main/java/com/yourname/radaraddon/vs2"
names=["NativeShipRayFrame.java","NativeShipRayRequest.java","NativeShipRayResult.java","NativeShipRayTask.java","NativeShipRayBatch.java","NativeShipRayInducer.java","NativeVoxelRay.java","NativeVoxelRayHit.java","VoxelShapeRay.java"]
cmd=["javac","--release","17","-proc:none","-cp",cp,"-d",str(out),*[str(production/n) for n in names],str(P/"NativeRayTestBody.java"),str(P/"NativeShipRayBatchCheck.java")]
r=subprocess.run(cmd,capture_output=True,text=True,errors="replace")
if r.returncode:print(r.stderr[-3500:]);raise SystemExit(r.returncode)
r=subprocess.run(["java","-Xmx256m","-Djava.library.path="+str(out),"-cp",cp,"com.yourname.radaraddon.vs2.NativeShipRayBatchCheck"],capture_output=True,text=True,errors="replace")
(out/"batch-result.txt").write_text(r.stdout+r.stderr,encoding="utf-8")
print((r.stdout+r.stderr)[-3500:]);raise SystemExit(r.returncode)
