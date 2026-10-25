package com.verr1.taov.compact.vmod;

import com.verr1.taov.TaovMod;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.fml.ModList;
import org.joml.Vector3dc;

public class VModCompact {
   private static VModCompacter compacter;

   public static void init() {
      if (ModList.get().isLoaded("the_vmod")) {
         try {
            Class<?> clazz = Class.forName("com.verr1.taov.compact.vmod.impl.VModCompactImpl");
            compacter = (VModCompacter)clazz.getDeclaredConstructor().newInstance();
         } catch (Exception var1) {
            TaovMod.LOGGER.error("Failed to initialize vmod compact", var1);
         }
      }
   }

   public static boolean place(String vschem, ServerPlayer deployer, ServerLevel world, Vector3dc position) {
      return compacter == null ? false : compacter.place(vschem, deployer, world, position);
   }
}
