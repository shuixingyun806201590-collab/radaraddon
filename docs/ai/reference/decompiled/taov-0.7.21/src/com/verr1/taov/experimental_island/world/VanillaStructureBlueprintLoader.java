package com.verr1.taov.experimental_island.world;

import com.verr1.taov.experimental_island.domain.HorizontalBounds;
import com.verr1.taov.util.TaovBlockRotationUtils;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

public final class VanillaStructureBlueprintLoader {
   private final MinecraftServer server;
   private final Map<String, Optional<BlueprintLayout>> cache = new LinkedHashMap<>();
   private final Map<String, Optional<BlueprintMetadata>> metadataCache = new LinkedHashMap<>();
   private final Map<String, Optional<BlueprintMetadata>> rotatedMetadataCache = new LinkedHashMap<>();

   public VanillaStructureBlueprintLoader(MinecraftServer server) {
      this.server = server;
   }

   public Optional<BlueprintLayout> load(String blueprintId) {
      if (blueprintId != null && !blueprintId.isBlank()) {
         Optional<BlueprintLayout> cached = this.cache.get(blueprintId);
         if (cached != null) {
            return cached;
         } else {
            Optional<BlueprintLayout> loaded = this.loadUncached(blueprintId);
            this.cache.put(blueprintId, loaded);
            return loaded;
         }
      } else {
         return Optional.empty();
      }
   }

   public void clear() {
      this.cache.clear();
      this.metadataCache.clear();
      this.rotatedMetadataCache.clear();
   }

   public Optional<BlueprintMetadata> metadata(String blueprintId) {
      if (blueprintId != null && !blueprintId.isBlank()) {
         Optional<BlueprintMetadata> cached = this.metadataCache.get(blueprintId);
         if (cached != null) {
            return cached;
         } else {
            Optional<BlueprintMetadata> loaded = this.load(blueprintId).map(BlueprintMetadata::fromLayout);
            this.metadataCache.put(blueprintId, loaded);
            return loaded;
         }
      } else {
         return Optional.empty();
      }
   }

   public Optional<BlueprintMetadata> metadata(String blueprintId, Direction facing) {
      if (blueprintId != null && !blueprintId.isBlank()) {
         Direction horizontal = facing != null && facing.m_122434_().m_122479_() ? facing : Direction.SOUTH;
         String cacheKey = blueprintId + "|" + horizontal.m_7912_();
         Optional<BlueprintMetadata> cached = this.rotatedMetadataCache.get(cacheKey);
         if (cached != null) {
            return cached;
         } else {
            Optional<BlueprintMetadata> loaded = this.metadata(blueprintId).map(metadata -> this.rotateMetadata(metadata, horizontal));
            this.rotatedMetadataCache.put(cacheKey, loaded);
            return loaded;
         }
      } else {
         return Optional.empty();
      }
   }

   public Map<BlockPos, BlueprintCell> rotate(BlueprintLayout layout, Direction facing) {
      Map<BlockPos, BlueprintCell> rotated = new LinkedHashMap<>();
      Rotation rotation = this.rotationFromSouth(facing);

      for (BlueprintCell cell : layout.cells().values()) {
         BlockPos rotatedPos = TaovBlockRotationUtils.fromSouth(cell.relativePos(), facing);
         BlockState rotatedState = cell.state().m_60717_(rotation);
         rotated.put(rotatedPos, new BlueprintCell(rotatedPos, rotatedState, cell.blockEntityTag()));
      }

      return rotated;
   }

