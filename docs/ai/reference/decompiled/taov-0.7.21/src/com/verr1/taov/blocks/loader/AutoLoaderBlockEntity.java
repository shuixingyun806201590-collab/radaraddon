package com.verr1.taov.blocks.loader;

import com.verr1.taov.blocks.TaovBlockEntityBase;
import com.verr1.taov.foundation.constants.TaovNetKeys;
import com.verr1.taov.workers.ChunkLoader;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

public class AutoLoaderBlockEntity extends TaovBlockEntityBase {
   private double triggerRange = 64.0;
   private double loadRange = 2.0;

   public AutoLoaderBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
      super(typeIn, pos, state);
      this.registerDouble(this::loadRange, this::setLoadRange, TaovNetKeys.LOAD_RANGE);
      this.registerDouble(this::triggerRange, this::setTriggerRange, TaovNetKeys.TRIGGER_RANGE);
   }

   public double loadRange() {
      return this.loadRange;
   }

   public void setLoadRange(double loadRange) {
      this.loadRange = loadRange;
   }

   public double triggerRange() {
      return this.triggerRange;
   }

   public void setTriggerRange(double triggerRange) {
      this.triggerRange = triggerRange;
   }

   public List<ServerPlayer> allPlayersInRange() {
      return this.isClientSide()
         ? List.of()
         : this.level().m_8795_(p -> p.m_20182_().m_82554_(Vec3.m_82512_(this.m_58899_())) < this.triggerRange()).stream().toList();
   }

   public int playersInRange() {
      return this.isClientSide() ? 0 : this.level().m_8795_(p -> p.m_20182_().m_82554_(Vec3.m_82512_(this.m_58899_())) < this.triggerRange()).size();
   }

   protected boolean shouldLoad() {
      return this.playersInRange() > 0;
   }

   @Override
   public void lazyTickServer() {
      ChunkPos chunkPosition = this.chunkPosition();
      if (this.shouldLoad()) {
         ChunkLoader.getManagerForLevel(this.level()).addOrUpdateChunkPos(chunkPosition.f_45578_, chunkPosition.f_45579_, (int)this.loadRange());
      }
   }
}
