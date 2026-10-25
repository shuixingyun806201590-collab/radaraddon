package com.verr1.controlcraft.content.compact.vmod;

import com.verr1.controlcraft.ControlCraft;
import com.verr1.controlcraft.content.blocks.motor.AbstractMotor;
import java.util.List;
import java.util.Map;
import kotlin.Pair;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.spaceeye.valkyrien_ship_schematics.interfaces.ICopyableBlock;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.valkyrienskies.core.api.ships.ServerShip;

public interface CopyableMotor extends ICopyableBlock {
   @Nullable
   default CompoundTag onCopy(
      @NotNull ServerLevel serverLevel,
      @NotNull BlockPos blockPos,
      @NotNull BlockState blockState,
      @Nullable BlockEntity blockEntity,
      @NotNull List<? extends ServerShip> list,
      @NotNull Map<Long, ? extends Vector3d> map
   ) {
      ControlCraft.LOGGER.info("On Copy Called");
      return blockEntity instanceof AbstractMotor motor ? VSchematicCompactCenter.PreWriteMotorVModCompact(motor) : null;
   }

   @Nullable
   default CompoundTag onPaste(
      @NotNull ServerLevel serverLevel,
      @NotNull BlockPos blockPos,
      @NotNull BlockState blockState,
      @NotNull Map<Long, Long> map,
      @NotNull Map<Long, ? extends Pair<? extends Vector3d, ? extends Vector3d>> map1,
      @Nullable CompoundTag compoundTag
   ) {
      return VSchematicCompactCenter.PreMotorReadVModCompact(serverLevel, map, map1, compoundTag);
   }
}
