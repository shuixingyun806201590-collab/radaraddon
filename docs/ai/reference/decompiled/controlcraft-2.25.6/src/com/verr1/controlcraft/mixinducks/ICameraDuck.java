package com.verr1.controlcraft.mixinducks;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3dc;
import org.spongepowered.asm.mixin.Unique;
import org.valkyrienskies.core.api.ships.ClientShip;

public interface ICameraDuck {
   void controlCraft$setDetached(boolean var1);

   @Unique
   void controlCraft$setupWithShipMounted(
      @NotNull BlockGetter var1, @NotNull Entity var2, boolean var3, boolean var4, float var5, @Nullable ClientShip var6, @NotNull Vector3dc var7, boolean var8
   );
}
