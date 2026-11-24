package com.verr1.taov.unstable.data.schematic;

import com.simibubi.create.content.contraptions.glue.SuperGlueEntity;
import com.verr1.controlcraft.ControlCraft;
import com.verr1.controlcraft.foundation.data.WorldBlockPos;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import com.verr1.controlcraft.utils.CompoundTagBuilder;
import com.verr1.controlcraft.utils.DebugUtils;
import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import com.verr1.taov.index.blocks.TaovAIBlocks;
import com.verr1.taov.unstable.AIServer;
import com.verr1.taov.unstable.util.SchematicSerializeUtil;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import kotlin.Pair;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.spaceeye.valkyrien_ship_schematics.containers.v1.BlockItem;
import net.spaceeye.valkyrien_ship_schematics.containers.v1.BlockPaletteHashMapV1;
import net.spaceeye.valkyrien_ship_schematics.containers.v1.ChunkyBlockData;
import net.spaceeye.valkyrien_ship_schematics.interfaces.ICopyableBlock;
import org.jetbrains.annotations.NotNull;
import org.joml.Vector3d;
import org.joml.Vector3i;
import org.joml.primitives.AABBi;
import org.joml.primitives.AABBic;
import org.valkyrienskies.core.api.ships.ServerShip;
import org.valkyrienskies.core.api.ships.Ship;

public class AISchematic {
   private static final int QUIET_REMOVE_FLAGS = 34;
   private static final int QUIET_PLACE_FLAGS = 34;
   private static final Serializer<BlockPaletteHashMapV1> PALETTE = SerializeUtils.of(
      SchematicSerializeUtil::serializePalette, SchematicSerializeUtil::deserializePalette
   );
   private static final Serializer<ChunkyBlockData<BlockItem>> BLOCK_DATA = SerializeUtils.of(
      SchematicSerializeUtil::serializeChunkyBlockData, SchematicSerializeUtil::deserializeChunkyBlockData
   );
   private static final Serializer<List<CompoundTag>> BE_TAGS = SerializeUtils.ofList(SerializeUtils.UNIT);
   private static final Serializer<Pair<Integer, Integer>> Y_BOUND = SerializeUtils.ofPair(SerializeUtils.INT);
   private static final Serializer<List<CompoundTag>> GLUE_BOXES = SerializeUtils.ofList(SerializeUtils.UNIT);
   private final BlockPaletteHashMapV1 offsetPalette;
   private final List<CompoundTag> savedBeTags;
   private final List<CompoundTag> savedGlueBoxes;
   private final ChunkyBlockData<BlockItem> blockData;
   private final Pair<Integer, Integer> yBound;
   private final long oldShipId;
   private final BlockPos oldShipChunkCenter;
   private final double mass;

   AISchematic(
      @NotNull BlockPaletteHashMapV1 offsetPalette,
      @NotNull List<CompoundTag> savedBeTags,
      @NotNull List<CompoundTag> savedGlueBoxes,
      @NotNull ChunkyBlockData<BlockItem> blockData,
      @NotNull Pair<Integer, Integer> yBound,
      long oldShipId,
      @NotNull BlockPos oldShipChunkCenter,
      double mass
   ) {
      this.offsetPalette = offsetPalette;
      this.savedBeTags = savedBeTags;
      this.savedGlueBoxes = savedGlueBoxes;
      this.blockData = blockData;
      this.yBound = yBound;
      this.oldShipId = oldShipId;
      this.oldShipChunkCenter = oldShipChunkCenter;
      this.mass = mass;
   }

   public double mass() {
      return this.mass;
   }

   public int size() {
      AtomicInteger sizeOfBytes = new AtomicInteger(0);
      this.savedBeTags.forEach(tag -> sizeOfBytes.addAndGet(tag.m_263179_()));
      return sizeOfBytes.get();
   }

