"""EO pod in third person + pod pre-cue (user 10-21 screenshot: pod HUD over a third-person view of the aircraft, and
the rack seeker tile also from behind).

Faults: (1) the pod set first person only on entry; F5 or a vehicle mod switching the view afterwards put the camera
behind the pod's camera entity; (2) every seeker / camera feed capture called GameRenderer.renderLevel, which places
the camera from the player's view mode, so in third person the feed was taken from behind its fake lens.
Feature: the pre-cue key marks the point under the crosshair outside the pod; the pod opens stabilised on it.
Source contracts (no game here). Run: python tools/ai/test_eo_third_person_precue.py
"""
from pathlib import Path
import json
import sys

ROOT = Path(__file__).resolve().parents[2]
C = ROOT / "src/main/java/com/yourname/radaraddon/client"
POD = (C / "LaserPodClientController.java").read_text(encoding="utf-8")
FIX = (C / "display/FeedCaptureEyeFix.java").read_text(encoding="utf-8")
CUE = (C / "eo/EoPreCue.java").read_text(encoding="utf-8")
KEYS = (C / "eo/EoKeys.java").read_text(encoding="utf-8")
PASS = FAIL = 0


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


# 1. pod view stays first person
hold = POD.split("private static void holdFirstPerson() {")[1].split("\n    }\n")[0]
check("isActive && mc.options.getCameraType() != CameraType.FIRST_PERSON" in hold and "setCameraType(CameraType.FIRST_PERSON)" in hold,
      "pod forces first person while active")
tick = POD.split("public static void onClientTick(TickEvent.ClientTickEvent event) {")[1][:200]
check("holdFirstPerson();" in tick, "every client tick (after F5 is handled)")
check("event.phase == TickEvent.Phase.START) holdFirstPerson();" in POD, "and before every frame (vehicle mods)")
check("if (savedCameraType != null) mc.options.setCameraType(savedCameraType);" in POD, "the player's own view comes back on exit")

# 2. feed captures render in first person, then restore
begin = FIX.split("public static void beginCapture(Minecraft mc, String source) {")[1].split("\n    }\n")[0]
end = FIX.split("public static void restoreAfterCapture(Minecraft mc, @Nullable Entity prevCam) {")[1].split("\n    }\n")[0]
check("if (savedCameraType == null) savedCameraType = mc.options.getCameraType();" in begin
      and "setCameraType(net.minecraft.client.CameraType.FIRST_PERSON)" in begin, "capture switches to first person (keeps the first saved mode)")
check(end.index("setCameraType(savedCameraType)") < end.index("Entity back =") and "savedCameraType = null;" in end,
      "restore puts the mode back before anything can return early")
for name in ("WingmanEoFeedCapture", "RcwsFeedCapture", "DesignatorFeedCapture", "FcrBarrelFeedCapture",
             "PeriscopeFeedCapture", "MissileChaseFeedCapture"):
    src = (C / f"display/{name}.java").read_text(encoding="utf-8")
    check(src.count("FeedCaptureEyeFix.beginCapture") == 1 and src.count("FeedCaptureEyeFix.restoreAfterCapture") == 1,
          f"{name}: every capture is paired begin/restore (rack seeker tile = MissileChaseFeedCapture)")

# 3. pre-cue
check('PRECUE = key(' in KEYS and "GLFW.GLFW_KEY_PERIOD" in KEYS.split("PRECUE")[1][:200] and "RACK_SEEKER, PRECUE}" in KEYS,
      "pre-cue key ('.', free by default) registered")
cue = CUE.split("private static void cue(Minecraft mc) {")[1].split("\n    }\n")[0]
check("cam.getPosition()" in cue and "cam.getLookVector()" in cue, "ray from the camera along the screen crosshair (first or third person)")
# user 10-22: only where the crosshair points, not what is under it (DH scenery far below has no loaded blocks)
check("WorldShipRayClip" not in CUE and "eo_precue.miss" not in CUE and "point = from.add(dir.scale(range));" in cue,
      "the cue is the crosshair direction; no block ray, never refused")
def rng(cam_y, dir_y, sea=63.0):
    if dir_y > -1e-3: return 5000.0
    return max(200.0, min(5000.0, (cam_y - sea) / -dir_y))
check("return Math.max(MIN_RANGE, Math.min(max, (camY - seaLevel) / -dirY));" in CUE and "MIN_RANGE = 200.0" in CUE
      and rng(563, -0.5) == 1000 and rng(263, 0.2) == 5000 and rng(100, -0.99) == 200 and rng(2063, -0.1) == 5000,
      "point where the crosshair meets sea level, 200 m to the lase range (level or upward: the lase range)")
check("!LaserPodClientController.isActive()" in CUE.split("onClientTick")[1][:600], "only outside the pod")
ent = POD.split("public static void enter(BlockPos pos, int faceX, int faceZ, float zoom, float yaw, float pitch,\n                             long lock, boolean lase, int wingmanId, BlockPos localPod) {")[1].split("\n    }\n")[0]
check("EoPreCue.take()" in ent and "stabPoint = preCue;" in ent and "stabEnabled = true;" in ent, "entering the pod opens stabilised on the cue")
check(ent.index("stabEnabled = !onWingman;") < ent.index("EoPreCue.take()"), "the cue overrides the entry defaults (also on a wingman)")
check("preCueAimPending && EoClientSession.ready()" in POD and "preCueAimPending = false;" in POD,
      "the server gets the new sight once the EO session is up")
check("TTL_MS" in CUE and "point = null;" in CUE, "an unused cue expires / clears")
for lang in ("zh_cn", "en_us"):
    d = json.loads((ROOT / f"src/main/resources/assets/radaraddon/lang/{lang}.json").read_text(encoding="utf-8"))
    check("message.radaraddon.eo_precue.set" in d and "message.radaraddon.eo_precue.miss" in d, f"{lang} strings")

print(f"{'PASS' if FAIL == 0 else 'FAIL'} eo_third_person_precue {PASS} passed, {FAIL} failed")
sys.exit(1 if FAIL else 0)
