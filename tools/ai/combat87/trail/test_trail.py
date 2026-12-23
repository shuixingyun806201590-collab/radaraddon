"""Run the combat87 exhaust regression in a private directory. No game, GPU or Gradle."""
import ast
import os
from pathlib import Path
import subprocess
import tempfile

here = Path(__file__).resolve().parent
root = here.parents[3]
package = Path("src/main/java/com/yourname/radaraddon")
base = "c1f5fa2e179ebd10db1986f0548f51f6e2f0c6b7"
jdk = Path(os.environ["JAVA_HOME"]) / "bin"


def main():
    # Read only the existing lightweight vertex fixtures, without running that test's build.
    tree = ast.parse((root / "tools/ai/test_far_trail_polish.py").read_text(encoding="utf8"))
    fixtures = next(ast.literal_eval(n.value) for n in tree.body
                    if isinstance(n, ast.Assign) and getattr(n.targets[0], "id", None) == "FILES")
    fixtures.pop("Probe.java")
    fixtures["net/minecraft/world/phys/Vec3.java"] = fixtures["net/minecraft/world/phys/Vec3.java"].replace(
        "public class Vec3 {", "public class Vec3 {public static int created;").replace(
        "{this.x=x;", "{created++;this.x=x;")
    fixtures["FoxGuideLog.java"] = """package com.yourname.radaraddon.deadlystrike;
        public class FoxGuideLog { public static void emit(String a,String b,String c,String d){} }"""
    fixtures["LevelAccessor.java"] = """package net.minecraft.world.level;
        public class LevelAccessor {
            public int count; public long tick;
            public long getGameTime(){return tick;}
            public void addParticle(Object p,double x,double y,double z,double dx,double dy,double dz){count++;}
        }"""
    fixtures["Entity.java"] = """package net.minecraft.world.entity;
        import net.minecraft.world.level.LevelAccessor;
        public class Entity {
            public int tickCount;
            private final LevelAccessor level = new LevelAccessor();
            public LevelAccessor level(){return level;}
            public java.util.UUID getUUID(){return new java.util.UUID(0, 29);}
        }"""
    fixtures["MianbaosModernwarfareModParticleTypes.java"] = """package com.yourname.radaraddon.bread.init;
        public class MianbaosModernwarfareModParticleTypes {
            public static final java.util.function.Supplier<Object> ROCKETMISSILETRAIL_3=Object::new, NEWSMOKE_2=Object::new;
        }"""
    for name in ["MissileTrailMesh", "MissileFarTrailTrack"]:
        old = subprocess.check_output(["git", "show", base + ":" + (package/"client"/(name+".java")).as_posix()],
                                      cwd=root).decode("utf8")
        fixtures["Old" + name + ".java"] = old.replace(name, "Old" + name)

    with tempfile.TemporaryDirectory(prefix="radar-trail87-") as work:
        temp = Path(work)
        for filename, source in fixtures.items():
            dst = temp/filename
            dst.parent.mkdir(parents=True, exist_ok=True)
            dst.write_text(source, encoding="utf8")
        sources = [root/package/"client"/(name+".java") for name in
                   ("MissileTrailMesh", "MissileFarTrailTrack", "MissileTrailCurve", "MissileTrailSegment", "MissileTrailStyle")]
        sources.extend(root/package/name for name in (
            "bread/procedures/RocketPlumeBudget.java", "bread/procedures/AirMissilePlume.java",
            "munition/MissileSmokeBudget.java", "munition/MissileSmokeEmitterState.java",
            "world/FlightFramePressure.java", "debug/AirCombatProbe.java"))
        sources.extend(temp.rglob("*.java"))
        sources.extend(here.glob("*.java"))
        subprocess.run([jdk/"javac", "-proc:none", "-encoding", "UTF-8", "-d", temp, *sources], check=True)
        for check in ("client.TrailRegression", "bread.procedures.PlumeRegression"):
            subprocess.run([jdk/"java", "-cp", temp, "com.yourname.radaraddon." + check], check=True)


if __name__ == "__main__":
    main()
