"""Build the isolated probe against the matching production jar, never install the fixture."""
import runpy,sys
from pathlib import Path
build=runpy.run_path("tools/director/nativecheck/pack.py")["build"]
build.__globals__.update(HERE=Path(__file__).resolve().parent,PROBE=Path("build/assault").resolve())
build(Path(sys.argv[1]), "assault")
if "--side" in sys.argv[2:]:
    import zipfile
    with zipfile.ZipFile("build/assault/check-assault.jar", "a") as jar:
        jar.writestr("com/yourname/radaraddon/ai/ground/guards/side.flag", b"1")
