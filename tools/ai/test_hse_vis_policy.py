"""Compile the actual dependency-free VIS-1/2 production policy classes."""
from pathlib import Path
import json
import re
import subprocess
import tempfile
ROOT=Path(__file__).resolve().parents[2]
JAVA=ROOT/"src/main/java/com/yourname/radaraddon"

# Use the native whistling entity classes' actual registrations, including every KG
# registry variant that inherits one of those ticks. The broader bomb tag also contains mines and submunitions.
def check_fall_whistle_tag():
    bread_classes = {
        "BombtansheEntity", "MediumBombtansheEntity", "HighresistancebombtansheEntity",
        "EarthpenetratorbombtansheEntity", "GlidebombtansheEntity", "Jdam1tansheEntity",
        "Jdam2TansheEntity", "FireBombtansheEntity", "ClusterbombtansheEntity", "NuclearbombtansheEntity",
    }
    def source(name):
        return (JAVA/name).read_text(encoding="utf8")
    registry = source("bread/init/MianbaosModernwarfareModEntities.java")
    entries = re.findall(r'EntityType<(\w+)>>\s+\w+\s*=\s*register\("([^"]+)"', registry)
    expected = {name for cls,name in entries if cls in bread_classes}
    assert len(expected) == len(bread_classes)
    for cls in bread_classes:
        assert "BombFallAudio.tick(this)" in source(f"bread/entity/{cls}.java"), cls
    assert "BombFallAudio.tick(this)" in source("munitions/heavy/HeavyBombEntity.java")
    heavy = re.search(r'EntityType<HeavyBombEntity>>\s+BOMB\s*=\s*ENTITIES.register\("([^"]+)"',
                      source("munitions/heavy/HeavyBombRegistry.java"))
    expected.add(heavy[1])
    kg = source("munitions/kg/KgBombType.java")
    for name,bay in re.findall(r'^\s*\w+\("([^"]+)",\s*\d+,\s*(true|false)', kg, re.MULTILINE):
        expected.add(name+"_bomb")
        if bay == "true":
            expected.add(name+"_bomb_compact")
    for cls,parent in (("KgBombtansheEntity","BombtansheEntity"),("KgFireBombtansheEntity","FireBombtansheEntity"),
                       ("KgClusterBombtansheEntity","ClusterbombtansheEntity")):
        assert f"class {cls} extends {parent}" in source(f"munitions/kg/{cls}.java")
    tag = json.loads((ROOT/"src/main/resources/data/radaraddon/tags/entity_types/fall_whistle_bombs.json").read_text())
    assert tag["replace"] is False
    assert len(tag["values"]) == len(expected) and set(tag["values"]) == {"radaraddon:"+x for x in expected}
    tags = source("weaponecho/WeaponEchoTags.java")
    display = source("client/WeaponEchoDisplay.java")
    assert re.search(r'FALL_WHISTLE\s*=\s*TagKey.create\(Registries.ENTITY_TYPE,\s*new ResourceLocation\("radaraddon",\s*"fall_whistle_bombs"\)', tags)
    assert "type.is(WeaponEchoTags.FALL_WHISTLE)" in display
    assert "JdamFallLoopSound.echo(" in display and "JdamFallLoopSound.echoEnded(" in display
    print(f"PASS {len(expected)} registered fall-whistle types and far echo wiring")

check_fall_whistle_tag()

SOURCES=[JAVA/"munition/runtime/MunitionPresentationPolicy.java",JAVA/"weaponecho/WeaponEchoPolicy.java",
         JAVA/"weaponecho/WeaponEchoPose.java",JAVA/"weaponecho/WeaponEchoRow.java",ROOT/"tools/ai/hse/HseVisPolicyChecks.java"]
with tempfile.TemporaryDirectory() as d:
    subprocess.run(["javac","--release","17","-d",d,*map(str,SOURCES)],check=True)
    subprocess.run(["java","-cp",d,"HseVisPolicyChecks"],check=True)

