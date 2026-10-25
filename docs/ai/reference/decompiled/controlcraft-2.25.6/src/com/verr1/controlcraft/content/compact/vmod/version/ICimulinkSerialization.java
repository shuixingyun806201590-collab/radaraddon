package com.verr1.controlcraft.content.compact.vmod.version;

import com.verr1.controlcraft.content.links.CimulinkBlockEntity;
import java.util.List;
import java.util.Map;
import kotlin.Pair;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.valkyrienskies.core.api.ships.ServerShip;

public interface ICimulinkSerialization {
   CompoundTag onCopy(
      @NotNull ServerLevel var1,
      @NotNull BlockPos var2,
      @NotNull BlockState var3,
      @Nullable BlockEntity var4,
      @NotNull List<? extends ServerShip> var5,
      @NotNull Map<Long, ? extends Vector3d> var6
   );

   CompoundTag onPaste(
      @NotNull ServerLevel var1,
      @NotNull BlockPos var2,
      @NotNull BlockState var3,
      @NotNull Map<Long, Long> var4,
      @NotNull Map<Long, ? extends Pair<? extends Vector3d, ? extends Vector3d>> var5,
      @Nullable CompoundTag var6
   );

   void finalize(@NotNull CimulinkBlockEntity<?> var1, @NotNull CompoundTag var2);
}
