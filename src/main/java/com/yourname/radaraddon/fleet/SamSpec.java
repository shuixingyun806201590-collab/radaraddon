package com.yourname.radaraddon.fleet;

import com.google.gson.*;
import net.minecraft.world.phys.Vec3;

/** Immutable generated art coordinates, in blocks. Shared by client and server. */
public final class SamSpec {
 public final double[] bounds;
 public final double[][] collision,handoff;
 public final double[][][] nozzles;
 public SamSpec(JsonObject j){
  bounds=array(j.getAsJsonArray("bounds"));collision=arrays(j.getAsJsonArray("collision"));
  handoff=j.has("handoff")?arrays(j.getAsJsonArray("handoff")):new double[0][];
  JsonArray ns=j.getAsJsonArray("nozzles");nozzles=new double[ns==null?0:ns.size()][][];
  for(int i=0;i<nozzles.length;i++)nozzles[i]=arrays(ns.get(i).getAsJsonArray());
 }
 private static double[] array(JsonArray j){double[] a=new double[j.size()];for(int i=0;i<a.length;i++)a[i]=j.get(i).getAsDouble();return a;}
 private static double[][] arrays(JsonArray j){double[][] a=new double[j.size()][];for(int i=0;i<a.length;i++)a[i]=array(j.get(i).getAsJsonArray());return a;}
 public Vec3 center(int cell){double[] a=handoff[cell];return new Vec3(a[0],a[1],a[2]);}
 public Vec3 direction(int cell){double[] a=handoff[cell];return new Vec3(a[3],a[4],a[5]);}
 public float speed(int cell){return (float)Math.max(.15,Math.min(2,handoff[cell][6]));}
 public Vec3 nozzle(int cell,int tick){double[] a=nozzles[cell][Math.max(0,Math.min(nozzles[cell].length-1,tick))];return new Vec3(a[0],a[1],a[2]);}
 public FleetFootprint footprint(){return new FleetFootprint((int)Math.floor(bounds[0]),(int)Math.floor(bounds[1]),(int)Math.floor(bounds[2]),(int)Math.floor(bounds[3]-1e-6),(int)Math.floor(bounds[4]-1e-6),(int)Math.floor(bounds[5]-1e-6));}
}
