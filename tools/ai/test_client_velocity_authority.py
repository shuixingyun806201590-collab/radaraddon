"""Directly-fired missiles twitching (10-21, client jar): bread trail procedures run on both sides and their
boost writes multiplied the already-boosted server velocity again on the client -> prediction ran ahead and
was pulled back by the next position packet. Velocity writes are now server-only.
Run: python tools/ai/test_client_velocity_authority.py
"""
from pathlib import Path
import re, sys

J = Path(__file__).resolve().parents[2] / "src/main/java/com/yourname/radaraddon"
ok = True
sv = (J / "munition/ServerVel.java").read_text(encoding="utf-8")
ok &= sv.count("!e.level().isClientSide()") == 2
for f in sorted((J / "bread/procedures").glob("*trail*.java")):
    if f.name.startswith("CountermeasureT"):
        continue
    if re.search(r"\.setDeltaMovement\(", f.read_text(encoding="utf-8")):
        ok = False
        print("FAIL client-side velocity write left in", f.name)
fp = (J / "flight/FlightPublisher.java").read_text(encoding="utf-8")
ok &= "if (missile.level() != null && missile.level().isClientSide()) return;" in fp.split("public static void apply(")[1][:600]
print(("PASS" if ok else "FAIL") + " client_velocity_authority")
sys.exit(0 if ok else 1)
