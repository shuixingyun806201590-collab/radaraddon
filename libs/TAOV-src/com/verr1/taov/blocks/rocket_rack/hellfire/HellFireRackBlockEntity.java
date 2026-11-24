package com.verr1.taov.blocks.rocket_rack.hellfire;

import com.cainiao1053.cbcmoreshells.index.CBCMSSoundEvents;
import com.verr1.controlcraft.foundation.BlockEntityGetter;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.taov.blocks.rocket_rack.SingleTossRocketRackBlockEntity;
import com.verr1.taov.foundation.constants.TaovNetKeys;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.items.IItemHandler;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public class HellFireRackBlockEntity extends SingleTossRocketRackBlockEntity implements LockProvider {
   private static final double HELLFIRE_MUZZLE_VELOCITY = 4.5;
   private final HellFireInventory inventory = new HellFireInventory(this);
   private BlockPos linkedDirector = BlockPos.f_121853_;
   private LockProvider lockProvider = this;

   public HellFireRackBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
      super(typeIn, pos, state);
      this.registerSynchronizable(this::itemTag, this::loadItemTag, SerializeUtils.UNIT, TaovNetKeys.ROCKET_INVENTORY);
      this.registerSaveLoad(this::linkedDirector, this::setLinkedDirector, SerializeUtils.BLOCK_POS, TaovNetKeys.SYNC_0);
      this.tossCooldown.setLatchMax(40);
   }

   @Override
   public ItemStack renderedStack() {
      return this.inventory.loaded();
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
            proj.m_146915_(true);
            this.f_58857_.m_7967_(proj);
            this.f_58857_.m_247517_(null, this.m_58899_(), CBCMSSoundEvents.ROCKET_LAUNCH.getMainEvent(), SoundSource.BLOCKS);
            return true;
         }
      } else {
         return false;
      }
   }

   @Override
   protected int getCooldown() {
      return 200;
   }

   @Override
   protected double getMuzzleVelocity() {
      return 4.5;
   }

   public void updateLockProvider() {
      if (this.linkedDirector == BlockPos.f_121853_) {
         this.lockProvider = this;
      } else {
         HellFireDirectorBlockEntity dire = (HellFireDirectorBlockEntity)BlockEntityGetter.getLevelBlockEntityAt(
               this.f_58857_, this.linkedDirector, HellFireDirectorBlockEntity.class
            )
            .orElse(null);
         if (dire != null) {
            this.lockProvider = dire;
         } else {
            this.lockProvider = this;
         }
      }
   }

   @Override
   public long lockedShip() {
      return -1L;
   }

   public long lockedShipToProjectile() {
      return this.lockProvider.lockedShip();
   }

   @Override
   public void lazyTickServer() {
      super.lazyTickServer();
      this.updateLockProvider();
   }

   protected void readExtra(CompoundTag compound) {
      CompoundTag tag = compound.m_128469_("location");
      if (!tag.m_128456_()) {
         BlockPos seatPosition = (BlockPos)SerializeUtils.BLOCK_POS.deserialize(tag);
         this.setLinkedDirector(seatPosition);
      }

      CompoundTag modifiedTag = compound.m_128469_("compact");
      if (!modifiedTag.m_128456_()) {
         BlockPos newLinked = BlockPos.m_122022_(modifiedTag.m_128454_("new_linked_director_pos"));
         this.setLinkedDirector(newLinked);
      }
   }

   public void onInventoryChanged() {
      this.m_6596_();
      this.queueUpdate(new NetworkKey[]{TaovNetKeys.ROCKET_INVENTORY});
   }

   public BlockPos linkedDirector() {
      return this.linkedDirector;
   }

   public void setLinkedDirector(BlockPos linkedDirector) {
      this.linkedDirector = linkedDirector;
   }

   @Override
   public IItemHandler inventory() {
      return this.inventory;
   }

   public CompoundTag itemTag() {
      return this.inventory.serialize();
   }

   public void loadItemTag(CompoundTag tag) {
      this.inventory.deserialize(tag);
   }

   @Override
   public Optional<Vector3dc> actualLock() {
      return Optional.of(this.position().fma(10000.0, this.front()));
   }

   @Override
   public Optional<Vector3dc> computeLock() {
      return Optional.of(this.position().fma(10000.0, this.front()));
   }

   @Override
   public Vector3dc lockVelocity() {
      return new Vector3d();
   }

   public Optional<Vector3dc> actualLockToProjectile() {
      return this.lockProvider.actualLock();
   }

   public Optional<Vector3dc> computeLockToProjectile() {
      return this.lockProvider.computeLock();
   }

   public Vector3dc lockVelocityToProjectile() {
      return this.lockProvider.lockVelocity();
   }

   public float coneRateToProjectile() {
      return this.lockProvider.coneRate();
   }

   public double inaccurateToProjectile() {
      return this.lockProvider.inaccurate();
   }

   @Override
   public float coneRate() {
      return 1.0F;
   }

   @Override
   public double inaccurate() {
      return 0.0;
   }
}
