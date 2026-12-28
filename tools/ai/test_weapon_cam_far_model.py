#!/usr/bin/env python3
"""WCAM-1 (user 11-04): weapon camera (B) - the round's model vanished once it flew out of client entity range.

Fix: WeaponCamProxy draws a detached copy of the remembered EntityType at the dead-reckoned server pose
(MissileChaseStatePacket, unchanged) while the client has no live entity; real entity back -> proxy off.

1. Production WeaponCamProxyRules / WeaponCamProxyRotation compiled and driven offline:
   draw/clear truth table, dead reckoning == the camera's own formula, angle extrapolation, rotation-convention learning.
2. Wiring guards on the real client sources (hooks, own buffer, never added to the level, packet untouched).
3. Mutants of the pure classes and of the wiring must fail.
Minecraft-dependent classes (WeaponCamProxy itself) are NOT compiled here: gradle compile / in-game pending.
Run: python tools/ai/test_weapon_cam_far_model.py
"""
import math
import re
import subprocess
import sys
import tempfile
from pathlib import Path

from test_munition_terrain import java_tools

ROOT = Path(__file__).resolve().parents[2]
CLIENT = ROOT / "src/main/java/com/yourname/radaraddon/client"
RULES = CLIENT / "WeaponCamProxyRules.java"
ROT = CLIENT / "WeaponCamProxyRotation.java"

