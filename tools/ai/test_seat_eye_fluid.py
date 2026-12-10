"""Compile the actual eye-fluid redirect against counting world doubles; never launch MC."""
from pathlib import Path
import subprocess, tempfile, shutil
root=Path(__file__).resolve().parents[2]
sources={
"net/minecraft/core/BlockPos.java":"package net.minecraft.core; public record BlockPos(int x,int y,int z){ public int getX(){return x;} public int getZ(){return z;} }",
"net/minecraft/world/level/material/FluidState.java":"package net.minecraft.world.level.material; public class FluidState {}",
"net/minecraft/world/level/material/Fluids.java":"package net.minecraft.world.level.material; public class Fluids { public static final Fluids EMPTY=new Fluids(); private final FluidState state=new FluidState(); public FluidState defaultFluidState(){return state;} }",
"net/minecraft/world/level/Level.java":"package net.minecraft.world.level; import net.minecraft.core.BlockPos; import net.minecraft.world.level.material.FluidState; public class Level { public int reads; public FluidState fluid=new FluidState(); public FluidState getFluidState(BlockPos p){reads++;return fluid;} }",
"net/minecraft/server/level/ServerLevel.java":"package net.minecraft.server.level; public class ServerLevel extends net.minecraft.world.level.Level {public boolean loaded; public int lookups,cx,cz; public ServerLevel getChunkSource(){return this;} public Object getChunkNow(int x,int z){lookups++;cx=x;cz=z;return loaded?this:null;} }",
"net/minecraft/world/entity/Entity.java":"package net.minecraft.world.entity; public class Entity {}",
"net/minecraft/server/level/ServerPlayer.java":"package net.minecraft.server.level; public class ServerPlayer extends com.yourname.radaraddon.mixin.create.MixinContraptionEyeFluid {}",
"com/yourname/radaraddon/world/RiderWorldHeight.java":"package com.yourname.radaraddon.world; public class RiderWorldHeight { public static boolean missingFluidCell(net.minecraft.server.level.ServerPlayer p, net.minecraft.server.level.ServerLevel l, net.minecraft.core.BlockPos pos){throw new AssertionError(\"Original contraption-only regression must never enter player branch; see test_eye_fluid_reads.py for real helper coverage\");} }",
"com/simibubi/create/content/contraptions/AbstractContraptionEntity.java":"package com.simibubi.create.content.contraptions; public class AbstractContraptionEntity extends com.yourname.radaraddon.mixin.create.MixinContraptionEyeFluid {}",
"org/spongepowered/asm/mixin/Mixin.java":"package org.spongepowered.asm.mixin; public @interface Mixin {Class<?> value();int priority();}",
"org/spongepowered/asm/mixin/Unique.java":"package org.spongepowered.asm.mixin; public @interface Unique {}",
"org/spongepowered/asm/mixin/injection/At.java":"package org.spongepowered.asm.mixin.injection; public @interface At {String value();String target();}",
"org/spongepowered/asm/mixin/injection/Group.java":"package org.spongepowered.asm.mixin.injection; public @interface Group {String name();int min();int max();}",
"org/spongepowered/asm/mixin/injection/Redirect.java":"package org.spongepowered.asm.mixin.injection; public @interface Redirect {String method();At at();boolean remap();int require();}",
"Check.java":r'''import net.minecraft.core.BlockPos;import net.minecraft.world.level.Level;import net.minecraft.server.level.ServerLevel;import net.minecraft.world.level.material.Fluids;import com.yourname.radaraddon.mixin.create.MixinContraptionEyeFluid;import com.yourname.radaraddon.world.LoadedEyeFluidProbe;
public class Check extends MixinContraptionEyeFluid implements LoadedEyeFluidProbe {
 static int n;static void ok(boolean b){n++;if(!b)throw new AssertionError("case "+n);}
 public static void main(String[] a)throws Exception{
  var method=MixinContraptionEyeFluid.class.getDeclaredMethod("radaraddon$loadedEyeFluid",Level.class,BlockPos.class);method.setAccessible(true);
  var seat=new Check();var server=new ServerLevel();var pos=new BlockPos(-17,200,31);
  ok(method.invoke(seat,server,pos)==Fluids.EMPTY.defaultFluidState());ok(server.reads==0);ok(server.cx==-2&&server.cz==1);
  server.loaded=true;ok(method.invoke(seat,server,pos)==server.fluid);ok(server.reads==1);
  server.fluid=Fluids.EMPTY.defaultFluidState();ok(method.invoke(seat,server,pos)==server.fluid);ok(server.reads==2);
  server.loaded=false;ok(method.invoke(seat,server,new BlockPos(30000000,200,-30000000))==Fluids.EMPTY.defaultFluidState());ok(server.reads==2);
  var normal=new MixinContraptionEyeFluid(){};method.invoke(normal,server,pos);ok(server.reads==3);
  var create=new com.simibubi.create.content.contraptions.AbstractContraptionEntity();ok(method.invoke(create,server,pos)==Fluids.EMPTY.defaultFluidState());ok(server.reads==3);
  server.loaded=true;ok(method.invoke(create,server,pos)==server.fluid);ok(server.reads==4);
  var client=new Level();ok(method.invoke(seat,client,pos)==client.fluid);ok(client.reads==1);
  for(String name:new String[]{"radaraddon$eyeFluidDev","radaraddon$eyeFluidSrg"}){var m=MixinContraptionEyeFluid.class.getDeclaredMethod(name,Level.class,BlockPos.class);m.setAccessible(true);server.loaded=false;ok(m.invoke(seat,server,pos)==Fluids.EMPTY.defaultFluidState());ok(server.reads==4);server.loaded=true;ok(m.invoke(seat,server,pos)==server.fluid);server.reads=4;}
  System.out.println("PASS "+n+" eye-fluid checks (production redirect, counting doubles; not game validation)");
 }
}'''
}
with tempfile.TemporaryDirectory(prefix="seat-eye-fluid-") as d:
 out=Path(d)
 for name,body in sources.items():
  f=out/name;f.parent.mkdir(parents=True,exist_ok=True);f.write_text(body,encoding="utf-8")
 for name in ["mixin/create/MixinContraptionEyeFluid.java","world/LoadedEyeFluidProbe.java"]:
  f=out/"com/yourname/radaraddon"/name;f.parent.mkdir(parents=True,exist_ok=True);shutil.copyfile(root/"src/main/java/com/yourname/radaraddon"/name,f)
 subprocess.run(["javac","-encoding","UTF-8","-d",str(out/"classes"),*[str(f) for f in out.rglob("*.java")]],check=True)
 subprocess.run(["java","-cp",str(out/"classes"),"Check"],check=True)
