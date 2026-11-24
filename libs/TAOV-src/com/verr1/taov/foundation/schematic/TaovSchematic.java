package com.verr1.taov.foundation.schematic;

import com.simibubi.create.content.schematics.SchematicWorld;
import com.verr1.controlcraft.ControlCraft;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import com.verr1.controlcraft.utils.CompoundTagBuilder;
import com.verr1.controlcraft.utils.DebugUtils;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import com.verr1.taov.TaovMod;
import com.verr1.taov.foundation.debug.TaovDebugUtils;
import com.verr1.taov.unstable.data.schematic.AISchematic;
import com.verr1.taov.unstable.util.SchematicSerializeUtil;
import com.verr1.taov.util.NbtUtils;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Predicate;
import kotlin.Pair;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.core.BlockPos.MutableBlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.AABB;
import net.spaceeye.valkyrien_ship_schematics.containers.v1.BlockItem;
import net.spaceeye.valkyrien_ship_schematics.containers.v1.BlockPaletteHashMapV1;
import net.spaceeye.valkyrien_ship_schematics.containers.v1.ChunkyBlockData;
import net.spaceeye.valkyrien_ship_schematics.interfaces.ICopyableBlock;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.primitives.AABBi;
import org.valkyrienskies.core.api.ships.ServerShip;

public class TaovSchematic {
   public static final TaovSchematic EMPTY = new TaovSchematic(new BlockPaletteHashMapV1(), new ArrayList<>(), new ChunkyBlockData(), -1L, BlockPos.f_121853_);
   public static final Serializer<TaovSchematic> SER = SerializeUtils.of(TaovSchematic::serialize, TaovSchematic::deserialize);
   public static final Serializer<TaovSchematic> SER_SYNC = SerializeUtils.of(TaovSchematic::serializeCompressNoTag, TaovSchematic::deserializeCompressed);
   private static final Serializer<BlockPaletteHashMapV1> PALETTE = SerializeUtils.of(
      SchematicSerializeUtil::serializePalette, SchematicSerializeUtil::deserializePalette
   );
   private static final Serializer<ChunkyBlockData<BlockItem>> BLOCK_DATA = SerializeUtils.of(
      SchematicSerializeUtil::serializeChunkyBlockData, SchematicSerializeUtil::deserializeChunkyBlockData
   );
   private static final Serializer<List<CompoundTag>> BE_TAGS = SerializeUtils.ofList(SerializeUtils.UNIT);
   private final BlockPaletteHashMapV1 offsetPalette;
   private final List<CompoundTag> savedBeTags;
   private final ChunkyBlockData<BlockItem> blockData;
   private final long oldShipId;
   private final BlockPos oldShipChunkCenter;

   protected TaovSchematic(
      BlockPaletteHashMapV1 offsetPalette, List<CompoundTag> savedBeTags, ChunkyBlockData<BlockItem> blockData, long oldShipId, BlockPos oldShipChunkCenter
   ) {
      this.offsetPalette = offsetPalette;
      this.savedBeTags = savedBeTags;
      this.blockData = blockData;
      this.oldShipId = oldShipId;
      this.oldShipChunkCenter = oldShipChunkCenter;
   }

   public int size() {
      AtomicInteger sizeOfBytes = new AtomicInteger(0);
      this.savedBeTags.forEach(tag -> sizeOfBytes.addAndGet(tag.m_263179_()));
      return sizeOfBytes.get();
   }

   @NotNull
   public static TaovSchematic create(ServerShip ship, BlockPos center, ServerLevel level) {
      BlockPaletteHashMapV1 palette = new BlockPaletteHashMapV1();
      List<CompoundTag> savedBeTags = new ArrayList<>();
      ChunkyBlockData<BlockItem> blockData = new ChunkyBlockData();
      AABBi shipBound = AISchematic.createBound(ship);
      Pair<Integer, Integer> yBound = new Pair(shipBound.minY(), shipBound.maxY());
      List<ChunkPos> allChunkPos = AISchematic.createToIterate(shipBound);
      AtomicInteger totalBytes = new AtomicInteger(0);
      allChunkPos.forEach(chunkPos -> {
         LevelChunk chunkToSave = level.m_6325_(chunkPos.f_45578_, chunkPos.f_45579_);

         for (int ix = 0; ix < 16; ix++) {
            for (int iy = (Integer)yBound.getFirst(); iy < yBound.getSecond(); iy++) {
               for (int iz = 0; iz < 16; iz++) {
                  BlockPos pos = new BlockPos(chunkPos.m_45604_() + ix, iy, chunkPos.m_45605_() + iz);
                  BlockState state = chunkToSave.m_8055_(pos);

                  try {
                     if (!state.m_60795_()) {
                        int paletteId = palette.toId(state);
                        BlockEntity be = chunkToSave.m_7702_(pos);
                        CompoundTag nullableTag = Optional.ofNullable(be).<CompoundTag>map(BlockEntity::m_187480_).orElse(null);
                        if (state.m_60734_() instanceof ICopyableBlock cpy) {
                           nullableTag = cpy.onCopy(level, pos, state, be, List.of(ship), Map.of(ship.getId(), ValkyrienSkies.toJOML(center.m_252807_())));
                        }

                        int beTagId = Optional.ofNullable(nullableTag).map(tag -> {
                           savedBeTags.add(tag);
                           totalBytes.addAndGet(tag.m_263179_());
                           return savedBeTags.size() - 1;
                        }).orElse(-1);
                        BlockItem item = new BlockItem(paletteId, beTagId);
                        blockData.add(pos.m_123341_() - center.m_123341_(), pos.m_123342_() - center.m_123342_(), pos.m_123343_() - center.m_123343_(), item);
                     }
                  } catch (Exception var20) {
                     ControlCraft.LOGGER.error("error during snap: state: {}, exception: {}", state, DebugUtils.stackTrace(var20));
                  }
               }
            }
         }
      });
      return new TaovSchematic(palette, savedBeTags, blockData, ship.getId(), center);
   }