DRIVER = r'''package com.yourname.radaraddon.client;
public class FarModelDriver {
  static int fails = 0;
  static void check(boolean ok, String what) { if (!ok) { fails++; System.out.println("FAIL " + what); } }
  static boolean near(double a, double b, double eps) { return Math.abs(a - b) <= eps; }
  static double angErr(double a, double b) { return Math.abs(WeaponCamProxyRules.wrapDegrees(a - b)); }
  static float lookYaw(double x, double z) { return (float) Math.toDegrees(Math.atan2(-x, z)); }
  static float lookPitch(double x, double y, double z) { return (float) Math.toDegrees(Math.atan2(-y, Math.sqrt(x * x + z * z))); }
  public static void main(String[] a) {
    long F = 100_000_000L;
    // The publish gate has no independent wall-clock timeout. The camera owns the lifetime.
    for(int mask=0;mask<32;mask++) {
      boolean follow=(mask&1)!=0, linger=(mask&2)!=0, live=(mask&4)!=0, pose=(mask&8)!=0, type=(mask&16)!=0;
      check(WeaponCamProxyRules.canPublish(follow,linger,live,pose,type)==(mask==25), "publish gate #"+mask);
    }
    // --- dead reckoning: same formula as computeFollowCamera (cur + (cur-prev) * 1e9/max(40ms,gap) * clamp(age,0,.25))
    java.util.Random r = new java.util.Random(11);
    for (int i = 0; i < 400; i++) {
      double x = r.nextDouble() * 4000 - 2000, y = r.nextDouble() * 300, z = r.nextDouble() * 4000 - 2000;
      double px = x - r.nextDouble() * 60 + 30, py = y - r.nextDouble() * 10 + 5, pz = z - r.nextDouble() * 60 + 30;
      long gap = 10_000_000L + (long) (r.nextDouble() * 600_000_000L);
      long age = (long) (r.nextDouble() * 600_000_000L) - 50_000_000L;
      double[] p = WeaponCamProxyRules.deadReckon(x, y, z, px, py, pz, true, gap, age);
      double k = 1.0e9 / Math.max(40_000_000L, gap), t = Math.max(0.0, Math.min(0.25, age / 1.0e9));
      check(p[0] == x + (x - px) * k * t && p[1] == y + (y - py) * k * t && p[2] == z + (z - pz) * k * t, "dead reckon == camera formula #" + i);
    }
    double[] one = WeaponCamProxyRules.deadReckon(5, 6, 7, 1, 1, 1, false, F, F);
    check(one[0] == 5 && one[1] == 6 && one[2] == 7, "single pose: stays on it");
    double[] mid = WeaponCamProxyRules.deadReckon(10, 0, 0, 0, 0, 0, true, F, F / 2);
    check(near(mid[0], 15, 1e-9), "half a gap after the pose: half a step ahead");
    double[] far = WeaponCamProxyRules.deadReckon(10, 0, 0, 0, 0, 0, true, F, 2_000_000_000L);
    check(near(far[0], 35, 1e-9), "never more than 0.25 s ahead");
    double[] v = WeaponCamProxyRules.velocityPerTick(10, 0, 0, 0, 0, 0, true, F);
    check(near(v[0], 5, 1e-9), "velocity per tick (10 blocks / 2 ticks)");
    // --- angle extrapolation across +-180
    check(angErr(WeaponCamProxyRules.extrapolateAngle(170f, 178f, F, F), -174) < 1e-3, "yaw keeps turning across 180");
    check(angErr(WeaponCamProxyRules.extrapolateAngle(170f, 178f, 0, F), 178) < 1e-3, "at pose arrival: newest yaw");
    check(angErr(WeaponCamProxyRules.extrapolateAngle(170f, 178f, 10 * F, F), -174) < 1e-3, "at most one gap of extra turn");
    check(angErr(WeaponCamProxyRules.extrapolateAngle(-175f, 175f, F, F), 165) < 1e-3, "short way round the other direction");
    check(angErr(WeaponCamProxyRules.extrapolateAngle(-175f, 175f, F / 2, F), 170) < 1e-3, "half a gap: half the turn, the short way");
    float w = WeaponCamProxyRules.extrapolateAngle(170f, 178f, F, F);
    check(w >= -180f && w < 180f, "extrapolated yaw stays in [-180, 180)");
    // --- rotation conventions
    check(WeaponCamProxyRotation.PROJECTILE.yawSign == -1 && WeaponCamProxyRotation.PROJECTILE.pitchSign == -1, "vanilla Projectile default: both negated");
    int[][] conv = {{-1, 0, -1}, {1, 0, 1}, {-1, 90, -1}, {1, 180, 1}, {-1, -90, 1}, {1, 90, -1}};
    for (int[] c : conv) {
      WeaponCamProxyRotation guess = c[0] < 0 ? WeaponCamProxyRotation.LOOK : WeaponCamProxyRotation.PROJECTILE;
      WeaponCamProxyRotation learned = guess;
      for (int i = 0; i < 40; i++) {
        double dx = r.nextDouble() * 2 - 1, dy = r.nextDouble() * 1.4 - .7, dz = r.nextDouble() * 2 - 1;
        float ly = lookYaw(dx, dz), lp = lookPitch(dx, dy, dz);
        float ey = (float) WeaponCamProxyRules.wrapDegrees(c[0] * ly + c[1] + r.nextGaussian() * 2), ep = (float) (c[2] * lp + r.nextGaussian() * 2);
        learned = learned.learn(ey, ep, ly, lp);
      }
      check(learned.learned && learned.yawSign == c[0] && angErr(learned.yawOff, c[1]) < 1e-3 && learned.pitchSign == c[2],
          "learns convention sign=" + c[0] + " off=" + c[1] + " pitch=" + c[2] + " got " + learned.yawSign + "/" + learned.yawOff + "/" + learned.pitchSign);
      for (int i = 0; i < 50; i++) {
        double dx = r.nextDouble() * 2 - 1, dy = r.nextDouble() * 1.4 - .7, dz = r.nextDouble() * 2 - 1;
        float ly = lookYaw(dx, dz), lp = lookPitch(dx, dy, dz);
        check(angErr(learned.yaw(ly), c[0] * ly + c[1]) < 1e-3 && near(learned.pitch(lp), c[2] * lp, 1e-3), "applies learned convention");
      }
    }
    WeaponCamProxyRotation keep = WeaponCamProxyRotation.PROJECTILE.learn(0f, 0f, 0f, 0f);
    check(keep == WeaponCamProxyRotation.PROJECTILE, "yaw 0 / level flight: ambiguous, keeps the default");
    WeaponCamProxyRotation flat = WeaponCamProxyRotation.LOOK.learn(-30f, -5f, -30f, 5f);
    check(flat.yawSign == 1 && flat.pitchSign == 1, "near-level flight (5 deg) does not flip the pitch sign");
    WeaponCamProxyRotation noise = WeaponCamProxyRotation.LOOK.learn(45f, 0f, 10f, 0f);
    check(noise == WeaponCamProxyRotation.LOOK, "a sample that fits no convention is ignored");
    WeaponCamProxyRotation loose = WeaponCamProxyRotation.LOOK.learn(38f, 0f, 10f, 0f);
    check(loose == WeaponCamProxyRotation.LOOK, "28 deg off the best convention is not a fit");
    System.out.println(fails == 0 ? "DRIVER OK" : ("DRIVER FAILS " + fails));
    System.exit(fails == 0 ? 0 : 1);
  }
}
'''

