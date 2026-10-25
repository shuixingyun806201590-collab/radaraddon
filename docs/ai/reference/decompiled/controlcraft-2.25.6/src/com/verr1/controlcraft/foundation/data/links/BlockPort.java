package com.verr1.controlcraft.foundation.data.links;

import com.verr1.controlcraft.foundation.data.WorldBlockPos;
import com.verr1.controlcraft.utils.CompoundTagBuilder;
import com.verr1.controlcraft.utils.SerializeUtils;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.nbt.CompoundTag;
import org.jetbrains.annotations.NotNull;

public record BlockPort(@NotNull WorldBlockPos pos, String portName) {
   public static final BlockPort EMPTY = new BlockPort(WorldBlockPos.NULL, "");

   @Override
   public boolean equals(Object obj) {
      if (this == obj) {
         return true;
      } else {
         return !(obj instanceof BlockPort other) ? false : this.pos.equals(other.pos) && this.portName.equals(other.portName);
      }
   }

   @NotNull
   @Override
   public String toString() {
      return "[" + this.portName + " | " + this.pos.pos().m_123344_() + "]";
   }

   public BlockPort offset(BlockPos offsetPos) {
      return new BlockPort(new WorldBlockPos(this.pos.dimensionID(), this.pos.pos().m_121955_(offsetPos)), this.portName);
   }

   public BlockPort offset(Function<BlockPos, BlockPos> offsetComputer) {
      BlockPos oldBlockPos = this.pos.pos();
      return new BlockPort(new WorldBlockPos(this.pos.dimensionID(), oldBlockPos.m_121955_((Vec3i)offsetComputer.apply(oldBlockPos))), this.portName);
   }

   @Override
   public int hashCode() {
      return this.pos.hashCode() ^ this.portName().hashCode();
   }

   public CompoundTag serialize() {
      return CompoundTagBuilder.create()
         .withCompound("pos", this.pos.serialize())
         .withCompound("port_name", SerializeUtils.STRING.serialize(this.portName))
         .build();
   }

   public static BlockPort deserialize(CompoundTag tag) {
      return new BlockPort(WorldBlockPos.deserialize(tag.m_128469_("pos")), SerializeUtils.STRING.deserialize(tag.m_128469_("port_name")));
   }
}
