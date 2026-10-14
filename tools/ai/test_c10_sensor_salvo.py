#!/usr/bin/env python3
"""C10 items 4/6: display-field game-tick hold, salvo count decrement. No game build."""
import os
import shutil
import subprocess
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
JAVA = ROOT / "src/main/java"


def write(path: Path, text: str):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(text, encoding="utf-8")


def main():
    jdk = os.environ.get("JAVA_HOME")
    fallback = Path(r"C:\Program Files\BellSoft\LibericaJDK-17\bin")
    javac = str(Path(jdk) / "bin" / "javac.exe") if jdk else str(fallback / "javac.exe")
    java = str(Path(jdk) / "bin" / "java.exe") if jdk else str(fallback / "java.exe")
    with tempfile.TemporaryDirectory(prefix="c10-debt-") as tmp:
        work = Path(tmp)
        src = work / "src"
        # production sensor + salvo
        copies = [
            "com/yourname/radaraddon/sensor/SensorDisplayField.java",
            "com/yourname/radaraddon/sensor/SensorHeldSpan.java",
            "com/yourname/radaraddon/sensor/RadarFrame.java",
            "com/yourname/radaraddon/sensor/RadarSpan.java",
            "com/yourname/radaraddon/sensor/ClutterSample.java",
            "com/yourname/radaraddon/sensor/SensorQuality.java",
            "com/yourname/radaraddon/sensor/IlluminatePulse.java",
            "com/yourname/radaraddon/sensor/IlluminateKind.java",
            "com/yourname/radaraddon/guidance/aam/AamSalvoCoordinator.java",
            "com/yourname/radaraddon/guidance/aam/AamSalvoBook.java",
        ]
        for rel in copies:
            dest = src / rel
            dest.parent.mkdir(parents=True, exist_ok=True)
            shutil.copy(JAVA / rel, dest)
        write(
            src / "com/yourname/radaraddon/sensor/SensorMath.java",
            "package com.yourname.radaraddon.sensor;\n"
            "public final class SensorMath {\n"
            " public static int clampi(int v,int lo,int hi){return v<lo?lo:(v>hi?hi:v);}\n"
            "}\n",
        )
        write(
            src / "net/minecraft/nbt/CompoundTag.java",
            "package net.minecraft.nbt;\nimport java.util.*;\n"
            "public class CompoundTag {\n"
            " private final Map<String,Integer> i=new HashMap<>();\n"
            " public void putInt(String k,int v){i.put(k,v);} public int getInt(String k){return i.getOrDefault(k,0);}\n"
            " public boolean contains(String k){return i.containsKey(k);}\n"
            "}\n",
        )
        write(
            src / "net/minecraft/world/entity/Entity.java",
            "package net.minecraft.world.entity;\nimport java.util.UUID;\nimport net.minecraft.nbt.CompoundTag;\n"
            "public class Entity {\n"
            " public final UUID id=UUID.randomUUID(); public final CompoundTag nbt=new CompoundTag();\n"
            " public UUID getUUID(){return id;} public CompoundTag getPersistentData(){return nbt;}\n"
            " public RemovalReason getRemovalReason(){return RemovalReason.DISCARDED;}\n"
            " public enum RemovalReason { KILLED, DISCARDED }\n"
            "}\n",
        )
        write(
            src / "net/minecraft/resources/ResourceLocation.java",
            "package net.minecraft.resources;\npublic class ResourceLocation {\n"
            " public final String v; public ResourceLocation(String v){this.v=v;}\n"
            " public String toString(){return v;}\n}\n",
        )
        write(
            src / "net/minecraft/world/level/dimension/DimensionType.java",
            "package net.minecraft.world.level.dimension;\n"
            "public class DimensionType {}\n",
        )
        write(
            src / "net/minecraft/core/registries/Registries.java",
            "package net.minecraft.core.registries;\npublic class Registries {}\n",
        )
        write(
            src / "net/minecraft/resources/ResourceKey.java",
            "package net.minecraft.resources;\n"
            "public class ResourceKey<T> {\n"
            " public ResourceLocation location(){return new ResourceLocation(\"minecraft:overworld\");}\n"
            "}\n",
        )
        write(
            src / "net/minecraft/world/level/Level.java",
            "package net.minecraft.world.level;\nimport net.minecraft.resources.ResourceKey;\n"
            "import net.minecraft.world.level.dimension.DimensionType;\n"
            "public class Level {\n"
            " public ResourceKey<DimensionType> dimension(){return new ResourceKey<>();}\n"
            " public boolean isClientSide(){return false;}\n"
            "}\n",
        )
        write(
            src / "net/minecraft/server/level/ServerLevel.java",
            "package net.minecraft.server.level;\npublic class ServerLevel extends net.minecraft.world.level.Level {}\n",
        )
        write(
            src / "com/yourname/radaraddon/RadarAddonMod.java",
            "package com.yourname.radaraddon;\npublic final class RadarAddonMod { public static final String MOD_ID=\"radaraddon\"; }\n",
        )
        write(
            src / "net/minecraftforge/fml/common/Mod.java",
            "package net.minecraftforge.fml.common;\nimport java.lang.annotation.*;\n"
            "public @interface Mod { String value() default \"\";\n"
            " @Retention(RetentionPolicy.RUNTIME) @interface EventBusSubscriber { String modid(); Bus bus(); enum Bus { FORGE } }\n"
            "}\n",
        )
        write(
            src / "net/minecraftforge/eventbus/api/SubscribeEvent.java",
            "package net.minecraftforge.eventbus.api;\nimport java.lang.annotation.*;\n"
            "@Retention(RetentionPolicy.RUNTIME) public @interface SubscribeEvent {}\n",
        )
        write(
            src / "net/minecraftforge/event/entity/EntityLeaveLevelEvent.java",
            "package net.minecraftforge.event.entity;\nimport net.minecraft.world.entity.Entity;\n"
            "import net.minecraft.world.level.Level;\npublic class EntityLeaveLevelEvent {\n"
            " public Level getLevel(){return null;} public Entity getEntity(){return null;}\n}\n",
        )
        harness = src / "C10Harness.java"
        write(
            harness,
            "import com.yourname.radaraddon.guidance.aam.AamSalvoCoordinator;\n"
            "import com.yourname.radaraddon.sensor.*;\n"
            "import net.minecraft.server.level.ServerLevel;\n"
            "import net.minecraft.world.entity.Entity;\n"
            "import java.util.List;\n"
            "public class C10Harness {\n"
            " static int n; static void check(boolean b,String s){if(!b)throw new AssertionError(s);n++;}\n"
            " static RadarSpan span(long id){return new RadarSpan(id,0,1,1,2,1,1,0,0,0,0,0,0,1,1,1,1,\"t\",false,true,false,1f);}\n"
            " public static void main(String[] a){\n"
            "  SensorDisplayField f=new SensorDisplayField();\n"
            "  RadarFrame first=new RadarFrame(List.of(span(7)),List.of(),SensorQuality.empty(),List.of());\n"
            "  check(f.merge(first,10).spanOf(7)!=null,\"hold at t=10\");\n"
            "  RadarFrame empty=RadarFrame.empty();\n"
            "  check(f.merge(empty,10).spanOf(7)!=null,\"pause same tick keeps span\");\n"
            "  check(f.merge(empty,90).spanOf(7)!=null,\"79 ticks still held\");\n"
            "  check(f.merge(empty,91).spanOf(7)==null,\"80 ticks expire\");\n"
            "  AamSalvoCoordinator.resetForTest();\n"
            "  ServerLevel sl=new ServerLevel(); Entity m1=new Entity(), m2=new Entity();\n"
            "  AamSalvoCoordinator.assign(sl,m1,9L); AamSalvoCoordinator.assign(sl,m2,9L);\n"
            "  String k=sl.dimension().location()+\"|\"+9L;\n"
            "  check(AamSalvoCoordinator.active(k)==2,\"two shots\");\n"
            "  AamSalvoCoordinator.onMissileDone(m1.getUUID());\n"
            "  check(AamSalvoCoordinator.active(k)==1,\"one left\");\n"
            "  AamSalvoCoordinator.onMissileDone(m1.getUUID());\n"
            "  check(AamSalvoCoordinator.active(k)==1,\"idempotent\");\n"
            "  AamSalvoCoordinator.onMissileDone(m2.getUUID());\n"
            "  check(AamSalvoCoordinator.active(k)==0,\"cleared\");\n"
            "  AamSalvoCoordinator.assign(sl,new Entity(),9L);\n"
            "  AamSalvoCoordinator.clearDimension(\"minecraft:overworld\");\n"
            "  check(AamSalvoCoordinator.active(k)==0,\"dim unload\");\n"
            "  System.out.println(\"PASS \"+n+\" c10 sensor/salvo\");\n"
            " }\n"
            "}\n",
        )
        files = [str(p) for p in src.rglob("*.java")]
        subprocess.check_call([javac, "-encoding", "UTF-8", "-d", str(work / "out")] + files, cwd=work)
        subprocess.check_call([java, "-cp", str(work / "out"), "C10Harness"], cwd=work)


if __name__ == "__main__":
    main()
