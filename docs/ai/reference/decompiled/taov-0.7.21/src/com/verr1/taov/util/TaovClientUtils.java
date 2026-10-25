package com.verr1.taov.util;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

@OnlyIn(Dist.CLIENT)
public class TaovClientUtils {
   public static Minecraft mc() {
      return Minecraft.m_91087_();
   }

   public static ClientLevel level() {
      return Minecraft.m_91087_().f_91073_;
   }

   public static Player player() {
      return Minecraft.m_91087_().f_91074_;
   }
}
