package com.verr1.taov.compact.vmod;

import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.taov.blocks.loader.ReloadLoaderBlockEntity;
import java.util.List;
import java.util.Map;
import kotlin.Pair;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.spaceeye.valkyrien_ship_schematics.interfaces.ICopyableBlock;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.joml.Vector3i;
import org.valkyrienskies.core.api.ships.ServerShip;
import org.valkyrienskies.mod.common.VSGameUtilsKt;

public interface ICopyableReloadLoader extends ICopyableBlock {
   String COMPACT_KEY = "compact";
   String SOURCE_ENTRIES_KEY = "reload_loader_source_entries";
   String DESTINATION_ENTRIES_KEY = "reload_loader_destination_entries";
   String SOURCE_BLACKLIST_ENTRIES_KEY = "reload_loader_source_blacklist_entries";
   String DESTINATION_BLACKLIST_ENTRIES_KEY = "reload_loader_destination_blacklist_entries";
   String NEW_SOURCE_POSITIONS_KEY = "reload_loader_new_source_positions";
   String NEW_DESTINATION_POSITIONS_KEY = "reload_loader_new_destination_positions";
   String NEW_SOURCE_BLACKLIST_KEY = "reload_loader_new_source_blacklist";
   String NEW_DESTINATION_BLACKLIST_KEY = "reload_loader_new_destination_blacklist";
   String ENTRY_POSITION_KEY = "position";
   String ENTRY_SHIP_ID_KEY = "ship_id";

   @Nullable
   default CompoundTag onCopy(
      @NotNull ServerLevel serverLevel,
      @NotNull BlockPos blockPos,
      @NotNull BlockState blockState,
      @Nullable BlockEntity blockEntity,
      @NotNull List<? extends ServerShip> ships,
      @NotNull Map<Long, ? extends Vector3d> centers
   ) {
      if (blockEntity instanceof ReloadLoaderBlockEntity loader) {
         CompoundTag original = loader.m_187480_();
         CompoundTag compact = new CompoundTag();
         compact.m_128365_(
            "reload_loader_source_entries", serializeEntries(serverLevel, loader.sourceOffsets().stream().<BlockPos>map(loader.m_58899_()::m_121955_).toList())
         );
         compact.m_128365_(
            "reload_loader_destination_entries",
            serializeEntries(serverLevel, loader.destinationOffsets().stream().<BlockPos>map(loader.m_58899_()::m_121955_).toList())
         );
         compact.m_128365_("reload_loader_source_blacklist_entries", serializeEntries(serverLevel, loader.nearestSourceBlacklist()));
         compact.m_128365_("reload_loader_destination_blacklist_entries", serializeEntries(serverLevel, loader.nearestDestinationBlacklist()));
         original.m_128365_("compact", compact);
         return original;
      } else {
         return null;
      }
   }

   @Nullable
   default CompoundTag onPaste(
      @NotNull ServerLevel serverLevel,
      @NotNull BlockPos blockPos,
      @NotNull BlockState blockState,
      @NotNull Map<Long, Long> shipIdMap,
      @NotNull Map<Long, ? extends Pair<? extends Vector3d, ? extends Vector3d>> centerMap,
      @Nullable CompoundTag compoundTag
   ) {
      if (compoundTag == null) {
         return null;
      } else {
         CompoundTag compact = compoundTag.m_128469_("compact");
         if (compact.m_128456_()) {
            return compoundTag;
         } else {
            compact.m_128365_(
               "reload_loader_new_source_positions", serializePositions(transformEntries(compact.m_128437_("reload_loader_source_entries", 10), centerMap))
            );
            compact.m_128365_(
               "reload_loader_new_destination_positions",
               serializePositions(transformEntries(compact.m_128437_("reload_loader_destination_entries", 10), centerMap))
            );
            compact.m_128365_(
               "reload_loader_new_source_blacklist",
               serializePositions(transformEntries(compact.m_128437_("reload_loader_source_blacklist_entries", 10), centerMap))
            );
            compact.m_128365_(
               "reload_loader_new_destination_blacklist",
               serializePositions(transformEntries(compact.m_128437_("reload_loader_destination_blacklist_entries", 10), centerMap))
            );
            compoundTag.m_128365_("compact", compact);
            return compoundTag;
         }
      }
   }

   private static ListTag serializeEntries(ServerLevel level, List<BlockPos> positions) {
      ListTag list = new ListTag();

      for (BlockPos position : positions) {
         CompoundTag entry = new CompoundTag();
         entry.m_128356_("position", position.m_121878_());
         ServerShip ship = VSGameUtilsKt.getShipObjectManagingPos(level, position);
         if (ship != null) {
            entry.m_128356_("ship_id", ship.getId());
         }

         list.add(entry);
      }

      return list;
   }

   private static List<BlockPos> transformEntries(ListTag entries, Map<Long, ? extends Pair<? extends Vector3d, ? extends Vector3d>> centerMap) {
      return entries.stream().filter(CompoundTag.class::isInstance).map(CompoundTag.class::cast).map(entry -> transformEntry(entry, centerMap)).toList();
   }

   private static BlockPos transformEntry(CompoundTag entry, Map<Long, ? extends Pair<? extends Vector3d, ? extends Vector3d>> centerMap) {
      BlockPos original = BlockPos.m_122022_(entry.m_128454_("position"));
      if (!entry.m_128441_("ship_id")) {
         return original;
      } else {
         long shipId = entry.m_128454_("ship_id");
         Pair<? extends Vector3d, ? extends Vector3d> pair = (Pair<? extends Vector3d, ? extends Vector3d>)centerMap.get(shipId);
         if (pair == null) {
            return original;
         } else {
            Vector3i offset = ((Vector3d)pair.getSecond()).sub((Vector3dc)pair.getFirst(), new Vector3d()).get(2, new Vector3i());
            return original.m_7918_(offset.x, offset.y, offset.z);
         }
      }
   }

   private static ListTag serializePositions(List<BlockPos> positions) {
      ListTag list = new ListTag();

      for (BlockPos position : positions) {
         list.add(SerializeUtils.BLOCK_POS.serialize(position));
      }

      return list;
   }
}
