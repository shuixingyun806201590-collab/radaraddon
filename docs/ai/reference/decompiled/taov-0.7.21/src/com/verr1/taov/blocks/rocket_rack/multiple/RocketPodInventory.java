package com.verr1.taov.blocks.rocket_rack.multiple;

import com.verr1.taov.blocks.rocket_rack.SingleSlotInventory;
import com.verr1.taov.index.blocks.TaovWeaponBlocks;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile;

public class RocketPodInventory extends SingleSlotInventory {
   protected final RocketPodBlockEntity delegate;

   public RocketPodInventory(RocketPodBlockEntity delegate) {
      this.delegate = delegate;
   }

   @Override
   protected void onContentChanged() {
      this.delegate.sendItemUpdate();
   }

   @Nullable
   public AbstractCannonProjectile pollAndToss(ServerLevel world) {
      if (!this.loaded.m_41619_() && this.loaded.m_41613_() > 0 && this.loaded.m_41720_() instanceof RocketPodTubeBlockItem r) {
         ItemStack toToss = r.extract(this.loaded, false);
         if (toToss.m_41619_()) {
            return null;
         } else {
            AbstractCannonProjectile proj = RocketPodInternalInventory.createEntity(toToss, world);
            this.delegate.sendItemUpdate();
            return proj;
         }
      } else {
         this.loaded = ItemStack.f_41583_;
         return null;
      }
   }

   public boolean isPod() {
      return this.loaded.m_150930_(TaovWeaponBlocks.ROCKET_POD_TUBE.m_5456_());
   }

   public boolean usedUp() {
      return this.loaded.m_41720_() instanceof RocketPodTubeBlockItem r ? r.isEmpty(this.loaded) : false;
   }

   @Override
   protected boolean filterItem(ItemStack stack) {
      return RocketPodTubeBlock.filterItem(stack);
   }

   public int remains() {
      return this.loaded.m_41720_() instanceof RocketPodTubeBlockItem r ? r.size(this.loaded) : 0;
   }

   public BlockState getRenderedPodState() {
      return !this.loaded.m_41619_() && this.loaded.m_41720_() instanceof RocketPodTubeBlockItem r ? r.m_40614_().m_49966_() : Blocks.f_50016_.m_49966_();
   }

   public List<BlockState> getRenderedRocketStates() {
      return !this.loaded.m_41619_() && this.loaded.m_41720_() instanceof RocketPodTubeBlockItem r ? r.getRenderedStates(this.loaded) : List.of();
   }
}
