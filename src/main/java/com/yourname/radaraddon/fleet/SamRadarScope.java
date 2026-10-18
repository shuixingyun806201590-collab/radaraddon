package com.yourname.radaraddon.fleet;

import net.minecraft.world.entity.Entity;

/** Server call scope only; copied into persistent projectile data before it ends. */
public final class SamRadarScope {
 private static final ThreadLocal<SamRadarIntent> CURRENT=new ThreadLocal<>();
 private SamRadarScope(){}
 public static void begin(SamRadarIntent intent){CURRENT.set(intent);}
 public static void end(){CURRENT.remove();}
 public static void bind(Entity projectile){
  SamRadarIntent intent=CURRENT.get();if(intent==null)return;
  var n=projectile.getPersistentData();n.putUUID("SamFcrPlayer",intent.player);n.putLong("SamFcrPos",intent.console.asLong());intent.reserved=true;
 }
}