fails = 0


def check(ok, what):
    global fails
    print(("PASS " if ok else "FAIL ") + what)
    if not ok:
        fails += 1


def run_driver(rules_src, rot_src, quiet=False):
    javac, java = java_tools()
    with tempfile.TemporaryDirectory() as tmp:
        d = Path(tmp) / "src/com/yourname/radaraddon/client"
        d.mkdir(parents=True)
        (d / "WeaponCamProxyRules.java").write_text(rules_src, encoding="utf-8")
        (d / "WeaponCamProxyRotation.java").write_text(rot_src, encoding="utf-8")
        (d / "FarModelDriver.java").write_text(DRIVER, encoding="utf-8")
        out = Path(tmp) / "classes"
        c = subprocess.run([javac, "-encoding", "UTF-8", "-d", str(out), *map(str, d.glob("*.java"))], capture_output=True, text=True)
        if c.returncode != 0:
            if not quiet:
                print(c.stderr)
            return False, "compile error"
        p = subprocess.run([java, "-cp", str(out), "com.yourname.radaraddon.client.FarModelDriver"], capture_output=True, text=True)
        if not quiet:
            print(p.stdout.strip())
        return p.returncode == 0, p.stdout.strip().splitlines()[-1] if p.stdout.strip() else "no output"


rules = RULES.read_text(encoding="utf-8")
rot = ROT.read_text(encoding="utf-8")
ok, _ = run_driver(rules, rot)
check(ok, "production rules/rotation: truth table, dead reckoning, angles, conventions")

# --- wiring on the real sources
cam = (CLIENT / "MissileChaseCamController.java").read_text(encoding="utf-8")
proxy = (CLIENT / "WeaponCamProxy.java").read_text(encoding="utf-8")
md = (CLIENT / "MunitionDisplay.java").read_text(encoding="utf-8")
echo = (CLIENT / "WeaponEchoDisplay.java").read_text(encoding="utf-8")
pkt = (ROOT / "src/main/java/com/yourname/radaraddon/network/MissileChaseStatePacket.java").read_text(encoding="utf-8")
mem = (CLIENT / "WeaponCamProxyMemory.java").read_text(encoding="utf-8")


def body(text, sig):
    start = text.index(sig)
    depth, i = 0, text.index("{", start)
    while True:
        if text[i] == "{":
            depth += 1
        elif text[i] == "}":
            depth -= 1
            if depth == 0:
                return text[start:i + 1]
        i += 1