   public BlockPos center() {
      return this.oldShipChunkCenter;
   }

   @NotNull
   public TaovSchematic.BlockItemResult get(BlockPos offsetPosition) {
      BlockItem item = this.getRaw(offsetPosition);
      if (item == null) {
         return new TaovSchematic.BlockItemResult(Blocks.f_50016_.m_49966_(), null);
      } else {
         BlockState state = Objects.requireNonNullElseGet(this.offsetPalette.fromId(item.getPaletteId()), Blocks.f_50016_::m_49966_);
         CompoundTag tag = item.getExtraDataId() == -1 ? null : this.savedBeTags.get(item.getExtraDataId()).m_6426_();
         return new TaovSchematic.BlockItemResult(state, tag);
      }
   }

   protected BlockItem getRaw(BlockPos offsetPosition) {
      BlockPos chunkMin = new BlockPos(offsetPosition.m_123341_() >> 4 << 4, 0, offsetPosition.m_123343_() >> 4 << 4);
      return (BlockItem)this.blockData
         .getBlocks()
         .getOrDefault(new BlockPos(offsetPosition.m_123341_() >> 4, 0, offsetPosition.m_123343_() >> 4), new HashMap())
         .get(offsetPosition.m_121996_(chunkMin));
   }

   public List<Pair<BlockPos, TaovSchematic.BlockItemResult>> blocksWithFilter(Predicate<Pair<BlockPos, BlockState>> filter) {
      List<Pair<BlockPos, TaovSchematic.BlockItemResult>> result = new ArrayList<>();
      this.blockData.forEach((x, y, z, item) -> {
         BlockState state = this.offsetPalette.fromId(item.getPaletteId());
         if (state == null) {
            return null;
         } else {
            BlockPos pos = new BlockPos(x, y, z);
            Pair<BlockPos, BlockState> pair = new Pair(pos, state);
            if (filter.test(pair)) {
               CompoundTag tag = item.getExtraDataId() == -1 ? null : this.savedBeTags.get(item.getExtraDataId()).m_6426_();
               result.add(new Pair(pos, new TaovSchematic.BlockItemResult(state, tag)));
            }

            return null;
         }
      });
      return result;
   }

   public List<Pair<BlockPos, TaovSchematic.BlockItemResult>> blocksWithFilter(
      Predicate<Pair<BlockPos, BlockState>> filter, BlockPos blockCenterOffsetToSchematicCenter, int radius
   ) {
      List<Pair<BlockPos, TaovSchematic.BlockItemResult>> result = new ArrayList<>();

      for (int x = -radius; x <= radius; x++) {
         for (int y = -radius; y <= radius; y++) {
            for (int z = -radius; z <= radius; z++) {
               BlockPos blockOffset = blockCenterOffsetToSchematicCenter.m_7918_(x, y, z);
               BlockItem item = this.getRaw(blockOffset);
               if (item != null) {
                  BlockState state = this.offsetPalette.fromId(item.getPaletteId());
                  if (state != null) {
                     Pair<BlockPos, BlockState> pair = new Pair(blockOffset, state);
                     if (filter.test(pair)) {
                        CompoundTag tag = item.getExtraDataId() == -1 ? null : this.savedBeTags.get(item.getExtraDataId()).m_6426_();
                        result.add(new Pair(blockOffset, new TaovSchematic.BlockItemResult(state, tag)));
                     }
                  }
               }
            }
         }
      }

      return result;
   }

