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
clock = (C / "MunitionFrameClock.java").read_text(encoding="utf-8")
echo = (C / "WeaponEchoDisplay.java").read_text(encoding="utf-8")
ok = all((
    "playout.observe(serverTick, receiptNanos, rate)" in t and "return playout.sample(clock)" in t,
    "track.tickTime(MunitionFrameClock.tickTime(0))" in d and "clock - playout.delay()" in t,
    "proxy.setPos(track.shownX, track.shownY, track.shownZ)" in d and "double at = track.presentationTime(clock);" in d
        and "track.sample(at);" in d and "track.present(at," in d,
    "partialTick - 2.0" not in d,
    all("MunitionFrameClock.observe(packet.tick());" in x and "MunitionFrameClock.present(" in x for x in (d,echo)),
    "CLOCK.advance();" in clock and "CLOCK.at(partial)" in clock,
))
print(("PASS" if ok else "FAIL") + " munition_client_smooth")
sys.exit(0 if ok else 1)
