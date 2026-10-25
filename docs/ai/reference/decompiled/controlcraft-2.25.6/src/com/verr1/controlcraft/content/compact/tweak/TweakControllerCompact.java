package com.verr1.controlcraft.content.compact.tweak;

import com.verr1.controlcraft.ControlCraft;
import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.fml.ModList;
import org.jetbrains.annotations.Nullable;

public class TweakControllerCompact {
   public static ITweakedControllerComponentGetter getter;

   @Nullable
   public static NamedComponent tweakedControllerPlant(ServerLevel level, BlockPos pos) {
      return getter == null ? null : getter.tweakedControllerPlant(level, pos);
   }

   public static BlockState lecternBlock() {
      return getter == null ? null : getter.lecternBlock();
   }

   public static boolean tweakControllerInHand(Player player) {
      return getter == null ? false : getter.tweakControllerInHand(player);
   }

   public static void init() {
      if (ModList.get().isLoaded("create_tweaked_controllers")) {
         try {
            Class<?> clazz = Class.forName("com.verr1.controlcraft.content.compact.tweak.impl.ITweakedControllerComponentGetterImpl");
            getter = (ITweakedControllerComponentGetter)clazz.getDeclaredConstructor().newInstance();
         } catch (Exception var1) {
            ControlCraft.LOGGER.error("Failed to initialize TweakControllerCompact", var1);
         }
      }
   }
}
