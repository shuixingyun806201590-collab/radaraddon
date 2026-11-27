"""Compile the actual dependency-free VIS-1/2 production policy classes."""
from pathlib import Path
import subprocess
import tempfile
ROOT=Path(__file__).resolve().parents[2]
JAVA=ROOT/"src/main/java/com/yourname/radaraddon"
SOURCES=[JAVA/"munition/runtime/MunitionPresentationPolicy.java",JAVA/"weaponecho/WeaponEchoPolicy.java",
         JAVA/"weaponecho/WeaponEchoPose.java",JAVA/"weaponecho/WeaponEchoRow.java",ROOT/"tools/ai/hse/HseVisPolicyChecks.java"]
with tempfile.TemporaryDirectory() as d:
    subprocess.run(["javac","--release","17","-d",d,*map(str,SOURCES)],check=True)
    subprocess.run(["java","-cp",d,"HseVisPolicyChecks"],check=True)
