"""Server-log findings 10-20/10-21 (user upload): spam from our code.
- [AirborneRadar] sync found no block: 17k lines, three stale positions alternated past a "same as last" check.
- [FarCoord] discarded AiBoundFakePlayer: TAOV parks it at y=-999857, it was dumped every tick (6.8k lines).
- Mixin "Method overwrite conflict for radar$cl" on MixinCannonControllerTelDrive (missing @Unique).
Run: python tools/ai/test_log_spam_guards.py
"""
from pathlib import Path
import sys

J = Path(__file__).resolve().parents[2] / "src/main/java/com/yourname/radaraddon"
RS = (J / "network/RequestSyncPacket.java").read_text(encoding="utf-8")
FC = (J / "vs2/FarCoordEntityGuard.java").read_text(encoding="utf-8")
TD = (J / "mixin/taov/MixinCannonControllerTelDrive.java").read_text(encoding="utf-8")
PASS = FAIL = 0


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


miss = RS.split("private static void noteMiss(BlockPos pos) {")[1].split("\n    }\n")[0]
check("now - last < 60_000L" in miss and "MISSES.put(pos.immutable(), now)" in miss, "once a minute per missing position")
check("MISSES.size() > 256" in miss and "synchronized (MISSES)" in miss, "bounded, thread-safe")
fake = FC.split("private static void discardFake(Entity entity) {")[1].split("\n\t}\n")[0]
check(fake.index("FAKE_HANDLED.get(entity.getUUID())") < fake.index('getMethod("dump")'), "a fake player is handled once per 30 s")
check("seen - prior < 30_000L" in fake, "30 s window")
check("@Unique\n\tprivate static ClassLoader radar$cl() {" in TD, "radar$cl is @Unique (no overwrite conflict)")

print(f"{'PASS' if FAIL == 0 else 'FAIL'} log_spam_guards {PASS} passed, {FAIL} failed")
sys.exit(1 if FAIL else 0)
