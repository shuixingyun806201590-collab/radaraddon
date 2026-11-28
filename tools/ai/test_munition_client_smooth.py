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
    "delayTarget = Math.max(2.0, Math.min(12.0, serverTick-currentTick+1.0))" in t and "clock-delayAt(clock)" in t,
    "double time = track.presentationTime(sampleTime(0));" in d,
    "track.sample(track.presentationTime(sampleTime(0)));" in d and "track.sample(track.presentationTime(clock));" in d,
    "partialTick - 2.0" not in d,
    "CLOCK.observe(packet.tick(), clientTicks);" in d and "CLOCK.advance();" in d and "CLOCK.at(partialTick)" in d,
))
print(("PASS" if ok else "FAIL") + " munition_client_smooth")
sys.exit(0 if ok else 1)
