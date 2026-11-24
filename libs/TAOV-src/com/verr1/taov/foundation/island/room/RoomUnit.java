package com.verr1.taov.foundation.island.room;

import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import java.util.List;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.jetbrains.annotations.Nullable;

public class RoomUnit {
   public static final Serializer<RoomUnit> SER = SerializeUtils.of(RoomUnit::serialize, RoomUnit::deserialize);
   public long roomId = -1L;
   public double area;
   public double comfortableness;
   public double luxuriness;
   public double airRatio;
   public boolean isBroken;
   public RoomTypes type;

   @Nullable
   public RoomBounds getBounds(ServerLevel level) {
      return this.roomId < 0L ? null : RoomRegistry.get(level).getBounds(this.roomId);
   }

   @Nullable
   public AABB getAABB(ServerLevel level) {
      RoomBounds b = this.getBounds(level);
      return b == null ? null : b.toAABB();
   }

   @Nullable
   public BlockPos getMin(ServerLevel level) {
      RoomBounds b = this.getBounds(level);
      return b == null ? null : b.min;
   }

   @Nullable
   public BlockPos getMax(ServerLevel level) {
      RoomBounds b = this.getBounds(level);
      return b == null ? null : b.max;
   }

   public CompoundTag serialize() {
      CompoundTag tag = new CompoundTag();
      tag.m_128356_("RoomId", this.roomId);
      tag.m_128347_("Area", this.area);
      tag.m_128347_("Comfortableness", this.comfortableness);
      tag.m_128347_("Luxuriness", this.luxuriness);
      tag.m_128347_("AirRatio", this.airRatio);
      tag.m_128379_("IsBroken", this.isBroken);
      tag.m_128365_("Type", SerializeUtils.ofEnum(RoomTypes.class).serialize(this.type));
      this.writeExtra(tag);
      return tag;
   }

   protected void readExtra(CompoundTag tag) {
   }

   protected void writeExtra(CompoundTag tag) {
   }

   @Override
   public boolean equals(Object o) {
      if (this == o) {
         return true;
      } else {
         return o instanceof RoomUnit other ? this.roomId == other.roomId : false;
      }
   }

   @Override
   public int hashCode() {
      return Long.hashCode(this.roomId);
   }

   public void tickRoom(ServerLevel level, int tickDuration) {
   }

   @OnlyIn(Dist.CLIENT)
   public List<AbstractWidget> buildTypeWidgets(int pcX, int baseY, BlockPos hotelPos, int roomIndex, String lang) {
      return List.of();
   }

   public void updateByContext(RoomEvalContext context) {
      this.comfortableness = context.comfortableness;
      this.luxuriness = context.luxuriness;
      this.area = context.area;
      this.airRatio = context.airRatio;
      this.isBroken = context.isBroken;
   }

   public static RoomUnit deserialize(CompoundTag tag) {
      RoomTypes type = (RoomTypes)SerializeUtils.ofEnum(RoomTypes.class).deserialize(tag.m_128469_("Type"));
      RoomUnit u = type.createInstance();
      u.type = type;
      u.roomId = tag.m_128454_("RoomId");
      u.area = tag.m_128459_("Area");
      u.comfortableness = tag.m_128459_("Comfortableness");
      u.luxuriness = tag.m_128459_("Luxuriness");
      u.airRatio = tag.m_128459_("AirRatio");
      u.isBroken = tag.m_128471_("IsBroken");
      u.readExtra(tag);
      return u;
   }
}
