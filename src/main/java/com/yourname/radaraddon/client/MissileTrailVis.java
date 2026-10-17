package com.yourname.radaraddon.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.TextureSheetParticle;

/** Compatibility hook for the deployed particle constructors; distant visibility belongs to the ribbon. */
public final class MissileTrailVis {
 private MissileTrailVis(){}
 public static void scale(TextureSheetParticle particle,ClientLevel level,double x,double y,double z){
  if(particle==null||level==null)return;
  var mc=Minecraft.getInstance();if(mc.level!=level)return;
  double d=Math.sqrt(mc.gameRenderer.getMainCamera().getPosition().distanceToSqr(x,y,z));
  particle.scale((float)(1+.65*Math.max(0,Math.min(1,(d-80)/600))));
 }
}
