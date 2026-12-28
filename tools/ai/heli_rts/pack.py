"""Assemble a private TK-017 copy. Never install this jar."""
from pathlib import Path
import runpy,sys,tempfile,shutil

build=runpy.run_path("tools/director/nativecheck/pack.py")["build"]
probe=Path("build/heli-suite").resolve()
probe.mkdir(parents=True,exist_ok=True)
build.__globals__.update(HERE=Path(__file__).resolve().parent,PROBE=probe)
with tempfile.TemporaryDirectory(dir=probe) as work:
    if len(sys.argv)>2:
        # Consume the joint candidate's actual deobfuscated classes and mappings read-only.
        # Prepend them before any earlier classes or stubs in our offline Forge classpath.
        sources=Path(sys.argv[2]).resolve()/"build"
        classes=sources/"classes/java/main"
        path=classes/"com/yourname/radaraddon/radionet/AirSupportDebt.class"
        if not path.is_file():raise FileNotFoundError(path)
        aux=Path(work)
        (aux/"reobfJar").mkdir()
        shutil.copyfile(sources/"reobfJar/mappings.tsrg",aux/"reobfJar/mappings.tsrg")
        cp=Path("build/director.cp").read_text(encoding="utf-8-sig").strip()
        (aux/"director.cp").write_text(str(classes)+";"+cp,encoding="utf8")
        build.__globals__.update(BUILD=aux)
    build(Path(sys.argv[1]),"heli-suite")
