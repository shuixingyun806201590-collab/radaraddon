#!/usr/bin/env python3
"""Compile the real adapter/mixin and exercise its reflection bridge against minimal API fixtures.

This checks Java signatures and argument forwarding, not a Forge launch or actual Mixin weaving. The target descriptor is
the 1.20.1 configurePackRepository / m_246048_ descriptor, independently checked against Forge's 1.20.1 server patch.
"""
from pathlib import Path
import shutil
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java"
FIXTURES = {
    "net/minecraft/world/level/DataPackConfig.java": """package net.minecraft.world.level;
import java.util.List;
public class DataPackConfig {
  private final List<String> enabled, disabled;
  public DataPackConfig(List<String> enabled, List<String> disabled) { this.enabled=enabled; this.disabled=disabled; }
  public List<String> getEnabled() { return enabled; }
  public List<String> getDisabled() { return disabled; }
}""",
    "net/minecraft/server/MinecraftServer.java": "package net.minecraft.server; public class MinecraftServer {}",
    "net/minecraft/server/packs/repository/PackRepository.java": "package net.minecraft.server.packs.repository; public class PackRepository {}",
    "net/minecraft/world/flag/FeatureFlagSet.java": "package net.minecraft.world.flag; public class FeatureFlagSet {}",
    "org/spongepowered/asm/mixin/Mixin.java": """package org.spongepowered.asm.mixin;
import java.lang.annotation.*;
@Retention(RetentionPolicy.RUNTIME) @Target(ElementType.TYPE) public @interface Mixin { Class<?>[] value(); }""",
    "org/spongepowered/asm/mixin/injection/At.java": """package org.spongepowered.asm.mixin.injection;
import java.lang.annotation.*;
@Retention(RetentionPolicy.RUNTIME) public @interface At { String value(); }""",
    "org/spongepowered/asm/mixin/injection/ModifyVariable.java": """package org.spongepowered.asm.mixin.injection;
import java.lang.annotation.*;
@Retention(RetentionPolicy.RUNTIME) @Target(ElementType.METHOD) public @interface ModifyVariable {
 String[] method(); At at(); boolean argsOnly() default false; int ordinal() default -1;
 boolean remap() default true; int require() default -1;
}""",
    "TerrainPackHookCheck.java": """import java.util.*;
import java.lang.reflect.*;
import com.yourname.radaraddon.worldgen.zone.*;
import net.minecraft.world.level.DataPackConfig;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.world.flag.FeatureFlagSet;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
public class TerrainPackHookCheck {
  private static int checks;
  private static void check(boolean yes, String message) { if(!yes) throw new AssertionError(message); checks++; }
  public static void main(String[] args) throws Exception {
    String previous=System.getProperty(TerrainPackPolicy.SWITCH);
    try {
      System.clearProperty(TerrainPackPolicy.SWITCH);
      DataPackConfig original=new DataPackConfig(List.of("vanilla"), List.of());
      DataPackConfig result=TerrainPackSelection.configure(original,false);
      check(result!=original && result.getEnabled().equals(List.of("vanilla",TerrainPackPolicy.CONTINENT)),"adapter adds default in a new config");
      check(original.getEnabled().equals(List.of("vanilla")),"adapter never mutates caller config");
      check(TerrainPackSelection.configure(original,true)==original,"adapter safe mode returns unchanged config");
      Class<?> type=Class.forName("com.yourname.radaraddon.mixin.MixinMinecraftServerTerrainPacks");
      Method hook=type.getDeclaredMethod("radaraddon$terrainDefaultSelection",DataPackConfig.class,PackRepository.class,DataPackConfig.class,boolean.class,FeatureFlagSet.class);
      hook.setAccessible(true);
      DataPackConfig forwarded=(DataPackConfig)hook.invoke(null,original,new PackRepository(),original,false,new FeatureFlagSet());
      check(forwarded.getEnabled().equals(result.getEnabled()),"woven handler reflection reaches real adapter");
      check(hook.invoke(null,original,new PackRepository(),original,true,new FeatureFlagSet())==original,"woven handler forwards safe mode");
      ModifyVariable metadata=hook.getAnnotation(ModifyVariable.class);
      String descriptor="(Lnet/minecraft/server/packs/repository/PackRepository;Lnet/minecraft/world/level/DataPackConfig;ZLnet/minecraft/world/flag/FeatureFlagSet;)Lnet/minecraft/world/level/WorldDataConfiguration;";
      check(Arrays.asList(metadata.method()).contains("configurePackRepository"+descriptor) && Arrays.asList(metadata.method()).contains("m_246048_"+descriptor),"both exact 1.20.1 entry names");
      check(metadata.argsOnly() && metadata.ordinal()==0 && metadata.require()==1 && !metadata.remap() && metadata.at().value().equals("HEAD"),"required argument-only head hook");
      System.setProperty(TerrainPackPolicy.SWITCH,"invalid");
      try { hook.invoke(null,original,new PackRepository(),original,false,new FeatureFlagSet()); throw new AssertionError("bridge swallowed failure"); }
      catch(InvocationTargetException ex) { check(ex.getCause() instanceof IllegalArgumentException,"bridge preserves policy failure"); }
      System.out.println("TerrainPackHookCheck PASS "+checks+" API-fixture checks (not game weaving)");
    } finally { if(previous==null)System.clearProperty(TerrainPackPolicy.SWITCH);else System.setProperty(TerrainPackPolicy.SWITCH,previous); }
  }
}""",
}

def main():
    javac = shutil.which("javac")
    compiler = [javac] if javac else ["java", "-m", "jdk.compiler/com.sun.tools.javac.Main"]
    with tempfile.TemporaryDirectory(prefix="terrain-pack-hook-") as directory:
        temp = Path(directory)
        sources = []
        for name, code in FIXTURES.items():
            path = temp / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(code, encoding="utf-8")
            sources.append(str(path))
        sources.extend(str(SRC / name) for name in [
            "com/yourname/radaraddon/worldgen/zone/TerrainPackPolicy.java",
            "com/yourname/radaraddon/worldgen/zone/TerrainPackSelection.java",
            "com/yourname/radaraddon/mixin/MixinMinecraftServerTerrainPacks.java",
        ])
        subprocess.run(compiler + ["-source", "17", "-target", "17", "-d", str(temp / "classes")] + sources, check=True)
        subprocess.run(["java", "-cp", str(temp / "classes"), "TerrainPackHookCheck"], check=True)

if __name__ == "__main__":
    main()
