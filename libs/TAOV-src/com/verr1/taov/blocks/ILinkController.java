package com.verr1.taov.blocks;

import com.verr1.controlcraft.foundation.BlockEntityGetter;
import com.verr1.controlcraft.foundation.data.WorldBlockPos;
import com.verr1.controlcraft.utils.CompoundTagBuilder;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;

public interface ILinkController<T> {
   ILinkController.Links getLinks();

   BlockPos m_58899_();

   Direction getDirection();

   Level level();

   Class<T> clazz();

   static BlockPos toAbsolute(BlockPos rotatedOffset, Direction facing) {
      return switch (facing) {
         case NORTH -> new BlockPos(-rotatedOffset.m_123341_(), rotatedOffset.m_123342_(), -rotatedOffset.m_123343_());
         case SOUTH -> new BlockPos(rotatedOffset.m_123341_(), rotatedOffset.m_123342_(), rotatedOffset.m_123343_());
         case WEST -> new BlockPos(rotatedOffset.m_123343_(), rotatedOffset.m_123342_(), -rotatedOffset.m_123341_());
         case EAST -> new BlockPos(-rotatedOffset.m_123343_(), rotatedOffset.m_123342_(), rotatedOffset.m_123341_());
         default -> rotatedOffset;
      };
   }

   static BlockPos toRotated(BlockPos absOffset, Direction facing) {
      return switch (facing) {
         case NORTH -> new BlockPos(-absOffset.m_123341_(), absOffset.m_123342_(), -absOffset.m_123343_());
         case SOUTH -> new BlockPos(absOffset.m_123341_(), absOffset.m_123342_(), absOffset.m_123343_());
         case WEST -> new BlockPos(-absOffset.m_123343_(), absOffset.m_123342_(), absOffset.m_123341_());
         case EAST -> new BlockPos(absOffset.m_123343_(), absOffset.m_123342_(), -absOffset.m_123341_());
         default -> absOffset;
      };
   }

   default void add(BlockPos absPosition) {
      BlockPos offset = absPosition.m_121996_(this.m_58899_());
      if (!this.getLinks().offsets.contains(offset)) {
         this.getLinks().offsets.add(toRotated(offset, this.getDirection()));
      }
   }

   default void remove(BlockPos absPosition) {
      BlockPos offset = absPosition.m_121996_(this.m_58899_());
      this.getLinks().offsets.remove(toRotated(offset, this.getDirection()));
   }

   default List<T> all() {
      return this.getLinks().offsets.stream().map(this::getRotated).filter(Optional::isPresent).map(Optional::get).toList();
   }

   default Optional<T> getAbsolute(BlockPos absoluteOffset) {
      BlockPos absPosition = absoluteOffset.m_121955_(this.m_58899_());
      return BlockEntityGetter.INSTANCE.getBlockEntityAt(WorldBlockPos.of(this.level(), absPosition), this.clazz());
   }

   default Optional<T> getRotated(BlockPos rotatedOffset) {
      return this.getAbsolute(toAbsolute(rotatedOffset, this.getDirection()));
   }

   public static record Links(List<BlockPos> offsets) {
      public static final Serializer<List<BlockPos>> BLOCK_POS = SerializeUtils.ofList(SerializeUtils.BLOCK_POS);

      public Links(List<BlockPos> offsets) {
         this.offsets = new ArrayList<>(offsets);
      }

      public CompoundTag serialize() {
         return CompoundTagBuilder.create().withCompound("offsets", BLOCK_POS.serialize(this.offsets)).build();
      }

      public void deserialize(CompoundTag nbt) {
         this.offsets.clear();
         this.offsets.addAll((Collection<? extends BlockPos>)BLOCK_POS.deserialize(nbt.m_128469_("offsets")));
      }

      public void addLink(BlockPos pos) {
         this.offsets.add(pos);
      }

      public void addAllLinks(List<BlockPos> newOffsets) {
         this.offsets.addAll(newOffsets);
      }

      public void clearLinks() {
         this.offsets.clear();
      }

      public int getLinkSize() {
         return this.offsets.size();
      }

      public void subList(int num) {
         int index = Math.min(this.offsets.size(), num);
         this.offsets.subList(0, index);
      }

      public void filterByDistance(int maxDist) {
         this.offsets.forEach(o -> {
            int dist = o.m_123333_(new BlockPos(0, 0, 0));
            if (dist > maxDist) {
               this.offsets.remove(o);
            }
         });
      }
   }
}