def wiring(cam, proxy, md):
    res = []
    angles = body(cam, "public static void onCameraAngles(")
    res.append(("if (isFollowView()) publishFarProxy(); else WeaponCamProxy.hide();" in angles, "controller publishes the far pose every frame (hides outside the follow view)"))
    pub = body(cam, "private static void publishFarProxy()")
    res.append(("WeaponCamProxyRules.deadReckon(serverX, serverY, serverZ, serverPX, serverPY, serverPZ, hasPrevServer, poseGapNs, age)" in pub
                and "hdgPoseNs <= 0L ? Long.MAX_VALUE" in pub, "proxy pose = the camera's dead-reckoned server pose; no pose time -> not fresh"))
    res.append(("m.isAlive() && !m.isRemoved()" in pub and "targetId.equals(m.getUUID())" in pub, "client entity check matches computeFollowCamera"))
    res.append(("lingerTicks > 0" in pub, "linger passed through"))
    fc = body(cam, "private static void computeFollowCamera(float pt)")
    res.append(("Mth.clamp((now - hdgPoseNs) / 1.0e9, 0.0, 0.25)" in fc and "Math.max(40_000_000L, poseGapNs)" in fc,
                "camera still dead-reckons with the same constants (0.25 s, 40 ms)"))
    res.append(("WeaponCamProxy" not in fc, "computeFollowCamera untouched (OBS-03 bit-equivalence harness)"))
    for sig, what in (("public static void exit()", "exit"), ("private static void beginLinger()", "linger (dead round)"),
                      ("private static void beginNoSignal(String reason)", "no-signal"),
                      ("private static void bindTarget(", "switch target"), ("public static void onLogout(", "logout")):
        res.append(("WeaponCamProxy.hide();" in body(cam, sig), f"proxy cleared on {what}"))
    tick = body(cam, "public static void onClientTick(TickEvent.ClientTickEvent event)")
    res.append(("WeaponCamProxy.remember(missile);" in tick.split("sawLiveMissile = true;")[1][:200], "live round: type / data / rotation remembered every tick"))
    res.append(("@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT)" in proxy and "public final class WeaponCamProxy" in proxy, "top-level client event class"))
    res.append((len(re.findall(r"\bclass\s+\w+", proxy)) == 1 and not re.search(r"new [\w.<>?, ]+\([^;]*\)\s*\{", proxy) and "switch (" not in proxy,
                "no inner / anonymous classes or enum switch maps in the event class"))
    res.append(("MultiBufferSource.immediate(new BufferBuilder(" in proxy and "BUFFERS.endBatch()" in proxy, "own buffer source, flushed every frame"))
    res.append(("RenderLevelStageEvent.Stage.AFTER_ENTITIES" in proxy, "drawn at AFTER_ENTITIES"))
    res.append(("VS2ReflectionHelper.isLiveMinecraftLevel(mc.level)" in proxy, "FakeLevel guard before creating / drawing"))
    res.append(("m.type.create(mc.level);" in proxy and not re.search(r"addFreshEntity|putNonPlayerEntity|addEntity\(|\.spawn\(", proxy),
                "proxy created from the remembered type and never added to the level"))
    res.append(("getEntityRenderDispatcher().getRenderer(e).render(" in proxy, "drawn by the type's own renderer"))
    res.append(("assignValues(m.data)" in proxy and "getNonDefaultValues()" in proxy, "synced look copied from the last live copy"))
    res.append(("e instanceof Projectile ? WeaponCamProxyRotation.PROJECTILE : WeaponCamProxyRotation.LOOK" in proxy and "m.rotation.learn(" in proxy,
                "rotation convention: default by class, learned from the live entity"))
    res.append(("py - e.getBbHeight() * 0.45" in proxy, "server pose is the body centre (+0.45 h): proxy foot moved back down"))
    res.append(("EntityJoinLevelEvent" in proxy and "event.getLevel().isClientSide()" in proxy and "LIVE.put(" in proxy,
                "type remembered as soon as the round joins the client (covers far-bound enterFar slots)"))
    submit = body(proxy, "public static void onRender(")
    publish = body(proxy, "public static void publish(")
    res.append(("LIVE.get(shownId)" in body(proxy,"private static boolean showing") and "mc.level.getEntity(live.getId()) == live" in proxy,
                "a rejoined UUID with a new entity id suppresses its old proxy immediately"))
    res.append(("MunitionDisplay.drawsDetached(shownId)" in submit and "EventPriority.LOW" in proxy
                and "track.submittedPass == renderPass" in body(md, "public static boolean drawsDetached(")
                and "drawsDetached" not in publish, "fallback is gated on this pass's actual detached draw"))
    res.append(("WeaponEchoDisplay.drawsDetached(shownId)" in submit and "WeaponEchoDisplay.cameraModel(id)" in publish
                and echo.index("NATIVE.contains(entry.getKey())") < echo.index("FarMunitionPass.beyond(")
                and echo.index("getRenderer(e).render(") < echo.index("submittedFollow=watching"), "unmigrated echo obeys the same ownership order"))
    res.append(("MunitionDisplay.cameraModel(id)" in publish and "LightTexture.FULL_BRIGHT" not in proxy+md+echo,
                "snapshot UUID supplies a missing type and lighting is not emissive"))
    res.append(("PUBLISH_STALE_NS" not in proxy and "MissileChaseCamController.isFollowView()" in body(proxy,"private static boolean showing")
                and "!MunitionDisplay.finished(shownId)" in proxy and "++serverMissTicks >= SERVER_MISS_LIMIT" in tick
                and "hasServerPose || tp != null" in pub, "hold through jitter until the camera times out or the round terminates"))
    res.append(("!isFollowView()" in body(cam,"public static boolean isThermalSeeker()")
                and "if (isFollowView()) eoSmoothZoom = 1f" in body(cam,"public static void onFov(")
                and "!sessionMitl" in body(cam,"private static void rememberView()"), "B is a colour view at 1x and preserves seeker memory"))
    res.append(("MunitionTypes.CATALOG.byEntity(e)" in proxy and "OrdinanceTrail.logical(om, axis)" in proxy and "Rocket_trailProcedure.visual(" in proxy,
                "trail: catalog rounds reuse the far-proxy visual styles"))
    res.append(("!old.equals(watching)" in proxy and "SEEN.size() > MEMORY" in proxy, "bounded memory never evicts the round being followed"))
    return res


