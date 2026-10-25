package com.verr1.taov.blocks.gun.machine;

import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollValueBehaviour;
import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import com.verr1.controlcraft.foundation.cimulink.game.IPlant;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.taov.blocks.IInventoryHolder;
import com.verr1.taov.blocks.TaovBlockEntityBase;
import com.verr1.taov.foundation.constants.TaovNetKeys;
import com.verr1.taov.foundation.peripherals.MachineGunPlant;
import com.verr1.taov.foundation.ui.menu.machine_gun.MachineGunMenu;
import com.verr1.taov.index.TaovMenus;
import com.verr1.taov.unstable.util.LazyTicker;
import com.verr1.taov.util.ShaojectileUtil;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.network.NetworkHooks;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3dc;
import rbasamoyai.createbigcannons.index.CBCSoundEvents;
import rbasamoyai.createbigcannons.munitions.autocannon.AbstractAutocannonProjectile;

public class MachineGunBlockEntity extends TaovBlockEntityBase implements IPlant, IInventoryHolder, MenuProvider {
   private static final int FIRE_INTERVAL_TICKS = 4;
   private static final double FACE_OFFSET = 0.5;
   private static final double BARREL_GAP = 0.25;
   private static final double PROJECTILE_SPEED = 20.0;
   private static final float PROJECTILE_SPREAD = 0.5F;
   private final MachineGunInventory inventory = new MachineGunInventory(this);
   private final LazyTicker fireWorker = new LazyTicker(3, this::fire);
   private final MachineGunPlant plant = new MachineGunPlant(this);
   private LazyOptional<IItemHandler> inventoryCapability;
   private ScrollValueBehaviour horizontalOffset;
   private ScrollValueBehaviour verticalOffset;
   private int latestSignal;
   private boolean extraFireControl;

