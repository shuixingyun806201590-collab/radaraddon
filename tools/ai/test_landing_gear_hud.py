"""VW-1 R4: landing gear up/down from the airborne-radar HUD (key ' / GR button).

Source contracts (the client/server glue needs Minecraft; physics is unchanged and covered by
test_landing_gear_sim.py): key registered with a unique default, packet code 9 both ways and handled,
protocol bumped, lever ORed with the redstone retract (weight-on-wheels lock still applies downstream),
HUD swallow branch drains the key, new files are top-level only, lang keys present.
"""
import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java/com/yourname/radaraddon"
RES = ROOT / "src/main/resources/assets/radaraddon"
fails = []


def check(ok, label):
    print(("OK   " if ok else "FAIL ") + label)
    if not ok:
        fails.append(label)


def read(rel):
    return (SRC / rel).read_text(encoding="utf-8")


def code(text):
    return re.sub(r"/\*.*?\*/|//[^\n]*", "", text, flags=re.S)


kb = read("client/KeyBindings.java")
check(re.search(r'HUD_GEAR\s*=\s*new KeyMapping\(\s*"key\.radaraddon\.hud_gear",\s*InputConstants\.Type\.KEYSYM,\s*GLFW\.GLFW_KEY_APOSTROPHE', kb) is not None,
      "KeyBindings.HUD_GEAR defaults to ' (apostrophe)")
check("event.register(HUD_GEAR);" in kb, "HUD_GEAR registered")
uses = 0
for f in SRC.rglob("*.java"):
    uses += len(re.findall(r"GLFW_KEY_APOSTROPHE\b", code(f.read_text(encoding="utf-8"))))
check(uses == 1, f"' is not a default of any other radaraddon key ({uses} use)")

ht = read("client/screen/HeadTrackRenderer.java")
body = ht[ht.index("private static void tickRadarKeys"):]
body = body[:body.index("\n    }\n")]
check("KeyBindings.HUD_GEAR.consumeClick()" in body and "HudGearClient.toggle(activeRadarPos)" in body,
      "tickRadarKeys: ' toggles the gear of the aircraft whose radar HUD is active")
swallow = ht[ht.index("MissileChaseCamController.isActive())"):]
swallow = swallow[:swallow.index("return;")]
check("HUD_GEAR.consumeClick()" in swallow, "pod / periscope / scope views drain ' instead of queueing it")

hrs = read("client/hmd/HudRadarScope.java")
check('"GEAR".equals(h.id())' in hrs and "HudGearClient.toggle(radarPos)" in hrs, "HUD GR button click toggles the gear")
check('"GEAR"' in hrs and "LandingGearClientIndex.NONE" in hrs, "GR button only drawn when the aircraft has retractable gear")

pkt = read("network/SetAirborneModePacket.java")
check('case "GEAR" -> 9;' in pkt and 'case 9 -> "GEAR";' in pkt, "SetAirborneModePacket code 9 = GEAR both ways")
check("HudGearLever.toggle(sender, radar)" in pkt, "server handler toggles the lever of the radar's ship (after the existing reach/holder checks)")
i_handle = pkt.index('"GEAR".equals(pkt.mode)')
check(pkt.index("radarActionNear") < i_handle, "GEAR handled after the radar access check")

net = read("network/RadarAddonNetwork.java")
pv = int(re.search(r'PROTOCOL_VERSION = "(\d+)"', net).group(1))
check(pv >= 370, f"main protocol bumped for the new mode codes ({pv} >= 370)")
check('case "BRAKE" -> 10;' in pkt and 'case 10 -> "BRAKE";' in pkt and 'case "PARK" -> 11;' in pkt and 'case 11 -> "PARK";' in pkt,
      "SetAirborneModePacket codes 10 = BRAKE, 11 = PARK both ways")
check("HudGearLever.brake(sender, radar, pkt.scrScanAngle > 0.5f)" in pkt and "HudGearLever.park(sender, radar)" in pkt,
      "server handler: brake hold/release and parking toggle")

# brake key: hold = full brake with a 1 s server lease; parking brake on its own key (user 10-27 "锁车得额外多个键"; double-tap dropped)
check(re.search(r'HUD_BRAKE\s*=\s*new KeyMapping\(\s*"key\.radaraddon\.hud_brake",\s*InputConstants\.Type\.KEYSYM,\s*GLFW\.GLFW_KEY_GRAVE_ACCENT', kb) is not None
      and "event.register(HUD_BRAKE);" in kb, "KeyBindings.HUD_BRAKE defaults to ` and is registered")
