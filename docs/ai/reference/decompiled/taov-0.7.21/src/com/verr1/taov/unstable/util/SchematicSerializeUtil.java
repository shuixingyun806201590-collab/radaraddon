package com.verr1.taov.unstable.util;

import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.block.state.BlockState;
import net.spaceeye.valkyrien_ship_schematics.containers.v1.BlockItem;
import net.spaceeye.valkyrien_ship_schematics.containers.v1.BlockPaletteHashMapV1;
import net.spaceeye.valkyrien_ship_schematics.containers.v1.ChunkyBlockData;

public class SchematicSerializeUtil {
   public static CompoundTag serializePalette(BlockPaletteHashMapV1 palette) {
      CompoundTag tag = new CompoundTag();
      int size = palette.getPaletteSize();
      tag.m_128405_("size", size);

      for (int i = 0; i < size; i++) {
         BlockState state = Objects.requireNonNull(palette.fromId(i));
         tag.m_128365_(
            String.valueOf(i),
            (Tag)BlockState.f_61039_
               .encodeStart(NbtOps.f_128958_, state)
               .resultOrPartial(error -> System.err.println("Failed to serialize BlockState: " + error))
               .orElse(new CompoundTag())
         );
      }

      return tag;
   }

   public static BlockPaletteHashMapV1 deserializePalette(CompoundTag tag) throws NoSuchElementException {
      BlockPaletteHashMapV1 palette = new BlockPaletteHashMapV1();
      int size = tag.m_128451_("size");

      for (int i = 0; i < size; i++) {
         String key = String.valueOf(i);
         if (tag.m_128441_(key)) {
            CompoundTag stateTag = tag.m_128469_(key);
            BlockState state = (BlockState)BlockState.f_61039_
               .parse(NbtOps.f_128958_, stateTag)
               .resultOrPartial(error -> System.err.println("Failed to deserialize BlockState: " + error))
               .orElseThrow();
            palette.toId(state);
         }
      }

      return palette;
   }

   public static CompoundTag serializeChunkyBlockData(ChunkyBlockData<BlockItem> blockData) {
      CompoundTag tag = new CompoundTag();
      AtomicInteger size = new AtomicInteger(0);
      blockData.forEach((x, y, z, blockItem) -> {
         BlockPos pos = new BlockPos(x, y, z);
         CompoundTag blockTag = new CompoundTag();
         blockTag.m_128405_("paletteId", blockItem.getPaletteId());
         blockTag.m_128405_("extraDataId", blockItem.getExtraDataId());
         blockTag.m_128356_("pos", pos.m_121878_());
         tag.m_128365_(size.getAndIncrement() + "", blockTag);
         return null;
      });
      tag.m_128405_("size", size.get());
      return tag;
   }

   public static ChunkyBlockData<BlockItem> deserializeChunkyBlockData(CompoundTag tag) {
      ChunkyBlockData<BlockItem> blockData = new ChunkyBlockData();
      int size = tag.m_128451_("size");

      for (int i = 0; i < size; i++) {
         String key = String.valueOf(i);
         if (tag.m_128441_(key)) {
            CompoundTag blockTag = tag.m_128469_(key);
            int paletteId = blockTag.m_128451_("paletteId");
            int extraDataId = blockTag.m_128451_("extraDataId");
            long posLong = blockTag.m_128454_("pos");
            BlockPos pos = BlockPos.m_122022_(posLong);
            BlockItem item = new BlockItem(paletteId, extraDataId);
            blockData.add(pos.m_123341_(), pos.m_123342_(), pos.m_123343_(), item);
         }
      }

      return blockData;
   }
}
