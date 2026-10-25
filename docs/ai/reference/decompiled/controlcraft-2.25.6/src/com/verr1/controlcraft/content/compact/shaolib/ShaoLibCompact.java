package com.verr1.controlcraft.content.compact.shaolib;

import com.verr1.controlcraft.ControlCraft;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.ClipContext.Block;
import net.minecraft.world.level.ClipContext.Fluid;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fml.ModList;

public class ShaoLibCompact {
   public static IShaoLibProxy getter;

   public static BlockHitResult fastClip(ServerLevel level, Vec3 start, Vec3 end) {
      return getter == null ? level.m_45547_(new ClipContext(start, end, Block.COLLIDER, Fluid.NONE, null)) : getter.fastClip(level, start, end);
   }

   public static void init() {
      if (ModList.get().isLoaded("shaolib")) {
         try {
            Class<?> clazz = Class.forName("com.verr1.controlcraft.content.compact.shaolib.impl.ShaoLibProxyImpl");
            getter = (IShaoLibProxy)clazz.getDeclaredConstructor().newInstance();
         } catch (Exception var1) {
            ControlCraft.LOGGER.error("Failed to initialize ShaoLib Compact", var1);
         }
      }
   }
}
