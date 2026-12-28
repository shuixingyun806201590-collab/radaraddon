"""Weapon camera (user 10-22, WT / WoWS style follow cam): wiring and behaviour guards on the real sources."""
import json
import pathlib
import re
import sys

ROOT = pathlib.Path(__file__).resolve().parents[2]
J = ROOT / "src/main/java/com/yourname/radaraddon"
FAILS = []


def check(ok, why):
    print(("PASS " if ok else "FAIL ") + why)
    if not ok:
        FAILS.append(why)


rd = lambda rel: (J / rel).read_text(encoding="utf-8")
cam = rd("client/MissileChaseCamController.java")
keys = rd("client/WeaponCamKeys.java")
kb = rd("client/KeyBindings.java")
cfg = rd("client/eo/EoTgpClientConfig.java")
mouse = rd("client/eo/EoMouseInput.java")
# OBS-03 M0: follow math moved to the shared WeaponChaseRig, camera ownership/position helpers to their own classes
rig = rd("client/WeaponChaseRig.java")
own = rd("client/CameraOwnership.java")
campos = rd("client/CameraPositions.java")

# key + options
check('"key.radaraddon.weapon_cam"' in kb and "GLFW.GLFW_KEY_B" in kb.split("WEAPON_CAM")[1][:200] and "event.register(WEAPON_CAM);" in kb, "B key mapping registered (rebindable)")
for lang in ("en_us", "zh_cn"):
    data = json.loads((ROOT / f"src/main/resources/assets/radaraddon/lang/{lang}.json").read_text(encoding="utf-8"))
    check("key.radaraddon.weapon_cam" in data, f"{lang} names the key")
check('define("autoFollow", false)' in cfg and "weaponCamAuto()" in cfg and "setWeaponCamAuto(" in cfg, "auto-follow is a client option, default off")
check("Screen.hasShiftDown()" in keys and "setWeaponCamAuto(on)" in keys, "Shift+B toggles auto-follow")
check("MissileChaseCamController.enterLatestOwn();" in keys and "if (MissileChaseCamController.isFollowView()) { MissileChaseCamController.exit(); takeOffLock(); return; }" in keys, "B follows the newest own weapon, B again returns")
check("return CameraOwnership.weaponCamFree(mc);" in keys.split("static boolean free(Minecraft mc)")[1][:120], "B key uses the shared camera-ownership rule")
free = own.split("public static boolean weaponCamFree(Minecraft mc)")[1].split("}")[0]
check("HeadTrackRenderer" not in free and "SonarHudController" not in free, "radar HUD / sonar do not block the weapon camera (flying needs them, user 10-22)")
check("!DesignatorRtsHudRenderer.rtsModeActive" in free and "!LaserPodClientController.isActive()" in free, "camera views (pod, designator RTS, periscope) still keep the key")
check("if (lockView() && !MissileChaseCamController.hasOwnInFlight()) return;" in keys, "with the radar HUD up, B stays the lock until a weapon of yours is in flight")
check(keys.count("takeOffLock();") >= 3 and "while (KeyBindings.HEADTRACK_LOCK.consumeClick()) {}" in keys, "a B used by the weapon camera is taken off the radar lock (enter, exit, Shift+B)")
check("priority = net.minecraftforge.eventbus.api.EventPriority.HIGH" in keys, "weapon camera key tick runs before the HUD lock tick")
check('ObfuscationReflectionHelper.findMethod(Camera.class, "m_90584_"' in campos and "CameraPositions.set(camera, tip);" in cam, "camera position set through SRG m_90584_ (VS 2.3 has no setPositionVS; 'setPosition' is dev-only)")
check("Mth.clamp((now - hdgPoseNs) / 1.0e9, 0.0, 0.25)" in cam and "poseGapNs = posePeriods * poseBaseNs;" in cam, "far rounds: dead-reckoned from the newest pose at the measured pose rate, at most 0.25 s ahead (user 10-22: 卡顿不丝滑)")
check("if (glide) offset = ahead.subtract(p);" in rig and "offset = offset.scale(1.0 - k(dt, TAU_BLEND));" in rig and "if (SOURCE.switched()) RIG.glideOnce();" in cam and "RIG.follow(now, dt, p, v, velS, size, clip)" in cam, "the tracked point is the measured round; a source switch fades out as an offset (WCAM-2/3, no jumps)")
check("EntityJoinLevelEvent" in keys and "event.getLevel().isClientSide()" in keys and "MitlFlightRoster.ownedByLocal(w)" in keys and "pendingTicks = 2;" in keys,
      "auto-follow: own launch on the client, entered once it left the rail")
