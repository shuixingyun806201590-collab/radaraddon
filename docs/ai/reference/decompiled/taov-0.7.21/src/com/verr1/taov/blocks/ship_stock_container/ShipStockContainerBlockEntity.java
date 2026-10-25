package com.verr1.taov.blocks.ship_stock_container;

import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.simibubi.create.foundation.item.SmartInventory;
import com.verr1.controlcraft.foundation.api.IOnShipBlockEntity;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import com.verr1.taov.foundation.client.info_display.InfoProvider;
import com.verr1.taov.index.blocks.TaovMainBlocks;
import com.verr1.taov.items.stock_item.EffectiveTradeStockItem;
import com.verr1.taov.items.stock_item.TimedTradeStockItem;
import com.verr1.taov.unstable.valkyrienskies.attachments.AIBlockNetwork;
import com.verr1.taov.util.VariableTicker;
import java.util.List;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Vector3dc;
import org.valkyrienskies.core.api.ships.Ship;

public class ShipStockContainerBlockEntity extends SmartBlockEntity implements IOnShipBlockEntity, InfoProvider {
   public SmartInventory inventory = new SmartInventory(1, this);
   protected final VariableTicker refreshWorker = new VariableTicker(this::scheduleRefresh);
   public static final int REINSERT_TOLERANCE = 128;

   public ShipStockContainerBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
      super(typeIn, pos, state);
   }

   public void addBehaviours(List<BlockEntityBehaviour> list) {
   }

   public void tick() {
      super.tick();
      if (!this.f_58857_.m_5776_()) {
         this.refreshWorker.tick();
      }
   }

   public void tickStock() {
   }

   @Override
   public float getProgress() {
      if (this.f_58857_ == null) {
         return 1.0F;
      } else {
         ItemStack stack = this.getContained();
         return stack.m_41720_() instanceof TimedTradeStockItem ts
            ? (float)(this.f_58857_.m_46467_() - ts.getCurrentTime(stack)) / (float)ts.getMaxTime()
            : 1.0F;
      }
   }

   @Override
   public ItemStack infoRenderedStack() {
      ItemStack stack = this.getContained();
      return stack == ItemStack.f_41583_ ? TaovMainBlocks.SHIP_STOCK_CONTAINER.asStack() : stack;
   }

   public ItemStack getContained() {
      return this.inventory.getStackInSlot(0);
   }

   protected void write(CompoundTag tag, boolean clientPacket) {
      tag.m_128365_("Inventory", this.inventory.serializeNBT());
      super.write(tag, clientPacket);
   }

   protected void read(CompoundTag tag, boolean clientPacket) {
      this.inventory.deserializeNBT(tag.m_128469_("Inventory"));
      super.read(tag, clientPacket);
   }

   public boolean insertStock(ItemStack stack) {
      Ship ship = this.getShipOn();
      if (!this.inventory.getStackInSlot(0).m_41619_()) {
         return false;
      } else if (ship == null) {
         return false;
      } else {
         long shipId = ship.getId();
         Vector3dc shipPos = ship.getTransform().getPositionInWorld();
         BlockPos currentBlockPos = new BlockPos((int)shipPos.x(), (int)shipPos.y(), (int)shipPos.z());
         CompoundTag tag = stack.m_41784_();
         if (!isReinsertNearby(tag, currentBlockPos)) {
            tag.m_128356_("FromHarbor", currentBlockPos.m_121878_());
            tag.m_128356_("ToHarbor", currentBlockPos.m_121878_());
            tag.m_128356_("FromShip", shipId);
         }

         stack.m_41751_(tag);
         this.inventory.insertItem(0, stack, false);
         this.m_6596_();
         return true;
      }
   }

   private static boolean isReinsertNearby(CompoundTag tag, BlockPos currentPos) {
      if (tag.m_128441_("FromHarbor") && tag.m_128441_("ToHarbor")) {
         BlockPos lastExtractPos = BlockPos.m_122022_(tag.m_128454_("ToHarbor"));
         return lastExtractPos.m_123333_(currentPos) <= 128;
      } else {
         return false;
      }
   }

   public ItemStack extractStock() {
      Ship ship = this.getShipOn();
      if (ship == null) {
         return ItemStack.f_41583_;
      } else {
         Vector3dc shipPos = ship.getTransform().getPositionInWorld();
         BlockPos currentBlockPos = new BlockPos((int)shipPos.x(), (int)shipPos.y(), (int)shipPos.z());
         CompoundTag tag = this.inventory.getStackInSlot(0).m_41784_();
         tag.m_128356_("ToHarbor", currentBlockPos.m_121878_());
         this.inventory.getStackInSlot(0).m_41751_(tag);
         ItemStack out = this.inventory.extractItem(0, 1, false);
         this.m_6596_();
         return out;
      }
   }

   public void scheduleRefresh(VariableTicker.TickCallback callback) {
      if (this.inventory.getStackInSlot(0).m_41720_() instanceof EffectiveTradeStockItem esi) {
         callback.setCooldownTicks(esi.getRefreshPeriod());
         esi.onRefresh((ServerLevel)this.f_58857_);
      } else {
         callback.setCooldownTicks(500);
      }
   }

   public boolean isOnShip() {
      return this.getShipOn() != null;
   }

   public SmartInventory getInventory() {
      return this.inventory;
   }

   public CompoundTag getInventoryNBT() {
      return this.inventory.serializeNBT();
   }

   public void setInventory(CompoundTag inventory) {
      this.inventory.deserializeNBT(inventory);
   }

   public Level level() {
      return this.m_58904_();
   }

   public BlockPos blockPos() {
      return this.m_58899_();
   }

   @Nullable
   public Ship getShipOn() {
      return ValkyrienSkies.getShipManagingBlock(this.f_58857_, this.m_58899_());
   }

   public void syncSelfIfOnAI() {
      this.network().ifPresent(n -> n.activateObject(this.getWorldBlockPos(), this));
   }

   public Optional<AIBlockNetwork> network() {
      return Optional.ofNullable(this.getLoadedServerShip()).map(s -> (AIBlockNetwork)s.getAttachment(AIBlockNetwork.class));
   }

   public void lazyTick() {
      super.lazyTick();
      if (!this.f_58857_.m_5776_()) {
         this.syncSelfIfOnAI();
      }
   }
}