# The real far echo track must keep moving between 10-tick packets and through interest-band changes.
with tempfile.TemporaryDirectory() as tmp:
    work = Path(tmp)
    stubs = {
        "net/minecraft/world/entity/Entity.java": "package net.minecraft.world.entity; public class Entity {}",
        "net/minecraft/util/Mth.java": "package net.minecraft.util; public class Mth { public static float rotLerp(float f,float a,float b){return a+(b-a)*f;} }",
        "com/yourname/radaraddon/client/EchoMotionCheck.java": """
package com.yourname.radaraddon.client;
import com.yourname.radaraddon.weaponecho.*;
import java.util.UUID;
public class EchoMotionCheck {
    public static void main(String[] args) {
        WeaponEchoTrack track = new WeaponEchoTrack();
        UUID id = UUID.randomUUID();
        double first = 0;
        FlightPlayout reference = new FlightPlayout(2,12);
        for (int tick = 0; tick <= 32; tick++) {
            if (tick < 3 || tick == 12 || tick == 22 || tick > 26) {
                if (tick > 0) reference.sample(tick);
                reference.observe(tick,tick*50_000_000L,1);
                track.update(new WeaponEchoRow(id,1,tick*54.111,0,0,54.111f,0,0,0,0,(byte)0),tick,tick,tick,tick*50_000_000L,1);
            }
            for (int frame = 0; frame < 4; frame++) {
                double time = tick + frame / 4.0;
                track.sample(time);
                double expected=reference.sample(time)*54.111;
                if (tick>=12 && Math.abs(track.x - expected) > .01) throw new AssertionError("frame position on the server timeline at "+time+": "+track.x+" expected "+expected);
                if (time > 0 && track.x <= first) throw new AssertionError("stationary far frame");
                first = track.x;
            }
        }
        track.sample(60);
        double frozen = track.x;
        track.sample(70);
        if (frozen != track.x) throw new AssertionError("unbounded extrapolation");
        WeaponEchoTrack stopped = new WeaponEchoTrack();
        stopped.update(new WeaponEchoRow(id,1,40,0,0,10,0,0,0,0,(byte)0),4,4,4,200_000_000L,1);
        stopped.sample(6.5);
        stopped.update(new WeaponEchoRow(id,1,40,0,0,10,0,0,0,0,(byte)0),6,7,7,350_000_000L,1);
        stopped.sample(10);
        double stationary=stopped.x;
        stopped.sample(20);
        if(stopped.x!=stationary) throw new AssertionError("confirmed stationary positions must override a stale velocity hint");
        WeaponEchoTrack late = new WeaponEchoTrack();
        late.update(new WeaponEchoRow(id,1,0,0,0,10,0,0,0,0,(byte)0),0,0,0,0,1);
        late.sample(8);
        double previous = late.x;
        late.update(new WeaponEchoRow(id,1,20,0,0,10,0,0,0,0,(byte)0),2,8,8,400_000_000L,1);
        for (int frame=1; frame<=48; frame++) {
            late.sample(8+frame*.25);
            if (late.x < previous+1.24) throw new AssertionError("stopped during late correction frame="+frame+" step="+(late.x-previous));
            previous=late.x;
        }
        WeaponEchoTrack handoff = new WeaponEchoTrack();
        handoff.update(new WeaponEchoRow(id,1,0,30,0,10,-0.5f,0,0,0,(byte)0),0,0,0,0,1);
        if (Math.abs(WeaponEchoTrack.handoffTicks(40_000_000L, 1) - .8) > 1e-8
                || Math.abs(WeaponEchoTrack.handoffTicks(40_000_000L, .5) - .4) > 1e-8
                || WeaponEchoTrack.handoffTicks(300_000_000L, 1) != 2)
            throw new AssertionError("renderer handoff elapsed travel");
        handoff.handoff(51,27,0,3);
        if (Math.abs(handoff.x-51)>1e-6 || Math.abs(handoff.y-27)>1e-6)
            throw new AssertionError("first detached frame lost the last native pose");
        double lastX=handoff.x;
        for(int frame=1;frame<=48;frame++){
            double t=3+frame*.125;
            if(frame==24)handoff.update(new WeaponEchoRow(id,1,60,27,0,10,-.5f,0,0,0,(byte)0),6,6,t,(long)(t*50_000_000L),1);
            handoff.sample(t);
            if(handoff.x <= lastX || handoff.x-lastX>2.5)throw new AssertionError("handoff jumped or reversed");
            lastX=handoff.x;
        }
        System.out.println("132 far frames passed at 54.111 blocks/tick, bounded after packet loss");
    }
}
"""
    }
    files = []
    for name, source in stubs.items():
        path = work / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(source, encoding="utf-8")
        files.append(path)
    subprocess.run(["javac","--release","17","-d",tmp,*map(str,SOURCES[1:4]),*[str(JAVA/"client"/f) for f in ("WeaponEchoTrack.java","FlightPlayout.java","FlightSnapshotHistory.java")],*map(str,files)],check=True)
    subprocess.run(["java","-cp",tmp,"com.yourname.radaraddon.client.EchoMotionCheck"],check=True)