   @NotNull
   public static AISchematic create(ServerShip ship, BlockPos center, ServerLevel level) {
      BlockPaletteHashMapV1 palette = new BlockPaletteHashMapV1();
      List<CompoundTag> savedBeTags = new ArrayList<>();
      ChunkyBlockData<BlockItem> blockData = new ChunkyBlockData();
      AABBi shipBound = createBound(ship);
      Pair<Integer, Integer> yBound = new Pair(shipBound.minY(), shipBound.maxY());
      List<ChunkPos> allChunkPos = createToIterate(shipBound);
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
                           return savedBeTags.size() - 1;
                        }).orElse(-1);
                        BlockItem item = new BlockItem(paletteId, beTagId);
                        blockData.add(pos.m_123341_() - center.m_123341_(), pos.m_123342_() - center.m_123342_(), pos.m_123343_() - center.m_123343_(), item);
                     }
                  } catch (Exception var19) {
                     ControlCraft.LOGGER.error("error during snap: state: {}, exception: {}", state, DebugUtils.stackTrace(var19));
                  }
               }
            }
         }
      });
      List<CompoundTag> savedGlueBoxes = collectSuperGlue(level, shipBound, center);
      return new AISchematic(
         palette,
         savedBeTags,
         savedGlueBoxes,
         blockData,
         new Pair((Integer)yBound.getFirst() - center.m_123342_(), (Integer)yBound.getSecond() - center.m_123342_()),
         ship.getId(),
         center,
         ship.getInertiaData().getMass()
      );
   }

   @NotNull
   private static List<CompoundTag> collectSuperGlue(ServerLevel level, AABBic shipBound, BlockPos center) {
      List<CompoundTag> glueBoxes = new ArrayList<>();
      AABB searchBox = new AABB(
         (double)shipBound.minX(),
         (double)shipBound.minY(),
         (double)shipBound.minZ(),
         (double)(shipBound.maxX() + 1),
         (double)(shipBound.maxY() + 1),
         (double)(shipBound.maxZ() + 1)
      );

      try {
         level.m_45976_(SuperGlueEntity.class, searchBox).forEach(glue -> {
            AABB box = glue.m_20191_();
            CompoundTag t = new CompoundTag();
            t.m_128347_("minX", box.f_82288_ - (double)center.m_123341_());
            t.m_128347_("minY", box.f_82289_ - (double)center.m_123342_());
            t.m_128347_("minZ", box.f_82290_ - (double)center.m_123343_());
            t.m_128347_("maxX", box.f_82291_ - (double)center.m_123341_());
            t.m_128347_("maxY", box.f_82292_ - (double)center.m_123342_());
            t.m_128347_("maxZ", box.f_82293_ - (double)center.m_123343_());
            glueBoxes.add(t);
         });
      } catch (Exception var6) {
         ControlCraft.LOGGER.error("error during super glue snap: {}", DebugUtils.stackTrace(var6));
      }

      return glueBoxes;
   }

   public void repairAt(BlockPos center, ServerLevel blockPlacer) {
      Ship ship = ValkyrienSkies.getShipManagingBlock(blockPlacer, center);
      if (ship != null) {
         AABBic aabb = AIServer.MANAGER.getShipAt(WorldBlockPos.of(blockPlacer, center)).<AABBic>map(Ship::getShipAABB).orElse(null);
         if (aabb != null) {
            AABBic offsetAABB = MathUtils.offset(aabb, new Vector3i(-center.m_123341_(), -center.m_123342_(), -center.m_123343_()));
            Set<ChunkPos> chunkToCheck = new HashSet<>(createToIterate(offsetAABB));
            Pair<Integer, Integer> yBound = new Pair(
               Math.min(offsetAABB.minY(), (Integer)this.yBound.getFirst()), Math.max(offsetAABB.maxY(), (Integer)this.yBound.getSecond())
            );
            this.blockData.getBlocks().forEach((offsetChunkBlockPos, map) -> {
               ChunkPos offsetChunkPos = new ChunkPos(offsetChunkBlockPos.m_123341_(), offsetChunkBlockPos.m_123343_());
               chunkToCheck.add(offsetChunkPos);
            });

            try (SchematicDropSuppressor.Scope ignored = SchematicDropSuppressor.suppressDrops()) {
               List<Runnable> delayLoading = new ArrayList<>();
               chunkToCheck.forEach(
                  offsetChunkPos -> {
                     Map<BlockPos, BlockItem> map = this.blockData
                        .getBlocks()
                        .getOrDefault(new BlockPos(offsetChunkPos.f_45578_, 0, offsetChunkPos.f_45579_), new HashMap<>());
                     this.repairFullChunk(ship, blockPlacer, offsetChunkPos, map, center, yBound, delayLoading);
                  }
               );
               delayLoading.forEach(Runnable::run);
               this.repairSuperGlue(blockPlacer, aabb, center);
            }
         }
      }
   }

   private void repairSuperGlue(ServerLevel blockPlacer, AABBic shipAABB, BlockPos center) {
      try {
         AABB removeBox = new AABB(
            (double)(shipAABB.minX() - 1),
            (double)(shipAABB.minY() - 1),
            (double)(shipAABB.minZ() - 1),
            (double)(shipAABB.maxX() + 2),
            (double)(shipAABB.maxY() + 2),
            (double)(shipAABB.maxZ() + 2)
         );
         blockPlacer.m_45976_(SuperGlueEntity.class, removeBox).forEach(Entity::m_146870_);
         this.savedGlueBoxes
            .forEach(
               t -> {
                  AABB box = new AABB(
                     t.m_128459_("minX") + (double)center.m_123341_(),
                     t.m_128459_("minY") + (double)center.m_123342_(),
                     t.m_128459_("minZ") + (double)center.m_123343_(),
                     t.m_128459_("maxX") + (double)center.m_123341_(),
                     t.m_128459_("maxY") + (double)center.m_123342_(),
                     t.m_128459_("maxZ") + (double)center.m_123343_()
                  );
                  blockPlacer.m_7967_(new SuperGlueEntity(blockPlacer, box));
               }
            );
      } catch (Exception var5) {
         ControlCraft.LOGGER.error("error during super glue repair: {}", DebugUtils.stackTrace(var5));
      }
   }

   private void repairFullChunk(
      Ship ship,
      ServerLevel blockPlacer,
      ChunkPos offsetChunkPos,
      Map<BlockPos, BlockItem> map,
      BlockPos center,
      Pair<Integer, Integer> yBound,
      List<Runnable> delayLoadings
   ) {
      for (int ix = 0; ix < 16; ix++) {
         for (int iy = (Integer)yBound.getFirst(); iy < yBound.getSecond(); iy++) {
            for (int iz = 0; iz < 16; iz++) {
               BlockPos offsetPos = new BlockPos(offsetChunkPos.m_45604_() + ix, iy, offsetChunkPos.m_45605_() + iz);
               BlockPos posKey = new BlockPos(ix, iy, iz);
               BlockState original = null;

               try {
                  BlockItem saved = map.get(posKey);
                  original = Optional.ofNullable(saved).map(s -> this.offsetPalette.fromId(s.getPaletteId())).orElse(Blocks.f_50016_.m_49966_());
                  int extraId = Optional.ofNullable(saved).<Integer>map(BlockItem::getExtraDataId).orElse(-1);
                  CompoundTag beTag = Optional.of(extraId)
                     .filter(id -> id >= 0 && id < this.savedBeTags.size())
                     .map(this.savedBeTags::get)
                     .<CompoundTag>map(CompoundTag::m_6426_)
                     .orElse(new CompoundTag());
                  BlockPos realPos = offsetPos.m_121955_(center);
                  if (original.m_60713_((Block)TaovAIBlocks.SCHEMATIC.get())) {
                  }

                  if (!original.m_60795_()) {
                     ControlCraft.LOGGER.debug("fixing: {} with state: {} and beTag size: {} Bytes", new Object[]{realPos, original, beTag.m_263179_()});
                  }

                  BlockState current = blockPlacer.m_8055_(realPos);
                  if (!current.equals(original)) {
                     if (!current.m_60795_()) {
                        blockPlacer.m_7731_(realPos, Blocks.f_50016_.m_49966_(), 34);
                     }

                     if (!original.m_60795_()) {
                        blockPlacer.m_7731_(realPos, original, 34);
                     }
                  }

                  if (original.m_60734_() instanceof ICopyableBlock cpy) {
                     Vector3d newChunkCenter = ValkyrienSkies.toJOML(center.m_252807_());
                     Vector3d oldChunkCenter = ValkyrienSkies.toJOML(this.oldShipChunkCenter.m_252807_());
                     cpy.onPaste(
                        blockPlacer,
                        realPos,
                        original,
                        Map.of(this.oldShipId, ship.getId()),
                        Map.of(this.oldShipId, new Pair(oldChunkCenter, newChunkCenter)),
                        beTag
                     );
                  }

                  Optional.ofNullable(blockPlacer.m_7702_(realPos)).ifPresent(be -> delayLoadings.add(() -> be.m_142466_(beTag)));
               } catch (Exception var22) {
                  ControlCraft.LOGGER
                     .error(
                        "Exception caught during rewinding: pos: {}, state: {}, exception: {}",
                        new Object[]{offsetPos.m_123344_(), original, DebugUtils.stackTrace(var22)}
                     );
                  ControlCraft.LOGGER.error(DebugUtils.stackTrace(var22));
               }
            }
         }
      }
   }

   public static List<ChunkPos> createToIterate(@NotNull AABBic shipBound) {
      BlockPos min = new BlockPos(shipBound.minX(), shipBound.minY(), shipBound.minZ());
      BlockPos max = new BlockPos(shipBound.maxX(), shipBound.maxY(), shipBound.maxZ());
      List<ChunkPos> allChunkPos = new ArrayList<>();

      for (int x = min.m_123341_() - 16; x <= max.m_123341_() + 16; x += 16) {
         for (int z = min.m_123343_() - 16; z <= max.m_123343_() + 16; z += 16) {
            allChunkPos.add(new ChunkPos(x >> 4, z >> 4));
         }
      }

      return allChunkPos;
   }

   @NotNull
   public static AABBi createBound(ServerShip ship) {
      AABBic ic = Optional.ofNullable(ship.getShipAABB()).<AABBic>map(AABBi::new).orElse(new AABBi());
      return new AABBi(ic.minX() - 1, ic.minY() - 1, ic.minZ() - 1, ic.maxX() + 1, ic.maxY() + 1, ic.maxZ() + 1);
   }

   public CompoundTag serialize() {
      return CompoundTagBuilder.create()
         .withCompound("offset_palette", PALETTE.serialize(this.offsetPalette))
         .withCompound("saved_be_tags", BE_TAGS.serialize(this.savedBeTags))
         .withCompound("super_glue", GLUE_BOXES.serialize(this.savedGlueBoxes))
         .withCompound("block_data", BLOCK_DATA.serialize(this.blockData))
         .withCompound("y_bound", Y_BOUND.serialize(this.yBound))
         .withCompound("mass", SerializeUtils.DOUBLE.serialize(this.mass))
         .withCompound("old", SerializeUtils.LONG.serialize(this.oldShipId))
         .withCompound("oldChunkCenter", SerializeUtils.BLOCK_POS.serialize(this.oldShipChunkCenter))
         .build();
   }

   public static AISchematic deserialize(CompoundTag tag) {
      return new AISchematic(
         (BlockPaletteHashMapV1)PALETTE.deserialize(tag.m_128469_("offset_palette")),
         (List<CompoundTag>)BE_TAGS.deserialize(tag.m_128469_("saved_be_tags")),
         (List<CompoundTag>)(tag.m_128441_("super_glue") ? (List)GLUE_BOXES.deserialize(tag.m_128469_("super_glue")) : new ArrayList<>()),
         (ChunkyBlockData<BlockItem>)BLOCK_DATA.deserialize(tag.m_128469_("block_data")),
         (Pair<Integer, Integer>)Y_BOUND.deserialize(tag.m_128469_("y_bound")),
         (Long)SerializeUtils.LONG.deserialize(tag.m_128469_("old")),
         (BlockPos)SerializeUtils.BLOCK_POS.deserialize(tag.m_128469_("oldChunkCenter")),
         (Double)SerializeUtils.DOUBLE.deserialize(tag.m_128469_("mass"))
      );
   }
}
