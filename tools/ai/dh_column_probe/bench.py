"""Benchmark direct DH span conversion after compileJava. No world, launcher or database needed."""
import argparse
import os
from pathlib import Path
import shutil
import subprocess
import tempfile

root = Path(__file__).resolve().parents[3]
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("classpath", type=Path, help="Forge compile classpath, including mapped Minecraft")
parser.add_argument("--gpu", action="store_true", help="Also test a 16-chunk mesh with an invisible GL window")
args = parser.parse_args()
with tempfile.TemporaryDirectory(prefix="terrain-bench-") as temp:
    work = Path(temp)
    cp = os.pathsep.join([temp, str(root / "build/classes/java/main"), args.classpath.read_text().strip()])
    shutil.copyfile(Path(__file__).with_name("RunBench.java.txt"), work / "RunBench.java")
    subprocess.run(["javac", "-proc:none", "-encoding", "UTF-8", "-cp", cp, "-d", temp,
                    "RunBench.java"], cwd=work, check=True)
    subprocess.run(["java", "-ea", "-Xmx768m", "-XX:ActiveProcessorCount=4", "-cp", cp,
                    "com.yourname.radaraddon.dhground.RunBench"], cwd=work, check=True)
    if args.gpu:
        shutil.copyfile(Path(__file__).with_name("MeshBench.java.txt"), work / "MeshBench.java")
        # Rebuild the original two geometry classes under test-only names. Both sides use
        # the same actual buffer pool, mesh emitter, shader and graphics device.
        base = "49c1c210654bb07ed754633f2bdbb9c8e2d415b2"
        client = Path("src/main/java/com/yourname/radaraddon/dhground/client")
        files = ["MeshBench.java"]
        names = ["DhGroundObjectGeometry", "DhGroundObjectFaceBatch"]
        for name in names:
            source = subprocess.check_output(
                ["git", "show", f"{base}:{client.as_posix()}/{name}.java"], cwd=root, encoding="utf8")
            for old in names:
                source = source.replace(old, old + "Ref")
            files.append(name + "Ref.java")
            (work / files[-1]).write_text(source, encoding="utf8")
        files.append("DhGroundObjectMeshBuild.java")
        source = (root / client / files[-1]).read_text(encoding="utf8")
        target = "DhGroundObjectGeometry.build(chunks, cancelled, build, materials);"
        if source.count(target) != 1:
            raise ValueError("Update mesh benchmark to match the new builder")
        source = source.replace(target, "if (MeshBench.quick) " + target + " else " +
                                target.replace("Geometry.", "GeometryRef."))
        (work / files[-1]).write_text(source, encoding="utf8")
        subprocess.run(["javac", "-proc:none", "-encoding", "UTF-8", "-cp", cp, "-d", temp,
                        *files], cwd=work, check=True)
        subprocess.run(["java", "-ea", "-Xmx768m", "-XX:ActiveProcessorCount=4", "-cp", cp,
                        "com.yourname.radaraddon.dhground.client.MeshBench"], cwd=work, check=True)
