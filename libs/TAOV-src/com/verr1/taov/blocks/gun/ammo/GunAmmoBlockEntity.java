package com.verr1.taov.blocks.gun.ammo;

import com.verr1.controlcraft.foundation.BlockEntityGetter;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.taov.blocks.IInventoryHolder;
import com.verr1.taov.blocks.TaovBlockEntityBase;
import com.verr1.taov.blocks.gun.single.GunBlockEntity;
import com.verr1.taov.foundation.constants.TaovNetKeys;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.network.NetworkHooks;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import rbasamoyai.createbigcannons.munitions.autocannon.AbstractAutocannonProjectile;

public class GunAmmoBlockEntity extends TaovBlockEntityBase implements IInventoryHolder {
   private final GunAmmoInventory inventory = new GunAmmoInventory(this);
   private LazyOptional<IItemHandler> inventoryCapability;

   public GunAmmoBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
      super(typeIn, pos, state);
      this.registerSaveLoad(this::invTag, this::loadInv, SerializeUtils.UNIT, TaovNetKeys.SYNC_0);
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

   protected CompoundTag invTag() {
      return this.inventory.serializeNBT();
   }

   protected void loadInv(CompoundTag tag) {
      this.inventory.deserializeNBT(tag);
   }

   public Vector3dc getChainOutOffset() {
      Vector3dc p = ValkyrienSkies.set(new Vector3d(), this.m_58899_().m_252807_());
      Vector3dc left = this.leftLocal();
      Vector3dc dir = this.frontLocal();
      return new Vector3d().fma(0.5, left, new Vector3d());
   }

   public void openScreen(ServerPlayer player) {
      NetworkHooks.openScreen(player, this.inventory);
   }

   protected void readExtra(CompoundTag compound) {
      CompoundTag tag = compound.m_128469_("location");
      if (!tag.m_128456_()) {
         BlockPos gunPosition = (BlockPos)SerializeUtils.BLOCK_POS.deserialize(tag);
         BlockEntityGetter.getLevelBlockEntityAt(this.f_58857_, gunPosition, GunBlockEntity.class)
            .ifPresent(be -> be.setTrackedAmmoOffset(this.m_58899_().m_121996_(be.m_58899_())));
      }
   }

   @Nullable
   public AbstractAutocannonProjectile poll() {
      return this.inventory.poll();
   }

   @Override
   public IItemHandler inventory() {
      return this.inventory;
   }
}
