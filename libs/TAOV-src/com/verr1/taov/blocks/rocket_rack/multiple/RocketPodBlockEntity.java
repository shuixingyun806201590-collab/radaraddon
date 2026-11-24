package com.verr1.taov.blocks.rocket_rack.multiple;

import com.cainiao1053.cbcmoreshells.index.CBCMSSoundEvents;
import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import com.verr1.controlcraft.foundation.cimulink.game.IPlant;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.taov.blocks.FullRotationBlock;
import com.verr1.taov.blocks.IInventoryHolder;
import com.verr1.taov.blocks.TaovBlockEntityBase;
import com.verr1.taov.blocks.loader.ReloadDest;
import com.verr1.taov.blocks.loader.ReloadSrc;
import com.verr1.taov.blocks.rocket_rack.IRedstoneListener;
import com.verr1.taov.blocks.rocket_rack.ISingleSlotItemHandler;
import com.verr1.taov.foundation.client.info_display.InfoProvider;
import com.verr1.taov.foundation.constants.TaovNetKeys;
import com.verr1.taov.foundation.peripherals.RocketPodPlant;
import com.verr1.taov.index.blocks.TaovWeaponBlocks;
import com.verr1.taov.unstable.util.LazyTicker;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.items.IItemHandler;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile;

public class RocketPodBlockEntity
   extends TaovBlockEntityBase
   implements IPlant,
   IInventoryHolder,
   ISingleSlotItemHandler,
   IRedstoneListener,
   InfoProvider,
   ReloadDest,
   ReloadSrc {
   private static final double muzzleVelocity = 4.0;
   private final RocketPodInventory inventory = new RocketPodInventory(this);
   private LazyOptional<IItemHandler> inventoryCapability;
   private final LazyTicker tossWorker = new LazyTicker(3, this::doFire);
   private final RocketPodPlant plant = new RocketPodPlant(this);
   private final List<BlockState> renderedRockets = new ArrayList<>();
   private BlockState podState = Blocks.f_50016_.m_49966_();
   private int latestSignal = 0;
   private volatile boolean extraFireTrigger = false;
   private boolean extraFireControl = false;
   private float clientProgressView = 0.0F;
   private int cachedSize = 0;

   @Override
   public IItemHandler inventory() {
      return this.inventory;
   }

   public RocketPodBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
      super(typeIn, pos, state);
      this.registerSynchronizable(this::invTag, this::loadInvTag, SerializeUtils.UNIT, TaovNetKeys.ROCKET_INVENTORY);
   }

   @NotNull
   public <T> LazyOptional<T> getCapability(@NotNull Capability<T> cap, Direction direction) {
      if (!cap.equals(ForgeCapabilities.ITEM_HANDLER)) {
         return super.getCapability(cap, direction);
      } else {
         if (this.inventoryCapability == null || !this.inventoryCapability.isPresent()) {
            this.inventoryCapability = LazyOptional.of(() -> this.inventory);
         }

         return this.inventoryCapability.cast();
      }
   }

   public int cachedRemains() {
      return this.cachedSize;
   }

   public void refreshRemains() {
      this.cachedSize = this.inventory.remains();
   }

   @Override
   public ItemStack insertItem(ItemStack stack, boolean simulate) {
      return this.inventory.insertItem(0, stack, simulate);
   }

   @Override
   public ItemStack extractItem(int amount, boolean simulate) {
      return this.inventory.extractItem(0, amount, simulate);
   }

   public void sendItemUpdate() {
      this.m_6596_();
      this.syncForNear(true, new NetworkKey[]{TaovNetKeys.ROCKET_INVENTORY});
   }

   @Override
   public void setDeviceName(String name) {
      super.setName(name);
   }

   @Override
   public String deviceName() {
      return super.getName();
   }

   public CompoundTag invTag() {
      return this.inventory.serialize();
   }

   public void tickClient() {
      super.tickClient();
      this.updateRenderedRockets();
   }

   public void tickServer() {
      super.tickServer();
      this.tossWorker.tick();
   }

   public void setExtraFireTrigger(boolean extraFireTrigger) {
      this.extraFireTrigger = extraFireTrigger;
   }

   @Override
   public float getProgress() {
      return this.clientProgressView;
   }

   @Override
   public ItemStack infoRenderedStack() {
      return TaovWeaponBlocks.ROCKET_POD.asStack();
   }

   public void setActivated(boolean extraFireControl) {
      this.extraFireControl = extraFireControl;
   }

   public void loadInvTag(CompoundTag tag) {
      this.inventory.deserialize(tag);
   }

   public void updateRenderedRockets() {
      BlockState self = this.m_58900_();
      Direction dir = this.getDirection();
      this.renderedRockets.clear();
      this.renderedRockets.addAll(this.inventory.getRenderedRocketStates().stream().map(s -> toFace(dir, s)).toList());
      this.clientProgressView = (float)this.renderedRockets.stream().filter(statex -> !statex.m_60795_()).count() / 9.0F;
      BlockState state = this.inventory.getRenderedPodState();
      if (state.m_60713_((Block)TaovWeaponBlocks.ROCKET_POD_TUBE.get())) {
         state = (BlockState)((BlockState)((BlockState)state.m_61124_(DirectionalBlock.f_52588_, (Direction)self.m_61143_(DirectionalBlock.f_52588_)))
               .m_61124_(FullRotationBlock.AXIS_ALONG_FIRST_COORDINATE, (Boolean)self.m_61143_(FullRotationBlock.AXIS_ALONG_FIRST_COORDINATE)))
            .m_61124_(FullRotationBlock.FLIPPED, (Boolean)self.m_61143_(FullRotationBlock.FLIPPED));
      }

      this.podState = state;
   }

   public static BlockState toFace(Direction dir, BlockState state) {
      return state.m_61138_(BlockStateProperties.f_61372_) ? (BlockState)state.m_61124_(BlockStateProperties.f_61372_, dir) : state;
   }

   public void doFire() {
      if (this.f_58857_ != null && !this.f_58857_.f_46443_) {
         if (this.latestSignal > 0 || this.extraFireControl || this.extraFireTrigger) {
            this.extraFireTrigger = false;
            AbstractCannonProjectile proj = this.inventory.pollAndToss(this.level());
            if (proj == null) {
               return;
            }

            Vec3 p = this.tossPosition();
            Vec3 v = this.tossVelocity();
            proj.m_146884_(p);
            proj.m_6686_(v.m_7096_(), v.m_7098_(), v.m_7094_(), (float)v.m_82553_(), 0.0F);
            this.level().m_7967_(proj);
            this.f_58857_.m_247517_(null, this.m_58899_(), CBCMSSoundEvents.ROCKET_LAUNCH.getMainEvent(), SoundSource.BLOCKS);
            this.refreshRemains();
         }
      }
   }

   public Vec3 tossPosition() {
      return Vec3.m_82512_(this.m_58899_().m_5484_(this.getDirection(), 3));
   }

   public Vec3 tossVelocity() {
      Vec3i dir = this.getDirection().m_122436_();
      return new Vec3((double)dir.m_123341_(), (double)dir.m_123342_(), (double)dir.m_123343_()).m_82490_(4.0);
   }

   public List<BlockState> renderedRockets() {
      return this.renderedRockets;
   }

   public BlockState renderedPodState() {
      return this.podState;
   }

   @Override
   public void onRedstoneUpdate(int i) {
      this.latestSignal = i;
   }

   @NotNull
   public NamedComponent plant() {
      return this.plant;
   }

   @Override
   public boolean canBeReloaded() {
      return this.inventory.isEmpty();
   }

   @Nullable
   @Override
   public IItemHandler getReloadDestHandler() {
      return this.inventory;
   }

   @Nullable
   @Override
   public IItemHandler getReloadSourceHandler() {
      return this.inventory;
   }

   @Override
   public boolean canBeExtracted() {
      return this.inventory.isPod() && this.inventory.usedUp();
   }

   @Override
   public boolean canAcceptReload(ItemStack stack) {
      return stack.m_41720_() instanceof RocketPodTubeBlockItem r ? !r.isEmpty(stack) : false;
   }
}
