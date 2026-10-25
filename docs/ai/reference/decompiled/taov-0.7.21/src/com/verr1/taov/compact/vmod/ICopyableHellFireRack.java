package com.verr1.taov.compact.vmod;

import com.verr1.controlcraft.foundation.data.WorldBlockPos;
import com.verr1.taov.blocks.rocket_rack.hellfire.HellFireRackBlockEntity;
import com.verr1.taov.unstable.AIServer;
import java.util.List;
import java.util.Map;
import kotlin.Pair;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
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

public interface ICopyableHellFireRack extends ICopyableBlock {
   @Nullable
   default CompoundTag onCopy(
      @NotNull ServerLevel serverLevel,
      @NotNull BlockPos blockPos,
      @NotNull BlockState blockState,
      @Nullable BlockEntity blockEntity,
      @NotNull List<? extends ServerShip> list,
      @NotNull Map<Long, ? extends Vector3d> map
   ) {
      if (blockEntity instanceof HellFireRackBlockEntity rack) {
         BlockPos directorPosition = rack.linkedDirector();
         ServerShip ship = AIServer.MANAGER.getShipAt(WorldBlockPos.of(serverLevel, directorPosition)).orElse(null);
         if (ship == null) {
            return null;
         } else {
            long shipId = ship.getId();
            CompoundTag original = new CompoundTag();
            CompoundTag compact = new CompoundTag();
            rack.writeCompact(original);
            compact.m_128356_("linked_ship_id", shipId);
            compact.m_128356_("linked_director_pos", directorPosition.m_121878_());
            original.m_128365_("compact", compact);
            return original;
         }
      } else {
         return null;
      }
   }

   @Nullable
   default CompoundTag onPaste(
      @NotNull ServerLevel serverLevel,
      @NotNull BlockPos blockPos,
      @NotNull BlockState blockState,
      @NotNull Map<Long, Long> map,
      @NotNull Map<Long, ? extends Pair<? extends Vector3d, ? extends Vector3d>> map1,
      @Nullable CompoundTag compoundTag
   ) {
      if (compoundTag == null) {
         return null;
      } else {
         CompoundTag compact = compoundTag.m_128469_("compact");
         long oldShipId = compact.m_128454_("linked_ship_id");
         long oldPosition = compact.m_128454_("linked_director_pos");
         Long newShipId = map.get(oldShipId);
         if (newShipId == null) {
            return compoundTag;
         } else {
            Pair<Vector3d, Vector3d> positionPair = (Pair<Vector3d, Vector3d>)map1.get(oldShipId);
            if (positionPair == null) {
               return compoundTag;
            } else {
               Vector3i offset = ((Vector3d)positionPair.getSecond()).sub((Vector3dc)positionPair.getFirst(), new Vector3d()).get(2, new Vector3i());
               BlockPos newDirectorPos = BlockPos.m_122022_(oldPosition).m_7918_(offset.x, offset.y, offset.z);
               compact.m_128356_("new_linked_director_pos", newDirectorPos.m_121878_());
               return compoundTag;
            }
         }
      }
   }
}
