package com.yourname.radaraddon.vs2.facade;

import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VSCompat;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

public final class VsFacade {
   private VsFacade() {
   }

   @Nullable
   public static Object shipAt(Level level, BlockPos pos) {
      return VsPhysics.shipAt(level, pos);
   }

   public static List<Object> allShips(Level level) {
      return VsPhysics.allShips(level);
   }

   public static long shipId(@Nullable Object ship) {
      return VsPhysics.shipId(ship);
   }

   @Nullable
   public static Vec3 worldPos(@Nullable Object ship) {
      return VsPhysics.worldPos(ship);
   }

   public static double mass(@Nullable Object ship) {
      return VsPhysics.mass(ship);
   }

   public static boolean wake(@Nullable Object ship) {
      return VsPhysics.wake(ship);
   }

   public static boolean setStatic(@Nullable Object ship, boolean value) {
      return VsPhysics.setStatic(ship, value);
   }

   public static void applyForce(@Nullable Object ship, Vec3 forceNewtons) {
      VsPhysics.applyForce(ship, forceNewtons);
   }

   public static void applyForce(@Nullable Object ship, @Nullable Object applier, Vec3 forceNewtons) {
      VsPhysics.applyForce(ship, applier, forceNewtons);
   }

   public static void applyTorque(@Nullable Object ship, Vec3 torque) {
      VsPhysics.applyTorque(ship, torque);
   }

   @Nullable
   public static Object attachApplier(@Nullable Object ship) {
      return VsPhysics.attachApplier(ship);
   }

   public static boolean isVs24() {
      return VsVersion.isVs24OrNewer();
   }

   @Nullable
   public static Object shipById(Level level, long id) {
      return VS2ReflectionHelper.getShipById(level, id);
   }

   public static Vec3 transformToWorld(@Nullable Object ship, Vec3 local) {
      return VSCompat.transformToWorld(ship, local);
   }
}
