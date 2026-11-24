package com.verr1.taov.blocks.rocket_rack.tau;

import com.verr1.taov.blocks.rocket_rack.SingleSlotInventory;
import com.verr1.taov.index.TaovEntities;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import rbasamoyai.createbigcannons.munitions.big_cannon.FuzedBigCannonProjectile;
import rbasamoyai.createbigcannons.munitions.big_cannon.FuzedProjectileBlock;
import rbasamoyai.createbigcannons.munitions.big_cannon.ProjectileBlock;

public class TauInventory extends SingleSlotInventory {
   protected final TauRackBlockEntity delegate;

   public TauInventory(TauRackBlockEntity delegate) {
      this.delegate = delegate;
   }

   @Override
   protected void onContentChanged() {
      this.delegate.sendItemUpdate();
   }

   @Override
   protected boolean filterItem(ItemStack stack) {
      return TauRackBlock.filterItemStatic(stack);
   }

   @Nullable
   public TauProjectile pollAndToss(ServerLevel world) {
      if (!this.loaded.m_41619_() && this.loaded.m_41613_() > 0 && this.loaded.m_41720_() instanceof TauMissileBlockItem r) {
         TauProjectile var6 = new TauProjectile((EntityType<? extends FuzedBigCannonProjectile>)TaovEntities.TAU.get(), world);
         ItemStack tracer = ProjectileBlock.getTracerFromItemStack(this.loaded);
         ItemStack fuze = FuzedProjectileBlock.getFuzeFromItemStack(this.loaded);
         var6.setFuze(fuze);
         var6.setLifetime(200);
         var6.setTracer(tracer);
         var6.setControllerPosition(this.delegate.m_58899_());
         this.loaded = ItemStack.f_41583_;
         this.onContentChanged();
         return var6;
      } else {
         this.loaded = ItemStack.f_41583_;
         return null;
      }
   }
}
