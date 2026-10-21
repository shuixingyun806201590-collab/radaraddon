"""Managed rounds (bombs, glide bombs...) twitching on the client (10-21, client jar):
far rounds get a snapshot every 2/10 ticks but were sampled 2 ticks behind -> extrapolate, snap back;
the server/client clock was hard-reset on every newer packet -> sample time rewound on uneven arrival.
Run: python tools/ai/test_munition_client_smooth.py
"""
from pathlib import Path
import sys

C = Path(__file__).resolve().parents[2] / "src/main/java/com/yourname/radaraddon/client"
d = (C / "MunitionDisplay.java").read_text(encoding="utf-8")
t = (C / "MunitionDisplayTrack.java").read_text(encoding="utf-8")
ok = all((
    "Math.max(2.0, Math.min(12.0, spacing + 1.0))" in t and "double delay()" in t,
    "double time = sampleTime(0) - track.delay();" in d,
    "track.sample(sampleTime(0) - track.delay());" in d and "track.sample(time - track.delay());" in d,
    "partialTick - 2.0" not in d,
    "Math.abs(estimate - clockOffset) > CLOCK_RESYNC" in d and "clockOffset += (estimate - clockOffset) * CLOCK_FOLLOW;" in d,
))
print(("PASS" if ok else "FAIL") + " munition_client_smooth")
sys.exit(0 if ok else 1)
