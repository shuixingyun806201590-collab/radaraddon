"""Radar antenna rotation fixes (10-21).

Bugs: (1) activeDrive() expired STARE from getters on both sides (render too); the client's stale cmdGameTime
dropped STARE on its own and snapped back; (2) sendData() returned for every shipyard position, so dishes on ships
never synced; (3) heading->bearing ratio blew up near the axis; (4) client servo multiplied by ServerSpeedProvider
and pulled by clientAngleDiff, overshooting / fighting itself.
Source contracts + a small simulation of the clamped servo (no game here).
Run: python tools/ai/test_antenna_rotation.py
"""
from pathlib import Path
import sys

ROOT = Path(__file__).resolve().parents[2]
SRC = (ROOT / "src/main/java/com/yourname/radaraddon/block/entity/RadarAntennaBlockEntity.java").read_text(encoding="utf-8")
PASS = FAIL = 0


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


ad = SRC.split("private Drive activeDrive()")[1].split("}")[0]
check("return drive;" in ad and "restoreResume" not in ad and "sendData" not in ad, "activeDrive is a pure read")
es = SRC.split("private void expireStare()")[1].split("\n    }\n")[0]
check("!level.isClientSide" in es and "restoreResume();" in es, "stare expiry is server-only")
tick = SRC.split("public void tick() {")[1].split("super.tick();")[0]
check("expireStare();" in tick, "expiry runs from the server tick")
sd = SRC.split("public void sendData() {")[1].split("\n    }\n")[0]
check("100_000" not in sd and "posePending = true;" in sd, "ships sync; bursts are deferred, not dropped")
check("drive != Drive.IDLE && gt - lastPoseSend >= POSE_RESYNC" in tick and "posePending && gt - lastPoseSend >= POSE_SEND_GAP" in tick, "periodic resync + deferred send")
hd = SRC.split("private float headingDeltaToAngularSpeed(float headingDelta)")[1].split("\n    }\n")[0]
check("Math.abs(dh) < 0.05" in hd and hd.count("MAX_BEARING_STEP") >= 3, "degenerate ratio falls back 1:1 and is capped")
servo = SRC.split("float step = Mth.clamp(err, -maxStep, maxStep);")[1].split("public Drive driveMode()")[0]
check("ServerSpeedProvider.get()" not in servo.split("//")[0] and "clientAngleDiff" not in servo.replace("no clientAngleDiff pull", ""), "servo modes: no speed scaling, no diff pull")
check(SRC.count("ServerSpeedProvider.get()") == 1, "only open-loop SPIN keeps the server speed scale")

# simulation: both sides run the same clamped step toward the same target from different start angles
def run(angle, target, steps, max_step=6.0):
    for _ in range(steps):
        err = (target - angle + 180) % 360 - 180
        if abs(err) < .75:
            break
        angle += max(-max_step, min(max_step, err))
    return angle

server, client = run(10, 130, 40), run(25, 130, 40)
check(abs(server - 130) < .75 and abs(client - 130) < .75, "server and client land on the same stare heading without correction")
check(abs(run(0, 3.0, 1) - 3.0) < 1e-9, "a step never overshoots the target")

print(f"{'PASS' if FAIL == 0 else 'FAIL'} antenna_rotation {PASS} passed, {FAIL} failed")
sys.exit(1 if FAIL else 0)