   public CompoundTag serialize() {
      return CompoundTagBuilder.create()
         .withCompound("palette", PALETTE.serialize(this.offsetPalette))
         .withCompound("blockData", BLOCK_DATA.serialize(this.blockData))
         .withCompound("beTags", BE_TAGS.serialize(this.savedBeTags))
         .withLong("oldShipId", this.oldShipId)
         .withCompound("oldShipChunkCenter", SerializeUtils.BLOCK_POS.serialize(this.oldShipChunkCenter))
         .build();
   }

   public CompoundTag serializeNoTag() {
      return CompoundTagBuilder.create()
         .withCompound("palette", PALETTE.serialize(this.offsetPalette))
         .withCompound("blockData", BLOCK_DATA.serialize(this.blockData))
         .withCompound("beTags", new CompoundTag())
         .withLong("oldShipId", this.oldShipId)
         .withCompound("oldShipChunkCenter", SerializeUtils.BLOCK_POS.serialize(this.oldShipChunkCenter))
         .build();
   }

   public CompoundTag serializeCompressNoTag() {
      try {
         CompoundTag zipped = NbtUtils.compress(this.serializeNoTag());
         TaovDebugUtils.LOGGER.info("schematic zipped with: {} KB", (double)zipped.m_263179_() / 1000.0);
         return zipped;
      } catch (IOException var2) {
         TaovMod.LOGGER.error("exception during serialize compressed: {}", var2.getMessage());
         return EMPTY.serializeNoTag();
      }
   }

   public static TaovSchematic deserializeCompressed(CompoundTag tag) {
      try {
         return deserialize(NbtUtils.decompress(tag));
      } catch (IOException var2) {
         TaovMod.LOGGER.error("exception during serialize decompressed: {}", var2.getMessage());
         return EMPTY;
      }
   }

   public static TaovSchematic deserialize(CompoundTag tag) {
      BlockPaletteHashMapV1 palette = (BlockPaletteHashMapV1)PALETTE.deserialize(tag.m_128469_("palette"));
      ChunkyBlockData<BlockItem> blockData = (ChunkyBlockData<BlockItem>)BLOCK_DATA.deserialize(tag.m_128469_("blockData"));
      List<CompoundTag> beTags = (List<CompoundTag>)BE_TAGS.deserialize(tag.m_128469_("beTags"));
      long oldShipId = tag.m_128454_("oldShipId");
      BlockPos oldShipChunkCenter = (BlockPos)SerializeUtils.BLOCK_POS.deserialize(tag.m_128469_("oldShipChunkCenter"));
      return new TaovSchematic(palette, beTags, blockData, oldShipId, oldShipChunkCenter);
   }

   public AABB computeBounds() {
      MutableBlockPos min = new MutableBlockPos();
      MutableBlockPos max = new MutableBlockPos();
      this.blockData.forEach((x, y, z, item) -> {
         min.m_122178_(Math.min(x, min.m_123341_()), Math.min(y, min.m_123342_()), Math.min(z, min.m_123343_()));
         max.m_122178_(Math.max(x, max.m_123341_()), Math.max(y, max.m_123342_()), Math.max(z, max.m_123343_()));
         return null;
      });
      return new AABB(
         (double)min.m_123341_(),
         (double)min.m_123342_(),
         (double)min.m_123343_(),
         (double)(max.m_123341_() + 1),
         (double)(max.m_123342_() + 1),
         (double)(max.m_123343_() + 1)
      );
   }

   public StructureTemplate toStructureTemplate(Level original, BlockPos center) {
      AABB bound = this.computeBounds().m_82338_(center);
      SchematicWorld world = this.createSchematicWorld(original, center);
      StructureTemplate template = new StructureTemplate();
      BlockPos start = new BlockPos((int)bound.f_82288_, (int)bound.f_82289_, (int)bound.f_82290_);
      Vec3i size = new Vec3i((int)(bound.f_82291_ - bound.f_82288_), (int)(bound.f_82292_ - bound.f_82289_), (int)(bound.f_82293_ - bound.f_82290_));
      template.m_163802_(world, start, size, false, Blocks.f_50454_);
      return template;
   }

   public SchematicWorld createSchematicWorld(Level original, BlockPos center) {
      SchematicWorld world = new SchematicWorld(center, original);
      this.blockData.forEach((x, y, z, item) -> {
         BlockState state = this.offsetPalette.fromId(item.getPaletteId());
         if (state == null) {
            return null;
         } else {
            BlockPos pos = new BlockPos(x, y, z).m_121955_(center);
            world.m_7731_(pos, state, 3);
            CompoundTag tag = !this.savedBeTags.isEmpty() && item.getExtraDataId() != -1 ? this.savedBeTags.get(item.getExtraDataId()).m_6426_() : null;
            if (tag != null) {
               BlockEntity be = world.m_7702_(pos);
               if (be != null) {
                  be.m_142466_(tag);
                  be.m_142339_(world);
               }
            }

            return null;
         }
      });
      return world;
   }

   public static record BlockItemResult(@NotNull BlockState state, @Nullable CompoundTag tag) {
   }
}
