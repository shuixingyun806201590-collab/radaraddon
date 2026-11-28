"""Launcher cook-off (10-20): a destroyed PAC / anti-ship launcher goes up in a big fireball plus a few
secondary bursts, visual only (no block damage, no entity damage, no knockback).
Source contracts only. Run: python tools/ai/test_campaign_cookoff.py
"""
from pathlib import Path
import sys

J = Path(__file__).resolve().parents[2] / "src/main/java/com/yourname/radaraddon"
PASS = FAIL = 0


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


rd = lambda rel: (J / rel).read_text(encoding="utf-8")
cook = rd("campaign/CampaignCookoff.java")
spec = rd("munitions/WeaponSpectacle.java")
warium = rd("munitions/WariumBlastFx.java")
combat = rd("campaign/CampaignCombat.java")

check("if(u.hp<=0){CampaignRewards.destroyed(l,d,u);CampaignCookoff.start(l,u);" in combat, "fires on the killing blow (any weapon, incl. block loss / nuke)")
check("k==CampaignKind.PAC2||k==CampaignKind.PAC3||k==CampaignKind.ASM" in cook, "only PAC and anti-ship launchers")
check("WeaponSpectacle.visualOnly(l,c.x,c.y,c.z,WeaponSpectacle.LARGE" in cook, "main blast is a LARGE fireball")
check("MIN=2,MAX=4,SPREAD=60,CAP=64" in cook and "PENDING.size()<CAP" in cook, "2-4 secondary bursts over 3 s, bounded queue")
check("ServerStoppedEvent" in cook and "PENDING.clear()" in cook, "queue does not outlive the server")
check("@Mod.EventBusSubscriber" in cook and "public final class CampaignCookoff" in cook, "top-level event class")
# visual only: no explode(), no hurt, no knockback
vo = spec.split("public static void visualOnly")[1].split("\n\t}\n")[0]
check("WariumBlastFx.sendFx(" in vo and "trigger(" not in vo and "explode(" not in vo, "visualOnly never calls the damaging trigger / an explosion")
sf = warium.split("public static void sendFx")[1].split("\n\t}\n")[0]
check("hurt" not in sf and "Knock" not in sf and "setBlock" not in sf, "sendFx only sends the FX packet")
trigger = warium.split("public static void trigger")[-1].split("\n\t}\n")[0]
check("sendFx(sl, x, y, z, p, range, playAudio);" in trigger and "hurtNearby(sl, x, y, z, p);" in trigger, "weapons keep their shrapnel / knockback")
check("explode(" not in cook and "setBlock" not in cook and "hurt(" not in cook, "cook-off never touches blocks or entities")

print(f"{'PASS' if FAIL == 0 else 'FAIL'} campaign_cookoff {PASS} passed, {FAIL} failed")
sys.exit(1 if FAIL else 0)