for ok, what in wiring(cam, proxy, md):
    check(ok, what)
check("public final class WeaponCamProxyMemory" in mem, "memory is a top-level class")
check("public final class WeaponCamProxyRules" in rules and "import net.minecraft" not in rules and "import net.minecraft" not in rot,
      "pure rule classes: top-level, no Minecraft imports")
base = subprocess.run(["git", "-C", str(ROOT), "show", "origin/integrate-20261014:src/main/java/com/yourname/radaraddon/network/MissileChaseStatePacket.java"],
                      capture_output=True, text=True, encoding="utf-8")
check(base.returncode == 0 and base.stdout == pkt, "MissileChaseStatePacket unchanged (no protocol change)")

# --- mutants: pure classes
MUTANTS = [
    ("clientLive ignored (double model)", RULES, "&& !clientLive", ""),
    ("exited or MITL still drawn", RULES, "return followView &&", "return"),
    ("linger still drawn", RULES, "&& !lingering", ""),
    ("no pose yet", RULES, "&& hasPose", ""),
    ("unknown type drawn", RULES, "&& typeKnown", ""),
    ("dead reckon unclamped", RULES, "clamp(ageNs / 1.0e9, 0.0, MAX_AHEAD_S)", "Math.max(0.0, ageNs / 1.0e9)"),
    ("dead reckon wrong gap floor", RULES, "Math.max(MIN_GAP_NS, gapNs);\n        double age", "Math.max(1L, gapNs);\n        double age"),
    ("angle not wrapped", RULES, "return (float) wrapDegrees(newest + wrapDegrees(newest - older) * t);", "return (float) (newest + (newest - older) * t);"),
    ("projectile default not negated", ROT, "PROJECTILE = new WeaponCamProxyRotation(-1, 0f, -1, false)", "PROJECTILE = new WeaponCamProxyRotation(1, 0f, 1, false)"),
    ("offset not quantised", ROT, "yo = quarter(entYaw - ys * lookYaw);", "yo = (float) WeaponCamProxyRules.wrapDegrees(entYaw - ys * lookYaw);"),
    ("loose fit threshold", ROT, "YAW_FIT = 12.0", "YAW_FIT = 40.0"),
    ("no ambiguity margin", ROT, "&& other - best > YAW_MARGIN", ""),
    ("pitch learned when flat", ROT, "if (Math.abs(lookPitch) >= PITCH_MIN) {", "if (true) {"),
    ("pitch sign ignored", ROT, "return pitchSign * lookPitch;", "return lookPitch;"),
]
for name, path, old, new in MUTANTS:
    src = rules if path == RULES else rot
    if old not in src:
        check(False, f"mutant '{name}': anchor missing")
        continue
    mut = src.replace(old, new, 1)
    ok, last = run_driver(mut if path == RULES else rules, mut if path == ROT else rot, quiet=True)
    check(not ok, f"mutant '{name}' caught ({last})")

