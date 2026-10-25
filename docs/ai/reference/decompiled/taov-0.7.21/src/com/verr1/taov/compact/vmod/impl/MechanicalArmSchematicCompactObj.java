package com.verr1.taov.compact.vmod.impl;

import com.simibubi.create.content.kinetics.mechanicalArm.ArmBlockEntity;
import java.util.List;
import java.util.Map;
import kotlin.Pair;
import kotlin.Unit;
import kotlin.jvm.functions.Function0;
import kotlin.jvm.functions.Function1;
import kotlin.jvm.functions.Function2;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.spaceeye.vmod.compat.schem.SchemCompatItem;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.valkyrienskies.core.api.ships.ServerShip;

public class MechanicalArmSchematicCompactObj implements SchemCompatItem {
   public void onCopy(
      @NotNull ServerLevel serverLevel,
      @NotNull BlockPos blockPos,
      @NotNull BlockState blockState,
      @NotNull List<? extends ServerShip> list,
      @NotNull Map<Long, ? extends Vector3d> map,
      @Nullable BlockEntity blockEntity,
      @Nullable CompoundTag compoundTag,
      @NotNull Function0<Unit> function0
   ) {
      if (!(blockEntity instanceof ArmBlockEntity arm)) {
         ;
      }
   }

   public void onPaste(
      @NotNull ServerLevel serverLevel,
      @NotNull Map<Long, Long> map,
      @NotNull Map<Long, ? extends Pair<? extends Vector3d, ? extends Vector3d>> map1,
      @NotNull CompoundTag compoundTag,
      @NotNull BlockPos blockPos,
      @NotNull BlockState blockState,
      @NotNull Function2<? super Boolean, ? super Function1<? super CompoundTag, ? extends CompoundTag>, Unit> function2,
      @NotNull Function1<? super Function1<? super BlockEntity, Unit>, Unit> function1
   ) {
   }

   public void onEntityCopy(
      @NotNull ServerLevel serverLevel,
      @NotNull Entity entity,
      @NotNull CompoundTag compoundTag,
      @NotNull net.spaceeye.vmod.utils.Vector3d vector3d,
      @NotNull net.spaceeye.vmod.utils.Vector3d vector3d1
   ) {
   }

   public void onEntityPaste(
      @NotNull ServerLevel serverLevel,
      @NotNull Map<Long, Long> map,
      @NotNull CompoundTag compoundTag,
      @NotNull net.spaceeye.vmod.utils.Vector3d vector3d,
      @NotNull net.spaceeye.vmod.utils.Vector3d vector3d1
   ) {
   }
}
