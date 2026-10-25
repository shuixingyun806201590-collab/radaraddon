package com.verr1.controlcraft.content.compact.createbigcannons;

import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import dan200.computercraft.api.peripheral.IPeripheral;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.Level.ExplosionInteraction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.fml.ModList;
import org.jetbrains.annotations.Nullable;

public class CreateBigCannonsCompact {
   static ICBCCompactAccess getter;

   @Nullable
   public static IPeripheral cannonMountPeripheral(ServerLevel level, BlockPos pos) {
      return getter == null ? null : getter.getComputercraft(level, pos);
   }

   @Nullable
   public static NamedComponent cannonMountPlant(ServerLevel level, BlockPos pos) {
      return getter == null ? null : getter.getCimulink(level, pos);
   }

   @Nullable
   public static BlockState cannonMountBlock(int type) {
      return getter == null ? null : getter.cannonMountBlock(type);
   }

   @Nullable
   public static APAutocannonAccess createAutocannonAp(Level level) {
      return getter == null ? null : getter.createAutocannonAp(level);
   }

   @Nullable
   public static Projectile createHEShell(Level level) {
      return getter == null ? null : getter.createHEShell(level);
   }

   public static void createExplosion(Level level, double x, double y, double z, double radius, boolean fire, ExplosionInteraction interaction) {
      if (getter != null) {
         getter.createExplosion(level, x, y, z, radius, fire, interaction);
      }
   }

   public static void init() {
      if (ModList.get().isLoaded("createbigcannons")) {
         try {
            Class<?> clazz = Class.forName("com.verr1.controlcraft.content.compact.createbigcannons.impl.CBCCompactAccessImpl");
            getter = (ICBCCompactAccess)clazz.getDeclaredConstructor().newInstance();
         } catch (Exception var1) {
            throw new RuntimeException("Failed to initialize CreateBigCannonsCompact", var1);
         }
      }
   }
}