# --- mutants: wiring
WIRE_MUTANTS = [
    ("exit does not clear", "cam", "        targetEntityId = -1;\n        WeaponCamProxy.hide();\n        discardCamera();", "        targetEntityId = -1;\n        discardCamera();"),
    ("linger does not clear", "cam", "        lingerTicks = LINGER_TICKS;\n        WeaponCamProxy.hide();", "        lingerTicks = LINGER_TICKS;"),
    ("live round not remembered", "cam", "            WeaponCamProxy.remember(missile);", ""),
    ("publish dropped", "cam", "if (isFollowView()) publishFarProxy(); else WeaponCamProxy.hide();", ""),
    ("proxy added to the world", "proxy", "            made.setUUID(shownId);", "            made.setUUID(shownId);\n            mc.level.addEntity(made);"),
    ("FakeLevel guard dropped", "proxy", "VS2ReflectionHelper.isLiveMinecraftLevel(mc.level)", "mc.level != null"),
    ("shared buffer", "proxy", "MultiBufferSource.immediate(new BufferBuilder(65536))", "Minecraft.getInstance().renderBuffers().bufferSource()"),
    ("MunitionDisplay overlap", "proxy", "MunitionDisplay.drawsDetached(shownId)", "false"),
    ("rejoined native missed", "proxy", "LIVE.get(shownId)", "null"),
    ("echo overlap", "proxy", "WeaponEchoDisplay.drawsDetached(shownId)", "false"),
    ("stale draw stamp", "proxy", "EventPriority.LOW", "EventPriority.HIGH"),
    ("lost type fallback", "proxy", "MunitionDisplay.cameraModel(id)", "null"),
    ("exploded round still drawn", "proxy", "!MunitionDisplay.finished(shownId)", "true"),
    ("B inherits thermal", "cam", "active && !isFollowView() && noSignalTicks", "active && noSignalTicks"),
    ("B inherits zoom", "cam", "if (isFollowView()) eoSmoothZoom = 1f", ""),
    ("followed round evictable", "proxy", " && !old.equals(watching)", ""),
]
for name, which, old, new in WIRE_MUTANTS:
    c, p = cam, proxy
    if which == "cam":
        if old not in c:
            check(False, f"wiring mutant '{name}': anchor missing"); continue
        c = c.replace(old, new, 1)
    else:
        if old not in p:
            check(False, f"wiring mutant '{name}': anchor missing"); continue
        p = p.replace(old, new, 1)
    check(not all(ok for ok, _ in wiring(c, p, md)), f"wiring mutant '{name}' caught")

print("ALL PASS (WeaponCamProxy MC compile / in-game NOT_RUN)" if fails == 0 else f"FAILED {fails}")
sys.exit(1 if fails else 0)
