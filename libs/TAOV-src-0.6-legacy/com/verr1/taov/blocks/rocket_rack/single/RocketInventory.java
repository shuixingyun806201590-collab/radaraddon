package com.verr1.taov.blocks.rocket_rack.single;

import com.cainiao1053.cbcmoreshells.CBCMSEntityTypes;
import com.cainiao1053.cbcmoreshells.index.CBCMSSoundEvents;
import com.cainiao1053.cbcmoreshells.munitions.racked_projectile.AbstractRackedRocketBlockItem;
import com.cainiao1053.cbcmoreshells.munitions.racked_projectile.aphe_bomb.APHEBombBlockItem;
import com.cainiao1053.cbcmoreshells.munitions.racked_projectile.aphe_bouncing_bomb.APHEBouncingBombBlockItem;
import com.cainiao1053.cbcmoreshells.munitions.racked_projectile.he_bomb.HEBombBlockItem;
import com.cainiao1053.cbcmoreshells.munitions.racked_projectile.he_bouncing_bomb.HEBouncingBombBlockItem;
import com.cainiao1053.cbcmoreshells.munitions.racked_projectile.racked_torpedo.RackedTorpedoBlockItem;
import com.verr1.taov.TaovMod;
import com.verr1.taov.blocks.rocket_rack.SingleSlotInventory;
import com.verr1.taov.blocks.rocket_rack.hispeed_rocket.HiSpeedRocketBlockItem;
import com.verr1.taov.index.TaovEntities;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile;
import rbasamoyai.createbigcannons.munitions.big_cannon.FuzedProjectileBlock;
import rbasamoyai.createbigcannons.munitions.big_cannon.ProjectileBlock;

public class RocketInventory extends SingleSlotInventory {
   protected final RocketRackBlockEntity delegate;

   public RocketInventory(RocketRackBlockEntity delegate) {
      this.delegate = delegate;
   }

   @Override
   protected void onContentChanged() {
      this.delegate.sendItemUpdate();
   }

   @Override
   protected void onLoad(ItemStack stack) {
      this.delegate.onNewProjectileLoaded(stack.m_41720_());
      super.onLoad(stack);
   }

   @Nullable
   public AbstractCannonProjectile pollAndToss(ServerLevel world) {
      if (!this.loaded.m_41619_() && this.loaded.m_41613_() > 0) {
         Item r = this.loaded.m_41720_();
         EntityType<? extends AbstractCannonProjectile> ty = dispatch(r);
         if (ty == null) {
            return null;
         } else {
            AbstractCannonProjectile proj = (AbstractCannonProjectile)ty.m_20615_(world);
            ItemStack tracer = ProjectileBlock.getTracerFromItemStack(this.loaded);
            ItemStack fuze = FuzedProjectileBlock.getFuzeFromItemStack(this.loaded);
            if (proj != null) {
               try {
                  proj.getClass().getMethod("setFuze", ItemStack.class).invoke(proj, fuze);
                  proj.getClass().getMethod("setLifetime", int.class).invoke(proj, 200);
                  proj.getClass().getMethod("setTracer", ItemStack.class).invoke(proj, tracer);
               } catch (Exception var8) {
                  TaovMod.LOGGER.error("Fuck Fuzes");
               }
            }

            this.loaded = ItemStack.f_41583_;
            this.onContentChanged();
            return proj;
         }
      } else {
         this.loaded = ItemStack.f_41583_;
         return null;
      }
   }

   @Nullable
   public static EntityType<? extends AbstractCannonProjectile> dispatch(Item item) {
      if (item instanceof AbstractRackedRocketBlockItem<?> r) {
         return r.getAssociatedEntityType();
      } else if (item instanceof HiSpeedRocketBlockItem r) {
         return (EntityType<? extends AbstractCannonProjectile>)TaovEntities.HISPEED_ROCKET.get();
      } else if (item instanceof RackedTorpedoBlockItem tor) {
         return (EntityType<? extends AbstractCannonProjectile>)CBCMSEntityTypes.RACKED_TORPEDO.get();
      } else if (item instanceof HEBouncingBombBlockItem heb) {
         return (EntityType<? extends AbstractCannonProjectile>)CBCMSEntityTypes.HE_BOUNCING_BOMB.get();
      } else if (item instanceof APHEBouncingBombBlockItem heb) {
         return (EntityType<? extends AbstractCannonProjectile>)CBCMSEntityTypes.APHE_BOUNCING_BOMB.get();
      } else if (item instanceof APHEBombBlockItem heb) {
         return (EntityType<? extends AbstractCannonProjectile>)CBCMSEntityTypes.APHE_BOMB.get();
      } else {
         return item instanceof HEBombBlockItem heb ? (EntityType)CBCMSEntityTypes.HE_BOMB.get() : null;
      }
   }

   public static double dispatchVelocity(Item item) {
      if (item instanceof AbstractRackedRocketBlockItem<?> r) {
         return 4.0;
      } else {
         return item instanceof HiSpeedRocketBlockItem r ? 4.0 : 0.2;
      }
   }

   public static SoundEvent dispatchSound(Item item) {
      return !(item instanceof AbstractRackedRocketBlockItem) && !(item instanceof HiSpeedRocketBlockItem)
         ? SoundEvents.f_12088_
         : CBCMSSoundEvents.ROCKET_LAUNCH.getMainEvent();
   }

   public static int dispatchCooldown(Item item) {
      return item instanceof AbstractRackedRocketBlockItem<?> r ? 280 : 400;
   }

   @Override
   protected boolean filterItem(ItemStack stack) {
      return this.delegate.test(stack);
   }
}