   private Optional<BlueprintLayout> loadUncached(String blueprintId) {
      ResourceLocation id = ResourceLocation.m_135820_(blueprintId);
      if (id == null) {
         return Optional.empty();
      } else {
         ResourceLocation resourceId = new ResourceLocation(id.m_135827_(), "structures/" + id.m_135815_() + ".nbt");
         ResourceManager resourceManager = this.server.m_177941_();
         Optional<Resource> resource = resourceManager.m_213713_(resourceId);
         if (resource.isEmpty()) {
            return Optional.empty();
         } else {
            try {
               Optional var21;
               try (InputStream inputStream = resource.get().m_215507_()) {
                  CompoundTag tag = NbtIo.m_128939_(inputStream);
                  List<BlockState> palette = this.readPalette(tag.m_128437_("palette", 10));
                  Map<BlockPos, BlueprintCell> cells = new LinkedHashMap<>();
                  ListTag blocks = tag.m_128437_("blocks", 10);

                  for (int i = 0; i < blocks.size(); i++) {
                     CompoundTag blockTag = blocks.m_128728_(i);
                     int paletteIndex = blockTag.m_128451_("state");
                     if (paletteIndex >= 0 && paletteIndex < palette.size()) {
                        BlockState state = palette.get(paletteIndex);
                        if (!state.m_60795_()) {
                           ListTag pos = blockTag.m_128437_("pos", 3);
                           if (pos.size() >= 3) {
                              BlockPos relativePos = new BlockPos(pos.m_128763_(0), pos.m_128763_(1), pos.m_128763_(2));
                              CompoundTag blockEntityTag = blockTag.m_128425_("nbt", 10) ? blockTag.m_128469_("nbt").m_6426_() : null;
                              cells.put(relativePos, new BlueprintCell(relativePos, state, blockEntityTag));
                           }
                        }
                     }
                  }

                  var21 = Optional.of(new BlueprintLayout(blueprintId, cells));
               }

               return var21;
            } catch (Exception var20) {
               return Optional.empty();
            }
         }
      }
   }

   private BlueprintMetadata rotateMetadata(BlueprintMetadata metadata, Direction facing) {
      LinkedHashSet<BlockPos> occupiedCells = new LinkedHashSet<>();
      LinkedHashSet<BlockPos> occupiedColumns = new LinkedHashSet<>();
      LinkedHashSet<BlockPos> foundationCells = new LinkedHashSet<>();

      for (BlockPos cell : metadata.occupiedCells()) {
         BlockPos rotated = TaovBlockRotationUtils.fromSouth(cell, facing);
         occupiedCells.add(rotated);
         occupiedColumns.add(new BlockPos(rotated.m_123341_(), 0, rotated.m_123343_()));
      }

      for (BlockPos cell : metadata.foundationCells()) {
         BlockPos rotated = TaovBlockRotationUtils.fromSouth(cell, facing);
         foundationCells.add(rotated);
      }

      return new BlueprintMetadata(
         metadata.blueprintId(), occupiedCells, occupiedColumns, foundationCells, HorizontalBounds.from(occupiedCells), metadata.minY(), metadata.maxY()
      );
   }

   private List<BlockState> readPalette(ListTag paletteTag) {
      List<BlockState> palette = new ArrayList<>(paletteTag.size());

      for (int i = 0; i < paletteTag.size(); i++) {
         palette.add(this.readBlockState(paletteTag.m_128728_(i)));
      }

      return palette;
   }

   private BlockState readBlockState(CompoundTag tag) {
      ResourceLocation blockId = ResourceLocation.m_135820_(tag.m_128461_("Name"));
      Block block = blockId == null ? Blocks.f_50016_ : BuiltInRegistries.f_256975_.m_6612_(blockId).orElse(Blocks.f_50016_);
      BlockState state = block.m_49966_();
      if (!tag.m_128425_("Properties", 10)) {
         return state;
      } else {
         CompoundTag properties = tag.m_128469_("Properties");

         for (String propertyName : properties.m_128431_()) {
            Property<?> property = block.m_49965_().m_61081_(propertyName);
            if (property != null) {
               state = this.applyProperty(state, property, properties.m_128461_(propertyName));
            }
         }

         return state;
      }
   }

   private BlockState applyProperty(BlockState state, Property property, String valueName) {
      Optional value = property.m_6215_(valueName);
      return value.isEmpty() ? state : (BlockState)state.m_61124_(property, (Comparable)value.get());
   }

   private Rotation rotationFromSouth(Direction facing) {
      Direction horizontal = facing != null && facing.m_122434_().m_122479_() ? facing : Direction.SOUTH;

      return switch (horizontal) {
         case SOUTH -> Rotation.NONE;
         case WEST -> Rotation.CLOCKWISE_90;
         case NORTH -> Rotation.CLOCKWISE_180;
         case EAST -> Rotation.COUNTERCLOCKWISE_90;
         default -> Rotation.NONE;
      };
   }
}
