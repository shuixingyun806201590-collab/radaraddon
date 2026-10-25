package com.verr1.taov.blocks.rocket_rack.single;

import com.cainiao1053.cbcmoreshells.munitions.racked_projectile.AbstractRackedRocketBlockItem;
import com.cainiao1053.cbcmoreshells.munitions.racked_projectile.aphe_bomb.APHEBombBlockItem;
import com.cainiao1053.cbcmoreshells.munitions.racked_projectile.aphe_bouncing_bomb.APHEBouncingBombBlockItem;
import com.cainiao1053.cbcmoreshells.munitions.racked_projectile.he_bomb.HEBombBlockItem;
import com.cainiao1053.cbcmoreshells.munitions.racked_projectile.he_bouncing_bomb.HEBouncingBombBlockItem;
import com.cainiao1053.cbcmoreshells.munitions.racked_projectile.racked_torpedo.RackedTorpedoBlockItem;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.taov.blocks.rocket_rack.SingleTossRocketRackBlockEntity;
import com.verr1.taov.blocks.rocket_rack.hispeed_rocket.HiSpeedRocketBlockItem;
import com.verr1.taov.foundation.constants.TaovNetKeys;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.items.IItemHandler;

public class RocketRackBlockEntity extends SingleTossRocketRackBlockEntity {
   private final RocketInventory inventory = new RocketInventory(this);
   private boolean canRocket = true;
   private boolean canBomb = false;
   private boolean canTorpedo = false;
   private boolean canBouncer = false;
   private double currentTossVel = 2.0;
   private int currentCooldown = 280;
   private SoundEvent currentSound = SoundEvents.f_12088_;

   public RocketRackBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
      super(typeIn, pos, state);
      this.registerSynchronizable(this::itemTag, this::loadItemTag, SerializeUtils.UNIT, TaovNetKeys.ROCKET_INVENTORY);
      this.registerBoolean(this::canBomb, this::setCanBomb, TaovNetKeys.CAN_BOMB);
      this.registerBoolean(this::canRocket, this::setCanRocket, TaovNetKeys.CAN_ROCKET);
      this.registerBoolean(this::canTorpedo, this::setCanTorpedo, TaovNetKeys.CAN_TORPEDO);
      this.registerBoolean(this::canBouncer, this::setCanBouncer, TaovNetKeys.CAN_BOUNCER);
   }

   public boolean test(ItemStack stack) {
      Item si = stack.m_41720_();
      boolean matchRocket = isRocket(si);
      boolean matchBomb = isBomb(si);
      boolean matchTorpedo = isTorpedo(si);
      boolean matchBouncer = isBouncer(si);
      return this.canRocket && matchRocket || this.canBomb && matchBomb || this.canTorpedo && matchTorpedo || this.canBouncer && matchBouncer;
   }

   public void onNewProjectileLoaded(Item loaded) {
      this.currentTossVel = RocketInventory.dispatchVelocity(loaded);
      this.currentCooldown = RocketInventory.dispatchCooldown(loaded);
      this.currentSound = RocketInventory.dispatchSound(loaded);
   }

   public void sendItemUpdate() {
      this.m_6596_();
      this.syncForNear(true, new NetworkKey[]{TaovNetKeys.ROCKET_INVENTORY});
   }

   @Override
   public ItemStack renderedStack() {
      return this.inventory.loaded();
   }

   public CompoundTag itemTag() {
      return this.inventory.serialize();
   }

   public void loadItemTag(CompoundTag tag) {
      this.inventory.deserialize(tag);
   }

   @Override
   public boolean toss() {
      if (this.f_58857_ != null && !this.f_58857_.f_46443_) {
         Projectile proj = this.inventory.pollAndToss((ServerLevel)this.f_58857_);
         if (proj == null) {
            return false;
         } else {
            Vec3 p = this.tossPosition();
            Vec3 v = this.tossVelocity();
            proj.m_146884_(p);
            proj.m_6686_(v.m_7096_(), v.m_7098_(), v.m_7094_(), (float)v.m_82553_(), 0.0F);
            this.f_58857_.m_7967_(proj);
            this.f_58857_.m_247517_(null, this.m_58899_(), this.currentSound, SoundSource.BLOCKS);
            return true;
         }
      } else {
         return false;
      }
   }

   @Override
   protected double getMuzzleVelocity() {
      return this.currentTossVel;
   }

   @Override
   protected int getCooldown() {
      return this.currentCooldown;
   }

   @Override
   public void initializeServer() {
      super.initializeServer();
      this.onNewProjectileLoaded(this.inventory.loaded().m_41720_());
   }

   @Override
   public IItemHandler inventory() {
      return this.inventory;
   }

   public boolean canRocket() {
      return this.canRocket;
   }

   public void setCanRocket(boolean canRocket) {
      this.canRocket = canRocket;
   }

   public boolean canBomb() {
      return this.canBomb;
   }

   public void setCanBomb(boolean canBomb) {
      this.canBomb = canBomb;
   }

   public boolean canTorpedo() {
      return this.canTorpedo;
   }

   public void setCanTorpedo(boolean canTorpedo) {
      this.canTorpedo = canTorpedo;
   }

   public boolean canBouncer() {
      return this.canBouncer;
   }

   public void setCanBouncer(boolean canBouncer) {
      this.canBouncer = canBouncer;
   }

   public static boolean isRocket(Item it) {
      return it instanceof AbstractRackedRocketBlockItem || it instanceof HiSpeedRocketBlockItem;
   }

   public static boolean isBomb(Item it) {
      return it instanceof APHEBombBlockItem || it instanceof HEBombBlockItem;
   }

   public static boolean isTorpedo(Item it) {
      return it instanceof RackedTorpedoBlockItem;
   }

   public static boolean isBouncer(Item it) {
      return it instanceof APHEBouncingBombBlockItem || it instanceof HEBouncingBombBlockItem;
   }
}