check("@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT)" in keys and "public final class WeaponCamKeys" in keys, "top-level client event class")

# behaviour
check("MissileChaseCamController.orbitMouse(yaw * 0.15, pitch * 0.15)" in mouse, "mouse looks around in the weapon camera (player keeps its heading)")
check("|| isFollowView()) return;" in cam.split("onMovementInput")[1][:300], "keyboard still flies the player / vehicle while following")
check("if (!isFollowView()) {   // the weapon camera leaves the player" in cam, "no velocity zeroing or look freeze while following")
upd = cam.split("private static void updateCamera()")[1][:500]
check("if (isFollowView())" in upd and "mc.setCameraEntity(mc.player)" in upd, "player stays the camera entity (vanilla only applies input when the player is the camera)")
check("if (mc.player != null && !wasFollow)" in cam, "returning from a follow does not snap the player's look back")
fc = cam.split("private static void computeFollowCamera(float pt)")[1].split("private static void setFollowPose")[0]
check("k(dt, TAU_DIR)" in rig and "TAU_DIR = 0.35" in rig and "camera = point.add(back.scale(d));" in rig and "up.scale(LIFT).subtract(view)" in rig, "WCAM-3 WT/WoWS: lazy chase heading (0.35 s), camera rigid on the round (no positional lag)")
check("nowNs - orbitInputNs > 1_000_000_000L" in rig and "TAU_ORBIT" in rig and "RIG.look(dYaw, dPitch, System.nanoTime());" in cam, "look-around eases back astern after 1 s hands-off")
check("ClipContext" in fc and "HitResult.Type.MISS" in fc and "Vec3 hit = clip.apply(point, full);" in rig and "free < clipDist ? free" in rig, "camera never goes through terrain (pulled in at once, let out slowly)")
check("MunitionSmoothing.modelPosition(m, pt)" in fc and "hdgPoseNs) / 1.0e9" in fc, "per-frame motion: live entity by partial tick, far rounds dead-reckoned between server poses")
check("if (isFollowView()) computeFollowCamera((float) event.getPartialTick());" in cam, "view computed every frame in ComputeCameraAngles")
check("LINGER_TICKS = 30" in cam and "else if (isFollowView()) beginLinger();" in cam and "if (--lingerTicks <= 0) exit();" in cam, "dead round: watch the blast 1.5 s, then back to the player")
check("RIG.target().distanceTo(mc.player.position()) < 160.0" in cam and "++goneTicks >= 3" in cam, "a round that vanishes close by (no dead packet) also lingers")
check("distance = Mth.clamp(" in rig and "0.5f, 3f)" in rig and "RIG.zoom(event.getScrollDelta());" in cam, "scroll sets the chase distance")
check("VanillaGuiOverlay.CROSSHAIR.id()" in cam, "player crosshair hidden while following")
hud = cam.split("private static void drawFollowHud")[1][:2600]
check("速度" in hud and "高度" in hud and "距本机" in hud and "落地" in hud and "命中" in hud, "HUD: speed, altitude, range, time to ground, 命中 on the linger")
check("mc.screen instanceof net.minecraft.client.gui.screens.ChatScreen" in cam, "chat does not end the weapon camera")
# MITL untouched
check("if (mitl) mc.player.setDeltaMovement(Vec3.ZERO);" in cam and "beginNoSignal(\"pkt_dead\")" in cam, "MITL keeps its freeze and NO SIGNAL screen")
check(re.search(r"public static boolean isFollowView\(\) \{\s*return active && !sessionMitl && !mitlSteer && noSignalTicks <= 0;", cam) is not None, "follow view excludes MITL and the no-signal screen")

# user 10-22 "视角还在原地": a fresh server pose wins over a drifted client copy; diagnostic per session
src = rd("client/WeaponChaseSource.java")
check("SOURCE.select(now, pc != null, serverFresh, ps != null, pc != null && ps != null ? pc.distanceToSqr(ps) : 0.0)" in cam
      and "ENTER2 = 64.0 * 64.0" in src and "now - hdgPoseNs < 400_000_000L" in cam, "server pose wins when the client copy is stuck/lost (64 blocks, WCAM-2 hysteresis)")
check("[WeaponCam] id={} src={}" in cam and "followLogs < 15" in cam and "followLogs = 0;" in cam, "follow source logged, capped per session")

print(("FAILED: " + "; ".join(FAILS)) if FAILS else "ALL PASS")
sys.exit(1 if FAILS else 0)
