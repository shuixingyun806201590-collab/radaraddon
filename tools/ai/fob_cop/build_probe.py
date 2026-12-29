"""Build a test-only addon for the stock TK-017 driver after reobfJar. No client startup."""
import argparse
import os
from pathlib import Path
import subprocess
import zipfile

project = Path(__file__).resolve().parents[3]
parser = argparse.ArgumentParser()
parser.add_argument("classpath", type=Path, help="ForgeGradle compile classpath text file")
parser.add_argument("driver", type=Path, help="stock tk017-driver.jar")
parser.add_argument("--fart", type=Path, default=Path.home()/".gradle/caches/forge_gradle/maven_downloader/net/minecraftforge/ForgeAutoRenamingTool/1.0.2/ForgeAutoRenamingTool-1.0.2-all.jar")
options = parser.parse_args()
out = project/"build/fob-tk"
out.mkdir(exist_ok=True, parents=True)
cp = options.classpath.read_text(encoding="utf8").strip().split(os.pathsep)
mapped = next(x for x in cp if "_mapped_official_" in x and x.endswith(".jar"))
args = ["-proc:none", "-encoding", "UTF-8", "-cp",
        os.pathsep.join([str(project/"build/classes/java/main")]+cp),
        "-d", out, Path(__file__).with_name("FobProbe.java")]
argfile = out/"probe.args"
argfile.write_text("\n".join('"'+str(x).replace(os.sep, "/")+'"' for x in args), encoding="utf8")
subprocess.run(["javac", "-J-XX:ActiveProcessorCount=1", "-J-Xmx320m", "@"+str(argfile)], check=True)
name = "tk017/pool/FobProbe.class"
with zipfile.ZipFile(out/"moj.jar","w") as source:
    source.write(out/name, name)
with (out/"map.log").open("wb") as log:
    subprocess.run(["java","-Xmx384m","-XX:ActiveProcessorCount=1","-jar",options.fart,
                    "--input",out/"moj.jar","--output",out/"srg.jar","--lib",mapped,
                    "--names",project/"build/createMcpToSrg/output.tsrg","--threads","1"],
                   stdout=log,stderr=subprocess.STDOUT,check=True)
with zipfile.ZipFile(options.driver) as base, zipfile.ZipFile(out/"srg.jar") as probe, \
        zipfile.ZipFile(out/"fob-driver.jar","w",zipfile.ZIP_DEFLATED) as target:
    assert "tk017/pool/PoolDriver.class" in base.namelist() and name not in base.namelist()
    for entry in base.namelist():
        target.writestr(entry,base.read(entry))
    target.writestr(name,probe.read(name))
print(out/"fob-driver.jar")