g_uses = sum(len(re.findall(r"GLFW_KEY_GRAVE_ACCENT\b", code(f.read_text(encoding="utf-8")))) for f in SRC.rglob("*.java"))
check(g_uses == 1, f"` is not a default of any other radaraddon key ({g_uses} use)")
check("HudGearClient.tickBrake(activeRadarPos, KeyBindings.HUD_BRAKE.isDown())" in body,
      "tickRadarKeys feeds the brake key (held)")
check(re.search(r'HUD_PARK_BRAKE\s*=\s*new KeyMapping\(\s*"key\.radaraddon\.hud_park_brake",\s*InputConstants\.Type\.KEYSYM,\s*GLFW\.GLFW_KEY_EQUAL', kb) is not None
      and "event.register(HUD_PARK_BRAKE);" in kb, "KeyBindings.HUD_PARK_BRAKE defaults to = and is registered")
e_uses = sum(len(re.findall(r"GLFW_KEY_EQUAL\b", code(f.read_text(encoding="utf-8")))) for f in SRC.rglob("*.java") if "Screen" not in f.name)
check(e_uses == 1, f"= is not a default of any other radaraddon key ({e_uses} use outside screens)")
check("while (KeyBindings.HUD_PARK_BRAKE.consumeClick()) {\n            com.yourname.radaraddon.client.hmd.HudGearClient.togglePark(activeRadarPos);" in body,
      "tickRadarKeys: each park-key press toggles the parking brake")
check("HUD_BRAKE.consumeClick()" in swallow and "HUD_PARK_BRAKE.consumeClick()" in swallow and "HudGearClient.releaseBrake()" in swallow,
      "camera views drain the brake / park keys and release a held brake")
hgc = read("client/hmd/HudGearClient.java")
lease = int(re.search(r"HUD_BRAKE_HOLD_TICKS = (\d+)", read("vs2/VsWheelInducer.java")).group(1))
resend = int(re.search(r"BRAKE_RESEND_TICKS = (\d+)", hgc).group(1))
check(resend * 2 <= lease, f"held brake resent every {resend} ticks, server lease {lease} ticks (a lost HUD releases within 1 s)")
check('"BRAKE", 0f' in hgc and "DOUBLE_TAP_MS" not in hgc and '"PARK", 0f' in hgc, "release sends an explicit off; no double-tap; PARK toggles parking")

ind = read("vs2/VsWheelInducer.java")
check("new WheelControls(c.retract() || hudGearUp, hudBrake ? 1.0 : c.brake(), c.steer())" in ind
      and "boolean hudBrake = hudPark || gameTime <= hudBrakeUntil;" in ind,
      "HUD lever ORed with the redstone retract; HUD brake = max(redstone brake, full) while held / parked; steer untouched")
check("controlTick = Long.MIN_VALUE;" in ind[ind.index("toggleHudGearUp"):], "toggle takes effect on the next tick")
be = read("vehicle/wheel/WheelBlockEntityBase.java")
check("stepSequencer(kind, !controls.retract() || ind.weightOnWheels(), false);" in be,
      "weight-on-wheels lock still applies to the HUD lever (same retract path)")
check("LandingGearClientIndex.add(this)" in be and "LandingGearClientIndex.remove(this)" in be,
      "client gear index fed by loaded gear and cleaned on invalidate")

for f in ("vehicle/wheel/HudGearLever.java", "vehicle/wheel/LandingGearClientIndex.java", "client/hmd/HudGearClient.java"):
    t = code(read(f))
    tops = re.findall(r"\b(class|interface|enum|record)\s+\w+", t)
    check(len(tops) == 1 and "->" not in t, f"{f}: one top-level type, no nested types or lambdas")

for lang in ("en_us", "zh_cn"):
    d = json.loads((RES / f"lang/{lang}.json").read_text(encoding="utf-8"))
    keys = ["key.radaraddon.hud_gear", "key.radaraddon.hud_brake", "key.radaraddon.hud_park_brake", "radaraddon.gear.park_on", "radaraddon.gear.park_off"] \
        + [f"radaraddon.gear.hud_{k}" for k in ("up", "down", "wow", "none")]
    check(all(k in d for k in keys), f"lang {lang}: gear/brake keys + action-bar messages")

print("FAILED %d" % len(fails) if fails else "landing gear HUD: all checks passed")
sys.exit(1 if fails else 0)
