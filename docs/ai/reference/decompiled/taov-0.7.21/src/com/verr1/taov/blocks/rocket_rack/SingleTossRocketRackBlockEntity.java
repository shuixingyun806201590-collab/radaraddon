package com.verr1.taov.blocks.rocket_rack;

import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import com.verr1.controlcraft.foundation.cimulink.game.IPlant;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.TimeCache;
import com.verr1.taov.blocks.IInventoryHolder;
import com.verr1.taov.blocks.TaovBlockEntityBase;
import com.verr1.taov.blocks.loader.ReloadDest;
import com.verr1.taov.foundation.client.info_display.InfoProvider;
import com.verr1.taov.foundation.constants.TaovNetKeys;
import com.verr1.taov.foundation.peripherals.RocketRackPlant;
import com.verr1.taov.util.LatchBoolean;
import com.verr1.taov.util.LatchableRunnable;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.items.IItemHandler;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public abstract class SingleTossRocketRackBlockEntity
   extends TaovBlockEntityBase
   implements IPlant,
   IInventoryHolder,
   ISingleSlotItemHandler,
   IRedstoneListener,
   InfoProvider,
   ReloadDest {
   protected static final double muzzleVelocity = 2.0;
   protected LazyOptional<IItemHandler> inventoryCapability;
   protected final RocketRackPlant plant = new RocketRackPlant(this);
   protected final LatchBoolean tossCooldown = new LatchBoolean(false, 40);
   protected final LatchableRunnable tossScheduler = new LatchableRunnable(this::tryToss);
   protected int latestSignal = 0;
   protected long clientLatestRequest = 0L;

   public SingleTossRocketRackBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
      super(typeIn, pos, state);
      this.registerSynchronizableWithBuffer(() -> (double)this.tossCooldown.peekCooldown() / (double)this.getCooldown(), $ -> {
      }, SerializeUtils.DOUBLE, Double.class, TaovNetKeys.SYNC_1);
   }

   public int cooldown() {
      return this.tossCooldown.peekCooldown();
   }

   public abstract ItemStack renderedStack();

   @NotNull
   public <T> LazyOptional<T> getCapability(@NotNull Capability<T> cap, Direction direction) {
      if (!cap.equals(ForgeCapabilities.ITEM_HANDLER)) {
         return super.getCapability(cap, direction);
      } else {
         if (this.inventoryCapability == null || !this.inventoryCapability.isPresent()) {
            this.inventoryCapability = LazyOptional.of(this::inventory);
         }

         return this.inventoryCapability.cast();
      }
   }

   @Override
   public float getProgress() {
      if ((double)(TimeCache.time() - this.clientLatestRequest) > 250.0) {
         this.clientLatestRequest = TimeCache.time();
         this.handler().request(new NetworkKey[]{TaovNetKeys.SYNC_1});
      }

      return Optional.ofNullable((Double)this.handler().readClientBuffer(TaovNetKeys.SYNC_1, Double.class)).map(Double::floatValue).orElse(1.0F);
   }

   @Override
   public ItemStack infoRenderedStack() {
      return new ItemStack(this.m_58900_().m_60734_());
   }

   @Override
   public void setDeviceName(String name) {
      super.setName(name);
   }

   @Override
   public String deviceName() {
      return super.getName();
   }

   public Vec3 tossPosition() {
      return Vec3.m_82512_(this.m_58899_().m_5484_(this.getDirection(), 3));
   }

   @Override
   public ItemStack insertItem(ItemStack stack, boolean simulate) {
      return this.inventory().insertItem(0, stack, simulate);
   }

   @Override
   public ItemStack extractItem(int amount, boolean simulate) {
      return this.inventory().extractItem(0, amount, simulate);
   }

   public Vec3 tossVelocity() {
      Vec3i dir = this.getDirection().m_122436_();
      return new Vec3((double)dir.m_123341_(), (double)dir.m_123342_(), (double)dir.m_123343_()).m_82490_(this.getMuzzleVelocity());
   }

   protected double getMuzzleVelocity() {
      return 2.0;
   }

   public abstract boolean toss();

   public void tryToss() {
      if (!this.tossCooldown.peek()) {
         this.tossCooldown.setLatchMax(this.getCooldown());
         if (this.toss()) {
            this.tossCooldown.latch();
         }
      }
   }

   protected int getCooldown() {
      return 40;
   }

   public void scheduleToss() {
      this.tossScheduler.latch();
   }

   @Override
   public void onRedstoneUpdate(int signal) {
      if (signal > 0 && signal != this.latestSignal) {
         this.tryToss();
      }

      this.latestSignal = signal;
   }

   public void tickServer() {
      super.tickServer();
      this.tossCooldown.tick();
      this.tossScheduler.runIfLatched();
   }

   public void initializeServer() {
      this.tossCooldown.latch();
   }

   @NotNull
   public NamedComponent plant() {
      return this.plant;
   }

   @Override
   public boolean canBeReloaded() {
      return this.inventory() instanceof SingleSlotInventory ssi ? ssi.isEmpty() : true;
   }

   @Nullable
   @Override
   public IItemHandler getReloadDestHandler() {
      return this.inventory();
   }
}
