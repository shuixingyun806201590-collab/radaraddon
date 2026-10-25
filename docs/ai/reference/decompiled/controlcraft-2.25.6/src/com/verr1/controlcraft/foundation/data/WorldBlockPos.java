package com.verr1.controlcraft.foundation.data;

import com.verr1.controlcraft.utils.CompoundTagBuilder;
import com.verr1.controlcraft.utils.SerializeUtils;
import java.util.Objects;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.NotNull;
import org.valkyrienskies.mod.common.VSGameUtilsKt;

public record WorldBlockPos(String dimensionID, BlockPos pos) {
   public static final WorldBlockPos NULL = new WorldBlockPos("minecraft:overworld", BlockPos.f_121853_);

   public static WorldBlockPos of(Level level, BlockPos pos) {
      String d = VSGameUtilsKt.getDimensionId(level);
      return new WorldBlockPos(d, pos);
   }

   @Override
   public boolean equals(Object o) {
      if (o != null && this.getClass() == o.getClass()) {
         WorldBlockPos that = (WorldBlockPos)o;
         return Objects.equals(this.pos, that.pos) && Objects.equals(this.dimensionID, that.dimensionID);
      } else {
         return false;
      }
   }

   @Override
   public int hashCode() {
      return Objects.hash(this.dimensionID, this.pos);
   }

   public GlobalPos globalPos() {
      return GlobalPos.m_122643_(this.key(), this.pos);
   }

   private ResourceKey<Level> key() {
      return VSGameUtilsKt.getResourceKey(this.dimensionID);
   }

   @Nullable
   public ServerLevel level(@NotNull MinecraftServer server) {
      return server.m_129880_(this.key());
   }

   @Override
   public String toString() {
      return "[" + this.dimensionID + "-" + this.pos.m_123344_() + "]";
   }

   public CompoundTag serialize() {
      return CompoundTagBuilder.create()
         .withCompound("pos", SerializeUtils.LONG.serialize(this.pos.m_121878_()))
         .withCompound("dimension", SerializeUtils.STRING.serialize(this.dimensionID))
         .build();
   }

   public static WorldBlockPos deserialize(CompoundTag tag) {
      String dim = SerializeUtils.STRING.deserialize(tag.m_128469_("dimension"));
      long posLong = SerializeUtils.LONG.deserialize(tag.m_128469_("pos"));
      return new WorldBlockPos(dim, BlockPos.m_122022_(posLong));
   }
}
