package com.yourname.radaraddon.vs2.facade;

public final class VsVersion {
   private static Boolean vs24;
   private static Boolean gtpa;
   private static Boolean gtf;

   private VsVersion() {
   }

   public static synchronized boolean isVs24OrNewer() {
      if (vs24 == null) {
         vs24 = classPresent("org.valkyrienskies.mod.common.util.GameToPhysicsAdapter")
            || classPresent("org.valkyrienskies.mod.api.ValkyrienSkies")
            || classPresent("org.valkyrienskies.mod.api.VsApi");
      }

      return vs24;
   }

   public static synchronized boolean hasGameToPhysicsAdapter() {
      if (gtpa == null) {
         gtpa = classPresent("org.valkyrienskies.mod.common.util.GameToPhysicsAdapter");
      }

      return gtpa;
   }

   public static synchronized boolean hasGameTickForceApplier() {
      if (gtf == null) {
         gtf = classPresent("org.valkyrienskies.mod.common.util.GameTickForceApplier");
      }

      return gtf;
   }

   private static boolean classPresent(String name) {
      try {
         Class.forName(name, false, VsVersion.class.getClassLoader());
         return true;
      } catch (Throwable var2) {
         return false;
      }
   }
}
