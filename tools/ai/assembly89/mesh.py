"""Run the production ship heal and Embeddium probe without the game."""
import runpy
import subprocess
import tempfile
from pathlib import Path
import isolated as f

stubs = runpy.run_path(str(Path(__file__).resolve().parents[1] / "test_vs_render_heal.py"))["SODIUM_STUBS"]
with tempfile.TemporaryDirectory() as folder:
    f.root = Path(folder)
    f.imports = "import java.util.*;\n"
    f.fixture("org.joml.primitives.AABBic", "interface @@ {}")
    f.client()
    for name, body in stubs.items():
        path = f.root / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(body, encoding="utf8")
    java = [p for p in f.root.rglob("*.java") if p.name not in ("ClientChecks.java", "EmbeddiumSectionProbe.java")]
    java.extend(f.src / "client/vsr" / (n+".java") for n in ("ShipRenderHealClient","ShipRenderHealResult","EmbeddiumSectionProbe"))
    java.extend([f.src / "vsr/ShipRenderHealPlan.java", Path(__file__).with_name("MeshChecks.java")])
    subprocess.run(["javac","-J-Xmx128m","-J-XX:+UseSerialGC","-proc:none","--release","17","-encoding","UTF-8","-d",folder,*java],check=True)
    subprocess.run(["java","-ea","-Xmx64m","-XX:+UseSerialGC","-cp",folder,f.addon+"client.vsr.MeshChecks"],check=True)
