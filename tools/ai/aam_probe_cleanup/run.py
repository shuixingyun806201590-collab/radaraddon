#!/usr/bin/env python3
"""Verify temporary probes are absent and retained termination/control actions still execute.

This is a source/linkage regression plus compiled production method slices, not a Forge test.
Run test_ir_rack_handoff.py and the existing RF/IR functional fixtures for full subsystem boundaries.
"""
from pathlib import Path
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[3]
sys.path.insert(0, str(ROOT / "tools/ai"))
from test_ir_moving_scene import method

SRC = ROOT / "src/main/java/com/yourname/radaraddon"
retired = (
    "RadarFlightDiagnostics", "IrFlightDiagnostics", "IrFlightDiagState", "IrProbeSample", "IrRackProbe",
    "[radar-flight]", "[ir-flight]", "[ir-probe]", "[AamOrient]", "[ProNav]", "[AamSeeker] LOST skip-guide",
    "radaraddon_rf_diag", "radaraddon_ir_diag_", "logEntityOrient", "pictureSent",
    "[AirborneRadar] send integrated", "[AirborneRadar] client store", "[AirborneRadar] picture sent",
)
for file in SRC.rglob("*.java"):
    text = file.read_text(encoding="utf-8")
    for token in retired:
        assert token not in text, f"retired runtime path {token} remains in {file.relative_to(ROOT)}"

commands = (SRC / "radar/AirborneRadarDiagnosticCommands.java").read_text()
assert 'Commands.literal("ir")' not in commands
for command in ("trace", "status", "off"):
    assert f'Commands.literal("{command}")' in commands, f"manual {command} command lost"
destruction = (SRC / "destruction/WeaponDestruction.java").read_text()
assert "new DestructionRequest(id,sourceId,owner" in destruction, "permanent source attribution lost"
assert "WeaponDestructionService.get(level).submit(" in destruction, "destruction submission lost"

mgs = (SRC / "MissileGuidanceSystem.java").read_text()
limit = (SRC / "guidance/SeekerGLimit.java").read_text()
slices = "\n".join((
    method(mgs, "public static void explodeNow("),
    method(limit, "public static void markOvershoot("),
    method(limit, "public static boolean isAi("),
)).replace("@Nullable ", "")

harness = r'''
import java.util.*;
public final class CleanupChecks {
    static final String NBT_AI="ai_controlled", NBT_OVERSHOOT="radaraddon_overshoot";
    static final class GuidanceContract {
        static final String NBT_OWNS="owns", NBT_CONTRACT="contract";
    }
    enum AamKind {
        IR_FOX2, ARH_FOX3_FAR;
        static AamKind fromEntity(Entity e){return e.kind;}
    }
    static final class Tag extends HashMap<String,Object> {
        boolean getBoolean(String key){return Boolean.TRUE.equals(get(key));}
        void putBoolean(String key,boolean value){put(key,value);}
    }
    static final class Entity {
        final Tag tag=new Tag();
        AamKind kind=AamKind.ARH_FOX3_FAR;
        Tag getPersistentData(){return tag;}
    }
    static final class ServerLevel {}
    static int attempts, checks;
    static boolean throwsAtBoundary;
    static Entity last;
    static void detonateGuidedMissile(Entity m,ServerLevel l){
        attempts++;last=m;
        if(throwsAtBoundary)throw new IllegalStateException("native failure");
    }
    // PRODUCTION_SLICES
    static void check(boolean ok,String text){checks++;if(!ok)throw new AssertionError(text);}
    static Entity armed(){
        Entity e=new Entity();
        e.tag.put("target_ship",118L);e.tag.put("ai_target_ship",118L);e.tag.put("target",118L);
        e.tag.putBoolean("radaraddon_guided",true);e.tag.putBoolean(GuidanceContract.NBT_OWNS,true);
        e.tag.put(GuidanceContract.NBT_CONTRACT,"live");return e;
    }
    public static void main(String[] args){
        Entity shot=armed();ServerLevel level=new ServerLevel();
        explodeNow(shot,level);
        check(attempts==1&&last==shot,"original explosion action executes exactly once");
        check(shot.tag.size()==6,"explosion bridge creates no diagnostic NBT");
        throwsAtBoundary=true;boolean propagated=false;
        try{explodeNow(shot,level);}catch(IllegalStateException expected){propagated=true;}
        check(propagated&&attempts==2,"native failures are not hidden by cleanup");
        markOvershoot(shot);
        check(shot.tag.getBoolean(NBT_OVERSHOOT),"overshoot flag retained");
        check(!shot.tag.containsKey("target_ship")&&!shot.tag.containsKey("ai_target_ship")
                &&!shot.tag.containsKey("target"),"original target clearing retained");
        check(!shot.tag.getBoolean("radaraddon_guided")&&!shot.tag.getBoolean(GuidanceContract.NBT_OWNS)
                &&!shot.tag.containsKey(GuidanceContract.NBT_CONTRACT),"original guidance ownership release retained");
        check(shot.tag.size()==3,"no diagnostic ledger created by control exit");
        Entity aiIr=armed();aiIr.kind=AamKind.IR_FOX2;aiIr.tag.putBoolean(NBT_AI,true);
        markOvershoot(aiIr);
        check(aiIr.tag.containsKey("target_ship")&&!aiIr.tag.getBoolean(NBT_OVERSHOOT),"AI IR exception retained");
        markOvershoot(null);
        System.out.println("AAM probe cleanup: runtime-source audit and "+checks+" production action checks passed");
    }
}
'''.replace("// PRODUCTION_SLICES", slices)
with tempfile.TemporaryDirectory(prefix="aam-probe-cleanup-") as temp:
    base = Path(temp)
    source = base / "CleanupChecks.java"
    source.write_text(harness)
    subprocess.run(["java", "-m", "jdk.compiler/com.sun.tools.javac.Main", "-source", "17", "-target", "17",
                    "-Xlint:-options", "-encoding", "UTF-8", "-d", str(base), str(source)], check=True)
    subprocess.run(["java", "-cp", str(base), "CleanupChecks"], check=True)
