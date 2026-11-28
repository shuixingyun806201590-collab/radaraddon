"""Build a test-only SRG probe from the installed Forge client profile and the candidate jar."""
import argparse
import json
from pathlib import Path
import shutil
import subprocess
from tempfile import TemporaryDirectory
import zipfile
import os

def run():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("profile", type=Path, help="installed Forge version JSON")
    parser.add_argument("libraries", type=Path)
    parser.add_argument("candidate", type=Path)
    parser.add_argument("output", type=Path)
    args = parser.parse_args()
    mc = "1.20.1-20230612.114412"
    forge = "1.20.1-47.3.32"
    lib = args.libraries
    cp = [args.candidate, lib / f"net/minecraftforge/forge/{forge}/forge-{forge}-client.jar",
          lib / f"net/minecraft/client/{mc}/client-{mc}-srg.jar"]
    for path in cp:
        if not path.is_file(): parser.error(f"Missing {path}")
    profile = json.loads(args.profile.read_text(encoding="utf-8-sig"))
    for item in profile["libraries"]:
        artifact = item.get("downloads", {}).get("artifact", {})
        if "path" in artifact and (lib / artifact["path"]).is_file():
            cp.append(lib / artifact["path"])
    # The universal jar holds Forge events, the patched client holds its Minecraft methods.
    cp.append(lib / f"net/minecraftforge/forge/{forge}/forge-{forge}-universal.jar")
    cp.append(lib / f"net/minecraftforge/fmlcore/{forge}/fmlcore-{forge}.jar")
    cp.append(lib / f"net/minecraftforge/javafmllanguage/{forge}/javafmllanguage-{forge}.jar")
    with TemporaryDirectory() as tmp:
        work = Path(tmp)
        source = work / "HseBenchProbe.java"
        shutil.copyfile(Path(__file__).with_name(source.name+".txt"),source)
        coverage = work / "HseCoverageCase.java"
        shutil.copyfile(Path(__file__).with_name(coverage.name + ".txt"), coverage)
        sources = [str(source), str(coverage)]
        salvo = work / "HseSalvoCase.java"
        shutil.copyfile(Path(__file__).with_name(salvo.name + ".txt"), salvo)
        sources.append(str(salvo))
        impact = work / "HseImpactCase.java"
        shutil.copyfile(Path(__file__).with_name(impact.name + ".txt"), impact)
        sources.append(str(impact))
        cost = work / "HseCostCase.java"
        shutil.copyfile(Path(__file__).with_name(cost.name + ".txt"), cost)
        sources.append(str(cost))
        carrier = Path(__file__).with_name("HseCarrierCase.java.txt")
        if carrier.is_file():
            target = work / "HseCarrierCase.java"
            shutil.copyfile(carrier, target)
            sources.append(str(target))
            eye = work / "ContraptionEyeCase.java"
            shutil.copyfile(Path(__file__).with_name(eye.name + ".txt"), eye)
            sources.append(str(eye))
        render = work / "HseRenderProbe.java"
        shutil.copyfile(Path(__file__).with_name(render.name + ".txt"), render)
        sources.append(str(render))
        classes = work / "classes"
        subprocess.run(["javac","-encoding","UTF-8","--release","17","-proc:none",
                        "-cp",os.pathsep.join(map(str,cp)),"-d",str(classes),*sources],check=True)
        args.output.parent.mkdir(parents=True,exist_ok=True)
        with zipfile.ZipFile(args.output,"w",zipfile.ZIP_DEFLATED) as z:
            for file in classes.rglob("*.class"): z.write(file,file.relative_to(classes))
            z.writestr("META-INF/mods.toml",'modLoader="javafml"\nloaderVersion="[47,48)"\nlicense="Internal test fixture"\n[[mods]]\nmodId="hsebenchprobe"\nversion="1"\ndisplayName="HSE bench probe"\n')
            z.writestr("META-INF/MANIFEST.MF", "Manifest-Version: 1.0\r\nMixinConfigs: hsebench.mixins.json\r\n\r\n")
            z.writestr("hsebench.mixins.json",json.dumps({"required":True,"minVersion":"0.8","package":"hsebench.mixin",
                    "compatibilityLevel":"JAVA_17","client":["HseRenderProbe"],"injectors":{"defaultRequire":1}}))
            z.writestr("pack.mcmeta",'{"pack":{"pack_format":15,"description":"Isolated HSE test fixture"}}')
    print(args.output)
if __name__ == "__main__":
    run()