   public MachineGunBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
      super(typeIn, pos, state);
      this.registerSaveLoad(this::inventoryTag, this::loadInventoryTag, SerializeUtils.UNIT, TaovNetKeys.INVENTORY);
      this.registerSynchronizable(this::deviceName, this::setDeviceName, SerializeUtils.STRING, TaovNetKeys.NAME);
   }

   public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
      super.addBehaviours(behaviours);
      this.horizontalOffset = new MachineGunOffsetScrollValueBehaviour(
         Component.m_237113_("Horizontal Offset"),
         this,
         new MachineGunValueBoxTransform(true),
         "MachineGunHorizontalOffset",
         MachineGunOffsetScrollValueBehaviour.HORIZONTAL_TYPE
      );
      this.verticalOffset = new MachineGunOffsetScrollValueBehaviour(
         Component.m_237113_("Vertical Offset"),
         this,
         new MachineGunValueBoxTransform(false),
         "MachineGunVerticalOffset",
         MachineGunOffsetScrollValueBehaviour.VERTICAL_TYPE
      );
      behaviours.add(this.horizontalOffset);
      behaviours.add(this.verticalOffset);
   }

   public void tickServer() {
      super.tickServer();
      this.fireWorker.tick();
   }

   @NotNull
   public <T> LazyOptional<T> getCapability(@NotNull Capability<T> cap, @Nullable Direction side) {
      if (cap != ForgeCapabilities.ITEM_HANDLER) {
         return super.getCapability(cap, side);
      } else {
         if (this.inventoryCapability == null || !this.inventoryCapability.isPresent()) {
            this.inventoryCapability = LazyOptional.of(() -> this.inventory);
         }

         return this.inventoryCapability.cast();
      }
   }

   @NotNull
   public NamedComponent plant() {
      return this.plant;
   }

   @Override
   public void setDeviceName(String name) {
      super.setName(name);
      this.m_6596_();
   }

   public void updateDeviceName(String name) {
      this.setDeviceName(name);
      this.queueUpdate(new NetworkKey[]{TaovNetKeys.NAME});
   }

   @Override
   public String deviceName() {
      return super.getName();
   }

   @NotNull
   public Component m_5446_() {
      return Component.m_237115_("screen.taov_core.machine_gun.title");
   }

   @Nullable
   public AbstractContainerMenu m_7208_(int id, @NotNull Inventory inventory, @NotNull Player player) {
      return new MachineGunMenu((MenuType<?>)TaovMenus.MACHINE_GUN.get(), id, inventory, this.inventory);
   }

   public void openScreen(ServerPlayer player) {
      NetworkHooks.openScreen(player, this, buf -> {
         buf.m_130064_(this.m_58899_());
         buf.m_130072_(this.deviceName(), 64);
      });
   }

   public void onRedstoneUpdate(int signal) {
      this.latestSignal = signal;
   }

   public void setActivated(boolean active) {
      this.extraFireControl = active;
   }

   public boolean shouldFire() {
      return this.latestSignal > 0 || this.extraFireControl;
   }

   public int parallelCount() {
      return (Integer)this.m_58900_().m_61143_(MachineGunBlock.PARALLEL_COUNT);
   }

   public double horizontalOffsetBlocks() {
      return (double)behaviourValue(this.horizontalOffset) / 16.0;
   }

   public double verticalOffsetBlocks() {
      return (double)behaviourValue(this.verticalOffset) / 16.0;
   }

   @Override
   public IItemHandler inventory() {
      return this.inventory;
   }

   public Vec3 renderOffset(int barrelIndex) {
      int parallel = this.parallelCount();
      double barrelShift = barrelLateralShift(barrelIndex, parallel);
      Vector3dc left = this.leftLocal();
      return this.baseOffsetVector().m_82520_(left.x() * barrelShift, left.y() * barrelShift, left.z() * barrelShift);
   }

   protected CompoundTag inventoryTag() {
      return this.inventory.serializeNBT();
   }

   protected void loadInventoryTag(CompoundTag tag) {
      this.inventory.deserializeNBT(tag);
   }

   private void fire() {
      if (this.shouldFire()) {
         boolean firedAny = false;
         int parallel = this.parallelCount();

         for (int barrelIndex = 0; barrelIndex < parallel; barrelIndex++) {
            AbstractAutocannonProjectile projectile = this.inventory.poll(this.level());
            if (projectile == null) {
               break;
            }

            this.launchProjectile(projectile, barrelIndex, parallel);
            firedAny = true;
         }

         if (firedAny) {
            this.level().m_247517_(null, this.m_58899_(), CBCSoundEvents.FIRE_AUTOCANNON.getMainEvent(), SoundSource.BLOCKS);
         }
      }
   }

   private void launchProjectile(AbstractAutocannonProjectile projectile, int barrelIndex, int parallelCount) {
      Vec3 muzzle = this.muzzlePosition(barrelIndex, parallelCount);
      Vec3 velocity = this.muzzleVelocity();
      projectile.setLifetime(80);
      projectile.m_146884_(muzzle);
      projectile.m_6686_(velocity.m_7096_(), velocity.m_7098_(), velocity.m_7094_(), (float)velocity.m_82553_(), 0.5F);
      ShaojectileUtil.convertAndFire(projectile, this.level());
   }

   private Vec3 muzzlePosition(int barrelIndex, int parallelCount) {
      return Vec3.m_82512_(this.m_58899_()).m_82549_(this.barrelOffsetVector(barrelIndex, parallelCount));
   }

   private Vec3 muzzleVelocity() {
      Vector3dc front = this.frontLocal();
      return new Vec3(front.x(), front.y(), front.z()).m_82490_(20.0);
   }

   private Vec3 baseOffsetVector() {
      Vector3dc front = this.frontLocal();
      Vector3dc left = this.leftLocal();
      Vector3dc up = this.upLocal();
      double horizontal = this.horizontalOffsetBlocks();
      double vertical = this.verticalOffsetBlocks();
      return new Vec3(
         front.x() * 0.5 + left.x() * horizontal + up.x() * vertical,
         front.y() * 0.5 + left.y() * horizontal + up.y() * vertical,
         front.z() * 0.5 + left.z() * horizontal + up.z() * vertical
      );
   }

   private Vec3 barrelOffsetVector(int barrelIndex, int parallelCount) {
      double barrelShift = barrelLateralShift(barrelIndex, parallelCount);
      Vector3dc left = this.leftLocal();
      return this.baseOffsetVector().m_82520_(left.x() * barrelShift, left.y() * barrelShift, left.z() * barrelShift);
   }

   private static double barrelLateralShift(int barrelIndex, int parallelCount) {
      if (parallelCount <= 1) {
         return 0.0;
      } else if (parallelCount == 2) {
         return barrelIndex == 0 ? -0.125 : 0.125;
      } else {
         return switch (barrelIndex) {
            case 0 -> -0.25;
            case 1 -> 0.0;
            default -> 0.25;
         };
      }
   }

   private static int behaviourValue(@Nullable ScrollValueBehaviour behaviour) {
      return behaviour == null ? 0 : behaviour.getValue();
   }
}
