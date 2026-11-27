"""Compile the real dependency-free HSE policy and hook audit; no game stand-ins."""
from pathlib import Path
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[2]
PROD = ROOT / "src/main/java/com/yourname/radaraddon/world"
HARNESS = ROOT / "tools/ai/hse/ChunkFreePolicyChecks.java"

with tempfile.TemporaryDirectory() as td:
    subprocess.run(["javac", "--release", "17", "-d", td,
                    str(PROD / "ChunkFreePolicy.java"),
                    str(PROD / "ChunkFreeHookAudit.java"), str(HARNESS)], check=True)
    subprocess.run(["java", "-cp", td,
                    "com.yourname.radaraddon.world.ChunkFreePolicyChecks"], check=True)
